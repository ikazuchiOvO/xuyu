package com.xuyu.chat.data

import com.xuyu.chat.core.SseParser
import com.xuyu.chat.core.StreamDelta
import com.xuyu.chat.model.ApiException
import com.xuyu.chat.model.ApiProfile
import com.xuyu.chat.model.ApiProvider
import com.xuyu.chat.model.GenerationResult
import com.xuyu.chat.model.PromptPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ChatEngine(private val client: OkHttpClient = defaultClient()) {

    suspend fun generate(
        profile: ApiProfile,
        payload: PromptPayload,
        onDelta: (StreamDelta) -> Unit
    ): GenerationResult {
        val streaming = profile.streaming
        val request = buildRequest(profile, payload, streaming)
        return if (streaming) {
            streamSse(request, profile.provider, onDelta)
        } else {
            val text = awaitText(request)
            val result = parseFull(profile.provider, text)
            if (result.content.isNotEmpty() || result.reasoning.isNotEmpty()) {
                onDelta(StreamDelta(result.content, result.reasoning))
            }
            result
        }
    }

    fun buildRequest(profile: ApiProfile, payload: PromptPayload, stream: Boolean): Request {
        val url = try {
            if (stream) ApiRequests.chatUrl(profile) else ApiRequests.nonStreamingUrl(profile)
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("接口地址无效：${e.message ?: "请检查 URL"}")
        }
        val bodyJson = ApiRequests.chatBody(profile, payload, stream).toString()
        val builder = try {
            Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA))
                .header("Accept", if (stream) "text/event-stream" else "application/json")
                .header("User-Agent", "Xuyu/1.0 (Android)")
        } catch (e: IllegalArgumentException) {
            throw ApiException("接口地址无效：${e.message ?: url}")
        }
        ApiRequests.headers(profile).forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    private suspend fun streamSse(
        request: Request,
        provider: ApiProvider,
        onDelta: (StreamDelta) -> Unit
    ): GenerationResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(ApiException(friendlyNetworkError(e)))
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!cont.isActive) return
                    try {
                        val body = resp.body ?: throw ApiException("服务端没有返回内容")
                        if (!resp.isSuccessful) {
                            val err = body.string()
                            throw ApiException(httpErrorMessage(resp.code, err), resp.code)
                        }
                        val contentType = resp.header("Content-Type").orEmpty().lowercase()
                        if (contentType.contains("application/json")) {
                            val text = body.string()
                            val result = parseFull(provider, text)
                            if (result.content.isNotEmpty() || result.reasoning.isNotEmpty()) {
                                onDelta(StreamDelta(result.content, result.reasoning))
                            }
                            if (cont.isActive) cont.resume(result)
                            return
                        }

                        val content = StringBuilder()
                        val reasoning = StringBuilder()
                        val source = body.source()
                        while (!call.isCanceled()) {
                            val line = source.readUtf8Line() ?: break
                            val trimmed = line.trim()
                            if (trimmed.isEmpty() || trimmed.startsWith(":") || !trimmed.startsWith("data:")) continue
                            val data = trimmed.removePrefix("data:").trim()
                            if (data == "[DONE]") break
                            val delta = when (provider) {
                                ApiProvider.OPENAI -> SseParser.parseOpenAiSseData(data)
                                ApiProvider.ANTHROPIC -> SseParser.parseAnthropicSseData(data)
                                ApiProvider.GEMINI -> SseParser.parseGeminiSseData(data)
                            }
                            if (delta != null && (delta.content.isNotEmpty() || delta.reasoning.isNotEmpty())) {
                                content.append(delta.content)
                                reasoning.append(delta.reasoning)
                                onDelta(delta)
                            }
                        }
                        if (call.isCanceled()) {
                            if (cont.isActive) cont.resumeWithException(CancellationException("已停止生成"))
                            return
                        }
                        if (content.isEmpty() && reasoning.isEmpty()) {
                            throw ApiException("模型返回了空内容，请检查模型名称或接口配置")
                        }
                        if (cont.isActive) cont.resume(GenerationResult(content.toString(), reasoning.toString()))
                    } catch (e: CancellationException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: ApiException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(ApiException("读取流式响应失败：${e.message ?: e.javaClass.simpleName}"))
                    }
                }
            }
        })
    }

    private fun parseFull(provider: ApiProvider, text: String): GenerationResult = when (provider) {
        ApiProvider.OPENAI -> SseParser.parseOpenAiFull(text)
        ApiProvider.ANTHROPIC -> SseParser.parseAnthropicFull(text)
        ApiProvider.GEMINI -> SseParser.parseGeminiFull(text)
    }

    suspend fun fetchModels(profile: ApiProfile): List<String> {
        val url = try {
            ApiRequests.modelsUrl(profile)
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("接口地址无效：${e.message ?: "请检查 URL"}")
        }
        val builder = try {
            Request.Builder().url(url).get().header("Accept", "application/json").header("User-Agent", "Xuyu/1.0 (Android)")
        } catch (e: IllegalArgumentException) {
            throw ApiException("接口地址无效：${e.message ?: url}")
        }
        ApiRequests.headers(profile).forEach { (k, v) -> builder.header(k, v) }
        val text = awaitText(builder.build())
        return parseModels(profile.provider, text)
    }

    private fun parseModels(provider: ApiProvider, text: String): List<String> {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw ApiException("模型列表解析失败：接口返回的不是 JSON")
        }
        if (root.has("error") && !root.isNull("error")) {
            throw ApiException(SseParser.extractErrorMessage(text))
        }
        val names = mutableListOf<String>()
        when (provider) {
            ApiProvider.OPENAI, ApiProvider.ANTHROPIC -> {
                val data = root.optJSONArray("data") ?: root.optJSONArray("models")
                    ?: throw ApiException("模型列表解析失败：缺少 data 字段")
                for (i in 0 until data.length()) {
                    val o = data.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { o.optString("name") }
                    if (id.isNotBlank()) names.add(id)
                }
            }
            ApiProvider.GEMINI -> {
                val models = root.optJSONArray("models") ?: throw ApiException("模型列表解析失败：缺少 models 字段")
                for (i in 0 until models.length()) {
                    val o = models.optJSONObject(i) ?: continue
                    val id = o.optString("name").removePrefix("models/")
                    if (id.isBlank()) continue
                    val methods = o.optJSONArray("supportedGenerationMethods")
                    val supported = methods == null || (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                    if (supported) names.add(id)
                }
            }
        }
        return names.distinct().sorted()
    }

    private suspend fun awaitText(request: Request): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(ApiException(friendlyNetworkError(e)))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!cont.isActive) return
                    val text = try {
                        resp.body?.string().orEmpty()
                    } catch (e: IOException) {
                        if (cont.isActive) cont.resumeWithException(ApiException(friendlyNetworkError(e)))
                        return
                    }
                    if (!resp.isSuccessful) {
                        cont.resumeWithException(ApiException(httpErrorMessage(resp.code, text), resp.code))
                    } else {
                        cont.resume(text)
                    }
                }
            }
        })
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        fun httpErrorMessage(code: Int, body: String): String {
            val detail = SseParser.extractErrorMessage(body)
            val prefix = when (code) {
                400 -> "请求参数有误"
                401 -> "API Key 无效或未授权"
                403 -> "没有权限访问该模型或接口"
                404 -> "接口地址或模型不存在"
                408 -> "请求超时"
                413 -> "请求内容过长"
                422 -> "请求参数无法处理"
                429 -> "请求过于频繁或额度不足"
                in 500..599 -> "服务端暂时不可用"
                else -> "请求失败"
            }
            return "$prefix（HTTP $code）：$detail"
        }

        fun friendlyNetworkError(e: IOException): String = when (e) {
            is UnknownHostException -> "无法连接服务器，请检查网络和接口地址"
            is SocketTimeoutException -> "连接超时，请检查网络或代理设置"
            is SSLException -> "安全连接（TLS）失败，请检查证书或 http/https 协议"
            is ConnectException -> "连接被拒绝，请确认服务已启动、地址和端口正确"
            else -> "网络请求失败：${e.message ?: e.javaClass.simpleName}"
        }
    }
}