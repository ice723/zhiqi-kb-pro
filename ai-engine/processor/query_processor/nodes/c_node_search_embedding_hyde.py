

from processor.query_processor.base import NodeBase
from processor.query_processor.prompt.search_embedding_hyde import HYDE_PROMPT
from processor.query_processor.state import QueryGraphState
from tool.logger import logger
from utils.embedding_utils import generate_embeddings
from utils.hyde_gate import should_run_hyde
from utils.llm_utils import get_llm_client
from utils.vector_store import build_acl_expr, get_vector_store


class NodeSearchEmbeddingHyde(NodeBase):
    """
    节点功能：HyDE (Hypothetical Document Embedding)
    先让 LLM 生成假设性答案，再对答案进行向量检索，提高召回率。
    """

    # 覆盖基类的 name 属性，标识节点名称
    name: str = "node_search_embedding_hyde"

    def process(self, state: QueryGraphState) -> QueryGraphState:
        """
        节点逻辑
        :param state: 工作流状态对象
        :return: 更新后的状态对象
        """

        # TODO
        logger.info(f"【{self.name}】节点逻辑")
        #1.参数处理
        item_names = state.get("item_names")  # 命中的设备名
        rewritten_query = state.get("rewritten_query")  # 重写的问题

        if not rewritten_query:
            return {"hyde_embedding_chunks": [], "hyde_doc": ""}

        # HyDE 开关：off 关闭 / on 强制开启 / auto 仅对口语化或较长问题开启
        if not should_run_hyde(rewritten_query, state.get("hyde_mode")):
            logger.info("HyDE 已按开关跳过")
            return {"hyde_embedding_chunks": [], "hyde_doc": "", "hyde_skipped": True}

        #2.假设性文档生成。HyDE 只是补充一路召回，失败时跳过，不影响主检索和回答；
        #  大模型真的不可用时，回答节点会给出对应提示。
        try:
            hyde_doc = self._step_1_creat_embedding_hyde_doc(rewritten_query)
        except Exception as exc:  # noqa: BLE001
            logger.warning("HyDE 生成失败，跳过这一路召回：%s", exc)
            return {"hyde_embedding_chunks": [], "hyde_doc": "", "hyde_skipped": True}
        if not (hyde_doc or "").strip():
            return {"hyde_embedding_chunks": [], "hyde_doc": "", "hyde_skipped": True}

        #3.用“重写的问题+假设性回答”搜索向量文本块
        hits = self._setp_2_search_embedding_hyde(rewritten_query, hyde_doc, item_names, state)

        #4.结果解析（并行节点只返回自己负责的字段）
        return {
            "hyde_embedding_chunks": hits,
            "hyde_doc": hyde_doc,
        }

    def _step_1_creat_embedding_hyde_doc(self,rewritten_query):
        print("步骤1：基于大模型生成假设性文档")
        #1.连接模型
        ai_client = get_llm_client()

        #2.构建提示词
        hyde_prompt = HYDE_PROMPT.format(rewritten_query=rewritten_query) #.format用来填写提示词的空缺

        #3.假设性回答
        hyde_doc = ai_client.invoke(hyde_prompt).content

        return hyde_doc

    def _setp_2_search_embedding_hyde(self, rewritten_query, hyde_doc, item_names, state):
        print("步骤2：根据假设性文档向量搜索")
        embedding_context = f"{rewritten_query}\n{hyde_doc}".strip()
        expr = build_acl_expr(
            tenant_id=state.get("tenant_id"),
            kb_ids=state.get("kb_ids") or [],
            doc_ids=state.get("doc_ids") or None,
            item_names=item_names or None,
        )
        embeddings = generate_embeddings([embedding_context])
        dense_vector = embeddings["dense"][0]
        return get_vector_store().search_chunks(dense_vector, embedding_context, expr, limit=8)

if __name__ == "__main__":
    node_search_embedding_hyde = NodeSearchEmbeddingHyde()
    init_state = {
        "item_names": ["兄弟HAK180烫金机", "百度一下"],
        "rewritten_query": "兄弟请帮我查一下HAK180烫金机是什么?"
    }
    process = node_search_embedding_hyde.process(init_state)
    # print(json.dumps(process, ensure_ascii=False, indent=4))