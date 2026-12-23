"""大模型配置。

- 业务对话/信息抽取：默认硅基流动 Qwen/Qwen3-8B（OpenAI 兼容接口），也可换成 DeepSeek 等兼容服务
- 图片理解（VL）：复用 DashScope qwen3-vl-plus
- 两套配置分开，Key 也分开，方便分别替换

思考模式开关：
- 硅基流动等平台用 {"enable_thinking": false}
- DeepSeek 官方接口默认开启思考，关闭写法是 {"thinking": {"type": "disabled"}}
  （见 https://api-docs.deepseek.com/zh-cn/guides/thinking_mode）
默认按 LLM_API_BASE 的域名自动选择写法，也可用 LLM_THINKING_STYLE 指定。
"""

from dataclasses import dataclass, field
from typing import Any, Dict, Optional
from urllib.parse import urlparse

from config.env_loader import env_float, env_int, env_json, env_str

DEFAULT_LLM_BASE_URL = "https://api.siliconflow.cn/v1"
DEFAULT_LLM_MODEL = "Qwen/Qwen3-8B"
DEFAULT_VL_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1"
DEFAULT_VL_MODEL = "qwen3-vl-plus"

_TRUE_VALUES = {"1", "true", "yes", "on"}


@dataclass
class LLMConfig:
    base_url: str
    api_key: str
    llm_model: str
    item_model: str
    llm_temperature: float
    extra_body: Dict[str, Any] = field(default_factory=dict)

    vl_base_url: str = DEFAULT_VL_BASE_URL
    vl_api_key: str = ""
    vl_model: str = DEFAULT_VL_MODEL
    # 单次生成的最大输出 token 数；0 表示不设置，沿用服务端默认
    max_tokens: int = 0
    # 单次请求超时（秒）。默认 60，配合最多重试 1 次，最坏约 2 分钟内返回，早于 Java 侧 SSE 的 180 秒超时
    timeout: float = 60.0
    max_retries: int = 1


def thinking_style(base_url: str, override: str = "") -> str:
    """返回思考开关的参数写法：deepseek 或 enable_thinking。"""
    style = (override or "").strip().lower()
    if style in {"deepseek", "enable_thinking"}:
        return style
    host = (urlparse(base_url or "").hostname or "").lower()
    if host == "deepseek.com" or host.endswith(".deepseek.com"):
        return "deepseek"
    return "enable_thinking"


def build_extra_body(base_url: str, enable_thinking: bool, style: str = "", explicit: Optional[Dict[str, Any]] = None, max_tokens: int = 0) -> Dict[str, Any]:
    if explicit is not None:
        body: Dict[str, Any] = dict(explicit)
    elif thinking_style(base_url, style) == "deepseek":
        body = {"thinking": {"type": "enabled" if enable_thinking else "disabled"}}
    else:
        body = {"enable_thinking": bool(enable_thinking)}
    # langchain-openai 会把 max_tokens 改名为 max_completion_tokens，DeepSeek 文档里的参数名是 max_tokens，
    # 所以通过 extra_body 原样传 max_tokens。
    if max_tokens and "max_tokens" not in body:
        body["max_tokens"] = int(max_tokens)
    return body


def _build_extra_body(base_url: str) -> Dict[str, Any]:
    """默认关闭思考模式，避免 JSON 抽取被思维链干扰，也减少输出 token。"""
    explicit = env_json("LLM_EXTRA_BODY")
    enable = env_str("LLM_ENABLE_THINKING", default="0").lower() in _TRUE_VALUES
    return build_extra_body(base_url, enable, env_str("LLM_THINKING_STYLE", default="auto"), explicit, env_int("LLM_MAX_TOKENS", default=0))


_base_url = env_str("LLM_API_BASE", "OPENAI_API_BASE", default=DEFAULT_LLM_BASE_URL)

lm_config = LLMConfig(
    base_url=_base_url,
    api_key=env_str("LLM_API_KEY", "SILICONFLOW_API_KEY", "OPENAI_API_KEY"),
    llm_model=env_str("LLM_MODEL", "LLM_DEFAULT_MODEL", default=DEFAULT_LLM_MODEL),
    item_model=env_str("ITEM_MODEL", "LLM_MODEL", "LLM_DEFAULT_MODEL", default=DEFAULT_LLM_MODEL),
    llm_temperature=env_float("LLM_DEFAULT_TEMPERATURE", default=0.1),
    extra_body=_build_extra_body(_base_url),
    vl_base_url=env_str("VL_API_BASE", "DASHSCOPE_API_BASE", "OPENAI_API_BASE", default=DEFAULT_VL_BASE_URL),
    vl_api_key=env_str("VL_API_KEY", "DASHSCOPE_API_KEY", "OPENAI_API_KEY"),
    vl_model=env_str("VL_MODEL", default=DEFAULT_VL_MODEL),
    max_tokens=env_int("LLM_MAX_TOKENS", default=0),
    timeout=env_float("LLM_TIMEOUT", default=60.0),
    max_retries=env_int("LLM_MAX_RETRIES", default=1),
)
