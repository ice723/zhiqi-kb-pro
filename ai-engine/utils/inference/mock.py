"""模拟推理后端。

没有硅基流动 Key 时，系统仍要能端到端演示。
本模块用确定性的本地算法代替 Embedding / Rerank / LLM：

- Embedding：字符 n-gram 哈希成固定维度向量，相近文本会得到相近向量
- Rerank：查询与文档的词重叠比例
- 不调用任何外部 API，因此不能代表真实模型效果

界面和健康检查会标明当前是 MOCK 模式。
"""

from __future__ import annotations

import hashlib
import math
import re
from typing import List, Optional

from utils.inference.base import EmbeddingClient, EmbeddingResult, RerankClient

_TOKEN_RE = re.compile(r"[\u4e00-\u9fff]|[A-Za-z0-9_]+")


def tokenize(text: str) -> List[str]:
    return _TOKEN_RE.findall(text or "")


def mock_embed_one(text: str, dim: int = 1024) -> List[float]:
    """把文本映射成单位向量。相同文本永远得到相同向量。"""
    vec = [0.0] * dim
    tokens = tokenize(text)
    if not tokens:
        tokens = ["_empty_"]
    grams = tokens + ["".join(tokens[i : i + 2]) for i in range(len(tokens) - 1)]
    for gram in grams:
        digest = hashlib.sha256(gram.encode("utf-8")).digest()
        idx = int.from_bytes(digest[:4], "little") % dim
        sign = 1.0 if digest[4] % 2 == 0 else -1.0
        vec[idx] += sign
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [v / norm for v in vec]


def overlap_score(query: str, document: str) -> float:
    q = set(tokenize(query))
    d = set(tokenize(document))
    if not q or not d:
        return 0.0
    return len(q & d) / len(q)


class MockEmbeddingClient(EmbeddingClient):
    def __init__(self, dim: int = 1024) -> None:
        self.dim = dim

    def embed(self, texts: List[str]) -> EmbeddingResult:
        return EmbeddingResult(dense=[mock_embed_one(t, self.dim) for t in texts], sparse=None)


class MockRerankClient(RerankClient):
    def rerank(self, query: str, documents: List[str], top_n: Optional[int] = None) -> List[float]:
        return [overlap_score(query, doc) for doc in documents]
