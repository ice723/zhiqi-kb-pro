"""把大模型调用异常转换成给用户看的中文提示。

原来流式回答出错时，页面会直接显示英文原文，例如
"Error code: 401 - Authentication Fails, Your api key is invalid"；
模型超时时页面可能一直空白直到连接超时。这里统一归类成简短中文提示，
原始异常只写日志。
"""

from __future__ import annotations

EMPTY_ANSWER_TEXT = "大模型这次没有返回内容，请稍后重试，或换一种问法。"
GENERIC_ERROR_TEXT = "生成回答时出现错误，请稍后重试。"


def _status_code(exc: BaseException):
    code = getattr(exc, "status_code", None)
    if isinstance(code, int):
        return code
    response = getattr(exc, "response", None)
    code = getattr(response, "status_code", None)
    return code if isinstance(code, int) else None


def friendly_llm_error(exc: BaseException) -> str:
    name = type(exc).__name__
    code = _status_code(exc)
    text = str(exc)
    if code is None:
        for c in (401, 402, 403, 429):
            if f"Error code: {c}" in text or f"HTTP {c}" in text:
                code = c
                break
    if code == 401 or "Authentication" in name:
        return "大模型服务鉴权失败（401），请检查大模型 API Key 是否正确。"
    if code == 402 or "Insufficient Balance" in text:
        return "大模型服务余额不足（402），请充值或更换可用的 API Key 后重试。"
    if code == 403 or "PermissionDenied" in name:
        return "大模型服务拒绝访问（403），请检查 API Key 的权限或模型名称。"
    if code == 404:
        return "大模型服务返回 404，请检查接口地址和模型名称是否正确。"
    if code == 429 or "RateLimit" in name:
        return "大模型服务请求过于频繁（429），请稍后再试。"
    if "Timeout" in name or "timed out" in text.lower():
        return "大模型服务响应超时，请稍后重试。"
    if code is not None and code >= 500:
        return f"大模型服务暂时不可用（{code}），请稍后重试。"
    if "Connection" in name or "connection" in text.lower():
        return "无法连接大模型服务，请检查网络或接口地址后重试。"
    return GENERIC_ERROR_TEXT
