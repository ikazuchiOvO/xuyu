package com.xuyu.chat.core

import com.xuyu.chat.model.CardParseException
import com.xuyu.chat.model.CardScript
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.RegexScript
import com.xuyu.chat.model.ScriptButton
import com.xuyu.chat.model.newId
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream

data class ParsedCard(val character: Character, val avatarBytes: ByteArray?)

/**
 * Reads TavernAI / SillyTavern character cards:
 *  - PNG with tEXt / iTXt / zTXt chunks (chara, ccv3)
 *  - JSON (V1 flat, V2 / V3 with data wrapper)
 *  - CHARX zip containing card.json
 */
object CardParser {
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private val KEY_PRIORITY = listOf("ccv3", "chara", "chara_card_v3", "chara_card_v2", "card")
    private const val MAX_TEXT_BYTES = 16 * 1024 * 1024

    fun parse(fileName: String, bytes: ByteArray, now: Long = System.currentTimeMillis()): ParsedCard {
        if (bytes.isEmpty()) throw CardParseException("文件是空的")
        if (isPng(bytes)) {
            val chunks = extractPngTextChunks(bytes)
            val candidates = KEY_PRIORITY.mapNotNull { key ->
                chunks.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
            } + chunks.values
            var lastError: Exception? = null
            for (raw in candidates.distinct()) {
                val json = decodeEmbeddedText(raw) ?: continue
                try {
                    return parseJson(json, fileName, now, bytes)
                } catch (e: Exception) {
                    lastError = e
                }
            }
            throw CardParseException("PNG 里没有可读取的角色卡数据（chara / ccv3）")
        }
        if (isZip(bytes)) {
            val json = readCardJsonFromZip(bytes) ?: throw CardParseException("压缩包里没有找到 card.json")
            return parseJson(json, fileName, now, null)
        }
        val text = String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF").trim()
        if (!text.startsWith("{")) {
            throw CardParseException("不支持的文件格式，请选择 PNG、JSON 或 CHARX 角色卡")
        }
        return parseJson(text, fileName, now, null)
    }

    fun parseJson(
        jsonText: String,
        fileName: String,
        now: Long = System.currentTimeMillis(),
        avatarBytes: ByteArray? = null
    ): ParsedCard {
        val root = try {
            JSONObject(jsonText.removePrefix("\uFEFF"))
        } catch (e: Exception) {
            throw CardParseException("角色卡 JSON 解析失败：${e.message ?: "格式错误"}")
        }
        val data = if (root.optJSONObject("data") != null) root.optJSONObject("data")!! else root
        val hasWrapper = data !== root
        val spec = str(root, "spec").ifBlank {
            if (hasWrapper) "chara_card_v2" else "chara_card_v1"
        }

        fun pick(vararg names: String): String {
            for (name in names) {
                val fromData = str(data, name)
                if (fromData.isNotBlank()) return fromData
                if (hasWrapper) {
                    val fromRoot = str(root, name)
                    if (fromRoot.isNotBlank()) return fromRoot
                }
            }
            return ""
        }

        val rawName = pick("name").trim()
        val description = pick("description")
        val personality = pick("personality")
        val scenario = pick("scenario")
        val firstMes = pick("first_mes")
        val mesExample = pick("mes_example")
        val systemPrompt = pick("system_prompt")
        val postHistory = pick("post_history_instructions")
        val creatorNotes = pick("creator_notes", "creatorcomment", "comment")
        val creator = pick("creator", "created_by")
        val version = pick("character_version", "char_version")
        val hasAnyContent = listOf(description, personality, scenario, firstMes, mesExample, systemPrompt).any { it.isNotBlank() }
        if (rawName.isBlank() && !hasAnyContent) {
            throw CardParseException("不是有效的角色卡：缺少 name 等角色字段")
        }
        val name = rawName.ifBlank { fileName.substringBeforeLast('.').trim().ifBlank { "未命名角色" } }

        val tags = stringList(data.optJSONArray("tags")).ifEmpty { stringList(root.optJSONArray("tags")) }
        val alternates = stringList(data.optJSONArray("alternate_greetings"))
            .ifEmpty { stringList(root.optJSONArray("alternate_greetings")) }
            .filter { it.isNotBlank() }

        val bookObj = data.optJSONObject("character_book") ?: root.optJSONObject("character_book")
        val book = parseBook(bookObj)

        val extensionsObj = data.optJSONObject("extensions") ?: root.optJSONObject("extensions")
        val ext = parseExtensions(extensionsObj)

        val avatarFromCard = decodeDataUri(pick("avatar"))
        val finalAvatar = avatarBytes ?: avatarFromCard

        val character = Character(
            id = newId(),
            name = name,
            avatarFile = null,
            creator = creator.trim(),
            characterVersion = version.trim(),
            tags = tags.distinct(),
            description = description.trim(),
            personality = personality.trim(),
            scenario = scenario.trim(),
            firstMes = firstMes.trim(),
            alternateGreetings = alternates,
            mesExample = mesExample.trim(),
            systemPrompt = systemPrompt.trim(),
            postHistoryInstructions = postHistory.trim(),
            creatorNotes = creatorNotes.trim(),
            book = book,
            createdAt = now,
            updatedAt = now,
            spec = spec.ifBlank { "chara_card_v2" },
            sample = false,
            regexScripts = ext.regexScripts,
            cardScripts = ext.cardScripts,
            helperVariablesJson = ext.variablesJson,
            extensionsRawJson = extensionsObj?.toString().orEmpty()
        )
        return ParsedCard(character, finalAvatar)
    }

    internal data class ParsedExtensions(
        val regexScripts: List<RegexScript> = emptyList(),
        val cardScripts: List<CardScript> = emptyList(),
        val variablesJson: String = "{}"
    )

    /** Reads SillyTavern / TavernHelper plugin data embedded in a card's `extensions` object. Never throws. */
    internal fun parseExtensions(extensions: JSONObject?): ParsedExtensions {
        if (extensions == null) return ParsedExtensions()
        val regexes = mutableListOf<RegexScript>()
        val rawRegex = extensions.optJSONArray("regex_scripts") ?: extensions.optJSONArray("regexScripts")
        if (rawRegex != null) {
            for (i in 0 until rawRegex.length()) {
                rawRegex.optJSONObject(i)?.let { parseRegexScript(it) }?.let { regexes.add(it) }
            }
        }
        val helper = helperObject(extensions.opt("tavern_helper"))
        val scripts = mutableListOf<CardScript>()
        val rawScripts = helper?.optJSONArray("scripts")
            ?: extensions.optJSONArray("TavernHelper_scripts")
        if (rawScripts != null) {
            for (i in 0 until rawScripts.length()) {
                rawScripts.optJSONObject(i)?.let { collectScripts(it, scripts, inheritedEnabled = true) }
            }
        } else {
            // Some older cards store scripts as an object keyed by script id.
            val map = helper?.optJSONObject("scripts") ?: extensions.optJSONObject("TavernHelper_scripts")
            if (map != null) {
                val keys = map.keys()
                while (keys.hasNext()) {
                    map.optJSONObject(keys.next())?.let { collectScripts(it, scripts, inheritedEnabled = true) }
                }
            }
        }
        val variables = helper?.optJSONObject("variables")
            ?: extensions.optJSONObject("TavernHelper_characterScriptVariables")
        return ParsedExtensions(regexes, scripts, variables?.toString() ?: "{}")
    }

    private fun helperObject(value: Any?): JSONObject? = when (value) {
        is JSONObject -> value
        is JSONArray -> {
            // Legacy storage: array of [key, value] pairs.
            val obj = JSONObject()
            for (i in 0 until value.length()) {
                val pair = value.optJSONArray(i) ?: continue
                val key = pair.optString(0, "")
                if (key.isNotBlank()) obj.put(key, pair.opt(1))
            }
            obj
        }
        is String -> try {
            JSONObject(value)
        } catch (_: Exception) {
            null
        }
        else -> null
    }

    private fun collectScripts(node: JSONObject, out: MutableList<CardScript>, inheritedEnabled: Boolean) {
        val type = str(node, "type").ifBlank { if (node.has("scripts")) "folder" else "script" }
        val enabled = inheritedEnabled && node.optBoolean("enabled", true)
        if (type == "folder" || node.has("scripts") || node.has("children")) {
            val children = node.optJSONArray("scripts") ?: node.optJSONArray("children")
            if (children != null) {
                for (i in 0 until children.length()) {
                    children.optJSONObject(i)?.let { collectScripts(it, out, enabled) }
                }
            }
            return
        }
        val content = str(node, "content")
        if (content.isBlank()) return
        val buttonObj = node.optJSONObject("button")
        val buttons = mutableListOf<ScriptButton>()
        val buttonArr = buttonObj?.optJSONArray("buttons") ?: node.optJSONArray("buttons")
        if (buttonArr != null) {
            for (i in 0 until buttonArr.length()) {
                val b = buttonArr.optJSONObject(i) ?: continue
                val name = str(b, "name").ifBlank { str(b, "button_name") }
                if (name.isNotBlank()) buttons.add(ScriptButton(name, b.optBoolean("visible", true)))
            }
        }
        out.add(
            CardScript(
                id = str(node, "id").ifBlank { newId() },
                name = str(node, "name").ifBlank { "未命名脚本" },
                content = content,
                info = str(node, "info"),
                enabled = enabled,
                buttons = buttons
            )
        )
    }

    private fun intList(a: JSONArray?): List<Int> {
        if (a == null) return emptyList()
        val out = mutableListOf<Int>()
        for (i in 0 until a.length()) {
            val v = a.opt(i)
            when (v) {
                is Number -> out.add(v.toInt())
                is String -> v.toIntOrNull()?.let { out.add(it) }
            }
        }
        return out
    }

    private fun optIntOrNull(o: JSONObject, vararg keys: String): Int? {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.opt(k)
            val n = when (v) {
                is Number -> v.toInt()
                is String -> v.toIntOrNull()
                else -> null
            }
            if (n != null) return if (n < 0) null else n
        }
        return null
    }

    internal fun parseRegexScript(o: JSONObject): RegexScript? {
        val find = str(o, "findRegex").ifBlank { str(o, "find_regex") }
        if (find.isBlank()) return null
        val replace = if (o.has("replaceString")) str(o, "replaceString") else str(o, "replace_string")
        val trims = (o.optJSONArray("trimStrings") ?: o.optJSONArray("trim_strings"))?.let { arr ->
            val l = mutableListOf<String>()
            for (i in 0 until arr.length()) if (arr.opt(i) is String) l.add(arr.optString(i))
            l
        } ?: emptyList()

        var placement = intList(o.optJSONArray("placement"))
        var markdownOnly = o.optBoolean("markdownOnly", false) || o.optBoolean("markdown_only", false)
        var promptOnly = o.optBoolean("promptOnly", false) || o.optBoolean("prompt_only", false)
        val source = o.optJSONObject("source")
        val destination = o.optJSONObject("destination")
        if (source != null) {
            val derived = mutableListOf<Int>()
            if (source.optBoolean("user_input", false)) derived.add(1)
            if (source.optBoolean("ai_output", false)) derived.add(2)
            if (source.optBoolean("slash_command", false)) derived.add(3)
            if (source.optBoolean("world_info", false)) derived.add(5)
            if (source.optBoolean("reasoning", false)) derived.add(6)
            if (placement.isEmpty()) placement = derived
        }
        if (destination != null) {
            val display = destination.optBoolean("display", false)
            val prompt = destination.optBoolean("prompt", false)
            if (display && !prompt) markdownOnly = true
            if (prompt && !display) promptOnly = true
        }
        if (placement.isEmpty()) placement = listOf(2)
        val disabled = if (o.has("disabled")) o.optBoolean("disabled", false) else !o.optBoolean("enabled", true)
        val substitute = when (val sub = o.opt("substituteRegex")) {
            is Number -> sub.toInt()
            is String -> when (sub.uppercase()) {
                "RAW", "1" -> 1
                "ESCAPED", "2" -> 2
                else -> 0
            }
            else -> 0
        }
        return RegexScript(
            id = str(o, "id").ifBlank { newId() },
            name = str(o, "scriptName").ifBlank { str(o, "script_name").ifBlank { str(o, "name") } },
            findRegex = find,
            replaceString = replace,
            trimStrings = trims,
            placement = placement.distinct(),
            disabled = disabled,
            markdownOnly = markdownOnly,
            promptOnly = promptOnly,
            runOnEdit = o.optBoolean("runOnEdit", false) || o.optBoolean("run_on_edit", false),
            substituteRegex = substitute,
            minDepth = optIntOrNull(o, "minDepth", "min_depth"),
            maxDepth = optIntOrNull(o, "maxDepth", "max_depth")
        )
    }

    private fun parseBook(bookObj: JSONObject?): List<LoreEntry> {
        if (bookObj == null) return emptyList()
        val entries = bookObj.optJSONArray("entries") ?: return emptyList()
        val result = mutableListOf<LoreEntry>()
        for (i in 0 until entries.length()) {
            val e = entries.optJSONObject(i) ?: continue
            val content = str(e, "content")
            if (content.isBlank()) continue
            val ext = e.optJSONObject("extensions")
            val keys = stringList(e.optJSONArray("keys")).ifEmpty { stringList(e.optJSONArray("key")) }
            val secondary = stringList(e.optJSONArray("secondary_keys")).ifEmpty { stringList(e.optJSONArray("keysecondary")) }
            val constant = if (e.has("constant")) e.optBoolean("constant", false) else (ext?.optBoolean("constant", false) ?: false)
            val selective = if (e.has("selective")) e.optBoolean("selective", false) else (ext?.optBoolean("selective", false) ?: false)
            val enabled = if (e.has("enabled")) e.optBoolean("enabled", true) else (ext?.optBoolean("enabled", true) ?: true)
            val order = when {
                e.has("insertion_order") && !e.isNull("insertion_order") -> e.optInt("insertion_order", 100)
                e.has("order") && !e.isNull("order") -> e.optInt("order", 100)
                ext?.has("order") == true -> ext.optInt("order", 100)
                else -> 100
            }
            val extPosition = if (ext != null && ext.has("position") && !ext.isNull("position")) ext.opt("position") else null
            val topPosition = if (e.has("position") && !e.isNull("position")) e.opt("position") else null
            // SillyTavern stores numeric insertion position in extensions.position; V2 spec uses before_char/after_char.
            val position = when {
                extPosition != null -> parsePosition(extPosition)
                topPosition != null -> parsePosition(topPosition)
                else -> 1
            }
            val depth = ext?.optInt("depth", 4)?.coerceIn(0, 999) ?: 4
            result.add(
                LoreEntry(
                    id = newId(),
                    comment = str(e, "comment").ifBlank { keys.firstOrNull().orEmpty() },
                    keys = keys.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                    secondaryKeys = secondary.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
                    content = content.trim(),
                    constant = constant,
                    selective = selective,
                    order = order,
                    position = position,
                    depth = depth,
                    enabled = enabled
                )
            )
        }
        return result
    }

    private fun parsePosition(value: Any?): Int = when (value) {
        is Number -> value.toInt().coerceIn(0, 4)
        is String -> {
            val s = value.trim().lowercase()
            when {
                s.contains("before") -> 0
                s.contains("after") -> 1
                else -> s.toIntOrNull()?.coerceIn(0, 4) ?: 1
            }
        }
        else -> 1
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.opt(i)
            if (v is String && v.isNotBlank()) out.add(v)
        }
        return out
    }

    private fun str(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        return when (val v = obj.opt(key)) {
            is String -> v
            is Number, is Boolean -> v.toString()
            else -> ""
        }
    }

    private fun decodeDataUri(value: String): ByteArray? {
        if (!value.startsWith("data:image", ignoreCase = true)) return null
        val comma = value.indexOf(',')
        if (comma < 0) return null
        return try {
            Base64.getMimeDecoder().decode(value.substring(comma + 1))
        } catch (_: Exception) {
            null
        }
    }

    fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= 8 && PNG_SIGNATURE.indices.all { bytes[it] == PNG_SIGNATURE[it] }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    private fun readCardJsonFromZip(bytes: ByteArray): String? {
        return try {
            ZipInputStream(bytes.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val n = entry.name.lowercase()
                    if (!entry.isDirectory && (n == "card.json" || n.endsWith("/card.json"))) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val r = zip.read(buf)
                            if (r <= 0) break
                            total += r
                            if (total > MAX_TEXT_BYTES) throw CardParseException("card.json 过大")
                            out.write(buf, 0, r)
                        }
                        return String(out.toByteArray(), StandardCharsets.UTF_8)
                    }
                    entry = zip.nextEntry
                }
            }
            null
        } catch (e: CardParseException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Extracts readable text chunks from a PNG without decoding pixels. */
    internal fun extractPngTextChunks(bytes: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (!isPng(bytes)) return out
        var offset = 8
        val size = bytes.size
        while (offset + 12 <= size) {
            val length = readInt(bytes, offset)
            val typeOffset = offset + 4
            val dataOffset = offset + 8
            if (length < 0 || dataOffset + length + 4 > size) break
            val type = String(bytes, typeOffset, 4, StandardCharsets.US_ASCII)
            if (type == "tEXt" || type == "iTXt" || type == "zTXt") {
                try {
                    val parsed = parseTextChunk(type, bytes, dataOffset, length)
                    if (parsed != null) out[parsed.first] = parsed.second
                } catch (_: Exception) {
                    // Ignore malformed ancillary chunks and keep scanning.
                }
            }
            offset = dataOffset + length + 4
            if (type == "IEND") break
        }
        return out
    }

    private fun parseTextChunk(type: String, bytes: ByteArray, start: Int, length: Int): Pair<String, String>? {
        if (length <= 0 || length > MAX_TEXT_BYTES) return null
        val end = start + length
        val keyEnd = indexOfZero(bytes, start, end)
        if (keyEnd < 0) return null
        val keyword = String(bytes, start, keyEnd - start, StandardCharsets.ISO_8859_1)
        return when (type) {
            "tEXt" -> {
                val text = String(bytes, keyEnd + 1, end - (keyEnd + 1), StandardCharsets.ISO_8859_1)
                keyword to text
            }
            "zTXt" -> {
                if (keyEnd + 2 > end) return null
                val compressed = bytes.copyOfRange(keyEnd + 2, end)
                val text = inflateZlib(compressed)
                keyword to text
            }
            "iTXt" -> {
                var p = keyEnd + 1
                if (p + 2 > end) return null
                val compressedFlag = bytes[p].toInt() and 0xFF
                p += 2 // compression flag + method
                val langEnd = indexOfZero(bytes, p, end)
                if (langEnd < 0) return null
                p = langEnd + 1
                val translatedEnd = indexOfZero(bytes, p, end)
                if (translatedEnd < 0) return null
                p = translatedEnd + 1
                val raw = bytes.copyOfRange(p, end)
                val text = if (compressedFlag == 1) inflateGzip(raw) else String(raw, StandardCharsets.UTF_8)
                keyword to text
            }
            else -> null
        }
    }

    private fun inflateGzip(data: ByteArray): String = GZIPInputStream(data.inputStream()).use { readLimitedText(it) }

    private fun inflateZlib(data: ByteArray): String = InflaterInputStream(data.inputStream()).use { readLimitedText(it) }

    private fun readLimitedText(input: java.io.InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val r = input.read(buf)
            if (r <= 0) break
            total += r
            if (total > MAX_TEXT_BYTES) break
            out.write(buf, 0, r)
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun indexOfZero(bytes: ByteArray, from: Int, to: Int): Int {
        var i = from
        while (i < to) {
            if (bytes[i].toInt() == 0) return i
            i++
        }
        return -1
    }

    private fun readInt(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)

    internal fun decodeEmbeddedText(raw: String): String? {
        val trimmed = raw.trim { it == '\u0000' || it.isWhitespace() }
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{")) return trimmed
        val compact = trimmed.filterNot { it.isWhitespace() }
        val bytes = try {
            Base64.getDecoder().decode(compact)
        } catch (_: Exception) {
            try {
                Base64.getUrlDecoder().decode(compact)
            } catch (_: Exception) {
                return null
            }
        }
        return try {
            String(bytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun exportJson(c: Character): String {
        val data = JSONObject()
        data.put("name", c.name)
        data.put("description", c.description)
        data.put("personality", c.personality)
        data.put("scenario", c.scenario)
        data.put("first_mes", c.firstMes)
        data.put("mes_example", c.mesExample)
        data.put("creator_notes", c.creatorNotes)
        data.put("system_prompt", c.systemPrompt)
        data.put("post_history_instructions", c.postHistoryInstructions)
        data.put("alternate_greetings", JSONArray(c.alternateGreetings))
        data.put("tags", JSONArray(c.tags))
        data.put("creator", c.creator)
        data.put("character_version", c.characterVersion)
        data.put("extensions", buildExportExtensions(c))

        val book = JSONObject()
        book.put("name", "${c.name} 的世界书")
        val entries = JSONArray()
        c.book.forEachIndexed { index, entry ->
            val e = JSONObject()
            e.put("id", index)
            e.put("keys", JSONArray(entry.keys))
            e.put("secondary_keys", JSONArray(entry.secondaryKeys))
            e.put("content", entry.content)
            e.put("enabled", entry.enabled)
            e.put("insertion_order", entry.order)
            e.put("comment", entry.comment)
            e.put("constant", entry.constant)
            e.put("selective", entry.selective)
            e.put("position", if (entry.position == 0) "before_char" else "after_char")
            val ext = JSONObject()
            ext.put("position", entry.position)
            ext.put("depth", entry.depth)
            e.put("extensions", ext)
            entries.put(e)
        }
        book.put("entries", entries)
        data.put("character_book", book)

        val root = JSONObject()
        root.put("spec", "chara_card_v2")
        root.put("spec_version", "2.0")
        root.put("data", data)
        return root.toString(2)
    }

    private fun buildExportExtensions(c: Character): JSONObject {
        val ext = if (c.extensionsRawJson.isNotBlank()) {
            try {
                JSONObject(c.extensionsRawJson)
            } catch (_: Exception) {
                JSONObject()
            }
        } else {
            JSONObject()
        }
        if (c.regexScripts.isNotEmpty()) {
            val arr = JSONArray()
            c.regexScripts.forEach { r ->
                arr.put(JSONObject().apply {
                    put("id", r.id)
                    put("scriptName", r.name)
                    put("findRegex", r.findRegex)
                    put("replaceString", r.replaceString)
                    put("trimStrings", JSONArray(r.trimStrings))
                    put("placement", JSONArray(r.placement))
                    put("disabled", r.disabled)
                    put("markdownOnly", r.markdownOnly)
                    put("promptOnly", r.promptOnly)
                    put("runOnEdit", r.runOnEdit)
                    put("substituteRegex", r.substituteRegex)
                    if (r.minDepth != null) put("minDepth", r.minDepth)
                    if (r.maxDepth != null) put("maxDepth", r.maxDepth)
                })
            }
            ext.put("regex_scripts", arr)
        }
        if (c.cardScripts.isNotEmpty()) {
            val helper = ext.optJSONObject("tavern_helper") ?: JSONObject()
            val arr = JSONArray()
            c.cardScripts.forEach { s ->
                arr.put(JSONObject().apply {
                    put("type", "script")
                    put("id", s.id)
                    put("name", s.name)
                    put("content", s.content)
                    put("info", s.info)
                    put("enabled", s.enabled)
                    put("button", JSONObject().apply {
                        put("enabled", true)
                        put("buttons", JSONArray().apply {
                            s.buttons.forEach { b ->
                                put(JSONObject().apply {
                                    put("name", b.name)
                                    put("visible", b.visible)
                                })
                            }
                        })
                    })
                })
            }
            helper.put("scripts", arr)
            if (!helper.has("variables")) helper.put("variables", JSONObject(c.helperVariablesJson).takeIf { it.length() > 0 } ?: JSONObject())
            ext.put("tavern_helper", helper)
        }
        // Drop non-portable SillyTavern internals that should never travel with an exported card.
        ext.remove("fav")
        ext.remove("talkativeness")
        ext.remove("world")
        return ext
    }

    fun safeFileName(name: String): String {
        val cleaned = name.trim().replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").ifBlank { "character" }
        return cleaned.take(48)
    }

    fun decodeFile(file: File): ParsedCard = parse(file.name, file.readBytes())
}