package com.xuyu.chat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parsesHeadingsAndParagraphs() {
        val md = "# 标题一\n\n## 标题二\n### 场景\n第一段第一行\n第一段第二行\n\n第二段"
        val blocks = MarkdownParser.parse(md)
        assertEquals(5, blocks.size)
        assertEquals(MdBlock.Heading(1, "标题一"), blocks[0])
        assertEquals(MdBlock.Heading(2, "标题二"), blocks[1])
        assertEquals(MdBlock.Heading(3, "场景"), blocks[2])
        assertEquals(MdBlock.Paragraph("第一段第一行\n第一段第二行"), blocks[3])
        assertEquals(MdBlock.Paragraph("第二段"), blocks[4])
    }

    @Test
    fun parsesNestedAndLooseLists() {
        val md = "- 第一项\n  - 子项一\n  - 子项二\n- 第二项\n\n1. 步骤一\n2. 步骤二\n- [x] 已完成\n- [ ] 待办"
        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val list = blocks[0] as MdBlock.ListBlock
        assertEquals(8, list.items.size)
        assertEquals(MdListItem("•", "第一项", 0, false), list.items[0])
        assertEquals(MdListItem("◦", "子项一", 1, false), list.items[1])
        assertEquals(MdListItem("◦", "子项二", 1, false), list.items[2])
        assertEquals("第二项", list.items[3].text)
        assertEquals(MdListItem("1.", "步骤一", 0, true), list.items[4])
        assertEquals(MdListItem("2.", "步骤二", 0, true), list.items[5])
        assertEquals("☑", list.items[6].marker)
        assertEquals("已完成", list.items[6].text)
        assertEquals("☐", list.items[7].marker)
    }

    @Test
    fun parsesQuotesAndCodeFences() {
        val md = "> **苏晚**：“先坐吧。”\n> 第二行\n\n```kotlin\n# 这不是标题\nval x = 1\n```\n~~~\nplain\n~~~"
        val blocks = MarkdownParser.parse(md)
        assertEquals(3, blocks.size)
        assertEquals(MdBlock.Quote("**苏晚**：“先坐吧。”\n第二行"), blocks[0])
        assertEquals(MdBlock.Code("kotlin", "# 这不是标题\nval x = 1"), blocks[1])
        assertEquals(MdBlock.Code("", "plain"), blocks[2])
    }

    @Test
    fun parsesTablesAndPadsShortRows() {
        val md = "对比：\n\n| 方案 | 价格 | 速度 |\n| --- | :---: | ---: |\n| 基础版 | 免费 | 快 |\n| 专业版 | 30 元 |\n\n收尾段落。"
        val blocks = MarkdownParser.parse(md)
        assertEquals(3, blocks.size)
        assertEquals(MdBlock.Paragraph("对比："), blocks[0])
        val table = blocks[1] as MdBlock.Table
        assertEquals(listOf("方案", "价格", "速度"), table.header)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("基础版", "免费", "快"), table.rows[0])
        assertEquals(listOf("专业版", "30 元", ""), table.rows[1])
        assertEquals(MdBlock.Paragraph("收尾段落。"), blocks[2])
    }

    @Test
    fun parsesDividerAndStopsParagraphAtList() {
        val md = "一段说明\n- 项目一\n- 项目二\n\n---\n\n结尾"
        val blocks = MarkdownParser.parse(md)
        assertEquals(4, blocks.size)
        assertEquals(MdBlock.Paragraph("一段说明"), blocks[0])
        assertTrue(blocks[1] is MdBlock.ListBlock)
        assertEquals(MdBlock.Divider, blocks[2])
        assertEquals(MdBlock.Paragraph("结尾"), blocks[3])
    }

    @Test
    fun emptyAndPlainInputsAreSafe() {
        assertTrue(MarkdownParser.parse("").isEmpty())
        val plain = MarkdownParser.parse("只有一行普通文字，没有 Markdown。")
        assertEquals(1, plain.size)
        assertFalse(plain[0] is MdBlock.Table)
    }
}