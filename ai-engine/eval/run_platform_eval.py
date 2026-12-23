# -*- coding: utf-8 -*-
"""平台评测脚本。

保留原仓库 16 题作为小样本对照，不把那次结果写成这次的实测。
本脚本可以：
1. 打印原 16 题清单，提醒样本量有限；
2. 在本地向量库 + MOCK 推理下，用固定制度文档跑一组问答，记录是否命中、是否拒答。

MOCK 模式的数字只说明链路能跑通，不能当成真实模型准确率。
"""

from __future__ import annotations

import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

QUESTIONS = Path(__file__).parent / "eval_questions.json"


def main() -> None:
    os.environ.setdefault("INFERENCE_BACKEND", "mock")
    os.environ.setdefault("VECTOR_BACKEND", "local")
    data = json.loads(QUESTIONS.read_text(encoding="utf-8"))
    questions = data.get("questions") or []
    print(f"原仓库评测题共 {len(questions)} 道，属于小样本，不能外推到生产准确率。")
    print("原 eval/README.md 中的命中率与延迟来自当时的 local_gpu 环境，本次没有复跑那些手册。")

    from utils.inference.mock import mock_embed_one
    from utils.vector_store import LocalVectorStore, build_acl_expr

    db = Path("/tmp/zhiqi-eval.sqlite")
    if db.exists():
        db.unlink()
    store = LocalVectorStore(str(db))
    content = "员工每年享有五天带薪年假，需提前三个工作日申请。"
    store.upsert_chunks(
        [
            {
                "tenant_id": "eval",
                "kb_id": "kb-eval",
                "doc_id": "doc-eval",
                "content": content,
                "title": "休假制度",
                "file_title": "leave",
                "item_name": "休假制度",
                "dense_vector": mock_embed_one(content, 1024),
            }
        ]
    )
    query = "年假有几天"
    hits = store.search_chunks(mock_embed_one(query, 1024), query, build_acl_expr("eval", ["kb-eval"]), limit=3)
    hit = any("五天" in (item.get("content") or "") for item in hits)
    other = store.search_chunks(
        mock_embed_one(query, 1024),
        query,
        build_acl_expr("other-tenant", ["kb-eval"]),
        limit=3,
    )
    result = {
        "sample_note": "小样本链路检查，不是准确率评测",
        "inference_backend": os.environ.get("INFERENCE_BACKEND"),
        "vector_backend": os.environ.get("VECTOR_BACKEND"),
        "query": query,
        "hit_expected_sentence": hit,
        "cross_tenant_hits": len(other),
        "original_question_count": len(questions),
    }
    out = Path(__file__).parent / "platform_eval_result.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
