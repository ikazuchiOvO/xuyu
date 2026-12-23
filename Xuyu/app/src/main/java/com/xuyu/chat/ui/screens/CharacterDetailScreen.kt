package com.xuyu.chat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xuyu.chat.core.ExportUtils
import com.xuyu.chat.model.Character
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.Route
import com.xuyu.chat.ui.components.AppIcons
import com.xuyu.chat.ui.components.CharacterAvatar
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.EmptyState
import com.xuyu.chat.ui.components.PillTag
import com.xuyu.chat.ui.components.ScreenTopBar
import com.xuyu.chat.ui.components.SectionCard
import com.xuyu.chat.ui.components.shareText

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharacterDetailScreen(vm: AppViewModel, state: AppState, characterId: String) {
    val context = LocalContext.current
    val character = state.character(characterId)
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (character == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar(title = "角色详情", onBack = vm::pop)
            EmptyState(
                icon = AppIcons.Book,
                title = "这个角色已经不在了",
                body = "它可能已经被删除。返回角色库看看其他角色吧。",
                actionText = "返回角色库",
                onAction = vm::backToTabs
            )
        }
        return
    }

    val chats = remember(state.chats, characterId) { state.chats.filter { it.characterId == characterId } }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = character.name,
            subtitle = listOfNotNull(
                character.creator.takeIf { it.isNotBlank() }?.let { "作者 $it" },
                character.characterVersion.takeIf { it.isNotBlank() }?.let { "v$it" }
            ).joinToString(" · ").ifBlank { "角色详情" },
            onBack = vm::pop
        ) {
            IconButton(onClick = { vm.push(Route.CharacterEdit(characterId)) }) {
                Icon(Icons.Rounded.Edit, contentDescription = "编辑角色", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("导出角色卡 JSON") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            shareText(context, "导出角色卡：${character.name}", ExportUtils.characterToJson(character))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("删除角色", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; confirmDelete = true }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        )
                    )
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(28.dp))
                    .padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CharacterAvatar(character, size = 78.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(character.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (character.creator.isNotBlank()) "by ${character.creator}" else "原创角色",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (character.tags.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    character.tags.take(4).forEach { tag ->
                                        PillTag("#$tag", MaterialTheme.colorScheme.surface.copy(alpha = 0.72f), MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { vm.openOrCreateChat(characterId) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(AppIcons.Sparkle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (chats.isEmpty()) "开始对话" else "继续对话")
                        }
                        FilledTonalButton(
                            onClick = { vm.createChat(characterId) },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("新对话")
                        }
                    }
                }
            }

            // Stats
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("对话", chats.size.toString(), Modifier.weight(1f))
                StatTile("开场白", character.greetingVariants.size.toString(), Modifier.weight(1f))
                StatTile("世界书", character.book.size.toString(), Modifier.weight(1f))
            }

            // Profile details
            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    DetailBlock("角色描述", character.description)
                    if (character.personality.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        DetailBlock("性格特点", character.personality)
                    }
                    if (character.scenario.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        DetailBlock("当前场景", character.scenario)
                    }
                }
            }

            // Greetings
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                    Text("开场白", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("${character.greetingVariants.size} 个版本", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    itemsIndexed(character.greetingVariants) { index, greeting ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .width(288.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("开场白 ${index + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    greeting,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 7,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Lorebook
            SectionCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Book, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("世界书", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text("${character.book.count { it.enabled }}/${character.book.size} 条启用", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (character.book.isEmpty()) {
                        Text("还没有世界书条目。编辑角色时可以为它添加关键词触发的设定。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            character.book.forEach { entry ->
                                val trigger = when {
                                    entry.constant -> "常驻"
                                    entry.keys.isNotEmpty() -> "触发词：" + entry.keys.joinToString(" / ")
                                    else -> "未设置触发词"
                                }
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(12.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            entry.comment.ifBlank { entry.keys.firstOrNull() ?: "未命名条目" },
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!entry.enabled) PillTag("已停用", MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
                                        else if (entry.position >= 2) PillTag("深度 ${entry.depth}", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                                        else PillTag(if (entry.position == 0) "角色前" else "角色后", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(trigger, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        entry.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Card plugins: regex scripts and TavernHelper scripts
            if (character.hasFrontendExtensions) {
                SectionCard {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("扩展能力", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("类脑 / 酒馆助手兼容", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "这张角色卡携带了本地正则与前端脚本：回复中的 HTML 会渲染成可交互界面，启用脚本会在打开对话时自动运行。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            character.regexScripts.forEach { r ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PillTag(
                                        if (r.disabled) "正则 · 停用" else "正则",
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        r.name.ifBlank { "未命名正则" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            character.cardScripts.forEach { sc ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PillTag(
                                        if (sc.enabled) "脚本 · 启用" else "脚本 · 未启用",
                                        if (sc.enabled) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        if (sc.enabled) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        sc.name + if (sc.buttons.isNotEmpty()) "（${sc.buttons.size} 个按钮）" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Prompt overrides and notes
            if (character.systemPrompt.isNotBlank() || character.postHistoryInstructions.isNotBlank() || character.creatorNotes.isNotBlank()) {
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (character.systemPrompt.isNotBlank()) DetailBlock("专属系统提示词", character.systemPrompt)
                        if (character.postHistoryInstructions.isNotBlank()) DetailBlock("历史后指令", character.postHistoryInstructions)
                        if (character.creatorNotes.isNotBlank()) DetailBlock("作者的话", character.creatorNotes)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "删除「${character.name}」？",
            text = "这个角色的 ${chats.size} 个对话和所有设定都会一起删除，无法恢复。",
            confirmLabel = "删除角色",
            destructive = true,
            onConfirm = { vm.deleteCharacter(characterId) },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DetailBlock(label: String, text: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text(
            text.ifBlank { "未填写" },
            style = MaterialTheme.typography.bodyMedium,
            color = if (text.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
    }
}