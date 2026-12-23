r"""Compose 透传的可选配置为空字符串时，应当作“未设置”，启动和读取配置都不能报错。

docker compose 里写 \${X:-} 时，宿主机没填 X，容器里拿到的是空字符串而不是“没有这个变量”。
"""
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# deploy/docker-compose.yml 与 docker-compose.lean.yml 里用 \${X:-} 透传、可能为空的变量
COMPOSE_EMPTY_VARS = [
    "SILICONFLOW_API_KEY", "LLM_API_BASE", "LLM_API_KEY", "LLM_MODEL", "ITEM_MODEL", "LLM_MAX_TOKENS",
    "EMBEDDING_API_BASE", "EMBEDDING_API_KEY", "RERANK_API_BASE", "RERANK_API_KEY", "REFUSAL_MIN_SCORE",
    "MINERU_API_TOKEN", "DASHSCOPE_API_KEY",
]
# 其他数字型配置，也确认空字符串不会让 int()/float() 报错
OTHER_NUMERIC_VARS = [
    "LLM_TIMEOUT", "LLM_MAX_RETRIES", "LLM_DEFAULT_TEMPERATURE", "EMBEDDING_DIM", "EMBEDDING_BATCH_SIZE",
    "EMBEDDING_TIMEOUT", "BGE_M3_TIMEOUT", "BGE_RERANKER_TIMEOUT", "RERANK_TIMEOUT", "APP_PORT",
]

SCRIPT = r'''
import os
from config import lm_config, embedding_config, reranker_config
from config.lm_config import DEFAULT_LLM_BASE_URL, DEFAULT_LLM_MODEL
from utils.evidence_guard import min_score, evidence_is_weak, select_citations
from utils.inference import factory
from utils import llm_utils

backend = os.environ["INFERENCE_BACKEND"]
assert lm_config.lm_config.base_url == DEFAULT_LLM_BASE_URL, lm_config.lm_config.base_url
assert lm_config.lm_config.llm_model == DEFAULT_LLM_MODEL
assert lm_config.lm_config.item_model == DEFAULT_LLM_MODEL
assert lm_config.lm_config.max_tokens == 0
assert lm_config.lm_config.timeout == 60.0
assert lm_config.lm_config.max_retries == 1
assert "max_tokens" not in lm_config.lm_config.extra_body
assert embedding_config.embedding_config.api_base == "https://api.siliconflow.cn/v1"
assert reranker_config.reranker_config.api_base == "https://api.siliconflow.cn/v1"
assert embedding_config.embedding_config.dim == 1024
expected = 0.12 if backend == "mock" else 0.15
assert min_score() == expected, min_score()
docs = [{"content": "资料", "score": 0.5, "source": "local"}]
assert evidence_is_weak(docs) is False
assert len(select_citations("回答", docs)) == 1
factory.reset_clients()
assert factory.get_embedding_client() is not None
assert factory.get_rerank_client() is not None
# 没有 Key 时创建客户端会报缺少凭据，这与空字符串无关；这里只确认创建过程不因空配置的类型转换失败
llm_utils._llm_client_cache.clear()
try:
    llm_utils.get_llm_client()
except Exception as exc:
    assert "credentials" in str(exc).lower(), repr(exc)
print("ok", backend)
'''


def _run(backend):
    env = {k: v for k, v in os.environ.items() if not k.startswith(("LLM_", "EMBEDDING_", "RERANK_", "VL_", "SILICONFLOW_", "OPENAI_"))}
    for name in COMPOSE_EMPTY_VARS + OTHER_NUMERIC_VARS:
        env[name] = ""
    env["LLM_THINKING_STYLE"] = "auto"
    env["INFERENCE_BACKEND"] = backend
    env["VECTOR_BACKEND"] = "local"
    return subprocess.run([sys.executable, "-c", SCRIPT], cwd=ROOT, env=env, capture_output=True, text=True, timeout=120)


def test_empty_compose_values_mock_backend():
    r = _run("mock")
    assert r.returncode == 0, r.stderr
    assert "ok mock" in r.stdout


def test_empty_compose_values_siliconflow_backend():
    r = _run("siliconflow")
    assert r.returncode == 0, r.stderr
    assert "ok siliconflow" in r.stdout


def test_invalid_refusal_score_falls_back(monkeypatch):
    from utils.evidence_guard import min_score

    monkeypatch.setenv("INFERENCE_BACKEND", "siliconflow")
    monkeypatch.setenv("REFUSAL_MIN_SCORE", "abc")
    assert min_score() == 0.15
    monkeypatch.setenv("REFUSAL_MIN_SCORE", "0.3")
    assert min_score() == 0.3
