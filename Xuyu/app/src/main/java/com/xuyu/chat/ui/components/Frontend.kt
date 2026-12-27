package com.xuyu.chat.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.xuyu.chat.data.FrontendBridge
import com.xuyu.chat.data.FrontendTheme
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.math.ceil

private const val TAG = "XuyuFrontend"
private const val BASE_URL = "https://xuyu.local/"
private const val MIN_FRAMEWORK_HEIGHT_DP = 28
private const val SAFETY_MAX_FRAMEWORK_HEIGHT_DP = 16000

@Composable
fun rememberFrontendTheme(): FrontendTheme {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    return remember(scheme, dark) { FrontendTheme.from(scheme, dark) }
}

/** Receives messages from JS (`XuyuHost.postMessage`). Always invoked on the main thread. */
/** 必须是 public 类：WebView 通过反射调用 @JavascriptInterface 方法，Kotlin private 顶层类在 JVM 下是包私有，会调用失败。 */
class HostBridge(private val onMessage: (JSONObject) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun postMessage(text: String?) {
        if (text.isNullOrBlank()) return
        main.post {
            try {
                onMessage(JSONObject(text))
            } catch (e: Exception) {
                Log.w(TAG, "bad message from webview: ${e.message}")
            }
        }
    }
}

private class Holder(val context: Context) {
    var webView: WebView? = null
    var finished = false
    var pendingSnapshot: String? = null
    var lastSentSnapshot: String? = null
    var onOp: ((JSONObject, (Boolean, String) -> Unit) -> Unit)? = null
    var onHeight: ((Int) -> Unit)? = null
    var onReady: ((WebView) -> Unit)? = null
    var allowExternal: Boolean = true
    val density: Float = context.resources.displayMetrics.density

    fun destroy() {
        try {
            webView?.stopLoading()
            webView?.removeJavascriptInterface("XuyuHost")
            webView?.destroy()
        } catch (_: Exception) {
        }
        webView = null
    }
}

/**
 * A WebView embedded in a message should behave like normal message HTML (SillyTavern-style):
 * it grows to fit its content and never traps vertical drags inside an internal scroll box.
 * Resetting the parent's disallow-intercept flag after each event lets the surrounding chat
 * list take over vertical scrolling while taps / buttons / horizontal controls still reach the page.
 */
private class MessageWebView(context: Context) : WebView(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(ev)
        parent?.requestDisallowInterceptTouchEvent(false)
        return handled
    }
}

@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
private fun buildWebView(holder: Holder, fullHtml: String, hidden: Boolean): WebView {
    val ctx = holder.context
    val wv: WebView = if (hidden) WebView(ctx) else MessageWebView(ctx)
    wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (hidden) 1 else ViewGroup.LayoutParams.WRAP_CONTENT)
    wv.setBackgroundColor(AndroidColor.TRANSPARENT)
    wv.isVerticalScrollBarEnabled = false
    wv.isHorizontalScrollBarEnabled = false
    wv.overScrollMode = View.OVER_SCROLL_NEVER
    wv.isScrollContainer = false
    wv.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        javaScriptCanOpenWindowsAutomatically = false
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
        loadWithOverviewMode = false
        useWideViewPort = false
        mediaPlaybackRequiresUserGesture = true
        cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
    }
    val bridge = HostBridge { msg ->
        when (msg.optString("op")) {
            "resize" -> {
                val cssPx = msg.optInt("height", 0)
                if (!hidden && cssPx > 0) {
                    // The page uses width=device-width (useWideViewPort=false), so 1 CSS px == 1 dp.
                    // Dividing by display density here used to shrink every HTML message to a tiny
                    // internally-scrolling box. Let the WebView grow to its full content height;
                    // the ceiling is only a safety guard against pathological pages.
                    val dp = ceil(cssPx.toDouble()).toInt()
                        .coerceIn(MIN_FRAMEWORK_HEIGHT_DP, SAFETY_MAX_FRAMEWORK_HEIGHT_DP)
                    holder.onHeight?.invoke(dp)
                }
            }
            "ready" -> {
                holder.finished = true
                holder.pendingSnapshot?.let { snap ->
                    if (holder.lastSentSnapshot != snap) {
                        holder.lastSentSnapshot = snap
                        wv.evaluateJavascript(FrontendBridge.jsUpdateCall(snap), null)
                    }
                }
                if (hidden) holder.onReady?.invoke(wv)
            }
            "log" -> Log.w(TAG, msg.optString("message"))
            else -> {
                val rid = msg.optString("__rid")
                val handler = holder.onOp
                if (handler == null) {
                    replyToJs(wv, rid, false, JSONObject.quote("宿主尚未就绪"))
                } else {
                    handler(msg) { ok, valueJson -> replyToJs(wv, rid, ok, valueJson) }
                }
            }
        }
    }
    wv.addJavascriptInterface(bridge, "XuyuHost")
    wv.webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            if (consoleMessage != null) {
                Log.d(TAG, "[js] ${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})")
            }
            return true
        }
    }
    wv.webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val url = request?.url?.toString() ?: return null
            if (url.startsWith(BASE_URL)) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            val external = url.startsWith("http://") || url.startsWith("https://")
            if (external && !holder.allowExternal) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            // Card frontends are sandboxed views: in-page anchors work, navigating away does not.
            val url = request?.url?.toString().orEmpty()
            return !url.startsWith(BASE_URL) && !url.startsWith("about:") && !url.startsWith("data:") && !url.startsWith("blob:")
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            holder.finished = true
            holder.pendingSnapshot?.let { snap ->
                if (holder.lastSentSnapshot != snap) {
                    holder.lastSentSnapshot = snap
                    view?.evaluateJavascript(FrontendBridge.jsUpdateCall(snap), null)
                }
            }
        }
    }
    holder.webView = wv
    wv.loadDataWithBaseURL(BASE_URL, fullHtml, "text/html", "utf-8", null)
    return wv
}

private fun replyToJs(wv: WebView, rid: String, ok: Boolean, valueJson: String) {
    if (rid.isBlank()) return
    val call = "window.__xuyuReply && window.__xuyuReply(${JSONObject.quote(rid)}, $ok, $valueJson);"
    try {
        wv.evaluateJavascript(call, null)
    } catch (_: Exception) {
    }
}

private fun pushSnapshot(holder: Holder, snapshotJson: String) {
    if (holder.lastSentSnapshot == snapshotJson) return
    holder.pendingSnapshot = snapshotJson
    if (!holder.finished) return
    holder.lastSentSnapshot = snapshotJson
    holder.webView?.evaluateJavascript(FrontendBridge.jsUpdateCall(snapshotJson), null)
}

/**
 * Renders one HTML/CSS/JS frontend embedded in a message (TavernHelper style).
 * Grows with its full content height so message HTML flows inline with the rest of the reply,
 * like SillyTavern; only pathological pages hit [SAFETY_MAX_FRAMEWORK_HEIGHT_DP].
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun HtmlFrontendView(
    html: String,
    staticKey: String,
    bootProvider: () -> String,
    snapshotJson: String,
    allowExternal: Boolean,
    modifier: Modifier = Modifier,
    onOp: (JSONObject, (Boolean, String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val theme = rememberFrontendTheme()
    val shim = remember(context) { FrontendBridge.loadShim(context) }
    val currentOnOp by rememberUpdatedState(onOp)
    val currentSnapshot by rememberUpdatedState(snapshotJson)
    val currentBootProvider by rememberUpdatedState(bootProvider)
    var heightDp by remember(html, staticKey) { mutableIntStateOf(86) }

    val holder = remember(html, staticKey, allowExternal, theme) {
        Holder(context).apply { this.allowExternal = allowExternal }
    }
    holder.allowExternal = allowExternal
    val fullHtml = remember(holder) { FrontendBridge.pageHtml(html, currentBootProvider(), theme, shim) }

    DisposableEffect(holder) {
        onDispose { holder.destroy() }
    }

    key(holder) {
        AndroidView(
            modifier = modifier.fillMaxWidth().height(heightDp.dp),
            factory = { buildWebView(holder, fullHtml, hidden = false) },
            update = { _ ->
                holder.onOp = { op, reply -> currentOnOp(op, reply) }
                holder.onHeight = { dp -> if (dp != heightDp) heightDp = dp }
                pushSnapshot(holder, currentSnapshot)
            }
        )
    }
}

/**
 * Invisible WebView that runs a character's enabled TavernHelper scripts.
 * Only scripts that report buttons surface UI (button chips above the composer); everything else runs in the background.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun CardScriptHost(
    hostKey: String,
    bootProvider: () -> String,
    snapshotJson: String,
    allowExternal: Boolean,
    onOp: (JSONObject, (Boolean, String) -> Unit) -> Unit,
    onWebView: (WebView?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val theme = rememberFrontendTheme()
    val shim = remember(context) { FrontendBridge.loadShim(context) }
    val currentOnOp by rememberUpdatedState(onOp)
    val currentSnapshot by rememberUpdatedState(snapshotJson)
    val currentOnWebView by rememberUpdatedState(onWebView)
    val currentBootProvider by rememberUpdatedState(bootProvider)

    val holder = remember(hostKey, allowExternal) { Holder(context).apply { this.allowExternal = allowExternal } }
    holder.allowExternal = allowExternal
    val fullHtml = remember(holder) { FrontendBridge.pageHtml("", currentBootProvider(), theme, shim) }

    DisposableEffect(holder) {
        onDispose {
            currentOnWebView(null)
            holder.destroy()
        }
    }

    key(holder) {
        AndroidView(
            modifier = modifier,
            factory = { buildWebView(holder, fullHtml, hidden = true) },
            update = { _ ->
                holder.onOp = { op, reply -> currentOnOp(op, reply) }
                holder.onHeight = null
                holder.onReady = { wv -> currentOnWebView(wv) }
                pushSnapshot(holder, currentSnapshot)
            }
        )
    }
}

/** Reads a local avatar file into a data URI for card frontends (best effort, null on failure). */
fun avatarDataUri(path: String?): String? {
    if (path.isNullOrBlank()) return null
    return try {
        val bytes = java.io.File(path).readBytes()
        if (bytes.isEmpty()) return null
        val mime = when {
            bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "image/png"
            bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
            bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" -> "image/webp"
            else -> "image/png"
        }
        "data:$mime;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    } catch (_: Exception) {
        null
    }
}