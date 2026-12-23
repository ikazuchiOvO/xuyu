package com.xuyu.chat.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.xuyu.chat.data.FrontendBridge
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Hosts the hidden WebView that runs `assets/xuyu-template.js` (real JavaScript EJS engine).
 * Requests are serialized; a missing/unready WebView makes [request] return null so callers fall back safely.
 */
object TemplateHost {
    private const val TAG = "XuyuTemplate"
    private val main = Handler(Looper.getMainLooper())
    private val ready = AtomicBoolean(false)
    private val mutex = Mutex()
    @Volatile
    private var webView: WebView? = null
    private var pendingRid: String? = null
    private var pending: CancellableContinuation<String?>? = null
    private val readyWaiters = mutableListOf<CancellableContinuation<Boolean>>()

    fun attach(wv: WebView) {
        webView = wv
        ready.set(false)
        Log.i(TAG, "template host attached")
    }

    fun isAvailable(): Boolean = webView != null

    fun detach(wv: WebView) {
        if (webView === wv) {
            webView = null
            ready.set(false)
        }
    }

    fun onReady() {
        if (!ready.get()) Log.i(TAG, "template host ready")
        ready.set(true)
        val list = readyWaiters.toList()
        readyWaiters.clear()
        list.forEach { if (it.isActive) it.resume(true) }
    }

    fun onMessage(msg: JSONObject) {
        when (msg.optString("op")) {
            "template.ready" -> onReady()
            "template.result" -> {
                val rid = msg.optString("rid")
                if (rid.isNotEmpty() && rid == pendingRid) {
                    val cont = pending
                    pending = null
                    pendingRid = null
                    if (cont != null && cont.isActive) cont.resume(msg.optString("payload"))
                }
            }
        }
    }

    private suspend fun awaitReady(timeoutMs: Long): Boolean {
        if (ready.get() && webView != null) return true
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Boolean> { cont ->
                if (ready.get()) {
                    cont.resume(true)
                } else {
                    readyWaiters.add(cont)
                    cont.invokeOnCancellation { readyWaiters.remove(cont) }
                }
            }
        } ?: false
    }

    /** Renders one template request; returns the raw response JSON payload or null on timeout/failure. */
    suspend fun request(reqJson: String, timeoutMs: Long = 15000): String? = mutex.withLock {
        // 首次启动时 WebView 初始化可能较慢，最多等待 10 秒；仍未就绪则返回 null 由调用方重试
        if (!awaitReady(10000)) return@withLock null
        val rid = UUID.randomUUID().toString()
        val withRid = try {
            JSONObject(reqJson).put("rid", rid).toString()
        } catch (_: Exception) {
            reqJson
        }
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<String?> { cont ->
                pendingRid = rid
                pending = cont
                main.post {
                    val wv = webView
                    if (wv == null) {
                        if (pending === cont) {
                            pending = null
                            pendingRid = null
                        }
                        if (cont.isActive) cont.resume(null)
                    } else {
                        try {
                            wv.evaluateJavascript(
                                "window.__xuyuTemplateRender && window.__xuyuTemplateRender(${JSONObject.quote(withRid)})",
                                null
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "evaluateJavascript failed: ${e.message}")
                            if (pending === cont) {
                                pending = null
                                pendingRid = null
                            }
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                cont.invokeOnCancellation {
                    if (pending === cont) {
                        pending = null
                        pendingRid = null
                    }
                }
            }
        }
        if (pendingRid == rid) {
            pending = null
            pendingRid = null
        }
        result
    }
}

/** 必须是 public 类，且 postMessage 为 public，WebView 才能通过反射调用 @JavascriptInterface 方法。 */
class TemplateBridge {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun postMessage(text: String?) {
        if (text.isNullOrBlank()) return
        main.post {
            try {
                TemplateHost.onMessage(JSONObject(text))
            } catch (e: Exception) {
                Log.w("XuyuTemplate", "bad template message: ${e.message}")
            }
        }
    }
}

/** Mount once at the app root; renders a 1dp WebView that lives for the whole process. */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun TemplateHostView() {
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<WebView>(1) }
    AndroidView(
        factory = { ctx ->
            val wv = WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.databaseEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportZoom(false)
                setBackgroundColor(AndroidColor.TRANSPARENT)
                addJavascriptInterface(TemplateBridge(), "XuyuHost")
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        // 只拦截外部资源请求；页面本身通过 loadDataWithBaseURL 加载
                        val url = request?.url?.toString().orEmpty()
                        if (url.startsWith("https://xuyu.local/")) return null
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                }
                loadDataWithBaseURL(
                    "https://xuyu.local/",
                    FrontendBridge.templatePageHtml(FrontendBridge.loadTemplateScript(ctx)),
                    "text/html",
                    "utf-8",
                    null
                )
                TemplateHost.attach(this)
            }
            holder[0] = wv
            wv
        },
        modifier = Modifier.size(1.dp)
    )
    DisposableEffect(Unit) {
        onDispose {
            holder[0]?.let { wv ->
                TemplateHost.detach(wv)
                try {
                    wv.stopLoading()
                    wv.removeJavascriptInterface("XuyuHost")
                    wv.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }
}