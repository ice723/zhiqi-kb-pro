"""思考模式开关在不同平台的写法，以及请求里实际带上的参数。"""
import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from config.lm_config import build_extra_body, thinking_style


def test_thinking_style_by_host():
    assert thinking_style("https://api.deepseek.com") == "deepseek"
    assert thinking_style("https://api.deepseek.com/v1") == "deepseek"
    assert thinking_style("https://api.siliconflow.cn/v1") == "enable_thinking"
    # 域名里只是包含 deepseek 字样的其他平台，不应误判
    assert thinking_style("https://deepseek.example.com/v1") == "enable_thinking"
    assert thinking_style("https://api.deepseek.com", "enable_thinking") == "enable_thinking"
    assert thinking_style("https://api.siliconflow.cn/v1", "deepseek") == "deepseek"


def test_build_extra_body():
    assert build_extra_body("https://api.deepseek.com", False) == {"thinking": {"type": "disabled"}}
    assert build_extra_body("https://api.deepseek.com", True) == {"thinking": {"type": "enabled"}}
    assert build_extra_body("https://api.siliconflow.cn/v1", False) == {"enable_thinking": False}
    assert build_extra_body("https://api.deepseek.com", False, explicit={"foo": 1}) == {"foo": 1}


class _Capture(BaseHTTPRequestHandler):
    bodies = []

    def do_POST(self):
        n = int(self.headers.get("Content-Length") or 0)
        body = json.loads(self.rfile.read(n) or b"{}")
        _Capture.bodies.append(body)
        if body.get("stream"):
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.end_headers()
            chunk = {"id": "x", "object": "chat.completion.chunk", "created": 0, "model": "m",
                     "choices": [{"index": 0, "delta": {"role": "assistant", "content": "好"}, "finish_reason": None}]}
            end = {"id": "x", "object": "chat.completion.chunk", "created": 0, "model": "m",
                   "choices": [{"index": 0, "delta": {}, "finish_reason": "stop"}]}
            self.wfile.write(f"data: {json.dumps(chunk)}\n\ndata: {json.dumps(end)}\n\ndata: [DONE]\n\n".encode())
            return
        resp = {"id": "x", "object": "chat.completion", "created": 0, "model": "m",
                "choices": [{"index": 0, "message": {"role": "assistant", "content": "{\"ok\": true}"}, "finish_reason": "stop"}],
                "usage": {"prompt_tokens": 1, "completion_tokens": 1, "total_tokens": 2}}
        data = json.dumps(resp).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


def test_request_carries_deepseek_thinking_and_max_tokens(monkeypatch):
    server = ThreadingHTTPServer(("127.0.0.1", 0), _Capture)
    port = server.server_address[1]
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        monkeypatch.setenv("INFERENCE_BACKEND", "local_gpu")
        monkeypatch.setenv("LLM_API_BASE", f"http://127.0.0.1:{port}")
        monkeypatch.setenv("LLM_API_KEY", "fake")
        monkeypatch.setenv("LLM_MODEL", "deepseek-flash")
        monkeypatch.setenv("LLM_THINKING_STYLE", "deepseek")
        monkeypatch.setenv("LLM_MAX_TOKENS", "321")
        monkeypatch.delenv("LLM_EXTRA_BODY", raising=False)
        monkeypatch.delenv("LLM_ENABLE_THINKING", raising=False)

        import importlib
        import config.lm_config as lm
        import utils.llm_utils as lu
        importlib.reload(lm)
        monkeypatch.setattr(lu, "lm_config", lm.lm_config)
        lu._llm_client_cache.clear()
        _Capture.bodies.clear()

        client = lu.get_llm_client()
        list(client.stream("你好"))
        lu.get_llm_client(json_model=True).invoke("给我 JSON")
        assert len(_Capture.bodies) == 2
        for body in _Capture.bodies:
            assert body.get("thinking") == {"type": "disabled"}
            assert "enable_thinking" not in body
            assert body.get("max_tokens") == 321 or body.get("max_completion_tokens") == 321
        lu._llm_client_cache.clear()
    finally:
        server.shutdown()
