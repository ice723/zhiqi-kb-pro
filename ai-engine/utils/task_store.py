"""任务进度存储。

优先写 Redis，这样多进程或重启后仍能查到导入进度。
没有 Redis 时退回进程内存，仅适合单进程本地调试。
"""

from __future__ import annotations

import json
import logging
import os
import threading
from typing import Any, Dict, Optional

logger = logging.getLogger(__name__)

_lock = threading.Lock()
_memory: Dict[str, Dict[str, Any]] = {}
_redis = None
_redis_failed = False


def _client():
    global _redis, _redis_failed
    if _redis_failed:
        return None
    if _redis is not None:
        return _redis
    url = (os.getenv("REDIS_URL") or "").strip()
    if not url:
        return None
    try:
        import redis

        _redis = redis.Redis.from_url(url, decode_responses=True)
        _redis.ping()
        logger.info("任务进度已接入 Redis")
        return _redis
    except Exception as exc:  # noqa: BLE001
        logger.warning("Redis 不可用，任务进度退回进程内存：%s", exc)
        _redis_failed = True
        return None


def _key(task_id: str) -> str:
    return f"zhiqi:task:{task_id}"


def save_task(task_id: str, payload: Dict[str, Any], ttl: int = 86400) -> None:
    client = _client()
    if client is not None:
        client.setex(_key(task_id), ttl, json.dumps(payload, ensure_ascii=False))
        return
    with _lock:
        _memory[task_id] = payload


def load_task(task_id: str) -> Optional[Dict[str, Any]]:
    client = _client()
    if client is not None:
        raw = client.get(_key(task_id))
        return json.loads(raw) if raw else None
    with _lock:
        data = _memory.get(task_id)
        return dict(data) if data else None
