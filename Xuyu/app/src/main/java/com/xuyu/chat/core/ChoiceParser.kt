package com.xuyu.chat.core

data class ChoiceOption(val label: String, val text: String)

data class ParsedMessage(
    val body: String,
    val choices: List<ChoiceOption>,
    /** Optional content that followed the option block in the model output (e.g. status bar / closing note). */
    val tail: String = "",
    /** Character offsets of the choice lines inside the normalized content, or -1 when there is no block. */
    val choicesStart: Int = -1,
    val choicesEnd: Int = -1
)

/**
 * Splits an assistant message into its visible body and an optional "next action" choice block.
 *
 * Understood shapes (a contiguous block of 2–8 choice lines, optionally preceded by a divider and a heading):
 *   ---
 *   **接下来，你想怎么做？**
 *   A. 选项一
 *   B. 选项二
 *   C. 选项三
 *
 * The block does NOT have to be the very last thing in the message: if the model appends content after the
 * options (a status bar, an HTML panel, a closing note …), the options are still parsed as cards and the
 * trailing content is returned separately as [ParsedMessage.tail].
 *
 * Or the same list without a heading when the items carry explicit A–E labels, or a bullet list directly under
 * a heading that mentions 选项 / 选择 / 接下来 / 下一步 … Ordinary bullet lists in the body are never treated as choices.
 */
object ChoiceParser {
    private val labeledRegex = Regex(
        """^(?:[-*+•]\s*)?(?:\*\*|__)?\s*([A-Ea-e]|[1-5])\s*(?:\*\*|__)?\s*[.、．:：)）]\s*(?:\*\*|__)?\s*(.+?)\s*$"""
    )
    private val letterLabelRegex = Regex("^[A-Ea-e]$")
    private val bulletRegex = Regex("""^[-*+•]\s+(.+)$""")
    private val dividerRegex = Regex("""^([-*_])\1{2,}$""")
    private val headingKeyword = Regex("选项|选择|接下来|怎么做|如何回应|如何行动|下一步|行动|你要|你的回应|你的决定|你的选择|可选|回复方向")
    private val trailingColon = Regex("""[：:]\s*$""")

    private data class LineChoice(val label: String, val text: String)

    private fun isDivider(line: String): Boolean {
        val t = line.trim()
        return t.length >= 3 && dividerRegex.matches(t.replace(" ", ""))
    }

    private fun isOptionsHeading(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty() || isDivider(t)) return false
        var plain = t.removePrefix(">").trim()
        plain = plain.trimStart('#').trim()
        plain = plain.trim('*', '_', '`', ' ').trim()
        if (plain.isEmpty() || !headingKeyword.containsMatchIn(plain)) return false
        val looksLikeHeading = t.startsWith("#") || t.startsWith(">") || t.startsWith("**") || t.startsWith("__") ||
            trailingColon.containsMatchIn(t) || plain.length <= 24
        return looksLikeHeading
    }

    private fun cleanOptionText(raw: String): String {
        var t = raw.trim()
        if (t.startsWith("**") || t.startsWith("__")) t = t.drop(2)
        if (t.endsWith("**") || t.endsWith("__")) t = t.dropLast(2)
        return t.trim()
    }

    private fun normalizeLabel(label: String): String {
        val t = label.trim()
        return if (t.length == 1 && t[0].isLetter()) t.uppercase() else t
    }

    private fun matchChoiceLine(line: String): LineChoice? {
        val t = line.trim()
        if (t.isEmpty()) return null
        val labeled = labeledRegex.matchEntire(t)
        if (labeled != null) {
            val text = cleanOptionText(labeled.groupValues[2])
            if (text.isBlank()) return null
            return LineChoice(normalizeLabel(labeled.groupValues[1]), text)
        }
        val bullet = bulletRegex.matchEntire(t)
        if (bullet != null) {
            val text = cleanOptionText(bullet.groupValues[1])
            if (text.isBlank()) return null
            return LineChoice("", text)
        }
        return null
    }

    /** Marks lines inside fenced code blocks so lists in code samples are never mistaken for choices. */
    private fun fenceFlags(lines: List<String>): BooleanArray {
        val flags = BooleanArray(lines.size)
        var inFence = false
        for (i in lines.indices) {
            val t = lines[i].trim()
            if (t.startsWith("```") || t.startsWith("~~~")) inFence = !inFence
            flags[i] = inFence
        }
        return flags
    }

    fun parse(content: String): ParsedMessage {
        val original = content.trimEnd()
        if (original.isBlank()) return ParsedMessage(original, emptyList())
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        val inFence = fenceFlags(lines)

        // Find contiguous runs of choice-like lines (from top to bottom, skipping fenced code).
        val runs = mutableListOf<IntRange>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].isBlank() || inFence[i] || matchChoiceLine(lines[i]) == null) {
                i++
                continue
            }
            var j = i
            while (j + 1 < lines.size && !lines[j + 1].isBlank() && !inFence[j + 1] && matchChoiceLine(lines[j + 1]) != null) {
                j++
            }
            runs.add(i..j)
            i = j + 1
        }

        // Try from the last run upward; the first one that forms a valid option block wins.
        for (run in runs.asReversed()) {
            val choices = mutableListOf<ChoiceOption>()
            var anyLabeled = false
            var hasLetterLabel = false
            for (idx in run) {
                val c = matchChoiceLine(lines[idx]) ?: continue
                if (c.label.isNotBlank()) {
                    anyLabeled = true
                    if (letterLabelRegex.matches(c.label)) hasLetterLabel = true
                }
                choices.add(ChoiceOption(c.label, c.text))
            }
            if (choices.size < 2 || choices.size > 8) continue

            var top = run.first
            var bottom = run.last

            var h = top - 1
            while (h >= 0 && lines[h].isBlank()) h--
            val headingFound = h >= 0 && isOptionsHeading(lines[h])

            // "atEnd" = nothing but blank lines after the choice run.
            var after = bottom + 1
            while (after < lines.size && lines[after].isBlank()) after++
            val atEnd = after >= lines.size

            // Explicit labels are self-identifying; bullet-only lists need a heading above them.
            if (!anyLabeled && !headingFound) continue
            // 中途出现的纯数字编号列表（下行还有正文）必须带有“选项/下一步”类标题，避免把正文步骤误当成选项
            if (!headingFound && !atEnd && !hasLetterLabel) continue

            var start = if (headingFound) h else top
            var k = start - 1
            while (k >= 0 && lines[k].isBlank()) k--
            if (k >= 0 && isDivider(lines[k])) start = k

            val body = lines.subList(0, start.coerceAtLeast(0)).joinToString("\n").trimEnd()
            if (body.isBlank()) continue

            val tail = lines.subList(bottom + 1, lines.size).joinToString("\n").trim()
            val resolved = choices.mapIndexed { index, c ->
                c.copy(label = c.label.ifBlank { ('A' + index).toString() })
            }
            val lineStarts = IntArray(lines.size)
            var offset = 0
            for (idx in lines.indices) {
                lineStarts[idx] = offset
                offset += lines[idx].length + 1
            }
            val blockStart = lineStarts[run.first]
            val blockEnd = lineStarts[run.last] + lines[run.last].length
            return ParsedMessage(
                body = body,
                choices = resolved,
                tail = tail,
                choicesStart = blockStart,
                choicesEnd = blockEnd
            )
        }

        return ParsedMessage(original, emptyList())
    }

    /**
     * Replaces only the option lines of an already-parsed message, preserving the body, the original heading/divider
     * and any trailing content (HTML status bar, closing note …). Returns null when the message has no option block.
     */
    fun replaceChoices(content: String, newChoices: List<ChoiceOption>): String? {
        if (newChoices.isEmpty()) return null
        val parsed = parse(content)
        if (parsed.choices.isEmpty() || parsed.choicesStart < 0 || parsed.choicesEnd < parsed.choicesStart) return null
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val labels = listOf("A", "B", "C", "D", "E", "F", "G", "H")
        val block = newChoices.take(8).mapIndexed { index, choice ->
            val text = choice.text.replace(Regex("\\s+"), " ").trim()
            val label = if (choice.label.isNotBlank() && choice.label.length == 1) choice.label.uppercase() else labels[index]
            "$label. $text"
        }.joinToString("\n")
        val safeStart = parsed.choicesStart.coerceIn(0, normalized.length)
        val safeEnd = parsed.choicesEnd.coerceIn(safeStart, normalized.length)
        return normalized.substring(0, safeStart) + block + normalized.substring(safeEnd)
    }

    /**
     * Parses a model response that is expected to contain only options (used by "换一批").
     * Tolerates reasoning tags, headings, bullet lists, quotes, code fences, inline labels and a JSON array of strings.
     */
    fun parseOptions(text: String): List<ChoiceOption> {
        var normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        // Some reasoning models leak their thought block into the content field.
        normalized = normalized.replace(Regex("(?is)<(think|reasoning|analysis|thought)>[\\s\\S]*?</\\1>"), "").trim()
        if (normalized.isBlank()) return emptyList()

        // JSON array fallback: ["选项一", "选项二", "选项三"] (also inside {"options": [...]})
        if (normalized.contains('[') && normalized.contains('"')) {
            for (arr in Regex("\\[([\\s\\S]*?)]").findAll(normalized)) {
                val quoted = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(arr.groupValues[1])
                    .map { it.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\").trim() }
                    .filter { it.isNotBlank() && it.length <= 160 }
                    .take(8)
                    .toList()
                if (quoted.size in 2..8) {
                    return quoted.mapIndexed { i, t -> ChoiceOption(('A' + i).toString(), t.replace(Regex("\\s+"), " ")) }
                }
            }
        }

        val lines = normalized.split('\n')
            .map { it.trim().trimStart('>').trim() }
            .filterNot { it.startsWith("```") || it.startsWith("~~~") }

        // 1) One option per line (the normal path): collect contiguous option runs and take the last valid one.
        // This also handles a model that echoes the preset's full reply format (with other lists in the body)
        // before finally appending the A/B/C option lines at the end.
        val runs = mutableListOf<MutableList<LineChoice>>()
        var currentRun = mutableListOf<LineChoice>()
        for (line in lines) {
            val c = matchChoiceLine(line)
            if (c != null) {
                currentRun.add(c)
            } else if (line.isBlank()) {
                // Keep the current run open across blank lines between options.
            } else {
                if (currentRun.isNotEmpty()) {
                    runs.add(currentRun)
                    currentRun = mutableListOf()
                }
            }
        }
        if (currentRun.isNotEmpty()) runs.add(currentRun)
        val validRuns = runs.filter { it.size in 2..8 }
        if (validRuns.isNotEmpty()) {
            val letterRuns = validRuns.filter { run -> run.count { letterLabelRegex.matches(it.label) } >= 2 }
            return finalizeOptions(letterRuns.lastOrNull() ?: validRuns.last())
        }

        // 2) Options squeezed onto one line: "A. 选项一；B. 选项二；C. 选项三"
        val inlineLabel = Regex("((?:^|[\\s；;，,/|])[A-Ea-e]\\s*[.、．:：)）]\\s*)")
        val found = inlineLabel.findAll(normalized).toList()
        if (found.size in 2..8) {
            val inline = found.mapIndexed { i, m ->
                val end = if (i + 1 < found.size) found[i + 1].range.first else normalized.length
                normalized.substring(m.range.first, end.coerceAtMost(normalized.length))
                    .trim()
                    .trimStart('；', ';', '，', ',', '/', '|', ' ')
                    .trimEnd('；', ';', '，', ',', '/', '|', ' ')
            }.mapNotNull { piece ->
                val first = piece.lineSequence().firstOrNull()?.trim().orEmpty()
                if (first.isEmpty()) null else matchChoiceLine(first)?.let { c ->
                    LineChoice(c.label, c.text.trimEnd('；', ';', '，', ',', '/', '|', ' '))
                }
            }
            if (inline.size in 2..8) return finalizeOptions(inline)
        }

        // 3) Last resort: bare lines with no labels/bullets — skip obvious headings/explanation lines.
        val bare = lines.map { it.trim().trim('*', '_', '`', ' ') }
            .filter { it.isNotEmpty() }
            .filterNot { isDivider(it) || isOptionsHeading(it) || it.endsWith("：") || it.endsWith(":") }
            .filterNot {
                it.contains("如下") || it.contains("以下") || it.contains("这是") || it.contains("新选项") ||
                    (it.contains("选项") && it.length <= 24 && !it.contains("，"))
            }
            .take(8)
        if (bare.size in 2..8) {
            return bare.mapIndexed { i, t -> ChoiceOption(('A' + i).toString(), cleanOptionText(t).replace(Regex("\\s+"), " ")) }
                .filter { it.text.isNotBlank() }
        }
        return emptyList()
    }

    private fun finalizeOptions(items: List<LineChoice>): List<ChoiceOption> =
        items.mapIndexedNotNull { index, c ->
            val text = c.text.replace(Regex("\\s+"), " ").trim()
            if (text.isBlank()) null else ChoiceOption(('A' + index).toString(), text)
        }

}