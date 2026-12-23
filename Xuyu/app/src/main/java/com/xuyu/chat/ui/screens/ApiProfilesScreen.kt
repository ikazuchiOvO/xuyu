package com.xuyu.chat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.Route
import com.xuyu.chat.ui.components.AppIcons
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.EmptyState
import com.xuyu.chat.ui.components.PillTag
import com.xuyu.chat.ui.components.ScreenTopBar

@Composable
fun ApiProfilesScreen(vm: AppViewModel, state: AppState) {
    var deleteTarget by remember { mutableStateOf<ApiProfile?>(null) }
    val active = state.activeProfile

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "模型接口",
            subtitle = if (active != null) "当前使用：${active.name}" else "还没有启用任何接口",
            onBack = vm::pop
        ) {
            IconButton(onClick = { vm.push(Route.ApiEdit(null)) }) {
                Icon(Icons.Rounded.Add, contentDescription = "添加接口", tint = MaterialTheme.colorScheme.primary)
            }
        }

        if (state.profiles.isEmpty()) {
            EmptyState(
                icon = AppIcons.Tune,
                title = "还没有模型接口",
                body = "添加一个 OpenAI 兼容接口（OpenAI、DeepSeek、OpenRouter、本地 Ollama 等），也支持 Anthropic Claude 与 Google Gemini。",
                actionText = "添加接口",
                onAction = { vm.push(Route.ApiEdit(null)) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        "带「使用中」标记的接口会用于新对话。每个接口可以单独设置模型、温度和上下文长度。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
                items(state.profiles, key = { it.id }) { profile ->
                    ProfileCard(
                        profile = profile,
                        isActive = state.activeProfileId == profile.id,
                        onEdit = { vm.push(Route.ApiEdit(profile.id)) },
                        onActivate = { vm.setActiveProfile(profile.id) },
                        onDelete = { deleteTarget = profile }
                    )
                }
                item {
                    OutlinedButton(
                        onClick = { vm.push(Route.ApiEdit(null)) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("再添加一个接口")
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        ConfirmDialog(
            title = "删除接口「${target.name}」？",
            text = if (state.activeProfileId == target.id) "这是当前正在使用的接口，删除后会自动切换到其他接口（如果存在）。" else "只会移除这份接口配置，不会影响角色和对话。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = { vm.deleteProfile(target.id) },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: ApiProfile,
    isActive: Boolean,
    onEdit: () -> Unit,
    onActivate: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val borderColor = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).border(if (isActive) 1.5.dp else 1.dp, borderColor, shape),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Sparkle,
                        contentDescription = null,
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isActive) {
                            Spacer(Modifier.width(8.dp))
                            PillTag("使用中", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${profile.provider.label} · ${profile.model.ifBlank { "未填写模型" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                profile.baseUrl.ifBlank { "未填写接口地址" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillTag("温度 ${"%.2f".format(profile.temperature)}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
                PillTag("回复 ≤ ${profile.maxTokens}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
                PillTag("上下文 ${formatContext(profile.contextWindow)}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("编辑")
                }
                if (!isActive) {
                    OutlinedButton(
                        onClick = onActivate,
                        shape = RoundedCornerShape(13.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("设为当前")
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "删除接口", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

private fun formatContext(tokens: Int): String {
    return if (tokens >= 1024) {
        val k = tokens / 1024.0
        if (k == k.toLong().toDouble()) "${k.toLong()}K" else "%.1fK".format(k)
    } else tokens.toString()
}