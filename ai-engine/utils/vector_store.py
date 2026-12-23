"""向量库门面。

VECTOR_BACKEND=milvus 时走原项目的 Milvus 2.5 混合检索（稠密 + 服务端 BM25）。
VECTOR_BACKEND=local 时走进程内/SQLite 实现，给低内存演示用：
稠密余弦相似度 + 简易 BM25，过滤字段与 Milvus 路径保持一致。

权限过滤（tenant_id / kb_id / doc_id）必须由调用方传入，本模块不做登录校验。
"""

from __future__ import annotations

import json
import logging
import math
import os
import sqlite3
import threading
from typing import Any, Dict, List, Optional

from utils.inference.mock import tokenize

logger = logging.getLogger(__name__)

_lock = threading.Lock()
_store = None


def backend_name() -> str:
    return (os.getenv("VECTOR_BACKEND") or "milvus").strip().lower()


def get_vector_store():
    global _store
    if _store is not None:
        return _store
    with _lock:
        if _store is None:
            if backend_name() in {"local", "sqlite", "memory"}:
                _store = LocalVectorStore(os.getenv("LOCAL_VECTOR_PATH", "./data/vectors.sqlite"))
            else:
                _store = MilvusVectorStore()
        return _store


def reset_vector_store() -> None:
    global _store
    with _lock:
        _store = None


def build_acl_expr(
    tenant_id: Optional[str],
    kb_ids: Optional[List[str]],
    doc_ids: Optional[List[str]] = None,
    item_names: Optional[List[str]] = None,
) -> str:
    """构造强制权限过滤表达式。缺少租户或知识库范围时拒绝检索。"""
    if not tenant_id:
        raise ValueError("缺少 tenant_id，拒绝检索")
    if not kb_ids:
        raise ValueError("缺少可访问的知识库范围，拒绝检索")

    def quote(value: str) -> str:
        return '"' + str(value).replace("\\", "\\\\").replace('"', '\\"') + '"'

    parts = [f"tenant_id == {quote(tenant_id)}"]
    kb_list = ", ".join(quote(x) for x in kb_ids)
    parts.append(f"kb_id in [{kb_list}]")
    if doc_ids:
        doc_list = ", ".join(quote(x) for x in doc_ids)
        parts.append(f"doc_id in [{doc_list}]")
    if item_names:
        names = ", ".join(quote(x) for x in item_names)
        parts.append(f"item_name in [{names}]")
    return " and ".join(parts)


class MilvusVectorStore:
    """复用 utils.milvus_utils 的集合与混合检索。"""

    def upsert_chunks(self, chunks: List[Dict[str, Any]]) -> int:
        from config.milvus_config import milvus_config
        from utils.milvus_utils import ensure_chunks_collection, get_milvus_client

        if not chunks:
            return 0
        client = get_milvus_client()
        dim = len(chunks[0]["dense_vector"])
        ensure_chunks_collection(client, dim=dim)
        doc_id = chunks[0].get("doc_id")
        tenant_id = chunks[0].get("tenant_id")
        if doc_id and tenant_id:
            self.delete_by_doc(str(tenant_id), str(doc_id))

        rows = []
        for item in chunks:
            content = (item.get("content") or "").strip()
            if not content:
                continue
            rows.append(
                {
                    "content": content,
                    "title": item.get("title") or "",
                    "parent_title": item.get("parent_title") or "",
                    "part": int(item.get("part") or 0),
                    "file_title": item.get("file_title") or "",
                    "item_name": item.get("item_name") or "",
                    "tenant_id": str(item.get("tenant_id") or ""),
                    "kb_id": str(item.get("kb_id") or ""),
                    "doc_id": str(item.get("doc_id") or ""),
                    "dense_vector": item["dense_vector"],
                }
            )
        if not rows:
            return 0
        client.insert(collection_name=milvus_config.chunks_collection, data=rows)
        return len(rows)

    def upsert_item_name(self, tenant_id: str, kb_id: str, doc_id: str, file_title: str, item_name: str, dense_vector: List[float]) -> None:
        from config.milvus_config import milvus_config
        from utils.milvus_utils import ensure_item_name_collection, escape_milvus_string, get_milvus_client

        client = get_milvus_client()
        ensure_item_name_collection(client, dim=len(dense_vector))
        safe_doc = escape_milvus_string(doc_id)
        client.delete(
            collection_name=milvus_config.item_name_collection,
            filter=f'doc_id=="{safe_doc}"',
        )
        client.insert(
            milvus_config.item_name_collection,
            [
                {
                    "file_title": file_title,
                    "item_name": item_name,
                    "tenant_id": tenant_id,
                    "kb_id": kb_id,
                    "doc_id": doc_id,
                    "dense_vector": dense_vector,
                }
            ],
        )

    def search_chunks(
        self,
        dense_vector: List[float],
        query_text: str,
        expr: str,
        limit: int = 8,
    ) -> List[Dict[str, Any]]:
        from config.milvus_config import milvus_config
        from utils.milvus_utils import (
            create_hybrid_search_requests,
            flatten_hits,
            get_milvus_client,
            hybrid_search,
        )

        client = get_milvus_client()
        reqs = create_hybrid_search_requests(
            dense_vector=dense_vector,
            query_text=query_text,
            expr=expr,
            limit=limit,
        )
        response = hybrid_search(
            client=client,
            collection_name=milvus_config.chunks_collection,
            reqs=reqs,
            ranker_weights=(0.8, 0.2),
            limit=limit,
            output_fields=["chunk_id", "content", "item_name", "title", "file_title", "tenant_id", "kb_id", "doc_id"],
            dense_vector=dense_vector,
            expr=expr,
        )
        return flatten_hits(response)

    def search_item_names(self, dense_vector: List[float], query_text: str, expr: str, limit: int = 5) -> List[Dict[str, Any]]:
        from config.milvus_config import milvus_config
        from utils.milvus_utils import (
            create_hybrid_search_requests,
            flatten_hits,
            get_milvus_client,
            hybrid_search,
        )

        client = get_milvus_client()
        reqs = create_hybrid_search_requests(
            dense_vector=dense_vector,
            query_text=query_text,
            expr=expr,
            limit=limit,
        )
        response = hybrid_search(
            client=client,
            collection_name=milvus_config.item_name_collection,
            reqs=reqs,
            ranker_weights=(0.8, 0.2),
            limit=limit,
            output_fields=["item_name", "tenant_id", "kb_id", "doc_id"],
            dense_vector=dense_vector,
            expr=expr,
        )
        return flatten_hits(response)

    def delete_by_doc(self, tenant_id: str, doc_id: str) -> None:
        from config.milvus_config import milvus_config
        from utils.milvus_utils import escape_milvus_string, get_milvus_client

        client = get_milvus_client()
        safe_tenant = escape_milvus_string(tenant_id)
        safe_doc = escape_milvus_string(doc_id)
        expr = f'tenant_id=="{safe_tenant}" and doc_id=="{safe_doc}"'
        for name in (milvus_config.chunks_collection, milvus_config.item_name_collection):
            if client.has_collection(name):
                client.delete(collection_name=name, filter=expr)

    def count_by_doc(self, tenant_id: str, doc_id: str) -> int:
        from config.milvus_config import milvus_config
        from utils.milvus_utils import escape_milvus_string, get_milvus_client

        client = get_milvus_client()
        if not client.has_collection(milvus_config.chunks_collection):
            return 0
        safe_tenant = escape_milvus_string(tenant_id)
        safe_doc = escape_milvus_string(doc_id)
        rows = client.query(
            collection_name=milvus_config.chunks_collection,
            filter=f'tenant_id=="{safe_tenant}" and doc_id=="{safe_doc}"',
            output_fields=["chunk_id"],
        )
        return len(rows or [])


class LocalVectorStore:
    """低内存向量库：SQLite 存原文和向量，查询时在内存里算混合分。"""

    def __init__(self, path: str) -> None:
        self.path = path
        parent = os.path.dirname(os.path.abspath(path))
        os.makedirs(parent, exist_ok=True)
        self._db_lock = threading.Lock()
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.path, check_same_thread=False)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        with self._db_lock, self._connect() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS chunks (
                    chunk_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    kb_id TEXT NOT NULL,
                    doc_id TEXT NOT NULL,
                    content TEXT NOT NULL,
                    title TEXT,
                    parent_title TEXT,
                    part INTEGER,
                    file_title TEXT,
                    item_name TEXT,
                    dense_vector TEXT NOT NULL
                )
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS item_names (
                    pk INTEGER PRIMARY KEY AUTOINCREMENT,
                    tenant_id TEXT NOT NULL,
                    kb_id TEXT NOT NULL,
                    doc_id TEXT NOT NULL,
                    file_title TEXT,
                    item_name TEXT NOT NULL,
                    dense_vector TEXT NOT NULL
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_chunks_acl ON chunks(tenant_id, kb_id, doc_id)")
            conn.commit()

    def upsert_chunks(self, chunks: List[Dict[str, Any]]) -> int:
        if not chunks:
            return 0
        tenant_id = str(chunks[0].get("tenant_id") or "")
        doc_id = str(chunks[0].get("doc_id") or "")
        self.delete_by_doc(tenant_id, doc_id)
        inserted = 0
        with self._db_lock, self._connect() as conn:
            for item in chunks:
                content = (item.get("content") or "").strip()
                if not content:
                    continue
                conn.execute(
                    """
                    INSERT INTO chunks(tenant_id, kb_id, doc_id, content, title, parent_title, part, file_title, item_name, dense_vector)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        str(item.get("tenant_id") or ""),
                        str(item.get("kb_id") or ""),
                        str(item.get("doc_id") or ""),
                        content,
                        item.get("title") or "",
                        item.get("parent_title") or "",
                        int(item.get("part") or 0),
                        item.get("file_title") or "",
                        item.get("item_name") or "",
                        json.dumps(item["dense_vector"]),
                    ),
                )
                inserted += 1
            conn.commit()
        return inserted

    def upsert_item_name(self, tenant_id: str, kb_id: str, doc_id: str, file_title: str, item_name: str, dense_vector: List[float]) -> None:
        with self._db_lock, self._connect() as conn:
            conn.execute("DELETE FROM item_names WHERE tenant_id=? AND doc_id=?", (tenant_id, doc_id))
            conn.execute(
                """
                INSERT INTO item_names(tenant_id, kb_id, doc_id, file_title, item_name, dense_vector)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                (tenant_id, kb_id, doc_id, file_title, item_name, json.dumps(dense_vector)),
            )
            conn.commit()

    def search_chunks(self, dense_vector: List[float], query_text: str, expr: str, limit: int = 8) -> List[Dict[str, Any]]:
        rows = self._load_filtered("chunks", expr)
        return _rank_rows(rows, dense_vector, query_text, text_field="content", limit=limit)

    def search_item_names(self, dense_vector: List[float], query_text: str, expr: str, limit: int = 5) -> List[Dict[str, Any]]:
        rows = self._load_filtered("item_names", expr)
        return _rank_rows(rows, dense_vector, query_text, text_field="item_name", limit=limit)

    def delete_by_doc(self, tenant_id: str, doc_id: str) -> None:
        with self._db_lock, self._connect() as conn:
            conn.execute("DELETE FROM chunks WHERE tenant_id=? AND doc_id=?", (tenant_id, doc_id))
            conn.execute("DELETE FROM item_names WHERE tenant_id=? AND doc_id=?", (tenant_id, doc_id))
            conn.commit()

    def count_by_doc(self, tenant_id: str, doc_id: str) -> int:
        with self._db_lock, self._connect() as conn:
            row = conn.execute(
                "SELECT COUNT(*) AS c FROM chunks WHERE tenant_id=? AND doc_id=?",
                (tenant_id, doc_id),
            ).fetchone()
            return int(row["c"] if row else 0)

    def _load_filtered(self, table: str, expr: str) -> List[Dict[str, Any]]:
        # 本地实现只解析本项目生成的简单表达式，避免引入完整 Milvus 语法。
        tenant_id, kb_ids, doc_ids, item_names = _parse_acl_expr(expr)
        sql = f"SELECT * FROM {table} WHERE tenant_id=?"
        params: List[Any] = [tenant_id]
        if kb_ids:
            sql += " AND kb_id IN (%s)" % ",".join("?" for _ in kb_ids)
            params.extend(kb_ids)
        if doc_ids:
            sql += " AND doc_id IN (%s)" % ",".join("?" for _ in doc_ids)
            params.extend(doc_ids)
        if item_names and table == "chunks":
            sql += " AND item_name IN (%s)" % ",".join("?" for _ in item_names)
            params.extend(item_names)
        with self._db_lock, self._connect() as conn:
            rows = conn.execute(sql, params).fetchall()
        result = []
        for row in rows:
            item = dict(row)
            item["dense_vector"] = json.loads(item["dense_vector"])
            result.append(item)
        return result


def _parse_acl_expr(expr: str):
    import re

    tenant = re.search(r'tenant_id == "([^"]+)"', expr)
    if not tenant:
        raise ValueError("过滤表达式缺少 tenant_id")
    kb_ids = re.findall(r'kb_id in \[([^\]]*)\]', expr)
    doc_ids = re.findall(r'doc_id in \[([^\]]*)\]', expr)
    item_names = re.findall(r'item_name in \[([^\]]*)\]', expr)

    def split_list(groups):
        if not groups:
            return []
        return re.findall(r'"([^"]*)"', groups[0])

    return tenant.group(1), split_list(kb_ids), split_list(doc_ids), split_list(item_names)


def _cosine(a: List[float], b: List[float]) -> float:
    if not a or not b or len(a) != len(b):
        return 0.0
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a)) or 1.0
    nb = math.sqrt(sum(y * y for y in b)) or 1.0
    return dot / (na * nb)


def _bm25_score(query: str, document: str, avgdl: float, df: Dict[str, int], n_docs: int) -> float:
    q_tokens = tokenize(query)
    d_tokens = tokenize(document)
    if not q_tokens or not d_tokens:
        return 0.0
    tf: Dict[str, int] = {}
    for tok in d_tokens:
        tf[tok] = tf.get(tok, 0) + 1
    k1, b = 1.2, 0.75
    score = 0.0
    dl = len(d_tokens)
    for tok in set(q_tokens):
        if tok not in tf:
            continue
        freq = tf[tok]
        idf = math.log(1 + (n_docs - df.get(tok, 0) + 0.5) / (df.get(tok, 0) + 0.5))
        score += idf * (freq * (k1 + 1)) / (freq + k1 * (1 - b + b * dl / (avgdl or 1.0)))
    return score


def _rank_rows(rows: List[Dict[str, Any]], dense_vector: List[float], query_text: str, text_field: str, limit: int) -> List[Dict[str, Any]]:
    if not rows:
        return []
    docs_tokens = [tokenize(str(row.get(text_field) or "")) for row in rows]
    avgdl = sum(len(toks) for toks in docs_tokens) / len(docs_tokens)
    df: Dict[str, int] = {}
    for toks in docs_tokens:
        for tok in set(toks):
            df[tok] = df.get(tok, 0) + 1

    dense_scores = [_cosine(dense_vector, row["dense_vector"]) for row in rows]
    sparse_scores = [_bm25_score(query_text, str(row.get(text_field) or ""), avgdl, df, len(rows)) for row in rows]

    def norm(values: List[float]) -> List[float]:
        lo, hi = min(values), max(values)
        if hi - lo < 1e-9:
            return [1.0 if hi > 0 else 0.0 for _ in values]
        return [(v - lo) / (hi - lo) for v in values]

    dense_n = norm(dense_scores)
    sparse_n = norm(sparse_scores)
    ranked = []
    for idx, row in enumerate(rows):
        item = {k: v for k, v in row.items() if k != "dense_vector"}
        item["distance"] = 0.8 * dense_n[idx] + 0.2 * sparse_n[idx]
        ranked.append(item)
    ranked.sort(key=lambda x: x["distance"], reverse=True)
    return ranked[:limit]
