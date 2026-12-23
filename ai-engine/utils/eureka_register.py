"""把 RAG 服务注册到 Java 单体里的 Eureka。

只用标准库发 HTTP，避免再引入一套 Python 微服务框架。
注册失败不会阻止 RAG 启动：Java 侧仍可用 RAG_BASE_URL 回退。
"""

from __future__ import annotations

import json
import logging
import socket
import threading
import time
import urllib.error
import urllib.request
from typing import Optional

logger = logging.getLogger("rag-service")

_stop = threading.Event()
_thread: Optional[threading.Thread] = None


def _local_ip() -> str:
    hostname = socket.gethostname()
    try:
        return socket.gethostbyname(hostname)
    except OSError:
        return "127.0.0.1"


def _request(method: str, url: str, payload: Optional[dict] = None) -> int:
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Accept", "application/json")
    if payload is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=5) as resp:
            return int(resp.status)
    except urllib.error.HTTPError as exc:
        return int(exc.code)


def register_once(eureka_url: str, app_name: str, host: str, port: int, instance_id: str) -> bool:
    base = eureka_url.rstrip("/")
    ip = _local_ip()
    body = {
        "instance": {
            "instanceId": instance_id,
            "hostName": host,
            "app": app_name.upper(),
            "ipAddr": ip,
            "status": "UP",
            "port": {"$": port, "@enabled": "true"},
            "securePort": {"$": 443, "@enabled": "false"},
            "dataCenterInfo": {
                "@class": "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo",
                "name": "MyOwn",
            },
            "leaseInfo": {
                "renewalIntervalInSecs": 30,
                "durationInSecs": 90,
            },
            "homePageUrl": f"http://{host}:{port}/",
            "statusPageUrl": f"http://{host}:{port}/health",
            "healthCheckUrl": f"http://{host}:{port}/health",
            "vipAddress": app_name,
            "secureVipAddress": app_name,
        }
    }
    status = _request("POST", f"{base}/apps/{app_name.upper()}", body)
    if status in {200, 204}:
        logger.info("已向 Eureka 注册 %s -> %s:%s", app_name, host, port)
        return True
    logger.warning("Eureka 注册失败 status=%s url=%s", status, base)
    return False


def renew_once(eureka_url: str, app_name: str, instance_id: str) -> bool:
    base = eureka_url.rstrip("/")
    status = _request("PUT", f"{base}/apps/{app_name.upper()}/{instance_id}")
    return status in {200, 204}


def _loop(eureka_url: str, app_name: str, host: str, port: int) -> None:
    instance_id = f"{host}:{app_name}:{port}"
    registered = False
    while not _stop.is_set():
        try:
            if not registered:
                registered = register_once(eureka_url, app_name, host, port, instance_id)
            elif not renew_once(eureka_url, app_name, instance_id):
                registered = False
        except Exception as exc:  # noqa: BLE001
            registered = False
            logger.warning("Eureka 心跳失败: %s", exc)
        _stop.wait(20 if registered else 5)


def start_registration(eureka_url: str, app_name: str, host: str, port: int) -> None:
    global _thread
    if not eureka_url:
        logger.info("未配置 EUREKA_URL，跳过服务注册")
        return
    _stop.clear()
    _thread = threading.Thread(
        target=_loop,
        args=(eureka_url, app_name, host, port),
        name="eureka-register",
        daemon=True,
    )
    _thread.start()


def stop_registration() -> None:
    _stop.set()
