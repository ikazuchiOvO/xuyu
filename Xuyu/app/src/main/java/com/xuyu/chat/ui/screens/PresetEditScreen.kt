package com.xuyu.chat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xuyu.chat.core.PresetDefaults
import com.xuyu.chat.core.StPreset
import com.xuyu.chat.model.ChatPreset
import com.xuyu.chat.model.newId
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.ScreenTopBar
import com.xuyu.chat.ui.components.SectionCard

@Composable
fun PresetEditScreen(vm: AppViewModel, state: AppState, presetId: String?) {
    val existing = presetId?.let { id -> state.presets().firstOrNull { it.id == id } }
    val isNew = existing == null
    val presetKey = existing?.id ?: "new"
    val generatedId = remember(presetKey) { newId() }
    var name by remember(presetKey) { mutableStateOf(existing?.name ?: "") }
    var description by remember(presetKey) { mutableStateOf(existing?.description ?: "") }
    var formatPrompt by remember(presetKey) { mutableStateOf(existing?.formatPrompt ?: "") }
    var choicesEnabled by remember(presetKey) { mutableStateOf(existing?.choicesEnabled ?: true) }
    var choicesPrompt by remember(presetKey) {
        mutableStateOf(existing?.choicesPrompt?.takeIf { it.isNotBlank() } ?: PresetDefaults.CHOICES_INSTRUCTION)
    }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(
            title = if (isNew) "新建预设" else "编辑预设",
            subtitle = "保存后对下一次生成的回复生效",
            onBack = vm::pop
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val tavernPreset = existing?.takeIf { it.isTavernPreset }
            if (tavernPreset != null) {
                val tavernInfo = remember(tavernPreset.stPresetJson) { StPreset.summary(tavernPreset.stPresetJson) }
                SectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("酒馆预设", style = MaterialTheme.typography.titleMedium)
                        Text(
                            tavernInfo,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "提示词条目、marker 装配顺序与采样参数按导入的原预设生效。下方可以追加额外的格式指令，或开启结尾可点击选项。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("基本信息", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 24) name = it },
                        label = { Text("预设名称") },
                        placeholder = { Text("例如：剧本杀 · 带线索选项") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 120) description = it },
                        label = { Text("一句话简介（可选）") },
                        placeholder = { Text("显示在设置列表和对话的预设切换面板里") },
                        maxLines = 2,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("输出格式指令", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "告诉模型每次回复怎样分段、怎样使用 Markdown。这段指令会附加在系统提示词末尾，可以使用 {{char}} 和 {{user}}。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = formatPrompt,
                        onValueChange = { formatPrompt = it },
                        placeholder = { Text("例如：\n### 场景\n（环境与动作描写）\n\n### 对白\n> **角色名**：“台词……”\n\n### 进展\n- **要点：**……") },
                        minLines = 10,
                        maxLines = 24,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 21.sp),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("结尾生成可点击选项", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "要求模型在回复结尾按固定格式给出 3 个 A/B/C 选项；对话里会显示为卡片，点一下就能直接发送。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = choicesEnabled,
                            onCheckedChange = { choicesEnabled = it }
                        )
                    }
                    if (choicesEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "结尾选项提示词（可编辑）",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "开启结尾选项时追加到系统提示词末尾，可使用 {{char}} / {{user}} / {{newline}}。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { choicesPrompt = PresetDefaults.CHOICES_INSTRUCTION },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("恢复默认", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            OutlinedTextField(
                                value = choicesPrompt,
                                onValueChange = { choicesPrompt = it },
                                placeholder = { Text("例如：每次回复结尾附带三个 A/B/C 可点击选项……") },
                                minLines = 8,
                                maxLines = 18,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 19.sp),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (existing != null) {
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("删除这个预设", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    vm.savePreset(
                        ChatPreset(
                            id = existing?.id ?: generatedId,
                            name = name,
                            description = description,
                            formatPrompt = formatPrompt,
                            choicesEnabled = choicesEnabled,
                            stPresetJson = existing?.stPresetJson.orEmpty(),
                            choicesPrompt = choicesPrompt.trim().let { text ->
                                if (text == PresetDefaults.CHOICES_INSTRUCTION.trim()) "" else text
                            }
                        )
                    )
                    vm.pop()
                },
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .height(52.dp)
            ) {
                Text("保存预设", style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = "删除预设「${existing.name}」？",
            text = "使用这个预设的对话会自动改为跟随默认预设。此操作无法撤销。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                if (vm.deletePreset(existing.id)) vm.pop()
            },
            onDismiss = { confirmDelete = false }
        )
    }
}