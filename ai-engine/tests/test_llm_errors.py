"""大模型异常时的中文提示、空回答提示、拒答时不带引用。"""
from utils.llm_errors import EMPTY_ANSWER_TEXT, friendly_llm_error


class _Err(Exception):
    def __init__(self, msg, status_code=None):
        super().__init__(msg)
        if status_code is not None:
            self.status_code = status_code


class APITimeoutError(Exception):
    pass


def test_friendly_messages():
    assert "401" in friendly_llm_error(_Err("Error code: 401 - Authentication Fails", 401))
    assert "余额不足" in friendly_llm_error(_Err("Error code: 402 - Insufficient Balance", 402))
    assert "429" in friendly_llm_error(_Err("rate limited", 429))
    assert "超时" in friendly_llm_error(APITimeoutError("Request timed out."))
    assert "不可用" in friendly_llm_error(_Err("Error code: 500 - Internal Server Error", 500))
    # 不把英文原文直接给用户
    assert "Authentication Fails" not in friendly_llm_error(_Err("Error code: 401 - Authentication Fails", 401))


def test_refusal_final_event_has_no_citations(monkeypatch):
    from processor.query_processor.nodes import g_node_answer_output as g

    pushed = []
    monkeypatch.setattr(g, "push_to_session", lambda sid, ev, data: pushed.append((ev, data)))
    monkeypatch.setattr(g, "save_chat_message", lambda *a, **k: None)
    monkeypatch.setattr(g, "add_done_task", lambda *a, **k: None)
    state = {
        "session_id": "s1",
        "is_stream": True,
        "original_query": "公司每年组织几次团建旅游？",
        "reranked_docs": [{"content": "公司实行弹性工作制。", "score": 0.001, "source": "local", "chunk_id": 1}],
    }
    out = g.NodeAnswerOutput().process(state)
    assert out["refused"] is True
    finals = [d for ev, d in pushed if "answer" in d]
    assert finals and all(d["citations"] == [] for d in finals)
    assert out["citations"] == []


def _run_with_stream(monkeypatch, stream_fn):
    from processor.query_processor.nodes import g_node_answer_output as g

    pushed = []
    monkeypatch.setattr(g, "push_to_session", lambda sid, ev, data: pushed.append((ev, data)))
    monkeypatch.setattr(g, "save_chat_message", lambda *a, **k: None)
    monkeypatch.setattr(g, "add_done_task", lambda *a, **k: None)

    class Fake:
        def stream(self, prompt):
            return stream_fn()

    monkeypatch.setattr(g, "get_llm_client", lambda *a, **k: Fake())
    state = {
        "session_id": "s2",
        "is_stream": True,
        "original_query": "年假有几天？",
        "reranked_docs": [{"content": "每年享有 5 天带薪年假。", "score": 0.9, "source": "local", "chunk_id": 1}],
    }
    out = g.NodeAnswerOutput().process(state)
    return out, pushed


def test_empty_model_answer_gets_hint(monkeypatch):
    class Chunk:
        content = ""

    out, pushed = _run_with_stream(monkeypatch, lambda: iter([Chunk()]))
    assert out["answer"] == EMPTY_ANSWER_TEXT
    assert out["citations"] == []
    finals = [d for ev, d in pushed if "answer" in d]
    assert finals[-1]["answer"] == EMPTY_ANSWER_TEXT


def test_llm_401_gets_chinese_hint(monkeypatch):
    def boom():
        raise _Err("Error code: 401 - Authentication Fails, Your api key is invalid", 401)

    out, pushed = _run_with_stream(monkeypatch, boom)
    assert "401" in out["answer"] and "鉴权失败" in out["answer"]
    assert "Authentication" not in out["answer"]
    assert out["citations"] == []


def test_strip_empty_image_block():
    from processor.query_processor.nodes.g_node_answer_output import strip_empty_image_block

    assert strip_empty_image_block("答案 [1]。\n\n【图片】\n（无合适图片）") == "答案 [1]。"
    # 有真实图片地址时保留
    assert strip_empty_image_block("答案\n【图片】\nhttp://x/a.png") == "答案\n【图片】\nhttp://x/a.png"
    assert strip_empty_image_block("普通答案") == "普通答案"
