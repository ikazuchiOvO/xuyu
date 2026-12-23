package com.xuyu.chat.core

import com.xuyu.chat.model.RegexScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegexEngineTest {

    @Test
    fun replacesWithCaptureGroupsAndMatchMacro() {
        val script = RegexScript(
            findRegex = "/<status>(.*?)<\\/status>/gs",
            replaceString = "【状态】{{match}} → $1"
        )
        val out = RegexEngine.apply(
            "前文<status>精力 100\n心情 好</status>后文",
            listOf(script),
            RegexSource.AI_OUTPUT,
            RegexDestination.DISPLAY
        )
        assertEquals("前文【状态】<status>精力 100\n心情 好</status> → 精力 100\n心情 好后文", out)
    }

    @Test
    fun respectsPlacementDestinationAndDisabled() {
        val onlyDisplay = RegexScript(
            findRegex = "/猫/",
            replaceString = "猫猫",
            placement = listOf(2),
            markdownOnly = true
        )
        val disabled = RegexScript(findRegex = "/狗/", replaceString = "汪汪", placement = listOf(2, 1), disabled = true)
        val userOnly = RegexScript(findRegex = "/我/", replaceString = "咱", placement = listOf(1))
        val scripts = listOf(onlyDisplay, disabled, userOnly)

        // 显示到 AI 输出：生效；提示词方向：markdownOnly 跳过
        assertEquals("猫猫和狗", RegexEngine.apply("猫和狗", scripts, RegexSource.AI_OUTPUT, RegexDestination.DISPLAY))
        assertEquals("猫和狗", RegexEngine.apply("猫和狗", scripts, RegexSource.AI_OUTPUT, RegexDestination.PROMPT))
        // placement 不匹配不处理
        assertEquals("我", RegexEngine.apply("我", scripts, RegexSource.AI_OUTPUT, RegexDestination.DISPLAY))
        assertEquals("咱", RegexEngine.apply("我", scripts, RegexSource.USER_INPUT, RegexDestination.PROMPT))
    }

    @Test
    fun nonGlobalReplacesOnlyFirstOccurrence() {
        val script = RegexScript(findRegex = "/a/", replaceString = "b")
        assertEquals("baa", RegexEngine.applyOne("aaa", script))
    }

    @Test
    fun invalidPatternLeavesTextUntouched() {
        val script = RegexScript(findRegex = "/(unclosed/", replaceString = "x")
        assertEquals("原文 (unclosed", RegexEngine.applyOne("原文 (unclosed", script))
    }

    @Test
    fun depthFilterSkipsOutOfRangeMessages() {
        val script = RegexScript(
            findRegex = "/旧/",
            replaceString = "新",
            placement = listOf(2),
            minDepth = 0,
            maxDepth = 2
        )
        assertEquals("旧", RegexEngine.apply("旧", listOf(script), RegexSource.AI_OUTPUT, RegexDestination.DISPLAY, depth = 3))
        assertEquals("新", RegexEngine.apply("旧", listOf(script), RegexSource.AI_OUTPUT, RegexDestination.DISPLAY, depth = 1))
    }

    @Test
    fun disabledAndPromptMacroSubstitution() {
        val script = RegexScript(
            findRegex = "/{{char}}/g",
            replaceString = "你",
            placement = listOf(2),
            substituteRegex = 1
        )
        assertEquals("你好", RegexEngine.applyOne("苏晚好", script, charName = "苏晚", userName = "你"))
        // 未开启 substituteRegex 时 findRegex 里的宏不会展开，原文保持不变
        val plain = script.copy(substituteRegex = 0)
        assertEquals("苏晚好", RegexEngine.applyOne("苏晚好", plain, charName = "苏晚", userName = "你"))
    }
}