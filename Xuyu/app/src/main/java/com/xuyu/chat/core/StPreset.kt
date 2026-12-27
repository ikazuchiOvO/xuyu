package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.CardScript
import com.xuyu.chat.model.RegexScript
import org.json.JSONObject

/**
 * SillyTavern Chat Completion preset support.
 *
 * A SillyTavern preset is a JSON file with top-level sampler values plus:
 *  - `prompts`: reusable prompt entries. Either a content entry
 *    (`identifier`, `name`, `role`, `content`, optional `injection_position`/`injection_depth`) or a
 *    marker entry (`marker: true`, e.g. `worldInfoBefore`, `charDescription`, `chatHistory`).
 *  - `prompt_order`: groups selected by character id. Single chats prefer the global dummy group
 *    `100001`, fall back to legacy `100000`, then to the first group. Each slot holds
 *    `{identifier, enabled}`; the slot boolean is authoritative and a missing boolean falls back to
 *    the prompt's own `enabled !== false`.
 *
 * The raw JSON is stored on [com.xuyu.chat.model.ChatPreset.stPresetJson] so prompt entries, ordering
 * and sampler values survive an app restart without having to mirror the whole SillyTavern schema.
 */
data class StPromptEntry(
    val identifier: String,
    val name: String = "",
    val role: String = "system", // system | user | assistant
    val content: String = "",
    val marker: Boolean = false,
    val enabled: Boolean = true,
    val injectionPosition: Int = 0, // 0 = relative, 1 = absolute @Depth
    val injectionDepth: Int = 4
)

data class StPromptSlot(val identifier: String, val enabled: Boolean? = null)

data class StPresetData(
    val prompts: List<StPromptEntry>,
    val order: List<StPromptSlot>,
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val contextWindow: Int? = null,
    val frequencyPenalty: Double? = null,
    val presencePenalty: Double? = null,
    val wiFormat: String = "{0}",
    val personalityFormat: String = "{{personality}}",
    val scenarioFormat: String = "{{scenario}}",
    /** Preset-scoped regex scripts embedded in `extensions.regex_scripts` (or legacy top-level keys). */
    val regexScripts: List<RegexScript> = emptyList(),
    /** Preset-scoped TavernHelper scripts embedded in `extensions.tavern_helper.scripts`. */
    val scripts: List<CardScript> = emptyList()
)

object StPreset {
    const val GLOBAL_ORDER_DUMMY_ID = 100001
    const val LEGACY_ORDER_DUMMY_ID = 100000

    private val BUILTIN_MARKERS = setOf(
        "worldInfoBefore",
        "worldInfoAfter",
        "charDescription",
        "charPersonality",
        "scenario",
        "personaDescription",
        "dialogueExamples",
        "chatHistory"
    )

    /**
     * Parses a SillyTavern Chat Completion preset. Returns null when the input is not valid JSON or
     * contains no prompt entries (for example a Text Completion preset).
     */
    fun parse(raw: String?): StPresetData? {
        if (raw.isNullOrBlank()) return null
        val root = try {
            JSONObject(raw.trim())
        } catch (_: Exception) {
            return null
        }
        val prompts = mutableListOf<StPromptEntry>()
        val promptsArray = root.optJSONArray("prompts")
        if (promptsArray != null) {
            for (i in 0 until promptsArray.length()) {
                val o = promptsArray.optJSONObject(i) ?: continue
                val identifier = o.optString("identifier").trim()
                if (identifier.isEmpty()) continue
                val marker = o.optBoolean("marker", false) || identifier in BUILTIN_MARKERS
                prompts.add(
                    StPromptEntry(
                        identifier = identifier,
                        name = o.optString("name").trim(),
                        role = normalizeRole(o.optString("role")),
                        content = o.optString("content"),
                        marker = marker,
                        enabled = o.optBoolean("enabled", true),
                        injectionPosition = o.optInt("injection_position", 0),
                        injectionDepth = o.optInt("injection_depth", 4)
                    )
                )
            }
        }
        if (prompts.isEmpty()) return null

        // Legacy top-level fields are still present in older / migrated SillyTavern presets.
        val legacyMain = root.optString("system_prompt")
        val legacyPost = root.optString("post_history_instructions")
        if (legacyMain.isNotBlank()) {
            val mainIdx = prompts.indexOfFirst { it.identifier == "main" && !it.marker }
            if (mainIdx < 0) {
                prompts.add(0, StPromptEntry(identifier = "main", name = "Main Prompt", content = legacyMain))
            } else if (prompts[mainIdx].content.isBlank()) {
                prompts[mainIdx] = prompts[mainIdx].copy(content = legacyMain)
            }
        }
        if (legacyPost.isNotBlank()) {
            val jailIdx = prompts.indexOfFirst { it.identifier == "jailbreak" && !it.marker }
            if (jailIdx < 0) {
                prompts.add(StPromptEntry(identifier = "jailbreak", name = "Post-History Instructions", content = legacyPost))
            } else if (prompts[jailIdx].content.isBlank()) {
                prompts[jailIdx] = prompts[jailIdx].copy(content = legacyPost)
            }
        }

        val order = resolveOrder(root, prompts)
        val extensions = parsePresetExtensions(root)
        return StPresetData(
            prompts = prompts,
            order = order,
            temperature = optFiniteDouble(root, "temperature"),
            topP = optFiniteDouble(root, "top_p"),
            maxTokens = firstPositiveInt(root, "openai_max_tokens", "max_tokens"),
            contextWindow = firstPositiveInt(root, "openai_max_context", "max_context"),
            frequencyPenalty = optFiniteDouble(root, "frequency_penalty"),
            presencePenalty = optFiniteDouble(root, "presence_penalty"),
            wiFormat = root.optString("wi_format").ifBlank { "{0}" },
            personalityFormat = root.optString("personality_format").ifBlank { "{{personality}}" },
            scenarioFormat = root.optString("scenario_format").ifBlank { "{{scenario}}" },
            regexScripts = extensions.regexScripts,
            scripts = extensions.cardScripts
        )
    }

    /**
     * SillyTavern stores preset-scoped regex scripts and TavernHelper scripts in `extensions`.
     * Some community presets also put those arrays at the root level, so read both and dedupe by id.
     */
    private fun parsePresetExtensions(root: JSONObject): CardParser.ParsedExtensions {
        val containers = mutableListOf<JSONObject>()
        val extValue = root.opt("extensions")
        val extObj = when (extValue) {
            is JSONObject -> extValue
            is String -> try { JSONObject(extValue) } catch (_: Exception) { null }
            else -> null
        }
        if (extObj != null) containers.add(extObj)
        val top = JSONObject()
        for (key in listOf("regex_scripts", "regexScripts", "tavern_helper", "TavernHelper_scripts", "TavernHelper_characterScriptVariables")) {
            if (root.has(key) && !root.isNull(key)) top.put(key, root.opt(key))
        }
        if (top.length() > 0) containers.add(top)
        if (containers.isEmpty()) return CardParser.ParsedExtensions()

        val regexes = mutableListOf<RegexScript>()
        val scripts = mutableListOf<CardScript>()
        for (container in containers) {
            val parsed = CardParser.parseExtensions(container)
            regexes.addAll(parsed.regexScripts)
            scripts.addAll(parsed.cardScripts)
        }
        return CardParser.ParsedExtensions(
            regexScripts = regexes.distinctBy { it.id },
            cardScripts = scripts.distinctBy { it.id }
        )
    }

    private fun resolveOrder(root: JSONObject, prompts: List<StPromptEntry>): List<StPromptSlot> {
        val groups = root.optJSONArray("prompt_order")
        if (groups != null && groups.length() > 0) {
            val objects = (0 until groups.length()).mapNotNull { groups.optJSONObject(it) }
            fun groupId(o: JSONObject): Int =
                o.optString("character_id").trim().toIntOrNull()
                    ?: if (o.has("character_id")) o.optInt("character_id", -1) else -1
            val chosen = objects.firstOrNull { groupId(it) == GLOBAL_ORDER_DUMMY_ID }
                ?: objects.firstOrNull { groupId(it) == LEGACY_ORDER_DUMMY_ID }
                ?: objects.firstOrNull()
            val arr = chosen?.optJSONArray("order")
            if (arr != null && arr.length() > 0) {
                val slots = mutableListOf<StPromptSlot>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("identifier").trim()
                    if (id.isEmpty()) continue
                    val enabled = if (o.has("enabled") && !o.isNull("enabled")) o.optBoolean("enabled", true) else null
                    slots.add(StPromptSlot(id, enabled))
                }
                if (slots.isNotEmpty()) return slots
            }
        }
        // No usable prompt_order: keep every entry in declaration order (import still works).
        return prompts.map { StPromptSlot(it.identifier, null) }
    }

    /** Slot-enabled boolean wins; otherwise fall back to the prompt's own enabled flag (default true). */
    fun entryEnabled(slotEnabled: Boolean?, prompt: StPromptEntry): Boolean =
        slotEnabled ?: prompt.enabled

    private fun normalizeRole(raw: String): String = when (raw.trim().lowercase()) {
        "user" -> "user"
        "assistant" -> "assistant"
        else -> "system"
    }

    private fun optFiniteDouble(o: JSONObject, key: String): Double? {
        if (!o.has(key) || o.isNull(key)) return null
        val v = o.optDouble(key, Double.NaN)
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private fun firstPositiveInt(o: JSONObject, vararg keys: String): Int? {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.optInt(k, 0)
            if (v > 0) return v
        }
        return null
    }

    /** Applies the preset's sampler parameters on top of the active API profile. */
    fun applySampling(profile: ApiProfile, raw: String?): ApiProfile {
        val st = parse(raw) ?: return profile
        var out = profile
        st.temperature?.let { out = out.copy(temperature = it.coerceIn(0.0, 2.0)) }
        st.topP?.let { if (it > 0.0) out = out.copy(topP = it.coerceIn(0.0, 1.0)) }
        st.maxTokens?.let { if (it in 16..131072) out = out.copy(maxTokens = it) }
        st.contextWindow?.let { if (it in 1024..2_000_000) out = out.copy(contextWindow = it) }
        st.frequencyPenalty?.let { out = out.copy(frequencyPenalty = it.coerceIn(-2.0, 2.0)) }
        st.presencePenalty?.let { out = out.copy(presencePenalty = it.coerceIn(-2.0, 2.0)) }
        return out
    }

    /** One-line summary for preset cards. */
    fun summary(raw: String?): String {
        val st = parse(raw) ?: return "酒馆预设（无法解析）"
        val byId = st.prompts.associateBy { it.identifier }
        val enabledCount = st.order.count { slot ->
            val p = byId[slot.identifier] ?: return@count false
            entryEnabled(slot.enabled, p)
        }
        val parts = mutableListOf("酒馆预设", "启用 $enabledCount / ${st.prompts.size} 条提示词")
        st.temperature?.let { parts.add("温度 ${trimNum(it)}") }
        st.topP?.let { parts.add("top_p ${trimNum(it)}") }
        st.maxTokens?.let { parts.add("max_tokens $it") }
        st.contextWindow?.let { parts.add("上下文 $it") }
        if (st.regexScripts.isNotEmpty()) parts.add("内置正则 ${st.regexScripts.size} 条")
        if (st.scripts.isNotEmpty()) parts.add("内置脚本 ${st.scripts.size} 个")
        return parts.joinToString(" · ")
    }

    /** Reads a display name from preset JSON (`name` / `preset_name`) for the import flow. */
    fun displayName(raw: String?): String? {
        val root = try {
            JSONObject(raw.orEmpty().trim())
        } catch (_: Exception) {
            return null
        }
        return root.optString("name").trim().ifBlank { root.optString("preset_name").trim() }.takeIf { it.isNotEmpty() }
    }

    private fun trimNum(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')
}