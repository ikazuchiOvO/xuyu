package com.xuyu.chat.core

import com.xuyu.chat.model.RegexScript

enum class RegexSource(val placement: Int) {
    USER_INPUT(1),
    AI_OUTPUT(2),
    SLASH_COMMAND(3),
    WORLD_INFO(5),
    REASONING(6)
}

enum class RegexDestination { DISPLAY, PROMPT }

/**
 * Pure-Kotlin implementation of SillyTavern's scoped regex scripts, compatible with the
 * `extensions.regex_scripts` data embedded in community character cards.
 */
object RegexEngine {
    private val LITERAL = Regex("^/([\\s\\S]*)/([a-z]*)$", RegexOption.IGNORE_CASE)

    internal data class Compiled(val regex: Regex, val global: Boolean)

    internal fun compile(findRegex: String): Compiled? {
        if (findRegex.isBlank()) return null
        val literal = LITERAL.matchEntire(findRegex)
        val pattern: String
        val flags: String
        if (literal != null) {
            pattern = literal.groupValues[1]
            flags = literal.groupValues[2]
        } else {
            pattern = findRegex
            flags = "g"
        }
        var options = mutableSetOf<RegexOption>()
        if (flags.contains('i', true)) options.add(RegexOption.IGNORE_CASE)
        if (flags.contains('m', true)) options.add(RegexOption.MULTILINE)
        if (flags.contains('s', true)) options.add(RegexOption.DOT_MATCHES_ALL)
        return try {
            Compiled(Regex(pattern, options), flags.contains('g', true))
        } catch (_: Exception) {
            null
        }
    }

    /** Applies all matching scripts in order. Never throws: a broken pattern simply leaves the text untouched. */
    fun apply(
        text: String,
        scripts: List<RegexScript>,
        source: RegexSource,
        destination: RegexDestination,
        depth: Int? = null,
        charName: String = "",
        userName: String = "",
        varResolver: (String) -> String? = { null }
    ): String {
        if (text.isEmpty() || scripts.isEmpty()) return text
        var out = text
        for (script in scripts) {
            if (script.disabled || script.findRegex.isBlank()) continue
            if (source.placement !in script.placement) continue
            if (destination == RegexDestination.DISPLAY && script.promptOnly) continue
            if (destination == RegexDestination.PROMPT && script.markdownOnly) continue
            if (depth != null) {
                val min = script.minDepth
                val max = script.maxDepth
                if (min != null && min >= 0 && depth < min) continue
                if (max != null && max >= 0 && depth > max) continue
            }
            out = applyOne(out, script, charName, userName, varResolver)
        }
        return out
    }

    fun applyOne(
        text: String,
        script: RegexScript,
        charName: String = "",
        userName: String = "",
        varResolver: (String) -> String? = { null }
    ): String {
        var pattern = script.findRegex
        if (script.substituteRegex == 1 || script.substituteRegex == 2) {
            pattern = PromptBuilder.applyMacros(pattern, charName, userName, varResolver)
        }
        val compiled = compile(pattern) ?: return text
        var result = try {
            if (compiled.global) {
                compiled.regex.replace(text) { m -> expand(script.replaceString, m) }
            } else {
                val m = compiled.regex.find(text)
                if (m == null) text
                else text.substring(0, m.range.first) + expand(script.replaceString, m) + text.substring(m.range.last + 1)
            }
        } catch (_: Exception) {
            return text
        }
        if (script.trimStrings.isNotEmpty() && result != text) {
            for (trim in script.trimStrings) {
                if (trim.isNotEmpty()) result = result.replace(trim, "")
            }
        }
        return result
    }

    /** Expands `$1`, `$&`, `$<name>`, `${name}`, `{{match}}` and `$$` in a replacement string. */
    fun expand(replacement: String, match: MatchResult): String {
        if (replacement.isEmpty()) return ""
        val out = StringBuilder(replacement.length + 16)
        val groups = match.groups
        val groupCount = groups.size - 1
        var i = 0
        val n = replacement.length
        while (i < n) {
            val c = replacement[i]
            if (c == '{' && replacement.startsWith("{{match}}", i)) {
                out.append(match.value)
                i += "{{match}}".length
                continue
            }
            if (c == '$' && i + 1 < n) {
                val next = replacement[i + 1]
                when {
                    next == '$' -> {
                        out.append('$')
                        i += 2
                        continue
                    }
                    next == '&' || next == '0' -> {
                        out.append(match.value)
                        i += 2
                        continue
                    }
                    next.isDigit() -> {
                        var len = 1
                        if (i + 2 < n && replacement[i + 2].isDigit()) {
                            val two = replacement.substring(i + 1, i + 3).toInt()
                            if (two in 1..groupCount) len = 2
                        }
                        val num = replacement.substring(i + 1, i + 1 + len).toInt()
                        if (num in 1..groupCount) out.append(groups[num]?.value.orEmpty())
                        i += 1 + len
                        continue
                    }
                    next == '<' -> {
                        val close = replacement.indexOf('>', i + 2)
                        if (close > i + 2) {
                            val name = replacement.substring(i + 2, close)
                            out.append(named(groups, name).orEmpty())
                            i = close + 1
                            continue
                        }
                    }
                    next == '{' -> {
                        val close = replacement.indexOf('}', i + 2)
                        if (close > i + 2) {
                            val name = replacement.substring(i + 2, close)
                            val value = if (name.toIntOrNull() != null) {
                                val idx = name.toInt()
                                if (idx in 0..groupCount) groups[idx]?.value else null
                            } else {
                                named(groups, name)
                            }
                            out.append(value.orEmpty())
                            i = close + 1
                            continue
                        }
                    }
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun named(groups: MatchGroupCollection, name: String): String? = try {
        (groups as? MatchNamedGroupCollection)?.get(name)?.value
    } catch (_: Exception) {
        null
    }
}