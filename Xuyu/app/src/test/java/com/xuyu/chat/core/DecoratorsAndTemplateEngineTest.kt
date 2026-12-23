package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.MessageVariant
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoratorsAndTemplateEngineTest {

    @Test
    fun parsesDecoratorHeaderAndTitleTags() {
        val raw = "@@render_after\n@@private\n@@if !is_user\n<div>状态栏</div>"
        val p = Decorators.parse(raw, "[RENDER:AFTER] 状态栏")
        assertEquals(setOf("render_after", "private", "if"), p.flags)
        assertEquals("!is_user", p.arg)
        assertEquals("<div>状态栏</div>", p.body)
        assertEquals("after", Decorators.renderPlacement(p))
        val wrapped = Decorators.wrapForTemplate(p)
        assertTrue(wrapped.startsWith("<% if (!is_user) { %>"))
        assertTrue(wrapped.contains("<% { %>"))
        assertTrue(wrapped.contains("<div>状态栏</div>"))
    }

    @Test
    fun unknownDecoratorDroppedAndEscapedTripleAtKept() {
        val p = Decorators.parse("@@unknown_thing\n@@@activate\n正文")
        assertEquals(emptySet<String>(), p.flags)
        assertEquals("@@activate\n正文", p.body)
    }

    @Test
    fun generateBeforeEntriesAreInjectedIntoSystemPromptAndRenderEntriesExcluded() {
        val c = Character(
            id = "c1", name = "苏晚", firstMes = "开场",
            book = listOf(
                LoreEntry(id = "b", comment = "前置设定", content = "@@generate_before\n@@always_enabled\n【全局规则】永远先描述天气。"),
                LoreEntry(id = "r", comment = "[RENDER:AFTER] 状态栏", content = "@@always_enabled\n<div class=\"hud\">好感：<%- getvar('好感') %></div>"),
                LoreEntry(id = "d", comment = "禁用", content = "@@dont_activate\n不应该出现", constant = true)
            )
        )
        val payload = PromptBuilder.build(
            c,
            listOf(ChatMessage(id = "m1", role = "user", variants = listOf(MessageVariant(content = "你好")))),
            AppSettings(userName = "阿明"),
            ApiProfile()
        )
        assertTrue(payload.system.startsWith("【全局规则】"))
        assertFalse(payload.system.contains("hud"))
        assertFalse(payload.system.contains("不应该出现"))
        val (before, after) = TemplateEngine.renderInjections(c)
        assertTrue(before.isBlank())
        assertTrue(after.contains("好感：<%- getvar('好感') %>"))
    }

    @Test
    fun buildsRenderRequestWithFloorMetaAndInjections() {
        val c = Character(id = "c1", name = "苏晚", description = "书店老板", book = listOf(
            LoreEntry(id = "r", comment = "状态栏", content = "@@render_after\n状态：<%- getvar('心情') %>")
        ))
        val chat = Chat(
            id = "chat1", characterId = "c1",
            variablesJson = """{"心情":"不错"}""",
            messages = listOf(
                ChatMessage(id = "m0", role = "assistant", variants = listOf(MessageVariant(content = "欢迎光临"))),
                ChatMessage(id = "m1", role = "user", variants = listOf(MessageVariant(content = "我来了")))
            )
        )
        val settings = AppSettings(userName = "阿明")
        val req = TemplateEngine.buildRenderRequest(
            chat, c, settings, ApiProfile(model = "m"), floorIndex = 0, role = "assistant",
            speakerName = "苏晚", text = "欢迎光临", isLast = false, cacheKey = "k1"
        )
        val item = req.getJSONArray("items").getJSONObject(0)
        assertEquals("k1", item.getString("id"))
        assertTrue(item.getString("text").contains("状态：<%- getvar('心情') %>"))
        val meta = item.getJSONObject("meta")
        assertEquals(0, meta.getInt("message_id"))
        assertFalse(meta.getBoolean("is_user"))
        assertEquals(2, req.getJSONArray("messages").length())
        assertEquals("不错", req.getJSONObject("variables").getJSONObject("local").getString("心情"))
        assertEquals("苏晚", req.getJSONObject("context").getString("charName"))
    }

    @Test
    fun parsesTemplateHostResponse() {
        val payload = """{"ok":true,"results":[{"id":"s","output":"处理后的系统提示"},{"id":"m0","output":"原文","error":"boom"}],"variables":{"global":{"g":1},"local":null,"messages":{"1":{"hp":8}}}}"""
        val res = TemplateEngine.parseResponse(payload)
        assertNotNull(res)
        assertEquals("处理后的系统提示", res!!.outputs["s"])
        assertEquals("boom", res.errors["m0"])
        assertTrue(res.globalJson!!.contains("\"g\":1"))
        assertEquals(null, res.localJson)
        assertEquals("""{"hp":8}""", res.messageVars["1"])
        val req = TemplateEngine.baseRequest(
            "generate", Chat(id = "c", characterId = "x"), Character(id = "x", name = "角色"), AppSettings(), null
        )
        assertTrue(JSONObject(req.toString()).has("lore"))
    }
}