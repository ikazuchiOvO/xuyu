package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.CardScript
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.MessageVariant
import com.xuyu.chat.model.RegexScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetCompatibilityTest {

    private fun msg(role: String, content: String) = ChatMessage(
        role = role,
        variants = listOf(MessageVariant(content = content))
    )

    private val presetWithPlugins = """
        {
          "name": "类脑测试预设",
          "prompts": [
            {"identifier": "main", "name": "Main", "role": "system", "content": "按格式回复"},
            {"identifier": "chatHistory", "marker": true}
          ],
          "prompt_order": [{"character_id": 100001, "order": [
            {"identifier": "main", "enabled": true},
            {"identifier": "chatHistory", "enabled": true}
          ]}],
          "extensions": {
            "regex_scripts": [
              {
                "id": "preset-regex-1",
                "scriptName": "隐藏 aftertalk",
                "findRegex": "/<aftertalk>[\\s\\S]*?<\\/aftertalk>/g",
                "replaceString": "",
                "placement": [2],
                "disabled": false,
                "markdownOnly": true,
                "promptOnly": false
              },
              {
                "id": "preset-regex-2",
                "scriptName": "状态栏美化",
                "findRegex": "/<story_scene>([\\s\\S]*?)<\\/story_scene>/g",
                "replaceString": "<div class=\"scene\">$1</div>",
                "placement": [2],
                "disabled": false,
                "markdownOnly": true,
                "promptOnly": false
              }
            ],
            "tavern_helper": {
              "scripts": [
                {
                  "type": "script",
                  "id": "preset-script-1",
                  "name": "预设状态栏",
                  "content": "console.log('preset script');",
                  "enabled": true
                }
              ]
            }
          }
        }
    """.trimIndent()

    @Test
    fun parsesPresetEmbeddedRegexAndTavernHelperScripts() {
        val parsed = StPreset.parse(presetWithPlugins)
        assertNotNull(parsed)
        parsed!!
        assertEquals(2, parsed.regexScripts.size)
        val regex = parsed.regexScripts.first()
        assertEquals("preset-regex-1", regex.id)
        assertEquals("隐藏 aftertalk", regex.name)
        assertTrue(regex.markdownOnly)
        assertEquals(listOf(2), regex.placement)
        assertEquals(1, parsed.scripts.size)
        assertEquals("预设状态栏", parsed.scripts[0].name)
        assertTrue(parsed.scripts[0].enabled)
        val summary = StPreset.summary(presetWithPlugins)
        assertTrue(summary.contains("内置正则 2 条"))
        assertTrue(summary.contains("内置脚本 1 个"))
    }

    @Test
    fun readsTopLevelRegexAndScriptArrays() {
        val json = """
            {
              "prompts": [{"identifier": "main", "content": "主体"}],
              "regex_scripts": [
                {"id": "top-r", "findRegex": "/a/g", "replaceString": "b", "placement": [2]}
              ],
              "tavern_helper": {
                "scripts": [{"id": "top-s", "name": "顶层脚本", "content": "1+1", "enabled": true}]
              }
            }
        """.trimIndent()
        val parsed = StPreset.parse(json)!!
        assertEquals(1, parsed.regexScripts.size)
        assertEquals("top-r", parsed.regexScripts[0].id)
        assertEquals(1, parsed.scripts.size)
        assertEquals("顶层脚本", parsed.scripts[0].name)
    }

    @Test
    fun mergesPresetAndCardPluginsInSillyTavernOrder() {
        val preset = ChatPreset(name = "酒馆预设", stPresetJson = presetWithPlugins)
        val character = Character(
            id = "c1",
            name = "角色",
            regexScripts = listOf(
                RegexScript(id = "card-regex-1", findRegex = "/x/g", replaceString = "y", placement = listOf(2)),
                RegexScript(id = "preset-regex-1", findRegex = "/dup/g", replaceString = "", placement = listOf(2))
            ),
            cardScripts = listOf(CardScript(id = "card-script-1", name = "卡片脚本", content = "void 0", enabled = true))
        )
        val regexes = PresetRuntime.regexScripts(preset, character)
        assertEquals(listOf("preset-regex-1", "preset-regex-2", "card-regex-1"), regexes.map { it.id })
        val scripts = PresetRuntime.scripts(preset, character)
        assertEquals(listOf("preset-script-1", "card-script-1"), scripts.map { it.id })
    }

    @Test
    fun promptRegexFromPresetRunsDuringPromptBuild() {
        val json = """
            {
              "prompts": [
                {"identifier": "main", "role": "system", "content": "主体"},
                {"identifier": "chatHistory", "marker": true}
              ],
              "prompt_order": [{"character_id": 100001, "order": [
                {"identifier": "main", "enabled": true},
                {"identifier": "chatHistory", "enabled": true}
              ]}],
              "extensions": {
                "regex_scripts": [
                  {
                    "id": "strip-aftertalk",
                    "findRegex": "/<aftertalk>[\\s\\S]*?<\\/aftertalk>/g",
                    "replaceString": "",
                    "placement": [2],
                    "markdownOnly": false,
                    "promptOnly": false
                  },
                  {
                    "id": "display-only",
                    "findRegex": "/保留/g",
                    "replaceString": "改写",
                    "placement": [2],
                    "markdownOnly": true,
                    "promptOnly": false
                  }
                ]
              }
            }
        """.trimIndent()
        val preset = ChatPreset(id = "st", name = "预设", stPresetJson = json)
        val payload = PromptBuilder.build(
            Character(id = "c1", name = "角色"),
            listOf(msg("assistant", "<aftertalk>OS提示</aftertalk>保留正文")),
            AppSettings(), ApiProfile(maxTokens = 256, contextWindow = 4096), preset
        )
        val history = payload.messages.last().content
        assertFalse(history.contains("<aftertalk>"))
        assertFalse(history.contains("OS提示"))
        assertTrue(history.contains("保留正文"))
        // markdownOnly scripts only affect display, not the outgoing prompt.
        assertTrue(history.contains("保留"))
    }

    @Test
    fun displayMarkupHidesCustomWrapperTagsLikeTavernDom() {
        val source = """
            <story_scene>
            雨夜的旧书店里，灯光昏黄。
            </story_scene>
            <aftertalk>
            “欢迎回来。”
            </aftertalk>
        """.trimIndent()
        val cleaned = DisplayMarkup.stripNonHtmlTags(source)
        assertFalse(cleaned.contains("story_scene"))
        assertFalse(cleaned.contains("aftertalk"))
        assertTrue(cleaned.contains("雨夜的旧书店里，灯光昏黄。"))
        assertTrue(cleaned.contains("“欢迎回来。”"))
    }

    @Test
    fun displayMarkupPreservesBlockHtmlForFrontendSplitter() {
        val source = "<story_scene><div class=\"panel\">面板内容</div></story_scene>\n<style>.panel{color:red}</style>"
        val cleaned = DisplayMarkup.stripNonHtmlTags(source)
        assertFalse(cleaned.contains("story_scene"))
        assertTrue(cleaned.contains("<div class=\"panel\">面板内容</div>"))
        assertTrue(cleaned.contains("<style>.panel{color:red}</style>"))
        val segments = FrontendSplitter.split(cleaned)
        assertTrue(segments.isNotEmpty())
        assertTrue(segments.any { it is RichSegment.Html && it.html.contains("面板内容") })
    }

    @Test
    fun displayMarkupRemovesInlineHtmlButKeepsCodeAndEntities() {
        val source = "正文<br><span class=\"tag\">加粗</span>和 `内联 <aftertalk>x</aftertalk>`\n```html\n<div>代码保留</div>\n```\n1 < 2 &amp; 3"
        val cleaned = DisplayMarkup.stripAllTags(source)
        assertTrue(cleaned.contains("正文\n加粗"))
        assertFalse(cleaned.contains("<span"))
        assertTrue(cleaned.contains("`内联 <aftertalk>x</aftertalk>`"))
        assertTrue(cleaned.contains("<div>代码保留</div>"))
        assertTrue(cleaned.contains("1 < 2 & 3"))
    }

    @Test
    fun choiceParserSeesOptionsInsideCustomTags() {
        val source = """
            <story_scene>
            夜色渐深，你把信纸折好。
            </story_scene>

            <aftertalk>
            **接下来，你想怎么做？**
            A. 把信交给门口的人
            B. 先自己拆开看看
            C. 转身回房间
            </aftertalk>
        """.trimIndent()
        val normalized = DisplayMarkup.stripNonHtmlTags(source)
        val parsed = ChoiceParser.parse(normalized)
        assertEquals(3, parsed.choices.size)
        assertTrue(parsed.body.contains("夜色渐深"))
        assertFalse(parsed.body.contains("aftertalk"))
        assertTrue(parsed.tail.isBlank())
    }
}