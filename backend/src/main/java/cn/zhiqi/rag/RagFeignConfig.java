package cn.zhiqi.rag;

import cn.zhiqi.common.TraceContext;
import feign.RequestInterceptor;
import feign.Retryer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/**
 * Feign 调用 RAG 时带上内部令牌和追踪号。浏览器拿不到这个令牌。
 */
public class RagFeignConfig {

    @Bean
    public RequestInterceptor ragRequestInterceptor(
            @Value("${zhiqi.rag-internal-token}") String token
    ) {
        return template -> {
            template.header("X-Internal-Token", token);
            String traceId = TraceContext.get();
            if (traceId != null && !traceId.isBlank()) {
                template.header(TraceContext.HEADER, traceId);
            }
        };
    }

    @Bean
    public Retryer ragRetryer() {
        // 间隔 200ms 起，最多 3 次。只重试连接失败这类可恢复错误。
        return new Retryer.Default(200, 1000, 3);
    }
}
