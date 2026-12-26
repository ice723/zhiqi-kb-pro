"""回答下方的引用只展示回答真正标注的来源，流式与非流式一致。"""
from utils.evidence_guard import cited_indexes, select_citations

DOCS = [
    {"content": "员工手册：满 1 年不满 10 年每年 5 天年假。", "score": 0.99, "source": "local", "file_title": "员工手册", "chunk_id": 1},
    {"content": "信息安全规范：密码不少于 12 位。", "score": 0.0002, "source": "local", "file_title": "信息安全规范", "chunk_id": 2},
    {"content": "差旅报销制度：一线城市住宿 500 元。", "score": 0.0001, "source": "local", "file_title": "差旅报销制度", "chunk_id": 3},
]


def _titles(cites):
    return [(c["index"], c["file_title"]) for c in cites]


def test_cited_indexes_parsing():
    assert cited_indexes("每年 5 天。[1]") == [1]
    assert cited_indexes("A [2] B [1] C [2]") == [2, 1]
    assert cited_indexes("合并 [1,3] 和 [2，4]") == [1, 3, 2, 4]
    assert cited_indexes("全角［3］【2】") == [3, 2]
    assert cited_indexes("没有任何标注") == []


def test_only_marked_sources_are_kept():
    assert _titles(select_citations("每年 5 天带薪年假。[1]", DOCS)) == [(1, "员工手册")]


def test_marked_numbers_keep_original_index():
    # 回答引用了第 2 条，编号仍是 2，不重新从 1 开始
    assert _titles(select_citations("密码不少于 12 位 [2]。", DOCS)) == [(2, "信息安全规范")]
    assert _titles(select_citations("见 [3] 和 [1]", DOCS)) == [(1, "员工手册"), (3, "差旅报销制度")]


def test_unknown_index_is_ignored():
    assert select_citations("见 [7]", DOCS) == []


def test_no_marker_keeps_sources_above_threshold(monkeypatch):
    monkeypatch.setenv("REFUSAL_MIN_SCORE", "")
    monkeypatch.setenv("INFERENCE_BACKEND", "siliconflow")
    assert _titles(select_citations("每年 5 天带薪年假。", DOCS)) == [(1, "员工手册")]


def test_no_marker_all_below_threshold_keeps_top_one(monkeypatch):
    monkeypatch.setenv("REFUSAL_MIN_SCORE", "0.5")
    docs = [dict(DOCS[0], score=0.3), dict(DOCS[1], score=0.2)]
    assert _titles(select_citations("没有标注", docs)) == [(1, "员工手册")]


def test_empty_docs():
    assert select_citations("回答 [1]", []) == []


def _run_node(monkeypatch, answer, is_stream):
    from processor.query_processor.nodes import g_node_answer_output as g

    pushed = []
    monkeypatch.setattr(g, "push_to_session", lambda sid, ev, data: pushed.append((ev, data)))
    monkeypatch.setattr(g, "save_chat_message", lambda *a, **k: None)
    monkeypatch.setattr(g, "add_done_task", lambda *a, **k: None)
    monkeypatch.setattr(g, "set_task_result", lambda *a, **k: None)

    class Chunk:
        def __init__(self, content):
            self.content = content

    class Fake:
        def stream(self, prompt):
            return [Chunk(answer)]

        def invoke(self, prompt):
            return Chunk(answer)

    monkeypatch.setattr(g, "get_llm_client", lambda *a, **k: Fake())
    state = {
        "session_id": "cite",
        "is_stream": is_stream,
        "original_query": "员工累计工作满1年不满10年，每年有几天带薪年假？",
        "reranked_docs": [dict(d) for d in DOCS],
    }
    out = g.NodeAnswerOutput().process(state)
    finals = [d for ev, d in pushed if "citations" in d]
    return out, finals


def test_stream_final_event_only_has_cited_source(monkeypatch):
    out, finals = _run_node(monkeypatch, "员工累计工作满 1 年不满 10 年的，每年享有 5 天带薪年假。[1]", True)
    assert _titles(out["citations"]) == [(1, "员工手册")]
    assert finals and all(_titles(f["citations"]) == [(1, "员工手册")] for f in finals)


def test_non_stream_matches_stream(monkeypatch):
    answer = "密码不少于 12 位 [2]。"
    s_out, _ = _run_node(monkeypatch, answer, True)
    n_out, n_finals = _run_node(monkeypatch, answer, False)
    assert n_out["citations"] == s_out["citations"]
    assert _titles(n_out["citations"]) == [(2, "信息安全规范")]
    assert n_finals == []


def test_display_title_combines_file_and_section():
    from utils.evidence_guard import citations_from_docs

    c = citations_from_docs([{"content": "x", "title": "## 年假", "file_title": "员工手册"}])[0]
    assert c["title"] == "员工手册 · 年假"
    c = citations_from_docs([{"content": "x", "title": "# 员工手册（虚构）", "file_title": "员工手册（虚构）"}])[0]
    assert c["title"] == "员工手册（虚构）"


def test_admission_records_are_numbered_separately():
    from utils.evidence_guard import structured_sources
    facts = ("结构化招生计划（来自业务库准确数字）：\n"
             "- 2025年 重庆 历史类 工商管理：计划 109 人\n"
             "结构化历年分数（来自业务库准确数字）：\n"
             "- 2023年 重庆 物理类 电气类：最低分 426，最低位次 77407")
    rows = structured_sources(facts)
    plan, = select_citations("109 人 [1]", rows)
    score, = select_citations("426 分 [2]", rows)
    assert plan["title"] == "招生计划" and "109 人" in plan["snippet"]
    assert score["title"] == "历年分数" and "77407" in score["snippet"]


def test_missing_admission_records_are_not_sources():
    from utils.evidence_guard import structured_sources
    assert not structured_sources("结构化招生计划：当前条件下没有收录对应计划人数。")


def test_unavailable_region_does_not_cite_a_different_region():
    from utils.evidence_guard import structured_sources
    rows = structured_sources("结构化招生计划：\n- 2025年 河南 历史类 工商管理：计划 5 人")
    assert select_citations("未收录北京的计划，请留言。", rows) == []
