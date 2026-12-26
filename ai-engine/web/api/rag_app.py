"""高校招生咨询平台 RAG 引擎（仅供 Java 业务服务调用）。

浏览器不能直接访问本服务。所有请求必须带内部令牌，
并且权限范围（tenant_id / kb_ids / doc_ids）由 Java 侧计算后下发。
"""

from __future__ import annotations

import json
import logging
import os
import shutil
import uuid
from pathlib import Path
from typing import Any, Dict, List, Optional

from contextvars import ContextVar

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

from config.env_loader import env_str
from processor.import_processor.main_graph import get_import_workflow
from processor.query_processor.main_graph import get_query_workflow
from utils.history_store import seed_history
from utils.sse_utils import SSEEvent, create_sse_queue, push_to_session, sse_generator
from utils.task_store import load_task, save_task
from utils.task_utils import add_done_task, clear_task, get_done_task_list, update_task_status
from utils.eureka_register import start_registration, stop_registration
from utils.vector_store import backend_name, get_vector_store

logging.basicConfig(level=logging.INFO, format="%(asctime)s - %(levelname)s - %(message)s")
logger = logging.getLogger("rag-service")
trace_id_var: ContextVar[str] = ContextVar("trace_id", default="-")

app = FastAPI(title="招生咨询 RAG 引擎", version="1.0.0")


@app.middleware("http")
async def attach_trace_id(request: Request, call_next):
    """沿用 Java 传来的追踪号，并写回响应头，方便两边对日志。"""
    trace_id = request.headers.get("X-Trace-Id") or uuid.uuid4().hex
    token = trace_id_var.set(trace_id)
    try:
        logger.info("trace=%s %s %s", trace_id, request.method, request.url.path)
        response = await call_next(request)
        response.headers["X-Trace-Id"] = trace_id
        return response
    finally:
        trace_id_var.reset(token)


@app.on_event("startup")
def on_startup() -> None:
    # 启动时预编译两张图，并尝试向 Java 单体里的 Eureka 注册
    get_import_workflow()
    get_query_workflow()
    start_registration(
        env_str("EUREKA_URL", default=""),
        env_str("RAG_SERVICE_NAME", default="rag-service"),
        env_str("RAG_HOST", default=socket_hostname()),
        int(env_str("APP_PORT", default="8000")),
    )


@app.on_event("shutdown")
def on_shutdown() -> None:
    stop_registration()


def socket_hostname() -> str:
    import socket

    return socket.gethostname()


def require_internal_token(x_internal_token: Optional[str] = Header(default=None)) -> None:
    expected = env_str("RAG_INTERNAL_TOKEN", default="")
    if not expected:
        raise HTTPException(status_code=500, detail="服务未配置 RAG_INTERNAL_TOKEN")
    if x_internal_token != expected:
        raise HTTPException(status_code=401, detail="内部令牌无效")


class IngestRequest(BaseModel):
    task_id: str
    tenant_id: str
    kb_id: str
    doc_id: str
    filename: str
    local_path: Optional[str] = None
    object_key: Optional[str] = None


class QueryRequest(BaseModel):
    query: str
    session_id: str
    tenant_id: str
    kb_ids: List[str]
    doc_ids: List[str] = Field(default_factory=list)
    history: List[Dict[str, Any]] = Field(default_factory=list)
    hyde_mode: Optional[str] = None
    structured_facts: Optional[str] = None
    is_stream: bool = True


class DeleteRequest(BaseModel):
    tenant_id: str
    doc_id: str


@app.get("/health")
def health() -> dict:
    backend = env_str("INFERENCE_BACKEND", default="siliconflow")
    return {
        "status": "ok",
        "service": "rag-service",
        "inference_backend": backend,
        "mock_mode": backend.lower() in {"mock", "demo"},
        "vector_backend": backend_name(),
        "hyde_mode": env_str("HYDE_MODE", default="auto"),
    }


@app.post("/internal/ingest", dependencies=[Depends(require_internal_token)])
def ingest(req: IngestRequest) -> dict:
    """同步执行导入图。异步、重试和死信由 Java 侧 RabbitMQ 负责。"""
    work_dir = Path(env_str("DATA_BASED_ROOT_DIR", default="./output")) / req.task_id
    work_dir.mkdir(parents=True, exist_ok=True)
    local_path = _resolve_local_file(req, work_dir)

    save_task(req.task_id, {"status": "processing", "done_list": [], "error": ""})
    update_task_status(req.task_id, "processing")
    init_state = {
        "task_id": req.task_id,
        "import_file_path": str(local_path),
        "file_dir": str(work_dir),
        "tenant_id": req.tenant_id,
        "kb_id": req.kb_id,
        "doc_id": req.doc_id,
    }
    try:
        workflow = get_import_workflow()
        last_state: Dict[str, Any] = dict(init_state)
        for event in workflow.run(init_state, stream=True):
            for node_name, update in event.items():
                add_done_task(req.task_id, node_name)
                if isinstance(update, dict):
                    last_state.update(update)
        chunk_count = int(last_state.get("chunk_count") or 0)
        if chunk_count <= 0 and req.doc_id:
            chunk_count = get_vector_store().count_by_doc(req.tenant_id, req.doc_id)
        payload = {
            "status": "completed",
            "done_list": get_done_task_list(req.task_id),
            "chunk_count": chunk_count,
            "item_name": last_state.get("item_name") or "",
            "error": "",
        }
        save_task(req.task_id, payload)
        update_task_status(req.task_id, "completed")
        return payload
    except Exception as exc:  # noqa: BLE001
        logger.exception("导入失败 task=%s", req.task_id)
        payload = {"status": "failed", "done_list": get_done_task_list(req.task_id), "error": str(exc), "chunk_count": 0}
        save_task(req.task_id, payload)
        update_task_status(req.task_id, "failed")
        raise HTTPException(status_code=500, detail=str(exc)) from exc


@app.get("/internal/tasks/{task_id}", dependencies=[Depends(require_internal_token)])
def task_status(task_id: str) -> dict:
    data = load_task(task_id) or {"status": "unknown", "done_list": [], "error": ""}
    data["task_id"] = task_id
    return data


@app.post("/internal/query", dependencies=[Depends(require_internal_token)])
def query(req: QueryRequest):
    if not req.query.strip():
        raise HTTPException(status_code=400, detail="问题不能为空")
    if not req.tenant_id or not req.kb_ids:
        raise HTTPException(status_code=400, detail="缺少租户或知识库权限范围")

    seed_history(req.session_id, req.history)
    clear_task(req.session_id)
    q = create_sse_queue(req.session_id)
    update_task_status(req.session_id, "processing", True)

    init_state = {
        "original_query": req.query,
        "session_id": req.session_id,
        "is_stream": True,
        "tenant_id": req.tenant_id,
        "kb_ids": req.kb_ids,
        "doc_ids": req.doc_ids,
        "hyde_mode": req.hyde_mode or env_str("HYDE_MODE", default="auto"),
        "history": req.history,
        "structured_facts": req.structured_facts or "",
    }

    def event_stream():
        # 先跑图，事件写入本会话队列，再按 SSE 格式吐出。
        # 这样可以复用原节点里的 progress / delta / final 推送。
        import threading

        error_box: Dict[str, str] = {}

        def run_graph():
            try:
                workflow = get_query_workflow()
                final_state: Dict[str, Any] = {}
                for event in workflow.run(init_state, stream=True):
                    # LangGraph 的 stream 事件是 {节点名: 状态增量}，不能把节点名当成状态字段
                    if isinstance(event, dict):
                        for update in event.values():
                            if isinstance(update, dict):
                                final_state.update(update)
                # 回答节点已经发过 final 时不再补一条空答案，避免前端把引用清掉
                if final_state.get("answer"):
                    push_to_session(
                        req.session_id,
                        SSEEvent.FINAL,
                        {
                            "answer": final_state.get("answer") or "",
                            "citations": final_state.get("citations") or [],
                            "refused": bool(final_state.get("refused")),
                            "status": "completed",
                        },
                    )
            except Exception as exc:  # noqa: BLE001
                logger.exception("查询失败")
                from utils.llm_errors import friendly_llm_error

                message = friendly_llm_error(exc)
                error_box["error"] = message
                # 同时发一段 delta，前端会把 delta 显示为回答内容，避免页面空白
                push_to_session(req.session_id, SSEEvent.DELTA, {"delta": message})
                push_to_session(req.session_id, SSEEvent.ERROR, {"error": message})
            finally:
                from utils.sse_utils import get_sse_queue, remove_sse_queue
                q.put({"event": SSEEvent.CLOSE, "data": {}})
                if get_sse_queue(req.session_id) is q:
                    remove_sse_queue(req.session_id)

        worker = threading.Thread(target=run_graph, daemon=True)
        worker.start()

        # 同步生成器：从队列取事件。StreamingResponse 会在线程池里迭代它。
        import queue as queue_mod
        from utils.sse_utils import _sse_pack

        sent_final = False
        yield _sse_pack("ready", {"session_id": req.session_id, "mock_mode": health()["mock_mode"]})
        while True:
            try:
                msg = q.get(timeout=1.0)
            except queue_mod.Empty:
                if not worker.is_alive() and q.empty():
                    break
                continue
            event = msg.get("event")
            data = msg.get("data") or {}
            if event == SSEEvent.CLOSE:
                break
            if event == SSEEvent.FINAL:
                if sent_final:
                    continue
                sent_final = True
            yield _sse_pack(event, data)
        worker.join(timeout=5)

    return StreamingResponse(
        event_stream(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )


@app.post("/internal/delete", dependencies=[Depends(require_internal_token)])
def delete_doc(req: DeleteRequest) -> dict:
    get_vector_store().delete_by_doc(req.tenant_id, req.doc_id)
    left = get_vector_store().count_by_doc(req.tenant_id, req.doc_id)
    return {"deleted": left == 0, "remaining_chunks": left}


def _resolve_local_file(req: IngestRequest, work_dir: Path) -> Path:
    if req.local_path:
        path = Path(req.local_path)
        if not path.exists():
            raise HTTPException(status_code=400, detail=f"本地文件不存在：{req.local_path}")
        target = work_dir / req.filename
        if path.resolve() != target.resolve():
            shutil.copyfile(path, target)
        return target

    if not req.object_key:
        raise HTTPException(status_code=400, detail="需要 local_path 或 object_key")

    from config.minio_config import minio_config
    from utils.minio_utils import get_minio_client

    target = work_dir / req.filename
    client = get_minio_client()
    client.fget_object(minio_config.bucket_name, req.object_key, str(target))
    return target


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host=env_str("APP_HOST", default="0.0.0.0"), port=int(env_str("APP_PORT", default="8000")))
