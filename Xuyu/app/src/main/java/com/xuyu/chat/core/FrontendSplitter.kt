package com.xuyu.chat.core

/** A piece of a rendered reply: plain Markdown, or an interactive HTML/CSS/JS frontend produced by card plugins. */
sealed interface RichSegment {
    data class Markdown(val text: String) : RichSegment
    data class Html(val html: String) : RichSegment
}

/**
 * Splits a message (already processed by display regexes) into Markdown and HTML parts.
 *
 * HTML parts are either:
 *  - fenced code blocks (```html / ```xml / ```svg, or any fence that contains a full HTML document), or
 *  - raw block-level HTML written straight into the message (the usual output of "美化" display regexes).
 */
object FrontendSplitter {
    private val FENCE_OPEN = Regex("^\\s{0,3}(`{3,}|~{3,})\\s*([^`\\s]*)\\s*$")
    private val FENCE_CLOSE = Regex("^\\s{0,3}(`{3,}|~{3,})\\s*$")
    private val HTML_FENCE_LANGS = setOf("html", "htm", "xml", "svg", "xhtml", "html5")
    private val BLOCK_TAGS = setOf(
        "html", "head", "body", "style", "script", "div", "section", "article", "main", "header", "footer",
        "nav", "aside", "details", "summary", "table", "svg", "canvas", "form", "center", "template", "dialog",
        "video", "audio", "marquee", "figure", "fieldset"
    )
    private val VOID_TAGS = setOf("link", "meta", "base", "br", "hr", "img", "input", "col", "source", "track", "wbr")
    private val RAW_TEXT_TAGS = setOf("style", "script")
    private val BLOCK_START = Regex("^\\s*<([a-zA-Z][a-zA-Z0-9:-]*)(?=[\\s/>])")
    private val DOCTYPE_START = Regex("^\\s*(<!doctype\\s+html|<!--)", RegexOption.IGNORE_CASE)

    fun looksLikeHtmlDocument(code: String): Boolean {
        val lower = code.lowercase()
        return lower.contains("<html") || lower.contains("<head") || lower.contains("<body") || lower.contains("<!doctype html")
    }

    private val FRAGMENT_BLOCK_TAG = Regex(
        "(?i)<(div|section|article|main|header|footer|nav|aside|details|summary|table|svg|canvas|style|script|form|center|dialog|figure|fieldset|marquee|html|head|body)[\\s>/]"
    )

    /** Whether a fenced code block should be rendered as a live frontend. */
    fun isRenderableFence(lang: String, code: String): Boolean {
        val trimmed = code.trim()
        if (trimmed.isEmpty() || !trimmed.contains("<") || !trimmed.contains(">")) return false
        if (looksLikeHtmlDocument(code)) return true
        if (lang.lowercase() in HTML_FENCE_LANGS && trimmed.startsWith("<")) return true
        // 未标注语言（或标注错误）的围栏里若是完整的 HTML 片段，同样交给前端沙箱渲染
        return trimmed.startsWith("<") && FRAGMENT_BLOCK_TAG.containsMatchIn(trimmed)
    }

    private data class Fence(val marker: String, val lang: String)

    private fun fenceOpen(line: String): Fence? {
        val m = FENCE_OPEN.matchEntire(line) ?: return null
        return Fence(m.groupValues[1], m.groupValues[2])
    }

    private fun fenceClose(line: String, open: Fence): Boolean {
        val m = FENCE_CLOSE.matchEntire(line) ?: return false
        val marker = m.groupValues[1]
        return marker[0] == open.marker[0] && marker.length >= open.marker.length
    }

    private fun blockTagOf(line: String): String? {
        if (DOCTYPE_START.containsMatchIn(line)) return "!doctype"
        val m = BLOCK_START.find(line) ?: return null
        val tag = m.groupValues[1].lowercase()
        return if (tag in BLOCK_TAGS || tag in VOID_TAGS) tag else null
    }

    fun split(source: String): List<RichSegment> {
        if (source.isBlank()) return emptyList()
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = mutableListOf<RichSegment>()
        val md = StringBuilder()

        fun flushMarkdown() {
            val text = md.toString().trim('\n')
            if (text.isNotBlank()) out.add(RichSegment.Markdown(text))
            md.setLength(0)
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val fence = fenceOpen(line)
            if (fence != null) {
                var j = i + 1
                val body = mutableListOf<String>()
                while (j < lines.size && !fenceClose(lines[j], fence)) {
                    body.add(lines[j])
                    j++
                }
                val closed = j < lines.size
                val code = body.joinToString("\n")
                if (closed && isRenderableFence(fence.lang, code)) {
                    flushMarkdown()
                    out.add(RichSegment.Html(code.trim()))
                    i = j + 1
                    continue
                }
                // Not a frontend block: keep the fenced code as Markdown for the normal renderer.
                for (k in i..minOf(j, lines.size - 1)) md.append(lines[k]).append('\n')
                i = j + 1
                continue
            }

            val tag = blockTagOf(line)
            if (tag != null) {
                val consumed = consumeHtmlRun(lines, i)
                if (consumed != null) {
                    flushMarkdown()
                    out.add(RichSegment.Html(consumed.first.trim()))
                    i = consumed.second
                    continue
                }
            }

            md.append(line).append('\n')
            i++
        }
        flushMarkdown()

        // Coalesce adjacent Markdown pieces (e.g. a normal code fence between prose lines).
        val merged = mutableListOf<RichSegment>()
        for (seg in out) {
            val last = merged.lastOrNull()
            if (seg is RichSegment.Markdown && last is RichSegment.Markdown) {
                merged[merged.size - 1] = RichSegment.Markdown(last.text + "\n\n" + seg.text)
            } else {
                merged.add(seg)
            }
        }
        return merged.ifEmpty { listOf(RichSegment.Markdown(source)) }
    }

    /** Consumes one or more adjacent raw HTML blocks starting at [start]; returns (html, nextIndex) or null when unbalanced. */
    private fun consumeHtmlRun(lines: List<String>, start: Int): Pair<String, Int>? {
        val html = StringBuilder()
        var pos = start
        var blocks = 0
        while (pos < lines.size) {
            val end = consumeHtmlBlock(lines, pos) ?: return if (blocks > 0) html.toString() to pos else null
            for (k in pos until end) html.append(lines[k]).append('\n')
            blocks++
            pos = end
            var k = pos
            while (k < lines.size && lines[k].isBlank()) k++
            if (k < lines.size && blockTagOf(lines[k]) != null) {
                pos = k
            } else {
                break
            }
        }
        return html.toString() to pos
    }

    /** Returns the exclusive end line index of the raw HTML block starting at [start], or null if it is not balanced. */
    private fun consumeHtmlBlock(lines: List<String>, start: Int): Int? {
        val first = lines[start]
        val tag = blockTagOf(first) ?: return null

        if (tag == "!doctype") {
            // Comment block or doctype: a comment runs until "-->".
            if (first.trimStart().startsWith("<!--")) {
                var j = start
                while (j < lines.size) {
                    if (lines[j].contains("-->")) return j + 1
                    j++
                }
                return null
            }
            return start + 1
        }
        if (tag in VOID_TAGS) return start + 1

        if (tag in RAW_TEXT_TAGS) {
            val openRe = Regex("<$tag(?=[\\s>])", RegexOption.IGNORE_CASE)
            val closeRe = Regex("</$tag\\s*>", RegexOption.IGNORE_CASE)
            var depth = 0
            var j = start
            while (j < lines.size) {
                val l = lines[j]
                depth += openRe.findAll(l).count()
                depth -= closeRe.findAll(l).count()
                if (depth <= 0) return j + 1
                j++
            }
            return null
        }

        // Generic container tags: first line must show the root tag as a real open tag (not a closing tag).
        if (Regex("^\\s*</").containsMatchIn(first)) return null
        val openRe = Regex("<$tag(?=[\\s/>])", RegexOption.IGNORE_CASE)
        val closeRe = Regex("</$tag\\s*>", RegexOption.IGNORE_CASE)
        var depth = 0
        var j = start
        while (j < lines.size) {
            val l = lines[j]
            val opens = openRe.findAll(l).count { m ->
                // Ignore self-closing occurrences `<tag ... />`.
                val after = l.substring(m.range.last + 1)
                val gt = after.indexOf('>')
                !(gt > 0 && after.substring(0, gt).trimEnd().endsWith("/"))
            }
            depth += opens
            depth -= closeRe.findAll(l).count()
            if (depth <= 0) return j + 1
            j++
        }
        return null
    }
}