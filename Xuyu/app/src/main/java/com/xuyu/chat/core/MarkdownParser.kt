package com.xuyu.chat.core

data class MdListItem(
    val marker: String,
    val text: String,
    val level: Int = 0,
    val ordered: Boolean = false
)

sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class ListBlock(val items: List<MdListItem>) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

/** Pure-Kotlin Markdown block parser used by the chat renderer (kept Android-free so it can be unit tested). */
object MarkdownParser {
    private val headingRegex = Regex("""^(#{1,6})\s+(.+?)\s*#*\s*$""")
    private val bulletRegex = Regex("""^([ \t]*)([-*+•])\s+(.*)$""")
    private val orderedRegex = Regex("""^([ \t]*)(\d{1,2})[.、)]\s+(.*)$""")
    private val hrRegex = Regex("""^([-*_])\1{2,}$""")
    private val tableSeparatorCell = Regex("""^:?-{1,}:?$""")
    private val brRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

    private fun isDivider(trimmed: String): Boolean {
        val compact = trimmed.replace(" ", "")
        return compact.length >= 3 && hrRegex.matches(compact)
    }

    private fun fenceOf(trimmed: String): String? = when {
        trimmed.startsWith("```") -> "```"
        trimmed.startsWith("~~~") -> "~~~"
        else -> null
    }

    private fun splitTableRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.drop(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        return s.replace("\\|", "\u0001").split('|').map { it.replace("\u0001", "|").trim() }
    }

    private fun isTableSeparator(line: String): Boolean {
        val t = line.trim()
        if (!t.contains('-') || !t.contains('|')) return false
        val cells = splitTableRow(t)
        return cells.isNotEmpty() && cells.all { tableSeparatorCell.matches(it.trim()) }
    }

    private fun cleanCell(raw: String): String = raw.trim().replace(brRegex, "\n").trim()

    private fun listItemOf(raw: String): MdListItem? {
        val indent = raw.takeWhile { it == ' ' || it == '\t' }.fold(0) { acc, ch -> acc + if (ch == '\t') 2 else 1 }
        val level = (indent / 2).coerceIn(0, 4)
        val ordered = orderedRegex.matchEntire(raw)
        if (ordered != null) {
            return MdListItem(
                marker = "${ordered.groupValues[2]}.",
                text = ordered.groupValues[3].trim(),
                level = level,
                ordered = true
            )
        }
        val bullet = bulletRegex.matchEntire(raw) ?: return null
        var text = bullet.groupValues[3].trim()
        val marker = when {
            text.startsWith("[ ] ") -> { text = text.drop(4).trim(); "☐" }
            text.startsWith("[x] ", ignoreCase = true) -> { text = text.drop(4).trim(); "☑" }
            level == 0 -> "•"
            level == 1 -> "◦"
            else -> "▪"
        }
        return MdListItem(marker = marker, text = text, level = level, ordered = false)
    }

    private fun startsBlock(lines: List<String>, index: Int): Boolean {
        val raw = lines[index]
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        if (fenceOf(trimmed) != null) return true
        if (headingRegex.matches(trimmed)) return true
        if (isDivider(trimmed)) return true
        if (trimmed.startsWith(">")) return true
        if (listItemOf(raw) != null) return true
        if (trimmed.contains('|') && index + 1 < lines.size && isTableSeparator(lines[index + 1])) return true
        return false
    }

    fun parse(source: String): List<MdBlock> {
        if (source.isEmpty()) return emptyList()
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MdBlock>()
        val para = mutableListOf<String>()
        fun flush() {
            if (para.isNotEmpty()) {
                val text = para.joinToString("\n").trim()
                if (text.isNotEmpty()) blocks.add(MdBlock.Paragraph(text))
                para.clear()
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            val fence = fenceOf(trimmed)
            if (fence != null) {
                flush()
                val lang = trimmed.removePrefix(fence).trim().substringBefore(' ')
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    code.add(lines[i])
                    i++
                }
                blocks.add(MdBlock.Code(lang, code.joinToString("\n").trimEnd()))
                if (i < lines.size) i++
                continue
            }

            if (trimmed.isEmpty()) {
                flush(); i++; continue
            }

            if (isDivider(trimmed)) {
                flush(); blocks.add(MdBlock.Divider); i++; continue
            }

            val heading = headingRegex.matchEntire(trimmed)
            if (heading != null) {
                flush()
                blocks.add(MdBlock.Heading(heading.groupValues[1].length.coerceIn(1, 6), heading.groupValues[2].trim()))
                i++
                continue
            }

            if (trimmed.startsWith(">")) {
                flush()
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    var q = lines[i].trim().removePrefix(">")
                    if (q.startsWith(" ")) q = q.drop(1)
                    quote.add(q)
                    i++
                }
                val text = quote.joinToString("\n").trim()
                if (text.isNotEmpty()) blocks.add(MdBlock.Quote(text))
                continue
            }

            if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
                flush()
                val header = splitTableRow(trimmed).map { cleanCell(it) }
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size) {
                    val rowText = lines[i].trim()
                    if (rowText.isEmpty() || !rowText.contains('|')) break
                    val cells = splitTableRow(rowText).map { cleanCell(it) }
                    rows.add(List(header.size) { idx -> cells.getOrElse(idx) { "" } })
                    i++
                }
                if (header.any { it.isNotEmpty() }) blocks.add(MdBlock.Table(header, rows))
                continue
            }

            val firstItem = listItemOf(line)
            if (firstItem != null) {
                flush()
                val items = mutableListOf(firstItem)
                i++
                while (i < lines.size) {
                    if (lines[i].isBlank()) {
                        var j = i + 1
                        while (j < lines.size && lines[j].isBlank()) j++
                        if (j < lines.size && listItemOf(lines[j]) != null) {
                            i = j
                            continue
                        }
                        break
                    }
                    val next = listItemOf(lines[i]) ?: break
                    items.add(next)
                    i++
                }
                blocks.add(MdBlock.ListBlock(items))
                continue
            }

            // Paragraph: collect until blank line or another block starts.
            para.add(line)
            i++
            while (i < lines.size && !startsBlock(lines, i)) {
                para.add(lines[i])
                i++
            }
        }
        flush()
        return blocks
    }
}