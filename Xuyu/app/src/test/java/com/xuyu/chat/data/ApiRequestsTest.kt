package com.xuyu.chat.data

import com.xuyu.chat.core.ApiPresets
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.ApiProvider
import com.xuyu.chat.model.DepthInjection
import com.xuyu.chat.model.PromptMessage
import com.xuyu.chat.model.PromptPayload
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiRequestsTest {

    private val payload = PromptPayload(
        system = "你是苏晚。",
        messages = listOf(
            PromptMessage("assistant", "欢迎光临。"),
            PromptMessage("user", "你好"),
            PromptMessage("assistant", "今天想读什么？"),
            PromptMessage("user", "随便看看。")
        ),
        depthInjections = listOf(DepthInjection(2, "阁楼里有一本旧书。")),
        postHistoryInstructions = "不要替用户行动。"
    )

    @Test
    fun normalizesUrls() {
        val openai = ApiProfile(provider = ApiProvider.OPENAI, baseUrl = "https://api.deepseek.com/v1/", model = "deepseek-chat")
        assertEquals("https://api.deepseek.com/v1/chat/completions", ApiRequests.chatUrl(openai))
        assertEquals("https://api.deepseek.com/v1/models", ApiRequests.modelsUrl(openai))
        assertEquals("https://api.deepseek.com/v1/chat/completions", ApiRequests.nonStreamingUrl(openai))

        val bare = openai.copy(baseUrl = "api.deepseek.com/v1")
        assertEquals("https://api.deepseek.com/v1/chat/completions", ApiRequests.chatUrl(bare))

        val full = openai.copy(baseUrl = "https://example.com/v1/chat/completions")
        assertEquals("https://example.com/v1/chat/completions", ApiRequests.chatUrl(full))
        assertEquals("https://example.com/v1/models", ApiRequests.modelsUrl(full))

        val claude = ApiProfile(provider = ApiProvider.ANTHROPIC, baseUrl = "https://api.anthropic.com/", model = "claude-3-5-haiku-latest")
        assertEquals("https://api.anthropic.com/v1/messages", ApiRequests.chatUrl(claude))
        assertEquals("https://api.anthropic.com/v1/models?limit=100", ApiRequests.modelsUrl(claude))

        val gemini = ApiProfile(provider = ApiProvider.GEMINI, baseUrl = "https://generativelanguage.googleapis.com/", model = "models/gemini-2.0-flash", apiKey = "a b+c")
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:streamGenerateContent?alt=sse&key=a+b%2Bc",
            ApiRequests.chatUrl(gemini)
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=a+b%2Bc",
            ApiRequests.nonStreamingUrl(gemini)
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=a+b%2Bc",
            ApiRequests.modelsUrl(gemini)
        )
    }

    @Test
    fun buildsOpenAiBodyWithDepthAndPostHistory() {
        val profile = ApiProfile(provider = ApiProvider.OPENAI, baseUrl = "https://api.openai.com/v1", model = "gpt-4o-mini", temperature = 0.7, topP = 0.9, maxTokens = 512)
        val body = ApiRequests.chatBody(profile, payload, stream = true)
        assertEquals("gpt-4o-mini", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals(512, body.getInt("max_tokens"))
        assertEquals(0.7, body.getDouble("temperature"), 0.0001)
        assertEquals(0.9, body.getDouble("top_p"), 0.0001)
        val msgs = body.getJSONArray("messages")
        // system + 4 history + depth + post = 7
        assertEquals(7, msgs.length())
        assertEquals("system", msgs.getJSONObject(0).getString("role"))
        assertEquals("assistant", msgs.getJSONObject(1).getString("role"))
        assertEquals("user", msgs.getJSONObject(2).getString("role"))
        // depth 2 inserted before index 2 of the 4 messages => after 2 messages, index 3 in wire array
        assertEquals("system", msgs.getJSONObject(3).getString("role"))
        assertEquals("[相关设定]\n阁楼里有一本旧书。", msgs.getJSONObject(3).getString("content"))
        assertEquals("今天想读什么？", msgs.getJSONObject(4).getString("content"))
        assertEquals("system", msgs.getJSONObject(6).getString("role"))
        assertEquals("[回复要求]\n不要替用户行动。", msgs.getJSONObject(6).getString("content"))
    }

    @Test
    fun buildsAnthropicBodyWithAlternationAndSystem() {
        val profile = ApiProfile(provider = ApiProvider.ANTHROPIC, model = "claude-3-5-haiku-latest", maxTokens = 1024, temperature = 1.5)
        val body = ApiRequests.chatBody(profile, payload, stream = true)
        assertEquals("claude-3-5-haiku-latest", body.getString("model"))
        assertEquals(1.0, body.getDouble("temperature"), 0.0001) // clamped to Claude's range
        assertEquals(1024, body.getInt("max_tokens"))
        assertTrue(body.getBoolean("stream"))
        assertFalse(body.has("top_p"))
        val system = body.getString("system")
        assertTrue(system.startsWith("你是苏晚。"))
        assertTrue(system.contains("[回复要求]\n不要替用户行动。"))
        val msgs = body.getJSONArray("messages")
        // First history message is assistant greeting -> a user cue must be prepended, then alternates.
        assertEquals("user", msgs.getJSONObject(0).getString("role"))
        assertEquals("assistant", msgs.getJSONObject(1).getString("role"))
        assertEquals("欢迎光临。", msgs.getJSONObject(1).getString("content"))
        for (i in 0 until msgs.length()) {
            val expected = if (i % 2 == 0) "user" else "assistant"
            assertEquals(expected, msgs.getJSONObject(i).getString("role"))
        }
        assertEquals("user", msgs.getJSONObject(msgs.length() - 1).getString("role"))
        // Depth injection is merged into the user turn at depth 2: messages are [cue, A, U, A, U] -> insert before last 2 -> [cue, A, U, depth(U), A, U]; depth merges? previous is U (你好)? Actually before "今天想读什么？", previous is "你好" user -> merged.
        assertTrue(msgs.toString().contains("阁楼里有一本旧书。"))
    }

    @Test
    fun buildsGeminiBodyWithSystemInstructionAndModelRole() {
        val profile = ApiProfile(provider = ApiProvider.GEMINI, model = "gemini-2.0-flash", maxTokens = 2048, temperature = 0.8, topP = 0.95)
        val body = ApiRequests.chatBody(profile, payload, stream = true)
        val sys = body.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(sys.contains("你是苏晚。"))
        assertTrue(sys.contains("不要替用户行动。"))
        val contents = body.getJSONArray("contents")
        assertTrue(contents.length() >= 2)
        assertEquals("user", contents.getJSONObject(0).getString("role")) // cue for leading model turn
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        for (i in 0 until contents.length()) {
            val role = contents.getJSONObject(i).getString("role")
            assertEquals(if (i % 2 == 0) "user" else "model", role)
        }
        assertTrue(contents.toString().contains("阁楼里有一本旧书。"))
        val gen = body.getJSONObject("generationConfig")
        assertEquals(2048, gen.getInt("maxOutputTokens"))
        assertEquals(0.8, gen.getDouble("temperature"), 0.0001)
        assertEquals(0.95, gen.getDouble("topP"), 0.0001)
    }

    @Test
    fun providerHeaders() {
        val key = ApiProfile(apiKey = " sk-test ")
        assertEquals(mapOf("Authorization" to "Bearer sk-test"), ApiRequests.headers(key))
        val claude = ApiProfile(provider = ApiProvider.ANTHROPIC, apiKey = "sk-ant")
        assertEquals("sk-ant", ApiRequests.headers(claude)["x-api-key"])
        assertEquals("2023-06-01", ApiRequests.headers(claude)["anthropic-version"])
        assertTrue(ApiRequests.headers(ApiProfile(provider = ApiProvider.GEMINI, apiKey = "k")).isEmpty())
    }

    @Test
    fun errorMessageMapping() {
        val msg = ChatEngine.httpErrorMessage(401, """{"error":{"message":"Incorrect API key"}}""")
        assertTrue(msg.contains("API Key 无效"))
        assertTrue(msg.contains("Incorrect API key"))
        val msg429 = ChatEngine.httpErrorMessage(429, """{"error":{"message":"Rate limit"}}""")
        assertTrue(msg429.contains("请求过于频繁"))
        val msg500 = ChatEngine.httpErrorMessage(503, "Service Unavailable")
        assertTrue(msg500.contains("服务端暂时不可用"))
    }

    @Test
    fun presetsCoverProvidersAndHaveValidDefaults() {
        assertTrue(ApiPresets.all.any { it.provider == ApiProvider.OPENAI && it.key == "deepseek" })
        assertTrue(ApiPresets.all.any { it.provider == ApiProvider.ANTHROPIC })
        assertTrue(ApiPresets.all.any { it.provider == ApiProvider.GEMINI })
        assertTrue(ApiPresets.all.filter { it.key != "custom" }.all { it.baseUrl.startsWith("http") && it.defaultModel.isNotBlank() })
        assertEquals("deepseek", ApiPresets.guess("https://api.deepseek.com/v1")?.key)
        assertEquals("openrouter", ApiPresets.guess("https://openrouter.ai/api/v1")?.key)
    }
}