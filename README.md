# 智企知识库 RAG 平台（zhiqi-kb-pro）

面向中小团队的多租户企业知识库问答系统。业务治理在一个 Spring Boot 3 单体里，检索与生成在独立的 Python LangGraph 引擎，界面是 Vue 3。

本仓库由个人项目 [zhiqi-rag](https://gitee.com/ice0601/zhiqi-rag) 扩展而来：保留导入图、查询图、混合检索、HyDE、RRF、重排和 SSE，补上登录、租户隔离、异步入库和删除一致性。

## 现在怎么拆

| 进程 | 职责 |
|---|---|
| `backend` | 唯一的 Java 业务进程。登录、JWT、限流、知识库权限、文档、消息队列、会话都在这里。Eureka 注册中心也嵌在这个进程里 |
| `rag` | Python 引擎。导入图 / 查询图、向量检索、引用和拒答。启动后向 Eureka 注册为 `rag-service` |
| `frontend` | Vue 3 页面。Nginx 把 `/api` 转到 Java 单体 |
| MySQL / Redis / RabbitMQ / MinIO | 业务数据、缓存与锁、异步入库、原文 |
| Milvus + etcd | 只在完整模式启用，做稠密向量 + BM25 混合检索 |

Java 不再拆成网关、认证、知识库等多个服务。Python 继续单独部署，因为原来的 LangGraph 引擎就是 Python，模型编排不必搬进 Java。

浏览器只访问前端。RAG 引擎只接受带内部令牌的请求，权限范围由 Java 计算后下发。

Java 调用 Python 时用到的轻量服务化能力：

- Eureka：Python 注册，Java 按服务名发现
- OpenFeign：入库、删除、健康检查，带超时和重试
- Resilience4j：RAG 连续失败时熔断
- RabbitMQ：上传和解析分开，失败重试，超过次数进死信队列
- `X-Internal-Token`：服务间鉴权
- `X-Trace-Id`：一次请求在 Java 和 Python 日志里对得上

没有单独的网关、配置中心、Nacos、Sentinel 控制台。原因写在 [架构说明](docs/architecture.md)。

## 启动

目标环境按 Windows + Docker Desktop（WSL2 后端）、16GB 内存、无 GPU 来写。完整模式和低内存模式都给容器设了内存上限。

先安装 Docker Desktop，并确认使用 WSL2。建议在 Docker Desktop 的资源设置里给虚拟机至少 8GB 内存。

### Windows

在仓库根目录打开 PowerShell：

```powershell
# 低内存模式，建议先用这个演示
powershell -ExecutionPolicy Bypass -File .\scripts\start-lean-windows.ps1

# 完整模式
powershell -ExecutionPolicy Bypass -File .\scripts\start-windows.ps1

# 停止
powershell -ExecutionPolicy Bypass -File .\scripts\stop-windows.ps1
```

### Linux 或已进入 WSL 的终端

```bash
cd deploy
cp .env.example .env
# 没有硅基流动 Key 时保持 INFERENCE_BACKEND=mock

# 低内存
docker compose -f docker-compose.lean.yml --env-file .env up -d --build

# 完整模式
docker compose --env-file .env up -d --build
```

打开 <http://127.0.0.1:8088/>。不用 80 端口，是为了避开 Windows 上常见的端口占用。

登录时需要选择租户（甲公司 `tenant-a` 或乙公司 `tenant-b`），填写用户名、密码，并输入页面上的随机验证码。验证码由后端生成和校验，点击图片可刷新。密码由部署环境提供，不要把真实密码写进仓库。

页面若出现黄色横幅，表示当前是 **MOCK 模型模式**。

数据放在 Docker 命名卷里，不依赖 Windows 路径写法。项目目录可以放在 Windows 磁盘或 WSL 文件系统中。

## 需要哪些 Key

| 变量 | 何时需要 |
|---|---|
| 无 | MOCK 模式即可跑通登录、建库、上传 Markdown、问答、删除 |
| `SILICONFLOW_API_KEY` | 真实 Embedding / Rerank / 对话，模型与原项目一致：`BAAI/bge-m3`、`BAAI/bge-reranker-v2-m3`、`Qwen/Qwen3-8B` |
| `MINERU_API_TOKEN` | 上传 PDF 时的云端解析。Markdown 不需要 |
| `DASHSCOPE_API_KEY` | 文档含图片时的视觉摘要，以及可选联网搜索 |

把 `INFERENCE_BACKEND` 改成 `siliconflow` 并填写 Key 后，重新创建 `rag` 容器。

### 大模型改用 DeepSeek

DeepSeek 提供 OpenAI 兼容的对话接口，但不提供向量和重排模型。所以接入 DeepSeek 时，向量和重排要另外配置：`INFERENCE_BACKEND=siliconflow` 加硅基流动 Key，或者本地部署的向量/重排服务。

```bash
INFERENCE_BACKEND=siliconflow
EMBEDDING_API_KEY=        # 硅基流动 Key，只用于向量
RERANK_API_KEY=          # 硅基流动 Key，只用于重排

LLM_API_BASE=https://api.deepseek.com
LLM_API_KEY=             # DeepSeek Key
LLM_MODEL=deepseek-flash
ITEM_MODEL=deepseek-flash
```

- 思考模式默认关闭。DeepSeek 的关闭写法是 `thinking: {type: disabled}`，和硅基流动的 `enable_thinking` 不同；程序按 `LLM_API_BASE` 的域名自动选择。经过本地代理或网关转发时域名识别不到，需要设 `LLM_THINKING_STYLE=deepseek`。
- `LLM_MAX_TOKENS` 限制单次输出长度，`LLM_TIMEOUT` 是单次请求超时秒数（默认 60）。
- 大模型超时、返回空内容、Key 错误（401）、余额不足（402）时，页面会显示对应的中文提示。
- 拒答阈值：非 mock 后端默认 `REFUSAL_MIN_SCORE=0.15`，比较的是重排最高分。

## 回答下方的引用

- 提示词里每条参考资料前都有编号 [1]、[2]……，回答引用某条资料时会在句末标注编号。
- 回答里标注了 [n] 时，下方只列出被标注的资料，编号与回答一致，不会把检索到但没被引用的资料也列出来。
- 回答里一个 [n] 都没有时，保留重排分不低于拒答阈值 `REFUSAL_MIN_SCORE` 的资料；如果都低于阈值，只保留排第一的资料。
- 拒答或生成失败时不显示引用。流式返回和历史消息保存的是同一份引用。

## 测试情况（如实记录）

**MOCK 模式**只用来跑通登录、建库、上传、问答、删除等流程，回答是从资料里摘句子，**拒答不可靠**：在固定 14 题测试中，3 道资料里没有答案、本应拒答的题（团建旅游、年终奖、班车）在 MOCK 模式下都没有拒答，而是摘了一段无关内容。

**真实模型测试**：大模型用 DeepSeek `deepseek-flash`（关闭思考模式），向量和重排用硅基流动的 `BAAI/bge-m3`、`BAAI/bge-reranker-v2-m3`，向量库用本地 SQLite。

- 第一轮：3 份虚构的短制度文档（员工手册、差旅报销制度、信息安全规范，每份几百字），固定 14 题（11 道有答案、3 道应拒答）加 4 道边界题。
- 第二轮：修复引用展示后，用同样的固定 14 题复测；另外用一份约 4000 字的虚构长文档《云舟软件员工与行政管理办法》提问 8 题（6 道有答案，其中多道有相近条款容易混淆；2 道资料里没有答案）。
- 这些都是很小的样本，只说明这几次测试中的表现，不代表准确率。

**没有测过的部分**：Windows 环境、真实模型配合 Docker Compose 或 Milvus 运行（Compose 两种模式早期用 MOCK 模式启动过，见 [部署与内存](docs/deploy.md)；之后改过配置，这次测试机没有 Docker，只检查了文件语法和空配置项）、PDF 解析（MinerU）、图片理解（DashScope VL）、联网搜索。

## 主流程

1. 登录（租户、用户名、密码、验证码）
2. 新建知识库
3. 上传 Markdown，等待状态变为 `READY`
4. 提问，查看流式回答和引用
5. 删除文档，再提问应无法再引用该文档

## 测试

```bash
# Python 核心逻辑，含租户隔离
cd ai-engine
python -m pytest -q

# Java 单测，含“甲租户不能访问乙租户知识库”
cd ../backend
mvn test
```

原仓库 16 道评测题仍保留在 `ai-engine/eval/`，那是小样本，不能当成生产准确率。本次没有复跑那 12 本手册，因此 README 不引用旧的命中率数字作为本平台成绩。

## 文档

- [架构与服务边界](docs/architecture.md)
- [参考过的开源项目](docs/reference-projects.md)
- [相对原仓库改了什么](docs/changes-from-zhiqi-rag.md)
- [部署与内存](docs/deploy.md)
- [面试时怎么讲](docs/interview-notes.md)

## 未完成

- RAGAS 50 题评测未做
- 完整模式（Milvus）只在 Linux 上用 MOCK 模式跑通过主流程，还没有用真实模型测；笔记本内存不够时改用低内存模式
- PDF 解析依赖 MinerU Key，默认演示走 Markdown
- 联网搜索默认关闭
- 死信队列已建好，管理界面里的人工重放未做单独页面
- 前端未做独立的评测报告页
- 没有在真实的联想拯救者 Y7000P 上复测；启动说明按 Windows + Docker Desktop / WSL2 编写
