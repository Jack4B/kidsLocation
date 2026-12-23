package app.starlingmap.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import app.starlingmap.MainActivity
import org.json.JSONObject

// One day's route on the same map the app uses: a small page of its own
// (app/route.html) with no bridge to the engine, no storage and no way off the
// bundled files. It gets the points of the one person on screen and nothing else.
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RouteMap(data: String, look: Pair<Long, Long>?) {
    var page by remember { mutableStateOf<WebView?>(null) }
    var gone by remember { mutableStateOf(false) }
    if (gone) return
    // Data reaches the page only as a quoted string, never as code.
    LaunchedEffect(page, data) {
        page?.evaluateJavascript("globalThis.__route && __route.show(JSON.parse(${JSONObject.quote(data)}))", null)
    }
    LaunchedEffect(page, look) {
        page?.evaluateJavascript("globalThis.__route && __route.look(${look?.first ?: 0}, ${look?.second ?: 0})", null)
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val loader = WebViewAssetLoader.Builder().addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(ctx)).build()
            WebView(ctx).apply {
                // Left to wrap its content, a WebView tells the page its height is zero.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                with(settings) {
                    javaScriptEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    safeBrowsingEnabled = false
                }
                // Dragging the map is the map's, not the screen's.
                setOnTouchListener { v, e ->
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        loader.shouldInterceptRequest(request.url)

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                    override fun onPageFinished(view: WebView, url: String) {
                        page = view
                    }

                    // Without this a dead renderer takes the whole app, and a running share, with it.
                    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                        page = null
                        gone = true
                        return true
                    }
                }
                loadUrl("https://${MainActivity.ASSET_HOST}/route.html")
            }
        },
        onRelease = { it.destroy() },
    )
}
