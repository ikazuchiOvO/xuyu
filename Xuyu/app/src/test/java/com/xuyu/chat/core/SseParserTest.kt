package com.xuyu.chat.core

import com.xuyu.chat.model.ApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SseParserTest {

    @Test
    fun openAiStreamingContentAndReasoning() {
        val line = """{"choices":[{"delta":{"content":"你好","reasoning_content":"先想想"}}]}"""
        val d = SseParser.parseOpenAiSseData(line)!!
        assertEquals("你好", d.content)
        assertEquals("先想想", d.reasoning)
        val d2 = SseParser.parseOpenAiSseData("""{"choices":[{"delta":{"content":"，世界"}}]}""")!!
        assertEquals("，世界", d2.content)
        assertEquals("", d2.reasoning)
        assertNull(SseParser.parseOpenAiSseData("[DONE]"))
        assertNull(SseParser.parseOpenAiSseData(""))
        assertNull(SseParser.parseOpenAiSseData("""{"choices":[{"delta":{}}]}""")?.takeIf { it.content.isNotEmpty() || it.reasoning.isNotEmpty() })
    }

    @Test
    fun openAiSupportsArrayContentAndReasoningAlias() {
        val line = """{"choices":[{"delta":{"content":[{"type":"text","text":"片段A"},{"type":"text","text":"片段B"}],"reasoning":"思考"}}]}"""
        val d = SseParser.parseOpenAiSseData(line)!!
        assertEquals("片段A片段B", d.content)
        assertEquals("思考", d.reasoning)
    }

    @Test
    fun openAiErrorPayloadThrows() {
        try {
            SseParser.parseOpenAiSseData("""{"error":{"message":"Invalid API key","type":"auth_error"}}""")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals("Invalid API key", e.message)
        }
    }

    @Test
    fun openAiFullResponseParsing() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"完整回复","reasoning_content":"完整思考"}}]}"""
        val r = SseParser.parseOpenAiFull(body)
        assertEquals("完整回复", r.content)
        assertEquals("完整思考", r.reasoning)
        try {
            SseParser.parseOpenAiFull("""{"error":{"message":"model not found"}}""")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals("model not found", e.message)
        }
    }

    @Test
    fun anthropicStreamingEvents() {
        val text = SseParser.parseAnthropicSseData("""{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"月色"}}""")!!
        assertEquals("月色", text.content)
        assertEquals("", text.reasoning)
        val thinking = SseParser.parseAnthropicSseData("""{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"推理"}}""")!!
        assertEquals("推理", thinking.reasoning)
        assertNull(SseParser.parseAnthropicSseData("""{"type":"message_start","message":{}}"""))
        try {
            SseParser.parseAnthropicSseData("""{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals("Overloaded", e.message)
        }
    }

    @Test
    fun anthropicFullResponseParsing() {
        val body = """{"id":"msg_1","type":"message","role":"assistant","content":[{"type":"thinking","thinking":"hmm"},{"type":"text","text":"Hello"}]}"""
        val r = SseParser.parseAnthropicFull(body)
        assertEquals("Hello", r.content)
        assertEquals("hmm", r.reasoning)
    }

    @Test
    fun geminiStreamingWithThoughtParts() {
        val line = """{"candidates":[{"content":{"role":"model","parts":[{"text":"先分析","thought":true},{"text":"答案是 42"}]}}]}"""
        val d = SseParser.parseGeminiSseData(line)!!
        assertEquals("答案是 42", d.content)
        assertEquals("先分析", d.reasoning)
        try {
            SseParser.parseGeminiSseData("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertTrue(e.message!!.contains("SAFETY"))
        }
    }

    @Test
    fun geminiFullResponseParsing() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"完整内容"}]}}]}"""
        assertEquals("完整内容", SseParser.parseGeminiFull(body).content)
    }

    @Test
    fun extractsErrorMessagesFromVariousShapes() {
        assertEquals("bad request", SseParser.extractErrorMessage("""{"error":"bad request"}"""))
        assertEquals("limit reached", SseParser.extractErrorMessage("""{"error":{"message":"limit reached"}}"""))
        assertEquals("plain failure", SseParser.extractErrorMessage("plain failure"))
        assertEquals("detail message", SseParser.extractErrorMessage("""{"detail":"detail message"}"""))
    }
}