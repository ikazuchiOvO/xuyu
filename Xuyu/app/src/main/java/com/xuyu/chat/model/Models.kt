package com.xuyu.chat.model

import com.xuyu.chat.core.PresetDefaults
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class ApiProvider(val label: String) {
    OPENAI("OpenAI 兼容"),
    ANTHROPIC("Anthropic Claude"),
    GEMINI("Google Gemini")
}

data class LoreEntry(
    val id: String = newId(),
    val comment: String = "",
    val keys: List<String> = emptyList(),
    val secondaryKeys: List<String> = emptyList(),
    val content: String = "",
    val constant: Boolean = false,
    val selective: Boolean = false,
    val order: Int = 100,
    /** 0 = before character, 1 = after character, 2..4 = inserted into chat at [depth]. */
    val position: Int = 1,
    val depth: Int = 4,
    val enabled: Boolean = true
)

/**
 * A SillyTavern character-scoped regex script (stored in the card's extensions.regex_scripts).
 * Placement bit values follow SillyTavern: 1 user input, 2 AI output, 3 slash command, 5 world info, 6 reasoning.
 */
data class RegexScript(
    val id: String = newId(),
    val name: String = "",
    val findRegex: String = "",
    val replaceString: String = "",
    val trimStrings: List<String> = emptyList(),
    val placement: List<Int> = listOf(2),
    val disabled: Boolean = false,
    val markdownOnly: Boolean = false,
    val promptOnly: Boolean = false,
    val runOnEdit: Boolean = false,
    /** 0 = none, 1 = substitute macros (raw), 2 = substitute macros (escaped). */
    val substituteRegex: Int = 0,
    val minDepth: Int? = null,
    val maxDepth: Int? = null
)

data class ScriptButton(val name: String, val visible: Boolean = true)

/** A TavernHelper (JS-Slash-Runner) character script from extensions.tavern_helper.scripts. */
data class CardScript(
    val id: String = newId(),
    val name: String = "",
    val content: String = "",
    val info: String = "",
    val enabled: Boolean = false,
    val buttons: List<ScriptButton> = emptyList()
)

data class Character(
    val id: String = newId(),
    val name: String = "未命名角色",
    val avatarFile: String? = null,
    val creator: String = "",
    val characterVersion: String = "",
    val tags: List<String> = emptyList(),
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val firstMes: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val mesExample: String = "",
    val systemPrompt: String = "",
    val postHistoryInstructions: String = "",
    val creatorNotes: String = "",
    val book: List<LoreEntry> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val spec: String = "chara_card_v2",
    val sample: Boolean = false,
    /** Card-level regex scripts (扩展：正则). */
    val regexScripts: List<RegexScript> = emptyList(),
    /** Card-level TavernHelper scripts (扩展：酒馆助手脚本). */
    val cardScripts: List<CardScript> = emptyList(),
    /** Initial character-scope variables from extensions.tavern_helper.variables (JSON object). */
    val helperVariablesJson: String = "{}",
    /** Original card `extensions` object, kept so exporting the card does not silently drop plugin data. */
    val extensionsRawJson: String = ""
) {
    val hasFrontendExtensions: Boolean
        get() = regexScripts.isNotEmpty() || cardScripts.isNotEmpty()
    val greetingVariants: List<String>
        get() = (listOf(firstMes) + alternateGreetings).filter { it.isNotBlank() }.ifEmpty { listOf("*（这个角色还没有开场白）*") }

    fun tagline(): String {
        val note = creatorNotes.trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        if (note.isNotBlank()) return note
        val desc = description.trim().replace(Regex("\\s+"), " ")
        return if (desc.length > 64) desc.take(64).trimEnd() + "…" else desc.ifBlank { "还没有角色设定" }
    }
}

/** A named output-style preset: formatting instructions appended to the system prompt. */
data class ChatPreset(
    val id: String = newId(),
    val name: String = "新预设",
    val description: String = "",
    val formatPrompt: String = "",
    val choicesEnabled: Boolean = false,
    /** Raw SillyTavern Chat Completion preset JSON when this preset was imported from 酒馆. */
    val stPresetJson: String = "",
    /** Custom prompt appended when [choicesEnabled] is on; blank means use [com.xuyu.chat.core.PresetDefaults.CHOICES_INSTRUCTION]. */
    val choicesPrompt: String = ""
) {
    val isTavernPreset: Boolean get() = stPresetJson.isNotBlank()
}

data class MessageVariant(
    val content: String = "",
    val reasoning: String = "",
    val error: String? = null
)

data class ChatMessage(
    val id: String = newId(),
    val role: String, // "user" | "assistant"
    val variants: List<MessageVariant> = listOf(MessageVariant()),
    val variantIndex: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val isGreeting: Boolean = false,
    /** Floor variables ("data" in TavernHelper / message-scoped variables in SillyTavern), stored as a JSON object string. */
    val dataJson: String = "{}"
) {
    val active: MessageVariant
        get() = variants.getOrElse(variantIndex.coerceIn(0, (variants.size - 1).coerceAtLeast(0))) { variants.lastOrNull() ?: MessageVariant() }

    val content: String get() = active.content
    val reasoning: String get() = active.reasoning
    val error: String? get() = active.error
    val variantCount: Int get() = variants.size.coerceAtLeast(1)

    fun withActive(transform: (MessageVariant) -> MessageVariant): ChatMessage {
        val idx = variantIndex.coerceIn(0, (variants.size - 1).coerceAtLeast(0))
        val list = variants.toMutableList()
        if (list.isEmpty()) list.add(MessageVariant())
        list[idx] = transform(list[idx])
        return copy(variants = list)
    }
}

data class Chat(
    val id: String = newId(),
    val characterId: String,
    val title: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val customTitle: Boolean = false,
    /** When null the chat follows [AppSettings.activePresetId]; otherwise it uses this preset only. */
    val presetId: String? = null,
    /** Chat-scoped variables for card scripts (JSON object string). */
    val variablesJson: String = "{}",
    /** Per-chat overrides for character-scoped variables (JSON object string). */
    val characterVarsJson: String = "{}",
    /** Script-private variables keyed by script id (JSON object of objects). */
    val scriptVarsJson: String = "{}"
) {
    fun preview(): String {
        val last = messages.lastOrNull() ?: return "还没有消息"
        val text = last.content.ifBlank { last.error ?: "" }.replace(Regex("\\s+"), " ").trim()
        return when {
            text.isBlank() -> "还没有消息"
            last.role == "user" -> "你：$text"
            else -> text
        }
    }
}

data class ApiProfile(
    val id: String = newId(),
    val name: String = "新接口",
    val provider: ApiProvider = ApiProvider.OPENAI,
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val temperature: Double = 0.85,
    val topP: Double = 0.95,
    val maxTokens: Int = 1024,
    val contextWindow: Int = 16384,
    val streaming: Boolean = true,
    /** Optional sampler overrides coming from an imported SillyTavern preset. */
    val frequencyPenalty: Double? = null,
    val presencePenalty: Double? = null
)

data class AppSettings(
    val userName: String = "旅人",
    val userPersona: String = "",
    val systemPrompt: String = "",
    val themeMode: String = "system", // system | light | dark
    val accent: String = "violet", // violet | ocean | forest | sunset
    val dynamicColor: Boolean = false,
    val loreScanDepth: Int = 6,
    val chatPresets: List<ChatPreset> = PresetDefaults.builtins,
    val activePresetId: String = PresetDefaults.DEFAULT_ID,
    /** Global variables shared by all chats (JSON object string). */
    val globalVariablesJson: String = "{}",
    /** Run enabled TavernHelper card scripts automatically when a chat opens. */
    val autoRunCardScripts: Boolean = true,
    /** Allow card HTML/scripts to load external https resources (CDNs, images, fonts). */
    val allowExternalFrontend: Boolean = true,
    /** Run ST-Prompt-Template style EJS templates (<% ... %>) before generation and when rendering messages. */
    val promptTemplateEnabled: Boolean = true
)

data class PromptMessage(val role: String, val content: String)

data class DepthInjection(val depth: Int, val content: String)

data class PromptPayload(
    val system: String,
    val messages: List<PromptMessage>,
    val depthInjections: List<DepthInjection> = emptyList(),
    val postHistoryInstructions: String = ""
)

data class GenerationResult(
    val content: String,
    val reasoning: String = ""
)

class ApiException(message: String, val statusCode: Int? = null) : Exception(message)
class CardParseException(message: String) : Exception(message)