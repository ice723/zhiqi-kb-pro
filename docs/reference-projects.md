# 参考过的开源项目

设计前阅读了这些项目的 README、许可证和部分源码或示例说明。只借鉴产品结构和工程做法，没有整仓复制代码。MaxKB 是 GPL-3.0，因此只参考它公开描述的知识库模型，不引用它的源文件。

| 项目 | 地址 | 许可证 | 借鉴了什么 | 在本仓库的位置 |
|---|---|---|---|---|
| RAGFlow | https://github.com/infiniflow/ragflow | Apache-2.0 | 文档解析后切片，混合检索再重排，回答带来源引用；本地用 Docker Compose 部署。其 README 写明本地部署建议 16GB 内存，本项目按同样量级控制容器上限 | 导入图和查询图仍在 `ai-engine/processor/`；引用和拒答在 `ai-engine/processor/query_processor/nodes/g_node_answer_output.py`、`ai-engine/utils/evidence_guard.py`；Compose 在 `deploy/` |
| MaxKB | https://github.com/1Panel-dev/MaxKB | GPL-3.0 | 知识库、文档、段落分层；文档有处理状态；知识库按工作空间隔离。只看了 `apps/knowledge/models/knowledge.py` 里的公开模型，没有复制实现 | 表结构 `backend/src/main/resources/schema.sql` 中的 `kb_info`、`kb_document`；文档状态 `PENDING/PROCESSING/READY/FAILED`；租户隔离在 `PermissionService` |
| Spring AI Alibaba | https://github.com/alibaba/spring-ai-alibaba | Apache-2.0 | `examples/bailian-rag` 要求引用能对上交给模型的证据，证据不足时返回 `insufficient_evidence`。Java 侧适合做业务编排，不把已有 Python 图重写一遍 | 拒答逻辑 `ai-engine/utils/evidence_guard.py`；引用由查询图写出，Java 的 `ChatController` 只转发和落库 |
| AgentCraft | https://github.com/EvanYao826/AgentCraft | Apache-2.0（仓库 LICENSE；README 徽章仍写 MIT，以 LICENSE 文件为准） | Spring Boot 负责业务，FastAPI 负责检索和生成；请求带 traceId；本地缓存用 Caffeine，问答用 SSE 并返回引用 | `X-Trace-Id` 见 `ApiAuthFilter`、`RagClient`、`ai-engine/web/api/rag_app.py`；Caffeine 缓存在 `application.yml` 和 `PermissionService`；SSE 在 `ChatController` |
| kb-rag | https://github.com/liulangjietou/kb-rag | Apache-2.0 | Java 主服务保存业务事实，原文进 MinIO，入库异步进行；检索前先按权限收窄可见范围；提供更轻的 Compose 模式 | `DocumentController` 先写 MinIO 和 MySQL 再发消息；`PermissionService` 在调用 RAG 前计算 `kb_ids`；`deploy/docker-compose.lean.yml` |
| kb-agent | https://github.com/YANLEI0817/kb-agent | MIT | Java 与 Python 之间用 `X-Internal-Token`；调用 Python 时设置超时和熔断；无外部依赖时可降级演示；SSE 由 Java 转给前端 | `RagApi`、`RagClient`、`application.yml` 中的超时和 Resilience4j；`INFERENCE_BACKEND=mock`；`ChatController` 转发 SSE |

## 没有照搬的部分

- 没有采用 RAGFlow 当前的 Go 服务端，也没有搬它的前端。
- 没有采用 MaxKB 的 Django 代码、工作流引擎或 GPL 源文件。
- 没有把 Spring AI Alibaba 的 Graph / ReactAgent 换成现有 LangGraph。
- 没有采用 AgentCraft 的多 Agent 运营后台，也没有采用 kb-rag 的 Elasticsearch、Qdrant、Neo4j 组合。
- kb-agent 把网关单独做成 Spring WebFlux 服务。本项目 Java 已收成单体，网关职责并进入口过滤器。

这些项目的准确率、延迟和内存数字属于它们自己的环境和版本，本仓库不把那些数字写成本平台的实测结果。
