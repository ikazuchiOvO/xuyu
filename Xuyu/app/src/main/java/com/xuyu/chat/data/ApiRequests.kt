package com.xuyu.chat.data

import com.xuyu.chat.model.ApiException
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.ApiProvider
import com.xuyu.chat.model.PromptPayload
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** Builds wire-level requests for the three supported providers. Pure functions (no Android imports). */
object ApiRequests {
    const val START_CUE = "（现在开始。请以你的角色身份回应，不要跳出角色。）"
    private const val CONTINUE_CUE = "（请继续）"

    fun normalizeBaseUrl(url: String): String {
        var base = url.trim()
        if (base.isBlank()) throw ApiException("请先填写接口地址")
        if (!base.startsWith("http://", true) && !base.startsWith("https://", true)) {
            base = "https://$base"
        }
        return base.trimEnd('/')
    }

    fun chatUrl(profile: ApiProfile): String {
        val base = normalizeBaseUrl(profile.baseUrl)
        return when (profile.provider) {
            ApiProvider.OPENAI -> if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
            ApiProvider.ANTHROPIC -> when {
                base.endsWith("/messages") -> base
                base.endsWith("/v1") -> "$base/messages"
                else -> "$base/v1/messages"
            }
            ApiProvider.GEMINI -> {
                val root = if (base.endsWith("/v1beta") || base.endsWith("/v1")) base.substringBeforeLast('/') else base
                val model = profile.model.trim().removePrefix("models/")
                if (model.isBlank()) throw ApiException("请先填写模型名称")
                "$root/v1beta/models/${encodePath(model)}:streamGenerateContent?alt=sse&key=${encodeQuery(profile.apiKey)}"
            }
        }
    }

    fun nonStreamingUrl(profile: ApiProfile): String {
        return when (profile.provider) {
            ApiProvider.GEMINI -> chatUrl(profile).substringBefore(":streamGenerateContent") + ":generateContent?key=" + encodeQuery(profile.apiKey)
            else -> chatUrl(profile)
        }
    }

    fun modelsUrl(profile: ApiProfile): String {
        val base = normalizeBaseUrl(profile.baseUrl)
        return when (profile.provider) {
            ApiProvider.OPENAI -> {
                val b = if (base.endsWith("/chat/completions")) base.removeSuffix("/chat/completions") else base
                "$b/models"
            }
            ApiProvider.ANTHROPIC -> {
                val b = if (base.endsWith("/messages")) base.removeSuffix("/messages") else base
                val v = if (b.endsWith("/v1")) b else "$b/v1"
                "$v/models?limit=100"
            }
            ApiProvider.GEMINI -> {
                val root = if (base.endsWith("/v1beta") || base.endsWith("/v1")) base.substringBeforeLast('/') else base
                "$root/v1beta/models?pageSize=100&key=${encodeQuery(profile.apiKey)}"
            }
        }
    }

    fun headers(profile: ApiProfile): Map<String, String> {
        val h = LinkedHashMap<String, String>()
        when (profile.provider) {
            ApiProvider.OPENAI -> if (profile.apiKey.isNotBlank()) h["Authorization"] = "Bearer ${profile.apiKey.trim()}"
            ApiProvider.ANTHROPIC -> {
                h["x-api-key"] = profile.apiKey.trim()
                h["anthropic-version"] = "2023-06-01"
            }
            ApiProvider.GEMINI -> Unit
        }
        return h
    }

    fun chatBody(profile: ApiProfile, payload: PromptPayload, stream: Boolean): JSONObject = when (profile.provider) {
        ApiProvider.OPENAI -> openAiBody(profile, payload, stream)
        ApiProvider.ANTHROPIC -> anthropicBody(profile, payload, stream)
        ApiProvider.GEMINI -> geminiBody(profile, payload)
    }

    private fun openAiBody(profile: ApiProfile, payload: PromptPayload, stream: Boolean): JSONObject {
        val messages = JSONArray()
        if (payload.system.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", payload.system))
        }
        val baseSize = payload.messages.size
        val inserts = payload.depthInjections
            .map { (baseSize - it.depth).coerceIn(0, baseSize) to it.content }
            .sortedBy { it.first }
        var ins = 0
        for (i in 0..baseSize) {
            while (ins < inserts.size && inserts[ins].first == i) {
                messages.put(JSONObject().put("role", "system").put("content", "[相关设定]\n${inserts[ins].second}"))
                ins++
            }
            if (i < baseSize) {
                val m = payload.messages[i]
                val role = if (m.role == "assistant") "assistant" else "user"
                messages.put(JSONObject().put("role", role).put("content", m.content))
            }
        }
        if (payload.postHistoryInstructions.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", "[回复要求]\n${payload.postHistoryInstructions}"))
        }
        return JSONObject().apply {
            put("model", profile.model.trim())
            put("messages", messages)
            put("temperature", profile.temperature.coerceIn(0.0, 2.0))
            put("top_p", profile.topP.coerceIn(0.0, 1.0))
            put("max_tokens", profile.maxTokens.coerceAtLeast(16))
            put("stream", stream)
            profile.frequencyPenalty?.let { put("frequency_penalty", it) }
            profile.presencePenalty?.let { put("presence_penalty", it) }
        }
    }

    private fun anthropicBody(profile: ApiProfile, payload: PromptPayload, stream: Boolean): JSONObject {
        val system = buildString {
            if (payload.system.isNotBlank()) append(payload.system)
            if (payload.postHistoryInstructions.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("[回复要求]\n").append(payload.postHistoryInstructions)
            }
        }
        val turns = buildTurns(payload, prefixDepth = "[相关设定]\n")
        val messages = JSONArray()
        for ((role, text) in turns) {
            messages.put(JSONObject().put("role", role).put("content", text))
        }
        return JSONObject().apply {
            put("model", profile.model.trim())
            put("max_tokens", profile.maxTokens.coerceAtLeast(16))
            if (system.isNotBlank()) put("system", system)
            put("messages", messages)
            put("temperature", profile.temperature.coerceIn(0.0, 1.0))
            put("stream", stream)
        }
    }

    private fun geminiBody(profile: ApiProfile, payload: PromptPayload): JSONObject {
        val system = buildString {
            if (payload.system.isNotBlank()) append(payload.system)
            if (payload.postHistoryInstructions.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("[回复要求]\n").append(payload.postHistoryInstructions)
            }
        }
        val turns = buildTurns(payload, prefixDepth = "[相关设定]\n", modelRole = "model")
        val contents = JSONArray()
        for ((role, text) in turns) {
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        val gen = JSONObject()
            .put("temperature", profile.temperature.coerceIn(0.0, 2.0))
            .put("topP", profile.topP.coerceIn(0.0, 1.0))
            .put("maxOutputTokens", profile.maxTokens.coerceAtLeast(16))
            .apply {
                profile.frequencyPenalty?.let { put("frequencyPenalty", it) }
                profile.presencePenalty?.let { put("presencePenalty", it) }
            }
        return JSONObject().apply {
            if (system.isNotBlank()) {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            }
            put("contents", contents)
            put("generationConfig", gen)
        }
    }

    /** Converts the prompt into alternating user/assistant turns suitable for Claude and Gemini. */
    private fun buildTurns(payload: PromptPayload, prefixDepth: String, modelRole: String = "assistant"): List<Pair<String, String>> {
        val baseSize = payload.messages.size
        val inserts = payload.depthInjections
            .map { (baseSize - it.depth).coerceIn(0, baseSize) to (prefixDepth + it.content) }
            .sortedBy { it.first }
        val raw = mutableListOf<Pair<String, String>>()
        var ins = 0
        for (i in 0..baseSize) {
            while (ins < inserts.size && inserts[ins].first == i) {
                raw.add("user" to inserts[ins].second)
                ins++
            }
            if (i < baseSize) {
                val m = payload.messages[i]
                val role = if (m.role == "assistant") modelRole else "user"
                if (m.content.isNotBlank()) raw.add(role to m.content)
            }
        }
        if (raw.isEmpty()) raw.add("user" to START_CUE)
        if (raw.first().first == modelRole) raw.add(0, "user" to START_CUE)
        if (raw.last().first == modelRole) raw.add("user" to CONTINUE_CUE)

        val merged = mutableListOf<Pair<String, String>>()
        for (t in raw) {
            if (t.second.isBlank()) continue
            if (merged.isNotEmpty() && merged.last().first == t.first) {
                merged[merged.size - 1] = t.first to (merged.last().second + "\n\n" + t.second)
            } else {
                merged.add(t)
            }
        }
        return merged
    }

    private fun encodeQuery(s: String): String = URLEncoder.encode(s.trim(), "UTF-8")
    private fun encodePath(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}