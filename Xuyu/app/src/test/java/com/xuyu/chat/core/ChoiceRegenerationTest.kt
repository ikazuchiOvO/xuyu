package com.xuyu.chat.core

import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.MessageVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoiceRegenerationTest {

    private fun msg(role: String, content: String, error: String? = null) = ChatMessage(
        role = role,
        variants = listOf(MessageVariant(content = content, error = error))
    )

    @Test
    fun replaceChoicesKeepsBodyHeadingAndTail() {
        val content = """她合上笔记本。

---
**接下来，你想怎么做？**
A. 走过去问她
B. 先看看窗外
C. 继续埋头看书

<div class="status">好感度：35</div>"""
        val newChoices = listOf(
            ChoiceOption("A", "轻轻敲了敲柜台"),
            ChoiceOption("B", "问她笔记本里写了什么"),
            ChoiceOption("C", "把伞递给她，等她开口")
        )
        val replaced = ChoiceParser.replaceChoices(content, newChoices)
        assertTrue(replaced != null)
        replaced!!
        assertTrue(replaced.contains("她合上笔记本。"))
        assertTrue(replaced.contains("**接下来，你想怎么做？**"))
        assertTrue(replaced.contains("A. 轻轻敲了敲柜台"))
        assertTrue(replaced.contains("B. 问她笔记本里写了什么"))
        assertTrue(replaced.contains("C. 把伞递给她，等她开口"))
        assertFalse(replaced.contains("走过去问她"))
        assertTrue(replaced.contains("<div class=\"status\">好感度：35</div>"))
        val parsed = ChoiceParser.parse(replaced)
        assertEquals("她合上笔记本。", parsed.body)
        assertEquals(newChoices.map { it.text }, parsed.choices.map { it.text })
        assertTrue(parsed.tail.contains("好感度：35"))
    }

    @Test
    fun replaceChoicesReturnsNullWhenNoChoiceBlock() {
        assertNull(ChoiceParser.replaceChoices("只有正文，没有选项。", listOf(ChoiceOption("A", "选项"))))
    }

    @Test
    fun parseOptionsHandlesCommonModelShapes() {
        val plain = "A. 选项一\nB. 选项二\nC. 选项三"
        assertEquals(listOf("A", "B", "C"), ChoiceParser.parseOptions(plain).map { it.label })
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(plain).map { it.text })

        val fenced = "```\nA. 选项一\nB. 选项二\nC. 选项三\n```"
        assertEquals(3, ChoiceParser.parseOptions(fenced).size)

        val bullet = "好的，这是新选项：\n- 选项一\n- 选项二\n- 选项三"
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(bullet).map { it.text })

        val json = "[\"选项一\", \"选项二\", \"选项三\"]"
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(json).map { it.text })

        assertTrue(ChoiceParser.parseOptions("").isEmpty())
    }

    @Test
    fun buildChoiceRegenerationIncludesReplyOldOptionsAndHistory() {
        val character = Character(id = "c1", name = "苏晚", description = "书店店主")
        val history = listOf(
            msg("assistant", "欢迎光临。"),
            msg("user", "雨好大，我能在这里躲一会儿吗？"),
            msg("assistant", "已删除消息", error = "失败")
        )
        val body = "苏晚把毛巾递给你，指了指窗边的座位。"
        val oldChoices = listOf(
            ChoiceOption("A", "接过毛巾道谢"),
            ChoiceOption("B", "问她书店几点关门"),
            ChoiceOption("C", "站在门口看雨")
        )
        val payload = PromptBuilder.buildChoiceRegeneration(
            character = character,
            historyBeforeReply = history,
            replyBody = body,
            oldChoices = oldChoices,
            settings = AppSettings(userName = "阿青")
        )
        assertTrue(payload.system.contains("只输出 3 行"))
        assertTrue(payload.system.contains("选项标签使用 A. / B. / C."))
        // History is kept (minus errored messages) and ends with the option-generation request.
        assertTrue(payload.messages.any { it.role == "assistant" && it.content.contains("欢迎光临") })
        assertTrue(payload.messages.any { it.role == "user" && it.content.contains("雨好大") })
        assertFalse(payload.messages.any { it.content.contains("已删除消息") })
        val last = payload.messages.last()
        assertEquals("user", last.role)
        assertTrue(last.content.contains(body))
        assertTrue(last.content.contains("A. 接过毛巾道谢"))
        assertTrue(last.content.contains("C. 站在门口看雨"))
        assertTrue(last.content.contains("只输出三行"))
    }

    @Test
    fun parseOptionsSurvivesReasoningTagsInlineAndBlockquoteShapes() {
        val withThink = "<think>先想想剧情……</think>\nA. 选项一\nB. 选项二\nC. 选项三"
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(withThink).map { it.text })

        val inline = "A. 选项一；B. 选项二；C. 选项三"
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(inline).map { it.text })

        val quoted = "> A. **选项一**\n> B. 选项二\n> C. 选项三"
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(quoted).map { it.text })

        val jsonObject = "{\"options\": [\"选项一\", \"选项二\", \"选项三\"]}"
        assertEquals(listOf("选项一", "选项二", "选项三"), ChoiceParser.parseOptions(jsonObject).map { it.text })

        val prose = "好的，这是三个全新的方向：\n\nA、走向窗边看看雨\nB、问她书店几点关门\nC、把伞递给她"
        assertEquals(3, ChoiceParser.parseOptions(prose).size)
        assertEquals("走向窗边看看雨", ChoiceParser.parseOptions(prose).first().text)

        // If the model echoes a full preset-formatted reply with other lists, take the trailing A/B/C block.
        val fullReply = """### 场景
雨夜书店。

### 进展
1. 她合上书本
2. 她看向门口
3. 灯光闪了一下

---
**接下来，你想怎么做？**
A. 走向窗边看看雨
B. 问她书店几点关门
C. 把伞递给她"""
        val parsedFull = ChoiceParser.parseOptions(fullReply)
        assertEquals(listOf("走向窗边看看雨", "问她书店几点关门", "把伞递给她"), parsedFull.map { it.text })
    }


    @Test
    fun buildChoiceRegenerationCarriesActivePresetRequirements() {
        val character = Character(id = "c1", name = "苏晚")
        val history = listOf(msg("user", "你好"))
        val oldChoices = listOf(
            ChoiceOption("A", "选项一"),
            ChoiceOption("B", "选项二"),
            ChoiceOption("C", "选项三")
        )
        val legacyPreset = ChatPreset(
            id = "p1",
            name = "古风预设",
            formatPrompt = "所有选项必须用【行动】开头，并保持古风语气。",
            choicesEnabled = true
        )
        val legacyPayload = PromptBuilder.buildChoiceRegeneration(
            character = character,
            historyBeforeReply = history,
            replyBody = "她推开门。",
            oldChoices = oldChoices,
            settings = AppSettings(userName = "阿青"),
            preset = legacyPreset
        )
        assertTrue(legacyPayload.system.contains("【当前预设的要求（重要）】"))
        assertTrue(legacyPayload.system.contains("所有选项必须用【行动】开头，并保持古风语气。"))
        assertTrue(legacyPayload.system.contains("结尾选项 · 必须遵守"))

        val customPromptPayload = PromptBuilder.buildChoiceRegeneration(
            character = character,
            historyBeforeReply = history,
            replyBody = "她推开门。",
            oldChoices = oldChoices,
            settings = AppSettings(userName = "阿青"),
            preset = legacyPreset.copy(choicesPrompt = "自定义要求：每个选项必须以【古风抉择】开头。")
        )
        assertTrue(customPromptPayload.system.contains("自定义要求：每个选项必须以【古风抉择】开头。"))
        assertFalse(customPromptPayload.system.contains("【结尾选项 · 必须遵守】"))

        val stJson = """
            {
              "prompts": [
                {"identifier": "main", "content": "你是小说助手。"},
                {"identifier": "optionStyle", "name": "选项格式", "content": "每个选项必须以【抉择】标签开头，并控制在 20 字以内。"},
                {"identifier": "disabledStyle", "name": "禁用条目", "content": "不应出现的选项要求。"},
                {"identifier": "chatHistory", "marker": true}
              ],
              "prompt_order": [{"character_id": 100001, "order": [
                {"identifier": "main", "enabled": true},
                {"identifier": "optionStyle", "enabled": true},
                {"identifier": "disabledStyle", "enabled": false},
                {"identifier": "chatHistory", "enabled": true}
              ]}]
            }
        """.trimIndent()
        val stPreset = ChatPreset(id = "p2", name = "酒馆预设", stPresetJson = stJson)
        val stPayload = PromptBuilder.buildChoiceRegeneration(
            character = character,
            historyBeforeReply = history,
            replyBody = "她推开门。",
            oldChoices = oldChoices,
            settings = AppSettings(userName = "阿青"),
            preset = stPreset
        )
        assertTrue(stPayload.system.contains("每个选项必须以【抉择】标签开头，并控制在 20 字以内。"))
        assertFalse(stPayload.system.contains("不应出现的选项要求。"))
    }

}