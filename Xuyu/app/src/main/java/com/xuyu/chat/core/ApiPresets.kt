package com.xuyu.chat.core

import com.xuyu.chat.model.ApiProvider

data class ApiPreset(
    val key: String,
    val label: String,
    val provider: ApiProvider,
    val baseUrl: String,
    val defaultModel: String,
    val hint: String,
    val keyOptional: Boolean = false
)

object ApiPresets {
    val all = listOf(
        ApiPreset(
            "openai", "OpenAI", ApiProvider.OPENAI,
            "https://api.openai.com/v1", "gpt-4o-mini",
            "OpenAI 官方接口，模型名可在“获取模型”里选择。"
        ),
        ApiPreset(
            "deepseek", "DeepSeek", ApiProvider.OPENAI,
            "https://api.deepseek.com/v1", "deepseek-chat",
            "推荐试试 deepseek-chat；也可填写 deepseek-reasoner，思考过程会单独折叠显示。"
        ),
        ApiPreset(
            "openrouter", "OpenRouter", ApiProvider.OPENAI,
            "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
            "一个密钥调用多家模型，模型名形如 anthropic/claude-3.5-sonnet。"
        ),
        ApiPreset(
            "siliconflow", "硅基流动", ApiProvider.OPENAI,
            "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3",
            "国内可直连的 OpenAI 兼容聚合服务。"
        ),
        ApiPreset(
            "moonshot", "Kimi / 月之暗面", ApiProvider.OPENAI,
            "https://api.moonshot.cn/v1", "moonshot-v1-8k",
            "月之暗面 Kimi 开放平台。"
        ),
        ApiPreset(
            "dashscope", "通义千问 / 阿里百炼", ApiProvider.OPENAI,
            "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus",
            "阿里云百炼的 OpenAI 兼容模式。"
        ),
        ApiPreset(
            "zhipu", "智谱 GLM", ApiProvider.OPENAI,
            "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash",
            "智谱开放平台的 OpenAI 兼容接口。"
        ),
        ApiPreset(
            "anthropic", "Anthropic Claude", ApiProvider.ANTHROPIC,
            "https://api.anthropic.com", "claude-3-5-haiku-latest",
            "使用 Anthropic Messages API，支持流式输出。"
        ),
        ApiPreset(
            "gemini", "Google Gemini", ApiProvider.GEMINI,
            "https://generativelanguage.googleapis.com", "gemini-2.0-flash",
            "使用 Gemini generateContent 接口，密钥通过查询参数传递。"
        ),
        ApiPreset(
            "ollama", "Ollama（本地）", ApiProvider.OPENAI,
            "http://10.0.2.2:11434/v1", "qwen2.5:7b",
            "本地模型无需密钥。真机请把 10.0.2.2 换成电脑的局域网 IP，例如 http://192.168.1.10:11434/v1。",
            keyOptional = true
        ),
        ApiPreset(
            "lmstudio", "LM Studio（本地）", ApiProvider.OPENAI,
            "http://10.0.2.2:1234/v1", "local-model",
            "在 LM Studio 中开启本地服务器后使用。真机请把 10.0.2.2 换成电脑的局域网 IP。",
            keyOptional = true
        ),
        ApiPreset(
            "custom", "自定义 OpenAI 兼容", ApiProvider.OPENAI,
            "", "",
            "填写任何兼容 /chat/completions 的服务地址，例如 one-api、New API 或自建网关。"
        )
    )

    fun guess(url: String): ApiPreset? {
        val u = url.lowercase()
        return all.firstOrNull { it.baseUrl.isNotBlank() && u.contains(it.baseUrl.lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/")) && it.key != "openai" }
            ?: all.firstOrNull { it.key != "custom" && it.baseUrl.isNotBlank() && u.startsWith(it.baseUrl.lowercase()) }
    }
}