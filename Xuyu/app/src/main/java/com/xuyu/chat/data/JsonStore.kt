package com.xuyu.chat.data

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.ApiProvider
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.core.PresetDefaults
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.CardScript
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.MessageVariant
import com.xuyu.chat.model.RegexScript
import com.xuyu.chat.model.ScriptButton
import com.xuyu.chat.model.newId
import org.json.JSONArray
import org.json.JSONObject

/** JSON (de)serialization for local persistence. Tolerant of missing fields from older versions. */
object JsonStore {

    private fun optNullableDouble(o: JSONObject, key: String): Double? {
        if (!o.has(key) || o.isNull(key)) return null
        val v = o.optDouble(key, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun str(o: JSONObject, key: String, def: String = ""): String =
        if (!o.has(key) || o.isNull(key)) def else o.optString(key, def)

    private fun strList(a: JSONArray?): List<String> {
        if (a == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until a.length()) {
            val v = a.opt(i)
            if (v is String) out.add(v)
        }
        return out
    }

    private fun stringArray(list: List<String>): JSONArray {
        val a = JSONArray()
        list.forEach { a.put(it) }
        return a
    }

    // ---------- Character ----------

    fun characterToObj(c: Character): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("name", c.name)
        if (c.avatarFile != null) put("avatarFile", c.avatarFile)
        put("creator", c.creator)
        put("characterVersion", c.characterVersion)
        put("tags", stringArray(c.tags))
        put("description", c.description)
        put("personality", c.personality)
        put("scenario", c.scenario)
        put("firstMes", c.firstMes)
        put("alternateGreetings", stringArray(c.alternateGreetings))
        put("mesExample", c.mesExample)
        put("systemPrompt", c.systemPrompt)
        put("postHistoryInstructions", c.postHistoryInstructions)
        put("creatorNotes", c.creatorNotes)
        put("book", JSONArray().apply { c.book.forEach { put(loreToObj(it)) } })
        put("createdAt", c.createdAt)
        put("updatedAt", c.updatedAt)
        put("spec", c.spec)
        put("sample", c.sample)
        if (c.regexScripts.isNotEmpty()) put("regexScripts", JSONArray().apply { c.regexScripts.forEach { put(regexToObj(it)) } })
        if (c.cardScripts.isNotEmpty()) put("cardScripts", JSONArray().apply { c.cardScripts.forEach { put(scriptToObj(it)) } })
        if (c.helperVariablesJson != "{}") put("helperVariablesJson", c.helperVariablesJson)
        if (c.extensionsRawJson.isNotBlank()) put("extensionsRawJson", c.extensionsRawJson)
    }

    fun characterFromObj(o: JSONObject): Character {
        val bookArr = o.optJSONArray("book")
        val book = mutableListOf<LoreEntry>()
        if (bookArr != null) {
            for (i in 0 until bookArr.length()) {
                bookArr.optJSONObject(i)?.let { book.add(loreFromObj(it)) }
            }
        }
        return Character(
            id = str(o, "id").ifBlank { newId() },
            name = str(o, "name", "未命名角色"),
            avatarFile = str(o, "avatarFile").ifBlank { null },
            creator = str(o, "creator"),
            characterVersion = str(o, "characterVersion"),
            tags = strList(o.optJSONArray("tags")),
            description = str(o, "description"),
            personality = str(o, "personality"),
            scenario = str(o, "scenario"),
            firstMes = str(o, "firstMes"),
            alternateGreetings = strList(o.optJSONArray("alternateGreetings")),
            mesExample = str(o, "mesExample"),
            systemPrompt = str(o, "systemPrompt"),
            postHistoryInstructions = str(o, "postHistoryInstructions"),
            creatorNotes = str(o, "creatorNotes"),
            book = book,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            spec = str(o, "spec", "chara_card_v2"),
            sample = o.optBoolean("sample", false),
            regexScripts = o.optJSONArray("regexScripts")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { regexFromObj(it) } }
            } ?: emptyList(),
            cardScripts = o.optJSONArray("cardScripts")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { scriptFromObj(it) } }
            } ?: emptyList(),
            helperVariablesJson = str(o, "helperVariablesJson", "{}").ifBlank { "{}" },
            extensionsRawJson = str(o, "extensionsRawJson")
        )
    }

    private fun regexToObj(r: RegexScript) = JSONObject().apply {
        put("id", r.id)
        put("name", r.name)
        put("findRegex", r.findRegex)
        put("replaceString", r.replaceString)
        put("trimStrings", stringArray(r.trimStrings))
        put("placement", JSONArray().apply { r.placement.forEach { put(it) } })
        put("disabled", r.disabled)
        put("markdownOnly", r.markdownOnly)
        put("promptOnly", r.promptOnly)
        put("runOnEdit", r.runOnEdit)
        put("substituteRegex", r.substituteRegex)
        if (r.minDepth != null) put("minDepth", r.minDepth)
        if (r.maxDepth != null) put("maxDepth", r.maxDepth)
    }

    private fun regexFromObj(o: JSONObject) = RegexScript(
        id = str(o, "id").ifBlank { newId() },
        name = str(o, "name"),
        findRegex = str(o, "findRegex"),
        replaceString = str(o, "replaceString"),
        trimStrings = strList(o.optJSONArray("trimStrings")),
        placement = o.optJSONArray("placement")?.let { arr -> (0 until arr.length()).map { arr.optInt(it) } }.orEmpty().ifEmpty { listOf(2) },
        disabled = o.optBoolean("disabled", false),
        markdownOnly = o.optBoolean("markdownOnly", false),
        promptOnly = o.optBoolean("promptOnly", false),
        runOnEdit = o.optBoolean("runOnEdit", false),
        substituteRegex = o.optInt("substituteRegex", 0),
        minDepth = if (o.has("minDepth") && !o.isNull("minDepth")) o.optInt("minDepth") else null,
        maxDepth = if (o.has("maxDepth") && !o.isNull("maxDepth")) o.optInt("maxDepth") else null
    )

    private fun scriptToObj(s: CardScript) = JSONObject().apply {
        put("id", s.id)
        put("name", s.name)
        put("content", s.content)
        put("info", s.info)
        put("enabled", s.enabled)
        put("buttons", JSONArray().apply {
            s.buttons.forEach { b -> put(JSONObject().apply { put("name", b.name); put("visible", b.visible) }) }
        })
    }

    private fun scriptFromObj(o: JSONObject) = CardScript(
        id = str(o, "id").ifBlank { newId() },
        name = str(o, "name"),
        content = str(o, "content"),
        info = str(o, "info"),
        enabled = o.optBoolean("enabled", false),
        buttons = o.optJSONArray("buttons")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val b = arr.optJSONObject(i) ?: return@mapNotNull null
                val n = str(b, "name")
                if (n.isBlank()) null else ScriptButton(n, b.optBoolean("visible", true))
            }
        } ?: emptyList()
    )

    private fun loreToObj(e: LoreEntry) = JSONObject().apply {
        put("id", e.id)
        put("comment", e.comment)
        put("keys", stringArray(e.keys))
        put("secondaryKeys", stringArray(e.secondaryKeys))
        put("content", e.content)
        put("constant", e.constant)
        put("selective", e.selective)
        put("order", e.order)
        put("position", e.position)
        put("depth", e.depth)
        put("enabled", e.enabled)
    }

    private fun loreFromObj(o: JSONObject) = LoreEntry(
        id = str(o, "id").ifBlank { newId() },
        comment = str(o, "comment"),
        keys = strList(o.optJSONArray("keys")),
        secondaryKeys = strList(o.optJSONArray("secondaryKeys")),
        content = str(o, "content"),
        constant = o.optBoolean("constant", false),
        selective = o.optBoolean("selective", false),
        order = o.optInt("order", 100),
        position = o.optInt("position", 1).coerceIn(0, 4),
        depth = o.optInt("depth", 4).coerceAtLeast(0),
        enabled = o.optBoolean("enabled", true)
    )

    fun charactersToJson(list: List<Character>): String =
        JSONObject().put("version", 1).put("characters", JSONArray().apply { list.forEach { put(characterToObj(it)) } }).toString()

    fun charactersFromJson(text: String): List<Character> {
        val root = JSONObject(text)
        val arr = root.optJSONArray("characters") ?: return emptyList()
        val out = mutableListOf<Character>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(characterFromObj(it)) }
        }
        return out
    }

    // ---------- Chat ----------

    fun chatToJson(chat: Chat): String = chatToObj(chat).toString()

    fun chatToObj(chat: Chat): JSONObject = JSONObject().apply {
        put("id", chat.id)
        put("characterId", chat.characterId)
        put("title", chat.title)
        put("createdAt", chat.createdAt)
        put("updatedAt", chat.updatedAt)
        put("customTitle", chat.customTitle)
        if (chat.presetId != null) put("presetId", chat.presetId)
        if (chat.variablesJson != "{}") put("variablesJson", chat.variablesJson)
        if (chat.characterVarsJson != "{}") put("characterVarsJson", chat.characterVarsJson)
        if (chat.scriptVarsJson != "{}") put("scriptVarsJson", chat.scriptVarsJson)
        put("messages", JSONArray().apply { chat.messages.forEach { put(messageToObj(it)) } })
    }

    fun chatFromJson(text: String): Chat? = try {
        chatFromObj(JSONObject(text))
    } catch (_: Exception) {
        null
    }

    fun chatFromObj(o: JSONObject): Chat {
        val msgsArr = o.optJSONArray("messages")
        val messages = mutableListOf<ChatMessage>()
        if (msgsArr != null) {
            for (i in 0 until msgsArr.length()) {
                msgsArr.optJSONObject(i)?.let { messages.add(messageFromObj(it)) }
            }
        }
        return Chat(
            id = str(o, "id").ifBlank { newId() },
            characterId = str(o, "characterId"),
            title = str(o, "title"),
            messages = messages,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            customTitle = o.optBoolean("customTitle", false),
            presetId = str(o, "presetId").ifBlank { null },
            variablesJson = str(o, "variablesJson", "{}").ifBlank { "{}" },
            characterVarsJson = str(o, "characterVarsJson", "{}").ifBlank { "{}" },
            scriptVarsJson = str(o, "scriptVarsJson", "{}").ifBlank { "{}" }
        )
    }

    private fun messageToObj(m: ChatMessage) = JSONObject().apply {
        put("id", m.id)
        put("role", m.role)
        put("variantIndex", m.variantIndex)
        put("timestamp", m.timestamp)
        put("isGreeting", m.isGreeting)
        if (m.dataJson != "{}") put("dataJson", m.dataJson)
        put("variants", JSONArray().apply {
            m.variants.forEach { v ->
                put(JSONObject().apply {
                    put("content", v.content)
                    put("reasoning", v.reasoning)
                    if (v.error != null) put("error", v.error)
                })
            }
        })
    }

    private fun messageFromObj(o: JSONObject): ChatMessage {
        val varsArr = o.optJSONArray("variants")
        val variants = mutableListOf<MessageVariant>()
        if (varsArr != null) {
            for (i in 0 until varsArr.length()) {
                val v = varsArr.optJSONObject(i) ?: continue
                variants.add(
                    MessageVariant(
                        content = str(v, "content"),
                        reasoning = str(v, "reasoning"),
                        error = if (v.has("error") && !v.isNull("error")) v.optString("error") else null
                    )
                )
            }
        }
        if (variants.isEmpty()) variants.add(MessageVariant())
        return ChatMessage(
            id = str(o, "id").ifBlank { newId() },
            role = str(o, "role", "user").let { if (it == "assistant") "assistant" else "user" },
            variants = variants,
            variantIndex = o.optInt("variantIndex", 0).coerceIn(0, variants.size - 1),
            timestamp = o.optLong("timestamp", System.currentTimeMillis()),
            isGreeting = o.optBoolean("isGreeting", false),
            dataJson = str(o, "dataJson", "{}").ifBlank { "{}" }
        )
    }

    // ---------- API profiles ----------

    fun profilesToJson(profiles: List<ApiProfile>, activeId: String?): String = JSONObject().apply {
        put("activeId", activeId ?: "")
        put("profiles", JSONArray().apply { profiles.forEach { put(profileToObj(it)) } })
    }.toString()

    fun profilesFromJson(text: String): Pair<List<ApiProfile>, String?> {
        val root = JSONObject(text)
        val arr = root.optJSONArray("profiles")
        val out = mutableListOf<ApiProfile>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { out.add(profileFromObj(it)) }
            }
        }
        val active = str(root, "activeId").ifBlank { null }
        return out to active
    }

    fun profileToObj(p: ApiProfile) = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("provider", p.provider.name)
        put("baseUrl", p.baseUrl)
        put("apiKey", p.apiKey)
        put("model", p.model)
        put("temperature", p.temperature)
        put("topP", p.topP)
        put("maxTokens", p.maxTokens)
        put("contextWindow", p.contextWindow)
        put("streaming", p.streaming)
        p.frequencyPenalty?.let { put("frequencyPenalty", it) }
        p.presencePenalty?.let { put("presencePenalty", it) }
    }

    fun profileFromObj(o: JSONObject): ApiProfile {
        val provider = try {
            ApiProvider.valueOf(str(o, "provider", "OPENAI"))
        } catch (_: Exception) {
            ApiProvider.OPENAI
        }
        return ApiProfile(
            id = str(o, "id").ifBlank { newId() },
            name = str(o, "name", "接口"),
            provider = provider,
            baseUrl = str(o, "baseUrl", "https://api.openai.com/v1"),
            apiKey = str(o, "apiKey"),
            model = str(o, "model", "gpt-4o-mini"),
            temperature = o.optDouble("temperature", 0.85).let { if (it.isNaN()) 0.85 else it },
            topP = o.optDouble("topP", 0.95).let { if (it.isNaN()) 0.95 else it },
            maxTokens = o.optInt("maxTokens", 1024).coerceAtLeast(16),
            contextWindow = o.optInt("contextWindow", 16384).coerceAtLeast(1024),
            streaming = o.optBoolean("streaming", true),
            frequencyPenalty = optNullableDouble(o, "frequencyPenalty"),
            presencePenalty = optNullableDouble(o, "presencePenalty")
        )
    }

    // ---------- Chat presets & Settings ----------

    private fun presetToObj(p: ChatPreset) = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("description", p.description)
        put("formatPrompt", p.formatPrompt)
        put("choicesEnabled", p.choicesEnabled)
        if (p.choicesPrompt.isNotBlank()) put("choicesPrompt", p.choicesPrompt)
        if (p.stPresetJson.isNotBlank()) put("stPresetJson", p.stPresetJson)
    }

    private fun presetFromObj(o: JSONObject) = ChatPreset(
        id = str(o, "id").ifBlank { newId() },
        name = str(o, "name", "未命名预设").ifBlank { "未命名预设" },
        description = str(o, "description"),
        formatPrompt = str(o, "formatPrompt"),
        choicesEnabled = o.optBoolean("choicesEnabled", false),
        stPresetJson = str(o, "stPresetJson"),
        choicesPrompt = str(o, "choicesPrompt")
    )

    fun settingsToJson(s: AppSettings): String = JSONObject().apply {
        put("userName", s.userName)
        put("userPersona", s.userPersona)
        put("systemPrompt", s.systemPrompt)
        put("themeMode", s.themeMode)
        put("accent", s.accent)
        put("dynamicColor", s.dynamicColor)
        put("loreScanDepth", s.loreScanDepth)
        put("activePresetId", s.activePresetId)
        put("chatPresets", JSONArray().apply { s.chatPresets.forEach { put(presetToObj(it)) } })
        if (s.globalVariablesJson != "{}") put("globalVariablesJson", s.globalVariablesJson)
        put("autoRunCardScripts", s.autoRunCardScripts)
        put("allowExternalFrontend", s.allowExternalFrontend)
        put("promptTemplateEnabled", s.promptTemplateEnabled)
    }.toString()

    fun settingsFromJson(text: String): AppSettings {
        val o = JSONObject(text)
        val rawPresets = o.optJSONArray("chatPresets")
        val presets = if (rawPresets != null) {
            val list = mutableListOf<ChatPreset>()
            for (i in 0 until rawPresets.length()) {
                rawPresets.optJSONObject(i)?.let { list.add(presetFromObj(it)) }
            }
            list.ifEmpty { PresetDefaults.builtins }
        } else {
            // Older settings files predate presets: migrate to the built-in set.
            PresetDefaults.builtins
        }
        val wantedPreset = str(o, "activePresetId", PresetDefaults.DEFAULT_ID)
        val activePresetId = if (presets.any { it.id == wantedPreset }) wantedPreset else presets.first().id
        return AppSettings(
            userName = str(o, "userName", "旅人").ifBlank { "旅人" },
            userPersona = str(o, "userPersona"),
            systemPrompt = str(o, "systemPrompt"),
            themeMode = str(o, "themeMode", "system").let { if (it in listOf("system", "light", "dark")) it else "system" },
            accent = str(o, "accent", "violet"),
            dynamicColor = o.optBoolean("dynamicColor", false),
            loreScanDepth = o.optInt("loreScanDepth", 6).coerceIn(1, 30),
            chatPresets = presets,
            activePresetId = activePresetId,
            globalVariablesJson = str(o, "globalVariablesJson", "{}").ifBlank { "{}" },
            autoRunCardScripts = o.optBoolean("autoRunCardScripts", true),
            allowExternalFrontend = o.optBoolean("allowExternalFrontend", true),
            promptTemplateEnabled = o.optBoolean("promptTemplateEnabled", true)
        )
    }
}