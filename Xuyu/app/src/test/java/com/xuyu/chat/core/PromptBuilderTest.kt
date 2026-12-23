package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.MessageVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {

    private fun char(book: List<LoreEntry> = emptyList()) = Character(
        id = "c1",
        name = "苏晚",
        description = "拾光书店的店主，{{user}}的旧识。",
        personality = "温柔，带一点幽默。",
        scenario = "雨夜的书店。",
        firstMes = "欢迎光临。",
        mesExample = "<START>\n{{user}}: 可以只坐着吗？\n{{char}}: 当然可以。\n继续回答。\n<START>\n{{user}}: 第二段示例\n{{char}}: 好。",
        postHistoryInstructions = "请用{{char}}的口吻，不要替{{user}}行动。",
        book = book
    )

    private fun msg(role: String, content: String, error: String? = null) = ChatMessage(
        role = role,
        variants = listOf(MessageVariant(content = content, error = error))
    )

    @Test
    fun macrosAreReplaced() {
        assertEquals("苏晚对旅人笑。", PromptBuilder.applyMacros("{{char}}对{{ user }}笑。", "苏晚", "旅人"))
        assertEquals("hello", PromptBuilder.applyMacros("hello", "苏晚", "旅人"))
    }

    @Test
    fun buildsSystemPromptWithPersonaCharacterAndLore() {
        val book = listOf(
            LoreEntry(comment = "书店", keys = listOf("书店", "阁楼"), content = "阁楼有海景窗。", order = 100, position = 1),
            LoreEntry(comment = "前设定", keys = listOf("书店"), content = "开门前要擦柜台。", order = 10, position = 0),
            LoreEntry(comment = "无关", keys = listOf("飞船"), content = "不会触发。", order = 20, position = 1),
            LoreEntry(comment = "深度", keys = listOf("阁楼"), content = "阁楼有秘密。", order = 30, position = 4, depth = 2)
        )
        val settings = AppSettings(userName = "阿青", userPersona = "第一次来小城。")
        val history = listOf(
            msg("assistant", "欢迎光临。"),
            msg("user", "我在书店里逛了一圈，能去阁楼看看吗？")
        )
        val payload = PromptBuilder.build(char(book), history, settings, ApiProfile(maxTokens = 256, contextWindow = 8192))
        assertTrue(payload.system.contains(PromptBuilder.DEFAULT_ROLEPLAY_PROMPT))
        assertTrue(payload.system.contains("用户称呼：阿青"))
        assertTrue(payload.system.contains("用户设定：第一次来小城。"))
        assertTrue(payload.system.contains("角色描述：\n拾光书店的店主，阿青的旧识。"))
        assertTrue(payload.system.contains("[相关世界设定]\n开门前要擦柜台。"))
        assertTrue(payload.system.contains("[补充设定]\n阁楼有海景窗。"))
        assertFalse(payload.system.contains("不会触发"))
        assertEquals(1, payload.depthInjections.size)
        assertEquals(2, payload.depthInjections[0].depth)
        assertEquals("阁楼有秘密。", payload.depthInjections[0].content)
        assertEquals("请用苏晚的口吻，不要替阿青行动。", payload.postHistoryInstructions)
        // Two example blocks (2 + 2 messages), then history (2 messages)
        assertEquals(6, payload.messages.size)
        assertEquals("user", payload.messages[0].role)
        assertEquals("可以只坐着吗？", payload.messages[0].content)
        assertEquals("assistant", payload.messages[1].role)
        assertEquals("当然可以。\n继续回答。", payload.messages[1].content)
        assertEquals("user", payload.messages[2].role)
        assertEquals("第二段示例", payload.messages[2].content)
        assertEquals("assistant", payload.messages[3].role)
        assertEquals("好。", payload.messages[3].content)
        assertEquals("assistant", payload.messages[4].role)
        assertEquals("欢迎光临。", payload.messages[4].content)
        assertEquals("user", payload.messages[5].role)
        assertEquals("我在书店里逛了一圈，能去阁楼看看吗？", payload.messages[5].content)
    }

    @Test
    fun selectiveEntriesNeedSecondaryKey() {
        val entry = LoreEntry(
            keys = listOf("钥匙"), secondaryKeys = listOf("抽屉"), selective = true,
            content = "备用钥匙在抽屉里。", position = 1
        )
        val c = char(listOf(entry))
        val settings = AppSettings()
        val p1 = PromptBuilder.build(c, listOf(msg("user", "钥匙在哪里？")), settings, ApiProfile())
        assertFalse(p1.system.contains("备用钥匙在抽屉里。"))
        val p2 = PromptBuilder.build(c, listOf(msg("user", "钥匙在抽屉里吗？")), settings, ApiProfile())
        assertTrue(p2.system.contains("备用钥匙在抽屉里。"))
    }

    @Test
    fun characterSystemPromptOverridesGlobal() {
        val c = char().copy(systemPrompt = "只用古风说话。")
        val settings = AppSettings(systemPrompt = "全局提示词")
        val payload = PromptBuilder.build(c, listOf(msg("user", "你好")), settings, ApiProfile())
        assertTrue(payload.system.startsWith("只用古风说话。"))
        assertFalse(payload.system.contains("全局提示词"))
    }

    @Test
    fun globalPromptUsedWhenCharacterHasNone() {
        val settings = AppSettings(systemPrompt = "自定义全局提示词")
        val payload = PromptBuilder.build(char(), listOf(msg("user", "你好")), settings, ApiProfile())
        assertTrue(payload.system.startsWith("自定义全局提示词"))
        assertFalse(payload.system.contains(PromptBuilder.DEFAULT_ROLEPLAY_PROMPT))
    }

    @Test
    fun trimsOldHistoryToFitContextAndKeepsLatest() {
        val c = char()
        val history = (1..40).map { i ->
            msg(if (i % 2 == 0) "assistant" else "user", "第 $i 条消息：" + "很长很长的内容".repeat(12))
        }
        val profile = ApiProfile(maxTokens = 256, contextWindow = 1600)
        val payload = PromptBuilder.build(c, history, AppSettings(), profile)
        assertTrue(payload.messages.size < 40)
        assertTrue(payload.messages.last().content.startsWith("第 40 条消息"))
        assertTrue(payload.messages.none { it.content.startsWith("第 1 条消息") })
        // Examples fit in the budget and are kept; old chat history is trimmed while the newest message stays.
        assertTrue(payload.messages.any { it.content == "第二段示例" })
        assertTrue(payload.messages.size < 44)
    }

    @Test
    fun skipsErroredMessages() {
        val history = listOf(
            msg("user", "第一句"),
            msg("assistant", "坏掉的一半", error = "网络错误"),
            msg("user", "第二句")
        )
        val payload = PromptBuilder.build(char(), history, AppSettings(), ApiProfile())
        val historyMessages = payload.messages.takeLast(2)
        assertEquals(listOf("第一句", "第二句"), historyMessages.map { it.content })
    }

    @Test
    fun estimateTokensCountsCjkAndAscii() {
        assertEquals(4, PromptBuilder.estimateTokens("你好世界"))
        assertEquals(2, PromptBuilder.estimateTokens("abcdefgh"))
        assertEquals(0, PromptBuilder.estimateTokens(""))
    }

    @Test
    fun appendsPresetFormatAndChoiceInstructions() {
        val settings = AppSettings(userName = "阿青")
        val story = PresetDefaults.builtins.first { it.id == PresetDefaults.DEFAULT_ID }
        val payload = PromptBuilder.build(char(), listOf(msg("user", "你好")), settings, ApiProfile(), story)
        assertTrue(payload.system.contains("[输出格式预设：剧情演绎 · 带选项]"))
        assertTrue(payload.system.contains("### 场景"))
        assertTrue(payload.system.contains("### 对白"))
        assertTrue(payload.system.contains("### 进展"))
        assertTrue(payload.system.contains("**接下来，你想怎么做？**"))
        // Macros inside the preset instructions are expanded too.
        assertTrue(payload.system.contains("供 阿青 选择"))
        assertFalse(payload.system.contains("{{user}}"))

        val free = PresetDefaults.builtins.first { it.id == "preset-free" }
        val freePayload = PromptBuilder.build(char(), listOf(msg("user", "你好")), settings, ApiProfile(), free)
        assertFalse(freePayload.system.contains("[输出格式预设"))

        val novel = PresetDefaults.builtins.first { it.id == "preset-novel" }
        val novelPayload = PromptBuilder.build(char(), listOf(msg("user", "你好")), settings, ApiProfile(), novel)
        assertTrue(novelPayload.system.contains("[输出格式预设：沉浸小说 · 分层排版]"))
        assertFalse(novelPayload.system.contains("**接下来，你想怎么做？**"))

        val custom = ChatPreset(id = "custom", name = "自定义", formatPrompt = "只用一句话回答。", choicesEnabled = true)
        val customPayload = PromptBuilder.build(char(), listOf(msg("user", "你好")), settings, ApiProfile(), custom)
        assertTrue(customPayload.system.contains("只用一句话回答。"))
        assertTrue(customPayload.system.contains("**接下来，你想怎么做？**"))

        // A per-preset custom choices prompt overrides the built-in instruction (macros still expand).
        val customChoices = ChatPreset(
            id = "custom-choices",
            name = "古风选项",
            choicesEnabled = true,
            choicesPrompt = "结尾给出三个选项，格式为 A. 【抉择】……，供{{user}}选择。"
        )
        val customChoicesPayload = PromptBuilder.build(char(), listOf(msg("user", "你好")), settings, ApiProfile(), customChoices)
        assertTrue(customChoicesPayload.system.contains("A. 【抉择】……，供阿青选择。"))
        assertFalse(customChoicesPayload.system.contains("【结尾选项 · 必须遵守】"))
        assertEquals(PresetDefaults.CHOICES_INSTRUCTION, PresetDefaults.choicesInstruction(customChoices.copy(choicesPrompt = "")))
    }

    @Test
    fun resolvesChatPresetThenGlobalDefaultThenFirst() {
        val builtins = PresetDefaults.builtins
        assertEquals("preset-free", PresetDefaults.resolve(builtins, "preset-free", null).id)
        assertEquals("preset-novel", PresetDefaults.resolve(builtins, "preset-free", "preset-novel").id)
        assertEquals("preset-free", PresetDefaults.resolve(builtins, "preset-free", "deleted-id").id)
        assertEquals(PresetDefaults.DEFAULT_ID, PresetDefaults.resolve(emptyList(), "anything", null).id)
        assertEquals(PresetDefaults.DEFAULT_ID, PresetDefaults.resolve(builtins, "missing", "missing").id)
        assertTrue(builtins.any { it.id == PresetDefaults.DEFAULT_ID && it.choicesEnabled })
        assertTrue(builtins.first { it.id == PresetDefaults.DEFAULT_ID }.formatPrompt.contains("### 场景"))
    }
}