"""核心逻辑单测：不依赖外部模型和中间件。"""

import os
from pathlib import Path

import pytest

os.environ.setdefault("INFERENCE_BACKEND", "mock")
os.environ.setdefault("VECTOR_BACKEND", "local")
os.environ.setdefault("EMBEDDING_DIM", "32")
os.environ.setdefault("HYDE_MODE", "auto")


def test_pdf_path_checks_existence(tmp_path):
    from processor.import_processor.nodes.b_node_pdf_to_md import NodePDFToMD
    from processor.import_processor.exceptions import StateFieldError

    node = NodePDFToMD()
    missing = tmp_path / "missing.pdf"
    with pytest.raises(StateFieldError):
        node._step_1_validata_paths({"pdf_path": str(missing), "file_dir": str(tmp_path)})

    real = tmp_path / "ok.pdf"
    real.write_bytes(b"%PDF")
    pdf_obj, out_obj = node._step_1_validata_paths({"pdf_path": str(real), "file_dir": str(tmp_path)})
    assert pdf_obj.exists()
    assert out_obj.exists()


def test_mock_answer_uses_reference_not_prompt_example():
    from utils.mock_llm import _mock_answer

    prompt = """要求：
1 尽量基于【参考内容】和【用户问题】 作答，不要编造不存在的事实。
2 回答中引用某条参考内容时，在相应句子末尾标注编号，例如 [1]、[2]。

【参考内容】
[1] [local] [chunk_id=1]
员工每年享有五天带薪年假。申请年假需提前三个工作日提交。
病假需提供医院证明。连续病假超过三天的，由部门负责人审批。

【历史对话】
暂无历史对话

【用户问题】
年假有几天？
"""
    answer = _mock_answer(prompt)
    assert "五天带薪年假" in answer
    assert "[1]" in answer
    assert "例如" not in answer


def test_hyde_gate():
    from utils.hyde_gate import should_run_hyde

    assert should_run_hyde("年假有几天", "off") is False
    assert should_run_hyde("年假有几天", "on") is True
    assert should_run_hyde("年假有几天", "auto") is False
    assert should_run_hyde("这玩意儿请假要咋整啊流程是什么", "auto") is True


def test_rrf_only_merges_vector_and_hyde():
    from processor.query_processor.nodes.e_node_rrf import NodeRrf

    state = {
        "embedding_chunks": [
            {"chunk_id": 1, "content": "向量结果"},
            {"chunk_id": 2, "content": "另一条"},
        ],
        "hyde_embedding_chunks": [
            {"chunk_id": 1, "content": "向量结果"},
            {"chunk_id": 3, "content": "HyDE 结果"},
        ],
        "web_search_docs": [{"snippet": "联网结果", "title": "web"}],
    }
    out = NodeRrf().process(state)
    ids = [item["chunk_id"] for item in out["rrf_chunks"]]
    assert ids[0] == 1
    assert 3 in ids
    assert all("联网" not in (item.get("content") or "") for item in out["rrf_chunks"])


def test_tenant_isolation_on_local_store(tmp_path, monkeypatch):
    monkeypatch.setenv("VECTOR_BACKEND", "local")
    monkeypatch.setenv("LOCAL_VECTOR_PATH", str(tmp_path / "vec.sqlite"))
    from utils import vector_store

    vector_store.reset_vector_store()
    store = vector_store.get_vector_store()

    vec_a = [1.0] + [0.0] * 31
    vec_b = [0.0, 1.0] + [0.0] * 30
    store.upsert_chunks(
        [
            {
                "tenant_id": "tenant-a",
                "kb_id": "kb-a",
                "doc_id": "doc-a",
                "content": "甲公司差旅报销上限是每天八百元",
                "title": "差旅制度",
                "file_title": "travel-a",
                "item_name": "差旅制度",
                "dense_vector": vec_a + [0.0] * (32 - len(vec_a)),
            }
        ]
    )
    store.upsert_chunks(
        [
            {
                "tenant_id": "tenant-b",
                "kb_id": "kb-b",
                "doc_id": "doc-b",
                "content": "乙公司差旅报销上限是每天两千元",
                "title": "差旅制度",
                "file_title": "travel-b",
                "item_name": "差旅制度",
                "dense_vector": vec_b + [0.0] * (32 - len(vec_b)),
            }
        ]
    )

    expr_a = vector_store.build_acl_expr("tenant-a", ["kb-a"])
    hits_a = store.search_chunks(vec_a + [0.0] * (32 - len(vec_a)), "差旅报销上限", expr_a, limit=5)
    assert hits_a
    assert all(hit["tenant_id"] == "tenant-a" for hit in hits_a)
    assert all("乙公司" not in hit["content"] for hit in hits_a)

    expr_b = vector_store.build_acl_expr("tenant-b", ["kb-b"])
    hits_b = store.search_chunks(vec_b + [0.0] * (32 - len(vec_b)), "差旅报销上限", expr_b, limit=5)
    assert hits_b
    assert all(hit["tenant_id"] == "tenant-b" for hit in hits_b)
    assert all("甲公司" not in hit["content"] for hit in hits_b)

    store.delete_by_doc("tenant-a", "doc-a")
    assert store.count_by_doc("tenant-a", "doc-a") == 0
    hits_after = store.search_chunks(vec_a + [0.0] * (32 - len(vec_a)), "差旅报销上限", expr_a, limit=5)
    assert hits_after == []


def test_refusal_when_evidence_weak():
    from utils.evidence_guard import evidence_is_weak

    assert evidence_is_weak([]) is True
    assert evidence_is_weak([{"source": "local", "content": "无关", "score": 0.01}]) is True
    assert evidence_is_weak([{"source": "local", "content": "年假五天", "score": 0.8}]) is False


def test_query_graph_compiles_once():
    from processor.query_processor.main_graph import get_query_workflow

    first = get_query_workflow()
    second = get_query_workflow()
    assert first is second
    assert first._compiled_app is not None


def test_acl_expr_requires_scope():
    from utils.vector_store import build_acl_expr

    with pytest.raises(ValueError):
        build_acl_expr("", ["kb-1"])
    with pytest.raises(ValueError):
        build_acl_expr("tenant-a", [])
    expr = build_acl_expr("tenant-a", ["kb-1"], ["doc-9"])
    assert "tenant-a" in expr
    assert "kb-1" in expr
    assert "doc-9" in expr
