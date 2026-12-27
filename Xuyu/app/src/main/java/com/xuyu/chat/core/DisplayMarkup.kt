package com.xuyu.chat.core

/**
 * Makes assistant output behave like SillyTavern's browser-rendered message DOM:
 *
 * SillyTavern injects reply Markdown into HTML where unknown paired tags such as
 * `<aftertalk>…</aftertalk>` or `<story_scene>…</story_scene>` are parsed as elements. Their tags are
 * invisible and only their inner content is rendered. Our Compose Markdown renderer is not an HTML
 * parser, so this helper removes those wrapper tags (or all leftover inline HTML tags) while keeping
 * code blocks/spans intact.
 *
 * Real block-level HTML produced by display regexes (div/section/style/script…) is preserved by
 * [stripNonHtmlTags] so [FrontendSplitter] can still hand it to the WebView frontend renderer.
 */
object DisplayMarkup {
    private val COMMENT = Regex("""<!--[\s\S]*?-->""")
    private val BR = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("""</?([A-Za-z][A-Za-z0-9:_-]*)(?:\s+(?:"[^"]*"|'[^']*'|[^>"'])*)?\s*/?>""")
    private val FENCE = Regex("""^\s{0,3}(`{3,}|~{3,})""")

    private val HTML_TAGS = setOf(
        "a", "abbr", "address", "area", "article", "aside", "audio",
        "b", "base", "bdi", "bdo", "blockquote", "body", "br", "button",
        "canvas", "caption", "center", "cite", "code", "col", "colgroup",
        "data", "datalist", "dd", "del", "details", "dfn", "dialog", "div", "dl", "dt",
        "em", "embed", "fieldset", "figcaption", "figure", "font", "footer", "form",
        "h1", "h2", "h3", "h4", "h5", "h6", "head", "header", "hgroup", "hr", "html",
        "i", "iframe", "img", "input", "ins", "kbd", "label", "legend", "li", "link",
        "main", "map", "mark", "marquee", "menu", "meta", "meter", "nav", "noscript",
        "object", "ol", "optgroup", "option", "output", "p", "param", "picture", "pre",
        "progress", "q", "rp", "rt", "ruby", "s", "samp", "script", "section", "select",
        "slot", "small", "source", "span", "strong", "style", "sub", "summary", "sup",
        "svg", "table", "tbody", "td", "template", "textarea", "tfoot", "th", "thead",
        "time", "title", "tr", "track", "u", "ul", "var", "video", "wbr", "xmp",
        // Inline SVG elements used by community HTML panels.
        "g", "path", "circle", "ellipse", "rect", "line", "polyline", "polygon",
        "defs", "use", "symbol", "text", "tspan", "lineargradient", "radialgradient",
        "stop", "clippath", "mask", "pattern", "filter", "foreignobject"
    )

    /**
     * Removes custom/XML-style tags (`<aftertalk>`, `<story_scene>`, …) while keeping their inner text.
     * Standard HTML tags are preserved so block HTML frontends still reach [FrontendSplitter].
     */
    fun stripNonHtmlTags(text: String): String {
        if (text.isEmpty() || !text.contains('<')) return text
        return transformOutsideCode(text) { segment ->
            val noComments = COMMENT.replace(segment, "")
            TAG.replace(noComments) { m ->
                val name = m.groupValues[1].lowercase()
                if (name in HTML_TAGS) m.value else ""
            }
        }
    }

    /**
     * Removes all remaining HTML/custom tags for the Compose Markdown renderer (which cannot lay out HTML).
     * `<br>` becomes a newline, common entities are decoded, and fenced/inline code is untouched.
     */
    fun stripAllTags(text: String): String {
        if (text.isEmpty() || !text.contains('<')) return text
        return transformOutsideCode(text) { segment ->
            var s = COMMENT.replace(segment, "")
            s = BR.replace(s, "\n")
            s = TAG.replace(s, "")
            s.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
        }
    }

    private fun transformOutsideCode(text: String, transform: (String) -> String): String {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        val out = StringBuilder(normalized.length)
        var fenceChar: Char? = null
        var fenceLen = 0

        for ((idx, line) in lines.withIndex()) {
            if (idx > 0) out.append('\n')
            val match = FENCE.find(line)
            if (fenceChar == null) {
                if (match != null) {
                    val marker = match.groupValues[1]
                    fenceChar = marker[0]
                    fenceLen = marker.length
                    out.append(line)
                } else {
                    out.append(transformInline(line, transform))
                }
            } else {
                out.append(line)
                if (match != null) {
                    val marker = match.groupValues[1]
                    if (marker[0] == fenceChar && marker.length >= fenceLen) {
                        fenceChar = null
                        fenceLen = 0
                    }
                }
            }
        }
        return out.toString()
    }

    private fun transformInline(line: String, transform: (String) -> String): String {
        if (!line.contains('`')) return transform(line)
        val out = StringBuilder(line.length)
        var plainStart = 0
        var i = 0
        while (i < line.length) {
            if (line[i] != '`') {
                i++
                continue
            }
            var j = i
            while (j < line.length && line[j] == '`') j++
            val ticks = "`".repeat(j - i)
            val close = line.indexOf(ticks, j)
            if (close >= 0) {
                if (i > plainStart) out.append(transform(line.substring(plainStart, i)))
                out.append(line, i, close + ticks.length)
                i = close + ticks.length
                plainStart = i
            } else {
                i = j
            }
        }
        if (plainStart < line.length) out.append(transform(line.substring(plainStart)))
        return out.toString()
    }
}