# 高校招生咨询平台

面向考生和家长的高校招生咨询系统。Java Spring Boot 负责登录、权限、专业、计划、分数、公告、留言和会话；独立的 Python 服务负责招生资料入库、混合检索、重排、流式回答、引用和拒答。界面是 Vue 3。

平台是通用招生咨询系统，不是某一所学校的官方网站。结构化数据来自公开招生查询结果，来源记录在业务库和管理后台，详见 [数据来源](docs/data-sources.md)。

## 功能

前台：
- 招生首页、专业介绍、招生计划、历年分数、公告、常见问题
- 留言咨询与回复查看
- 智能咨询：流式回答、引用卡片、会话历史；资料不足时说明未收录并引导留言
- 问到分数线或计划人数时，由 Java 查询结构化表，再交给 Python 组织回答

后台：
- 维护专业、招生计划、分数线、公告、常见问题
- 查看并回复留言
- 管理招生资料库

登录保留账号、密码和验证码，并区分管理员与考生。

## 架构

| 进程 | 职责 |
|---|---|
| `backend` | Spring Boot 单体。登录、JWT、招生业务、知识库权限、文档、消息队列、会话 |
| `rag` | Python 引擎。导入图 / 查询图、向量检索、引用和拒答 |
| `frontend` | Vue 3 页面。前台顶部导航，后台侧栏 |
| MySQL / Redis / RabbitMQ / MinIO | 业务数据、验证码、异步入库、原文 |

浏览器只访问前端。RAG 引擎只接受带内部令牌的请求。

真实模型接入方式：
- 对话：DeepSeek
- 向量和重排：硅基流动 `BAAI/bge-m3`、`BAAI/bge-reranker-v2-m3`

Key 只通过环境变量提供，不要写入代码、配置样例或文档。

## 本地启动

需要 MySQL、Redis、RabbitMQ、MinIO，以及 JDK 17+、Maven、Python 3.11+、Node 22。

```bash
# 后端
cd backend
export ADMIN_PASSWORD=...   # 自行设置，不要提交
export USER_PASSWORD=...
mvn spring-boot:run

# RAG。启动前在终端配置下文列出的模型环境变量
cd ../ai-engine
export INFERENCE_BACKEND=siliconflow
export VECTOR_BACKEND=local
export RAG_INTERNAL_TOKEN=change-me-internal-token
python -m web.api.rag_app

# 前端
cd ../frontend
npm install
npm run dev
```

打开前端开发地址后，可先浏览前台页面。管理员账号为 `admin`，考生账号为 `student`，密码由上述环境变量提供。

接入真实模型时：

```bash
INFERENCE_BACKEND=siliconflow
EMBEDDING_API_KEY=          # 硅基流动，只用于向量
RERANK_API_KEY=             # 硅基流动，只用于重排
LLM_API_BASE=https://api.deepseek.com
LLM_API_KEY=                # DeepSeek
LLM_MODEL=deepseek-flash
```

## 测试

```bash
cd ai-engine && python -m pytest -q
cd ../backend && mvn test
```

本轮本地回归通过 22 项 Java 测试和 36 项 Python 测试。另用 DeepSeek 对话和硅基流动向量、重排服务核对实际回答。

- 在同一会话查询 2025 年重庆历史类工商管理计划，再追问 2026 年。当前收录记录依次为 109 人和 121 人，核对回答和引用的年份与人数。
- 查询 2023 年重庆物理类电气类，核对最低分 426 和最低位次 77407。
- 查询未收录的省份或年份，检查是否提示资料不足、引导留言，并且不附无关引用。

以上数值对应本轮验收时的公开记录。管理员更新数据后以相应年度的实际记录为准。
