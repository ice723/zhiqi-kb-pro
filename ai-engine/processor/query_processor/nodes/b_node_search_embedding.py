import json

from processor.query_processor.base import NodeBase
from processor.query_processor.state import QueryGraphState
from tool.logger import logger
from utils.embedding_utils import generate_embeddings
from utils.vector_store import build_acl_expr, get_vector_store


class NodeSearchEmbedding(NodeBase):
    """
    节点功能：基于已确认主体名 + 改写后的用户问题，执行混合检索。
    过滤条件必须包含 Java 下发的 tenant_id / kb_ids，可选 doc_ids。
    """

    name: str = "node_search_embedding"

    def process(self, state: QueryGraphState) -> QueryGraphState:
        logger.info(f"【{self.name}节点执行逻辑】")
        item_names = state.get("item_names")
        query = state.get("rewritten_query")
        if not query:
            return {"embedding_chunks": []}

        query_embedding = generate_embeddings([query])
        dense_vector = query_embedding["dense"][0]
        expr = build_acl_expr(
            tenant_id=state.get("tenant_id"),
            kb_ids=state.get("kb_ids") or [],
            doc_ids=state.get("doc_ids") or None,
            item_names=item_names or None,
        )
        hits = get_vector_store().search_chunks(dense_vector, query, expr, limit=8)
        # 并行节点只返回自己负责的字段；这里直接返回已拍平的切片，供 RRF 使用
        return {"embedding_chunks": hits}


if __name__ == "__main__":
    node = NodeSearchEmbedding()
    init_state = {
        "item_names": ["兄弟HAK180烫金机"],
        "rewritten_query": "兄弟请帮我查一下HAK180烫金机是什么?",
        "tenant_id": "demo",
        "kb_ids": ["1"],
    }
    process = node.process(init_state)
    print(json.dumps(process, ensure_ascii=False, indent=4))
