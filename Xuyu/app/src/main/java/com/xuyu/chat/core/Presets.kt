package com.xuyu.chat.core

import com.xuyu.chat.model.ChatPreset

/**
 * Built-in output presets. A preset is a named block of formatting instructions that is appended to the
 * system prompt. Presets can be edited, deleted or extended by the user; the built-ins below are only seeds.
 */
object PresetDefaults {
    const val DEFAULT_ID = "preset-story-choices"

    /** Appended when a preset has "结尾选项" enabled. The parser in [ChoiceParser] understands this exact shape. */
    const val CHOICES_INSTRUCTION = """【结尾选项 · 必须遵守】
每次回复的最后，都要在正文结束、空一行后给出 3 个供 {{user}} 选择的下一步行动，严格使用下面的 Markdown 格式，不要省略、不要改写格式，也不要在选项后追加任何内容：
---
**接下来，你想怎么做？**
A. （一个具体可执行的行动，以{{user}}的视角表述，15–30 字）
B. （另一个方向明显不同的行动，15–30 字）
C. （第三个方向，可以是出人意料或更温和的回应，15–30 字）
要求：三个选项之间要有明显差异；不要出现“其他”“自定义”“（请填写）”这类空选项；选项只是待选行动，不要替{{user}}真正执行。"""

    /** The effective "结尾选项" instruction for a preset (custom text, or the built-in default when blank). */
    fun choicesInstruction(preset: ChatPreset): String =
        preset.choicesPrompt.trim().takeIf { it.isNotEmpty() } ?: CHOICES_INSTRUCTION

    val builtins: List<ChatPreset> = listOf(
        ChatPreset(
            id = "preset-story-choices",
            name = "剧情演绎 · 带选项",
            description = "固定「场景 / 对白 / 进展」三段式，Markdown 排版，结尾给出 3 个可点击选项",
            choicesEnabled = true,
            formatPrompt = """【固定输出格式 · 必须遵守】
每次回复都严格按下面的 Markdown 结构输出，顺序不变，不添加开场白或格式说明：
### 场景
（1–3 句环境、动作或氛围描写，用 **加粗** 标出关键物件、表情或变化）

### 对白
> **角色名**：“角色的台词……”
（对白之间可穿插简短的普通段落，描写动作、神态或心理；角色的不同话语可分成多段引用）

### 进展
- **要点：**本段剧情的关键变化、新线索或关系进展
- 如有必要，再补充 1–2 条要点

排版要求：台词用引用块，动作与叙述用普通段落，关键信息用 **加粗**；不要用代码块包裹正文；正文只写到「进展」为止，不要自行添加选项，选项格式见下一条要求。"""
        ),
        ChatPreset(
            id = "preset-novel",
            name = "沉浸小说 · 分层排版",
            description = "更自由的 Markdown 叙事：小标题分段、引用对白、加粗关键词，结尾不加选项",
            choicesEnabled = false,
            formatPrompt = """【排版格式 · 必须遵守】
使用 Markdown 让回复层次分明，像一章排版舒服的小说：
- 按情节或场景变化用 `### 小标题` 分节（2–4 小节，标题简短有画面感，可按情境命名，不必套用固定名字）
- 角色台词单独成段并用引用块 `>` 开头，可加粗角色名或语气重音
- 动作、神态与环境描写用普通段落；关键物件、情绪转折或伏笔用 **加粗**，内心活动可用 *斜体*
- 场景明显转换时可用 `---` 分隔
- 不要用代码块包裹正文，不要在回复里解释排版格式，不要在结尾附加选项"""
        ),
        ChatPreset(
            id = "preset-chat-choices",
            name = "聊天搭子 · 带选项",
            description = "像 Agent 一样清爽聊天：短段落 + 要点列表，结尾给出 3 个可点击的接话选项",
            choicesEnabled = true,
            formatPrompt = """【回复格式 · 必须遵守】
像一位清爽、可靠的聊天搭档那样回复：
- 先用 1–2 段简短自然的话直接回应（可保留角色口吻），段落之间空行
- 如果有多个信息点或建议，用 `- ` 列表列出，每项以 **加粗关键词** 开头
- 保持 Markdown 层次：关键信息 **加粗**，补充说明可用引用块 `>`；不要用代码块包裹正文，也不要解释格式本身
- 正文写到要点为止，不要自行写选项，选项格式见下一条要求"""
        ),
        ChatPreset(
            id = "preset-assistant",
            name = "效率助手 · 无选项",
            description = "先给结论，再用小标题、列表、表格或代码块结构化输出，不附加选项",
            choicesEnabled = false,
            formatPrompt = """【回复格式 · 必须遵守】
你是高效、严谨的助手，回复要结构化、便于扫读：
- 先用 1–2 句话直接给出结论或答案
- 再用 `### 小标题` 分段说明（如「要点」「步骤」「示例」等，按内容取舍）
- 并列信息用 `- ` 或 `1. ` 列表，关键结论或术语用 **加粗**；多方案或参数对比优先用 Markdown 表格
- 需要展示代码时使用带语言标记的代码块；引用原文或补充说明用 `>` 引用块
- 不要写与内容无关的客套话，不要在结尾附加“选项”列表"""
        ),
        ChatPreset(
            id = "preset-free",
            name = "自由对话",
            description = "不附加排版与选项要求，完全按模型默认方式回复",
            choicesEnabled = false,
            formatPrompt = ""
        )
    )

    /** Picks the chat's own preset, falling back to the global default and finally the first available preset. */
    fun resolve(presets: List<ChatPreset>, activeId: String, chatPresetId: String?): ChatPreset {
        val list = presets.ifEmpty { builtins }
        return chatPresetId?.let { id -> list.firstOrNull { it.id == id } }
            ?: list.firstOrNull { it.id == activeId }
            ?: list.first()
    }
}