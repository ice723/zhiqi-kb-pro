"""MOCK 模式下的大模型替身。

只实现本项目实际用到的 invoke / stream 接口，返回可预期的中文结果，
方便在没有 API Key 时把入库和问答链路跑通。回答会带上引用编号，
但内容来自检索切片的摘录，不是真实大模型生成。
"""

from __future__ import annotations

import json
import re
from typing import Any, Iterator, List


class _Msg:
    def __init__(self, content: str) -> None:
        self.content = content


class MockChatModel:
    """与 ChatOpenAI 最小兼容的模拟客户端。"""

    def invoke(self, prompt: Any) -> _Msg:
        text = _prompt_text(prompt)
        return _Msg(self._complete(text))

    def stream(self, prompt: Any) -> Iterator[_Msg]:
        content = self._complete(_prompt_text(prompt))
        # 按句切开，模拟流式增量
        parts = re.split(r"(?<=[。！？\n])", content)
        for part in parts:
            if part:
                yield _Msg(part)

    def _complete(self, text: str) -> str:
        if "item_names" in text and "rewritten_query" in text:
            return json.dumps({"item_names": [], "rewritten_query": _extract_query(text)}, ensure_ascii=False)
        if "假设" in text or "hypothetical" in text.lower() or "请写一段" in text:
            query = _extract_query(text)
            return f"{query}。根据资料，相关说明如下。"
        if "识别" in text and ("商品" in text or "主体" in text or "文件名" in text):
            match = re.search(r"文件名：\s*(.+)", text)
            return (match.group(1).strip() if match else "未命名资料")[:40]
        facts = _structured_facts(text)
        if facts:
            query = _extract_query(text)
            lines = [line.strip()[2:] for line in facts.splitlines() if line.strip().startswith("- ")]
            chosen = ""
            best = -1
            for line in lines:
                score = sum(1 for token in set(query) if token.strip() and token in line)
                if score > best:
                    best = score
                    chosen = line
            if chosen:
                return f"根据已收录的招生数据：{chosen}。以上数字来自结构化招生记录。[1]"
            if "没有收录" in facts:
                return "当前资料库未收录该条件下的准确数字，建议前往留言咨询。"
        return _mock_answer(text)


def _prompt_text(prompt: Any) -> str:
    if isinstance(prompt, str):
        return prompt
    if isinstance(prompt, list):
        parts: List[str] = []
        for item in prompt:
            content = getattr(item, "content", None)
            parts.append(content if isinstance(content, str) else str(item))
        return "\n".join(parts)
    return str(prompt)


def _extract_query(text: str) -> str:
    # 提示词说明里也会出现【用户问题】，取最后一次标记后面的内容
    labeled = re.findall(r"(?m)^【用户问题】\s*\n(.+)$", text)
    if labeled:
        return labeled[-1].strip()[:200]
    for pattern in (r"当前用户问题：\s*(.+)", r"rewritten_query.*?([^\n]+)"):
        match = re.search(pattern, text)
        if match:
            return match.group(1).strip()[:200]
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    return lines[-1][:200] if lines else "用户问题"


def _structured_facts(prompt: str) -> str:
    marker = "\n【结构化数据】\n"
    if marker not in prompt:
        return ""
    facts = prompt.rsplit(marker, 1)[1]
    facts = facts.split("【历史对话】", 1)[0].strip()
    if not facts or facts == "无结构化数据":
        return ""
    return facts


def _reference_text(prompt: str) -> str:
    if "【参考内容】" not in prompt:
        return ""
    ref = prompt.split("【参考内容】", 1)[1]
    return ref.split("【历史对话】", 1)[0].strip()


def _mock_answer(prompt: str) -> str:
    """只从【参考内容】里摘句子，避免把提示词里的示例编号当成资料。"""
    ref = _reference_text(prompt)
    if not ref or ref == "无参考内容":
        return "根据当前知识库，没有找到足够依据回答这个问题。"

    query = _extract_query(prompt)
    best: tuple[int, str, str] | None = None
    for part in re.split(r"\n(?=\[\d+\])", ref):
        match = re.match(r"\[(\d+)\][^\n]*\n(.*)", part, flags=re.S)
        if not match:
            continue
        idx, body = match.group(1), match.group(2)
        for sentence in re.split(r"(?<=[。！？\n])", body):
            text = re.sub(r"^#+\s*", "", sentence)
            text = re.sub(r"\s+", " ", text).strip()
            if not text:
                continue
            score = sum(1 for token in set(query) if token.strip() and token in text)
            if best is None or score > best[0]:
                best = (score, idx, text)
    if best is None:
        snippet = re.sub(r"\s+", " ", ref)[:180]
        return f"根据资料记载：{snippet} [1]"
    return f"根据资料记载：{best[2]} [{best[1]}]"
