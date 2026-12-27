package com.xuyu.chat.core

import com.xuyu.chat.data.FrontendBridge
import com.xuyu.chat.data.FrontendTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontendCompatTest {

    @Test
    fun variableStorePathsAndMerge() {
        val base = JSONObject("""{"hp":10,"stat_data":{"好感":20,"物品":{"糖果":1}}}""")
        val updated = VariableStore.setPath(base, "stat_data.好感", 35)
        updated.put("hp", 12)
        updated.put("x", 12)
        assertEquals(35, VariableStore.getPath(updated, "stat_data.好感"))
        assertEquals(1, VariableStore.getPath(updated, "stat_data.物品.糖果"))
        val merged = VariableStore.merge(JSONObject("""{"stat_data":{"好感":0},"keep":true}"""), updated)
        // 深度合并：嵌套对象逐键合并，base 独有的键保留
        assertEquals(35, VariableStore.getPath(merged, "stat_data.好感"))
        assertEquals(1, VariableStore.getPath(merged, "stat_data.物品.糖果"))
        assertEquals(12, VariableStore.getPath(merged, "x"))
        assertEquals(true, merged.optBoolean("keep"))
        val (removed, ok) = VariableStore.removePath(updated, "stat_data.物品.糖果")
        assertTrue(ok)
        assertEquals(null, VariableStore.getPath(removed, "stat_data.物品.糖果"))
        assertEquals("true", VariableStore.stringify(true))
        assertEquals("abc", VariableStore.stringify("abc"))
    }

    @Test
    fun splitterKeepsPlainMarkdownAndExtractsFencedHtml() {
        val source = "### 场景\n这是正文。\n\n```html\n<!DOCTYPE html>\n<html><body><div id=\"app\">状态</div></body></html>\n```\n\n结尾一段。"
        val segs = FrontendSplitter.split(source)
        assertEquals(3, segs.size)
        assertTrue(segs[0] is RichSegment.Markdown)
        assertTrue((segs[0] as RichSegment.Markdown).text.contains("这是正文"))
        assertTrue(segs[1] is RichSegment.Html)
        assertTrue((segs[1] as RichSegment.Html).html.contains("<div id=\"app\">状态</div>"))
        assertTrue(segs[2] is RichSegment.Markdown)
    }

    @Test
    fun splitterRendersUnlabeledFenceContainingHtmlFragment() {
        val source = "状态如下：\n```\n<div class=\"hud\"><span>好感 50</span></div>\n```\n结束"
        val segs = FrontendSplitter.split(source)
        assertEquals(3, segs.size)
        assertTrue(segs[1] is RichSegment.Html)
        assertTrue((segs[1] as RichSegment.Html).html.contains("<span>好感 50</span>"))
    }

    @Test
    fun splitterLeavesOrdinaryCodeFencesAlone() {
        val source = "说明\n```kotlin\nval x = 1\n```\n结束"
        val segs = FrontendSplitter.split(source)
        assertTrue(segs.all { it is RichSegment.Markdown })
    }

    @Test
    fun splitterExtractsRawHtmlBlockWithStyle() {
        val source = "正文\n<div class=\"panel\">\n  <style>.panel{color:red}</style>\n  <span>血量</span>\n</div>\n后续"
        val segs = FrontendSplitter.split(source)
        assertEquals(3, segs.size)
        val html = (segs[1] as RichSegment.Html).html
        assertTrue(html.contains("<span>血量</span>"))
        assertFalse(html.contains("后续"))
    }

    @Test
    fun splitterDoesNotHangOnUnbalancedHtml() {
        val source = "正文\n<div>没有闭合\n继续 markdown"
        val segs = FrontendSplitter.split(source)
        assertTrue(segs.all { it is RichSegment.Markdown })
    }

    @Test
    fun messagePageAppendsInlineLayoutRulesAfterContentStyles() {
        val theme = FrontendTheme(
            dark = false,
            background = "#ffffff",
            surface = "#f7f5fa",
            foreground = "#111111",
            primary = "#6650a4",
            onPrimary = "#ffffff",
            outline = "#ccc"
        )
        val page = FrontendBridge.pageHtml("<style>body{height:100vh}</style><div class=\"status\">状态</div>", "{}", theme, "")
        val contentAt = page.indexOf("class=\"status\"")
        val layoutAt = page.indexOf("__xuyu_layout__")
        assertTrue(contentAt >= 0)
        assertTrue(layoutAt > contentAt)
        val layout = page.substring(layoutAt)
        assertTrue(layout.contains("height:auto!important"))
        assertTrue(layout.contains("max-height:none!important"))
        assertTrue(layout.contains("overflow:visible!important"))
        assertTrue(layout.contains("body *{max-width:100%!important;}"))
    }
}