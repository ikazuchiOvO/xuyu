package com.xuyu.chat.core

import com.xuyu.chat.model.Character
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * MagVarUpdate (MVU / 酒馆变量框架) 兼容层。
 *
 * 类脑角色卡会在 AI 回复里输出协议块，由酒馆助手脚本解析后写入楼层变量，并从显示文本中隐藏：
 *  - `<VariableInsert>{...}</VariableInsert>`：把 JSON（允许注释、尾逗号）深合并进 `stat_data`；
 *  - `<UpdateVariable>..._.set('路径', 新值) / _.add / _.insert / _.delete / _.move ...</UpdateVariable>`：
 *    执行变量更新命令；也兼容旧的 `<JSONPatch>`（RFC 6902 宽松实现）与独立 JSON；
 *  - `<VariableDelete>` / `<FullVariableUpdate>` 等变体；
 *  - `<StatusPlaceHolderImpl/>` 之类的状态栏占位符只在展示层兜底隐藏（卡片正则优先处理）。
 *
 * 变量写回聊天变量 `stat_data` / `display_data`，并生成楼层 data，供提示词模板 `getvar('stat_data')`、
 * 酒馆助手脚本 `Mvu.getMvuData()` 与 `getChatMessages().data` 读取。
 */
object MvuEngine {

    data class Outcome(
        val text: String,
        val variablesJson: String,
        val applied: Int,
        val changed: Boolean,
        val errors: List<String>
    )

    private val BLOCK = Regex(
        "<(VariableInsert|UpdateVariable(?:Variable)?|VariableDelete|FullVariableUpdate)\\b[^>]*>([\\s\\S]*?)</\\1\\s*>",
        RegexOption.IGNORE_CASE
    )
    private val PLACEHOLDER = Regex("<StatusPlaceHolder(?:Impl|READY)?\\s*/?>", RegexOption.IGNORE_CASE)
    private val ANALYSIS = Regex("<Analysis\\b[^>]*>[\\s\\S]*?</Analysis\\s*>", RegexOption.IGNORE_CASE)
    private val JSON_PATCH = Regex("<JSONPatch\\b[^>]*>([\\s\\S]*?)</JSONPatch\\s*>", RegexOption.IGNORE_CASE)
    private val UNCLOSED_TAG = Regex(
        "<(?:UpdateVariable(?:Variable)?|VariableInsert|VariableDelete|FullVariableUpdate)\\b[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val INIT_VAR_NAME = Regex("\\[\\s*InitVar\\s*]", RegexOption.IGNORE_CASE)
    private val TRAILING_COMMA = Regex(",(\\s*[}\\]])")
    private val UNQUOTED_KEY = Regex("([\\{,]\\s*)([A-Za-z_\\u4e00-\\u9fff][A-Za-z0-9_\\u4e00-\\u9fff\\-]*)(\\s*:)")

    fun hasBlocks(text: String?): Boolean = !text.isNullOrEmpty() && BLOCK.containsMatchIn(text)

    fun needsCleanup(text: String?): Boolean {
        if (text.isNullOrEmpty()) return false
        return BLOCK.containsMatchIn(text) || UNCLOSED_TAG.containsMatchIn(text)
    }

    /**
     * Removes MVU protocol blocks from text shown to the user / sent to the model.
     * [stripStatusPlaceholder] 为 true 时也隐藏残留的 `<StatusPlaceHolderImpl/>`（展示层兜底）；
     * 存储楼层正文时保留占位符，交给角色卡自己的展示正则替换成状态栏 HTML。
     */
    fun stripBlocks(text: String, stripStatusPlaceholder: Boolean = true): String {
        if (text.isEmpty()) return text
        var out = BLOCK.replace(text, "\n")
        if (stripStatusPlaceholder) out = PLACEHOLDER.replace(out, "")
        // 流式输出被截断时可能留下未闭合的协议块：从该标签起截掉，避免把半截 JSON 显示出来。
        val unclosed = Regex(
            "<(?:UpdateVariable(?:Variable)?|VariableInsert|VariableDelete|FullVariableUpdate)\\b[^>]*>[\\s\\S]*$",
            RegexOption.IGNORE_CASE
        )
        val m = unclosed.find(out)
        if (m != null) {
            // 只有确实存在未闭合标签时才截断（闭合块已被上面移除）
            out = out.substring(0, m.range.first)
        }
        out = out.replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n")
        return out.trim()
    }

    /** Seeds `stat_data` from world info entries named `[InitVar]` when the chat has no variables yet. */
    fun variablesWithSeed(variablesJson: String?, character: Character?): String {
        if (character == null) return variablesJson.orEmpty()
        val root = toPlainMap(VariableStore.parseObject(variablesJson))
        if (root["stat_data"] is Map<*, *>) return variablesJson.orEmpty()
        val seed = seedFromWorldInfo(character)
        if (seed.isEmpty()) return variablesJson.orEmpty()
        root["stat_data"] = seed
        root["display_data"] = deepCopy(seed)
        root["_xuyu_mvu_pair_style"] = true
        if (!root.containsKey("initialized_lorebooks")) root["initialized_lorebooks"] = true
        return toJson(root).toString()
    }

    fun seedChanged(variablesJson: String?, character: Character?): Boolean {
        if (character == null) return false
        val root = VariableStore.parseObject(variablesJson)
        if (root.optJSONObject("stat_data") != null) return false
        return seedFromWorldInfo(character).isNotEmpty()
    }

    private fun seedFromWorldInfo(character: Character?): MutableMap<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        character ?: return out
        character.book.forEach { entry ->
            val title = entry.comment.orEmpty()
            if (!INIT_VAR_NAME.containsMatchIn(title)) return@forEach
            val body = try {
                Decorators.parse(entry.content, entry.comment).body
            } catch (_: Exception) {
                entry.content
            }
            val parsed = parseLenient(body)
            if (parsed is Map<*, *>) deepMergeInto(out, parsed)
        }
        return out
    }

    /**
     * Applies every protocol block in [text] to [variablesJson] (chat variables) and returns the cleaned text plus
     * updated variables. `stat_data` / `display_data` are stored at the root of chat variables.
     */
    fun process(text: String, variablesJson: String, character: Character? = null): Outcome {
        val root = toPlainMap(VariableStore.parseObject(variablesJson))
        var seeded = false
        var stat = root["stat_data"] as? MutableMap<String, Any?>
        if (stat == null) {
            val seed = seedFromWorldInfo(character)
            stat = if (seed.isNotEmpty()) seed else linkedMapOf()
            if (seed.isNotEmpty()) {
                root["stat_data"] = stat
                root["_xuyu_mvu_pair_style"] = true
                seeded = true
            }
        }
        val pairStyle = seeded || root["_xuyu_mvu_pair_style"] == true ||
            (character != null && character.book.any { INIT_VAR_NAME.containsMatchIn(it.comment.orEmpty()) })
        val display: MutableMap<String, Any?> = (root["display_data"] as? Map<*, *>)?.let { deepCopy(it) as MutableMap<String, Any?> }
            ?: (deepCopy(stat) as MutableMap<String, Any?>)
        val ctx = Ctx(stat, display, pairStyle)
        val errors = mutableListOf<String>()
        var blocks = 0

        BLOCK.findAll(text).forEach { m ->
            val tag = m.groupValues[1].lowercase()
            val body = m.groupValues[2]
            blocks++
            when {
                tag.startsWith("variableinsert") -> {
                    val parsed = parseLenient(stripFences(body))
                    if (parsed is Map<*, *>) {
                        ctx.mergeInsert(parsed)
                    } else {
                        errors.add("VariableInsert: 无法解析 JSON")
                    }
                }
                tag.startsWith("fullvariableupdate") -> {
                    val parsed = parseLenient(stripFences(body))
                    val vars = (parsed as? Map<*, *>)?.let { it["stat_data"] as? Map<*, *> ?: it }
                    if (vars is Map<*, *>) ctx.replaceAll(vars) else errors.add("FullVariableUpdate: 无法解析 JSON")
                }
                tag.startsWith("variabledelete") -> {
                    val parsed = parseLenient(stripFences(body))
                    if (parsed is List<*>) {
                        parsed.forEach { p -> if (p is String) ctx.removePath(splitPath(p)) }
                    } else {
                        ctx.runCommands(body, errors)
                    }
                }
                else -> ctx.applyUpdateBody(body, errors)
            }
        }

        val changed = ctx.applied > 0 || seeded
        if (changed) {
            root["stat_data"] = stat
            root["display_data"] = display
            if (!root.containsKey("initialized_lorebooks")) root["initialized_lorebooks"] = true
        }
        val cleaned = stripBlocks(text, stripStatusPlaceholder = false)
        return Outcome(
            text = cleaned,
            variablesJson = if (changed) toJson(root).toString() else variablesJson,
            applied = ctx.applied,
            changed = changed,
            errors = errors
        )
    }

    /** Builds floor `data` (what scripts read as `getChatMessages().data` / `Mvu.getMvuData({type:'message'})`). */
    fun messageDataJson(variablesJson: String, existingDataJson: String? = null): String? {
        val root = VariableStore.parseObject(variablesJson)
        val stat = root.optJSONObject("stat_data") ?: return null
        val data = VariableStore.parseObject(existingDataJson)
        data.put("stat_data", stat)
        root.optJSONObject("display_data")?.let { data.put("display_data", it) }
        if (!data.has("initialized_lorebooks")) data.put("initialized_lorebooks", root.opt("initialized_lorebooks") ?: true)
        return data.toString()
    }

    // ------------------------------------------------------------------ context / apply

    private class Ctx(
        val stat: MutableMap<String, Any?>,
        val display: MutableMap<String, Any?>,
        val pairStyle: Boolean
    ) {
        var applied = 0

        private fun actual(raw: Any?): Any? = if (pairStyle && raw is List<*> && raw.isNotEmpty()) raw[0] else raw

        private fun stored(existing: Any?, newValue: Any?): Any? {
            if (pairStyle && existing is List<*> && existing.isNotEmpty() && (existing.size == 1 || existing[1] is String)) {
                return arrayListOf<Any?>(newValue, if (existing.size > 1) existing[1] else "")
            }
            return newValue
        }

        private fun record(parts: List<String>, oldRaw: Any?, newValue: Any?, reason: String) {
            val oldText = displayText(actual(oldRaw))
            val newText = displayText(newValue)
            val text = if (reason.isBlank()) "$oldText->$newText" else "$oldText->$newText($reason)"
            setAt(display, parts, text)
        }

        fun write(parts: List<String>, newValue: Any?, reason: String) {
            if (parts.isEmpty()) return
            val oldRaw = getPath(stat, parts)
            val storedValue = stored(oldRaw, newValue)
            setAt(stat, parts, storedValue)
            record(parts, oldRaw, newValue, reason)
            applied++
        }

        fun removePath(parts: List<String>, reason: String = "") {
            if (parts.isEmpty()) return
            val oldRaw = getPath(stat, parts)
            removeAt(stat, parts)
            record(parts, oldRaw, null, reason)
            applied++
        }

        fun mergeInsert(overlay: Map<*, *>) {
            deepMergeInto(stat, overlay)
            deepMergeDisplay(display, overlay)
            applied++
        }

        private fun deepMergeDisplay(target: MutableMap<String, Any?>, overlay: Map<*, *>) {
            overlay.forEach { (k, v) ->
                val key = k?.toString() ?: return@forEach
                val value = if (pairStyle && v is List<*> && v.isNotEmpty() && (v.size == 1 || v[1] is String)) v[0] else v
                val existing = target[key]
                if (value is Map<*, *> && existing is MutableMap<*, *>) {
                    @Suppress("UNCHECKED_CAST")
                    deepMergeDisplay(existing as MutableMap<String, Any?>, value)
                } else {
                    target[key] = if (value is Map<*, *> || value is List<*>) deepCopy(value) else value
                }
            }
        }

        fun replaceAll(overlay: Map<*, *>) {
            stat.clear()
            deepMergeInto(stat, overlay)
            display.clear()
            deepCopy(stat)?.let { m -> (m as Map<*, *>).forEach { (k, v) -> display[k.toString()] = v } }
            applied++
        }

        fun applyUpdateBody(body: String, errors: MutableList<String>) {
            var rest = body
            val patch = JSON_PATCH.find(body)
            if (patch != null) {
                val parsed = parseLenient(stripFences(patch.groupValues[1]))
                if (parsed is List<*>) applyJsonPatch(parsed, errors) else errors.add("JSONPatch: 不是数组")
                rest = JSON_PATCH.replace(rest, "")
            }
            rest = ANALYSIS.replace(rest, "")
            val trimmed = rest.trim()
            if (patch == null && trimmed.isNotEmpty() && (trimmed.startsWith("{") || trimmed.startsWith("["))) {
                val parsed = parseLenient(stripFences(trimmed))
                when (parsed) {
                    is Map<*, *> -> {
                        mergeInsert(parsed)
                        return
                    }
                    is List<*> -> {
                        applyJsonPatch(parsed, errors)
                        return
                    }
                }
            }
            runCommands(rest, errors)
        }

        fun runCommands(source: String, errors: MutableList<String>) {
            var i = 0
            val n = source.length
            while (i < n) {
                val c = source[i]
                if (c == '"' || c == '\'' || c == '`') {
                    i = skipString(source, i)
                    continue
                }
                if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                    i = skipLineComment(source, i)
                    continue
                }
                if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                    i = skipBlockComment(source, i)
                    continue
                }
                if (c == '_' && i + 1 < n && source[i + 1] == '.') {
                    var j = i + 2
                    while (j < n && (source[j].isLetterOrDigit() || source[j] == '_')) j++
                    val op = source.substring(i + 2, j).lowercase()
                    while (j < n && source[j].isWhitespace()) j++
                    if (j < n && source[j] == '(') {
                        val close = findClosingParen(source, j)
                        if (close > j) {
                            val argsRaw = source.substring(j + 1, close)
                            val next = skipSpaces(source, close + 1)
                            val reason = readReason(source, next)
                            val args = splitArgs(argsRaw).map { parseArg(it) }
                            applyCommand(op, args, reason, errors)
                            i = skipAfterReason(source, close + 1)
                            continue
                        }
                    }
                    i = j
                    continue
                }
                i++
            }
        }

        private fun applyCommand(op: String, args: List<Any?>, reason: String, errors: MutableList<String>) {
            if (args.isEmpty()) {
                errors.add("$op: 缺少参数")
                return
            }
            val path = args[0] as? String
            if (path == null) {
                errors.add("$op: 路径不是字符串")
                return
            }
            val parts = splitPath(path)
            when (op) {
                "set", "assign" -> {
                    val newValue = when {
                        args.size >= 3 -> args[2]
                        args.size == 2 -> args[1]
                        else -> {
                            errors.add("$op: 参数不足")
                            return
                        }
                    }
                    write(parts, newValue, reason)
                }
                "add" -> {
                    if (args.size < 2) {
                        errors.add("add: 参数不足")
                        return
                    }
                    val oldRaw = getPath(stat, parts)
                    val oldActual = actual(oldRaw)
                    val delta = args[1]
                    val newValue: Any? = when {
                        delta is Boolean -> !(oldActual as? Boolean ?: false)
                        delta is Number -> normalizeNumber((oldActual as? Number)?.toDouble()?.plus(delta.toDouble()) ?: delta.toDouble())
                        oldActual is List<*> -> (oldActual.mapTo(ArrayList<Any?>()) { it }).also { it.add(delta) }
                        else -> delta
                    }
                    write(parts, newValue, reason)
                }
                "insert" -> {
                    val oldRaw = getPath(stat, parts)
                    val oldActual = actual(oldRaw)
                    if (args.size >= 3) {
                        val key = args[1]
                        val value = args[2]
                        when (oldActual) {
                            is MutableList<*> -> {
                                @Suppress("UNCHECKED_CAST")
                                val list = (oldActual as MutableList<Any?>)
                                val idx = (key as? Number)?.toInt() ?: key?.toString()?.toIntOrNull() ?: list.size
                                list.add(idx.coerceIn(0, list.size), value)
                                write(parts, list, reason)
                            }
                            is MutableMap<*, *> -> {
                                @Suppress("UNCHECKED_CAST")
                                val map = oldActual as MutableMap<String, Any?>
                                map[key?.toString() ?: ""] = value
                                write(parts, map, reason)
                            }
                            else -> write(parts, mutableListOf(value), reason)
                        }
                    } else if (args.size == 2) {
                        val value = args[1]
                        when (oldActual) {
                            is MutableList<*> -> {
                                @Suppress("UNCHECKED_CAST")
                                val list = (oldActual as MutableList<Any?>)
                                list.add(value)
                                write(parts, list, reason)
                            }
                            is MutableMap<*, *> -> {
                                @Suppress("UNCHECKED_CAST")
                                val map = oldActual as MutableMap<String, Any?>
                                if (value is Map<*, *>) map.putAll(castMap(value)) else write(parts, value, reason)
                            }
                            null -> write(parts, arrayListOf(value), reason)
                            else -> write(parts, value, reason)
                        }
                    } else {
                        errors.add("insert: 参数不足")
                    }
                }
                "delete", "remove", "unset" -> {
                    if (args.size == 1) {
                        removePath(parts, reason)
                    } else {
                        val oldRaw = getPath(stat, parts)
                        val oldActual = actual(oldRaw)
                        if (oldActual is MutableList<*>) {
                            @Suppress("UNCHECKED_CAST")
                            val list = oldActual as MutableList<Any?>
                            val arg = args[1]
                            val idx = (arg as? Number)?.toInt() ?: (arg as? String)?.toIntOrNull()
                            if (idx != null && idx in list.indices) list.removeAt(idx)
                            else list.removeAll { displayText(it) == displayText(arg) }
                            write(parts, list, reason)
                        } else if (oldActual is MutableMap<*, *>) {
                            @Suppress("UNCHECKED_CAST")
                            val map = oldActual as MutableMap<String, Any?>
                            map.remove(args[1]?.toString() ?: "")
                            write(parts, map, reason)
                        } else {
                            removePath(parts, reason)
                        }
                    }
                }
                "move" -> {
                    if (args.size < 2) {
                        errors.add("move: 参数不足")
                        return
                    }
                    val fromParts = splitPath(args[0]?.toString() ?: "")
                    val toParts = splitPath(args[1]?.toString() ?: "")
                    if (fromParts.isEmpty() || toParts.isEmpty()) return
                    val oldRaw = getPath(stat, fromParts)
                    removeAt(stat, fromParts)
                    write(toParts, actual(oldRaw), reason)
                }
                else -> errors.add("不支持的变量命令：$op")
            }
        }

        private fun applyJsonPatch(ops: List<*>, errors: MutableList<String>) {
            for (raw in ops) {
                val op = raw as? Map<*, *> ?: continue
                val kind = op["op"]?.toString()?.lowercase().orEmpty()
                val parts = decodePointer(op["path"])
                when (kind) {
                    "test" -> {
                        if (parts == null || displayText(actual(getPath(stat, parts))) != displayText(op["value"])) {
                            errors.add("JSONPatch test 未通过")
                        }
                    }
                    "remove" -> if (parts != null) {
                        removePath(parts)
                    }
                    "replace", "add", "insert" -> {
                        if (parts == null) {
                            errors.add("JSONPatch $kind: 路径无效")
                            continue
                        }
                        if (parts.isEmpty()) {
                            val value = op["value"]
                            if (value is Map<*, *>) replaceAll(value)
                            continue
                        }
                        val oldRaw = getPath(stat, parts)
                        val oldActual = actual(oldRaw)
                        if (kind == "insert" && oldActual is MutableList<*> && op["value"] != null) {
                            @Suppress("UNCHECKED_CAST")
                            val list = oldActual as MutableList<Any?>
                            val idx = parts.last().toIntOrNull()
                            if (idx != null) list.add(idx.coerceIn(0, list.size), op["value"]) else list.add(op["value"])
                            write(parts, list, "")
                        } else {
                            val value = op["value"]
                            val oldNum = oldActual as? Number
                            val coerced: Any? = when {
                                value is String && oldNum != null -> value.toDoubleOrNull() ?: value
                                else -> value
                            }
                            write(parts, coerced, "")
                        }
                    }
                    "delta" -> {
                        if (parts == null) continue
                        val delta = (op["value"] as? Number)?.toDouble() ?: (op["value"] as? String)?.toDoubleOrNull()
                        if (delta == null) {
                            errors.add("JSONPatch delta: 数值无效")
                            continue
                        }
                        val oldActual = actual(getPath(stat, parts)) as? Number
                        write(parts, normalizeNumber((oldActual?.toDouble() ?: 0.0) + delta), "")
                    }
                    "copy", "move" -> {
                        val from = decodePointer(op["from"])
                        if (from == null || parts == null) continue
                        val value = getPath(stat, from)
                        if (kind == "move") removeAt(stat, from)
                        write(parts, deepCopy(value), "")
                    }
                    else -> errors.add("JSONPatch 不支持的操作：$kind")
                }
            }
        }

        private fun decodePointer(raw: Any?): List<String>? {
            val p = raw as? String ?: return null
            if (p.isEmpty()) return emptyList()
            if (!p.startsWith("/")) return null
            return p.substring(1).split('/').map { it.replace("~1", "/").replace("~0", "~") }
        }
    }

    // ------------------------------------------------------------------ JS-ish parsing helpers

    private fun parseArg(raw: String): Any? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val parsed = parseLenient(t)
        if (parsed != null) return parsed
        // 未加引号的裸字符串（例如路径以外的中文值）按字符串处理
        return t.trim('"', '\'')
    }

    private fun parseLenient(source: String?): Any? {
        if (source.isNullOrBlank()) return null
        val normalized = normalizeJsonLike(source)
        try {
            return toPlain(JSONTokener(normalized).nextValue())
        } catch (_: Exception) {
        }
        val withKeys = TRAILING_COMMA.replace(UNQUOTED_KEY.replace(normalized) { m ->
            m.groupValues[1] + "\"" + m.groupValues[2] + "\"" + m.groupValues[3]
        }, "$1")
        return try {
            toPlain(JSONTokener(withKeys).nextValue())
        } catch (_: Exception) {
            null
        }
    }

    /** Converts JSON5-ish text (comments, single quotes, trailing commas, template strings) into strict JSON. */
    private fun normalizeJsonLike(src: String): String {
        val sb = StringBuilder(src.length + 16)
        var i = 0
        val n = src.length
        while (i < n) {
            val c = src[i]
            if (c == '"' || c == '\'' || c == '`') {
                val quote = c
                sb.append('"')
                i++
                while (i < n) {
                    val ch = src[i]
                    if (ch == '\\' && i + 1 < n) {
                        val nx = src[i + 1]
                        when {
                            nx == quote -> {
                                if (quote == '"') sb.append("\\\"") else sb.append("'")
                                i += 2
                                continue
                            }
                            nx == '\'' && quote == '"' -> {
                                sb.append("'")
                                i += 2
                                continue
                            }
                            nx == '\n' -> {
                                i += 2
                                continue
                            }
                            else -> {
                                sb.append('\\').append(nx)
                                i += 2
                                continue
                            }
                        }
                    }
                    if (ch == quote) {
                        sb.append('"')
                        i++
                        break
                    }
                    when (ch) {
                        '"' -> sb.append("\\\"")
                        '\n' -> sb.append("\\n")
                        '\r' -> sb.append("\\r")
                        '\t' -> sb.append("\\t")
                        else -> sb.append(ch)
                    }
                    i++
                }
            } else if (c == '/' && i + 1 < n && src[i + 1] == '/') {
                while (i < n && src[i] != '\n') i++
                sb.append('\n')
            } else if (c == '/' && i + 1 < n && src[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) i++
                i = (i + 2).coerceAtMost(n)
            } else {
                sb.append(c)
                i++
            }
        }
        return TRAILING_COMMA.replace(sb.toString(), "$1")
    }

    private fun stripFences(body: String): String {
        var t = body.trim()
        if (t.startsWith("```")) {
            val firstNl = t.indexOf('\n')
            if (firstNl >= 0) t = t.substring(firstNl + 1)
            val lastFence = t.lastIndexOf("```")
            if (lastFence >= 0) t = t.substring(0, lastFence)
        }
        return t.trim()
    }

    private fun skipString(s: String, start: Int): Int {
        val quote = s[start]
        var i = start + 1
        while (i < s.length) {
            val c = s[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == quote) return i + 1
            i++
        }
        return s.length
    }

    private fun skipLineComment(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i] != '\n') i++
        return i
    }

    private fun skipBlockComment(s: String, start: Int): Int {
        var i = start + 2
        while (i + 1 < s.length && !(s[i] == '*' && s[i + 1] == '/')) i++
        return (i + 2).coerceAtMost(s.length)
    }

    private fun skipSpaces(s: String, start: Int): Int {
        var i = start
        while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
        return i
    }

    private fun readReason(s: String, start: Int): String {
        if (start + 1 < s.length && s[start] == '/' && s[start + 1] == '/') {
            val end = s.indexOf('\n', start).let { if (it < 0) s.length else it }
            return s.substring(start + 2, end).trim()
        }
        if (start + 1 < s.length && s[start] == '/' && s[start + 1] == '*') {
            val end = s.indexOf("*/", start + 2)
            if (end > 0) return s.substring(start + 2, end).trim()
        }
        return ""
    }

    private fun skipAfterReason(s: String, start: Int): Int {
        val i = skipSpaces(s, start)
        if (i + 1 < s.length && s[i] == '/' && s[i + 1] == '/') return skipLineComment(s, i)
        if (i + 1 < s.length && s[i] == '/' && s[i + 1] == '*') return skipBlockComment(s, i)
        return start
    }

    /** Returns the index of the `)` matching the `(` at [open]. */
    private fun findClosingParen(s: String, open: Int): Int {
        var depth = 0
        var i = open
        while (i < s.length) {
            val c = s[i]
            if (c == '"' || c == '\'' || c == '`') {
                i = skipString(s, i)
                continue
            }
            if (c == '/' && i + 1 < s.length && s[i + 1] == '/') {
                i = skipLineComment(s, i)
                continue
            }
            if (c == '/' && i + 1 < s.length && s[i + 1] == '*') {
                i = skipBlockComment(s, i)
                continue
            }
            if (c == '(' || c == '[' || c == '{') depth++
            if (c == ')' || c == ']' || c == '}') {
                depth--
                if (depth == 0 && c == ')') return i
            }
            i++
        }
        return -1
    }

    private fun splitArgs(raw: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '"' || c == '\'' || c == '`') {
                val end = skipString(raw, i)
                cur.append(raw, i, end)
                i = end
                continue
            }
            if (c == '/' && i + 1 < raw.length && raw[i + 1] == '/') {
                i = skipLineComment(raw, i)
                continue
            }
            if (c == '/' && i + 1 < raw.length && raw[i + 1] == '*') {
                i = skipBlockComment(raw, i)
                continue
            }
            when (c) {
                '(', '[', '{' -> {
                    depth++
                    cur.append(c)
                }
                ')', ']', '}' -> {
                    depth--
                    cur.append(c)
                }
                ',' -> {
                    if (depth == 0) {
                        out.add(cur.toString())
                        cur.clear()
                    } else cur.append(c)
                }
                else -> cur.append(c)
            }
            i++
        }
        if (cur.isNotBlank() || out.isNotEmpty()) out.add(cur.toString())
        return out.filter { it.isNotBlank() }
    }

    // ------------------------------------------------------------------ plain tree helpers

    private fun splitPath(path: String): List<String> {
        var p = path.trim()
        if (p.startsWith("stat_data.")) p = p.removePrefix("stat_data.")
        if (p.startsWith("display_data.")) p = p.removePrefix("display_data.")
        p = p.replace(Regex("\\[(\\d+)]"), ".$1")
        if (p.isBlank()) return emptyList()
        return p.split('.').map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun getPath(root: Any?, parts: List<String>): Any? {
        var cur = root
        for (p in parts) {
            cur = when (cur) {
                is Map<*, *> -> cur[p]
                is List<*> -> p.toIntOrNull()?.let { cur.getOrNull(it) }
                else -> return null
            }
        }
        return cur
    }

    private fun setAt(root: MutableMap<String, Any?>, parts: List<String>, value: Any?) {
        if (parts.isEmpty()) return
        var cur: Any = root
        for (i in 0 until parts.size - 1) {
            val key = parts[i]
            val next = parts[i + 1]
            val wantsList = next == "-" || next.toIntOrNull() != null
            when (cur) {
                is MutableMap<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    val m = cur as MutableMap<String, Any?>
                    val existing = m[key]
                    val child: Any = if (existing is MutableMap<*, *> || existing is MutableList<*>) existing
                    else if (wantsList) ArrayList<Any?>() else LinkedHashMap<String, Any?>()
                    if (child !== existing) m[key] = child
                    cur = child
                }
                is MutableList<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    val l = cur as MutableList<Any?>
                    val idx = key.toIntOrNull() ?: return
                    if (idx == l.size) l.add(if (wantsList) ArrayList<Any?>() else LinkedHashMap<String, Any?>())
                    if (idx !in l.indices) return
                    val existing = l[idx]
                    val child: Any = if (existing is MutableMap<*, *> || existing is MutableList<*>) existing
                    else if (wantsList) ArrayList<Any?>() else LinkedHashMap<String, Any?>()
                    l[idx] = child
                    cur = child
                }
                else -> return
            }
        }
        val leaf = parts.last()
        when (cur) {
            is MutableMap<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                val m = cur as MutableMap<String, Any?>
                if (value == null) m.remove(leaf) else m[leaf] = value
            }
            is MutableList<*> -> {
                @Suppress("UNCHECKED_CAST")
                val l = cur as MutableList<Any?>
                val idx = if (leaf == "-") l.size else leaf.toIntOrNull() ?: return
                if (value == null) {
                    if (idx in l.indices) l.removeAt(idx)
                } else if (idx == l.size) {
                    l.add(value)
                } else if (idx in l.indices) {
                    l[idx] = value
                }
            }
        }
    }

    private fun removeAt(root: Any?, parts: List<String>): Any? {
        if (parts.isEmpty()) return null
        val parent = if (parts.size == 1) root else getPath(root, parts.dropLast(1))
        val leaf = parts.last()
        return when (parent) {
            is MutableMap<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                (parent as MutableMap<String, Any?>).remove(leaf)
            }
            is MutableList<*> -> {
                @Suppress("UNCHECKED_CAST")
                val l = parent as MutableList<Any?>
                val idx = leaf.toIntOrNull()
                if (idx != null && idx in l.indices) l.removeAt(idx) else null
            }
            else -> null
        }
    }

    private fun deepMergeInto(target: MutableMap<String, Any?>, overlay: Map<*, *>) {
        overlay.forEach { (k, v) ->
            val key = k?.toString() ?: return@forEach
            val existing = target[key]
            if (v is Map<*, *> && existing is MutableMap<*, *>) {
                @Suppress("UNCHECKED_CAST")
                deepMergeInto(existing as MutableMap<String, Any?>, v)
            } else {
                target[key] = if (v is Map<*, *> || v is List<*>) deepCopy(v) else v
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun castMap(m: Map<*, *>): MutableMap<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        m.forEach { (k, v) -> out[k.toString()] = if (v is Map<*, *> || v is List<*>) deepCopy(v) else v }
        return out
    }

    private fun normalizeNumber(d: Double): Any = if (d.isFinite() && d == Math.floor(d) && Math.abs(d) < 9.0e15) d.toLong() else d

    private fun displayText(v: Any?): String = when (v) {
        null -> "null"
        is String -> v
        is Number, is Boolean -> v.toString()
        is Map<*, *>, is List<*> -> toJson(v).toString()
        else -> v.toString()
    }

    private fun toPlainMap(o: JSONObject): MutableMap<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return toPlain(o) as MutableMap<String, Any?>
    }

    private fun toPlain(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> LinkedHashMap<String, Any?>().apply {
            val keys = v.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, toPlain(v.opt(k)))
            }
        }
        is JSONArray -> ArrayList<Any?>().apply {
            for (i in 0 until v.length()) add(toPlain(v.opt(i)))
        }
        else -> v
    }

    private fun toJson(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().apply {
            v.forEach { (k, x) -> if (k != null) put(k.toString(), toJson(x)) }
        }
        is List<*> -> JSONArray().apply { v.forEach { put(toJson(it)) } }
        else -> v
    }

    private fun deepCopy(v: Any?): Any? = when (v) {
        is Map<*, *> -> LinkedHashMap<String, Any?>().apply {
            v.forEach { (k, x) -> if (k != null) put(k.toString(), deepCopy(x)) }
        }
        is List<*> -> v.mapTo(ArrayList<Any?>()) { deepCopy(it) }
        else -> v
    }
}