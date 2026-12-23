# 部署与内存

## 目标机器

按联想拯救者 Y7000P 2024、大概率 Windows、16GB 内存、无独立推理需求来准备。具体 CPU 和内存条没有在这台机器上核对过。

需要：

- Docker Desktop，后端选 WSL2
- Docker Compose v2
- 建议给 Docker 虚拟机至少 8GB 内存。16GB 笔记本上，系统和浏览器还要留余量

不需要 GPU。MOCK 模式和硅基流动接口都在 CPU 上跑业务进程，模型计算在远端或本地模拟。

## 两种 Compose

- `deploy/docker-compose.lean.yml`：无 Milvus，向量检索用 SQLite。容器内存上限合计约 3.5GB。适合先演示主流程。
- `deploy/docker-compose.yml`：加上 etcd + Milvus 2.5，走稠密向量 + BM25。容器内存上限合计约 6GB。

两种模式都只有一个 Java 进程、一个 Python 进程、前端和中间件。

对外端口是 `8088`，避免和 Windows 上的 80 端口冲突。数据使用命名卷，不写死盘符路径。

## Windows 启动

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-lean-windows.ps1
```

完整模式把脚本换成 `start-windows.ps1`。停止用 `stop-windows.ps1`。

如果 PowerShell 提示无法运行脚本，上面的命令已经带了 `-ExecutionPolicy Bypass`，只影响这一次执行。

## MinIO 镜像

本仓库编写环境里拉取官方 `minio/minio` 被拒绝，所以默认镜像是兼容的 `pgsty/minio:latest`。如果自己的 Docker Hub 能拉官方镜像，可以在 `deploy/.env` 里改：

```text
MINIO_IMAGE=minio/minio:latest
```

## 内存

启动后的实测数字写在本节下方。测量方法：`docker stats --no-stream`，把各容器内存加总。这是容器占用，不是整机全部进程，也不包含 Docker Desktop 虚拟机自身开销。

2026-12-23 在本次验证环境启动低内存模式后，用 `docker stats --no-stream` 测到的容器内存如下。这是该 Linux 验证机上的一次读数，不是联想拯救者笔记本上的实测，也不包含 Docker Desktop / WSL2 虚拟机自身开销。

| 容器 | 内存 |
|---|---|
| rag | 170.8 MiB |
| backend | 348.8 MiB |
| rabbitmq | 149.6 MiB |
| mysql | 164.3 MiB |
| minio | 49.6 MiB |
| redis | 6.4 MiB |
| frontend | 4.4 MiB |
| 合计 | 约 893.9 MiB |

同一次验证里，完整模式启动并跑通主流程后的读数如下。Milvus 当时几乎是空库，数据变多后它的内存会上升。这仍然不是联想拯救者笔记本上的实测。

| 容器 | 内存 |
|---|---|
| backend | 388.0 MiB |
| rag | 180.7 MiB |
| mysql | 153.2 MiB |
| milvus | 147.6 MiB |
| rabbitmq | 125.1 MiB |
| minio | 72.1 MiB |
| etcd | 14.1 MiB |
| frontend | 4.5 MiB |
| redis | 3.4 MiB |
| 合计 | 约 1.09 GiB |

## 常见问题

- 首次构建要下载 Maven 与 npm 依赖，时间较长。
- 8088 被占用时，改 `frontend` 的端口映射。
- MOCK 模式不访问外网模型接口。
- 修改 `.env` 后需要重新创建相关容器。
- WSL2 里如果 `docker` 命令不可用，先确认 Docker Desktop 已启动，并且设置里打开了对应发行版的集成。
