package com.xuyu.chat.data

import android.content.Context
import com.xuyu.chat.core.SampleData
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import java.io.File

data class Snapshot(
    val characters: List<Character>,
    val chats: List<Chat>,
    val profiles: List<ApiProfile>,
    val activeProfileId: String?,
    val settings: AppSettings
)

class AppRepository(context: Context) {
    private val root = File(context.filesDir, "xuyu")
    private val chatsDir = File(root, "chats")
    private val avatarsDir = File(root, "avatars")
    private val charactersFile = File(root, "characters.json")
    private val profilesFile = File(root, "profiles.json")
    private val settingsFile = File(root, "settings.json")

    init {
        root.mkdirs()
        chatsDir.mkdirs()
        avatarsDir.mkdirs()
    }

    fun load(): Snapshot {
        val firstRun = !settingsFile.exists() && !charactersFile.exists() && !profilesFile.exists()
        val settings = readSettings() ?: AppSettings()
        var characters = readCharacters()
        if (firstRun) {
            characters = SampleData.characters()
            saveCharacters(characters)
            saveSettings(settings)
        }

        val profilesResult = try {
            if (profilesFile.exists()) JsonStore.profilesFromJson(profilesFile.readText()) else emptyList<ApiProfile>() to null
        } catch (_: Exception) {
            emptyList<ApiProfile>() to null
        }
        var (profiles, activeId) = profilesResult
        if (activeId == null || profiles.none { it.id == activeId }) {
            activeId = profiles.firstOrNull()?.id
        }

        val chats = readChats()
        return Snapshot(characters, chats, profiles, activeId, settings)
    }

    private fun readCharacters(): List<Character> = try {
        if (charactersFile.exists()) JsonStore.charactersFromJson(charactersFile.readText()) else emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    private fun readSettings(): AppSettings? = try {
        if (settingsFile.exists()) JsonStore.settingsFromJson(settingsFile.readText()) else null
    } catch (_: Exception) {
        null
    }

    private fun readChats(): List<Chat> {
        val files = chatsDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { f ->
            try {
                JsonStore.chatFromJson(f.readText())
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.updatedAt }
    }

    @Synchronized
    fun saveCharacters(list: List<Character>) {
        writeAtomic(charactersFile, JsonStore.charactersToJson(list))
    }

    @Synchronized
    fun saveChat(chat: Chat) {
        writeAtomic(File(chatsDir, "${chat.id}.json"), JsonStore.chatToJson(chat))
    }

    @Synchronized
    fun deleteChat(chatId: String) {
        File(chatsDir, "$chatId.json").delete()
    }

    @Synchronized
    fun saveProfiles(list: List<ApiProfile>, activeId: String?) {
        writeAtomic(profilesFile, JsonStore.profilesToJson(list, activeId))
    }

    @Synchronized
    fun saveSettings(settings: AppSettings) {
        writeAtomic(settingsFile, JsonStore.settingsToJson(settings))
    }

    @Synchronized
    fun saveAvatar(characterId: String, bytes: ByteArray): String {
        val ext = when {
            bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
            bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
            bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" -> "webp"
            bytes.size >= 4 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
            else -> "img"
        }
        val file = File(avatarsDir, "$characterId.$ext")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    @Synchronized
    fun deleteAvatar(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val f = File(path)
            if (f.exists() && f.parentFile?.absolutePath == avatarsDir.absolutePath) f.delete()
        } catch (_: Exception) {
        }
    }

    /** Removes all user data and re-seeds the bundled sample characters. */
    @Synchronized
    fun resetAll() {
        root.deleteRecursively()
        root.mkdirs()
        chatsDir.mkdirs()
        avatarsDir.mkdirs()
        saveCharacters(SampleData.characters())
        saveSettings(AppSettings())
    }

    /** Deletes generated chat files that no longer belong to any character. */
    fun cleanupOrphanAvatars(validPaths: Set<String>) {
        avatarsDir.listFiles()?.forEach { f ->
            if (f.isFile && f.absolutePath !in validPaths) f.delete()
        }
    }

    private fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }
}