package com.xuyu.chat.core

import org.json.JSONArray
import org.json.JSONObject

/** Helpers for the JSON variable trees shared by card scripts, macros ({{getvar::x}}) and floor data. */
object VariableStore {
    fun parseObject(text: String?): JSONObject {
        if (text.isNullOrBlank()) return JSONObject()
        return try {
            JSONObject(text)
        } catch (_: Exception) {
            JSONObject()
        }
    }

    fun clone(obj: JSONObject): JSONObject = try {
        JSONObject(obj.toString())
    } catch (_: Exception) {
        JSONObject()
    }

    fun cloneArray(arr: JSONArray): JSONArray = try {
        JSONArray(arr.toString())
    } catch (_: Exception) {
        JSONArray()
    }

    private fun copyValue(v: Any?): Any? = when (v) {
        is JSONObject -> clone(v)
        is JSONArray -> cloneArray(v)
        else -> v
    }

    /** Deep merge for nested JSON objects; arrays and primitives from [overlay] replace the base value. */
    fun merge(base: JSONObject, overlay: JSONObject): JSONObject {
        val out = clone(base)
        val keys = overlay.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val ov = overlay.opt(k)
            val bv = out.opt(k)
            out.put(k, if (ov is JSONObject && bv is JSONObject) merge(bv, ov) else copyValue(ov))
        }
        return out
    }

    /** Top-level shallow merges: `insertOrAssign` overwrites, `insert` keeps existing keys. */
    fun insert(base: JSONObject, additions: JSONObject, overwrite: Boolean): JSONObject {
        val out = clone(base)
        val keys = additions.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!overwrite && out.has(k)) continue
            out.put(k, additions.opt(k))
        }
        return out
    }

    private fun splitPath(path: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        for (ch in path) {
            when (ch) {
                '.' -> {
                    if (cur.isNotEmpty()) out.add(cur.toString())
                    cur.clear()
                }
                '[' -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.clear()
                    }
                }
                ']' -> {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun child(node: Any?, key: String): Any? = when (node) {
        is JSONObject -> if (node.has(key)) node.opt(key) else null
        is JSONArray -> {
            val idx = key.toIntOrNull() ?: return null
            if (idx in 0 until node.length()) node.opt(idx) else null
        }
        else -> null
    }

    fun getPath(root: Any?, path: String): Any? {
        var node: Any? = root
        for (part in splitPath(path)) {
            node = child(node, part) ?: return null
        }
        return node
    }

    /** Returns a copy of [root] with [path] set to [value]. Empty path replaces the whole object. */
    fun setPath(root: JSONObject, path: String, value: Any?): JSONObject {
        val parts = splitPath(path)
        if (parts.isEmpty()) return if (value is JSONObject) clone(value) else root
        val out = clone(root)
        var node: Any = out
        for (i in 0 until parts.size - 1) {
            val key = parts[i]
            val existing = child(node, key)
            val next: Any = when {
                existing is JSONObject -> existing
                else -> JSONObject()
            }
            when (node) {
                is JSONObject -> node.put(key, next)
                is JSONArray -> key.toIntOrNull()?.takeIf { it in 0 until node.length() }?.let { node.put(it, next) }
                else -> return out
            }
            node = next
        }
        val leafKey = parts.last()
        when (node) {
            is JSONObject -> if (value == null) node.remove(leafKey) else node.put(leafKey, value)
            is JSONArray -> leafKey.toIntOrNull()?.let { idx ->
                if (idx in 0 until node.length()) {
                    if (value == null) node.remove(idx) else node.put(idx, value)
                }
            }
            else -> {}
        }
        return out
    }

    fun removePath(root: JSONObject, path: String): Pair<JSONObject, Boolean> {
        val parts = splitPath(path)
        if (parts.isEmpty()) return root to false
        val out = clone(root)
        var node: Any = out
        for (i in 0 until parts.size - 1) {
            node = child(node, parts[i]) ?: return out to false
        }
        val leaf = parts.last()
        return when (node) {
            is JSONObject -> {
                val existed = node.has(leaf)
                node.remove(leaf)
                out to existed
            }
            is JSONArray -> {
                val idx = leaf.toIntOrNull()
                if (idx != null && idx in 0 until node.length()) {
                    node.remove(idx)
                    out to true
                } else out to false
            }
            else -> out to false
        }
    }

    /** Converts a variable value to the plain text used when expanding macros such as {{getvar::name}}. */
    fun stringify(value: Any?): String? = when (value) {
        null, JSONObject.NULL -> null
        is String -> value
        is Number -> {
            val d = value.toDouble()
            if (d.isFinite() && d == Math.floor(d) && Math.abs(d) < 9.0e15) d.toLong().toString() else value.toString()
        }
        is Boolean -> value.toString()
        is JSONObject, is JSONArray -> value.toString()
        else -> value.toString()
    }

    /** Resolves a variable name (top-level key or dot path) to text, or null when it is unset. */
    fun resolve(root: JSONObject?, name: String): String? {
        if (root == null) return null
        val raw = getPath(root, name) ?: root.opt(name) ?: return null
        return stringify(raw)
    }
}