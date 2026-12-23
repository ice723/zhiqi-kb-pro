"""不同标题的短小节不应被合并成一个切片。"""
from processor.import_processor.nodes.d_node_document_split import NodeDocumentSplit

MD = """# 管理办法（测试）

## 第一章

### 第一条 年假

申请连续 3 天及以上的年假，应提前 5 个工作日提交。

### 第二条 病假

病假期间工资按本人基本工资的 70% 发放。

### 第三条 密码

办公账号密码每 60 天更换一次。
"""


def test_short_sections_keep_their_own_titles():
    node = NodeDocumentSplit()
    sections, title_count, lines = node._step_2_split_by_title(MD, "管理办法")
    chunks = node._step_4_refine_chunks(sections)
    titles = [c["title"] for c in chunks]
    assert "### 第一条 年假" in titles
    assert "### 第三条 密码" in titles
    for c in chunks:
        if c["title"] == "### 第一条 年假":
            assert "密码" not in c["content"]
        if c["title"] == "### 第三条 密码":
            assert "年假" not in c["content"]


def test_heading_only_sections_are_merged_into_next():
    node = NodeDocumentSplit()
    sections, _, _ = node._step_2_split_by_title(MD, "管理办法")
    chunks = node._step_4_refine_chunks(sections)
    for c in chunks:
        assert (c["content"] or "").strip() != (c["title"] or "").strip(), c
    first = [c for c in chunks if "第一条 年假" in c["content"]][0]
    assert "## 第一章" in first["content"]
