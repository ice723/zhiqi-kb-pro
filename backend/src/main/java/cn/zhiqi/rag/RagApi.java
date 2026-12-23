package cn.zhiqi.rag;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * 声明式调用 Python RAG。服务名 rag-service 由 Eureka 解析，
 * 超时、重试和熔断写在配置里，业务代码不再手写固定地址。
 * SSE 流式问答仍走 WebClient，因为 Feign 不适合长连接推流。
 */
@FeignClient(name = "rag-service", contextId = "ragApi", configuration = RagFeignConfig.class)
public interface RagApi {

    @PostMapping("/internal/ingest")
    Map<String, Object> ingest(@RequestBody Map<String, Object> body);

    @PostMapping("/internal/delete")
    Map<String, Object> delete(@RequestBody Map<String, Object> body);

    @GetMapping("/health")
    Map<String, Object> health();
}
