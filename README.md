<p align="center">
  <img src="assets/readme-logo.png" width="148" alt="絮语 Xuyu Logo" />
</p>

<h1 align="center">絮语 Xuyu</h1>

<p align="center">
  <b>像酒馆一样懂角色卡，像原生 App 一样轻快。</b><br />
  一款原生 Android 的 AI 角色扮演聊天应用，兼容 SillyTavern（酒馆）的角色卡、对话预设与插件生态。
</p>

<p align="center">
  <a href="https://github.com/ikazuchiOvO/xuyu/releases/latest"><img src="https://img.shields.io/github/v/release/ikazuchiOvO/xuyu?style=flat-square&logo=github&label=Release" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-yellow?style=flat-square" alt="MIT License" /></a>
</p>

<p align="center">
  <a href="#-功能亮点"><b>功能亮点</b></a> ·
  <a href="#-下载安装"><b>下载安装</b></a> ·
  <a href="#-快速上手"><b>快速上手</b></a> ·
  <a href="#-从源码构建"><b>从源码构建</b></a> ·
  <a href="#-更新日志"><b>更新日志</b></a>
</p>

---

## ✨ 功能亮点

| 角色与预设 | 兼容与体验 |
| :--- | :--- |
| **🎭 原汁原味的酒馆角色卡**<br>支持 PNG / JSON / CHARX 导入，兼容 V1 / V2 / V3 字段与内嵌世界书；自带原创示例角色，开箱即用。 | **🧠 酒馆预设直接可用**<br>导入 Chat Completion 预设 JSON，按 `prompt_order` 装配提示词与采样参数；结尾 A/B/C 选项自动变为可点击卡片，还支持单独「换一批」。 |
| **🧩 类脑插件与前端**<br>兼容角色卡与预设内置正则、TavernHelper 脚本、HTML / CSS / JS 前端、MVU 变量引擎与 EJS 提示词模板。 | **⚡ 原生 Android 体验**<br>Kotlin + Jetpack Compose 打造的现代简洁 Agent 风格界面：流式回复、消息编辑、多版本重生成、浅色 / 深色主题与 Material You。 |
| **🎨 为阅读而生的排版**<br>分层 Markdown 渲染、代码块与表格自动换行、预设 HTML 自动展开并融入正文流，手机窄屏也无需左右拖动。 | **🔐 数据只属于你**<br>对话、角色卡与 API Key 全部保存在应用私有目录，不收集、不上传任何用户数据；OpenAI / Anthropic / Gemini 多接口自由切换。 |

> **最近更新 · v1.2.10** —— 预设 HTML 自动展开并适配手机宽度，Markdown 代码块与表格自动换行。查看 [完整更新日志](#-更新日志) 或 [GitHub Releases](https://github.com/ikazuchiOvO/xuyu/releases)。

## 📥 下载安装

| 内容 | 说明 |
| --- | --- |
| **正式版 APK** | [前往 Releases 下载 `Xuyu-1.2.10.apk`](https://github.com/ikazuchiOvO/xuyu/releases/latest)（R8 压缩 + 资源压缩，已签名，可直接安装或覆盖升级） |
| **源码包** | [前往 Releases 下载 `Xuyu-1.2.10-source.zip`](https://github.com/ikazuchiOvO/xuyu/releases/latest)，或直接 `git clone https://github.com/ikazuchiOvO/xuyu.git` |
| **调试版** | 执行 `./gradlew :app:assembleDebug` 构建（debug 签名，包名带 `.debug` 后缀，可与正式版共存） |
| **示例角色卡** | [`samples/苏晚.png`](samples/苏晚.png)、[`samples/NOVA.png`](samples/NOVA.png)，PNG 内嵌 V2 角色数据，可直接导入 |
| **生成脚本** | `tools/make_sample_cards.py`、`tools/make_app_icons.py` |

- 应用名：**絮语（Xuyu）** · 包名：`com.xuyu.chat` · 版本：**1.2.10**（versionCode 13）
- 系统要求：**Android 8.0 及以上**（minSdk 26），targetSdk 35
- 技术栈：Kotlin 2.0.21 · Jetpack Compose（Material 3）· OkHttp 4.12，无 Room / Hilt / Navigation / Coil 等重型依赖

> 应用首次启动已内置「苏晚」（旧书店店主）和「NOVA」（轨道站智能）两个原创示例角色，无需导入任何文件即可直接体验。1.0.0 至 1.2.10 使用同一签名密钥，可直接覆盖安装并保留原有数据。

## 🧩 功能清单

### 对话预设与输出格式
- 预设是一段附加在系统提示词末尾的格式指令，控制每次回复的分段方式与 Markdown 排版；可在「设置 → 对话预设」管理，也可在对话页顶部的“输出预设”栏随时切换
- **预设内置插件自动加载**：解析酒馆预设里的 `extensions.regex_scripts` 与 `extensions.tavern_helper.scripts`（兼容顶层字段），显示/提示词正则会按酒馆顺序与角色卡正则合并执行，预设脚本自动进入隐藏脚本宿主运行
- 内置 5 套预设：
  - **剧情演绎 · 带选项**（默认）：固定 `### 场景` / `### 对白` / `### 进展` 三段式，台词用引用块，关键信息加粗，结尾给出 3 个 A/B/C 可点击选项
  - **沉浸小说 · 分层排版**：更自由的小标题分节、引用对白、加粗与斜体，不加选项
  - **聊天搭子 · 带选项**：短段落 + 要点列表，结尾给出 3 个可点击的接话选项
  - **效率助手 · 无选项**：先给结论，再用小标题、列表、表格或代码块结构化输出
  - **自由对话**：不附加任何格式指令，完全按模型默认方式回复
- 选项重生成：最新回复的选项卡片右上角有「换一批」按钮，只重新生成三个选项而不改动回复正文；模型输出不合格或与旧选项重复时会自动重试一次
- 结尾选项：系统提示词会要求模型按固定格式输出（`---`、`**接下来，你想怎么做？**`、`A.`/`B.`/`C.`）；应用在最新一条回复完成后自动解析出选项卡片，点击卡片直接发送对应文本（不会清空你正在输入的草稿）；旧消息中的选项保留为普通 Markdown 列表，方便回看
- 解析器兼容常见变体：无小标题但带 A/B/C 标号的列表、带小标题的 `-` 列表、`- **A.** 文本`、`1.` 编号选项等；普通正文末尾的要点列表不会被误判为选项
- 自定义预设：可填写名称、简介、多行格式指令，并单独开关“结尾生成可点击选项”；开启后可继续编辑该预设专属的**结尾选项提示词**（支持 `{{char}}` / `{{user}}` 宏与一键恢复默认）
- **导入酒馆预设**：支持 SillyTavern Chat Completion 预设 JSON（`prompts` / `prompt_order` / marker / 采样参数），导入后按原预设的条目顺序装配提示词并应用采样参数；原 JSON 完整保存，仍可追加格式指令或开启结尾选项
- 预设按对话隔离：切换只影响当前对话，下一次回复生效；删除预设时相关对话自动改回跟随默认
- 持久化：`chatPresets`、`activePresetId` 保存在 `settings.json`，对话自身的 `presetId` 保存在对话 JSON 中（为空表示跟随默认）

### Markdown 渲染
- 标题 H1–H6：按级别区分字号字重，左侧带主题色强调条
- 段落与换行、分隔线
- 引用块：圆角卡片 + 左侧主题色竖条，支持多行与行内样式
- 列表：无序（• / ◦ / ▪ 分级）、有序（保留序号）、任务列表（☐ / ☑），支持缩进层级
- 表格：表头加粗、斑马纹、单元格行内 Markdown，按屏幕宽度比例分列并自动换行，无需左右拖动
- 代码块：等宽字体、语言标签，长行在屏幕宽度内自动折行，无需左右拖动；行内代码带底色
- 行内样式：`**粗体**`、`*斜体*`、`***粗斜体***`、`~~删除线~~`、`` `行内代码` ``、`[链接文字](url)`（链接以主题色下划线显示）

### 角色卡
- 导入格式：PNG（读取 `tEXt` / `iTXt` / `zTXt` 中的 `ccv3`、`chara` 数据）、JSON、CHARX（zip 内 `card.json`）
- 兼容版本：V1 扁平结构、`chara_card_v2`、`chara_card_v3`（`data` 包裹）
- 解析字段：名称、描述、性格、场景、开场白、备选开场白、示例对话 `mes_example`、系统提示词、历史后指令、作者的话、标签、作者、版本、世界书
- PNG 角色卡可直接使用原图作为头像；JSON 中的 `data:image` 头像也能识别
- 角色库支持搜索、多选导入、从空白创建、编辑（全部字段、备选开场白、世界书条目）、删除、导出 V2 JSON 分享

### 角色卡与预设插件兼容（类脑社区 HTML 前端 / 酒馆助手脚本）
- **HTML 前端渲染**：助手回复中的 HTML 代码块（```html）或裸 HTML 块会被切分出来，用独立 WebView 渲染；其余内容继续走 Markdown 渲染。支持内联 `<script>`、CSS、SVG、Canvas 与表格，高度自动适应内容并像酒馆一样融入正文流，窄屏自动适配宽度；主题色通过 CSS 变量注入（`--xuyu-primary`、`--xuyu-bg`、`--xuyu-surface`、`--xuyu-fg`、`--xuyu-outline`）
- **沙箱与网络**：默认禁止 file/content 访问与页面跳转；可在「设置 → 角色卡扩展」关闭“允许前端加载外部资源”，关闭后卡片只能运行自带代码（适合不信任的卡）
- **角色卡脚本**：解析 `extensions.tavern_helper.scripts`（脚本树，支持文件夹嵌套与继承启用状态、`button.buttons` 按钮）及旧版 `TavernHelper_scripts`，在隐藏 WebView 里按顺序执行已启用脚本；顶栏菜单可「重新运行卡脚本」
- **脚本按钮**：脚本通过 `replaceScriptButtons` / `appendInexistentScriptButtons` 上报的按钮会显示在输入栏上方，点击触发对应的 `eventOnButton` 回调
- **正则脚本**：解析 `regex_scripts` / `regexScripts`（兼容 TavernHelper 的 `find_regex` / `replace_string` / `source` / `destination` 写法），用于消息显示（`display`）和提示词发送（`prompt`）两个方向
- **变量与楼层数据**：聊天级、角色级、全局、脚本级、楼层级（`ChatMessage.dataJson`）变量随对话 JSON 持久化；`triggerSlash('/send ...')`、`createChatMessages` 等可改写对话、触发重新生成或停止生成
- 兼容层脚本位于 `assets/xuyu-shim.js`，在 WebView 内提供 `window.TavernHelper`、裸全局函数（`getVariables`、`getChatMessages`、`triggerSlash`、`eventOn`…）、`SillyTavern` 与 `Mvu` 门面

### 变量框架（MVU / MagVarUpdate）与提示词模板（EJS · 兼容「提示词模板 / ST-Prompt-Template」插件）
- 在任意会进入提示词或显示在消息里的文本中使用 `<% ... %>` 即可执行 JavaScript（由隐藏 WebView 中的真实 JS 引擎运行，结果与浏览器一致）
- **生成前处理**：发送请求前对系统提示词、世界书条目、预设格式提示词、历史消息中的模板求值，再把结果交给模型；模板里改写的变量（`setvar` / `incvar` 等）会写回并持久化
- **楼层渲染**：消息显示时执行模板（支持 `setvar` 更新变量与按条件输出不同内容），`<%= %>` 会转义 HTML 并展开 `{{char}}` / `{{user}}` / `{{getvar::x}}` 等宏，`<%- %>` 原样输出（可输出 HTML 交给前端渲染）
- **内置函数**：`getvar` / `setvar` / `incvar` / `decvar` / `delvar` / `insvar`（`scope` 支持 `global`、`local`、`message`、`cache`、`initial`；`flags` 支持 `nx` / `xx` / `n` / `nxs` / `xxs`；`results` 支持 `old` / `new` / `fullcache`）、`getChatMessage(s)`、`getwi` / `getWorldInfo`、`getchar`、`getpreset`、`print`、`define`、`evalTemplate`、`parseJSON`、`jsonPatch`、`patchVariables`、`matchChatMessages`、`execute`、`injectPrompt` 等
- **内置常量**：`variables`（按 全局 → 角色 → 初始 → 局部 → 历史楼层 合并）、`charName`、`userName`、`chatId`、`characterId`、`lastMessageId`、`lastUserMessage`、`lastCharMessage`、`runType`；渲染时额外提供 `message_id`、`swipe_id`、`name`、`is_last`、`is_user`
- **世界书装饰器**：条目开头可写 `@@if <表达式>`、`@@private`、`@@activate` / `@@always_enabled`、`@@dont_activate`、`@@generate_before` / `@@generate_after`、`@@render_before` / `@@render_after`、`@@iframe [标题]`；标题（备忘）可使用 `[GENERATE:BEFORE]`、`[GENERATE:AFTER]`、`[RENDER:BEFORE]`、`[RENDER:AFTER]`、`[InitialVariables]`
- 可在「设置 → 角色卡扩展」中关闭「提示词模板（EJS）」

### 对话体验
- Agent 风格界面：助手消息无气泡、带头像、完整 Markdown 渲染；用户消息右侧主题色气泡；底部圆角输入栏，流式输出时切换为停止按钮
- 每个角色可拥有多个对话：新建、切换、重命名、清空（恢复开场白）、删除
- 开场白多版本随机出现，可在对话顶部左右切换
- 消息支持复制、编辑、删除；回复支持重新生成，旧版本保留为可切换的备选版本
- 流式 SSE 输出与停止生成；失败时在消息卡片内展示错误并可重试
- 推理模型返回的 `reasoning_content` / `reasoning` / `thinking` / `thought` 会折叠显示为“思考过程”
- 对话可导出为 Markdown 并调用系统分享

### API 配置
- 多接口配置管理：新建、编辑、删除、设为当前接口
- 三种协议：OpenAI 兼容（`/chat/completions`）、Anthropic（`/v1/messages`）、Google Gemini（`:streamGenerateContent?alt=sse` / `:generateContent`）
- 内置 12 个预设：OpenAI、DeepSeek、OpenRouter、硅基流动、Kimi / 月之暗面、通义千问 / 阿里百炼、智谱 GLM、Anthropic Claude、Google Gemini、Ollama、LM Studio、自定义
- 可配置：名称、Base URL、API Key、模型、Temperature、Top P、Max Tokens、上下文窗口、是否流式
- 支持「获取模型列表」（各服务商 `/models` 接口）并下拉选择，以及「测试连接」
- API Key 仅保存在应用私有目录，不会上传到第三方

### 提示词与设定
- 全局系统提示词、用户称呼、用户人设、世界书扫描深度
- 提示词拼装顺序：全局提示词 → 角色专属系统提示词 → 内置默认；再注入用户/角色设定、场景、世界书、示例对话、历史记录、历史后指令、**输出格式预设**
- 宏替换：`{{char}}`、`{{user}}`、`{{getvar::变量名}}`、`{{getglobalvar::变量名}}`、`{{newline}}`（预设与选项指令中的宏同样会替换）
- 世界书条目支持：常驻 / 关键词触发、次要关键词（AND 逻辑）、触发顺序、插入位置（角色设定前 / 后 / 按深度插入聊天记录）、启用开关
- 历史记录按估算 token 数裁剪，优先保留最新消息
- `mes_example` 支持用 `<START>` 分隔多段示例对话

### 设置与外观
- 主题：浅色 / 深色 / 跟随系统
- 4 套强调色：暮紫、海盐、松针、落日；Android 12+ 可选 Material You 动态取色
- 角色卡扩展：自动运行角色卡脚本（默认开）、提示词模板 EJS（默认开）、允许前端加载外部资源（默认开，关闭后仅运行卡片自带代码）
- 数据重置：一键恢复到初始示例角色与内置预设

### 本地存储
- 所有数据保存在应用私有目录 `filesDir/xuyu/` 下：`characters.json`、`profiles.json`、`settings.json`、`chats/<chatId>.json`、`avatars/<characterId>.<ext>`
- 1.2.0 新增字段（均带默认值，旧数据自动兼容）：角色的正则/脚本/助手变量/扩展原始 JSON，消息的楼层变量 `dataJson`，对话的 `variablesJson` / `characterVarsJson` / `scriptVarsJson`，设置里的 `globalVariablesJson`、`autoRunCardScripts`、`allowExternalFrontend`、`promptTemplateEnabled`
- 写入采用“临时文件 + 重命名”原子写入，降低写入中断导致数据损坏的风险
- 无网络权限以外的敏感权限；不收集、不上传任何用户数据

## 🚀 快速上手

1. 前往 [GitHub Releases](https://github.com/ikazuchiOvO/xuyu/releases/latest) 下载并安装 `Xuyu-1.2.10.apk`（首次安装需在系统设置中允许“安装未知来源应用”；已装旧版本可直接覆盖升级）。
2. 打开应用，可以先在首页的示例角色「苏晚」上点「开始对话」体验界面；发送第一条消息时如果还没配置 API，应用会引导你前往新建接口。
3. 在「设置 → API 接口 → 新建」里选择一个预设（如 DeepSeek、通义千问、Kimi、OpenAI 等），填入 API Key；Ollama / LM Studio 等本地服务不需要 Key，把地址改成本机或局域网地址即可。
4. 点击「获取模型」拉取模型列表并选择，或手动填写模型名；点「测试连接」确认可用后保存，并设为当前接口。
5. 回到对话页发送消息。回复会按当前预设输出 Markdown 结构，结尾的 A/B/C 选项会显示成可点击卡片；点对话顶部的“输出预设”栏可以随时切换预设（例如换成“自由对话”关闭固定格式与选项）。
6. 要定制自己的格式：进入「设置 → 对话预设」，点「新建预设」，填写格式指令并决定是否开启“结尾生成可点击选项”。也可以在对话的预设面板里点「管理预设」。
7. 导入自己的角色卡：进入「角色」页点导入，选择传到手机里的 PNG / JSON / CHARX 文件（仓库的 `samples/` 下有两张现成的示例卡）。带 HTML 前端、酒馆助手脚本或提示词模板的角色卡导入后即可在对话中生效；可在「设置 → 角色卡扩展」里按需开关相关能力。

> 应用允许明文 HTTP 流量（`usesCleartextTraffic="true"`），方便连接局域网内的 Ollama / LM Studio；公网服务请使用 HTTPS。

## 🔧 从源码构建

环境要求：JDK 17、Android SDK（Platform 35、Build-Tools 35.0.0）、可访问 Maven 仓库的网络。工程自带 Gradle 8.9 Wrapper。

```bash
cd Xuyu
# local.properties 中写入你的 Android SDK 路径（源码压缩包内未包含该文件）
echo "sdk.dir=/path/to/android-sdk" > local.properties

# 调试版
./gradlew :app:assembleDebug        # 产物：app/build/outputs/apk/debug/app-debug.apk

# 单元测试（102 个用例）
./gradlew :app:testDebugUnitTest

# 正式版（R8 压缩 + 资源压缩）
./gradlew :app:assembleRelease      # 产物：app/build/outputs/apk/release/app-release.apk
```

### 关于签名

`app/build.gradle.kts` 在 `Xuyu` 项目的上一级目录查找 `keystore/xuyu-release.jks`（或环境变量 `XUYU_KEYSTORE` 指定的路径），存在则自动用于 release 签名，相关参数：

| 参数 | 默认值 | 覆盖用环境变量 |
| --- | --- | --- |
| keystore 路径 | `../keystore/xuyu-release.jks` | `XUYU_KEYSTORE` |
| storePassword | `（本地默认，不在仓库保存）` | `XUYU_STORE_PASSWORD` |
| keyAlias | `xuyu` | `XUYU_KEY_ALIAS` |
| keyPassword | `（本地默认，不在仓库保存）` | `XUYU_KEY_PASSWORD` |

本次交付的正式版 APK 已使用上述本地生成的密钥签名（证书 SHA-256：`06b2891a53dae53f2b5b4d00038937e3e8a0e97a2d504c58a20a5590b922fdad`）。该密钥仅用于本地开发交付，**如果计划上架应用商店或长期维护，请自行生成新的 keystore 并妥善保管**；源码压缩包未包含 keystore。若找不到 keystore，release 构建会产出未签名 APK。

## 📁 工程结构

```
Xuyu/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/java/com/xuyu/chat/
│       │   ├── MainActivity.kt
│       │   ├── model/Models.kt              # 数据模型（含 ChatPreset、Chat.presetId）
│       │   ├── core/
│       │   │   ├── CardParser.kt            # PNG/JSON/CHARX 角色卡解析与导出（含 extensions 正则/脚本）
│       │   │   ├── PromptBuilder.kt         # 提示词拼装、宏替换、世界书触发/装饰器、历史裁剪、预设注入
│       │   │   ├── RegexEngine.kt           # 酒馆正则引擎（显示 / 提示词两个方向）
│       │   │   ├── VariableStore.kt         # 变量树解析、路径读写、深合并
│       │   │   ├── FrontendSplitter.kt      # 把回复切成 Markdown 段与 HTML 前端段
│       │   │   ├── Decorators.kt            # 世界书 @@ 装饰器与 [GENERATE]/[RENDER] 标记解析
│       │   │   ├── TemplateEngine.kt        # 提示词模板请求构造 / 响应解析
│       │   │   ├── Presets.kt               # 5 套内置对话预设与选项指令
│       │   │   ├── ChoiceParser.kt          # 解析回复结尾的 A/B/C 选项
│       │   │   ├── MarkdownParser.kt        # 纯 Kotlin Markdown 块级解析器（标题/列表/引用/代码/表格）
│       │   │   ├── ApiPresets.kt            # 12 个 API 预设
│       │   │   ├── SseParser.kt             # OpenAI/Anthropic/Gemini 流式与完整响应解析
│       │   │   ├── SampleData.kt            # 内置示例角色
│       │   │   └── ExportUtils.kt           # Markdown / JSON 导出
│       │   ├── data/
│       │   │   ├── JsonStore.kt             # JSON 序列化（含预设、扩展字段与旧数据迁移）
│       │   │   ├── FrontendBridge.kt        # 前端/模板页 HTML 组装、状态快照与主题变量
│       │   │   ├── AppRepository.kt         # 本地持久化
│       │   │   ├── ApiRequests.kt           # 各协议请求构造与地址规范化
│       │   │   └── ChatEngine.kt            # OkHttp 流式/非流式请求、模型列表
│       │   └── ui/
│       │       ├── AppViewModel.kt          # 状态、导航与业务操作（含预设 CRUD / 选择）
│       │       ├── XuyuApp.kt               # 根界面与三 Tab 框架
│       │       ├── theme/Theme.kt           # 主题、配色、字体、圆角
│       │       ├── components/
│       │       │   ├── Components.kt        # 头像、通用组件、对话框
│       │       │   ├── Markdown.kt          # Markdown 渲染（标题强调条、引用卡片、表格、嵌套列表）
│       │       │   ├── AppIcons.kt
│       │       │   ├── Frontend.kt          # HTML 前端 WebView、TavernHelper 脚本宿主
│       │       │   ├── TemplateHost.kt      # 隐藏的 EJS 提示词模板宿主 WebView
│       │       │   └── ShareUtils.kt
│       │       └── screens/                 # 首页、角色库、角色详情/编辑、对话、预设管理/编辑、API、提示词、设置
│       ├── assets/
│       │   ├── xuyu-shim.js                 # 前端 / 脚本兼容层（TavernHelper 子集）
│       │   └── xuyu-template.js             # EJS 模板引擎 + 提示词模板内置函数
│       └── test/java/com/xuyu/chat/         # JVM 单元测试（102 个）
├── gradle/wrapper/                          # Gradle 8.9 Wrapper
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── gradlew / gradlew.bat
```

## ✅ 验证情况

- `:app:testDebugUnitTest`：102 个 JVM 单元测试全部通过，覆盖：
  - 角色卡解析（PNG tEXt/iTXt/zTXt、V1/V2/V3、ccv3 优先、data-uri 头像、错误处理、导出回读、两张示例卡真实解析）
  - 提示词构建、预设注入与宏替换、预设解析回退
  - 结尾选项解析（标准块、无标题 A/B/C、粗体与列表变体、编号选项、普通列表不误判、正文为空/流式中不完整输出不误判）
  - Markdown 块级解析（标题、嵌套与松散列表、任务列表、多行引用、代码块、表格与短行补齐、分隔线）
  - SSE 解析、API 请求构造、JSON 持久化（含预设与旧设置迁移）
  - 正则引擎（捕获组替换、placement / 方向 / 深度过滤、禁用与异常模式容错、substituteRegex 宏替换）
  - 变量树（路径读写、深合并、删除、字符串化）与前端分段（HTML 围栏、裸 HTML 块、普通代码块不误切、不平衡标签不卡死）
  - 角色卡扩展解析（`regex_scripts`、`tavern_helper` 文件夹嵌套与启用继承、旧字段兼容、导入导出与持久化往返）
  - 提示词模板请求构造（生成请求、楼层渲染请求与 `[RENDER:AFTER]` 注入、响应解析）与世界书装饰器（`@@if` / `@@private` / `@@generate_before` / `@@dont_activate`）
- `ChoiceRegenerationTest`（6 项）覆盖只替换选项块并保留正文/标题/尾部、独立选项解析（A–C、代码块、列表、JSON 数组、思考标签、引用行、同一行多选项）、选项重生成请求构造与预设要求传递（1.2.5 新增，1.2.6/1.2.7 扩充）
- `StPresetTest`（6 项）覆盖酒馆预设解析、`prompt_order` 组优先级与启用语义、marker 装配与角色卡覆盖、用户/示例消息顺序、深度注入与采样参数覆盖（1.2.4 新增）
- 模板引擎 `assets/xuyu-template.js` 另外用 Node.js 做了离线验证：条件 / 循环 / 异步 `await getwi()` / `getchar()` / `print` / `setvar` / `getGlobalVar`、`<%=` 转义与 `<%-` 原样输出、楼层变量作用域均按预期工作
- 对 release APK 的 `classes.dex` 做了 `dexdump` 校验：确认 `HostBridge` / `TemplateBridge` 在 R8 压缩后仍是 public 类，且 `postMessage` 方法保留了 `VISIBILITY_RUNTIME @JavascriptInterface` 注解（1.2.1 修复项）
- `ChoiceParserTest` 新增「选项下方还有内容 / 代码块围栏 / 正文编号列表」用例（1.2.3 修复项）
- `MvuEngineTest`（5 项）覆盖 `<VariableInsert>` JSON5 合并、`_.set / _.add / _.insert / _.delete` 命令、`<JSONPatch>` 旧协议、`[InitVar]` 初始变量与成对变量格式、未闭合协议块与状态栏占位符处理；当前总计 102 个 JVM 单元测试全部通过
- 兼容层 `assets/xuyu-shim.js` 与前端渲染的 WebView 行为由 JVM 单测与页面脚本静态校验覆盖；自动化构建环境未配置模拟器，真机交互效果以实际设备体验为准
- `:app:assembleDebug` 与 `:app:assembleRelease` 均构建成功；release APK 经 `apksigner verify` 验证签名有效、`zipalign -c 4` 对齐校验通过，并通过 `aapt2 dump badging` 确认包名、版本、应用名、minSdk/targetSdk 与启动 Activity 正确。
- 构建环境为无图形界面的 Linux 容器，未配置模拟器；已通过编译、静态检查与核心逻辑单测保证基础质量，建议首次安装后实际体验主要流程（尤其是不同模型是否严格遵循预设格式）。

## ⚠️ 已知限制与后续方向

- 结尾选项的呈现依赖模型遵循预设格式：使用能力较弱或不服从指令的模型时，可能不输出选项或格式不标准。此时消息仍按普通 Markdown 显示，可切换预设或直接手动输入；也可以编辑预设的格式指令加强约束。
- 选项解析只作用于最新一条已完成的助手回复；点击选项会直接发送该文本，暂不支持发送前二次编辑。
- Markdown 渲染为轻量自实现：支持常用标题、段落、引用、列表、表格、代码块、分隔线和行内样式；行内 HTML 仍按文本显示（块级 HTML 会交给前端沙箱渲染）；不支持脚注、数学公式、图片嵌入与可点击超链接（链接仅以主题色下划线显示）。
- **角色卡插件的兼容范围**：WebView 沙箱提供的是酒馆助手（TavernHelper）常用 API 的兼容子集，依赖完整 jQuery / lodash / Vue / Zod 等外部库的脚本、依赖 SillyTavern 扩展接口（`generateRaw` / 图像生成 / socket.io 等）的脚本、MVU 的额外模型解析（`invokeExtraModelWithStrategy`）与 Zod 校验、`@INJECT` 提示词注入尚未实现；MVU 的 `<VariableInsert>` / `_.set` 等命令与 `<JSONPatch>` 已由原生引擎解析并隐藏；脚本报错会被沙箱捕获并记录日志，不会导致应用崩溃。
- **酒馆预设的兼容范围**：支持 Chat Completion 预设（`prompts` + `prompt_order` + 采样参数），预设内置的显示/提示词正则与酒馆助手脚本已支持自动加载；暂不支持 Text Completion 预设（`story_string` / `instruct` 模板），`assistant_prefill` 与扩展配置不会单独导入
- **提示词模板的兼容范围**：EJS 模板由真实 JS 引擎执行，但 `[GENERATE:idx:BEFORE/AFTER]`、`[GENERATE:REGEX:...]`、`@@preprocessing`、`@@preload` 预加载阶段、YAML 格式的 `[InitialVariables]`、`faker` 真实随机数据与 Zod 变量校验未实现；`getpreset` 目前返回空字符串；模板报错时该条文本会原样保留。
- **安全提示**：角色卡脚本与 HTML 前端会在 WebView 沙箱里执行任意 JavaScript，并可通过桥接修改对话内容与变量；虽然默认禁止文件访问与页面跳转，仍建议只导入可信来源的角色卡。可在「设置 → 角色卡扩展」关闭“自动运行角色卡脚本”“提示词模板（EJS）”或“允许前端加载外部资源”。
- 未实现多角色群聊、对话分支树、语音朗读（TTS）、图像生成 / 识图多模态输入、云端同步或 WebDAV 备份。
- 世界书仅做基于最近 N 条消息的单轮关键词匹配，不含递归扫描、正则键、概率触发与向量检索。
- 上下文长度为估算值（非各模型精确 tokenizer）；超长时从最早的历史消息开始裁剪。
- 角色卡 `extensions` 中仅保留 `regex_scripts` 与 `tavern_helper`（脚本/变量），其他酒馆扩展字段在编辑或重新导出后可能丢失；导出格式为 V2 JSON。
- 角色卡数据与 API Key 以明文 JSON 保存在应用私有目录（其他应用无法访问），如设备已 root 或做完整备份请注意密钥安全。
- 仅支持 Android 8.0+；应用内文字目前为简体中文。

## 📝 更新日志

> 每个版本的安装包与源码包见 [GitHub Releases](https://github.com/ikazuchiOvO/xuyu/releases)。

### 1.2.10 更新内容

- **修复预设格式化 HTML 被挤在带内部滚动条的小框里、默认像被折叠的问题**：此前 WebView 把 JS 返回的 CSS 像素高度又除以了一次屏幕密度（导致容器只有内容高度的约 1/3），并且高度上限被硬编码为 640dp，超出部分只能在 WebView 内部上下滑动；同时 WebView 会拦截竖向手势。现在按 `width=device-width` 下 1 CSS px = 1dp 正确换算，移除 640dp 限制（仅保留 16000dp 安全上限），WebView 高度随内容完整展开，不再有内部滚动条。
- **让消息 HTML 像酒馆一样融入正文流**：关闭 WebView 自身滚动，并允许外层聊天列表接管竖向滑动；长回复里的状态栏、`Date Summary` 等 HTML 片段与普通 Markdown 正文一样整条展开，直接滑动整个对话即可阅读，不再需要在单独的小框里滑动。
- **修复窄屏下预设 HTML 横向被裁切、文字显示不全**：在消息 HTML 页面尾部注入布局保护样式，并增加自适应脚本，自动把超宽的固定宽度块、表格、`nowrap` 行与不换行长文本约束到手机宽度内并按需换行，无需横向滑动即可看全内容；同时防止预设里的 `body/html` 样式把页面重新变成固定高度或内部滚动容器。
- **Markdown 文本块自动换行**：代码块不再横向滚动，长行在屏幕宽度内自动折行；表格也改为按屏幕宽度比例分配列宽并自动换行，不需要左右拖动查看。
- 现有 101 个 JVM 单元测试保持通过（新增前端页面布局回归用例后共 102 个）。

<details>
<summary><b>查看更早版本更新记录（1.2.9 – 1.1.0）</b></summary>

### 1.2.9 更新内容

- **预设内置插件现在会自动加载**：导入类脑/SillyTavern Chat Completion 预设后，会解析 `extensions.regex_scripts`（兼容顶层 `regex_scripts`）与 `extensions.tavern_helper.scripts`（兼容顶层脚本数组），无需重新导入旧预设。
- **预设正则同时作用于显示与提示词**：遵循 `placement`、`markdownOnly` / `promptOnly`、`minDepth` / `maxDepth`、`substituteRegex`、`trimStrings`，并按酒馆顺序先执行预设正则、再执行角色卡作用域正则；预设内的酒馆助手（TavernHelper）脚本会与角色卡脚本一起在隐藏脚本宿主中自动运行。
- **像酒馆一样隐藏自定义标签**：针对 `<aftertalk>...</aftertalk>`、`<story_scene>...</story_scene>` 等预设输出标签，显示时按酒馆浏览器 DOM 的方式隐藏包装标签、保留内部内容；清理发生在选项解析前，因此标签包裹的正文和 A/B/C 选项都能正常显示为卡片。代码块 / 行内代码中的标签保持原样，由显示正则生成的 `div` / `style` 等前端 HTML 继续交给 WebView 沙箱渲染。
- **酒馆助手兼容层增强**：新增 `getPresetNames()`、`getTavernRegexes()`、`formatAsTavernRegexedString()` 的预设/角色卡正则支持，脚本宿主启动时可读取当前预设名与合并后的正则列表。
- 设置页文案更新为「预设与角色卡扩展 / 自动运行预设与角色卡脚本」；预设摘要会显示内置正则与脚本数量。新增 `PresetCompatibilityTest`（8 项），共 **101 个 JVM 单元测试**全部通过。
- 说明：酒馆原生 JS 运行时能力庞大，当前兼容层已打通预设正则、EJS 提示词模板、酒馆助手脚本、MVU 变量与 HTML 前端常见链路，但无法保证所有第三方酒馆助手 API 都 100% 等价；遇到缺失 API 时会保留原文而不崩溃，可继续按具体插件补齐。

### 1.2.8 更新内容

- **「结尾选项」提示词现在可以按预设单独编辑**：在「设置 → 对话预设」编辑任意普通预设（含酒馆导入预设）并打开「结尾生成可点击选项」后，原来的只读预览会变为可编辑文本框，可自由修改每次追加到系统提示词末尾的选项要求；支持 `{{char}}`、`{{user}}`、`{{newline}}` 宏，右上角「恢复默认」可一键填回内置默认文本。
- 自定义的选项提示词保存在 `ChatPreset.choicesPrompt` 中，每个预设独立互不影响；留空或与默认文本一致时按内置默认处理，旧版本设置文件无需迁移即可兼容。关闭「结尾生成可点击选项」时仍会保留已填写的内容，但不会追加到提示词中。
- **所有相关链路统一使用自定义提示词**：普通预设对话、酒馆导入预设对话的主回复装配，以及最新回复的「换一批」选项重生成，都会用该预设的 `choicesPrompt` 替代内置的结尾选项规则。
- 预设列表预览会区分“使用自定义选项提示词”和“使用默认选项提示词”；`PromptBuilderTest`、`ChoiceRegenerationTest`、`JsonStoreTest` 已扩充对应断言，共 93 个 JVM 单元测试全部通过。

### 1.2.7 修复内容

- **修复「换一批」没有按照预设要求生成选项的问题**：之前选项重生成只发送了内置的通用提示词，没有携带当前对话预设，因此模型无法遵守预设里的选项格式、字数、视角、语气或内容限制。现在请求会附带当前预设约束：
  - 普通预设：携带 `formatPrompt`；开启“结尾选项”时同时携带结尾选项规则。
  - 酒馆（SillyTavern）导入预设：从 `prompt_order` 中挑选已启用且与“选项 / 选择 / 下一步 / 行动 / 输出格式 / 风格 / 要求”等相关的提示词条目（优先选项相关条目，跳过 marker 和已禁用条目），展开宏后放入预设要求区。
  - 提示词明确声明“预设要求优先于通用字数与风格说明”，并要求新选项参考当前选项的格式、句式、长度与风格但不得重复内容；同时仍只输出三行选项，不输出预设里的场景/对白/进展等正文模板。
  - 若模型仍然整段复述了预设格式的正文（其中可能夹带其他编号列表），解析器会按连续选项块截取末尾的 A/B/C 选项，只替换原消息的选项行，不会把整段正文塞进选项卡片。
- `ChoiceRegenerationTest` 新增预设要求传递用例（共 6 项），总计 93 个 JVM 单元测试全部通过。

### 1.2.6 修复内容

- **修复「换一批」提示“模型返回的选项格式异常，请重试”的问题**：
  - 此前把选项请求的输出上限强行压到 256–512 tokens，思考型/推理模型（如 Qwen 系列）会把额度全部耗在思考过程上，`content` 返回为空，导致解析不到选项。现保留当前配置的 `maxTokens`（至少 1024、至多 4096），重试时翻倍至 8192，并在提示词与重试提醒中明确要求“不要输出思考过程，直接给出最终三行选项”。
  - 放宽输出解析：自动剥离泄露到正文的 `<think>` / `<reasoning>` / `<analysis>` 思考块；支持 `> A. …` 引用行、同一行 `A. …；B. …；C. …`、JSON 数组或 `{"options":[...]}`、代码块围栏、Markdown 粗体、中文标点、编号/列表以及带前言说明的输出；生成的选项标签统一整理为 A/B/C。
  - 仍未解析成功时区分提示：`content` 为空提示可能是输出上限不足；与旧选项相同提示再试一次；其他情况显示模型返回的前 24 个字符，便于定位；同时写入 logcat 标签 `XuyuChoices`（含正文长度、思考长度、内容预览）。失败时不会改动原回复。
- `ChoiceRegenerationTest` 新增解析鲁棒性用例（共 5 项），总计 92 个 JVM 单元测试全部通过。

### 1.2.5 更新内容

- **结尾选项支持「换一批」**：最新一条回复的选项卡片标题栏右侧新增「换一批」按钮。点击后只向模型重新请求 3 个下一步选项，回复正文、选项标题/分隔线、以及选项后方的状态栏/HTML 尾部内容都保持不变，仅替换 A/B/C 三行选项。生成期间按钮显示「生成中…」并暂时禁用旧选项点击，旧选项仍可见。
- **新选项请求**：携带角色最新回复正文（不含选项块）、当前旧选项（明确要求避开）和最近 4 条对话上下文，使用当前 API 配置与预设采样参数（温度至少 0.8，输出上限收紧到 256–512 tokens 以加快返回）。
- **结果校验与自动重试**：兼容模型输出 `A./B./C.`、列表符号、代码块或 JSON 数组；若格式异常、不足 3 个或与旧选项完全相同，会自动重试一次并加强格式提醒；仍失败则保留原选项并给出提示，不会破坏原回复。
- 新增 `ChoiceRegenerationTest`（4 个用例），共 91 个 JVM 单元测试全部通过。

### 1.2.4 更新内容

- **支持直接导入 SillyTavern（酒馆）Chat Completion 预设 JSON**：在「设置 → 对话预设」点击「导入酒馆预设（JSON）」，选择一个或多个酒馆预设文件即可导入并设为默认预设；预设卡片会显示「酒馆预设」标记、启用的提示词条数以及采样参数摘要。
- **按酒馆语义装配提示词**：
  - 读取 `prompts[]` 与 `prompt_order[]`，单聊优先采用 `character_id = 100001`（全局默认组），缺失时回退到 `100000` 或第一组；排序槽位的 `enabled` 布尔值为准，缺失时回退到条目自身的 `enabled !== false`，因此社区预设里 `system_prompt: false` 的写作风格、思考链等条目也会正常生效。
  - 展开内置 marker：`worldInfoBefore` / `worldInfoAfter`、`charDescription` / `charPersonality` / `scenario`、`personaDescription`、`dialogueExamples`、`chatHistory`；`main` 可被角色卡 `system_prompt` 覆盖，`jailbreak` 可被角色卡 `post_history_instructions` 覆盖，并支持 `{{original}}` 回落原预设内容。
  - 支持 `user` / `assistant` 角色的提示词条目（作为历史前的引导消息发送）、`injection_position = 1` 的绝对深度注入（`injection_depth`），以及 `wi_format`、`personality_format`、`scenario_format` 包裹格式。
  - 兼容旧版顶层 `system_prompt` / `post_history_instructions` 字段；没有 `prompt_order` 时按声明顺序装配，保证导入后立即可用。
- **应用预设采样参数**：导入预设中的 `temperature`、`top_p`、`openai_max_tokens` / `max_tokens`、`openai_max_context` / `max_context`、`frequency_penalty`、`presence_penalty` 会在生成时叠加到当前 API 配置（OpenAI 兼容接口发送 `frequency_penalty` / `presence_penalty`，Gemini 写入 `generationConfig`）。
- 导入的预设仍可编辑名称、简介、追加额外格式指令、开关结尾选项，原酒馆 JSON 会被完整保留；新增 `StPresetTest`（6 个用例），共 87 个 JVM 单元测试全部通过。

### 1.2.3 修复内容

- **修复「结尾选项」下方还有内容时选项不生效的问题**：此前选项解析只从消息最后一行往回扫，只要模型在选项后多输出内容（例如状态栏 HTML、占位符、补充说明、附注），整块选项就会被当成普通文字显示。现在 `ChoiceParser` 会定位消息中任意位置连续的选项块（2–8 项，A–E / 1–5 编号或带“选项/下一步”等标题的项目符号列表），选项照常变成可点击卡片，选项下方的内容（`ParsedMessage.tail`）会渲染在卡片之后，不会被丢弃。
- 避免误判：代码块（``` / ~~~ 围栏）里的列表不解析为选项；正文中段出现的纯数字步骤列表如果没有选项类标题，也不会被当成选项。
- 新增 2 个 `ChoiceParserTest` 用例，共 81 个 JVM 单元测试全部通过。

### 1.2.2 修复内容

- **解析并隐藏 MVU / MagVarUpdate 变量协议块**（解决类脑变量卡回复里仍显示 `<VariableInsert>{...}`、`<UpdateVariable>...` 等“代码”的问题）：
  - 原生实现变量引擎 `MvuEngine`：解析模型回复中的 `<VariableInsert>{...}</VariableInsert>`（支持 JSON5 注释、尾逗号、单引号，深合并进 `stat_data`）与 `<UpdateVariable>` 中的 `_.set` / `_.add` / `_.insert` / `_.delete` / `_.move` 命令（兼容二参 / 三参 `_.set`、旧的 `<JSONPatch>` 宽松 RFC 6902、`<VariableDelete>`、`<FullVariableUpdate>`），也兼容世界书 `[InitVar]` 条目的初始变量和 `[值, 说明]` 成对变量格式。
  - 变量写回聊天变量 `stat_data` / `display_data`（提示词模板 `getvar('stat_data')`、`{{getvar::stat_data}}` 可直接读取），同时挂到当前生效楼层的 `data`（`Mvu.getMvuData()`、`getChatMessages().data`、状态栏前端可读取）；协议块会从消息正文和后续提示词历史中移除，不再原样显示或被模型模仿。
  - 打开旧对话时自动“结算”历史消息里的协议块（`settleMvu`）：清理旧正文并补齐变量，无需重新生成；生成完成后也会立即解析，流式截断留下的半截协议块会在展示层隐藏。
  - 酒馆助手兼容层 `Mvu` 接口补全：`getMvuData` 返回 `stat_data` / `display_data` / `initialized_lorebooks`，`replaceMvuData` 保留完整字段，`parseMessage` 占位实现；宿主变量变化时向脚本派发 `mag_variable_update_ended` 事件（`eventOn` 与 `document` 两种监听方式都支持）。
  - 卡片自己的 `StatusPlaceHolder` 展示正则仍优先执行，占位符在正文里保留给正则替换；正则未处理时展示层兜底隐藏。
- 新增 `MvuEngineTest`（5 个用例），共 79 个 JVM 单元测试全部通过。

### 1.2.1 修复内容

- **修复酒馆助手脚本与提示词模板完全不生效的问题**（表现为回复里的 `<% ... %>` / HTML 标签原样显示）：根本原因是 WebView 的 JS 桥接类 `HostBridge`、`TemplateBridge` 被声明为 Kotlin `private` 顶层类，在 JVM 中编译为包私有类，WebView 通过反射调用 `@JavascriptInterface` 方法时无法访问，导致 JS 侧的 `XuyuHost.postMessage` 调不通——酒馆助手脚本收不到宿主回复、提示词模板引擎的 `template.ready` 也永远发不出去。现已将两个桥接类改为 `public`，并保留运行时注解（`-keepattributes *Annotation*`）。
- **修复模板引擎无法调用桥接方法**：`xuyu-template.js` 之前对注入的 Java 桥对象方法执行了 `.bind()`（宿主对象不是普通 JS Function，在 WebView 中会抛错导致整个模板脚本加载失败），现改为普通函数包装调用。
- **模板宿主更稳健**：首次启动等待 WebView 就绪的时间从 2.5 秒延长到 10 秒，失败会自动重试；若引擎仍未就绪或模板报错，会记录日志（logcat 标签 `XuyuTemplate`）并通过 Toast 给出节流提示，不再静默失败。
- **HTML 前端识别增强**：未标注语言（或标注错误）的围栏代码块里如果是 `<div>` / `<details>` / `<table>` / `<svg>` 等 HTML 片段，也会交给前端沙箱渲染，而不是当作普通代码块显示标签。
- 新增对应单元测试；1.2.1 时共 74 个 JVM 测试全部通过（1.2.2 新增 MVU 测试后共 79 个）。

### 1.2.0 更新内容

- **角色卡 HTML 前端（类脑社区常见形态）**：回复里的 HTML 代码块或原生 HTML 块（`<html>` / `<div>` / `<style>` / `<svg>` / `<details>` 等）不再被当成纯文本，而是在独立的 WebView 沙箱里渲染成可交互界面（状态栏、面板、折叠块、按钮等），支持内联 `<script>` 运行 JS；外观自动跟随应用深浅色主题，高度随内容自适应。
- **酒馆助手（TavernHelper / JS-Slash-Runner）脚本兼容**：导入角色卡时自动解析 `extensions.regex_scripts`（角色卡正则）与 `extensions.tavern_helper.scripts`（脚本树，含文件夹嵌套、启用状态、脚本按钮；兼容旧字段 `TavernHelper_scripts` / `TavernHelper_characterScriptVariables`），打开对话时自动在隐藏沙箱运行已启用的脚本，并在输入栏上方显示脚本上报的按钮。
- **酒馆助手常用 API 子集**：变量（`getVariables` / `replaceVariables` / `updateVariablesWith` / `insertOrAssignVariables` / `insertVariables` / `deleteVariable` / `getAllVariables`，作用域 global / chat / character / message / script / preset）、消息（`getChatMessages` / `setChatMessages` / `createChatMessages` / `deleteChatMessages` / `getLastMessageId`）、事件（`eventOn` / `eventOnce` / `eventEmit` / `eventOnButton` 及 `tavern_events.*`，随消息与生成状态差分派发）、`triggerSlash`（`/send` `/trigger` `/regenerate` `/stop` `/setvar` `/getvar` `/setglobalvar` `/addvar` `/echo` `/pass` 等）、`Mvu`（`getMvuData` / `replaceMvuData` / `events`）、`SillyTavern.getContext()` 精简门面、`toastr`、`substitudeMacros`、`getScriptId` / `replaceScriptButtons` 等脚本级函数。
- **角色卡正则引擎**：纯 Kotlin 实现 SillyTavern 正则脚本语义（`/pattern/flags`、`{{match}}` / `$1` / `$<name>` 替换、`trimStrings`、`placement`、`markdownOnly` / `promptOnly`、`minDepth` / `maxDepth`、`substituteRegex`），同时作用于回复显示与发送给模型的提示词。
- **提示词模板（EJS）兼容**：新增隐藏 WebView 执行的 **ST-Prompt-Template / EJS 引擎**，支持 `<% 代码 %>`、`<%= 表达式 %>`（转义）/ `<%- 表达式 %>`（原始输出）、`<%# 注释 %>`、`-%>` / `<%_ _%>` 裁剪；在发送给模型前处理系统提示词、世界书、预设与历史消息，在渲染楼层时处理消息内容（含变量更新与自定义显示）。
- **提示词模板内置 API**：`variables`、`getvar` / `setvar` / `incvar` / `decvar` / `delvar` / `insvar`（含 `scope: global/local/message/cache/initial`、`flags`、`results`、`merge` 与各作用域别名）、`getChatMessage(s)`、`getwi` / `getWorldInfoData`、`getchar` / `getCharData`、`getpreset`、`print`、`define`、`evalTemplate`、`parseJSON`、`jsonPatch`、`patchVariables`、`matchChatMessages`、`execute`（常用命令）、`_`（lodash 精简子集）、`faker` / `toastr` / `SillyTavern` 占位，以及 `charName` / `userName` / `chatId` / `lastMessageId` / `message_id` / `is_user` / `is_last` / `runType` 等上下文常量。
- **世界书装饰器与注入**：支持 `@@if`、`@@private`、`@@activate` / `@@always_enabled`、`@@dont_activate`、`@@generate_before` / `@@generate_after`、`@@render_before` / `@@render_after`、`@@iframe`，以及标题标签 `[GENERATE:BEFORE/AFTER]`、`[RENDER:BEFORE/AFTER]`、`[InitialVariables]`（JSON 形式）。
- **设置新增「角色卡扩展」**：可分别开关「自动运行角色卡脚本」「提示词模板（EJS）」「允许前端加载外部资源」；角色详情页会展示该卡携带的正则与脚本数量。
- 导入导出兼容：带插件字段的角色卡再次导出为 V2 JSON 时，`extensions.regex_scripts` 与 `extensions.tavern_helper`（脚本与变量）会一并保留。

### 1.1.0 更新内容

- **对话预设**：内置 5 套输出预设（剧情演绎·带选项、沉浸小说·分层排版、聊天搭子·带选项、效率助手·无选项、自由对话），支持新建、编辑、删除、设为默认、恢复内置预设。
- **固定格式 + 结尾选项**：每个对话顶部新增“输出预设”栏，可随时切换；开启“结尾选项”后，模型每次回复末尾都会按固定 Markdown 格式给出 3 个 A/B/C 行动选项，应用会自动把它们解析成**可点击的选项卡片**，点一下即作为下一条用户消息发送。
- **Markdown 层次升级**：新块级解析器支持标题（H1–H6）、嵌套/有序/任务列表、多行引用卡片、带语言标签的代码块、**Markdown 表格**、分隔线；行内支持粗体、斜体、粗斜体、删除线、行内代码与链接。标题带强调条、引用块带背景与左侧色条、表格带表头与斑马纹。
- 旧版本数据自动迁移：旧的 `settings.json` 与对话文件无需处理，升级后默认使用“剧情演绎 · 带选项”预设。

</details>

## 📄 开源协议

本项目源代码采用 [MIT License](LICENSE) 开源，欢迎学习、修改与分发；转载或发布衍生作品时请保留原作者版权声明与许可声明。应用使用的第三方依赖遵循各自的开源许可协议。

---

<div align="center">

**[⬆ 回到顶部](#絮语-xuyu)**

<sub>用 Kotlin 与 Jetpack Compose 构建 · 以 MIT 协议开源</sub>

</div>
