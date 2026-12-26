package cn.zhiqi.common;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

/**
 * 单体入口上的鉴权、限流和追踪号。
 * 原先这些事放在独立网关；Java 收成一个进程后，网关没有单独存在的必要。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiAuthFilter extends OncePerRequestFilter {

    private final String secret;
    private final StringRedisTemplate redis;
    private final int limitPerMinute;

    public ApiAuthFilter(
            @Value("${zhiqi.jwt-secret}") String secret,
            StringRedisTemplate redis,
            @Value("${zhiqi.rate-limit-per-minute:60}") int limitPerMinute
    ) {
        this.secret = secret;
        this.redis = redis;
        this.limitPerMinute = limitPerMinute;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String traceId = request.getHeader(TraceContext.HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "");
        }
        TraceContext.set(traceId);
        response.setHeader(TraceContext.HEADER, traceId);

        try {
            if (!path.startsWith("/api/")
                    || path.equals("/api/auth/login")
                    || path.equals("/api/auth/captcha")
                    || path.equals("/api/health")) {
                chain.doFilter(request, response);
                return;
            }

            boolean publicPath = path.startsWith("/api/public/");
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header == null || !header.startsWith("Bearer ")) {
                if (publicPath) {
                    HeaderRequestWrapper wrapped = new HeaderRequestWrapper(request);
                    String guestId = request.getHeader("X-Guest-Id");
                    if (guestId == null || !guestId.matches("guest-[a-fA-F0-9-]{12,56}")) {
                        guestId = "guest-" + UUID.randomUUID().toString().replace("-", "").substring(0, 32);
                    }
                    wrapped.putHeader("X-Guest-Id", guestId);
                    wrapped.putHeader("X-User-Id", "");
                    wrapped.putHeader("X-Username", "");
                    if (path.equals("/api/public/consult/stream") && !allow("guest:" + guestId)) {
                        response.setStatus(429);
                        return;
                    }
                    wrapped.putHeader("X-Tenant-Id", "tenant-a");
                    wrapped.putHeader("X-Role", "GUEST");
                    wrapped.putHeader(TraceContext.HEADER, traceId);
                    response.setHeader("X-Guest-Id", guestId);
                    chain.doFilter(wrapped, response);
                    return;
                }
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            Claims claims;
            try {
                claims = JwtSupport.parse(secret, header.substring(7));
            } catch (Exception ex) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }

            String userId = claims.getSubject();
            if (!allow(userId)) {
                response.setStatus(429);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"message\":\"请求过于频繁\"}");
                return;
            }

            HeaderRequestWrapper wrapped = new HeaderRequestWrapper(request);
            wrapped.putHeader("X-User-Id", userId);
            wrapped.putHeader("X-Guest-Id", "");
            wrapped.putHeader("X-Tenant-Id", String.valueOf(claims.get("tenantId")));
            wrapped.putHeader("X-Username", String.valueOf(claims.get("username")));
            wrapped.putHeader("X-Role", String.valueOf(claims.get("role")));
            wrapped.putHeader(TraceContext.HEADER, traceId);
            chain.doFilter(wrapped, response);
        } finally {
            TraceContext.clear();
        }
    }

    private boolean allow(String userId) {
        try {
            String key = "zhiqi:rl:" + userId + ":" + (System.currentTimeMillis() / 60000);
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofMinutes(2));
            }
            return count == null || count <= limitPerMinute;
        } catch (Exception ex) {
            // Redis 短暂不可用时不把登录后的业务全部打死
            return true;
        }
    }
}
