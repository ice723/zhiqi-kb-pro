package cn.zhiqi.auth;

import cn.zhiqi.common.JwtSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final JdbcTemplate jdbc;
    private final CaptchaService captchaService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String secret;
    private final long ttlSeconds;

    public AuthController(
            JdbcTemplate jdbc,
            CaptchaService captchaService,
            @Value("${zhiqi.jwt-secret}") String secret,
            @Value("${zhiqi.jwt-ttl-seconds:86400}") long ttlSeconds
    ) {
        this.jdbc = jdbc;
        this.captchaService = captchaService;
        this.secret = secret;
        this.ttlSeconds = ttlSeconds;
    }

    public record LoginRequest(
            String tenantCode,
            String username,
            String password,
            String captchaId,
            String captchaCode
    ) {
    }

    @GetMapping("/captcha")
    public Map<String, Object> captcha() {
        try {
            CaptchaService.Challenge challenge = captchaService.issue();
            return Map.of(
                    "captchaId", challenge.captchaId(),
                    "image", challenge.image(),
                    "expiresInSeconds", challenge.expiresInSeconds()
            );
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "验证码暂时不可用");
        }
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody LoginRequest req) {
        if (req == null || req.username() == null || req.password() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写用户名和密码");
        }
        String tenantCode = req.tenantCode() == null || req.tenantCode().isBlank() ? "tenant-a" : req.tenantCode();
        if (req.captchaId() == null || req.captchaId().isBlank()
                || req.captchaCode() == null || req.captchaCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写验证码");
        }
        boolean captchaOk;
        try {
            captchaOk = captchaService.consume(req.captchaId(), req.captchaCode());
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "验证码暂时不可用");
        }
        if (!captchaOk) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "验证码不正确或已失效");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, tenant_id, username, password_hash, display_name, role_code FROM sys_user WHERE tenant_id=? AND username=?",
                tenantCode, req.username()
        );
        if (rows.isEmpty() || !encoder.matches(req.password(), String.valueOf(rows.get(0).get("password_hash")))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码不正确");
        }
        Map<String, Object> user = rows.get(0);
        String token = JwtSupport.issue(
                secret,
                String.valueOf(user.get("id")),
                String.valueOf(user.get("tenant_id")),
                String.valueOf(user.get("username")),
                String.valueOf(user.get("role_code")),
                ttlSeconds
        );
        return Map.of(
                "token", token,
                "userId", user.get("id"),
                "tenantId", user.get("tenant_id"),
                "username", user.get("username"),
                "displayName", user.get("display_name"),
                "role", user.get("role_code")
        );
    }

    @GetMapping("/me")
    public Map<String, Object> me(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId
    ) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, tenant_id, username, display_name, role_code FROM sys_user WHERE id=? AND tenant_id=?",
                userId, tenantId
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户不存在");
        }
        return rows.get(0);
    }
}
