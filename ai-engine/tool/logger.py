"""兼容原仓库节点里的 `from tool.logger import logger`。

原压缩包未包含 tool 目录，这里补一个标准库 logger，避免导入失败。
"""

import logging

logger = logging.getLogger("zhiqi.rag")
if not logger.handlers:
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s - %(name)s - %(levelname)s - %(message)s",
    )
