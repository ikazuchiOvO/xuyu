package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.DepthInjection
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.PromptMessage
import com.xuyu.chat.model.PromptPayload
import org.json.JSONObject

/** Variables visible while building a prompt, used to expand {{getvar::x}} / {{getglobalvar::x}}. */
class VariableScope(
    val chat: JSONObject = JSONObject(),
    val global: JSONObject = JSONObject(),
    val character: JSONObject = JSONObject()
) {
    fun resolveChat(name: String): String? =
        VariableStore.resolve(chat, name) ?: VariableStore.resolve(character, name)

    fun resolveGlobal(name: String): String? = VariableStore.resolve(global, name)

    companion object {
        val EMPTY = VariableScope()
    }
}

object PromptBuilder {
    const val DEFAULT_ROLEPLAY_PROMPT =
        "你正在进行沉浸式角色扮演。请始终以角色身份回应，保持角色设定、语气与世界观一致；" +
            "不要跳出角色，不要替用户行动或代写用户的台词，不要提及自己是 AI 或语言模型。"

    private val MACRO_CHAR = Regex("\\{\\{\\s*char\\s*\\}\\}", RegexOption.IGNORE_CASE)
    private val MACRO_USER = Regex("\\{\\{\\s*user\\s*\\}\\}", RegexOption.IGNORE_CASE)
    private val MACRO_GETVAR = Regex("\\{\\{\\s*getvar::([\\s\\S]*?)\\s*\\}\\}")
    private val MACRO_GETGLOBALVAR = Regex("\\{\\{\\s*getglobalvar::([\\s\\S]*?)\\s*\\}\\}")
    private val START_MARK = Regex("<START>", RegexOption.IGNORE_CASE)
    private val ORIGINAL_MACRO = Regex("\\{\\{\\s*original\\s*\\}\\}", RegexOption.IGNORE_CASE)

    fun applyMacros(
        text: String,
        charName: String,
        userName: String,
        getvar: (String) -> String? = { null },
        getglobalvar: (String) -> String? = { null }
    ): String {
        if (text.isEmpty()) return text
        var out = text
            .replace(MACRO_CHAR, charName)
            .replace(MACRO_USER, userName)
        if (out.contains("{{")) {
            if (out.contains("getvar::")) {
                out = MACRO_GETVAR.replace(out) { m -> getvar(m.groupValues[1].trim()).orEmpty() }
            }
            if (out.contains("getglobalvar::")) {
                out = MACRO_GETGLOBALVAR.replace(out) { m -> getglobalvar(m.groupValues[1].trim()).orEmpty() }
            }
            out = out.replace("{{newline}}", "\n")
        }
        return out
    }

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var wide = 0
        var ascii = 0
        for (ch in text) {
            val c = ch.code
            when {
                c < 128 -> ascii++
                c in 0x2E80..0x9FFF || c in 0xAC00..0xD7AF || c in 0xF900..0xFAFF || c in 0xFF00..0xFFEF -> wide++
                else -> wide++
            }
        }
        return wide + (ascii + 3) / 4
    }

    fun matchEntries(character: Character, messages: List<ChatMessage>, scanDepth: Int): List<LoreEntry> {
        val haystack = messages.takeLast(scanDepth.coerceAtLeast(1))
            .map { it.content }
            .joinToString("\n")
            .lowercase()
        return character.book
            .filter { it.enabled && it.content.isNotBlank() }
            .filter { entry ->
                val primaryHit = entry.constant || entry.keys.any { key ->
                    key.isNotBlank() && haystack.contains(key.trim().lowercase())
                }
                if (!primaryHit) return@filter false
                if (entry.selective && entry.secondaryKeys.isNotEmpty()) {
                    entry.secondaryKeys.any { key -> key.isNotBlank() && haystack.contains(key.trim().lowercase()) }
                } else {
                    true
                }
            }
            .sortedWith(compareBy<LoreEntry> { it.order }.thenBy { it.id })
    }

    fun parseExamples(mesExample: String, charName: String, userName: String): List<PromptMessage> {
        if (mesExample.isBlank()) return emptyList()
        val text = applyMacros(mesExample, charName, userName)
        val aliasesChar = listOf(charName, "Char", "Assistant", "{{char}}").filter { it.isNotBlank() }
            .sortedByDescending { it.length }
        val aliasesUser = listOf(userName, "User", "{{user}}").filter { it.isNotBlank() }
            .sortedByDescending { it.length }
        val charPattern = Regex(
            "^\\s*(?:" + aliasesChar.joinToString("|") { Regex.escape(it) } + ")\\s*[:：]\\s*(.*)$",
            RegexOption.IGNORE_CASE
        )
        val userPattern = Regex(
            "^\\s*(?:" + aliasesUser.joinToString("|") { Regex.escape(it) } + ")\\s*[:：]\\s*(.*)$",
            RegexOption.IGNORE_CASE
        )
        val result = mutableListOf<PromptMessage>()
        val blocks = text.split(START_MARK).map { it.trim() }.filter { it.isNotEmpty() }
        for (block in blocks) {
            var currentRole: String? = null
            val buffer = StringBuilder()
            fun flush() {
                val content = buffer.toString().trim()
                if (content.isNotEmpty() && currentRole != null) {
                    result.add(PromptMessage(currentRole!!, content))
                }
                buffer.clear()
            }
            for (line in block.lines()) {
                val charMatch = charPattern.matchEntire(line)
                val userMatch = if (charMatch == null) userPattern.matchEntire(line) else null
                when {
                    charMatch != null -> {
                        flush()
                        currentRole = "assistant"
                        buffer.append(charMatch.groupValues[1])
                    }
                    userMatch != null -> {
                        flush()
                        currentRole = "user"
                        buffer.append(userMatch.groupValues[1])
                    }
                    currentRole != null -> {
                        if (buffer.isNotEmpty()) buffer.append('\n')
                        buffer.append(line)
                    }
                    else -> {
                        // Lines before any speaker tag are treated as narration from the character.
                        currentRole = "assistant"
                        buffer.append(line)
                    }
                }
            }
            flush()
        }
        return result
    }

    fun build(
        character: Character,
        chatMessages: List<ChatMessage>,
        settings: AppSettings,
        profile: ApiProfile,
        preset: ChatPreset? = null,
        vars: VariableScope = VariableScope.EMPTY
    ): PromptPayload {
        val charName = character.name.ifBlank { "角色" }
        val userName = settings.userName.ifBlank { "你" }
        val getvar: (String) -> String? = { name -> vars.resolveChat(name) }
        val getglobalvar: (String) -> String? = { name -> vars.resolveGlobal(name) }
        fun macro(s: String?): String = applyMacros(s.orEmpty(), charName, userName, getvar, getglobalvar).trim()
        val stData = StPreset.parse(preset?.stPresetJson)
        // Prompt-scoped regexes: preset scripts first, then character-scoped scripts (matches SillyTavern order).
        val allRegexScripts = (stData?.regexScripts.orEmpty() + character.regexScripts).distinctBy { it.id }
        fun promptRegex(text: String, source: RegexSource, depth: Int?): String =
            if (allRegexScripts.isEmpty()) text
            else RegexEngine.apply(text, allRegexScripts, source, RegexDestination.PROMPT, depth, charName, userName, getvar)

        val mainPrompt = macro(character.systemPrompt).ifBlank {
            macro(settings.systemPrompt)
        }.ifBlank { DEFAULT_ROLEPLAY_PROMPT }

        // World info entries, including ST-Prompt-Template decorators / [GENERATE:*] tags.
        val triggeredRaw = matchEntries(character, chatMessages, settings.loreScanDepth)
        val triggeredIds = triggeredRaw.map { it.id }.toHashSet()
        val alwaysActive = character.book.filter { e ->
            if (!e.enabled || e.id in triggeredIds) return@filter false
            val p = Decorators.parse(e.content, e.comment)
            if (!Decorators.isAlwaysActive(p) || Decorators.isDontActivate(p)) return@filter false
            // 仅用于渲染阶段 / 初始变量的条目不属于发送给模型的提示词
            val renderOnly = Decorators.renderPlacement(p) != null && Decorators.generatePlacement(p) == null
            !renderOnly && !Decorators.isInitialVariables(p)
        }
        val triggered = (triggeredRaw + alwaysActive).filter { !Decorators.isDontActivate(Decorators.parse(it.content, it.comment)) }
        fun entryText(e: LoreEntry): String {
            val p = Decorators.parse(e.content, e.comment)
            val wrapped = Decorators.wrapForTemplate(p)
            return macro(promptRegex(wrapped, RegexSource.WORLD_INFO, null))
        }
        val normalLore = mutableListOf<LoreEntry>()
        val generateBeforeLore = mutableListOf<LoreEntry>()
        val generateAfterLore = mutableListOf<LoreEntry>()
        triggered.forEach { e ->
            val p = Decorators.parse(e.content, e.comment)
            when (Decorators.generatePlacement(p)) {
                "before" -> generateBeforeLore.add(e)
                "after" -> generateAfterLore.add(e)
                else -> {
                    val renderOnly = Decorators.renderPlacement(p) != null
                    if (!renderOnly && !Decorators.isInitialVariables(p)) normalLore.add(e)
                }
            }
        }
        val genBeforeText = generateBeforeLore.joinToString("\n\n") { entryText(it) }.trim()
        val genAfterText = generateAfterLore.joinToString("\n\n") { entryText(it) }.trim()
        val beforeLore = normalLore.filter { it.position == 0 }
            .joinToString("\n\n") { entryText(it) }
            .trim()
        val afterLore = normalLore.filter { it.position == 1 }
            .joinToString("\n\n") { entryText(it) }
            .trim()
        val depthInjections = normalLore.filter { it.position >= 2 }
            .groupBy { it.depth.coerceIn(0, 999) }
            .toSortedMap()
            .map { (depth, entries) ->
                DepthInjection(depth, entries.joinToString("\n\n") { entryText(it) }.trim())
            }
            .filter { it.content.isNotBlank() }

        val charDesc = macro(character.description)
        val charPers = macro(character.personality)
        val charScenario = macro(character.scenario)
        val userPersona = macro(settings.userPersona)

        val userBlock = buildString {
            append("用户称呼：").append(userName)
            if (userPersona.isNotBlank()) append("\n用户设定：").append(userPersona)
        }

        val systemParts = mutableListOf<String>()
        val preMessages = mutableListOf<PromptMessage>()
        val postMessages = mutableListOf<PromptMessage>()
        val extraDepth = mutableListOf<DepthInjection>()
        var includeExamples = true
        var postHistory = macro(character.postHistoryInstructions)

        if (stData != null && preset != null) {
            // SillyTavern Chat Completion preset: walk prompt_order and expand markers in place.
            val byId = stData.prompts.associateBy { it.identifier }
            val preSystemParts = mutableListOf<String>()
            val postSystemParts = mutableListOf<String>()
            var historyReached = false
            var placedWorldBefore = false
            var placedWorldAfter = false
            var placedDesc = false
            var placedPers = false
            var placedScenario = false
            var placedPersona = false
            var placedExamples = false
            var placedMain = false
            var placedJailbreak = false

            fun addPart(part: String, post: Boolean) {
                val t = part.trim()
                if (t.isEmpty()) return
                if (post) postSystemParts.add(t) else preSystemParts.add(t)
            }
            fun wrapWi(text: String): String = stData.wiFormat.replace("{0}", text)

            for (slot in stData.order) {
                val p = byId[slot.identifier] ?: continue
                if (!StPreset.entryEnabled(slot.enabled, p)) continue
                val post = historyReached
                if (p.marker) {
                    when (p.identifier) {
                        "chatHistory" -> historyReached = true
                        "worldInfoBefore" -> {
                            placedWorldBefore = true
                            if (beforeLore.isNotBlank()) addPart(wrapWi(beforeLore), post)
                        }
                        "worldInfoAfter" -> {
                            placedWorldAfter = true
                            if (afterLore.isNotBlank()) addPart(wrapWi(afterLore), post)
                        }
                        "charDescription" -> {
                            placedDesc = true
                            if (charDesc.isNotBlank()) addPart(charDesc, post)
                        }
                        "charPersonality" -> {
                            placedPers = true
                            if (charPers.isNotBlank()) {
                                addPart(macro(stData.personalityFormat.replace("{{personality}}", charPers)), post)
                            }
                        }
                        "scenario" -> {
                            placedScenario = true
                            if (charScenario.isNotBlank()) {
                                addPart(macro(stData.scenarioFormat.replace("{{scenario}}", charScenario)), post)
                            }
                        }
                        "personaDescription" -> {
                            placedPersona = true
                            if (userPersona.isNotBlank()) addPart(userPersona, post)
                        }
                        "dialogueExamples" -> placedExamples = true
                    }
                    continue
                }

                var content = p.content
                when (p.identifier) {
                    "main" -> {
                        placedMain = true
                        val override = macro(character.systemPrompt)
                        if (override.isNotBlank()) content = override.replace(ORIGINAL_MACRO, content)
                    }
                    "jailbreak" -> {
                        placedJailbreak = true
                        val override = macro(character.postHistoryInstructions)
                        if (override.isNotBlank()) content = override.replace(ORIGINAL_MACRO, content)
                    }
                }
                content = macro(content)
                if (content.isBlank()) continue

                if (p.injectionPosition == 1 && p.role == "system") {
                    extraDepth.add(DepthInjection(p.injectionDepth.coerceIn(0, 999), content))
                    continue
                }
                if (p.role == "system") {
                    addPart(content, post)
                } else {
                    val m = PromptMessage(p.role, content)
                    if (post) postMessages.add(m) else preMessages.add(m)
                }
            }

            includeExamples = placedExamples

            // Presets normally contain every marker; fall back only for blocks the preset omitted.
            val fallback = mutableListOf<String>()
            if (!placedWorldBefore && beforeLore.isNotBlank()) fallback.add(wrapWi(beforeLore))
            if (!placedPersona && userBlock.isNotBlank()) fallback.add("[用户信息]\n$userBlock")
            val missingChar = buildString {
                if (!placedDesc && charDesc.isNotBlank()) append("角色描述：\n").append(charDesc).append("\n\n")
                if (!placedPers && charPers.isNotBlank()) append("性格特点：\n").append(charPers).append("\n\n")
                if (!placedScenario && charScenario.isNotBlank()) append("当前场景：\n").append(charScenario)
            }.trim()
            if (missingChar.isNotBlank()) fallback.add("[角色设定]\n$missingChar")
            if (!placedWorldAfter && afterLore.isNotBlank()) fallback.add("[补充设定]\n$afterLore")
            preSystemParts.addAll(fallback)

            val presetParts = mutableListOf<String>()
            val format = macro(preset.formatPrompt)
            if (format.isNotBlank()) presetParts.add(format)
            if (preset.choicesEnabled) presetParts.add(macro(PresetDefaults.choicesInstruction(preset)))
            preSystemParts.addAll(presetParts)

            val postSys = postSystemParts.joinToString("\n\n")
            val cardPost = macro(character.postHistoryInstructions)
            postHistory = if (!placedJailbreak && cardPost.isNotBlank()) {
                listOf(postSys, cardPost).filter { it.isNotBlank() }.joinToString("\n\n")
            } else {
                postSys
            }

            if (genBeforeText.isNotBlank()) systemParts.add(genBeforeText)
            if (!placedMain) systemParts.add(mainPrompt)
            systemParts.addAll(preSystemParts)
            if (genAfterText.isNotBlank()) systemParts.add(genAfterText)
        } else {
            if (genBeforeText.isNotBlank()) systemParts.add(genBeforeText)
            systemParts.add(mainPrompt)
            systemParts.add("[用户信息]\n$userBlock")
            if (beforeLore.isNotBlank()) systemParts.add("[相关世界设定]\n$beforeLore")

            val charBlock = buildString {
                append("角色名：").append(charName)
                if (charDesc.isNotBlank()) append("\n\n角色描述：\n").append(charDesc)
                if (charPers.isNotBlank()) append("\n\n性格特点：\n").append(charPers)
                if (charScenario.isNotBlank()) append("\n\n当前场景：\n").append(charScenario)
            }
            systemParts.add("[角色设定]\n$charBlock")
            if (afterLore.isNotBlank()) systemParts.add("[补充设定]\n$afterLore")

            if (preset != null) {
                val presetParts = mutableListOf<String>()
                val format = macro(preset.formatPrompt)
                if (format.isNotBlank()) presetParts.add(format)
                if (preset.choicesEnabled) presetParts.add(macro(PresetDefaults.choicesInstruction(preset)))
                if (presetParts.isNotEmpty()) {
                    systemParts.add("[输出格式预设：${preset.name}]\n" + presetParts.joinToString("\n\n"))
                }
            }
            if (genAfterText.isNotBlank()) systemParts.add(genAfterText)
        }

        val systemText = systemParts.filter { it.isNotBlank() }.joinToString("\n\n")
        val examples = parseExamples(macro(character.mesExample), charName, userName)

        val lastIndex = chatMessages.lastIndex
        val history = chatMessages.mapIndexedNotNull { index, msg ->
            if (msg.error != null) return@mapIndexedNotNull null
            val isAssistant = msg.role == "assistant"
            val source = if (isAssistant) RegexSource.AI_OUTPUT else RegexSource.USER_INPUT
            val regexed = promptRegex(msg.content, source, (lastIndex - index).coerceAtLeast(0))
            // 变量更新协议块（<UpdateVariable>/<VariableInsert> 等）不进历史提示词，避免模型模仿输出
            val content = macro(MvuEngine.stripBlocks(regexed))
            if (content.isBlank()) return@mapIndexedNotNull null
            PromptMessage(if (isAssistant) "assistant" else "user", content)
        }.toMutableList()

        val allDepthInjections = if (extraDepth.isEmpty()) depthInjections else {
            (depthInjections + extraDepth)
                .groupBy { it.depth }
                .toSortedMap()
                .map { (depth, items) ->
                    DepthInjection(depth, items.joinToString("\n\n") { it.content }.trim())
                }
                .filter { it.content.isNotBlank() }
        }

        val reserve = profile.maxTokens.coerceAtLeast(128)
        val budget = (profile.contextWindow - reserve - 128).coerceAtLeast(512)
        var used = estimateTokens(systemText) + 8 +
            allDepthInjections.sumOf { estimateTokens(it.content) + 6 } +
            (if (postHistory.isNotBlank()) estimateTokens(postHistory) + 4 else 0)

        fun cost(msg: PromptMessage): Int = estimateTokens(msg.content) + 4

        val fixedMessages = mutableListOf<PromptMessage>()
        fixedMessages.addAll(preMessages)
        used += preMessages.sumOf { cost(it) }

        val exampleCost = examples.sumOf { cost(it) }
        val lastHistoryCost = history.lastOrNull()?.let { cost(it) } ?: 0
        val chosenExamples = if (includeExamples && examples.isNotEmpty() && used + exampleCost + lastHistoryCost <= budget) {
            examples
        } else {
            emptyList()
        }
        used += chosenExamples.sumOf { cost(it) }
        fixedMessages.addAll(chosenExamples)

        var historyCost = history.sumOf { cost(it) }
        while (history.size > 1 && used + historyCost > budget) {
            val removed = history.removeAt(0)
            historyCost -= cost(removed)
        }

        val messages = mutableListOf<PromptMessage>()
        messages.addAll(fixedMessages)
        messages.addAll(history)
        if (stData != null) messages.addAll(postMessages)

        return PromptPayload(
            system = systemText,
            messages = messages,
            depthInjections = allDepthInjections,
            postHistoryInstructions = postHistory
        )
    }

    /**
     * Builds a lightweight request that asks the model for three fresh next-action options only.
     * The story context and the current reply body are included so the new options fit the scene, while
     * the existing options are listed and explicitly excluded to avoid duplicates.
     */
    fun buildChoiceRegeneration(
        character: Character,
        historyBeforeReply: List<ChatMessage>,
        replyBody: String,
        oldChoices: List<ChoiceOption>,
        settings: AppSettings,
        preset: ChatPreset? = null,
        vars: VariableScope = VariableScope.EMPTY
    ): PromptPayload {
        val charName = character.name.ifBlank { "角色" }
        val userName = settings.userName.ifBlank { "你" }
        val getvar: (String) -> String? = { name -> vars.resolveChat(name) }
        val getglobalvar: (String) -> String? = { name -> vars.resolveGlobal(name) }
        fun macro(s: String?): String = applyMacros(s.orEmpty(), charName, userName, getvar, getglobalvar).trim()

        val presetGuidance = buildString {
            if (preset != null) {
                val format = macro(preset.formatPrompt)
                if (format.isNotBlank()) append(format).append("\n\n")
                if (preset.choicesEnabled) append(macro(PresetDefaults.choicesInstruction(preset))).append("\n\n")
                val st = StPreset.parse(preset.stPresetJson)
                if (st != null) {
                    val byId = st.prompts.associateBy { it.identifier }
                    val optionKeyword = Regex(
                        "选项|选择|接下来|下一步|行动|结尾|option|choice",
                        RegexOption.IGNORE_CASE
                    )
                    val formatKeyword = Regex(
                        "回复|输出|格式|排版|结构|Markdown|列表|字数|视角|语气|要求|规则|format",
                        RegexOption.IGNORE_CASE
                    )
                    val enabled = st.order.mapNotNull { slot ->
                        val p = byId[slot.identifier] ?: return@mapNotNull null
                        if (p.marker || !StPreset.entryEnabled(slot.enabled, p)) null else p
                    }.filter { it.content.isNotBlank() }
                    val optionEntries = enabled.filter { optionKeyword.containsMatchIn(it.content) }
                    val formatEntries = enabled.filter {
                        it.identifier != "main" && it.identifier != "jailbreak" && formatKeyword.containsMatchIn(it.content)
                    }
                    val fallbackEntries = if (optionEntries.isEmpty() && formatEntries.isEmpty()) {
                        enabled.filter { it.identifier != "main" && it.identifier != "jailbreak" }.ifEmpty { enabled }
                    } else emptyList()
                    val picked = (optionEntries + formatEntries + fallbackEntries).distinctBy { it.identifier }
                    var budget = 4000
                    for (p in picked) {
                        if (budget <= 0) break
                        val content = macro(p.content)
                        if (content.isBlank()) continue
                        val piece = if (content.length > budget) content.take(budget) + "…" else content
                        append("[").append(p.name.ifBlank { p.identifier }).append("]\n")
                            .append(piece).append("\n\n")
                        budget -= piece.length
                    }
                }
            }
        }.trim()

        val presetSection = if (presetGuidance.isNotBlank()) {
            """

            【当前预设的要求（重要）】
            以下规则来自当前对话预设。它们用于约束这次生成的选项的格式、句式、字数、视角、语气与内容限制：
            ---
            $presetGuidance
            ---
            注意：本次只生成选项，不要输出预设中关于回复正文结构（例如“场景 / 对白 / 进展”或小说正文分段）的完整模板；但选项本身必须遵守预设里关于选项格式、选项内容、选项数量、字数、语气与风格的全部要求。预设要求优先于下面的通用说明。
            """.trimIndent()
        } else ""

        val system = """
            你是一个互动剧情选项设计师。你的唯一任务是根据对话、角色最新回复和当前预设要求，为用户重新设计 3 个“下一步可以做什么”的选项。
            输出要求（必须严格遵守）：
            - 不要输出思考过程、分析或解释；直接给出最终答案。
            - 只输出 3 行选项，不要标题、不要解释、不要代码块、不要额外前后缀。
            - 选项标签使用 A. / B. / C.，每个选项占一行。
            - 除非预设另有规定，每个选项 15–30 个字，从用户视角写一个具体可执行的行动、回应或提问。
            - 三个选项方向要明显不同（例如：直接行动 / 试探提问 / 出人意料的转折或温和回应），并且不要与当前选项重复或只换同义词。
            - 选项要贴合角色设定与当前场景，不要替用户执行，也不要跳出角色。
            - 如果预设或当前选项规定了选项的格式、句式、字数、视角、语气或内容禁忌，必须严格按预设来。
        """.trimIndent() + presetSection

        val recent = historyBeforeReply
            .filter { it.error == null && it.content.isNotBlank() }
            .takeLast(4)
            .map { msg ->
                val cleaned = macro(MvuEngine.stripBlocks(msg.content)).let { text ->
                    if (text.length > 700) "…" + text.takeLast(700) else text
                }
                PromptMessage(if (msg.role == "assistant") "assistant" else "user", cleaned)
            }
            .filter { it.content.isNotBlank() }

        val cleanBody = macro(MvuEngine.stripBlocks(replyBody)).let { text ->
            if (text.length > 2000) "…" + text.takeLast(2000) else text
        }
        val oldLines = oldChoices.mapIndexed { index, c ->
            val label = c.label.ifBlank { ('A' + index).toString() }
            "$label. ${c.text}"
        }.joinToString("\n")

        val request = buildString {
            append("【角色最新回复】\n")
            append(cleanBody.ifBlank { "（无正文）" })
            append("\n\n【当前选项（内容必须避开，不要重复或只换近义词；格式、句式、长度与风格应与预设要求保持一致）】\n")
            append(oldLines)
            append("\n\n【任务】\n请为${charName}的最新回复重新设计 3 个与当前选项明显不同的下一步行动选项。")
            append("只输出三行：\nA. …\nB. …\nC. …")
        }

        return PromptPayload(
            system = system,
            messages = recent + PromptMessage("user", request)
        )
    }

    /** Collects `[InitialVariables]` / `@@initial_variables` JSON objects from the card's world info. */
    fun initialVariablesJson(character: Character): String? {
        var merged: JSONObject? = null
        character.book.forEach { e ->
            if (!e.enabled) return@forEach
            val p = Decorators.parse(e.content, e.comment)
            if (!Decorators.isInitialVariables(p) || Decorators.isDontActivate(p)) return@forEach
            val obj = try {
                JSONObject(p.body.trim())
            } catch (_: Exception) {
                null
            }
            if (obj != null) {
                merged = merged?.let { VariableStore.merge(it, obj) } ?: obj
            }
        }
        return merged?.toString()
    }
}