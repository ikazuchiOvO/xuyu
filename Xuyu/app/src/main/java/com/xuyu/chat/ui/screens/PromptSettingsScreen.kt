package com.xuyu.chat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.xuyu.chat.core.PromptBuilder
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.components.ScreenTopBar
import com.xuyu.chat.ui.components.SectionCard

@Composable
fun PromptSettingsScreen(vm: AppViewModel, state: AppState) {
    val settings = state.settings
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(
            title = "提示词与用户人设",
            subtitle = "修改会自动保存",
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
                "这些设置对所有角色生效；角色卡自带的“专属系统提示词”优先级更高。所有文本里都可以使用 {{char}} 和 {{user}}，生成时会自动替换。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("我是谁（用户设定）", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = settings.userName,
                        onValueChange = { v -> vm.updateSettings { it.copy(userName = v.take(24)) } },
                        label = { Text("你的称呼") },
                        placeholder = { Text("旅人") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.userPersona,
                        onValueChange = { v -> vm.updateSettings { it.copy(userPersona = v) } },
                        label = { Text("用户设定") },
                        placeholder = { Text("例如：27 岁的插画师，第一次来这座海边小城，怕生但好奇心很重。") },
                        minLines = 3,
                        maxLines = 8,
                        supportingText = { Text("会以“用户设定”的形式放进提示词，帮助角色认识你；留空也可以正常聊天") },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("全局系统提示词", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = settings.systemPrompt,
                        onValueChange = { v -> vm.updateSettings { it.copy(systemPrompt = v) } },
                        placeholder = { Text("留空则使用内置的沉浸式扮演提示词") },
                        minLines = 5,
                        maxLines = 12,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (settings.systemPrompt.isBlank()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(12.dp)
                        ) {
                            Text("当前生效的内置提示词", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            Text(PromptBuilder.DEFAULT_ROLEPLAY_PROMPT, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = { vm.updateSettings { it.copy(systemPrompt = PromptBuilder.DEFAULT_ROLEPLAY_PROMPT) } },
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("把内置提示词填入编辑框") }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { vm.updateSettings { it.copy(systemPrompt = "") } },
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("清空，恢复内置默认") }
                        }
                    }
                    Text(
                        "内置提示词要求模型保持角色身份、不替用户行动、不跳出角色。你可以加入偏好的文风、回复长度或叙事视角。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("世界书触发范围", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "每次请求会检查最近几条消息。消息里出现世界书触发词，对应设定就会自动加入提示词。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("扫描最近的消息", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { vm.updateSettings { it.copy(loreScanDepth = (it.loreScanDepth - 1).coerceAtLeast(1)) } },
                            enabled = settings.loreScanDepth > 1
                        ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                        Text(
                            "${settings.loreScanDepth} 条",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = { vm.updateSettings { it.copy(loreScanDepth = (it.loreScanDepth + 1).coerceAtMost(30)) } },
                            enabled = settings.loreScanDepth < 30
                        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    }
                    Text(
                        "值越大，越容易在话题过去后仍触发相关设定，但也会占用更多上下文。推荐 4–8。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            TextButton(onClick = vm::pop, modifier = Modifier.fillMaxWidth()) { Text("完成") }
            Spacer(Modifier.height(18.dp).navigationBarsPadding())
        }
    }
}