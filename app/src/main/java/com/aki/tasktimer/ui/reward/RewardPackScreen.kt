package com.aki.tasktimer.ui.reward

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aki.tasktimer.TaskTimerApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import com.aki.tasktimer.sync.MarkWorker
import java.io.IOException

/**
 * 褒美パックの画面。見本（app/src/main/assets/pack/）を WebView でそのまま動かす。
 * 未開封の数と図鑑（own, pts, opened）はアプリ側から渡し、変わったらアプリ側へ返して保存する。
 */
@Composable
fun RewardPackScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as TaskTimerApp
    val store = app.container.rewardPackStore

    // WebView が load() で同期に受け取れるよう、先に DataStore から読み終えてから作る。
    var initialJson by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        initialJson = store.loadForWeb()
    }

    BackHandler(onBack = onBack)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ComposeColor(0xFF131313))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val json = initialJson
        if (json != null) {
            PackWebView(
                initialJson = json,
                onSave = { stateJson ->
                    app.container.applicationScope.launch(start = CoroutineStart.UNDISPATCHED) { store.saveFromWeb(stateJson) }
                },
            )
        }
    }
}

/** アプリの中だけで使う架空のアドレス。ここへの読み込みを assets/pack/ から返す。 */
private const val HOST = "appassets.androidplatform.net"
private const val BASE = "https://$HOST/pack/"

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PackWebView(
    initialJson: String,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    val webView = remember {
        createPackWebView(context, initialJson, onSave)
    }

    LaunchedEffect(webView) {
        val store = (context.applicationContext as TaskTimerApp).container.rewardPackStore
        store.markState.collect { json ->
            webView.evaluateJavascript("window.receiveMarks?.($json)", null)
        }
    }
    // 画面が見えない間は描画を止める（裏で動き続けないように）。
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

    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
}

@SuppressLint("SetJavaScriptEnabled")
private fun createPackWebView(
    context: Context,
    initialJson: String,
    onSave: (String) -> Unit,
): WebView {
    val main = Handler(Looper.getMainLooper())
    return WebView(context).apply {
        // WRAP_CONTENT のままだとページの高さが 0 になり、%指定の要素が潰れるため、画面いっぱいに広げる。
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.parseColor("#E4E6EA"))
        overScrollMode = WebView.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.textZoom = 100
        addJavascriptInterface(
            object {
                @JavascriptInterface fun openDecks(numbers: String) {
                    val url = Uri.parse(DECK_APP_URL)
                        .buildUpon().encodedFragment("timer=" + Uri.encode(numbers)).build()
                    main.post { openInDeckApp(context, url) }
                }
                @JavascriptInterface fun load(): String = initialJson
                @JavascriptInterface fun save(json: String) {
                    main.post { onSave(json) }
                }
            },
            "RewardPack",
        )
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                MarkWorker.request(context)
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url
                if (url.host != HOST || url.path?.startsWith("/pack/") != true) return notFound()
                val name = url.path!!.removePrefix("/pack/")
                return try {
                    val type = mime(name)
                    val enc = if (type.startsWith("image/")) null else "utf-8"
                    WebResourceResponse(type, enc, context.assets.open("pack/$name"))
                } catch (e: IOException) {
                    notFound()
                }
            }
        }
        loadUrl(BASE + "index.html")
    }
}

private const val DECK_APP_URL = "https://akiatmonash.github.io/decks.html?stars=1"

/** ホーム画面に追加した Web アプリ（WebAPK）があればそちらを優先し、無ければ Chrome で開く。 */
private fun openInDeckApp(context: Context, url: Uri) {
    val probe = Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE)
    val webApk = context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_ALL)
        .firstOrNull { it.activityInfo?.packageName?.startsWith("org.chromium.webapk.") == true }
        ?.activityInfo?.packageName
    val intent = Intent(Intent.ACTION_VIEW, url).setPackage(webApk ?: "com.android.chrome")
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, url))
    }
}

private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())

private fun mime(name: String) = when (name.substringAfterLast('.')) {
    "html" -> "text/html"
    "js" -> "text/javascript"
    "json" -> "application/json"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "css" -> "text/css"
    else -> "application/octet-stream"
}
