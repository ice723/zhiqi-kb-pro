package cn.zhiqi.kb;

import cn.zhiqi.common.TraceContext;
import cn.zhiqi.rag.RagApi;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 对业务层暴露 RAG 能力。
 * 入库、删除、健康检查优先走 OpenFeign 和服务发现；
 * 注册中心暂时没有实例时，回退到 RAG_BASE_URL，避免启动顺序把演示卡死。
 * SSE 流式问答走 WebClient，因为 Feign 不适合长连接推流。
 */
@Component
public class RagClient {
    private static final Logger log = LoggerFactory.getLogger(RagClient.class);

    private final RagApi ragApi;
    private final DiscoveryClient discoveryClient;
    private final CircuitBreaker circuitBreaker;
    private final String fallbackBaseUrl;
    private final String token;
    private final String serviceId;

    public RagClient(
            RagApi ragApi,
            DiscoveryClient discoveryClient,
            CircuitBreakerRegistry circuitBreakerRegistry,
            @Value("${zhiqi.rag-base-url}") String fallbackBaseUrl,
            @Value("${zhiqi.rag-internal-token}") String token,
            @Value("${zhiqi.rag-service-id:rag-service}") String serviceId
    ) {
        this.ragApi = ragApi;
        this.discoveryClient = discoveryClient;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker("rag-service");
        this.fallbackBaseUrl = fallbackBaseUrl;
        this.token = token;
        this.serviceId = serviceId;
    }

    public Map<String, Object> ingest(IngestMessage msg) {
        Map<String, Object> body = Map.of(
                "task_id", msg.taskId(),
                "tenant_id", msg.tenantId(),
                "kb_id", msg.kbId(),
                "doc_id", msg.docId(),
                "filename", msg.filename(),
                "object_key", msg.objectKey()
        );
        return circuitBreaker.executeSupplier(() -> {
            try {
                return ragApi.ingest(body);
            } catch (Exception ex) {
                log.warn("Feign 入库失败，改用回退地址: {}", ex.getMessage());
                return postJson("/internal/ingest", body, Duration.ofSeconds(120));
            }
        });
    }

    public Map<String, Object> deleteDoc(String tenantId, String docId) {
        Map<String, Object> body = Map.of("tenant_id", tenantId, "doc_id", docId);
        return circuitBreaker.executeSupplier(() -> {
            try {
                return ragApi.delete(body);
            } catch (Exception ex) {
                log.warn("Feign 删除失败，改用回退地址: {}", ex.getMessage());
                return postJson("/internal/delete", body, Duration.ofSeconds(30));
            }
        });
    }

    public Map<String, Object> health() {
        return circuitBreaker.executeSupplier(() -> {
            try {
                return ragApi.health();
            } catch (Exception ex) {
                log.warn("Feign 健康检查失败，改用回退地址: {}", ex.getMessage());
                return WebClient.builder().baseUrl(resolveBaseUrl()).build()
                        .get()
                        .uri("/health")
                        .retrieve()
                        .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {
                        })
                        .block(Duration.ofSeconds(5));
            }
        });
    }

    public Flux<String> streamQuery(Map<String, Object> body) {
        String traceId = TraceContext.get();
        return Flux.defer(() -> {
            circuitBreaker.acquirePermission();
            long start = System.nanoTime();
            WebClient client = WebClient.builder().baseUrl(resolveBaseUrl()).build();
            return client.post()
                    .uri("/internal/query")
                    .header("X-Internal-Token", token)
                    .header(TraceContext.HEADER, traceId == null ? "" : traceId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToFlux(String.class)
                    .timeout(Duration.ofSeconds(180))
                    .doOnComplete(() -> circuitBreaker.onSuccess(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS))
                    .doOnError(error -> circuitBreaker.onError(
                            System.nanoTime() - start,
                            java.util.concurrent.TimeUnit.NANOSECONDS,
                            error
                    ));
        });
    }

    String resolveBaseUrl() {
        try {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceId);
            if (instances != null && !instances.isEmpty()) {
                return instances.get(0).getUri().toString();
            }
        } catch (Exception ignored) {
            // 注册中心尚未就绪时走固定回退地址
        }
        return fallbackBaseUrl;
    }

    private Map<String, Object> postJson(String path, Map<String, Object> body, Duration timeout) {
        String traceId = TraceContext.get();
        return WebClient.builder().baseUrl(resolveBaseUrl()).build()
                .post()
                .uri(path)
                .header("X-Internal-Token", token)
                .header(TraceContext.HEADER, traceId == null ? "" : traceId)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {
                })
                .block(timeout);
    }
}
