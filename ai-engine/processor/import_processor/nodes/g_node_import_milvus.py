"""导入向量库节点：把切片写入向量库。

CPU 部署下：
- 稠密向量由硅基流动 BAAI/bge-m3 生成（MOCK 模式用本地哈希向量）；
- Milvus 路径下稀疏向量由 BM25 Function 在服务端生成。

写入前按 tenant_id + doc_id 删除旧切片，保证同一文档重复入库是幂等的。
"""

from typing import Any, Dict, List

from processor.import_processor.base import BaseNode
from processor.import_processor.exceptions import MilvusError, StateFieldError
from processor.import_processor.state import ImportGraphState
from utils.vector_store import get_vector_store


class NodeImportMilvus(BaseNode):
    """导入向量库节点：数据持久化。"""

    name = "node_import_milvus"

    def process(self, state: ImportGraphState):
        chunks_json_data, vector_dimension = self._step_1_check_inputs(state)
        tenant_id = str(state.get("tenant_id") or "")
        kb_id = str(state.get("kb_id") or "")
        doc_id = str(state.get("doc_id") or "")
        if not tenant_id or not kb_id or not doc_id:
            raise StateFieldError(field_name="doc_id", message="入库必须带 tenant_id / kb_id / doc_id", expected_type=str)

        stamped = []
        for item in chunks_json_data:
            row = dict(item)
            row["tenant_id"] = tenant_id
            row["kb_id"] = kb_id
            row["doc_id"] = doc_id
            stamped.append(row)

        try:
            inserted = get_vector_store().upsert_chunks(stamped)
        except Exception as exc:  # noqa: BLE001
            raise MilvusError(f"向量库写入失败: {exc}") from exc

        state["chunks"] = stamped
        state["chunk_count"] = inserted
        print(f"node_import_milvus: 本次插入 {inserted} 条切片，dim={vector_dimension}")
        return state

    def _step_1_check_inputs(self, state: Dict[str, Any]) -> tuple[List[Dict[str, Any]], int]:
        chunks_json_data = state.get("chunks")
        if not chunks_json_data:
            raise StateFieldError(field_name="chunks", message="chunks参数为空", expected_type=list)

        vector_dimension = len(chunks_json_data[0].get("dense_vector") or [])
        if vector_dimension <= 0:
            raise StateFieldError(
                field_name="dense_vector",
                message="切片缺少 dense_vector，请先执行向量化节点",
                expected_type=list,
            )
        return chunks_json_data, vector_dimension
