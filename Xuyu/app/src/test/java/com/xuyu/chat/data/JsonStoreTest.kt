package com.xuyu.chat.data

import com.xuyu.chat.core.PresetDefaults
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.ApiProvider
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.MessageVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonStoreTest {

    @Test
    fun characterRoundTrip() {
        val c = Character(
            id = "char-1",
            name = "苏晚",
            avatarFile = "/data/avatar.png",
            creator = "tester",
            characterVersion = "1.0",
            tags = listOf("治愈", "日常"),
            description = "描述",
            personality = "性格",
            scenario = "场景",
            firstMes = "开场白",
            alternateGreetings = listOf("备选1", "备选2"),
            mesExample = "<START>\n{{user}}: 你好",
            systemPrompt = "系统提示",
            postHistoryInstructions = "历史后",
            creatorNotes = "备注",
            book = listOf(
                LoreEntry(id = "l1", comment = "书店", keys = listOf("书店", "阁楼"), secondaryKeys = listOf("灯"), content = "内容", constant = true, selective = true, order = 42, position = 4, depth = 3, enabled = false)
            ),
            createdAt = 1000L,
            updatedAt = 2000L,
            spec = "chara_card_v3",
            sample = true
        )
        val json = JsonStore.charactersToJson(listOf(c))
        val restored = JsonStore.charactersFromJson(json).single()
        assertEquals(c, restored)
    }

    @Test
    fun chatRoundTripPreservesVariantsAndErrors() {
        val chat = Chat(
            id = "chat-1",
            characterId = "char-1",
            title = "标题",
            customTitle = true,
            createdAt = 10L,
            updatedAt = 20L,
            messages = listOf(
                ChatMessage(
                    id = "m1", role = "assistant", variantIndex = 1, timestamp = 111L, isGreeting = true,
                    variants = listOf(MessageVariant("开场一"), MessageVariant("开场二", reasoning = "思考"))
                ),
                ChatMessage(
                    id = "m2", role = "user", variants = listOf(MessageVariant("你好"))
                ),
                ChatMessage(
                    id = "m3", role = "assistant", variants = listOf(MessageVariant("坏的一半", "部分思考", error = "超时"))
                )
            )
        )
        val json = JsonStore.chatToJson(chat)
        val restored = JsonStore.chatFromJson(json)!!
        assertEquals(chat.id, restored.id)
        assertEquals(chat.title, restored.title)
        assertTrue(restored.customTitle)
        assertEquals(3, restored.messages.size)
        assertEquals(2, restored.messages[0].variantCount)
        assertEquals(1, restored.messages[0].variantIndex)
        assertEquals("开场二", restored.messages[0].content)
        assertEquals("思考", restored.messages[0].reasoning)
        assertTrue(restored.messages[0].isGreeting)
        assertEquals("超时", restored.messages[2].error)
        assertEquals("部分思考", restored.messages[2].reasoning)
        assertEquals("你好", restored.messages[1].content)
        assertNull(restored.messages[1].error)
    }

    @Test
    fun profilesRoundTrip() {
        val list = listOf(
            ApiProfile(id = "p1", name = "DeepSeek", provider = ApiProvider.ANTHROPIC, baseUrl = "https://api.anthropic.com", apiKey = "key", model = "claude", temperature = 0.6, topP = 0.8, maxTokens = 2048, contextWindow = 32768, streaming = false),
            ApiProfile(id = "p2", name = "Gemini", provider = ApiProvider.GEMINI)
        )
        val json = JsonStore.profilesToJson(list, "p2")
        val (restored, activeId) = JsonStore.profilesFromJson(json)
        assertEquals(list, restored)
        assertEquals("p2", activeId)
    }

    @Test
    fun settingsRoundTripAndSanitizes() {
        val s = AppSettings(userName = "阿青", userPersona = "设定", systemPrompt = "提示", themeMode = "dark", accent = "ocean", dynamicColor = true, loreScanDepth = 12)
        val restored = JsonStore.settingsFromJson(JsonStore.settingsToJson(s))
        assertEquals(s, restored)
        val bad = JsonStore.settingsFromJson("""{"themeMode":"weird","userName":"","loreScanDepth":999}""")
        assertEquals("system", bad.themeMode)
        assertEquals("旅人", bad.userName)
        assertEquals(30, bad.loreScanDepth)
    }

    @Test
    fun handlesMissingFieldsGracefully() {
        val chat = JsonStore.chatFromJson("""{"id":"weak","characterId":"c","messages":[{"role":"assistant","variants":[{"content":"hi"}]}]}""")!!
        assertEquals(1, chat.messages.size)
        assertEquals(0, chat.messages[0].variantIndex)
        assertEquals("hi", chat.messages[0].content)
        val broken = JsonStore.chatFromJson("not json")
        assertNull(broken)
    }

    @Test
    fun presetsRoundTripAndLegacySettingsMigrate() {
        val presets = listOf(
            ChatPreset(id = "p1", name = "自定义一", description = "简介", formatPrompt = "格式指令", choicesEnabled = true, choicesPrompt = "自定义结尾选项提示词"),
            ChatPreset(id = "p2", name = "自定义二", formatPrompt = "", choicesEnabled = false)
        )
        val s = AppSettings(chatPresets = presets, activePresetId = "p2")
        val restored = JsonStore.settingsFromJson(JsonStore.settingsToJson(s))
        assertEquals(presets, restored.chatPresets)
        assertEquals("p2", restored.activePresetId)

        // Settings written by v1.0 (no preset fields) fall back to the built-in presets.
        val legacy = JsonStore.settingsFromJson("""{"userName":"阿青","themeMode":"dark"}""")
        assertEquals(PresetDefaults.builtins, legacy.chatPresets)
        assertEquals(PresetDefaults.DEFAULT_ID, legacy.activePresetId)

        // Unknown active id falls back to the first stored preset; an empty array falls back to built-ins.
        val badActive = JsonStore.settingsFromJson("""{"activePresetId":"ghost","chatPresets":[{"id":"only","name":"唯一"}]}""")
        assertEquals("only", badActive.activePresetId)
        assertEquals(1, badActive.chatPresets.size)
        val emptyPresets = JsonStore.settingsFromJson("""{"chatPresets":[]}""")
        assertEquals(PresetDefaults.builtins, emptyPresets.chatPresets)

        // Chat-level preset override survives persistence, and older chats default to null (follow default).
        val chat = Chat(id = "c1", characterId = "ch", presetId = "preset-novel")
        assertEquals("preset-novel", JsonStore.chatFromJson(JsonStore.chatToJson(chat))!!.presetId)
        assertNull(JsonStore.chatFromJson("""{"id":"c2","characterId":"ch"}""")!!.presetId)
    }
}