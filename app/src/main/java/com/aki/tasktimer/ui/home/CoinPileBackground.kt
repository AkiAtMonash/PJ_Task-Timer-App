package com.aki.tasktimer.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aki.tasktimer.domain.PaymentSummary
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/**
 * 進行中の画面の背景に、今月の小銭の硬貨とお札の山を3Dで描く（2026-12-12 Aki、見本 v12 の A「軽くした版」）。
 *
 * 中身は app/src/main/assets/coinpile/ の小さなページで、three.js と cannon-es で動かす。
 * ライブラリはアプリに同梱し、ネットからは何も読まない（アプリの中だけの架空のアドレスで出し、それ以外は断る）。
 * 画面が見えている間だけ動かし、見えなくなったら止めて電池を食わないようにする。
 */
@Composable
fun CoinPileBackground(
    controller: CoinPileController,
    sessionId: Long,
    summary: PaymentSummary?,
    modifier: Modifier = Modifier,
) {
    val command by controller.command.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var applied by remember { mutableStateOf<PileCommand?>(null) }
    val webView = remember { createPileWebView(context, controller) { ready = true } }

    LaunchedEffect(sessionId, summary != null) {
        if (summary != null) controller.bind(sessionId, summary)
    }
    LaunchedEffect(ready, command) {
        val c = command ?: return@LaunchedEffect
        if (!ready || c == applied) return@LaunchedEffect
        applied = c
        webView.evaluateJavascript(script(c), null)
    }

    // 画面が見えない間は描画とタイマーを止める（裏で動き続けて電池を食わないように）
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> { webView.onResume(); webView.resumeTimers() }
                Lifecycle.Event.ON_PAUSE -> { webView.onPause(); webView.pauseTimers() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webView.destroy()
        }
    }

    AndroidView(factory = { webView }, modifier = modifier.fillMaxSize())
}

private fun script(c: PileCommand): String = when (c) {
    is PileCommand.Start -> {
        val arg = JSONObject().put("pieces", JSONArray(c.pieces)).put("target", c.target).put("seed", c.seed)
        "window.coinPile && coinPile.start($arg)"
    }
    // 保存した山は JSON の文字列のまま渡す（JSONObject.quote で JavaScript の文字列にする）
    is PileCommand.Show -> "window.coinPile && coinPile.show(${JSONObject.quote(c.json)})"
}

/** アプリの中だけで使う架空のアドレス。ここへの読み込みを assets/coinpile/ から返す。 */
private const val HOST = "appassets.androidplatform.net"
private const val BASE = "https://$HOST/coinpile/"

@SuppressLint("SetJavaScriptEnabled")
private fun createPileWebView(context: Context, controller: CoinPileController, onReady: () -> Unit): WebView {
    val main = Handler(Looper.getMainLooper())
    return WebView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = false
        isFocusable = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = WebView.OVER_SCROLL_NEVER
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        addJavascriptInterface(
            object {
                // 3Dの画面からの知らせは別のスレッドで届くので、画面のスレッドに移してから扱う
                @JavascriptInterface fun onReady() { main.post(onReady) }
                @JavascriptInterface fun onCount(v: Int) { main.post { controller.onCount(v) } }
                @JavascriptInterface fun onDone(json: String) { main.post { controller.onDone(json) } }
            },
            "CoinPile",
        )
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url
                if (url.host != HOST || url.path?.startsWith("/coinpile/") != true) return notFound()
                val name = url.path!!.removePrefix("/coinpile/")
                return try {
                    WebResourceResponse(mime(name), "utf-8", context.assets.open("coinpile/$name"))
                } catch (e: IOException) {
                    notFound()
                }
            }
        }
        loadUrl(BASE + "index.html")
    }
}

private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())

private fun mime(name: String) = when (name.substringAfterLast('.')) {
    "html" -> "text/html"
    "js" -> "text/javascript"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    else -> "application/octet-stream"
}
