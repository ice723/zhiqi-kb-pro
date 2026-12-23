from dotenv import load_dotenv
from langgraph.constants import END
from langgraph.graph import StateGraph

from processor.query_processor.nodes.a_node_item_name_confirm import NodeItemNameConfirm
from processor.query_processor.nodes.b_node_search_embedding import NodeSearchEmbedding
from processor.query_processor.nodes.c_node_search_embedding_hyde import NodeSearchEmbeddingHyde
from processor.query_processor.nodes.d_node_web_search_mcp import NodeWebSearchMcp
from processor.query_processor.nodes.e_node_rrf import NodeRrf
from processor.query_processor.nodes.f_node_rerank import NodeRerank
from processor.query_processor.nodes.g_node_answer_output import NodeAnswerOutput
from processor.query_processor.state import QueryGraphState

load_dotenv()


class KBQueryWorkflow:
    def __init__(self):
        print("初始化查询工作流...")
        self.workflow = StateGraph(QueryGraphState)
        self._init_nodes()
        self._register_nodes()
        self._setup_routes()
        self._compiled_app = None

    def run(self, initial_state: QueryGraphState, stream: bool = False):
        print("调用图...")
        if not self._compiled_app:
            self.compile()
        if stream:
            return self._compiled_app.stream(initial_state)
        return self._compiled_app.invoke(initial_state)

    def _init_nodes(self):
        print("实例化所有节点...")
        self.a_node_item_name_confirm = NodeItemNameConfirm()
        self.b_node_search_embedding = NodeSearchEmbedding()
        self.c_node_search_embedding_hyde = NodeSearchEmbeddingHyde()
        self.d_node_web_search_mcp = NodeWebSearchMcp()
        self.e_node_rrf = NodeRrf()
        self.f_node_rerank = NodeRerank()
        self.g_node_answer_output = NodeAnswerOutput()

    def _register_nodes(self):
        print("注册所有节点...")
        self.workflow.add_node("a_node_item_name_confirm", self.a_node_item_name_confirm)
        self.workflow.add_node("b_node_search_embedding", self.b_node_search_embedding)
        self.workflow.add_node("c_node_search_embedding_hyde", self.c_node_search_embedding_hyde)
        self.workflow.add_node("d_node_web_search_mcp", self.d_node_web_search_mcp)
        self.workflow.add_node("e_node_rrf", self.e_node_rrf)
        self.workflow.add_node("f_node_rerank", self.f_node_rerank)
        self.workflow.add_node("g_node_answer_output", self.g_node_answer_output)

    def _setup_routes(self):
        print("设置路由规则...")
        self.workflow.set_entry_point("a_node_item_name_confirm")
        self.workflow.add_conditional_edges(
            "a_node_item_name_confirm",
            self._route_after_item_name_confirm,
            {
                "b_node_search_embedding": "b_node_search_embedding",
                "c_node_search_embedding_hyde": "c_node_search_embedding_hyde",
                "d_node_web_search_mcp": "d_node_web_search_mcp",
                "g_node_answer_output": "g_node_answer_output",
            },
        )
        # 三路并行后汇入 RRF。RRF 只融合向量与 HyDE；联网结果在重排节点再合并。
        self.workflow.add_edge("b_node_search_embedding", "e_node_rrf")
        self.workflow.add_edge("c_node_search_embedding_hyde", "e_node_rrf")
        self.workflow.add_edge("d_node_web_search_mcp", "e_node_rrf")
        self.workflow.add_edge("e_node_rrf", "f_node_rerank")
        self.workflow.add_edge("f_node_rerank", "g_node_answer_output")
        self.workflow.add_edge("g_node_answer_output", END)

    def _route_after_item_name_confirm(self, state: QueryGraphState):
        print("路由-条件...")
        if state.get("answer"):
            return "g_node_answer_output"
        return ["b_node_search_embedding", "c_node_search_embedding_hyde", "d_node_web_search_mcp"]

    def compile(self):
        print("编译图...")
        if not self._compiled_app:
            self._compiled_app = self.workflow.compile()
        return self._compiled_app


_QUERY_WORKFLOW = None


def get_query_workflow() -> KBQueryWorkflow:
    """进程内只编译一次查询图，避免每个请求都重新 compile。"""
    global _QUERY_WORKFLOW
    if _QUERY_WORKFLOW is None:
        _QUERY_WORKFLOW = KBQueryWorkflow()
        _QUERY_WORKFLOW.compile()
    return _QUERY_WORKFLOW
