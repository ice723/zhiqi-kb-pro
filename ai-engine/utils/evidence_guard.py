"""弱证据拒答与引用整理。

重排后的最高分低于阈值，或根本没有本地切片时，不再让模型自由发挥。
阈值可通过 REFUSAL_MIN_SCORE 调整。MOCK 重排分是词重叠比例，默认阈值 0.12；
真实 Cross-Encoder 分数分布不同，接硅基流动时应按实测再调。
"""

from __future__ import annotations

import os
from typing import Any, Dict, List

REFUSAL_TEXT = "根据当前知识库中的资料，没有找到足够依据回答这个问题。请换一种问法，或补充相关文档后再试。"


def min_score() -> float:
    raw = os.getenv("REFUSAL_MIN_SCORE", "").strip()
    if raw:
        try:
            return float(raw)
        except ValueError:
            pass
    backend = (os.getenv("INFERENCE_BACKEND") or "").strip().lower()
    return 0.12 if backend in {"mock", "demo"} else 0.15


def evidence_is_weak(docs: List[Dict[str, Any]]) -> bool:
    local_docs = [d for d in docs or [] if (d.get("source") or "local") == "local" and (d.get("content") or "").strip()]
    if not local_docs:
        return True
    best = max(float(d.get("score") or 0.0) for d in local_docs)
    return best < min_score()


def citations_from_docs(docs: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    citations = []
    for idx, doc in enumerate(docs or [], start=1):
        citations.append(
            {
                "index": idx,
                "chunk_id": doc.get("chunk_id"),
                "doc_id": doc.get("doc_id"),
                "kb_id": doc.get("kb_id"),
                "title": doc.get("title") or doc.get("file_title") or "",
                "file_title": doc.get("file_title") or "",
                "source": doc.get("source") or "local",
                "score": doc.get("score"),
                "snippet": ((doc.get("content") or "")[:180]),
                "url": doc.get("url"),
            }
        )
    return citations
