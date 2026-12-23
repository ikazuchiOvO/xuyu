package com.xuyu.chat.core

import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportUtils {
    fun chatToMarkdown(chat: Chat, character: Character?, userName: String): String {
        val charName = character?.name ?: "角色"
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
        return buildString {
            append("# ").append(chat.title.ifBlank { "与${charName}的对话" }).append("\n\n")
            append("> 角色：").append(charName).append("　·　导出时间：").append(time).append("\n\n---\n\n")
            if (chat.messages.isEmpty()) {
                append("*（空对话）*\n")
                return@buildString
            }
            for (m in chat.messages) {
                val content = m.content.trim()
                if (content.isEmpty() && m.error == null) continue
                if (m.role == "assistant") {
                    append("**").append(charName).append("**\n\n")
                    if (m.reasoning.isNotBlank()) {
                        append("<details>\n<summary>思考过程</summary>\n\n")
                        append(m.reasoning.trim()).append("\n\n</details>\n\n")
                    }
                    if (content.isNotEmpty()) append(content).append("\n\n")
                    if (m.error != null) append("*（生成失败：").append(m.error).append("）*\n\n")
                } else {
                    append("**").append(userName).append("**\n\n")
                    append(content).append("\n\n")
                }
                append("---\n\n")
            }
        }.trimEnd() + "\n"
    }

    fun characterToJson(character: Character): String = CardParser.exportJson(character)

    fun characterShareFileName(character: Character): String = CardParser.safeFileName(character.name) + ".json"
}