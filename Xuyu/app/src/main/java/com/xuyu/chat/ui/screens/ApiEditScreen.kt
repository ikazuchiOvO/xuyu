package com.xuyu.chat.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xuyu.chat.core.ApiPreset
import com.xuyu.chat.core.ApiPresets
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.ApiProvider
import com.xuyu.chat.ui.AppState
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.ScreenTopBar
import com.xuyu.chat.ui.components.SectionCard
import kotlin.math.roundToInt

@Composable
fun ApiEditScreen(vm: AppViewModel, state: AppState, profileId: String?) {
    val context = LocalContext.current
    val existing = remember(profileId) { profileId?.let { id -> state.profiles.firstOrNull { it.id == id } } }
    val isNew = existing == null
    val initial = remember(profileId) { existing ?: ApiProfile() }
    var profile by remember(profileId) { mutableStateOf(initial) }
    var maxTokensText by remember(profileId) { mutableStateOf(initial.maxTokens.toString()) }
    var contextText by remember(profileId) { mutableStateOf(initial.contextWindow.toString()) }
    var selectedPreset by remember(profileId) {
        mutableStateOf(
            existing?.let { ex ->
                ApiPresets.guess(ex.baseUrl)?.key ?: when {
                    ex.provider == ApiProvider.ANTHROPIC -> "anthropic"
                    ex.provider == ApiProvider.GEMINI -> "gemini"
                    ex.baseUrl.contains("api.openai.com") -> "openai"
                    else -> "custom"
                }
            } ?: "openai"
        )
    }
    var showKey by remember { mutableStateOf(false) }
    var showModels by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val test = state.connectionTest?.takeIf { it.profileId == profile.id }
    val fetch = state.modelFetch?.takeIf { it.profileId == profile.id }

    LaunchedEffect(profile.id) { vm.clearTransientApiState() }

    fun update(clearTransient: Boolean = false, transform: (ApiProfile) -> ApiProfile) {
        profile = transform(profile)
        if (clearTransient) {
            showModels = false
            vm.clearTransientApiState()
        }
    }

    fun applyPreset(preset: ApiPreset) {
        selectedPreset = preset.key
        val autoName = isNew || profile.name.isBlank() || profile.name == "新接口" || ApiPresets.all.any { it.label == profile.name }
        profile = profile.copy(
            provider = preset.provider,
            baseUrl = preset.baseUrl.ifBlank { profile.baseUrl },
            model = preset.defaultModel.ifBlank { profile.model },
            name = if (autoName) preset.label else profile.name
        )
        showModels = false
        vm.clearTransientApiState()
    }

    fun save() {
        if (profile.baseUrl.isBlank()) {
            Toast.makeText(context, "请填写接口地址", Toast.LENGTH_SHORT).show()
            return
        }
        if (profile.model.isBlank()) {
            Toast.makeText(context, "请填写模型名称", Toast.LENGTH_SHORT).show()
            return
        }
        val finalProfile = profile.copy(
            maxTokens = (maxTokensText.toIntOrNull() ?: 1024).coerceIn(16, 100000),
            contextWindow = (contextText.toIntOrNull() ?: 16384).coerceIn(1024, 2_000_000)
        )
        vm.clearTransientApiState()
        vm.saveProfile(finalProfile)
        vm.pop()
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(
            title = if (isNew) "添加接口" else "编辑接口",
            subtitle = profile.name.ifBlank { "新接口" },
            onBack = vm::pop
        ) {
            Button(
                onClick = { save() },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier.padding(end = 8.dp)
            ) { Text("保存") }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---------- presets ----------
            Column {
                Text("快速填充", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ApiPresets.all, key = { it.key }) { preset ->
                        FilterChip(
                            selected = selectedPreset == preset.key,
                            onClick = { applyPreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }
                val hint = ApiPresets.all.firstOrNull { it.key == selectedPreset }?.hint
                if (!hint.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }

            // ---------- connection ----------
            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("接口信息", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = profile.name,
                        onValueChange = { v -> update { it.copy(name = v) } },
                        label = { Text("接口名称") },
                        placeholder = { Text("例如：DeepSeek 主力") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column {
                        Text("接口类型", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ApiProvider.OPENAI to "OpenAI 兼容",
                                ApiProvider.ANTHROPIC to "Claude",
                                ApiProvider.GEMINI to "Gemini"
                            ).forEach { (prov, label) ->
                                FilterChip(
                                    selected = profile.provider == prov,
                                    onClick = { update(clearTransient = true) { it.copy(provider = prov) } },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = profile.baseUrl,
                        onValueChange = { v -> update(clearTransient = true) { it.copy(baseUrl = v.trim()) } },
                        label = { Text("接口地址（Base URL）") },
                        placeholder = { Text("https://api.example.com/v1") },
                        supportingText = {
                            Text(
                                when (profile.provider) {
                                    ApiProvider.OPENAI -> "填到 /v1 为止即可，应用会自动拼接 /chat/completions"
                                    ApiProvider.ANTHROPIC -> "默认 https://api.anthropic.com，应用会自动拼接 /v1/messages"
                                    ApiProvider.GEMINI -> "默认 https://generativelanguage.googleapis.com，应用会自动拼接 /v1beta/models/…"
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = profile.apiKey,
                        onValueChange = { v -> update(clearTransient = true) { it.copy(apiKey = v.trim()) } },
                        label = { Text(if (profile.provider == ApiProvider.GEMINI) "API Key" else "API Key") },
                        placeholder = { Text(if (profile.provider == ApiProvider.OPENAI) "sk-…（本地模型可留空）" else "粘贴你的密钥") },
                        supportingText = { Text("只保存在本机应用私有目录，也只会发送到你填写的接口地址") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showKey = !showKey }) {
                                Text(if (showKey) "隐藏" else "显示", style = MaterialTheme.typography.labelMedium)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column {
                        OutlinedTextField(
                            value = profile.model,
                            onValueChange = { v -> update(clearTransient = true) { it.copy(model = v.trim()) } },
                            label = { Text("模型") },
                            placeholder = { Text("例如 deepseek-chat") },
                            singleLine = true,
                            trailingIcon = {
                                TextButton(
                                    onClick = { vm.fetchModels(profile) },
                                    enabled = fetch?.loading != true && profile.baseUrl.isNotBlank()
                                ) {
                                    if (fetch?.loading == true) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text("获取", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        when {
                            fetch?.loading == true -> Text(
                                "正在获取模型列表…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp, top = 4.dp)
                            )
                            fetch?.error != null -> Text(
                                "获取失败：${fetch.error}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(start = 6.dp, top = 4.dp)
                            )
                            fetch != null && fetch.models.isNotEmpty() -> {
                                Box {
                                    TextButton(
                                        onClick = { showModels = true },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("发现 ${fetch.models.size} 个模型，点击选择", style = MaterialTheme.typography.labelMedium)
                                    }
                                    DropdownMenu(
                                        expanded = showModels,
                                        onDismissRequest = { showModels = false },
                                        modifier = Modifier.heightIn(max = 360.dp)
                                    ) {
                                        fetch.models.take(120).forEach { id ->
                                            DropdownMenuItem(
                                                text = { Text(id, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                onClick = {
                                                    showModels = false
                                                    profile = profile.copy(model = id)
                                                    vm.clearTransientApiState()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // connection test
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { vm.testConnection(profile) },
                            enabled = test?.loading != true && profile.baseUrl.isNotBlank(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (test?.loading == true) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("正在连接…")
                            } else {
                                Text("测试连接")
                            }
                        }
                        Text("只请求模型列表，不会消耗生成额度", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    }
                    if (test != null && !test.loading && test.ok != null) {
                        val ok = test.ok == true
                        Surface(
                            color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                            contentColor = if (ok) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                Icon(
                                    if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(test.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // ---------- generation params ----------
            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("生成参数", style = MaterialTheme.typography.titleMedium)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("温度（Temperature）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("%.2f".format(profile.temperature), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = profile.temperature.toFloat().coerceIn(0f, 2f),
                            onValueChange = { v -> update { it.copy(temperature = (v * 20).roundToInt() / 20.0) } },
                            valueRange = 0f..2f,
                            steps = 39
                        )
                        Text("越高越有想象力、越容易“自由发挥”；角色扮演一般 0.7–1.0，设定严谨的世界观可以再低一些。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Top P", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("%.2f".format(profile.topP), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = profile.topP.toFloat().coerceIn(0f, 1f),
                            onValueChange = { v -> update { it.copy(topP = (v * 20).roundToInt() / 20.0) } },
                            valueRange = 0.05f..1f,
                            steps = 18
                        )
                        Text("核采样阈值，通常保持 0.9–1.0 即可（Claude 接口不使用这个参数）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = maxTokensText,
                            onValueChange = { v -> maxTokensText = v.filter { it.isDigit() }.take(6) },
                            label = { Text("最大回复 Tokens") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = contextText,
                            onValueChange = { v -> contextText = v.filter { it.isDigit() }.take(7) },
                            label = { Text("上下文窗口") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("上下文窗口用来裁剪历史记录和世界书，通常填模型上限或略小一些（如 8192、32768、128000）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("流式输出", style = MaterialTheme.typography.titleSmall)
                            Text("边生成边显示，可以随时点停止；关闭后等整段生成完再显示", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = profile.streaming,
                            onCheckedChange = { checked -> update { it.copy(streaming = checked) } }
                        )
                    }
                }
            }

            Button(
                onClick = { save() },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (isNew) "保存并启用接口" else "保存修改") }

            if (!isNew) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("删除这个接口") }
            }

            Spacer(Modifier.height(20.dp).navigationBarsPadding())
        }
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = "删除接口「${existing.name}」？",
            text = "删除后，需要重新填写地址、密钥和模型才能继续使用这个接口。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                vm.clearTransientApiState()
                vm.deleteProfile(existing.id)
                vm.pop()
            },
            onDismiss = { confirmDelete = false }
        )
    }
}