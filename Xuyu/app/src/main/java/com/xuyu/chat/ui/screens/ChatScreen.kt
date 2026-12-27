package com.xuyu.chat.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.webkit.WebView
import com.xuyu.chat.core.ChoiceOption
import com.xuyu.chat.core.ChoiceParser
import com.xuyu.chat.core.DisplayMarkup
import com.xuyu.chat.core.ExportUtils
import com.xuyu.chat.core.FrontendSplitter
import com.xuyu.chat.core.MvuEngine
import com.xuyu.chat.core.ParsedMessage
import com.xuyu.chat.core.PresetRuntime
import com.xuyu.chat.core.RegexDestination
import com.xuyu.chat.core.RegexEngine
import com.xuyu.chat.core.RegexSource
import com.xuyu.chat.core.RichSegment
import com.xuyu.chat.data.FrontendBridge
import com.xuyu.chat.model.RegexScript
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.Chat
import com.xuyu.chat.model.ChatMessage
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.Route
import com.xuyu.chat.ui.components.AppIcons
import com.xuyu.chat.ui.components.CardScriptHost
import com.xuyu.chat.ui.components.CharacterAvatar
import com.xuyu.chat.ui.components.HtmlFrontendView
import com.xuyu.chat.ui.components.avatarDataUri
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.EmptyState
import com.xuyu.chat.ui.components.MarkdownText
import com.xuyu.chat.ui.components.PillTag
import com.xuyu.chat.ui.components.TextInputDialog
import com.xuyu.chat.ui.components.copyToClipboard
import com.xuyu.chat.ui.components.formatMessageTime
import com.xuyu.chat.ui.components.relativeTime
import com.xuyu.chat.ui.components.shareText
import kotlinx.coroutines.delay
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: AppViewModel, state: AppState, chatId: String) {
    val context = LocalContext.current
    val chat = state.chat(chatId)
    val character = state.character(chat?.characterId)

    var menuOpen by remember { mutableStateOf(false) }
    var plusSheet by remember { mutableStateOf(false) }
    var switchSheet by remember { mutableStateOf(false) }
    var presetSheet by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeleteChat by remember { mutableStateOf(false) }

    if (chat == null || character == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBarSmall(onBack = vm::pop)
            EmptyState(
                icon = Icons.Rounded.Person,
                title = "对话不存在",
                body = "这个对话或它对应的角色已经被删除。",
                actionText = "回到首页",
                onAction = { vm.backToTabs(0) }
            )
        }
        return
    }

    val isStreamingThis = state.streamingChatId == chatId
    val activeProfile = state.activeProfile
    val activePreset = state.presetFor(chat)
    val presets = state.presets()
    val defaultPreset = state.defaultPreset()
    val messages = chat.messages
    val listState = rememberLazyListState()
    val draft = state.drafts[chatId].orEmpty()

    // ---------- preset + card plugin environment (regex / HTML frontends / TavernHelper scripts) ----------
    val mergedRegexScripts = remember(activePreset?.stPresetJson, character.regexScripts) {
        PresetRuntime.regexScripts(activePreset, character)
    }
    val mergedScripts = remember(activePreset?.stPresetJson, character.cardScripts) {
        PresetRuntime.scripts(activePreset, character)
    }
    val enabledScripts = remember(mergedScripts) { mergedScripts.filter { it.enabled && it.content.isNotBlank() } }
    val showScriptHost = state.settings.autoRunCardScripts && enabledScripts.isNotEmpty()
    var scriptRunKey by remember(chatId) { mutableIntStateOf(0) }
    var scriptWebView by remember(chatId) { mutableStateOf<WebView?>(null) }
    val avatars = remember(character.avatarFile) { Pair(avatarDataUri(character.avatarFile), null) }
    val frontendSnapshot = remember(
        chat.messages, chat.variablesJson, chat.characterVarsJson, chat.scriptVarsJson,
        state.settings.globalVariablesJson, state.settings.userName, isStreamingThis, chatId,
        activePreset?.stPresetJson, mergedRegexScripts
    ) {
        FrontendBridge.buildState(
            chat, character, state.settings, null, isStreamingThis,
            presetName = activePreset?.name.orEmpty(), regexScripts = mergedRegexScripts
        ).toString()
    }
    val frontendOnOp: (JSONObject, (Boolean, String) -> Unit) -> Unit = { msg, reply ->
        val result = vm.handleFrontendOp(chatId, msg)
        reply(result.first, result.second)
    }
    val frontendEnv = MessageFrontend(
        regexScripts = mergedRegexScripts,
        charName = character.name,
        userName = state.settings.userName,
        snapshotJson = frontendSnapshot,
        allowExternal = state.settings.allowExternalFrontend,
        buildBoot = { index ->
            FrontendBridge.messageBootJson(
                FrontendBridge.buildState(
                    chat, character, state.settings, index, isStreamingThis,
                    presetName = activePreset?.name.orEmpty(), regexScripts = mergedRegexScripts
                ),
                character, index, avatars.first, avatars.second
            ).toString()
        },
        onOp = frontendOnOp,
        chatId = chatId,
        templateEnabled = state.settings.promptTemplateEnabled,
        templateOutputs = state.templateOutputs,
        requestTemplate = { key, floor, text, role, name -> vm.requestTemplateRender(chatId, key, floor, text, role, name) }
    )
    val scriptsKey = remember(enabledScripts, scriptRunKey, chatId, activePreset?.id, mergedRegexScripts) {
        chatId + ":" + scriptRunKey + ":" + activePreset?.id + ":" +
            mergedRegexScripts.joinToString("|") { it.id + ":" + it.findRegex + ":" + it.replaceString } + ":" +
            enabledScripts.joinToString("|") { it.id + ":" + it.content.length + ":" + it.content.hashCode() }
    }

    LaunchedEffect(messages.size, chatId) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(0)
    }

    // 旧楼层里可能还留着 <VariableInsert> / <UpdateVariable> 等协议块：进入对话时结算一次变量并清理文本
    LaunchedEffect(chatId) {
        vm.settleMvu(chatId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // ---------- top bar ----------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(62.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.pop() }) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = MaterialTheme.colorScheme.onSurface)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { vm.push(Route.CharacterDetail(character.id)) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CharacterAvatar(character, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(character.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = when {
                        isStreamingThis && messages.lastOrNull()?.reasoning?.isNotBlank() == true && messages.lastOrNull()?.content.isNullOrBlank() -> "正在思考…"
                        isStreamingThis -> "正在输入…"
                        activeProfile != null -> "${activeProfile.name} · ${activeProfile.model}"
                        else -> "尚未配置模型接口"
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isStreamingThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = { switchSheet = true }) {
                Icon(Icons.Rounded.List, contentDescription = "切换对话", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("新对话") },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = { menuOpen = false; vm.createChat(character.id) }
                    )
                    DropdownMenuItem(
                        text = { Text("切换对话") },
                        leadingIcon = { Icon(Icons.Rounded.List, contentDescription = null) },
                        onClick = { menuOpen = false; switchSheet = true }
                    )
                    DropdownMenuItem(
                        text = { Text("角色详情") },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                        onClick = { menuOpen = false; vm.push(Route.CharacterDetail(character.id)) }
                    )
                    if (enabledScripts.isNotEmpty()) {
                        DropdownMenuItem(
                            text = { Text("重新运行卡脚本") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = { menuOpen = false; scriptRunKey++ }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("导出为 Markdown") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            shareText(context, chat.title.ifBlank { "对话导出" }, ExportUtils.chatToMarkdown(chat, character, state.settings.userName))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("清空对话", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; confirmClear = true }
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // ---------- preset bar ----------
        Surface(
            onClick = { presetSheet = true },
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(AppIcons.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text("输出预设", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(
                    activePreset.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (activePreset.choicesEnabled) {
                    PillTag(
                        text = "结尾选项",
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (chat.presetId != null) {
                    Text("本对话", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp))
                }
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "切换输出预设", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

        // ---------- messages ----------
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                EmptyState(
                    icon = AppIcons.Sparkle,
                    title = "空白的一页",
                    body = "给 ${character.name} 发第一条消息，开始这段故事。",
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    val reversed = messages.asReversed()
                    itemsIndexed(reversed, key = { _, m -> m.id }) { revIndex, message ->
                        val originalIndex = messages.lastIndex - revIndex
                        val isLast = originalIndex == messages.lastIndex
                        val msgStreaming = isStreamingThis && state.streamingMessageId == message.id
                        MessageItem(
                            message = message,
                            character = character,
                            isLast = isLast,
                            streaming = msgStreaming,
                            depth = revIndex,
                            floorIndex = originalIndex,
                            frontend = frontendEnv,
                            onSwipe = { delta -> vm.swipeMessage(chatId, message.id, delta) },
                            onCopy = { copyToClipboard(context, message.content) },
                            onRegenerate = { vm.regenerate(chatId) },
                            onMore = { actionTarget = message },
                            onChoose = { choiceText -> vm.sendChoice(chatId, choiceText) },
                            choicesRefreshing = state.choiceRegeneratingFor == message.id,
                            onRefreshChoices = { vm.regenerateChoices(chatId, message.id) }
                        )
                    }
                }
            }
            if (showScriptHost) {
                CardScriptHost(
                    hostKey = scriptsKey,
                    bootProvider = {
                        FrontendBridge.scriptBootJson(
                            FrontendBridge.buildState(
                                chat, character, state.settings, null, false,
                                presetName = activePreset?.name.orEmpty(), regexScripts = mergedRegexScripts
                            ),
                            character, enabledScripts, avatars.first, avatars.second,
                            presetName = activePreset?.name.orEmpty(), regexScripts = mergedRegexScripts
                        )
                    },
                    snapshotJson = frontendSnapshot,
                    allowExternal = state.settings.allowExternalFrontend,
                    onOp = frontendOnOp,
                    onWebView = { wv -> scriptWebView = wv },
                    modifier = Modifier.align(Alignment.BottomEnd).size(1.dp)
                )
            }
        }

        // ---------- input bar ----------
        if (activeProfile == null) {
            Surface(
                onClick = { vm.push(Route.ApiEdit(null)) },
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Sparkle, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("还没有连接模型接口，点这里配置 API", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Text("去配置", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (showScriptHost) {
            val reported = state.scriptButtons[chatId] ?: emptyMap()
            val chips = enabledScripts.flatMap { sc ->
                (reported[sc.id] ?: sc.buttons).filter { it.visible }.map { sc.id to it }
            }
            if (chips.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    chips.forEach { (sid, btn) ->
                        Surface(
                            onClick = {
                                scriptWebView?.evaluateJavascript(
                                    "window.__xuyuButton && window.__xuyuButton(${JSONObject.quote(sid)}, ${JSONObject.quote(btn.name)});",
                                    null
                                )
                            },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(btn.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(
                    onClick = { plusSheet = true },
                    modifier = Modifier.padding(bottom = 2.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "更多操作", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { vm.setDraft(chatId, it) },
                    placeholder = { Text("给 ${character.name} 发消息…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 6,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 23.sp)
                )
                Spacer(Modifier.width(8.dp))
                if (isStreamingThis) {
                    Surface(
                        onClick = { vm.stopGenerating() },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(bottom = 3.dp).size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Stop, contentDescription = "停止生成", modifier = Modifier.size(22.dp))
                        }
                    }
                } else {
                    val enabled = draft.isNotBlank()
                    Surface(
                        onClick = { if (enabled) vm.sendMessage(chatId) },
                        enabled = enabled,
                        shape = CircleShape,
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp).size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Send, contentDescription = "发送", modifier = Modifier.size(21.dp))
                        }
                    }
                }
            }
        }
    }

    // ---------- plus sheet ----------
    if (plusSheet) {
        ModalBottomSheet(
            onDismissRequest = { plusSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).navigationBarsPadding()) {
                Text(
                    "对话操作",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
                SheetAction(Icons.Rounded.Add, "新对话", "保留当前对话，和 ${character.name} 重新开始") {
                    plusSheet = false; vm.createChat(character.id)
                }
                SheetAction(Icons.Rounded.List, "切换对话", "这个角色共有 ${state.chats.count { it.characterId == character.id }} 个对话") {
                    plusSheet = false; switchSheet = true
                }
                SheetAction(Icons.Rounded.Person, "角色详情", "查看设定、开场白与世界书") {
                    plusSheet = false; vm.push(Route.CharacterDetail(character.id))
                }
                SheetAction(Icons.Rounded.Share, "导出为 Markdown", "通过系统分享发送整段聊天记录") {
                    plusSheet = false
                    shareText(context, chat.title.ifBlank { "对话导出" }, ExportUtils.chatToMarkdown(chat, character, state.settings.userName))
                }
                SheetAction(Icons.Rounded.Refresh, "清空对话", "回到最初的开场白") {
                    plusSheet = false; confirmClear = true
                }
                SheetAction(Icons.Rounded.Delete, "删除当前对话", "删除后无法恢复", destructive = true) {
                    plusSheet = false; confirmDeleteChat = true
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // ---------- preset sheet ----------
    if (presetSheet) {
        ModalBottomSheet(
            onDismissRequest = { presetSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .navigationBarsPadding()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("选择输出预设", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "只对当前对话生效，从下一次回复开始使用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { presetSheet = false; vm.push(Route.PresetSettings) }) { Text("管理预设") }
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        val selected = if (chat.presetId == null) {
                            preset.id == state.settings.activePresetId
                        } else {
                            preset.id == chat.presetId
                        }
                        Surface(
                            onClick = {
                                presetSheet = false
                                vm.setChatPreset(chatId, if (preset.id == state.settings.activePresetId) null else preset.id)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            preset.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (preset.id == state.settings.activePresetId) {
                                            Spacer(Modifier.width(8.dp))
                                            PillTag("默认")
                                        }
                                        if (preset.choicesEnabled) {
                                            Spacer(Modifier.width(6.dp))
                                            PillTag(
                                                text = "结尾选项",
                                                container = MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                        }
                                    }
                                    if (preset.description.isNotBlank()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            preset.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = "当前预设", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                if (chat.presetId != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { presetSheet = false; vm.setChatPreset(chatId, null) }) {
                        Text("改回跟随默认（${defaultPreset.name}）")
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // ---------- switch chat sheet ----------
    if (switchSheet) {
        val sameCharacter = state.chats.filter { it.characterId == character.id }.sortedByDescending { it.updatedAt }
        ModalBottomSheet(
            onDismissRequest = { switchSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${character.name} 的对话", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { switchSheet = false; vm.createChat(character.id) }) { Text("新对话") }
                }
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sameCharacter.forEach { item ->
                        val isCurrent = item.id == chatId
                        Surface(
                            onClick = { switchSheet = false; vm.switchChat(item.id) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            item.title.ifBlank { "与${character.name}的对话" },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isCurrent) {
                                            Spacer(Modifier.width(8.dp))
                                            Text("当前", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        "${item.messages.size} 条消息 · ${item.preview()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(relativeTime(item.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // ---------- message action sheet ----------
    actionTarget?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { actionTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).navigationBarsPadding()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                        .padding(14.dp)
                ) {
                    Text(
                        if (target.role == "assistant") character.name else state.settings.userName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        target.content.ifBlank { target.error ?: "（空消息）" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (target.content.isNotBlank()) {
                    SheetAction(AppIcons.Copy, "复制文本", null) {
                        actionTarget = null
                        copyToClipboard(context, target.content)
                    }
                }
                if (target.role == "assistant" && target.id == messages.lastOrNull()?.id && !isStreamingThis && !target.isGreeting) {
                    SheetAction(Icons.Rounded.Refresh, "重新生成", "让模型再写一版，旧版本会保留为可切换的备选") {
                        actionTarget = null
                        vm.regenerate(chatId)
                    }
                }
                SheetAction(Icons.Rounded.Edit, "编辑", "修改这条消息的内容") {
                    actionTarget = null
                    editTarget = target
                }
                SheetAction(Icons.Rounded.Delete, "删除消息", "从对话中移除这条消息", destructive = true) {
                    actionTarget = null
                    deleteTarget = target
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    editTarget?.let { target ->
        TextInputDialog(
            title = "编辑消息",
            label = "消息内容",
            initial = target.content,
            singleLine = false,
            onConfirm = { vm.editMessage(chatId, target.id, it) },
            onDismiss = { editTarget = null }
        )
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除这条消息？",
            text = "删除后无法恢复。后续消息不会受影响。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = { vm.deleteMessage(chatId, target.id) },
            onDismiss = { deleteTarget = null }
        )
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "清空当前对话？",
            text = "所有消息都会被移除，只留下最初的开场白。",
            confirmLabel = "清空",
            destructive = true,
            onConfirm = { vm.clearChat(chatId) },
            onDismiss = { confirmClear = false }
        )
    }

    if (confirmDeleteChat) {
        ConfirmDialog(
            title = "删除当前对话？",
            text = "「${chat.title.ifBlank { "未命名对话" }}」里的全部消息都会被删除，无法恢复。",
            confirmLabel = "删除对话",
            destructive = true,
            onConfirm = { vm.deleteChat(chatId) },
            onDismiss = { confirmDeleteChat = false }
        )
    }
}

@Composable
private fun ScreenTopBarSmall(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
        }
        Text("对话", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SheetAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                .background(if (destructive) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = tint)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ThinkingIndicator(text: String) {
    val transition = rememberInfiniteTransition(label = "thinking")
    Row(
        modifier = Modifier.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { index ->
                val alpha by transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 560, delayMillis = index * 150, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "dot_$index"
                )
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha))
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Everything a message needs to apply card regexes and host HTML/JS frontends. */
private class MessageFrontend(
    val regexScripts: List<RegexScript>,
    val charName: String,
    val userName: String,
    val snapshotJson: String,
    val allowExternal: Boolean,
    val buildBoot: (Int) -> String,
    val onOp: (JSONObject, (Boolean, String) -> Unit) -> Unit,
    val chatId: String,
    val templateEnabled: Boolean,
    val templateOutputs: Map<String, String>,
    /** (cacheKey, floorIndex, text, role, speakerName) */
    val requestTemplate: (String, Int, String, String, String) -> Unit
)

@Composable
private fun MessageItem(
    message: ChatMessage,
    character: Character,
    isLast: Boolean,
    streaming: Boolean,
    depth: Int,
    floorIndex: Int,
    frontend: MessageFrontend,
    onSwipe: (Int) -> Unit,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onMore: () -> Unit,
    onChoose: (String) -> Unit,
    choicesRefreshing: Boolean = false,
    onRefreshChoices: () -> Unit = {}
) {
    val content = message.content
    val reasoning = message.reasoning
    val error = message.error
    val variantCount = message.variantCount
    val variantIndex = message.variantIndex.coerceIn(0, (variantCount - 1).coerceAtLeast(0))

    if (message.role == "user") {
        // Card display regexes for user input (e.g. turning typed status commands into styled blocks).
        val userDisplay = remember(content, frontend.regexScripts, depth, frontend.charName, frontend.userName) {
            if (content.isBlank() || frontend.regexScripts.isEmpty()) content
            else RegexEngine.apply(content, frontend.regexScripts, RegexSource.USER_INPUT, RegexDestination.DISPLAY, depth, frontend.charName, frontend.userName)
        }
        // 提示词模板：用户楼层在渲染阶段同样会执行 <% ... %>（兼容 ST-Prompt-Template）
        val userTemplateKey = if (frontend.templateEnabled && !streaming && userDisplay.contains("<%")) {
            "u:${frontend.chatId}:${message.id}:$variantIndex:${userDisplay.hashCode()}"
        } else ""
        val userRendered = if (userTemplateKey.isNotEmpty()) frontend.templateOutputs[userTemplateKey] else null
        LaunchedEffect(userTemplateKey, userRendered) {
            if (userTemplateKey.isNotEmpty() && userRendered == null) {
                frontend.requestTemplate(userTemplateKey, floorIndex, userDisplay, "user", frontend.userName)
            }
        }
        val userText = userRendered ?: userDisplay
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                onClick = onMore,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 8.dp),
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Text(
                    text = DisplayMarkup.stripAllTags(userText),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 24.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
        }
        return
    }

    // Card-scoped display regexes run before option parsing, so a regex may rewrite the whole reply
    // (e.g. swap a <status> placeholder for a styled HTML block).
    val displaySource = remember(content, frontend.regexScripts, depth, frontend.charName, frontend.userName) {
        val regexed = if (content.isBlank() || frontend.regexScripts.isEmpty()) content
        else RegexEngine.apply(content, frontend.regexScripts, RegexSource.AI_OUTPUT, RegexDestination.DISPLAY, depth, frontend.charName, frontend.userName)
        // MVU / MagVarUpdate 协议块不是给用户看的内容：卡片正则没删掉的话在这里兜底隐藏
        MvuEngine.stripBlocks(regexed)
    }
    // 提示词模板（渲染阶段）：消息含 <% ... %> 时交给模板宿主执行，结果按消息内容缓存
    val templateKey = if (frontend.templateEnabled && !streaming && displaySource.contains("<%")) {
        "${frontend.chatId}:${message.id}:$variantIndex:${displaySource.hashCode()}"
    } else ""
    val templated = if (templateKey.isNotEmpty()) frontend.templateOutputs[templateKey] else null
    LaunchedEffect(templateKey, templated, streaming) {
        if (templateKey.isNotEmpty() && templated == null && !streaming) {
            frontend.requestTemplate(templateKey, floorIndex, displaySource, "assistant", character.name)
        }
    }
    val effectiveSource = templated ?: displaySource
    // Hide custom XML-style wrapper tags (<aftertalk>, <story_scene>, …) just like SillyTavern's HTML DOM,
    // while keeping real block-level HTML intact for FrontendSplitter.
    val normalizedSource = remember(effectiveSource) { DisplayMarkup.stripNonHtmlTags(effectiveSource) }
    // Only the newest finished assistant reply turns its trailing option block into tappable cards.
    // Older replies keep the raw Markdown list so the conversation history stays readable.
    val parsed = remember(normalizedSource, streaming, isLast) {
        if (isLast && !streaming && normalizedSource.isNotBlank()) ChoiceParser.parse(normalizedSource)
        else ParsedMessage(normalizedSource, emptyList())
    }
    val displayBody = parsed.body
    val displayTail = parsed.tail
    val choices = parsed.choices

    var reasoningExpanded by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(streaming, content.isNotEmpty(), reasoning.isNotEmpty()) {
        if (streaming && content.isEmpty() && reasoning.isNotEmpty()) reasoningExpanded = true
        if (streaming && content.isNotEmpty()) reasoningExpanded = false
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            CharacterAvatar(character, size = 30.dp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(character.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Text(formatMessageTime(message.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (reasoning.isNotBlank() && !streaming) {
                        Spacer(Modifier.width(8.dp))
                        Text("含思考过程", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                    }
                }
                Spacer(Modifier.height(7.dp))

                if (reasoning.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clickable { reasoningExpanded = !reasoningExpanded }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.Sparkle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (streaming && content.isBlank()) "正在思考…" else "思考过程",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                if (reasoningExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (reasoningExpanded) "收起思考过程" else "展开思考过程",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (reasoningExpanded) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                reasoning,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                when {
                    streaming && content.isBlank() && reasoning.isBlank() -> {
                        ThinkingIndicator("正在思考…")
                    }
                    streaming && content.isBlank() && reasoning.isNotBlank() -> {
                        ThinkingIndicator("正在组织语言…")
                    }
                    content.isNotBlank() -> {
                        if (streaming) {
                            MarkdownText(
                                markdown = DisplayMarkup.stripAllTags(content) + " ▍",
                                color = MaterialTheme.colorScheme.onSurface,
                                baseStyle = MaterialTheme.typography.bodyLarge,
                                fontSize = 16.sp,
                                lineHeight = 27.sp
                            )
                        } else {
                            val segments = remember(displayBody) { FrontendSplitter.split(displayBody) }
                            segments.forEachIndexed { segIndex, seg ->
                                if (segIndex > 0) Spacer(Modifier.height(8.dp))
                                when (seg) {
                                    is RichSegment.Markdown -> MarkdownText(
                                        markdown = DisplayMarkup.stripAllTags(seg.text),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        baseStyle = MaterialTheme.typography.bodyLarge,
                                        fontSize = 16.sp,
                                        lineHeight = 27.sp
                                    )
                                    is RichSegment.Html -> HtmlFrontendView(
                                        html = seg.html,
                                        staticKey = message.id + ":" + message.variantIndex + ":" + segIndex,
                                        bootProvider = { frontend.buildBoot(floorIndex) },
                                        snapshotJson = frontend.snapshotJson,
                                        allowExternal = frontend.allowExternal,
                                        onOp = frontend.onOp
                                    )
                                }
                            }
                            if (choices.isNotEmpty()) {
                                ChoiceCards(
                                    choices = choices,
                                    refreshing = choicesRefreshing,
                                    onChoose = onChoose,
                                    onRefresh = onRefreshChoices
                                )
                            }
                            if (displayTail.isNotBlank()) {
                                val tailSegments = remember(displayTail) { FrontendSplitter.split(displayTail) }
                                if (choices.isNotEmpty()) Spacer(Modifier.height(8.dp))
                                tailSegments.forEachIndexed { segIndex, seg ->
                                    if (segIndex > 0) Spacer(Modifier.height(8.dp))
                                    when (seg) {
                                        is RichSegment.Markdown -> MarkdownText(
                                            markdown = DisplayMarkup.stripAllTags(seg.text),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            baseStyle = MaterialTheme.typography.bodyLarge,
                                            fontSize = 16.sp,
                                            lineHeight = 27.sp
                                        )
                                        is RichSegment.Html -> HtmlFrontendView(
                                            html = seg.html,
                                            staticKey = message.id + ":" + message.variantIndex + ":tail:" + segIndex,
                                            bootProvider = { frontend.buildBoot(floorIndex) },
                                            snapshotJson = frontend.snapshotJson,
                                            allowExternal = frontend.allowExternal,
                                            onOp = frontend.onOp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (error != null) {
                    if (content.isNotBlank()) Spacer(Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                            Text("生成失败", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(3.dp))
                            Text(error, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp))
                            if (isLast && !streaming) {
                                Spacer(Modifier.height(4.dp))
                                TextButton(
                                    onClick = onRegenerate,
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("重试")
                                }
                            }
                        }
                    }
                }

                if (variantCount > 1 && !streaming) {
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onSwipe(-1) },
                            enabled = variantIndex > 0,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowLeft,
                                contentDescription = "上一版",
                                tint = if (variantIndex > 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            "${variantIndex + 1} / $variantCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        IconButton(
                            onClick = { onSwipe(1) },
                            enabled = variantIndex < variantCount - 1,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowRight,
                                contentDescription = "下一版",
                                tint = if (variantIndex < variantCount - 1) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (isLast) Spacer(Modifier.width(4.dp))
                    }
                }

                if (isLast && !streaming) {
                    Row(
                        modifier = Modifier.padding(top = if (variantCount > 1) 0.dp else 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (content.isNotBlank()) {
                            CompactAction(AppIcons.Copy, "复制", onCopy)
                        }
                        if (!message.isGreeting) {
                            CompactAction(Icons.Rounded.Refresh, "重新生成", onRegenerate)
                        }
                        IconButton(onClick = onMore, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCards(
    choices: List<ChoiceOption>,
    refreshing: Boolean,
    onChoose: (String) -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 2.dp)) {
            Icon(AppIcons.Sparkle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "选一个回应，或直接在下方输入",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onRefresh,
                enabled = !refreshing,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.8.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("生成中…", style = MaterialTheme.typography.labelSmall)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("换一批", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        choices.forEach { option ->
            Surface(
                onClick = { onChoose(option.text) },
                enabled = !refreshing,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        option.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp, lineHeight = 21.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.ArrowForward,
                        contentDescription = "发送这个选项",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 2.dp).size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}