package com.xuyu.chat.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.xuyu.chat.core.SampleData
import com.xuyu.chat.model.Character
import com.xuyu.chat.model.LoreEntry
import com.xuyu.chat.model.newId
import com.xuyu.chat.ui.AppViewModel
import com.xuyu.chat.ui.components.AppIcons
import com.xuyu.chat.ui.components.CharacterAvatar
import com.xuyu.chat.ui.components.ConfirmDialog
import com.xuyu.chat.ui.components.PillTag
import com.xuyu.chat.ui.components.ScreenTopBar
import com.xuyu.chat.ui.components.SectionCard
import com.xuyu.chat.ui.components.TextInputDialog

private fun parseKeys(text: String): List<String> = text
    .split(',', '，', '、', ';', '；', '\n')
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .distinct()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharacterEditScreen(vm: AppViewModel, characterId: String?) {
    val context = LocalContext.current
    val existing = remember(characterId) { characterId?.let { vm.state.value.character(it) } }
    val initial = remember(characterId) { existing ?: SampleData.blankCharacter() }
    var draft by remember(characterId) { mutableStateOf(initial) }
    var tagsText by remember(characterId) { mutableStateOf(initial.tags.joinToString(", ")) }
    var nameError by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var greetingDialog by remember { mutableStateOf<GreetingDialogState?>(null) }
    var loreDialog by remember { mutableStateOf<LoreDialogState?>(null) }

    val cleanDraft = remember(draft, tagsText) { draft.copy(tags = parseKeys(tagsText)) }
    val dirty = cleanDraft != initial
    val isNew = existing == null

    fun save() {
        if (draft.name.isBlank()) {
            nameError = true
            Toast.makeText(context, "请先给角色起个名字", Toast.LENGTH_SHORT).show()
            return
        }
        vm.saveCharacter(cleanDraft.copy(name = cleanDraft.name.trim()), closeEditor = true)
    }

    fun attemptClose() {
        if (dirty) showDiscard = true else vm.pop()
    }

    BackHandler(enabled = dirty) { showDiscard = true }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(
            title = if (isNew) "新建角色" else "编辑角色",
            subtitle = if (isNew) "从零写一个属于你的角色" else draft.name.ifBlank { "未命名角色" },
            onBack = { attemptClose() }
        ) {
            Button(
                onClick = { save() },
                shape = RoundedCornerShape(14.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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
            // Header preview
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                CharacterAvatar(character = draft.copy(name = draft.name.ifBlank { "新角色" }), size = 58.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        draft.name.ifBlank { "未命名角色" },
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        "支持 {{char}}、{{user}} 占位符，生成时会自动替换。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("基本信息", "名字必填，其余都可以之后再改")
                    FormField(
                        label = "角色名字 *",
                        value = draft.name,
                        onChange = { draft = draft.copy(name = it); if (it.isNotBlank()) nameError = false },
                        singleLine = true,
                        isError = nameError,
                        supporting = if (nameError) "角色名字不能为空" else null
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FormField(
                            label = "作者",
                            value = draft.creator,
                            onChange = { draft = draft.copy(creator = it) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FormField(
                            label = "版本",
                            value = draft.characterVersion,
                            onChange = { draft = draft.copy(characterVersion = it) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FormField(
                        label = "标签",
                        value = tagsText,
                        onChange = { tagsText = it },
                        singleLine = true,
                        placeholder = "例如：治愈, 日常, 科幻",
                        supporting = "用逗号分隔，会显示在角色库和详情页"
                    )
                    FormField(
                        label = "作者的话 / 一句话简介",
                        value = draft.creatorNotes,
                        onChange = { draft = draft.copy(creatorNotes = it) },
                        minLines = 2,
                        maxLines = 4,
                        placeholder = "写给玩家看的一句话介绍，也会作为角色卡片的简介"
                    )
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("角色设定", "这些内容会放进系统提示词，让模型理解角色是谁")
                    FormField(
                        label = "角色描述",
                        value = draft.description,
                        onChange = { draft = draft.copy(description = it) },
                        minLines = 4,
                        maxLines = 10,
                        placeholder = "外貌、身份、经历、说话习惯……"
                    )
                    FormField(
                        label = "性格特点",
                        value = draft.personality,
                        onChange = { draft = draft.copy(personality = it) },
                        minLines = 2,
                        maxLines = 6,
                        placeholder = "温柔但不软糯、说话带一点冷幽默……"
                    )
                    FormField(
                        label = "当前场景",
                        value = draft.scenario,
                        onChange = { draft = draft.copy(scenario = it) },
                        minLines = 2,
                        maxLines = 6,
                        placeholder = "故事从哪里开始？"
                    )
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("开场白", "新对话会随机选一条；聊天里左右滑动可以切换")
                    FormField(
                        label = "主开场白",
                        value = draft.firstMes,
                        onChange = { draft = draft.copy(firstMes = it) },
                        minLines = 4,
                        maxLines = 10,
                        placeholder = "角色说的第一段话，可以包含动作和环境描写"
                    )
                    Text(
                        "备选开场白（${draft.alternateGreetings.size}）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    draft.alternateGreetings.forEachIndexed { index, greeting ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { greetingDialog = GreetingDialogState(index, greeting) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("备选 ${index + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(2.dp))
                                Text(greeting, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                draft = draft.copy(alternateGreetings = draft.alternateGreetings.filterIndexed { i, _ -> i != index })
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "移除备选开场白", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { greetingDialog = GreetingDialogState(null, "") },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加备选开场白")
                    }
                }
            }

            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("进阶设定", "留空时会使用全局设置")
                    FormField(
                        label = "示例对话（mes_example）",
                        value = draft.mesExample,
                        onChange = { draft = draft.copy(mesExample = it) },
                        minLines = 3,
                        maxLines = 10,
                        placeholder = "<START>\n{{user}}: 你好\n{{char}}: ……",
                        supporting = "用 <START> 分隔示例；每行以 {{user}}: 或 {{char}}: 开头"
                    )
                    FormField(
                        label = "专属系统提示词",
                        value = draft.systemPrompt,
                        onChange = { draft = draft.copy(systemPrompt = it) },
                        minLines = 2,
                        maxLines = 6,
                        supporting = "填写后会覆盖设置里的全局系统提示词"
                    )
                    FormField(
                        label = "历史后指令（post_history_instructions）",
                        value = draft.postHistoryInstructions,
                        onChange = { draft = draft.copy(postHistoryInstructions = it) },
                        minLines = 2,
                        maxLines = 6,
                        supporting = "放在聊天记录之后，用来强调文风、篇幅或禁忌"
                    )
                }
            }

            // Lorebook
            SectionCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Book, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("世界书", style = MaterialTheme.typography.titleMedium)
                            Text("聊天提到触发词时，自动把设定塞进提示词", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (draft.book.isEmpty()) {
                        Text("还没有条目。比如：触发词「书店 / 阁楼」，内容写“阁楼里堆着旧书和一张能看见海的窄窗”。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            draft.book.forEach { entry ->
                                LoreEntryRow(
                                    entry = entry,
                                    onToggle = { enabled ->
                                        draft = draft.copy(book = draft.book.map { if (it.id == entry.id) it.copy(enabled = enabled) else it })
                                    },
                                    onEdit = { loreDialog = LoreDialogState(entry, isNew = false) },
                                    onDelete = { draft = draft.copy(book = draft.book.filterNot { it.id == entry.id }) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    FilledTonalButton(
                        onClick = {
                            loreDialog = LoreDialogState(
                                LoreEntry(comment = "", keys = emptyList(), content = "", position = 1, order = 100),
                                isNew = true
                            )
                        },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("添加世界书条目")
                    }
                }
            }

            Button(
                onClick = { save() },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (isNew) "创建角色" else "保存修改") }
            Spacer(Modifier.height(28.dp).navigationBarsPadding())
        }
    }

    if (showDiscard) {
        ConfirmDialog(
            title = "放弃未保存的修改？",
            text = "离开后，这次编辑的内容不会保留。",
            confirmLabel = "放弃",
            destructive = true,
            onConfirm = { vm.pop() },
            onDismiss = { showDiscard = false }
        )
    }

    greetingDialog?.let { dialog ->
        TextInputDialog(
            title = if (dialog.index == null) "添加备选开场白" else "编辑备选开场白 ${dialog.index + 1}",
            label = "开场白内容",
            initial = dialog.initial,
            singleLine = false,
            onConfirm = { text ->
                if (text.isNotBlank()) {
                    val list = draft.alternateGreetings.toMutableList()
                    if (dialog.index == null) list.add(text.trim()) else list[dialog.index] = text.trim()
                    draft = draft.copy(alternateGreetings = list)
                }
            },
            onDismiss = { greetingDialog = null }
        )
    }

    loreDialog?.let { dialog ->
        LoreEditDialog(
            entry = dialog.entry,
            isNew = dialog.isNew,
            onConfirm = { updated ->
                val list = draft.book.toMutableList()
                val idx = list.indexOfFirst { it.id == updated.id }
                if (idx >= 0) list[idx] = updated else list.add(updated)
                draft = draft.copy(book = list)
                loreDialog = null
            },
            onDismiss = { loreDialog = null }
        )
    }
}

private data class GreetingDialogState(val index: Int?, val initial: String)
private data class LoreDialogState(val entry: LoreEntry, val isNew: Boolean)

@Composable
private fun SectionLabel(title: String, hint: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 8,
    placeholder: String? = null,
    supporting: String? = null,
    isError: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = if (placeholder != null) {
            { Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)) }
        } else null,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        maxLines = maxLines,
        isError = isError,
        supportingText = if (supporting != null) {
            { Text(supporting) }
        } else null,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun LoreEntryRow(
    entry: LoreEntry,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.comment.ifBlank { entry.keys.firstOrNull() ?: "未命名条目" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillTag(
                        when {
                            entry.constant -> "常驻"
                            entry.keys.isEmpty() -> "无触发词"
                            else -> entry.keys.take(2).joinToString(" / ")
                        },
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    if (entry.position >= 2) {
                        PillTag("深度 ${entry.depth}", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }
            Switch(checked = entry.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "编辑条目", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "删除条目", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            entry.content,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 8.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoreEditDialog(
    entry: LoreEntry,
    isNew: Boolean,
    onConfirm: (LoreEntry) -> Unit,
    onDismiss: () -> Unit
) {
    var comment by remember(entry.id) { mutableStateOf(entry.comment) }
    var keys by remember(entry.id) { mutableStateOf(entry.keys.joinToString(", ")) }
    var secondary by remember(entry.id) { mutableStateOf(entry.secondaryKeys.joinToString(", ")) }
    var content by remember(entry.id) { mutableStateOf(entry.content) }
    var constant by remember(entry.id) { mutableStateOf(entry.constant) }
    var selective by remember(entry.id) { mutableStateOf(entry.selective) }
    var position by remember(entry.id) { mutableStateOf(if (entry.position >= 2) 4 else entry.position) }
    var depth by remember(entry.id) { mutableStateOf(entry.depth.coerceIn(0, 99)) }
    var orderText by remember(entry.id) { mutableStateOf(entry.order.toString()) }
    var enabled by remember(entry.id) { mutableStateOf(entry.enabled) }
    var error by remember(entry.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = { Text(if (isNew) "添加世界书条目" else "编辑世界书条目", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = comment, onValueChange = { comment = it },
                    label = { Text("条目名称（备注）") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keys, onValueChange = { keys = it },
                    label = { Text("触发词") }, placeholder = { Text("书店, 阁楼, 旧书") },
                    supportingText = { Text("多个词用逗号分隔；聊天最近几条消息里出现任意一个就会触发") },
                    singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("常驻", style = MaterialTheme.typography.titleSmall)
                        Text("不需要触发词，每次都会加入提示词", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = constant, onCheckedChange = { constant = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("需要同时命中次要触发词", style = MaterialTheme.typography.titleSmall)
                        Text("开启后，主触发词和次要触发词都出现才会生效（常驻条目除外）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = selective, onCheckedChange = { selective = it })
                }
                if (selective) {
                    OutlinedTextField(
                        value = secondary, onValueChange = { secondary = it },
                        label = { Text("次要触发词") }, placeholder = { Text("灯, 蜡烛") },
                        singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = content, onValueChange = { content = it },
                    label = { Text("设定内容 *") }, minLines = 3, maxLines = 8,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                )
                Text("插入位置", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = position == 0, onClick = { position = 0 }, label = { Text("角色设定前") })
                    FilterChip(selected = position == 1, onClick = { position = 1 }, label = { Text("角色设定后") })
                    FilterChip(selected = position >= 2, onClick = { position = 4 }, label = { Text("按深度插入") })
                }
                if (position >= 2) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("距对话末尾", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { if (depth > 0) depth-- }, modifier = Modifier.size(34.dp)) {
                            Text("−", style = MaterialTheme.typography.titleLarge)
                        }
                        Text("$depth 条", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 6.dp))
                        IconButton(onClick = { if (depth < 99) depth++ }, modifier = Modifier.size(34.dp)) {
                            Text("+", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Text("0 表示放在最近一条消息之后，4 表示往前数 4 条消息的位置。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = orderText,
                    onValueChange = { orderText = it.filter { ch -> ch.isDigit() || ch == '-' } },
                    label = { Text("顺序（越小越靠前）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用这个条目", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (content.isBlank()) {
                    error = "设定内容不能为空"
                } else {
                    val parsedKeys = parseKeys(keys)
                    val parsedSecondary = parseKeys(secondary)
                    onConfirm(
                        entry.copy(
                            comment = comment.trim().ifBlank { parsedKeys.firstOrNull() ?: "未命名条目" },
                            keys = parsedKeys,
                            secondaryKeys = parsedSecondary,
                            content = content.trim(),
                            constant = constant,
                            selective = selective,
                            position = if (position >= 2) 4 else position,
                            depth = depth.coerceIn(0, 99),
                            order = orderText.toIntOrNull() ?: 100,
                            enabled = enabled
                        )
                    )
                }
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}