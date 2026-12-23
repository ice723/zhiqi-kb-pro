"""图片理解客户端不再复用大模型的 extra_body。"""
import importlib
import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


class _Capture(BaseHTTPRequestHandler):
    bodies = []

    def do_POST(self):
        n = int(self.headers.get("Content-Length") or 0)
        _Capture.bodies.append(json.loads(self.rfile.read(n) or b"{}"))
        resp = {"id": "x", "object": "chat.completion", "created": 0, "model": "m",
                "choices": [{"index": 0, "message": {"role": "assistant", "content": "图"}, "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 1, "completion_tokens": 1, "total_tokens": 2}}
        data = json.dumps(resp).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


def _reload(monkeypatch, **env):
    for k in ("LLM_API_BASE", "LLM_THINKING_STYLE", "LLM_MAX_TOKENS", "LLM_EXTRA_BODY", "VL_API_BASE", "VL_EXTRA_BODY",
              "INFERENCE_BACKEND"):
        monkeypatch.delenv(k, raising=False)
    for k, v in env.items():
        monkeypatch.setenv(k, v)
    import config.lm_config as lm
    import utils.llm_utils as lu

    importlib.reload(lm)
    importlib.reload(lu)
    lu._llm_client_cache.clear()
    return lm, lu


def test_vl_extra_body_follows_vl_address(monkeypatch):
    lm, lu = _reload(monkeypatch, LLM_API_BASE="https://api.deepseek.com", LLM_MAX_TOKENS="1024", INFERENCE_BACKEND="siliconflow")
    assert lm.lm_config.extra_body == {"thinking": {"type": "disabled"}, "max_tokens": 1024}
    assert lu._vl_extra_body() == {"enable_thinking": False}


def test_vl_request_has_no_deepseek_thinking(monkeypatch):
    server = ThreadingHTTPServer(("127.0.0.1", 0), _Capture)
    port = server.server_address[1]
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        lm, lu = _reload(
            monkeypatch,
            LLM_API_BASE=f"http://127.0.0.1:{port}/v1",
            LLM_THINKING_STYLE="deepseek",
            LLM_MAX_TOKENS="1024",
            VL_API_BASE=f"http://127.0.0.1:{port}/v1",
            VL_API_KEY="fake-vl-key",
            LLM_API_KEY="fake-llm-key",
            INFERENCE_BACKEND="siliconflow",
        )
        _Capture.bodies.clear()
        lu.get_vl_client().invoke("描述图片")
        lu.get_llm_client().invoke("你好")
    finally:
        server.shutdown()
    assert len(_Capture.bodies) == 2, "请求没有都发到本地假服务器"
    vl_body, llm_body = _Capture.bodies[0], _Capture.bodies[1]
    assert "thinking" not in vl_body
    assert "max_tokens" not in vl_body or vl_body["max_tokens"] != 1024
    assert vl_body.get("enable_thinking") is False
    # 大模型自己仍然带 DeepSeek 写法
    assert llm_body.get("thinking") == {"type": "disabled"}
