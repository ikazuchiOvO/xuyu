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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StPresetTest {

    private val presetJson = """
        {
          "name": "测试酒馆预设",
          "temperature": 0.65,
          "top_p": 0.9,
          "openai_max_tokens": 777,
          "openai_max_context": 8192,
          "frequency_penalty": 0.2,
          "presence_penalty": 0.1,
          "prompts": [
            {"identifier": "worldInfoBefore", "marker": true},
            {"identifier": "main", "name": "Main", "role": "system", "content": "预设主体 {{char}}"},
            {"identifier": "style", "role": "system", "system_prompt": false, "content": "写作风格：细腻"},
            {"identifier": "charDescription", "marker": true},
            {"identifier": "charPersonality", "marker": true},
            {"identifier": "scenario", "marker": true},
            {"identifier": "personaDescription", "marker": true},
            {"identifier": "userTurn", "role": "user", "content": "用户侧提示 {{user}}"},
            {"identifier": "dialogueExamples", "marker": true},
            {"identifier": "chatHistory", "marker": true},
            {"identifier": "jailbreak", "role": "system", "content": "预设后置"},
            {"identifier": "disabledEntry", "role": "system", "content": "不应出现"}
          ],
          "prompt_order": [
            {"character_id": 100000, "order": [{"identifier": "main", "enabled": true}]},
            {"character_id": 100001, "order": [
              {"identifier": "worldInfoBefore", "enabled": true},
              {"identifier": "main", "enabled": true},
              {"identifier": "style", "enabled": true},
              {"identifier": "charDescription", "enabled": true},
              {"identifier": "charPersonality", "enabled": true},
              {"identifier": "scenario", "enabled": true},
              {"identifier": "personaDescription", "enabled": true},
              {"identifier": "userTurn", "enabled": true},
              {"identifier": "dialogueExamples", "enabled": true},
              {"identifier": "chatHistory", "enabled": true},
              {"identifier": "jailbreak", "enabled": true},
              {"identifier": "disabledEntry", "enabled": false}
            ]}
          ]
        }
    """.trimIndent()

    private fun msg(role: String, content: String) = ChatMessage(
        role = role,
        variants = listOf(MessageVariant(content = content))
    )

    @Test
    fun parsesPresetOrderAndSampler() {
        val parsed = StPreset.parse(presetJson)
        assertNotNull(parsed)
        parsed!!
        assertEquals("测试酒馆预设", StPreset.displayName(presetJson))
        assertEquals(12, parsed.prompts.size)
        // 100001 (global dummy) wins over the legacy 100000 group.
        assertEquals("worldInfoBefore", parsed.order.first().identifier)
        assertEquals("disabledEntry", parsed.order.last().identifier)
        assertEquals(100001, StPreset.GLOBAL_ORDER_DUMMY_ID)
        assertEquals(0.65, parsed.temperature!!, 0.0001)
        assertEquals(0.9, parsed.topP!!, 0.0001)
        assertEquals(777, parsed.maxTokens)
        assertEquals(8192, parsed.contextWindow)
        assertEquals(0.2, parsed.frequencyPenalty!!, 0.0001)
        assertEquals(0.1, parsed.presencePenalty!!, 0.0001)
        assertNull(StPreset.parse("{\"name\":\"text completion only\",\"story_string\":\"x\"}"))
        assertNull(StPreset.parse("not json"))
    }

    @Test
    fun slotEnabledIsAuthoritativeAndFallsBackToPromptEnabled() {
        val data = StPreset.parse(presetJson)!!
        val byId = data.prompts.associateBy { it.identifier }
        // slot enabled=false wins even though prompt.enabled defaults to true.
        assertFalse(StPreset.entryEnabled(false, byId["disabledEntry"]!!))
        // slot enabled=true wins over prompt.enabled=false.
        val disabledPrompt = byId["style"]!!.copy(enabled = false)
        assertTrue(StPreset.entryEnabled(true, disabledPrompt))
        // missing slot boolean falls back to prompt.enabled.
        assertFalse(StPreset.entryEnabled(null, disabledPrompt))
        assertTrue(StPreset.entryEnabled(null, byId["main"]!!))
    }

    @Test
    fun missingPromptOrderFallsBackToDeclarationOrder() {
        val json = """{"prompts":[{"identifier":"main","content":""},{"identifier":"b","content":"B"}],"system_prompt":"legacy"}"""
        val data = StPreset.parse(json)!!
        assertEquals(listOf("main", "b"), data.order.map { it.identifier })
        // blank main content is filled from the legacy top-level system_prompt.
        assertEquals("legacy", data.prompts.first { it.identifier == "main" }.content)
    }

    @Test
    fun assemblesStPromptOrderMarkersAndCardOverrides() {
        val character = Character(
            id = "c1",
            name = "苏晚",
            description = "书店店主，{{user}}的旧识。",
            personality = "温柔。",
            scenario = "雨夜的书店。",
            systemPrompt = "卡覆盖 {{original}}",
            postHistoryInstructions = "卡后置要求",
            mesExample = "<START>\n{{user}}: 你好\n{{char}}: 欢迎。",
            book = listOf(
                LoreEntry(comment = "前设定", keys = listOf("书店"), content = "开门前擦柜台。", order = 1, position = 0),
                LoreEntry(comment = "后设定", keys = listOf("书店"), content = "阁楼有海景窗。", order = 2, position = 1)
            )
        )
        val settings = AppSettings(userName = "阿青", userPersona = "第一次来小城。")
        val preset = ChatPreset(id = "st1", name = "酒馆预设", stPresetJson = presetJson)
        val history = listOf(
            msg("assistant", "欢迎光临。"),
            msg("user", "我到书店了。")
        )
        val payload = PromptBuilder.build(
            character, history, settings,
            ApiProfile(maxTokens = 200, contextWindow = 16384), preset
        )
        // main overridden by card system_prompt; {{original}} expands to preset content with macros done.
        assertTrue(payload.system.contains("卡覆盖 预设主体 苏晚"))
        assertFalse(payload.system.contains("预设主体 苏晚\n写作风格") && !payload.system.contains("卡覆盖"))
        // system_prompt:false entries are still included unless disabled by the order slot.
        assertTrue(payload.system.contains("写作风格：细腻"))
        assertFalse(payload.system.contains("不应出现"))
        // markers expand character/persona/world info.
        assertTrue(payload.system.contains("书店店主，阿青的旧识。"))
        assertTrue(payload.system.contains("温柔。"))
        assertTrue(payload.system.contains("雨夜的书店。"))
        assertTrue(payload.system.contains("第一次来小城。"))
        assertTrue(payload.system.contains("开门前擦柜台。"))
        assertTrue(payload.system.contains("阁楼有海景窗。"))
        // worldInfoBefore appears before main, style after main, char description after style.
        val idxWi = payload.system.indexOf("开门前擦柜台。")
        val idxMain = payload.system.indexOf("卡覆盖")
        val idxStyle = payload.system.indexOf("写作风格")
        val idxDesc = payload.system.indexOf("书店店主")
        assertTrue(idxWi in 0 until idxMain)
        assertTrue(idxMain < idxStyle && idxStyle < idxDesc)
        // jailbreak overridden by card post_history_instructions and sent after history.
        assertTrue(payload.postHistoryInstructions.contains("卡后置要求"))
        assertFalse(payload.postHistoryInstructions.contains("预设后置"))
        // user-role prompt entry and examples precede the real chat history.
        assertEquals("user", payload.messages[0].role)
        assertTrue(payload.messages[0].content.contains("用户侧提示 阿青"))
        assertTrue(payload.messages.any { it.role == "assistant" && it.content.contains("欢迎。") })
        assertEquals("我到书店了。", payload.messages.last().content)
        assertEquals("user", payload.messages.last().role)
    }

    @Test
    fun appliesSamplingOverridesOnTopOfProfile() {
        val profile = ApiProfile(temperature = 0.85, topP = 0.95, maxTokens = 1024, contextWindow = 16384)
        val effective = StPreset.applySampling(profile, presetJson)
        assertEquals(0.65, effective.temperature, 0.0001)
        assertEquals(0.9, effective.topP, 0.0001)
        assertEquals(777, effective.maxTokens)
        assertEquals(8192, effective.contextWindow)
        assertEquals(0.2, effective.frequencyPenalty!!, 0.0001)
        assertEquals(0.1, effective.presencePenalty!!, 0.0001)
        // Plain presets and malformed JSON leave the profile untouched.
        assertEquals(profile, StPreset.applySampling(profile, ""))
        assertEquals(profile, StPreset.applySampling(profile, "{}"))
    }

    @Test
    fun injectionPositionMovesSystemEntryToDepth() {
        val json = """
            {
              "prompts": [
                {"identifier": "main", "role": "system", "content": "主体"},
                {"identifier": "depthNote", "role": "system", "content": "深度注入内容", "injection_position": 1, "injection_depth": 2},
                {"identifier": "chatHistory", "marker": true}
              ],
              "prompt_order": [{"character_id": 100001, "order": [
                {"identifier": "main", "enabled": true},
                {"identifier": "depthNote", "enabled": true},
                {"identifier": "chatHistory", "enabled": true}
              ]}]
            }
        """.trimIndent()
        val payload = PromptBuilder.build(
            Character(id = "c1", name = "角色"),
            listOf(msg("user", "你好")),
            AppSettings(),
            ApiProfile(),
            ChatPreset(id = "st2", name = "深度预设", stPresetJson = json)
        )
        assertFalse(payload.system.contains("深度注入内容"))
        assertTrue(payload.depthInjections.any { it.depth == 2 && it.content == "深度注入内容" })
    }
}