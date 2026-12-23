package com.xuyu.chat.core

import com.xuyu.chat.model.ApiException
import com.xuyu.chat.model.GenerationResult
import org.json.JSONArray
import org.json.JSONObject

data class StreamDelta(val content: String = "", val reasoning: String = "")

/** Pure parsers for the three supported wire formats. Kept free of Android classes so they can be unit tested. */
object SseParser {

    fun extractErrorMessage(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return "服务端返回了空响应"
        return try {
            val obj = JSONObject(trimmed)
            val err = obj.opt("error")
            val msg = when (err) {
                is JSONObject -> err.optString("message").ifBlank { err.optString("code") }
                is String -> err
                else -> ""
            }.ifBlank {
                obj.optString("message").ifBlank { obj.optString("detail").ifBlank { obj.optString("msg") } }
            }
            msg.ifBlank { trimmed.take(280) }
        } catch (_: Exception) {
            trimmed.take(280)
        }
    }

    // ---------- OpenAI-compatible ----------

    fun parseOpenAiSseData(data: String): StreamDelta? {
        val payload = data.trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return null
        val obj = try {
            JSONObject(payload)
        } catch (_: Exception) {
            return null
        }
        if (obj.has("error") && !obj.isNull("error")) {
            throw ApiException(extractErrorMessage(payload))
        }
        val choices = obj.optJSONArray("choices") ?: return null
        val first = choices.optJSONObject(0) ?: return null
        val delta = first.optJSONObject("delta") ?: first.optJSONObject("message") ?: return null
        val reasoning = delta.optString("reasoning_content").ifBlank { delta.optString("reasoning") }
        return StreamDelta(content = contentToString(delta.opt("content")), reasoning = reasoning)
    }

    fun parseOpenAiFull(body: String): GenerationResult {
        val obj = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw ApiException("接口返回的不是有效 JSON：${body.take(160)}")
        }
        if (obj.has("error") && !obj.isNull("error")) {
            throw ApiException(extractErrorMessage(body))
        }
        val choices = obj.optJSONArray("choices")
        if (choices == null || choices.length() == 0) {
            val message = obj.optJSONObject("message")
            if (message != null) {
                return GenerationResult(
                    content = contentToString(message.opt("content")),
                    reasoning = message.optString("reasoning_content").ifBlank { message.optString("reasoning") }
                )
            }
            throw ApiException("接口响应里没有 choices 字段：${body.take(160)}")
        }
        val first = choices.optJSONObject(0) ?: throw ApiException("接口响应为空")
        val message = first.optJSONObject("message") ?: first.optJSONObject("delta") ?: JSONObject()
        return GenerationResult(
            content = contentToString(message.opt("content")),
            reasoning = message.optString("reasoning_content").ifBlank { message.optString("reasoning") }
        )
    }

    private fun contentToString(value: Any?): String = when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        is JSONArray -> buildString {
            for (i in 0 until value.length()) {
                val item = value.opt(i)
                when (item) {
                    is String -> append(item)
                    is JSONObject -> {
                        if (item.optString("type") == "text" || item.has("text")) {
                            append(item.optString("text"))
                        }
                    }
                }
            }
        }
        else -> value.toString()
    }

    // ---------- Anthropic Messages ----------

    fun parseAnthropicSseData(data: String): StreamDelta? {
        val payload = data.trim()
        if (payload.isEmpty()) return null
        val obj = try {
            JSONObject(payload)
        } catch (_: Exception) {
            return null
        }
        return when (obj.optString("type")) {
            "error" -> throw ApiException(extractErrorMessage(payload))
            "content_block_delta" -> {
                val delta = obj.optJSONObject("delta") ?: return null
                when (delta.optString("type")) {
                    "text_delta" -> StreamDelta(content = delta.optString("text"))
                    "thinking_delta" -> StreamDelta(reasoning = delta.optString("thinking"))
                    else -> null
                }
            }
            else -> null
        }
    }

    fun parseAnthropicFull(body: String): GenerationResult {
        val obj = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw ApiException("接口返回的不是有效 JSON：${body.take(160)}")
        }
        if (obj.optString("type") == "error" || (obj.has("error") && !obj.isNull("error"))) {
            throw ApiException(extractErrorMessage(body))
        }
        val blocks = obj.optJSONArray("content") ?: throw ApiException("Claude 响应里没有 content：${body.take(160)}")
        val content = StringBuilder()
        val reasoning = StringBuilder()
        for (i in 0 until blocks.length()) {
            val block = blocks.optJSONObject(i) ?: continue
            when (block.optString("type")) {
                "text" -> content.append(block.optString("text"))
                "thinking" -> reasoning.append(block.optString("thinking"))
            }
        }
        return GenerationResult(content.toString(), reasoning.toString())
    }

    // ---------- Google Gemini ----------

    fun parseGeminiSseData(data: String): StreamDelta? {
        val payload = data.trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        val obj = try {
            JSONObject(payload)
        } catch (_: Exception) {
            return null
        }
        if (obj.has("error") && !obj.isNull("error")) {
            throw ApiException(extractErrorMessage(payload))
        }
        val feedback = obj.optJSONObject("promptFeedback")
        val blockReason = feedback?.optString("blockReason").orEmpty()
        if (blockReason.isNotBlank()) {
            throw ApiException("请求被 Gemini 安全策略拦截（$blockReason）")
        }
        val candidates = obj.optJSONArray("candidates") ?: return null
        val first = candidates.optJSONObject(0) ?: return null
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return null
        val content = StringBuilder()
        val reasoning = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) reasoning.append(part.optString("text"))
            else content.append(part.optString("text"))
        }
        return StreamDelta(content.toString(), reasoning.toString())
    }

    fun parseGeminiFull(body: String): GenerationResult {
        val delta = parseGeminiSseData(body) ?: return GenerationResult("")
        return GenerationResult(delta.content, delta.reasoning)
    }
}