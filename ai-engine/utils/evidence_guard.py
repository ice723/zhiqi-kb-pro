"""弱证据拒答与引用整理。

重排后的最高分低于阈值，或根本没有本地切片时，不再让模型自由发挥。
阈值可通过 REFUSAL_MIN_SCORE 调整。MOCK 重排分是词重叠比例，默认阈值 0.12；
真实 Cross-Encoder 分数分布不同，接硅基流动时应按实测再调。
"""

from __future__ import annotations

import os
import re
from typing import Any, Dict, List

REFUSAL_TEXT = "当前招生资料库未收录足以回答该问题的内容。您可以换一种问法，或前往留言咨询，由招生工作人员回复。"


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


def structured_sources(facts: str) -> List[Dict[str, Any]]:
    """将业务表返回的每一条记录作为独立来源，编号和提示词保持一致。"""
    rows = []
    title = ""
    for line in facts.splitlines():
        if line.startswith("结构化招生计划"):
            title = "招生计划"
        elif line.startswith("结构化历年分数"):
            title = "历年分数"
        elif title and line.startswith("- "):
            rows.append({"title": title, "content": line[2:], "source": "structured"})
    return rows


def display_title(doc: Dict[str, Any]) -> str:
    """引用标题显示为“文件名 · 条款标题”，并去掉 Markdown 标题前的 #。

    切片按条款切开后，切片标题只是条款名（如“## 年假”），单独显示看不出出自哪份文档。
    """
    file_title = (doc.get("file_title") or "").strip()
    title = re.sub(r"^#+\s*", "", (doc.get("title") or "").strip()).strip()
    file_clean = re.sub(r"^#+\s*", "", file_title).strip()
    if file_clean and title and title != file_clean:
        return f"{file_clean} · {title}"
    return file_clean or title


def _snippet(doc: Dict[str, Any], limit: int = 180) -> str:
    """引用摘要：去掉每行开头的 Markdown 标题符号，合并空白。"""
    lines = [re.sub(r"^\s*#+\s*", "", line).strip() for line in (doc.get("content") or "").splitlines()]
    text = " ".join(line for line in lines if line)
    return text[:limit]


def citations_from_docs(docs: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    citations = []
    for idx, doc in enumerate(docs or [], start=1):
        citations.append(
            {
                "index": idx,
                "chunk_id": doc.get("chunk_id"),
                "doc_id": doc.get("doc_id"),
                "kb_id": doc.get("kb_id"),
                "title": display_title(doc),
                "file_title": re.sub(r"^#+\s*", "", (doc.get("file_title") or "").strip()).strip(),
                "source": doc.get("source") or "local",
                "score": doc.get("score"),
                "snippet": _snippet(doc),
                "url": doc.get("url"),
            }
        )
    return citations


# 回答里的引用标注：[1]、[1][2]、[1,2]，以及全角写法［1］、【1】
_MARK_RE = re.compile(r"[\[［【]\s*(\d{1,2}(?:\s*[,，、]\s*\d{1,2})*)\s*[\]］】]")


def cited_indexes(answer: str) -> List[int]:
    """按出现顺序返回回答中标注的资料编号（去重）。"""
    found: List[int] = []
    for m in _MARK_RE.finditer(answer or ""):
        for part in re.split(r"[,，、]", m.group(1)):
            n = int(part.strip())
            if n not in found:
                found.append(n)
    return found


def select_citations(answer: str, docs: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    """决定回答下方展示哪些引用。

    提示词里每条参考资料前都有编号 [1]、[2]……，citations_from_docs 的 index 与之一致。
    规则：
    1. 回答里标注了 [n]：只保留被标注的资料，编号保持不变，顺序按编号从小到大。
       标注了不存在的编号（例如只有 3 条资料却写了 [5]）时忽略该编号。
    2. 回答里一个 [n] 都没有：保留重排分不低于拒答阈值 REFUSAL_MIN_SCORE 的资料，
       同样保持原编号；如果都低于阈值，只保留排在第一位的资料，避免引用列表为空。
    """
    citations = citations_from_docs(docs)
    if not citations:
        return []
    marked = cited_indexes(answer)
    # 结构化记录没有重排分，不能把业务库首行当作拒答或未标注回答的依据。
    if not marked and any(c["source"] == "structured" for c in citations):
        return []
    if marked:
        by_index = {c["index"]: c for c in citations}
        return [by_index[i] for i in sorted(marked) if i in by_index]
    threshold = min_score()
    kept = [c for c in citations if float(c.get("score") or 0.0) >= threshold]
    return kept or citations[:1]
