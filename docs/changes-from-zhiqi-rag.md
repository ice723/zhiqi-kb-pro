# 相对 zhiqi-rag 改了什么

原仓库是单进程 FastAPI + 单页前端。本平台把它收成 `ai-engine/`，目录仍保留 `config/`、`processor/`、`utils/`、`web/`、`eval/`。

## 核对过的原问题

| 原问题 | 处理 |
|---|---|
| 每次请求都重新编译 LangGraph | 改为进程内单例 `get_query_workflow()` / `get_import_workflow()` |
| 任务和 SSE 状态在进程内存 | 任务进度优先写 Redis；问答改为一次请求内直接流式返回，不再依赖“先 /query 再 /stream”的内存队列跨请求配对 |
| `b_node_pdf_to_md.py` 用 Path 真假判断文件是否存在 | 改为 `exists()` |
| `a_node_item_name_confirm.py` 硬编码“先生，你是想想问…” | 删除该话术。对不上主体时不再拒答，改为在已授权知识库内检索，以支持制度 / FAQ |
| README 写联网结果进入 RRF，代码实际在重排阶段合并 | 文档和注释改为与代码一致：RRF 只融合向量与 HyDE，联网结果在重排前并入 |

## 复用的部分

- 导入图节点顺序：入口 → PDF 转 Markdown → 图片处理 → 切片 → 主体识别 → 向量化 → 入库
- 查询图：主体确认 → 向量检索 / HyDE / 联网 → RRF → 重排 → 生成
- 硅基流动推理客户端和指数退避
- Milvus 2.5 稠密向量 + 服务端 BM25（完整模式）

## 替换或新增

| 原做法 | 现在 | 原因 |
|---|---|---|
| MongoDB 存会话 | MySQL，由 Java 单体保存 | 少一个中间件，权限和会话在同一业务库 |
| 以 MinIO 文件列表当资料清单 | MySQL 文档表是事实来源 | 入库失败不会被显示成可用 |
| 无租户字段 | 切片带 `tenant_id` / `kb_id` / `doc_id` | 多租户隔离和按文档删除 |
| 必须有硅基流动 Key | 增加 MOCK 推理后端 | 无 Key 也能演示 |
| 只有 Milvus | 低内存模式增加本地 SQLite 向量库 | 学生电脑内存不够时仍能跑通主流程。完整模式仍用 Milvus |
| 原单页 JS | Vue 3 + TypeScript | 按本次要求重做界面 |

## 评测口径

原 `eval/README.md` 记录的是当时 12 本手册、16 题、`local_gpu` 环境的结果。那是小样本。本仓库保留题库，但没有把那些数字写成本平台的实测成绩。
