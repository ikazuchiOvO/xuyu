package com.xuyu.chat.data

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.xuyu.chat.core.VariableStore
import com.xuyu.chat.model.CardScript
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.RegexScript
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Colors handed to card HTML frontends so they can blend into the app theme. */
data class FrontendTheme(
    val dark: Boolean,
    val background: String,
    val surface: String,
    val foreground: String,
    val primary: String,
    val onPrimary: String,
    val outline: String
) {
    companion object {
        fun from(scheme: ColorScheme, dark: Boolean): FrontendTheme = FrontendTheme(
            dark = dark,
            background = hex(scheme.background),
            surface = hex(scheme.surfaceContainerLow),
            foreground = hex(scheme.onSurface),
            primary = hex(scheme.primary),
            onPrimary = hex(scheme.onPrimary),
            outline = hex(scheme.outlineVariant)
        )

        private fun hex(c: Color): String = String.format(Locale.US, "#%06X", 0xFFFFFF and c.toArgb())
    }
}

/**
 * Builds the data passed to WebView-hosted card frontends & card scripts, and assembles their HTML pages.
 * The runtime contract is implemented in assets/xuyu-shim.js.
 */
object FrontendBridge {
    @Volatile
    private var cachedShim: String? = null

    fun loadShim(context: Context): String {
        cachedShim?.let { return it }
        val text = context.assets.open("xuyu-shim.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        cachedShim = text
        return text
    }

    /** Chat snapshot consumed by the shim: messages (TavernHelper shape), variable trees and flags. */
    fun buildState(
        chat: Chat,
        character: Character,
        settings: com.xuyu.chat.model.AppSettings,
        currentMessageId: Int? = null,
        streaming: Boolean = false,
        presetName: String = "",
        regexScripts: List<RegexScript> = emptyList()
    ): JSONObject {
        val charName = character.name.ifBlank { "角色" }
        val userName = settings.userName.ifBlank { "你" }
        val messages = JSONArray()
        val messageVars = JSONObject()
        val msgList = chat.messages
        msgList.forEachIndexed { index, m ->
            // Hide the streaming assistant message so scripts receive MESSAGE_RECEIVED once, with the final text
            // (and so snapshots do not churn on every streamed token).
            if (streaming && index == msgList.lastIndex && m.role == "assistant") {
                return@forEachIndexed
            }
            val data = VariableStore.parseObject(m.dataJson)
            if (data.length() > 0) messageVars.put(index.toString(), data)
            messages.put(
                JSONObject().apply {
                    put("message_id", index)
                    put("name", if (m.role == "user") userName else charName)
                    put("role", m.role)
                    put("is_hidden", false)
                    put("message", m.content)
                    put("data", data)
                    put("extra", JSONObject())
                    put("swipes", JSONArray().apply { m.variants.forEach { put(it.content) } })
                    put("swipe_id", m.variantIndex)
                    put("swipes_data", JSONArray())
                    put("swipes_info", JSONArray())
                }
            )
        }
        val chatVars = VariableStore.parseObject(chat.variablesJson)
        val characterVars = VariableStore.merge(
            VariableStore.parseObject(character.helperVariablesJson),
            VariableStore.parseObject(chat.characterVarsJson)
        )
        val globalVars = VariableStore.parseObject(settings.globalVariablesJson)
        val scriptVars = VariableStore.parseObject(chat.scriptVarsJson)
        val variables = JSONObject().apply {
            put("chat", chatVars)
            put("character", characterVars)
            put("global", globalVars)
            put("script", scriptVars)
            put("message", messageVars)
        }
        return JSONObject().apply {
            put("chatId", chat.id)
            put("characterName", charName)
            put("userName", userName)
            put("messages", messages)
            put("variables", variables)
            put("streaming", streaming)
            put("presetName", presetName)
            put("regexScripts", regexScriptsJson(regexScripts))
            if (currentMessageId != null) put("currentMessageId", currentMessageId)
        }
    }

    /** Serializes merged preset + card regexes for TavernHelper.getTavernRegexes() and format helpers. */
    fun regexScriptsJson(scripts: List<RegexScript>): JSONArray = JSONArray().apply {
        scripts.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id)
                put("scriptName", r.name)
                put("findRegex", r.findRegex)
                put("replaceString", r.replaceString)
                put("trimStrings", JSONArray(r.trimStrings))
                put("placement", JSONArray(r.placement))
                put("disabled", r.disabled)
                put("markdownOnly", r.markdownOnly)
                put("promptOnly", r.promptOnly)
                put("runOnEdit", r.runOnEdit)
                put("substituteRegex", r.substituteRegex)
                if (r.minDepth != null) put("minDepth", r.minDepth)
                if (r.maxDepth != null) put("maxDepth", r.maxDepth)
            })
        }
    }

    fun charDataJson(character: Character): JSONObject {
        val extensions = try {
            if (character.extensionsRawJson.isBlank()) JSONObject() else JSONObject(character.extensionsRawJson)
        } catch (_: Exception) {
            JSONObject()
        }
        val data = JSONObject().apply {
            put("name", character.name)
            put("description", character.description)
            put("personality", character.personality)
            put("scenario", character.scenario)
            put("first_mes", character.firstMes)
            put("mes_example", character.mesExample)
            put("creator_notes", character.creatorNotes)
            put("system_prompt", character.systemPrompt)
            put("post_history_instructions", character.postHistoryInstructions)
            put("alternate_greetings", JSONArray(character.alternateGreetings))
            put("tags", JSONArray(character.tags))
            put("creator", character.creator)
            put("character_version", character.characterVersion)
            put("extensions", extensions)
        }
        return JSONObject().apply {
            put("name", character.name)
            put("avatar", "${character.id}.png")
            put("description", character.description)
            put("personality", character.personality)
            put("scenario", character.scenario)
            put("first_mes", character.firstMes)
            put("mes_example", character.mesExample)
            put("creatorcomment", character.creatorNotes)
            put("tags", JSONArray(character.tags))
            put("data", data)
        }
    }

    fun charFieldsJson(character: Character): JSONObject = JSONObject().apply {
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
    }

    /** Boot payload for a message HTML frontend. */
    fun messageBootJson(
        state: JSONObject,
        character: Character,
        currentMessageId: Int,
        charAvatar: String? = null,
        userAvatar: String? = null
    ): String = JSONObject().apply {
        put("mode", "message")
        put("currentMessageId", currentMessageId)
        put("state", state)
        put("characterId", character.id)
        put("character", charDataJson(character))
        put("charFields", charFieldsJson(character))
        put("avatars", JSONObject().apply {
            if (!charAvatar.isNullOrBlank()) put("char", charAvatar)
            if (!userAvatar.isNullOrBlank()) put("user", userAvatar)
        })
    }.toString()

    /** Boot payload for the hidden card-script host. */
    fun scriptBootJson(
        state: JSONObject,
        character: Character,
        scripts: List<CardScript>,
        charAvatar: String? = null,
        userAvatar: String? = null,
        presetName: String = "",
        regexScripts: List<RegexScript> = emptyList()
    ): String = JSONObject().apply {
        put("mode", "script")
        put("state", state)
        put("characterId", character.id)
        put("character", charDataJson(character))
        put("charFields", charFieldsJson(character))
        put("presetName", presetName)
        put("regexScripts", regexScriptsJson(regexScripts))
        put("scripts", JSONArray().apply {
            scripts.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("info", s.info)
                    put("enabled", s.enabled)
                    put("content", s.content)
                    put("buttons", JSONArray().apply {
                        s.buttons.forEach { b -> put(JSONObject().apply { put("name", b.name); put("visible", b.visible) }) }
                    })
                })
            }
        })
        put("avatars", JSONObject().apply {
            if (!charAvatar.isNullOrBlank()) put("char", charAvatar)
            if (!userAvatar.isNullOrBlank()) put("user", userAvatar)
        })
    }.toString()

    private fun escapeForScript(json: String): String = json
        .replace("</", "<\\/")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")

    /** Wraps frontend HTML (or an empty body for the script host) with theme CSS, boot state and the compatibility shim. */
    fun pageHtml(contentHtml: String, bootJson: String, theme: FrontendTheme, shim: String): String {
        val css = buildString {
            append(":root{color-scheme:${if (theme.dark) "dark" else "light"};--xuyu-primary:${theme.primary};--xuyu-bg:${theme.background};--xuyu-surface:${theme.surface};--xuyu-fg:${theme.foreground};--xuyu-outline:${theme.outline};}\n")
            append("*,*::before,*::after{box-sizing:border-box}\n")
            append("html,body{margin:0!important;padding:0;max-width:100%!important;background:transparent;}\n")
            append("body{color:var(--xuyu-fg);font:15px/1.6 -apple-system,BlinkMacSystemFont,\"Noto Sans SC\",\"PingFang SC\",system-ui,sans-serif;-webkit-text-size-adjust:100%;word-break:break-word;}\n")
            append("img,video,canvas,svg{max-width:100%;height:auto;}\n")
            append("body::-webkit-scrollbar{width:0;height:0}\n")
            append("button,input,select,textarea{font-family:inherit}\n")
            append("a{color:var(--xuyu-primary)}\n")
        }
        // Appended after the message HTML so preset <style> blocks cannot override these layout
        // guarantees with later !important rules. Message HTML is rendered like SillyTavern's
        // inline message DOM: full-width, auto-height, no page-level scroll box.
        val layoutCss = buildString {
            append("html,body{display:block!important;position:static!important;float:none!important;")
            append("width:100%!important;max-width:100%!important;min-width:0!important;")
            append("height:auto!important;min-height:0!important;max-height:none!important;")
            append("overflow:visible!important;margin:0!important;padding:0!important;background:transparent!important;}")
            append("body *{max-width:100%!important;}")
            append("body{overflow-wrap:break-word;}")
        }
        val html = StringBuilder(contentHtml.length + shim.length + bootJson.length + 2500)
        html.append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\">")
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\">")
        html.append("<style id=\"__xuyu_theme__\">").append(css).append("</style>")
        html.append("<script>window.parent=window;window.top=window;</script>")
        html.append("<script>window.__XUYU_BOOT__=").append(escapeForScript(bootJson)).append(";</script>")
        html.append("<script>").append(shim).append("</script>")
        html.append("</head><body>").append(contentHtml)
        html.append("<style id=\"__xuyu_layout__\">").append(layoutCss).append("</style>")
        html.append("</body></html>")
        return html.toString()
    }

    /** Quote a snapshot JSON for safe embedding into evaluateJavascript("window.__xuyuUpdateJson(...)"). */
    fun jsUpdateCall(stateJson: String): String = "window.__xuyuUpdateJson && window.__xuyuUpdateJson(${JSONObject.quote(stateJson)});"

    // ---------------------------------------------------------------- prompt template host

    @Volatile
    private var cachedTemplateScript: String? = null

    fun loadTemplateScript(context: Context): String {
        cachedTemplateScript?.let { return it }
        val text = context.assets.open("xuyu-template.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        cachedTemplateScript = text
        return text
    }

    /** Minimal page for the hidden EJS template engine WebView. */
    fun templatePageHtml(script: String): String = buildString {
        append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
        append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        append("<style>html,body{margin:0;padding:0;background:transparent}</style>")
        append("</head><body><script>")
        append(script.replace("</script", "<\\/script"))
        append("</script></body></html>")
    }
}