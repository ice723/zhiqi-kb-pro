# 架构与服务边界

## 调用关系

```text
浏览器
  -> frontend (Nginx, 主机端口 8088)
    -> backend  Spring Boot 单体
         过滤器：JWT、限流、写入身份头和追踪号
         登录（含验证码） / 知识库 / 文档 / 会话
         -> RabbitMQ     异步入库
         -> Eureka       发现 rag-service
         -> rag-service  导入、检索、删除向量
         -> MySQL / Redis / MinIO
```

Java 侧只有一个业务进程。包按职责分开：`auth` 登录，`kb` 知识库与问答，`rag` 声明式客户端，`common` 放 JWT、过滤器和追踪号。

## 为什么 Java 收成单体

登录、权限、文档和会话都要读同一套 MySQL，并且每次问答都要先做权限判断。拆成多个 Java 服务后，这些调用变成网络往返，学生电脑上还要多跑几个 JVM。当前规模下，单体更容易讲清楚，也更省内存。

原来独立网关做的 JWT 校验和限流，现在放在单体入口过滤器 `ApiAuthFilter`。浏览器仍然不能直接改 `X-User-Id`：过滤器会按令牌重写这些头。

## Java 和 Python 之间留下了哪些服务化能力

Python RAG 继续独立，所以两边需要一条说得清的服务边界。留下的都是这条边界上真正用到的能力：

| 能力 | 放在哪里 | 为什么需要 |
|---|---|---|
| 服务注册与发现 | Eureka 嵌在 Java 单体内；Python 用 `utils/eureka_register.py` 注册 | Java 按 `rag-service` 找实例，不必把地址写死在业务代码里 |
| 声明式 HTTP 客户端 | `rag/RagApi.java`，OpenFeign | 入库、删除、健康检查的路径和超时集中配置 |
| 超时与重试 | Feign 连接 3 秒、读取 120 秒；Feign Retryer 最多 3 次 | RAG 偶发连不上时，入库消费者可以再试 |
| 熔断 | Resilience4j，实例名 `rag-service` | RAG 连续失败时快速失败，避免把 Java 线程一直堵在下游 |
| 消息队列 | RabbitMQ，`RabbitConfig` / `IngestConsumer` | 上传接口马上返回，解析在后台做；失败重试，超过 3 次进死信队列 |
| 服务间鉴权 | `X-Internal-Token` | 浏览器拿不到这个令牌，RAG 拒绝没有令牌的内部接口 |
| 追踪号 | `X-Trace-Id` | 过滤器生成或沿用，Feign、WebClient、Rabbit 消息和 Python 日志都带上 |

流式问答没有走 Feign。Feign 适合一次请求一次响应，SSE 是长时间推流，所以 `RagClient.streamQuery` 用 WebClient，并先向注册中心解析地址。

注册中心暂时找不到实例时，客户端回退到 `RAG_BASE_URL`。这是为了启动顺序和本地调试，不代替服务发现。

## 故意没加的部分

- **独立网关**：对外只有一个 Java 进程，Nginx 只负责静态页和反向代理。再加一层网关没有新的路由工作。
- **独立配置中心**：配置项不多，环境变量和 `application.yml` 足够。密钥不进仓库。
- **独立 Eureka 进程**：注册中心嵌在单体里，少一个 JVM，16GB 笔记本更宽裕。
- **Nacos、Sentinel 控制台、Seata、SkyWalking**：当前只有 Java 和 Python 两个应用进程，这些组件的运维成本高于收益。熔断用进程内的 Resilience4j。
- **把 LangGraph 搬到 Java**：原引擎已经在 Python 里跑通，Spring AI Alibaba 只借鉴“引用必须能对上证据、证据不足就拒答”的做法。

## 权限怎么传到检索

1. 过滤器校验 JWT，写入 `X-User-Id`、`X-Tenant-Id`、`X-Role`。
2. 业务代码再查用户是否仍属于该租户，并检查知识库 ACL。
3. 调用 RAG 时带上内部令牌，以及 `tenant_id`、`kb_ids`。
4. RAG 检索表达式强制包含这些字段。缺少租户或知识库范围时直接拒绝。

浏览器即使伪造 `kb_id`，也过不了 ACL；RAG 也不接受浏览器直连。

## 入库

上传文件先写入 MinIO 和 MySQL（状态 `PENDING`），再发 RabbitMQ。消息里带上追踪号。消费者加 Redis 锁，调用 RAG 导入图。失败会重试，超过次数进入死信队列。同一知识库相同 MD5 的文件直接返回已有记录，避免重复入库。

## 删除

先把 MySQL 文档标成已删除，列表和检索立刻看不到。然后删向量和 MinIO 对象。任一步失败写入补偿表，定时任务重试。这是最终一致，不是跨库事务。

## 问答

Java 把会话历史和权限范围发给 RAG。RAG 跑查询图，SSE 返回进度、增量和最终答案。答案带引用编号。重排最高分过低时拒答。
