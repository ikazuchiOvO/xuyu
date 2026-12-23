package com.xuyu.chat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoiceParserTest {

    @Test
    fun splitsBodyAndStandardChoiceBlock() {
        val content = """### 场景
雨还在下。

### 对白
> **苏晚**：“先坐吧。”

### 进展
- **要点：**她把书推到你面前。

---
**接下来，你想怎么做？**
A. 翻开那本《海风与灯塔》
B. 问她书架最高处的牛皮纸书
C. 先坐到窗边听雨"""
        val parsed = ChoiceParser.parse(content)
        assertTrue(parsed.body.endsWith("她把书推到你面前。"))
        assertTrue(!parsed.body.contains("接下来"))
        assertTrue(!parsed.body.contains("翻开那本"))
        assertEquals(3, parsed.choices.size)
        assertEquals("A", parsed.choices[0].label)
        assertEquals("翻开那本《海风与灯塔》", parsed.choices[0].text)
        assertEquals("B", parsed.choices[1].label)
        assertEquals("问她书架最高处的牛皮纸书", parsed.choices[1].text)
        assertEquals("C", parsed.choices[2].label)
        assertEquals(3, parsed.choices.size)
    }

    @Test
    fun parsesLabeledOptionsWithoutHeadingAndConsumesDivider() {
        val content = "正文最后一行。\n\n---\nA. 选项一\nB. 选项二\nC. 选项三"
        val parsed = ChoiceParser.parse(content)
        assertEquals("正文最后一行。", parsed.body)
        assertEquals(listOf("A", "B", "C"), parsed.choices.map { it.label })
        assertEquals(listOf("选项一", "选项二", "选项三"), parsed.choices.map { it.text })
    }

    @Test
    fun handlesBoldAndBulletFormattedOptions() {
        val content = "正文。\n\n**接下来你想怎么做？**\n- **A.** **推门进去**\n- **B.** 转身离开\n- C、站在门口犹豫"
        val parsed = ChoiceParser.parse(content)
        assertEquals("正文。", parsed.body)
        assertEquals(3, parsed.choices.size)
        assertEquals("推门进去", parsed.choices[0].text)
        assertEquals("转身离开", parsed.choices[1].text)
        assertEquals("站在门口犹豫", parsed.choices[2].text)
    }

    @Test
    fun bulletOnlyListNeedsOptionsHeading() {
        val withHeading = "正文。\n\n### 你的选择\n- 走过去\n- 留在原地\n- 大声喊他"
        val parsed = ChoiceParser.parse(withHeading)
        assertEquals("正文。", parsed.body)
        assertEquals(listOf("A", "B", "C"), parsed.choices.map { it.label })
        assertEquals("大声喊他", parsed.choices[2].text)

        val normalList = "正文：\n- 第一点\n- 第二点\n- 第三点"
        val notChoices = ChoiceParser.parse(normalList)
        assertTrue(notChoices.choices.isEmpty())
        assertEquals(normalList, notChoices.body)
    }

    @Test
    fun parsesNumberedOptions() {
        val parsed = ChoiceParser.parse("正文。\n\n**下一步行动**\n1. 打开箱子\n2. 检查门锁")
        assertEquals("正文。", parsed.body)
        assertEquals(listOf("1", "2"), parsed.choices.map { it.label })
        assertEquals("打开箱子", parsed.choices[0].text)
    }

    @Test
    fun requiresAtLeastTwoChoicesAndNonEmptyBody() {
        val single = "正文。\n\nA. 只有一个选项"
        assertTrue(ChoiceParser.parse(single).choices.isEmpty())
        val onlyChoices = "**接下来，你想怎么做？**\nA. 选项一\nB. 选项二"
        val parsed = ChoiceParser.parse(onlyChoices)
        assertTrue(parsed.choices.isEmpty())
        assertEquals(onlyChoices, parsed.body)
        val partialStreaming = "正文。\n\n---\n**接下来，你想怎么做？**\nA. 选项一\nB."
        assertTrue(ChoiceParser.parse(partialStreaming).choices.isEmpty())
    }

    @Test
    fun plainTextIsReturnedUnchanged() {
        val text = "只是普通的段落。\n\n> 还有一句引用。"
        val parsed = ChoiceParser.parse(text)
        assertEquals(text, parsed.body)
        assertTrue(parsed.choices.isEmpty())
    }

    @Test
    fun parsesChoicesEvenWhenContentFollowsBelowThem() {
        val content = """她合上笔记本。

---
**接下来，你想怎么做？**
A. 走过去问她
B. 先看看窗外
C. 继续埋头看书

<div class="status">好感度：35</div>"""
        val parsed = ChoiceParser.parse(content)
        assertEquals("她合上笔记本。", parsed.body)
        assertEquals(listOf("A", "B", "C"), parsed.choices.map { it.label })
        assertEquals(listOf("走过去问她", "先看看窗外", "继续埋头看书"), parsed.choices.map { it.text })
        assertTrue(parsed.tail.contains("<div class=\"status\">好感度：35</div>"))
    }

    @Test
    fun parsesChoicesWithTrailingNoteOrBoldOptionLinks() {
        val withNote = "正文段落。\n\n**接下来，你想怎么做？**\nA. 选项一\nB. 选项二\n（也可以直接输入你想做的事）"
        val parsed = ChoiceParser.parse(withNote)
        assertEquals("正文段落。", parsed.body)
        assertEquals(2, parsed.choices.size)
        assertEquals("（也可以直接输入你想做的事）", parsed.tail)

        val nonEndNumbered = "正文。\n\n**下一步行动**\n1. 打开箱子\n2. 检查门锁\n\n然后她转身离开。"
        val parsed2 = ChoiceParser.parse(nonEndNumbered)
        assertEquals("正文。", parsed2.body)
        assertEquals(2, parsed2.choices.size)
        assertEquals("然后她转身离开。", parsed2.tail)

        // 正文里的编号列表（后方还有正文且无选项标题）不应被误判
        val bodyList = "正文。\n\n1. 第一步\n2. 第二步\n\n后面的段落。"
        assertTrue(ChoiceParser.parse(bodyList).choices.isEmpty())

        // 代码块中的选项样式内容不解析
        val fenced = "正文。\n\n```\nA. 选项一\nB. 选项二\n```\n结束"
        assertTrue(ChoiceParser.parse(fenced).choices.isEmpty())
    }
}
