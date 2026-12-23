package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.model.ChatMessage
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds requests for the hidden WebView EJS host (`assets/xuyu-template.js`) and parses its replies.
 * All JavaScript execution happens in the WebView; this object only assembles JSON payloads.
 */
object TemplateEngine {

    data class Result(
        val outputs: Map<String, String>,
        val errors: Map<String, String>,
        val globalJson: String?,
        val localJson: String?,
        val messageVars: Map<String, String>
    )

    fun hasTemplate(text: String?): Boolean = !text.isNullOrEmpty() && text.contains("<%")

    /** Oldest→newest floor data for the template runtime; message ids are list indices. */
    fun messagesArray(chat: Chat?, character: Character, settings: AppSettings): JSONArray {
        val arr = JSONArray()
        chat?.messages?.forEachIndexed { index, msg ->
            val o = JSONObject()
            o.put("id", index)
            o.put("role", if (msg.role == "user") "user" else "assistant")
            o.put("name", if (msg.role == "user") settings.userName else character.name)
            o.put("message", msg.content)
            o.put("data", VariableStore.parseObject(msg.dataJson))
            arr.put(o)
        }
        return arr
    }

    /** All enabled world info entries (decorators stripped), used by getwi / getWorldInfoData. */
    fun loreArray(character: Character): JSONArray {
        val arr = JSONArray()
        character.book.forEachIndexed { index, e ->
            if (!e.enabled) return@forEachIndexed
            val p = Decorators.parse(e.content, e.comment)
            if (Decorators.isDontActivate(p)) return@forEachIndexed
            val o = JSONObject()
            o.put("uid", index)
            o.put("comment", Decorators.cleanTitle(e.comment))
            o.put("rawComment", e.comment)
            o.put("content", p.body)
            o.put("key", JSONArray(e.keys))
            o.put("keysecondary", JSONArray(e.secondaryKeys))
            o.put("constant", e.constant)
            o.put("order", e.order)
            o.put("position", e.position)
            o.put("depth", e.depth)
            o.put("world", character.name)
            arr.put(o)
        }
        return arr
    }

    fun characterObject(character: Character): JSONObject = JSONObject().apply {
        put("name", character.name)
        put("description", character.description)
        put("personality", character.personality)
        put("scenario", character.scenario)
        put("first_mes", character.firstMes)
        put("mes_example", character.mesExample)
        put("system_prompt", character.systemPrompt)
        put("post_history_instructions", character.postHistoryInstructions)
        put("creator_notes", character.creatorNotes)
        put("alternate_greetings", JSONArray(character.alternateGreetings))
        put("tags", JSONArray(character.tags))
        put("creator", character.creator)
        put("character_version", character.characterVersion)
    }

    fun baseRequest(
        mode: String,
        chat: Chat?,
        character: Character,
        settings: AppSettings,
        profile: ApiProfile?,
        initialVariablesJson: String? = null,
        charAvatar: String? = null,
        userAvatar: String? = null
    ): JSONObject {
        val req = JSONObject()
        req.put("mode", mode)
        val vars = JSONObject()
        vars.put("global", VariableStore.parseObject(settings.globalVariablesJson))
        vars.put("local", VariableStore.parseObject(chat?.variablesJson))
        vars.put(
            "character",
            VariableStore.merge(
                VariableStore.parseObject(character.helperVariablesJson),
                VariableStore.parseObject(chat?.characterVarsJson)
            )
        )
        req.put("variables", vars)
        if (!initialVariablesJson.isNullOrBlank()) {
            try {
                req.put("initialVariables", JSONObject(initialVariablesJson))
            } catch (_: Exception) {
            }
        }
        req.put("messages", messagesArray(chat, character, settings))
        req.put("character", characterObject(character))
        val lore = loreArray(character)
        req.put("lore", lore)

        val msgs = chat?.messages.orEmpty()
        val lastUserIdx = msgs.indexOfLast { it.role == "user" }
        val lastCharIdx = msgs.indexOfLast { it.role != "user" }
        val ctx = JSONObject()
        ctx.put("chatId", chat?.id ?: "")
        ctx.put("characterId", character.id)
        ctx.put("userName", settings.userName)
        ctx.put("charName", character.name)
        ctx.put("charLoreBook", character.name)
        ctx.put("charAvatar", charAvatar ?: "")
        ctx.put("userAvatar", userAvatar ?: "")
        ctx.put("model", profile?.model ?: "")
        ctx.put("generateType", if (mode == "generate") "normal" else "")
        ctx.put("runType", if (mode == "generate") "generate" else "render")
        ctx.put("lastMessageId", msgs.lastIndex)
        ctx.put("lastUserMessageId", lastUserIdx)
        ctx.put("lastCharMessageId", lastCharIdx)
        ctx.put("lastUserMessage", if (lastUserIdx >= 0) msgs[lastUserIdx].content else "")
        ctx.put("lastCharMessage", if (lastCharIdx >= 0) msgs[lastCharIdx].content else "")
        req.put("context", ctx)

        val preset = JSONArray()
        req.put("preset", preset)
        return req
    }

    fun addItems(req: JSONObject, items: List<Pair<String, String>>): JSONObject {
        val arr = JSONArray()
        items.forEach { (id, text) ->
            val o = JSONObject()
            o.put("id", id)
            o.put("text", text)
            arr.put(o)
        }
        req.put("items", arr)
        return req
    }

    /** World info entries tagged `[RENDER:BEFORE]` / `[RENDER:AFTER]` (or the `@@render_*` decorators). */
    fun renderInjections(character: Character): Pair<String, String> {
        val before = mutableListOf<String>()
        val after = mutableListOf<String>()
        character.book.forEach { e ->
            if (!e.enabled) return@forEach
            val p = Decorators.parse(e.content, e.comment)
            if (Decorators.isDontActivate(p)) return@forEach
            val wrapped = Decorators.wrapForTemplate(p)
            when (Decorators.renderPlacement(p)) {
                "before" -> before.add(wrapped)
                "after" -> after.add(wrapped)
            }
        }
        return before.joinToString("\n\n") to after.joinToString("\n\n")
    }

    fun buildRenderRequest(
        chat: Chat?,
        character: Character,
        settings: AppSettings,
        profile: ApiProfile?,
        floorIndex: Int,
        role: String,
        speakerName: String,
        text: String,
        isLast: Boolean,
        cacheKey: String,
        charAvatar: String? = null,
        userAvatar: String? = null
    ): JSONObject {
        val req = baseRequest("render", chat, character, settings, profile, PromptBuilder.initialVariablesJson(character), charAvatar, userAvatar)
        val (before, after) = renderInjections(character)
        val composed = buildString {
            if (before.isNotBlank()) append(before).append('\n')
            append(text)
            if (after.isNotBlank()) append('\n').append(after)
        }
        val item = JSONObject()
        item.put("id", cacheKey)
        item.put("text", composed)
        val meta = JSONObject()
        meta.put("message_id", floorIndex)
        meta.put("swipe_id", chat?.messages?.getOrNull(floorIndex)?.variantIndex ?: 0)
        meta.put("name", speakerName)
        meta.put("is_last", isLast)
        meta.put("is_user", role == "user")
        meta.put("is_system", false)
        item.put("meta", meta)
        val items = JSONArray()
        items.put(item)
        req.put("items", items)
        return req
    }

    fun parseResponse(text: String?): Result? {
        if (text.isNullOrBlank()) return null
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            return null
        }
        if (!root.optBoolean("ok", true)) return null
        val outputs = mutableMapOf<String, String>()
        val errors = mutableMapOf<String, String>()
        val results = root.optJSONArray("results")
        if (results != null) {
            for (i in 0 until results.length()) {
                val r = results.optJSONObject(i) ?: continue
                val id = r.optString("id", "")
                if (id.isNotEmpty()) {
                    outputs[id] = r.optString("output", "")
                    r.optString("error", "").takeIf { it.isNotBlank() }?.let { errors[id] = it }
                }
            }
        }
        val variables = root.optJSONObject("variables")
        val globalJson = variables?.optJSONObject("global")?.takeIf { variables.has("global") && !variables.isNull("global") }?.toString()
        val localJson = variables?.optJSONObject("local")?.takeIf { variables.has("local") && !variables.isNull("local") }?.toString()
        val messageVars = mutableMapOf<String, String>()
        variables?.optJSONObject("messages")?.let { m ->
            val keys = m.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = m.optJSONObject(k) ?: continue
                messageVars[k] = v.toString()
            }
        }
        return Result(outputs, errors, globalJson, localJson, messageVars)
    }
}