package com.xuyu.chat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xuyu.chat.core.StPreset
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.Route
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.PillTag
import com.xuyu.chat.ui.components.ScreenTopBar
import com.xuyu.chat.ui.components.SectionCard

@Composable
fun PresetSettingsScreen(vm: AppViewModel, state: AppState) {
    val presets = state.presets()
    val defaultPreset = state.defaultPreset()
    var resetConfirm by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ChatPreset?>(null) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importPresetUris(uris)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "对话预设",
            subtitle = "控制回复的排版格式与结尾选项",
            onBack = vm::pop
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "预设可以是一段附加的格式指令（规定分段、Markdown 排版、结尾可点击选项），也可以直接导入 SillyTavern（酒馆）的 Chat Completion 预设 JSON，沿用其中的提示词条目、装配顺序和采样参数。每个对话都可以单独切换预设。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("预设列表", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "默认预设：${defaultPreset.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = { vm.push(Route.PresetEdit(null)) },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新建预设")
                }
            }

            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("导入酒馆预设（JSON）")
            }

            presets.forEach { preset ->
                val isDefault = preset.id == state.settings.activePresetId
                val tavernSummary = remember(preset.stPresetJson) {
                    if (preset.isTavernPreset) StPreset.summary(preset.stPresetJson) else ""
                }
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                preset.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (preset.isTavernPreset) {
                                PillTag(
                                    text = "酒馆预设",
                                    container = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            if (isDefault) {
                                PillTag("默认")
                                Spacer(Modifier.width(6.dp))
                            }
                            if (preset.choicesEnabled) {
                                PillTag(
                                    text = "结尾选项",
                                    container = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                        if (preset.description.isNotBlank()) {
                            Text(
                                preset.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                when {
                                    preset.isTavernPreset -> tavernSummary
                                    preset.formatPrompt.isBlank() && preset.choicesEnabled ->
                                        if (preset.choicesPrompt.isNotBlank()) "已开启结尾选项 · 使用自定义选项提示词" else "已开启结尾选项 · 使用默认选项提示词"
                                    preset.formatPrompt.isBlank() -> "不附加格式指令（按模型默认方式回复）"
                                    else -> preset.formatPrompt
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (!isDefault) {
                                TextButton(onClick = { vm.setDefaultPreset(preset.id) }) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("设为默认")
                                }
                            } else {
                                Text(
                                    "当前默认",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { vm.push(Route.PresetEdit(preset.id)) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("编辑")
                            }
                            TextButton(onClick = { deleteTarget = preset }) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("删除", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { resetConfirm = true },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("恢复内置预设")
            }
            Spacer(Modifier.height(18.dp).navigationBarsPadding())
        }
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除预设「${target.name}」？",
            text = "使用这个预设的对话会自动改为跟随默认预设。此操作不会删除任何聊天记录。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                deleteTarget = null
                vm.deletePreset(target.id)
            },
            onDismiss = { deleteTarget = null }
        )
    }

    if (resetConfirm) {
        ConfirmDialog(
            title = "恢复内置预设？",
            text = "自定义预设会被移除，内置预设的名称、格式指令和结尾选项设置会恢复到初始状态；单独指定了其他预设的对话会改回跟随默认。",
            confirmLabel = "恢复内置",
            destructive = true,
            onConfirm = {
                resetConfirm = false
                vm.resetPresets()
            },
            onDismiss = { resetConfirm = false }
        )
    }
}