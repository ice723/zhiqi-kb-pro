"""HyDE 开关。

原评测记录过：HyDE 会增加明显延迟，且在部分题上是负收益。
因此提供三档：
- off：从不跑 HyDE
- on：总是跑
- auto：短直问关闭，口语化或较长的问题开启
"""

from __future__ import annotations

import os
import re

_COLLOQUIAL = re.compile(r"(咋|怎么弄|啥|呗|啊\？|嘛|玩意|这个东东|咋整)")


def current_mode(override: str | None = None) -> str:
    raw = (override or os.getenv("HYDE_MODE") or "auto").strip().lower()
    if raw in {"0", "false", "off", "no"}:
        return "off"
    if raw in {"1", "true", "on", "yes"}:
        return "on"
    return "auto"


def should_run_hyde(query: str, override: str | None = None) -> bool:
    mode = current_mode(override)
    if mode == "off":
        return False
    if mode == "on":
        return True
    text = (query or "").strip()
    if len(text) >= 18:
        return True
    return bool(_COLLOQUIAL.search(text))
