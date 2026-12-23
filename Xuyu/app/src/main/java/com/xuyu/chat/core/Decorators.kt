package com.xuyu.chat.core

/**
 * ST-Prompt-Template style decorators: `@@if`, `@@private`, `@@activate`, `[GENERATE:BEFORE]` tags etc.
 * They live in the comment (title) or at the very beginning of a world info entry's content.
 */
object Decorators {

    data class Parsed(
        val body: String,
        val flags: Set<String>,
        /** Parameter of `@@if <expr>` or `@@iframe <title>`. */
        val arg: String = ""
    )

    private val KNOWN = setOf(
        "activate", "dont_activate", "message_formatting",
        "generate_before", "generate_after", "render_before", "render_after",
        "dont_preload", "preload", "only_preload", "initial_variables",
        "always_enabled", "private", "if", "iframe", "preprocessing"
    )

    private val TAG_REGEX = Regex("\\[(GENERATE|RENDER):(BEFORE|AFTER)]|\\[(InitialVariables)]", RegexOption.IGNORE_CASE)

    fun parse(content: String, title: String = ""): Parsed {
        val flags = linkedSetOf<String>()
        var arg = ""
        val lines = content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        val kept = mutableListOf<String>()
        var started = false
        while (i < lines.size) {
            val line = lines[i]
            if (!started) {
                val trimmed = line.trimStart()
                if (trimmed.startsWith("@@@")) {
                    // Escaped literal: keep the rest of the body untouched.
                    kept.add(trimmed.substring(1))
                    i++
                    started = true
                    continue
                }
                if (trimmed.startsWith("@@") && trimmed.length > 2) {
                    val rest = trimmed.removePrefix("@@")
                    val name = rest.substringBefore(' ').trim().lowercase()
                    val value = rest.substringAfter(' ', "").trim()
                    if (name in KNOWN) {
                        flags.add(name)
                        if (name == "if" || name == "iframe") arg = value
                    }
                    // Unknown decorators are silently dropped, matching the extension.
                    i++
                    continue
                }
                if (trimmed.isBlank() && kept.isEmpty()) {
                    // Blank line before any decorator ends decorator parsing; keep it.
                    kept.add(line)
                    i++
                    started = true
                    continue
                }
                started = true
            }
            kept.add(line)
            i++
        }
        val titleTags = TAG_REGEX.findAll(title).toList()
        for (m in titleTags) {
            if (m.groupValues[3].isNotEmpty()) {
                flags.add("initial_variables")
                continue
            }
            val kind = m.groupValues[1].lowercase()
            val pos = m.groupValues[2].lowercase()
            flags.add("${kind}_$pos")
        }
        return Parsed(kept.joinToString("\n").trim('\n'), flags, arg)
    }

    /** Removes template-related markers from a title, leaving a display title. */
    fun cleanTitle(title: String): String = TAG_REGEX.replace(title, "").trim()

    fun isAlwaysActive(p: Parsed): Boolean = "activate" in p.flags || "always_enabled" in p.flags

    fun isDontActivate(p: Parsed): Boolean = "dont_activate" in p.flags

    fun isInitialVariables(p: Parsed): Boolean = "initial_variables" in p.flags

    fun generatePlacement(p: Parsed): String? = when {
        "generate_before" in p.flags -> "before"
        "generate_after" in p.flags -> "after"
        else -> null
    }

    fun renderPlacement(p: Parsed): String? = when {
        "render_before" in p.flags -> "before"
        "render_after" in p.flags -> "after"
        else -> null
    }

    /**
     * Wraps the body with EJS control blocks for `@@private` / `@@if`. The returned text is still
     * a template; PromptBuilder / the template host will execute it with real JavaScript.
     */
    fun wrapForTemplate(p: Parsed): String {
        var body = p.body
        if ("private" in p.flags) body = "<% { %>\n$body\n<% } %>"
        if ("if" in p.flags && p.arg.isNotBlank()) body = "<% if (${p.arg}) { %>\n$body\n<% } %>"
        if ("iframe" in p.flags) {
            val title = p.arg
            body = if (title.isNotBlank()) {
                "<details class=\"xuyu-fold\"><summary>${escapeAttr(title)}</summary>\n$body\n</details>"
            } else {
                "<div class=\"xuyu-iframe-block\">\n$body\n</div>"
            }
        }
        return body
    }

    private fun escapeAttr(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}