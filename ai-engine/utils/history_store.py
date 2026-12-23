"""会话历史存储。

原项目把对话写在 MongoDB。本平台把会话历史收口到 Java 侧 MySQL，
Python 查询图只通过本模块读写「本轮请求带来的历史」，避免再维护一套 Mongo。

默认实现是进程内字典，并由 FastAPI 在每次查询前注入 Java 传来的 history。
这样重启会丢 Python 侧缓存，但权威数据仍在 MySQL。
"""

from __future__ import annotations

import threading
import time
from typing import Any, Dict, List, Optional

_lock = threading.Lock()
_sessions: Dict[str, List[Dict[str, Any]]] = {}


def seed_history(session_id: str, history: Optional[List[Dict[str, Any]]]) -> None:
    with _lock:
        _sessions[session_id] = list(history or [])


def get_recent_messages(session_id: str, limit: int = 10) -> List[Dict[str, Any]]:
    with _lock:
        items = list(_sessions.get(session_id) or [])
    return items[-limit:]


def save_chat_message(
    session_id: str,
    role: str,
    text: str,
    rewritten_query: str = "",
    item_names: Optional[List[str]] = None,
    image_urls: Optional[List[str]] = None,
    message_id: Optional[str] = None,
) -> str:
    mid = message_id or f"{session_id}-{int(time.time() * 1000)}-{role}"
    record = {
        "_id": mid,
        "session_id": session_id,
        "role": role,
        "text": text or "",
        "rewritten_query": rewritten_query or "",
        "item_names": item_names or [],
        "image_urls": image_urls or [],
        "ts": time.time(),
    }
    with _lock:
        bucket = _sessions.setdefault(session_id, [])
        # 同一 message_id 重复写入时覆盖，兼容原节点「先占位再更新」的写法
        for idx, old in enumerate(bucket):
            if old.get("_id") == mid:
                bucket[idx] = record
                return mid
        bucket.append(record)
    return mid


def update_message_item_names(message_ids: List[str], item_names: List[str]) -> None:
    id_set = set(message_ids)
    with _lock:
        for bucket in _sessions.values():
            for msg in bucket:
                if str(msg.get("_id")) in id_set:
                    msg["item_names"] = list(item_names)


def clear_history(session_id: str) -> int:
    with _lock:
        items = _sessions.pop(session_id, [])
    return len(items)


def get_history_messages(session_id: str, limit: int = 50) -> List[Dict[str, Any]]:
    return get_recent_messages(session_id, limit=limit)
