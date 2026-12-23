package com.xuyu.chat.ui

import android.app.Application
import android.util.Log
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xuyu.chat.core.CardParser
import com.xuyu.chat.core.ChoiceOption
import com.xuyu.chat.core.ChoiceParser
import com.xuyu.chat.core.MvuEngine
import com.xuyu.chat.core.PresetDefaults
import com.xuyu.chat.core.PromptBuilder
import com.xuyu.chat.core.StPreset
import com.xuyu.chat.core.StreamDelta
import com.xuyu.chat.core.TemplateEngine
import com.xuyu.chat.core.VariableScope
import com.xuyu.chat.core.VariableStore
import com.xuyu.chat.data.AppRepository
import com.xuyu.chat.data.ChatEngine
import com.xuyu.chat.data.Snapshot
import com.xuyu.chat.ui.components.TemplateHost
import com.xuyu.chat.model.ApiException
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.AppSettings
import com.xuyu.chat.model.CardParseException
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.DepthInjection
import com.xuyu.chat.model.MessageVariant
import com.xuyu.chat.model.PromptMessage
import com.xuyu.chat.model.PromptPayload
import com.xuyu.chat.model.ScriptButton
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.random.Random

sealed interface Route {
    data class ChatDetail(val chatId: String) : Route
    data class CharacterDetail(val characterId: String) : Route
    data class CharacterEdit(val characterId: String?) : Route
    data object ApiProfiles : Route
    data class ApiEdit(val profileId: String?) : Route
    data object PromptSettings : Route
    data object PresetSettings : Route
    data class PresetEdit(val presetId: String?) : Route
}

data class NavState(val tab: Int = 0, val stack: List<Route> = emptyList())

data class ConnectionTest(
    val profileId: String,
    val loading: Boolean = true,
    val ok: Boolean? = null,
    val message: String = ""
)

data class ModelFetchState(
    val profileId: String,
    val loading: Boolean = true,
    val models: List<String> = emptyList(),
    val error: String? = null
)

data class AppState(
    val loaded: Boolean = false,
    val characters: List<Character> = emptyList(),
    val chats: List<Chat> = emptyList(),
    val profiles: List<ApiProfile> = emptyList(),
    val activeProfileId: String? = null,
    val settings: AppSettings = AppSettings(),
    val nav: NavState = NavState(),
    val streamingChatId: String? = null,
    val streamingMessageId: String? = null,
    val drafts: Map<String, String> = emptyMap(),
    val connectionTest: ConnectionTest? = null,
    val modelFetch: ModelFetchState? = null,
    /** Buttons reported by card scripts, keyed by chat id then script id. Transient (reported when scripts run). */
    val scriptButtons: Map<String, Map<String, List<ScriptButton>>> = emptyMap(),
    /** Rendered results of ST-Prompt-Template EJS message templates, keyed by chat/message/content hash. Transient. */
    val templateOutputs: Map<String, String> = emptyMap(),
    /** Message id whose option block is being regenerated ("换一批"); transient. */
    val choiceRegeneratingFor: String? = null
) {
    val activeProfile: ApiProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

    fun character(id: String?): Character? = characters.firstOrNull { it.id == id }
    fun chat(id: String?): Chat? = chats.firstOrNull { it.id == id }

    fun presets(): List<ChatPreset> = settings.chatPresets.ifEmpty { PresetDefaults.builtins }

    fun defaultPreset(): ChatPreset = PresetDefaults.resolve(presets(), settings.activePresetId, null)

    fun presetFor(chat: Chat?): ChatPreset = PresetDefaults.resolve(presets(), settings.activePresetId, chat?.presetId)
}

sealed interface UiEvent {
    data class Notice(val text: String) : UiEvent
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = AppRepository(application)
    private val engine = ChatEngine()

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var streamJob: Job? = null
    private var choiceJob: Job? = null

    init {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                try {
                    repo.load()
                } catch (e: Exception) {
                    Snapshot(emptyList(), emptyList(), emptyList(), null, AppSettings())
                }
            }
            _state.update {
                it.copy(
                    loaded = true,
                    characters = snapshot.characters,
                    chats = snapshot.chats,
                    profiles = snapshot.profiles,
                    activeProfileId = snapshot.activeProfileId,
                    settings = snapshot.settings
                )
            }
        }
    }

    // ------------------------------------------------------------------ navigation

    fun selectTab(tab: Int) {
        _state.update { it.copy(nav = NavState(tab = tab)) }
    }

    fun push(route: Route) {
        _state.update { s ->
            if (s.nav.stack.lastOrNull() == route) s else s.copy(nav = s.nav.copy(stack = s.nav.stack + route))
        }
    }

    fun pop() {
        _state.update { s -> s.copy(nav = s.nav.copy(stack = s.nav.stack.dropLast(1))) }
    }

    fun backToTabs(tab: Int = _state.value.nav.tab) {
        _state.update { it.copy(nav = NavState(tab = tab)) }
    }

    // ------------------------------------------------------------------ helpers

    private fun notice(text: String) {
        _events.trySend(UiEvent.Notice(text))
    }

    private var lastTemplateNoticeAt = 0L

    /** 模板相关提示做 8 秒节流，避免刷新整屏消息时连续弹 Toast。 */
    private fun noticeThrottled(text: String) {
        val now = System.currentTimeMillis()
        if (now - lastTemplateNoticeAt < 8000L) return
        lastTemplateNoticeAt = now
        notice(text)
    }

    private fun persistChatAsync(chat: Chat) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveChat(chat) }
    }

    private fun persistCharactersAsync(list: List<Character>) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveCharacters(list) }
    }

    private fun persistProfilesAsync(list: List<ApiProfile>, activeId: String?) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveProfiles(list, activeId) }
    }

    private fun persistSettingsAsync(settings: AppSettings) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveSettings(settings) }
    }

    // ------------------------------------------------------------------ character import & CRUD

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val imported = mutableListOf<Character>()
                val errors = mutableListOf<String>()
                for (uri in uris.take(20)) {
                    val name = queryDisplayName(uri)
                    try {
                        val bytes = resolver.openInputStream(uri)?.use { readLimited(it) }
                            ?: throw CardParseException("无法读取文件")
                        val parsed = CardParser.parse(name, bytes)
                        var character = parsed.character
                        parsed.avatarBytes?.let { avatar ->
                            character = character.copy(avatarFile = repo.saveAvatar(character.id, avatar))
                        }
                        imported.add(character)
                    } catch (e: CardParseException) {
                        errors.add("$name：${e.message}")
                    } catch (e: Exception) {
                        errors.add("$name：${e.message ?: "读取失败"}")
                    }
                }
                imported to errors
            }
            val imported = result.first
            val errors = result.second
            if (imported.isNotEmpty()) {
                val chars = imported + _state.value.characters
                _state.update { it.copy(characters = chars) }
                persistCharactersAsync(chars)
                val names = imported.take(3).joinToString("、") { "「${it.name}」" } + if (imported.size > 3) " 等" else ""
                notice("已导入 ${imported.size} 张角色卡：$names")
            }
            if (errors.isNotEmpty()) {
                val extra = if (imported.isNotEmpty()) "；${errors.size} 个失败：" else ""
                notice("导入失败$extra${errors.first()}")
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        var name: String? = null
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx)
                }
            }
        } catch (_: Exception) {
        }
        return name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "character.png"
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        val limit = 32 * 1024 * 1024
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            total += r
            if (total > limit) throw CardParseException("文件过大（超过 32MB）")
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }

    fun saveCharacter(character: Character, closeEditor: Boolean = true) {
        val now = System.currentTimeMillis()
        val clean = character.copy(
            name = character.name.trim().ifBlank { "未命名角色" },
            updatedAt = now,
            createdAt = if (character.createdAt <= 0L) now else character.createdAt
        )
        val list = _state.value.characters.toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(0, clean)
        _state.update { s ->
            val stack = if (closeEditor && s.nav.stack.lastOrNull() is Route.CharacterEdit) s.nav.stack.dropLast(1) else s.nav.stack
            s.copy(characters = list, nav = s.nav.copy(stack = stack))
        }
        persistCharactersAsync(list)
        notice("角色「${clean.name}」已保存")
    }

    fun deleteCharacter(characterId: String) {
        val s = _state.value
        val character = s.character(characterId) ?: return
        val doomedChats = s.chats.filter { it.characterId == characterId }
        if (doomedChats.any { it.id == s.streamingChatId }) stopGenerating()
        val remainingChats = s.chats.filter { it.characterId != characterId }
        val remainingChars = s.characters.filter { it.id != characterId }
        _state.update { st ->
            val newStack = st.nav.stack.filterNot { route ->
                when (route) {
                    is Route.CharacterDetail -> route.characterId == characterId
                    is Route.CharacterEdit -> route.characterId == characterId
                    is Route.ChatDetail -> doomedChats.any { it.id == route.chatId }
                    else -> false
                }
            }
            st.copy(characters = remainingChars, chats = remainingChats, nav = st.nav.copy(stack = newStack))
        }
        persistCharactersAsync(remainingChars)
        viewModelScope.launch(Dispatchers.IO) {
            doomedChats.forEach { repo.deleteChat(it.id) }
            repo.deleteAvatar(character.avatarFile)
        }
        notice("已删除角色「${character.name}」")
    }

    // ------------------------------------------------------------------ chat management

    fun openOrCreateChat(characterId: String) {
        val s = _state.value
        val existing = s.chats.filter { it.characterId == characterId }.maxByOrNull { it.updatedAt }
        if (existing != null) {
            openChat(existing.id)
        } else {
            createChat(characterId)
        }
    }

    fun openChat(chatId: String) {
        if (_state.value.chat(chatId) == null) return
        _state.update { it.copy(nav = NavState(tab = 0, stack = listOf(Route.ChatDetail(chatId)))) }
    }

    fun createChat(characterId: String) {
        val s = _state.value
        val character = s.character(characterId) ?: return
        val now = System.currentTimeMillis()
        val variants = character.greetingVariants
        val greetingIdx = if (variants.size > 1) Random.nextInt(variants.size) else 0
        val greeting = ChatMessage(
            role = "assistant",
            variants = variants.map { MessageVariant(content = it) },
            variantIndex = greetingIdx,
            timestamp = now,
            isGreeting = true
        )
        val chat = Chat(
            characterId = characterId,
            title = "与${character.name}的对话",
            messages = listOf(greeting),
            createdAt = now,
            updatedAt = now,
            customTitle = false
        )
        _state.update { st ->
            st.copy(
                chats = listOf(chat) + st.chats,
                nav = NavState(tab = 0, stack = listOf(Route.ChatDetail(chat.id)))
            )
        }
        persistChatAsync(chat)
    }

    fun switchChat(chatId: String) {
        if (_state.value.chat(chatId) == null) return
        _state.update { it.copy(nav = NavState(tab = 0, stack = listOf(Route.ChatDetail(chatId)))) }
    }

    fun renameChat(chatId: String, title: String) {
        val clean = title.trim().ifBlank { "未命名对话" }
        mutateChat(chatId) { it.copy(title = clean.take(60), customTitle = true, updatedAt = System.currentTimeMillis()) }
    }

    fun deleteChat(chatId: String) {
        val s = _state.value
        if (s.streamingChatId == chatId) stopGenerating()
        val remaining = s.chats.filter { it.id != chatId }
        _state.update { st ->
            val stack = st.nav.stack.filterNot { it is Route.ChatDetail && it.chatId == chatId }
            st.copy(chats = remaining, nav = st.nav.copy(stack = stack), drafts = st.drafts - chatId)
        }
        viewModelScope.launch(Dispatchers.IO) { repo.deleteChat(chatId) }
        notice("对话已删除")
    }

    fun clearChat(chatId: String) {
        val s = _state.value
        if (s.streamingChatId == chatId) stopGenerating()
        val chat = s.chat(chatId) ?: return
        val character = s.character(chat.characterId)
        val greeting = if (character != null) {
            val variants = character.greetingVariants
            ChatMessage(
                role = "assistant",
                variants = variants.map { MessageVariant(content = it) },
                variantIndex = 0,
                timestamp = System.currentTimeMillis(),
                isGreeting = true
            )
        } else null
        mutateChat(chatId) { c ->
            c.copy(
                messages = listOfNotNull(greeting),
                title = if (c.customTitle) c.title else "与${character?.name ?: "角色"}的对话",
                updatedAt = System.currentTimeMillis()
            )
        }
        notice("已清空对话，回到开场白")
    }

    fun setDraft(chatId: String, text: String) {
        _state.update { s ->
            val current = s.drafts[chatId].orEmpty()
            if (current == text) s else s.copy(drafts = s.drafts + (chatId to text))
        }
    }

    fun swipeMessage(chatId: String, messageId: String, delta: Int) {
        if (_state.value.streamingMessageId == messageId) return
        mutateChat(chatId) { chat ->
            val msgs = chat.messages.map { m ->
                if (m.id != messageId) m else {
                    val next = (m.variantIndex + delta).coerceIn(0, (m.variants.size - 1).coerceAtLeast(0))
                    m.copy(variantIndex = next)
                }
            }
            chat.copy(messages = msgs, updatedAt = System.currentTimeMillis())
        }
    }

    fun editMessage(chatId: String, messageId: String, newContent: String) {
        val text = newContent.trim()
        if (text.isEmpty()) {
            notice("消息内容不能为空")
            return
        }
        mutateChat(chatId) { chat ->
            chat.copy(
                messages = chat.messages.map { m ->
                    if (m.id != messageId) m else m.withActive { it.copy(content = text, error = null) }
                },
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    fun deleteMessage(chatId: String, messageId: String) {
        if (_state.value.streamingMessageId == messageId) stopGenerating()
        if (_state.value.choiceRegeneratingFor == messageId) cancelChoiceRegeneration()
        mutateChat(chatId) { chat ->
            chat.copy(messages = chat.messages.filterNot { it.id == messageId }, updatedAt = System.currentTimeMillis())
        }
    }

    private fun mutateChat(chatId: String, persist: Boolean = true, transform: (Chat) -> Chat): Chat? {
        var updated: Chat? = null
        _state.update { s ->
            val idx = s.chats.indexOfFirst { it.id == chatId }
            if (idx < 0) return@update s
            val c = transform(s.chats[idx])
            updated = c
            val list = s.chats.toMutableList()
            list[idx] = c
            s.copy(chats = list)
        }
        if (persist) updated?.let { persistChatAsync(it) }
        return updated
    }

    // ------------------------------------------------------------------ generation

    /** Cancels an in-flight "换一批" option refresh and clears its transient indicator. */
    private fun cancelChoiceRegeneration() {
        choiceJob?.cancel()
        choiceJob = null
        if (_state.value.choiceRegeneratingFor != null) {
            _state.update { it.copy(choiceRegeneratingFor = null) }
        }
    }

    /** Sends the draft, or [overrideText] when a preset choice card is tapped (draft is then left untouched). */
    fun sendMessage(chatId: String, overrideText: String? = null) {
        val s = _state.value
        val text = (overrideText ?: s.drafts[chatId])?.trim().orEmpty()
        if (text.isEmpty()) return
        if (s.streamingChatId != null) {
            notice("还有回复正在生成，请稍候或先停止")
            return
        }
        val profile = s.activeProfile
        if (profile == null) {
            notice("请先添加并启用一个模型接口")
            push(Route.ApiEdit(null))
            return
        }
        val chat = s.chat(chatId) ?: return
        val character = s.character(chat.characterId) ?: run {
            notice("这个对话对应的角色已不存在")
            return
        }
        cancelChoiceRegeneration()
        val now = System.currentTimeMillis()
        val userMsg = ChatMessage(role = "user", variants = listOf(MessageVariant(content = text)), timestamp = now)
        val assistantMsg = ChatMessage(role = "assistant", variants = listOf(MessageVariant()), timestamp = now + 1)
        val hasUserMessage = chat.messages.any { it.role == "user" }
        val newTitle = if (!chat.customTitle && !hasUserMessage) {
            text.replace(Regex("\\s+"), " ").trim().take(20).ifBlank { chat.title }
        } else chat.title
        val updated = chat.copy(
            messages = chat.messages + userMsg + assistantMsg,
            title = newTitle,
            updatedAt = now
        )
        val preset = s.presetFor(chat)
        _state.update { st ->
            st.copy(
                chats = st.chats.map { if (it.id == chatId) updated else it },
                drafts = if (overrideText == null) st.drafts - chatId else st.drafts,
                streamingChatId = chatId,
                streamingMessageId = assistantMsg.id
            )
        }
        persistChatAsync(updated)
        launchGeneration(
            chatId = chatId,
            historyForPrompt = updated.messages.dropLast(1),
            targetMessageId = assistantMsg.id,
            profile = profile,
            character = character,
            settings = s.settings,
            preset = preset
        )
    }

    /** Sends a tapped choice from the message's trailing option cards as the next user message. */
    fun sendChoice(chatId: String, text: String) {
        val clean = text.trim()
        if (clean.isNotEmpty()) sendMessage(chatId, overrideText = clean)
    }

    /**
     * Regenerates only the trailing option cards of a finished assistant reply.
     * The reply body, heading/divider and any tail content are left untouched; only the option lines are replaced.
     */
    fun regenerateChoices(chatId: String, messageId: String) {
        val s = _state.value
        if (s.streamingChatId == chatId) {
            notice("回复还在生成中，请稍候")
            return
        }
        if (s.choiceRegeneratingFor != null) {
            notice("正在重新生成选项，请稍候")
            return
        }
        val chat = s.chat(chatId) ?: return
        val msgIdx = chat.messages.indexOfFirst { it.id == messageId }
        val msg = chat.messages.getOrNull(msgIdx) ?: return
        if (msg.role != "assistant" || msg.error != null) {
            notice("这条回复暂时不能刷新选项")
            return
        }
        val parsed = ChoiceParser.parse(msg.content)
        if (parsed.choices.isEmpty()) {
            notice("这条回复没有可以刷新的选项")
            return
        }
        val character = s.character(chat.characterId) ?: return
        val profile = s.activeProfile
        if (profile == null) {
            notice("请先添加并启用一个模型接口")
            push(Route.ApiEdit(null))
            return
        }
        val preset = s.presetFor(chat)
        val sampler = StPreset.applySampling(profile, preset.stPresetJson)
        val choiceProfile = sampler.copy(
            temperature = maxOf(sampler.temperature, 0.8).coerceAtMost(1.0),
            // Never squeeze reasoning models into a tiny budget: they may spend it all on thinking and return no content.
            maxTokens = sampler.maxTokens.coerceAtLeast(1024).coerceAtMost(4096)
        )
        val currentChat = _state.value.chat(chatId) ?: return
        val basePayload = PromptBuilder.buildChoiceRegeneration(
            character = character,
            historyBeforeReply = currentChat.messages.take(msgIdx),
            replyBody = parsed.body,
            oldChoices = parsed.choices,
            settings = s.settings,
            preset = preset
        )
        val oldTexts = parsed.choices.map { it.text.trim() }.toSet()
        _state.update { it.copy(choiceRegeneratingFor = messageId) }
        choiceJob = viewModelScope.launch {
            var error: String? = null
            var newChoices: List<ChoiceOption> = emptyList()
            var sameAsOld = false
            var lastRaw = ""
            try {
                var attemptPayload = basePayload
                for (attempt in 0 until 2) {
                    val attemptProfile = if (attempt == 0) choiceProfile else {
                        choiceProfile.copy(maxTokens = (choiceProfile.maxTokens * 2).coerceAtMost(8192))
                    }
                    val out = StringBuilder()
                    val result = engine.generate(attemptProfile, attemptPayload) { delta ->
                        if (delta.content.isNotEmpty()) out.append(delta.content)
                    }
                    val text = out.toString().ifBlank { result.content }
                    lastRaw = text
                    Log.w(
                        "XuyuChoices",
                        "option refresh attempt ${attempt + 1}: contentLen=${text.length}, " +
                            "reasoningLen=${result.reasoning.length}, preview=" +
                            text.replace(Regex("\\s+"), " ").take(180)
                    )
                    val parsedNew = ChoiceParser.parseOptions(text).take(3)
                    if (parsedNew.isNotEmpty()) {
                        newChoices = parsedNew
                        val different = parsedNew.map { it.text.trim() }.toSet() != oldTexts
                        // Prefer three fresh options; retry once if output was malformed, duplicated or incomplete.
                        if (different && (parsedNew.size >= 3 || attempt == 1)) break
                    }
                    if (attempt == 0) {
                        attemptPayload = basePayload.copy(
                            messages = basePayload.messages + PromptMessage(
                                "user",
                                "上一次的输出不符合要求。请不要输出思考过程、标题、解释或代码块，重新输出与当前选项明显不同的 3 个新选项，严格三行：\nA. …\nB. …\nC. …"
                            )
                        )
                    }
                }
                if (newChoices.isNotEmpty() && newChoices.map { it.text.trim() }.toSet() == oldTexts) {
                    sameAsOld = true
                    newChoices = emptyList()
                }
            } catch (_: CancellationException) {
                return@launch
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "生成失败，请稍后重试"
            }
            if (error != null) {
                notice("重新生成选项失败：$error")
            } else if (newChoices.isNotEmpty()) {
                var applied = false
                mutateChat(chatId) { current ->
                    val msgs = current.messages.map { m ->
                        if (m.id != messageId) m else {
                            val replaced = ChoiceParser.replaceChoices(m.content, newChoices)
                            if (replaced == null) m else {
                                applied = true
                                m.withActive { it.copy(content = replaced) }
                            }
                        }
                    }
                    if (applied) current.copy(messages = msgs, updatedAt = System.currentTimeMillis()) else current
                }
                if (applied) notice("已刷新选项") else notice("这条回复已经没有可替换的选项")
            } else {
                val preview = lastRaw.replace(Regex("\\s+"), " ").trim().take(24)
                when {
                    sameAsOld -> notice("模型返回的选项与当前选项相同，请再试一次")
                    lastRaw.isBlank() -> notice("模型没有返回选项内容（可能是输出上限不足），请重试")
                    preview.isNotBlank() -> notice("未识别到选项，模型返回：$preview")
                    else -> notice("模型返回的选项格式异常，请重试")
                }
            }
            _state.update { if (it.choiceRegeneratingFor == messageId) it.copy(choiceRegeneratingFor = null) else it }
            choiceJob = null
        }
    }

    // ------------------------------------------------------------------ chat presets

    fun regenerate(chatId: String) {
        val s = _state.value
        if (s.streamingChatId != null) {
            notice("还有回复正在生成，请稍候或先停止")
            return
        }
        val chat = s.chat(chatId) ?: return
        val character = s.character(chat.characterId) ?: return
        val profile = s.activeProfile
        if (profile == null) {
            notice("请先添加并启用一个模型接口")
            push(Route.ApiEdit(null))
            return
        }
        val last = chat.messages.lastOrNull()
        if (last == null) {
            notice("还没有消息可以重新生成")
            return
        }
        val now = System.currentTimeMillis()
        if (last.role == "assistant" && last.isGreeting) {
            if (last.variants.size > 1) {
                swipeMessage(chatId, last.id, 1)
            } else {
                notice("这张角色卡没有更多开场白，直接发消息开始故事吧")
            }
            return
        }

        cancelChoiceRegeneration()
        val updatedChat: Chat
        val targetId: String
        if (last.role == "assistant") {
            val isRetry = last.error != null && last.content.isBlank() && last.reasoning.isBlank()
            val updatedMsg = if (isRetry) {
                last.withActive { MessageVariant() }
            } else {
                last.copy(variants = last.variants + MessageVariant(), variantIndex = last.variants.size)
            }
            targetId = updatedMsg.id
            updatedChat = chat.copy(messages = chat.messages.dropLast(1) + updatedMsg, updatedAt = now)
        } else {
            val placeholder = ChatMessage(role = "assistant", variants = listOf(MessageVariant()), timestamp = now)
            targetId = placeholder.id
            updatedChat = chat.copy(messages = chat.messages + placeholder, updatedAt = now)
        }
        _state.update { st ->
            st.copy(
                chats = st.chats.map { if (it.id == chatId) updatedChat else it },
                streamingChatId = chatId,
                streamingMessageId = targetId
            )
        }
        persistChatAsync(updatedChat)
        launchGeneration(
            chatId = chatId,
            historyForPrompt = updatedChat.messages.dropLast(1),
            targetMessageId = targetId,
            profile = profile,
            character = character,
            settings = s.settings,
            preset = s.presetFor(chat)
        )
    }

    private fun launchGeneration(
        chatId: String,
        historyForPrompt: List<ChatMessage>,
        targetMessageId: String,
        profile: ApiProfile,
        character: Character,
        settings: AppSettings,
        preset: ChatPreset
    ) {
        val currentChat = _state.value.chat(chatId)
        val seededVarsJson = MvuEngine.variablesWithSeed(currentChat?.variablesJson, character)
        val vars = VariableScope(
            chat = VariableStore.parseObject(seededVarsJson),
            global = VariableStore.parseObject(settings.globalVariablesJson),
            character = VariableStore.merge(
                VariableStore.parseObject(character.helperVariablesJson),
                VariableStore.parseObject(currentChat?.characterVarsJson)
            )
        )
        // Imported SillyTavern presets can carry sampler parameters (temperature, top_p, max_tokens, context).
        val effectiveProfile = StPreset.applySampling(profile, preset.stPresetJson)
        val payload = PromptBuilder.build(character, historyForPrompt, settings, effectiveProfile, preset, vars)
        streamJob = viewModelScope.launch {
            var error: String? = null
            var stopped = false
            try {
                // ST-Prompt-Template: execute <% ... %> templates in the final prompt (and persist variables they set).
                val prepared = preparePayloadWithTemplates(payload, chatId, character, settings, effectiveProfile, currentChat, targetMessageId)
                engine.generate(effectiveProfile, prepared) { delta ->
                    applyDelta(chatId, targetMessageId, delta)
                }
            } catch (_: CancellationException) {
                stopped = true
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "生成失败，请稍后重试"
            }
            finalizeStreaming(chatId, targetMessageId, error, stopped)
        }
    }

    // ------------------------------------------------------------------ prompt templates (ST-Prompt-Template / EJS)

    private val templateInFlight = mutableSetOf<String>()

    /** Runs the EJS template host over every prompt text containing `<%`, returning a rewritten payload. */
    private suspend fun preparePayloadWithTemplates(
        payload: PromptPayload,
        chatId: String,
        character: Character,
        settings: AppSettings,
        profile: ApiProfile,
        chat: Chat?,
        targetMessageId: String
    ): PromptPayload {
        if (!settings.promptTemplateEnabled) return payload
        val hasAny = TemplateEngine.hasTemplate(payload.system) ||
            TemplateEngine.hasTemplate(payload.postHistoryInstructions) ||
            payload.depthInjections.any { TemplateEngine.hasTemplate(it.content) } ||
            payload.messages.any { TemplateEngine.hasTemplate(it.content) }
        if (!hasAny) return payload
        val req = TemplateEngine.baseRequest(
            "generate", chat, character, settings, profile,
            PromptBuilder.initialVariablesJson(character)
        )
        val items = mutableListOf<Pair<String, String>>()
        if (TemplateEngine.hasTemplate(payload.system)) items.add("s" to payload.system)
        if (TemplateEngine.hasTemplate(payload.postHistoryInstructions)) items.add("p" to payload.postHistoryInstructions)
        payload.depthInjections.forEachIndexed { i, d ->
            if (TemplateEngine.hasTemplate(d.content)) items.add("d$i" to d.content)
        }
        payload.messages.forEachIndexed { i, m ->
            if (TemplateEngine.hasTemplate(m.content)) items.add("m$i" to m.content)
        }
        TemplateEngine.addItems(req, items)
        var res: TemplateEngine.Result? = null
        for (attempt in 0 until 2) {
            val respText = TemplateHost.request(req.toString(), timeoutMs = if (attempt == 0) 12000 else 10000)
            res = respText?.let { TemplateEngine.parseResponse(it) }
            if (res != null) break
            delay(400)
        }
        val templateResult = res
        if (templateResult == null) {
            Log.w("XuyuTemplate", "prompt template host unavailable; generation continues with raw text")
            noticeThrottled("提示词模板引擎尚未就绪，本次未执行模板")
            return payload
        }
        templateResult.errors.values.firstOrNull()?.let { err ->
            Log.w("XuyuTemplate", "prompt template error: $err")
            noticeThrottled("提示词模板执行出错：${err.lineSequence().first().take(80)}")
        }
        applyTemplateVars(chatId, templateResult, targetMessageId)
        fun out(id: String, original: String): String = templateResult.outputs[id] ?: original
        return payload.copy(
            system = out("s", payload.system),
            postHistoryInstructions = out("p", payload.postHistoryInstructions),
            depthInjections = payload.depthInjections.mapIndexed { i, d ->
                if (TemplateEngine.hasTemplate(d.content)) DepthInjection(d.depth, out("d$i", d.content)) else d
            },
            messages = payload.messages.mapIndexed { i, m ->
                if (TemplateEngine.hasTemplate(m.content)) PromptMessage(m.role, out("m$i", m.content)) else m
            }
        )
    }

    /** Requests a render-phase evaluation for one displayed message; result lands in AppState.templateOutputs. */
    fun requestTemplateRender(
        chatId: String,
        cacheKey: String,
        floorIndex: Int,
        text: String,
        role: String,
        speakerName: String
    ) {
        val s0 = _state.value
        if (!s0.settings.promptTemplateEnabled || !TemplateEngine.hasTemplate(text)) return
        if (cacheKey in templateInFlight || s0.templateOutputs.containsKey(cacheKey)) return
        templateInFlight.add(cacheKey)
        viewModelScope.launch {
            try {
                val s = _state.value
                val chat = s.chat(chatId) ?: return@launch
                val character = s.character(chat.characterId) ?: return@launch
                val profile = s.activeProfile
                val req = TemplateEngine.buildRenderRequest(
                    chat = chat,
                    character = character,
                    settings = s.settings,
                    profile = profile,
                    floorIndex = floorIndex,
                    role = role,
                    speakerName = speakerName,
                    text = text,
                    isLast = floorIndex == chat.messages.lastIndex,
                    cacheKey = cacheKey
                )
                var res: TemplateEngine.Result? = null
                for (attempt in 0 until 2) {
                    val respText = TemplateHost.request(req.toString(), timeoutMs = if (attempt == 0) 12000 else 10000)
                    res = respText?.let { TemplateEngine.parseResponse(it) }
                    if (res != null) break
                    delay(400)
                }
                val templateResult = res
                if (templateResult == null) {
                    Log.w("XuyuTemplate", "message template render failed: host not ready or timed out")
                    noticeThrottled("消息中的提示词模板未能渲染（模板引擎未就绪或执行超时）")
                    return@launch
                }
                templateResult.errors[cacheKey]?.let { err ->
                    Log.w("XuyuTemplate", "message template error: $err")
                    noticeThrottled("提示词模板执行出错：${err.lineSequence().first().take(80)}")
                }
                applyTemplateVars(chatId, templateResult)
                val out = templateResult.outputs[cacheKey] ?: text
                _state.update { st ->
                    val m = (if (st.templateOutputs.size > 400) mutableMapOf() else st.templateOutputs.toMutableMap())
                    m[cacheKey] = out
                    st.copy(templateOutputs = m)
                }
            } catch (_: CancellationException) {
                // 页面退出或任务取消时无需处理
            } finally {
                templateInFlight.remove(cacheKey)
            }
        }
    }

    /** Writes variable changes reported by the template host back into settings / chat / message floor data. */
    private fun applyTemplateVars(chatId: String, res: TemplateEngine.Result, targetMessageId: String? = null) {
        res.globalJson?.let { json ->
            updateSettings { s -> if (s.globalVariablesJson == json) s else s.copy(globalVariablesJson = json) }
        }
        val chat = _state.value.chat(chatId) ?: return
        val localChanged = res.localJson != null && res.localJson != chat.variablesJson
        val pending = res.messageVars["-1"]
        var messageChanged = false
        val newMessages = if (res.messageVars.isEmpty() && pending == null) chat.messages else chat.messages.mapIndexed { idx, m ->
            val floorData = res.messageVars[idx.toString()]
            val pendingData = if (pending != null && idx == chat.messages.lastIndex &&
                (targetMessageId == null || targetMessageId == m.id || m.role != "user")
            ) pending else null
            val data = pendingData ?: floorData
            if (data != null && data != m.dataJson) {
                messageChanged = true
                m.copy(dataJson = data)
            } else {
                m
            }
        }
        if (localChanged || messageChanged) {
            val newChat = chat.copy(
                variablesJson = res.localJson ?: chat.variablesJson,
                messages = newMessages
            )
            mutateChat(chatId) { newChat }
        }
    }

    private fun applyDelta(chatId: String, messageId: String, delta: StreamDelta) {
        if (delta.content.isEmpty() && delta.reasoning.isEmpty()) return
        _state.update { s ->
            val chatIdx = s.chats.indexOfFirst { it.id == chatId }
            if (chatIdx < 0) return@update s
            val chat = s.chats[chatIdx]
            val msgIdx = chat.messages.indexOfFirst { it.id == messageId }
            if (msgIdx < 0) return@update s
            val msg = chat.messages[msgIdx]
            val newMsg = msg.withActive { v ->
                v.copy(content = v.content + delta.content, reasoning = v.reasoning + delta.reasoning)
            }
            val newMsgs = chat.messages.toMutableList().also { it[msgIdx] = newMsg }
            val newChat = chat.copy(messages = newMsgs, updatedAt = System.currentTimeMillis())
            val newChats = s.chats.toMutableList().also { it[chatIdx] = newChat }
            s.copy(chats = newChats)
        }
    }

    /**
     * 结算一个对话里已有的 MVU 协议块（旧版本保存的历史消息、开场白里的 <VariableInsert>/<UpdateVariable>）：
     * 按顺序应用变量更新、把协议块从消息正文中移除，并把结果写回聊天变量与楼层 data。幂等，可重复调用。
     */
    fun settleMvu(chatId: String) {
        val s = _state.value
        val chat = s.chat(chatId) ?: return
        val character = s.character(chat.characterId)
        val hasBlocks = chat.messages.any { it.role == "assistant" && MvuEngine.needsCleanup(it.content) }
        val needsSeed = MvuEngine.seedChanged(chat.variablesJson, character)
        if (!hasBlocks && !needsSeed) return
        var processedAny = false
        var newVars = MvuEngine.variablesWithSeed(chat.variablesJson, character)
        if (newVars != chat.variablesJson) processedAny = true
        val msgs = chat.messages.map { m ->
            if (m.role != "assistant") return@map m
            val active = m.active
            val out = MvuEngine.process(active.content, newVars, character)
            if (out.errors.isNotEmpty()) {
                Log.w("XuyuMvu", "variable protocol errors: " + out.errors.joinToString("; ").take(300))
            }
            if (out.changed) {
                newVars = out.variablesJson
                processedAny = true
            }
            var nm = m
            if (out.changed) {
                val existingData = if (out.applied > 0) m.dataJson else {
                    // 仅初始化变量时也把 stat_data 挂到当前生效楼层
                    if (m.id == chat.messages.lastOrNull { it.role == "assistant" }?.id) m.dataJson else ""
                }
                val data = if (existingData.isNotEmpty() || out.applied > 0) MvuEngine.messageDataJson(newVars, existingData) else null
                if (data != null) nm = nm.copy(dataJson = data)
            }
            if (out.text != active.content) {
                nm = nm.withActive { it.copy(content = out.text) }
            }
            nm
        }
        if (!processedAny) return
        mutateChat(chatId) { c ->
            c.copy(messages = msgs, variablesJson = newVars, updatedAt = System.currentTimeMillis())
        }
        Log.i("XuyuMvu", "settled MVU history for chat $chatId")
    }

    private fun finalizeStreaming(chatId: String, messageId: String, error: String?, stopped: Boolean) {
        var chatToPersist: Chat? = null
        _state.update { s ->
            val chatIdx = s.chats.indexOfFirst { it.id == chatId }
            if (chatIdx < 0) {
                return@update s.copy(
                    streamingChatId = if (s.streamingChatId == chatId) null else s.streamingChatId,
                    streamingMessageId = if (s.streamingChatId == chatId) null else s.streamingMessageId
                )
            }
            val chat = s.chats[chatIdx]
            val msgIdx = chat.messages.indexOfFirst { it.id == messageId }
            var newChat = chat
            if (msgIdx >= 0) {
                val msg = chat.messages[msgIdx]
                val active = msg.active
                var newMsg = msg
                if (error != null) {
                    newMsg = msg.withActive { it.copy(error = error) }
                } else if (stopped && active.content.isBlank() && active.reasoning.isBlank()) {
                    newMsg = msg.withActive { it.copy(error = "已停止生成") }
                }
                // 解析并应用 MVU / MagVarUpdate 变量协议块（<VariableInsert>/<UpdateVariable> 等），同时从正文中隐藏
                var newVariablesJson: String? = null
                if (msg.role == "assistant" && active.content.isNotBlank() && MvuEngine.needsCleanup(active.content)) {
                    val character = s.characters.firstOrNull { it.id == chat.characterId }
                    val processed = MvuEngine.process(active.content, chat.variablesJson, character)
                    if (processed.errors.isNotEmpty()) {
                        Log.w("XuyuMvu", "variable protocol errors: " + processed.errors.joinToString("; ").take(300))
                    }
                    if (processed.changed) {
                        Log.i("XuyuMvu", "applied " + processed.applied + " variable block(s) on floor $msgIdx")
                        newVariablesJson = processed.variablesJson
                        val data = MvuEngine.messageDataJson(processed.variablesJson, msg.dataJson)
                        if (data != null) newMsg = newMsg.copy(dataJson = data)
                    }
                    if (processed.text != active.content) {
                        newMsg = newMsg.withActive { it.copy(content = processed.text) }
                    }
                }
                if (newMsg != msg || newVariablesJson != null) {
                    val msgs = chat.messages.toMutableList().also { it[msgIdx] = newMsg }
                    newChat = chat.copy(
                        messages = msgs,
                        variablesJson = newVariablesJson ?: chat.variablesJson,
                        updatedAt = System.currentTimeMillis()
                    )
                }
            }
            chatToPersist = newChat
            val chats = s.chats.toMutableList().also { it[chatIdx] = newChat }
            val clearIds = s.streamingChatId == chatId
            s.copy(
                chats = chats,
                streamingChatId = if (clearIds) null else s.streamingChatId,
                streamingMessageId = if (clearIds) null else s.streamingMessageId
            )
        }
        chatToPersist?.let { persistChatAsync(it) }
        streamJob = null
    }

    fun stopGenerating() {
        streamJob?.cancel()
        cancelChoiceRegeneration()
    }

    // ------------------------------------------------------------------ API profiles

    fun saveProfile(profile: ApiProfile) {
        val clean = profile.copy(
            name = profile.name.trim().ifBlank { "未命名接口" },
            baseUrl = profile.baseUrl.trim(),
            apiKey = profile.apiKey.trim(),
            model = profile.model.trim()
        )
        val s = _state.value
        val list = s.profiles.toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(clean)
        val activeId = if (s.activeProfileId == null || s.profiles.none { it.id == s.activeProfileId }) clean.id else s.activeProfileId
        _state.update { it.copy(profiles = list, activeProfileId = activeId) }
        persistProfilesAsync(list, activeId)
        notice("接口「${clean.name}」已保存")
    }

    fun deleteProfile(profileId: String) {
        val s = _state.value
        val list = s.profiles.filterNot { it.id == profileId }
        val activeId = if (s.activeProfileId == profileId) list.firstOrNull()?.id else s.activeProfileId
        _state.update {
            it.copy(
                profiles = list,
                activeProfileId = activeId,
                connectionTest = if (it.connectionTest?.profileId == profileId) null else it.connectionTest,
                modelFetch = if (it.modelFetch?.profileId == profileId) null else it.modelFetch
            )
        }
        persistProfilesAsync(list, activeId)
        notice("接口已删除")
    }

    fun setActiveProfile(profileId: String) {
        val s = _state.value
        if (s.profiles.none { it.id == profileId }) return
        _state.update { it.copy(activeProfileId = profileId) }
        persistProfilesAsync(s.profiles, profileId)
        val p = s.profiles.firstOrNull { it.id == profileId }
        if (p != null) notice("已切换到「${p.name}」")
    }

    fun testConnection(profile: ApiProfile) {
        if (_state.value.connectionTest?.loading == true && _state.value.connectionTest?.profileId == profile.id) return
        _state.update { it.copy(connectionTest = ConnectionTest(profile.id, loading = true)) }
        viewModelScope.launch {
            val result = try {
                val models = engine.fetchModels(profile)
                val ok = models.isNotEmpty()
                ConnectionTest(
                    profile.id, loading = false, ok = ok,
                    message = if (ok) "连接成功，发现 ${models.size} 个可用模型" else "连接成功，但列表为空，可手动填写模型名"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ConnectionTest(profile.id, loading = false, ok = false, message = e.message ?: "连接失败")
            }
            _state.update { if (it.connectionTest?.profileId == profile.id) it.copy(connectionTest = result) else it }
        }
    }

    fun fetchModels(profile: ApiProfile) {
        _state.update { it.copy(modelFetch = ModelFetchState(profile.id, loading = true)) }
        viewModelScope.launch {
            val result = try {
                val models = engine.fetchModels(profile)
                ModelFetchState(profile.id, loading = false, models = models)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ModelFetchState(profile.id, loading = false, error = e.message ?: "获取模型失败")
            }
            _state.update { if (it.modelFetch?.profileId == profile.id) it.copy(modelFetch = result) else it }
        }
    }

    fun clearTransientApiState() {
        _state.update { it.copy(connectionTest = null, modelFetch = null) }
    }

    // ------------------------------------------------------------------ chat presets

    /** Sets this chat's own preset, or null to follow the global default again. */
    fun setChatPreset(chatId: String, presetId: String?) {
        val s = _state.value
        val presets = s.presets()
        if (presetId != null && presets.none { it.id == presetId }) return
        val current = s.chat(chatId) ?: return
        if (current.presetId == presetId) return
        mutateChat(chatId) { it.copy(presetId = presetId) }
        val label = presetId?.let { id -> presets.firstOrNull { it.id == id }?.name }
            ?: "跟随默认（${PresetDefaults.resolve(presets, s.settings.activePresetId, null).name}）"
        notice("已切换预设：$label")
    }

    /** Imports one or more SillyTavern Chat Completion preset JSON files, activating each imported preset. */
    fun importPresetUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val imported = mutableListOf<ChatPreset>()
                val errors = mutableListOf<String>()
                for (uri in uris.take(10)) {
                    val fileName = queryDisplayName(uri)
                    try {
                        val bytes = resolver.openInputStream(uri)?.use { readLimited(it) }
                            ?: throw CardParseException("无法读取文件")
                        if (bytes.size > 4 * 1024 * 1024) throw CardParseException("预设文件过大（超过 4MB）")
                        val raw = bytes.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF")
                        if (StPreset.parse(raw) == null) {
                            throw CardParseException("不是有效的酒馆 Chat Completion 预设（需要 prompts 提示词数组）")
                        }
                        val fallbackName = fileName.substringBeforeLast('.').trim().ifBlank { "酒馆预设" }
                        val name = (StPreset.displayName(raw) ?: fallbackName).take(24)
                        imported.add(
                            ChatPreset(
                                name = name,
                                description = "从酒馆导入的 Chat Completion 预设，保留提示词条目、顺序与采样参数",
                                choicesEnabled = false,
                                stPresetJson = raw
                            )
                        )
                    } catch (e: Exception) {
                        errors.add("$fileName：${e.message ?: "读取失败"}")
                    }
                }
                imported to errors
            }
            val imported = result.first
            val errors = result.second
            if (imported.isNotEmpty()) {
                val s = _state.value
                val existing = s.presets().toMutableList()
                var lastId = s.settings.activePresetId
                for (preset in imported) {
                    var candidate = preset
                    var suffix = 2
                    val base = preset.name.take(22)
                    while (existing.any { it.name == candidate.name }) {
                        candidate = candidate.copy(name = "$base $suffix".take(24))
                        suffix++
                    }
                    existing.add(candidate)
                    lastId = candidate.id
                }
                updateSettings { it.copy(chatPresets = existing, activePresetId = lastId) }
                val names = imported.take(3).joinToString("、") { "「${it.name}」" } + if (imported.size > 3) " 等" else ""
                notice("已导入 ${imported.size} 个酒馆预设：$names，并设为默认预设")
            }
            if (errors.isNotEmpty()) {
                val extra = if (imported.isNotEmpty()) "；${errors.size} 个失败：" else ""
                notice("预设导入失败$extra${errors.first()}")
            }
        }
    }

    fun savePreset(preset: ChatPreset) {
        val clean = preset.copy(
            name = preset.name.trim().ifBlank { "未命名预设" }.take(24),
            description = preset.description.trim().take(120),
            formatPrompt = preset.formatPrompt.trim()
        )
        val s = _state.value
        val list = s.presets().toMutableList()
        val idx = list.indexOfFirst { it.id == clean.id }
        if (idx >= 0) list[idx] = clean else list.add(clean)
        val activeId = if (list.none { it.id == s.settings.activePresetId }) clean.id else s.settings.activePresetId
        updateSettings { it.copy(chatPresets = list, activePresetId = activeId) }
        notice("预设「${clean.name}」已保存")
    }

    /** Deletes a preset; chats pinned to it fall back to the global default. Returns false when it was the last one. */
    fun deletePreset(presetId: String): Boolean {
        val s = _state.value
        val presets = s.presets()
        if (presets.size <= 1) {
            notice("至少需要保留一个预设")
            return false
        }
        if (presets.none { it.id == presetId }) return false
        val remaining = presets.filterNot { it.id == presetId }
        val activeId = if (s.settings.activePresetId == presetId) remaining.first().id else s.settings.activePresetId
        updateSettings { it.copy(chatPresets = remaining, activePresetId = activeId) }
        val affected = s.chats.filter { it.presetId == presetId }
        if (affected.isNotEmpty()) {
            _state.update { st ->
                st.copy(chats = st.chats.map { c -> if (c.presetId == presetId) c.copy(presetId = null) else c })
            }
            affected.forEach { persistChatAsync(it.copy(presetId = null)) }
        }
        notice("预设已删除")
        return true
    }

    fun setDefaultPreset(presetId: String) {
        val s = _state.value
        val preset = s.presets().firstOrNull { it.id == presetId } ?: return
        if (s.settings.activePresetId == presetId) return
        updateSettings { it.copy(activePresetId = presetId) }
        notice("已将「${preset.name}」设为默认预设")
    }

    fun resetPresets() {
        val s = _state.value
        updateSettings {
            it.copy(chatPresets = PresetDefaults.builtins, activePresetId = PresetDefaults.DEFAULT_ID)
        }
        val validIds = PresetDefaults.builtins.map { it.id }.toSet()
        val stale = s.chats.filter { c -> val pid = c.presetId; pid != null && pid !in validIds }
        if (stale.isNotEmpty()) {
            _state.update { st ->
                st.copy(chats = st.chats.map { c ->
                    val pid = c.presetId
                    if (pid != null && pid !in validIds) c.copy(presetId = null) else c
                })
            }
            stale.forEach { persistChatAsync(it.copy(presetId = null)) }
        }
        notice("已恢复内置预设")
    }

    // ------------------------------------------------------------------ card frontend bridge

    private fun resolveFloor(chat: Chat, raw: Int): Int {
        val size = chat.messages.size
        return if (raw < 0) size + raw else raw
    }

    private fun quote(s: String): String = JSONObject.quote(s)

    /**
     * Executes one message posted by a card HTML frontend or card script (see assets/xuyu-shim.js).
     * Returns (ok, valueJson) where valueJson is a JSON literal handed back to the JS promise.
     */
    fun handleFrontendOp(chatId: String, msg: JSONObject): Pair<Boolean, String> {
        val op = msg.optString("op")
        return try {
            when (op) {
                "vars.replace" -> frontendReplaceVariables(chatId, msg)
                "messages.set" -> frontendSetMessages(chatId, msg)
                "messages.create" -> frontendCreateMessages(chatId, msg)
                "messages.delete" -> frontendDeleteMessages(chatId, msg)
                "script.buttons" -> frontendScriptButtons(chatId, msg)
                "chat.send" -> {
                    val text = msg.optString("text").trim()
                    if (text.isEmpty()) true to quote("空消息未发送")
                    else {
                        sendMessage(chatId, overrideText = text)
                        true to "null"
                    }
                }
                "chat.regenerate" -> {
                    regenerate(chatId)
                    true to "null"
                }
                "chat.stop" -> {
                    stopGenerating()
                    true to "null"
                }
                else -> false to quote("不支持的操作：$op")
            }
        } catch (e: Exception) {
            false to quote(e.message ?: "操作失败")
        }
    }

    private fun frontendReplaceVariables(chatId: String, msg: JSONObject): Pair<Boolean, String> {
        val type = msg.optString("type", "chat")
        val value = msg.optJSONObject("value") ?: JSONObject()
        when (type) {
            "chat" -> {
                if (mutateChat(chatId) { it.copy(variablesJson = value.toString()) } == null) return false to quote("对话不存在")
            }
            "character" -> {
                if (mutateChat(chatId) { it.copy(characterVarsJson = value.toString()) } == null) return false to quote("对话不存在")
            }
            "global" -> updateSettings { it.copy(globalVariablesJson = value.toString()) }
            "script" -> {
                val sid = msg.optString("script_id")
                if (sid.isBlank()) return false to quote("缺少脚本 ID")
                var ok = false
                mutateChat(chatId) { chat ->
                    val root = VariableStore.parseObject(chat.scriptVarsJson)
                    root.put(sid, value)
                    ok = true
                    chat.copy(scriptVarsJson = root.toString())
                }
                if (!ok) return false to quote("对话不存在")
            }
            "message" -> {
                val chat = _state.value.chat(chatId) ?: return false to quote("对话不存在")
                val index = resolveFloor(chat, msg.optInt("message_id", -1))
                if (index !in chat.messages.indices) return false to quote("楼层不存在")
                mutateChat(chatId) { c ->
                    val list = c.messages.toMutableList()
                    list[index] = list[index].copy(dataJson = value.toString())
                    var varsJson = c.variablesJson
                    val stat = value.optJSONObject("stat_data")
                    if (stat != null) {
                        val root = VariableStore.parseObject(c.variablesJson)
                        root.put("stat_data", stat)
                        value.optJSONObject("display_data")?.let { root.put("display_data", it) }
                        if (!root.has("initialized_lorebooks")) root.put("initialized_lorebooks", true)
                        varsJson = root.toString()
                    }
                    c.copy(messages = list, variablesJson = varsJson)
                }
            }
            else -> return false to quote("不支持的变量作用域：$type")
        }
        return true to "null"
    }

    private fun frontendSetMessages(chatId: String, msg: JSONObject): Pair<Boolean, String> {
        val items = msg.optJSONArray("items") ?: return true to "0"
        var changed = 0
        val updated = mutateChat(chatId) { chat ->
            val list = chat.messages.toMutableList()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val index = resolveFloor(chat, item.optInt("message_id", -1))
                if (index !in list.indices) continue
                var m = list[index]
                if (item.has("swipes")) {
                    val swipes = item.optJSONArray("swipes")
                    if (swipes != null) {
                        val variants = (0 until swipes.length()).map { MessageVariant(content = swipes.optString(it)) }.ifEmpty { listOf(MessageVariant()) }
                        m = m.copy(variants = variants, variantIndex = m.variantIndex.coerceIn(0, variants.size - 1))
                    }
                }
                if (item.has("message")) {
                    val text = item.optString("message")
                    m = m.withActive { it.copy(content = text) }
                }
                if (item.has("swipe_id")) {
                    m = m.copy(variantIndex = item.optInt("swipe_id", 0).coerceIn(0, (m.variants.size - 1).coerceAtLeast(0)))
                }
                if (item.has("data")) {
                    item.optJSONObject("data")?.let { d -> m = m.copy(dataJson = d.toString()) }
                }
                list[index] = m
                changed++
            }
            chat.copy(messages = list, updatedAt = System.currentTimeMillis())
        }
        if (updated == null) return false to quote("对话不存在")
        return true to changed.toString()
    }

    private fun frontendCreateMessages(chatId: String, msg: JSONObject): Pair<Boolean, String> {
        val items = msg.optJSONArray("items") ?: return true to "[]"
        val created = mutableListOf<String>()
        val updated = mutateChat(chatId) { chat ->
            val list = chat.messages.toMutableList()
            val pos = msg.opt("position")
            val insertAt = when (pos) {
                is Number -> resolveFloor(chat, pos.toInt()).coerceIn(0, list.size)
                is String -> if (pos.trim().toIntOrNull() != null) resolveFloor(chat, pos.trim().toInt()).coerceIn(0, list.size) else list.size
                else -> list.size
            }
            val fresh = mutableListOf<ChatMessage>()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val role = if (item.optString("role") == "user") "user" else "assistant"
                val data = item.optJSONObject("data") ?: JSONObject()
                val m = ChatMessage(
                    role = role,
                    variants = listOf(MessageVariant(content = item.optString("message"))),
                    dataJson = data.toString()
                )
                fresh.add(m)
                created.add(m.id)
            }
            list.addAll(insertAt, fresh)
            chat.copy(messages = list, updatedAt = System.currentTimeMillis())
        }
        if (updated == null) return false to quote("对话不存在")
        return true to JSONArray(created).toString()
    }

    private fun frontendDeleteMessages(chatId: String, msg: JSONObject): Pair<Boolean, String> {
        val ids = msg.optJSONArray("ids") ?: return true to "null"
        val updated = mutateChat(chatId) { chat ->
            val doomed = (0 until ids.length()).map { resolveFloor(chat, ids.optInt(it)) }.toSet()
            chat.copy(messages = chat.messages.filterIndexed { index, _ -> index !in doomed }, updatedAt = System.currentTimeMillis())
        }
        if (updated == null) return false to quote("对话不存在")
        return true to "null"
    }

    private fun frontendScriptButtons(chatId: String, msg: JSONObject): Pair<Boolean, String> {
        val sid = msg.optString("scriptId")
        val arr = msg.optJSONArray("buttons") ?: JSONArray()
        val list = mutableListOf<ScriptButton>()
        for (i in 0 until arr.length()) {
            val b = arr.optJSONObject(i) ?: continue
            val name = b.optString("name")
            if (name.isNotBlank()) list.add(ScriptButton(name, b.optBoolean("visible", true)))
        }
        if (sid.isNotBlank()) {
            _state.update { st ->
                val forChat = st.scriptButtons[chatId] ?: emptyMap()
                st.copy(scriptButtons = st.scriptButtons + (chatId to (forChat + (sid to list))))
            }
        }
        return true to "null"
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        var updated: AppSettings? = null
        _state.update { s ->
            val next = transform(s.settings)
            updated = next
            s.copy(settings = next)
        }
        updated?.let { persistSettingsAsync(it) }
    }

    fun resetAllData() {
        stopGenerating()
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                repo.resetAll()
                repo.load()
            }
            _state.update {
                AppState(
                    loaded = true,
                    characters = snapshot.characters,
                    chats = snapshot.chats,
                    profiles = snapshot.profiles,
                    activeProfileId = snapshot.activeProfileId,
                    settings = snapshot.settings
                )
            }
            notice("已重置全部数据，并恢复到初始示例角色")
        }
    }
}