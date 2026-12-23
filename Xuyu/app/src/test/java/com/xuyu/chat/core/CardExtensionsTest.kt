package com.xuyu.chat.core

import com.xuyu.chat.data.JsonStore
import com.xuyu.chat.model.Character
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardExtensionsTest {

    private val cardJson = """
    {
      "spec": "chara_card_v2",
      "spec_version": "2.0",
      "data": {
        "name": "测试角色",
        "description": "描述",
        "first_mes": "你好",
        "extensions": {
          "regex_scripts": [
            {
              "id": "r1",
              "scriptName": "隐藏状态",
              "findRegex": "/<status>(.*?)<\\/status>/gs",
              "replaceString": "【$1】",
              "trimStrings": [],
              "placement": [2],
              "disabled": false,
              "markdownOnly": true,
              "promptOnly": false,
              "runOnEdit": true,
              "substituteRegex": "NONE",
              "minDepth": 0,
              "maxDepth": 5
            }
          ],
          "tavern_helper": {
            "scripts": [
              {
                "type": "folder",
                "id": "f1",
                "name": "状态栏",
                "enabled": true,
                "children": [
                  { "type": "script", "id": "s1", "name": "状态更新", "content": "console.log('a')", "enabled": true, "button": { "enabled": true, "buttons": [{ "name": "刷新状态", "visible": true }] } },
                  { "type": "script", "id": "s2", "name": "停用脚本", "content": "console.log('b')", "enabled": false }
                ]
              },
              { "type": "script", "id": "s3", "name": "顶层脚本", "content": "var x = 1;", "enabled": true }
            ],
            "variables": { "好感度": 10 }
          }
        }
      }
    }
    """.trimIndent()

    @Test
    fun parsesRegexScriptsAndTavernHelperScripts() {
        val card = CardParser.parseJson(cardJson, "test.json")
        val c = card.character
        assertEquals(1, c.regexScripts.size)
        val r = c.regexScripts[0]
        assertEquals("隐藏状态", r.name)
        assertEquals("/<status>(.*?)<\\/status>/gs", r.findRegex)
        assertEquals("【$1】", r.replaceString)
        assertEquals(listOf(2), r.placement)
        assertTrue(r.markdownOnly)
        assertFalse(r.disabled)
        assertEquals(0, r.minDepth)
        assertEquals(5, r.maxDepth)

        assertEquals(3, c.cardScripts.size)
        val s1 = c.cardScripts.first { it.id == "s1" }
        assertTrue(s1.enabled)
        assertEquals(listOf("刷新状态"), s1.buttons.map { it.name })
        val s2 = c.cardScripts.first { it.id == "s2" }
        assertFalse(s2.enabled)
        assertTrue(c.hasFrontendExtensions)
        assertEquals(10, JSONObject(c.helperVariablesJson).optInt("好感度"))
    }

    @Test
    fun roundTripsThroughJsonStoreAndExport() {
        val c = CardParser.parseJson(cardJson, "test.json").character.copy(id = "x", avatarFile = null)
        val restored = JsonStore.charactersFromJson(JsonStore.charactersToJson(listOf(c))).single()
        assertEquals(c, restored)

        val exported = JSONObject(CardParser.exportJson(c))
        val ext = exported.getJSONObject("data").getJSONObject("extensions")
        assertEquals(1, ext.getJSONArray("regex_scripts").length())
        val helper = ext.getJSONObject("tavern_helper")
        assertEquals(3, helper.getJSONArray("scripts").length())
        assertNotNull(helper.optJSONObject("variables"))
    }

    @Test
    fun parsesLegacyCompatFields() {
        val json = """
        {"name":"旧卡","first_mes":"hi","extensions":{
          "TavernHelper_scripts":[{"type":"script","id":"a","name":"旧脚本","content":"1","enabled":true}],
          "TavernHelper_characterScriptVariables":{"金币":5},
          "regexScripts":[{"id":"rr","name":"兼容正则","find_regex":"/a/g","replace_string":"b","enabled":true,"source":{"ai_output":true},"destination":{"display":true,"prompt":true}}]
        }}
        """.trimIndent()
        val c = CardParser.parseJson(json, "legacy.json").character
        assertEquals(1, c.cardScripts.size)
        assertTrue(c.cardScripts[0].enabled)
        assertEquals("旧脚本", c.cardScripts[0].name)
        assertEquals(5, JSONObject(c.helperVariablesJson).optInt("金币"))
        assertEquals(1, c.regexScripts.size)
        assertEquals("/a/g", c.regexScripts[0].findRegex)
        assertEquals("b", c.regexScripts[0].replaceString)
        assertTrue(c.regexScripts[0].placement.contains(2))
    }

    @Test
    fun promptBuilderExpandsVariablesAndAppliesPromptRegex() {
        val c = Character(
            id = "c1", name = "苏晚",
            firstMes = "开头",
            regexScripts = listOf(
                com.xuyu.chat.model.RegexScript(
                    findRegex = "/秘密/",
                    replaceString = "【已隐藏】",
                    placement = listOf(2, 1),
                    promptOnly = true
                )
            ),
            helperVariablesJson = """{"money": 30}"""
        )
        val settings = com.xuyu.chat.model.AppSettings(userName = "阿明")
        val chat = com.xuyu.chat.model.Chat(
            id = "ch1", characterId = "c1",
            messages = listOf(
                com.xuyu.chat.model.ChatMessage(id = "m1", role = "assistant", variants = listOf(com.xuyu.chat.model.MessageVariant(content = "我知道秘密"))),
                com.xuyu.chat.model.ChatMessage(id = "m2", role = "user", variants = listOf(com.xuyu.chat.model.MessageVariant(content = "我有 {{getvar::money}} 元，{{getglobalvar::g}}")))
            )
        )
        val vars = VariableScope(
            chat = JSONObject("""{"stat_data":{"好感":5}}"""),
            global = JSONObject("""{"g":"全局值"}"""),
            character = VariableStore.parseObject(c.helperVariablesJson)
        )
        val built = PromptBuilder.build(c, chat.messages, settings, com.xuyu.chat.model.ApiProfile(), null, vars)
        val text = built.messages.joinToString("\n----\n") { it.content }
        assertTrue(text.contains("我知道【已隐藏】"))
        assertTrue(text.contains("我有 30 元，全局值"))
    }
}