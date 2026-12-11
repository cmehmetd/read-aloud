package com.example.video

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

class HtmlWebViewFrameRenderer private constructor(
    private val appContext: Context,
    private val runtimeHtml: String,
    private val width: Int,
    private val height: Int
) : AutoCloseable {

    private var webView: WebView? = null
    private val rendererGone = AtomicBoolean(false)
    private var reusableCanvas: Canvas? = null
    private var lastBitmapIdentity: Int = 0
    private val visualRequestCounter = AtomicLong(1L)

    companion object {
        private const val TAG = "HtmlWebViewRenderer"

        suspend fun createAndLoad(
            context: Context,
            runtimeHtml: String,
            width: Int,
            height: Int
        ): HtmlWebViewFrameRenderer = withContext(Dispatchers.Main) {
            val renderer = HtmlWebViewFrameRenderer(
                appContext = context.applicationContext,
                runtimeHtml = runtimeHtml,
                width = width,
                height = height
            )
            renderer.initWebViewOnMain()
            renderer
        }

        private fun layoutWebView(webView: WebView, width: Int, height: Int) {
            if (webView.width == width && webView.height == height) return
            val wSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val hSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            webView.measure(wSpec, hSpec)
            webView.layout(0, 0, width, height)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun initWebViewOnMain() {
        destroyWebViewOnMain()
        rendererGone.set(false)

        val wv = WebView(appContext)
        val pageLoaded = CompletableDeferred<Unit>()

        wv.setLayerType(View.LAYER_TYPE_NONE, null)
        wv.setBackgroundColor(Color.BLACK)
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.setInitialScale(100)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            useWideViewPort = false
            loadWithOverviewMode = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = true
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString().orEmpty()
                val isFavicon = url.endsWith("/favicon.ico", ignoreCase = true)
                val isLocalAllowed = !isFavicon && (
                    url.startsWith("https://readaloud.local") ||
                        url.startsWith("about:") ||
                        url.startsWith("data:") ||
                        url.startsWith("blob:")
                    )
                return if (isLocalAllowed) {
                    null
                } else {
                    WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (!pageLoaded.isCompleted) {
                    pageLoaded.complete(Unit)
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                Log.w(TAG, "WebView renderer process gone (didCrash=${detail?.didCrash()}); scheduling recovery")
                rendererGone.set(true)
                if (!pageLoaded.isCompleted) {
                    pageLoaded.complete(Unit)
                }
                return true
            }
        }

        webView = wv
        layoutWebView(wv, width, height)
        wv.loadDataWithBaseURL(
            "https://readaloud.local/index.html",
            runtimeHtml,
            "text/html",
            "UTF-8",
            null
        )

        withTimeoutOrNull(8_000L) {
            pageLoaded.await()
        }
        if (!rendererGone.get()) {
            layoutWebView(wv, width, height)
            evaluateJsOnMain("window.__readAloudInitTimeline && window.__readAloudInitTimeline();")
            awaitVisualStateOnMain(timeoutMs = 200L)
        }
    }

    suspend fun renderFrame(
        timeMs: Long,
        sceneIndex: Int,
        sceneElapsedMs: Long,
        sceneDurationMs: Long,
        sceneProgress: Float,
        outBitmap: Bitmap
    ) = withContext(Dispatchers.Main) {
        if (rendererGone.get() || webView == null) {
            initWebViewOnMain()
        }
        val wv = webView ?: return@withContext
        layoutWebView(wv, width, height)

        val clampedProgress = sceneProgress.coerceIn(0f, 1f)
        val jsCall = "window.__readAloudSeekTo && window.__readAloudSeekTo($timeMs, $sceneIndex, $sceneElapsedMs, $sceneDurationMs, $clampedProgress);"
        evaluateJsOnMain(jsCall)

        // If renderer crashed mid-frame, recover once and re-seek before drawing
        if (rendererGone.get()) {
            initWebViewOnMain()
            if (rendererGone.get()) return@withContext
            evaluateJsOnMain(jsCall)
        }

        awaitVisualStateOnMain(timeoutMs = 90L)

        val activeWv = webView ?: return@withContext
        if (rendererGone.get()) return@withContext

        val identity = System.identityHashCode(outBitmap)
        val canvas = if (reusableCanvas != null && lastBitmapIdentity == identity) {
            reusableCanvas!!
        } else {
            Canvas(outBitmap).also {
                reusableCanvas = it
                lastBitmapIdentity = identity
            }
        }
        outBitmap.eraseColor(Color.BLACK)
        activeWv.draw(canvas)
    }

    private suspend fun evaluateJsOnMain(script: String) {
        val wv = webView ?: return
        if (rendererGone.get()) return
        withTimeoutOrNull(1_000L) {
            suspendCancellableCoroutine { cont ->
                try {
                    wv.evaluateJavascript(script) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    private suspend fun awaitVisualStateOnMain(timeoutMs: Long) {
        val wv = webView ?: return
        if (rendererGone.get()) return
        val done = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val reqId = visualRequestCounter.getAndIncrement()
                try {
                    wv.postVisualStateCallback(
                        reqId,
                        object : WebView.VisualStateCallback() {
                            override fun onComplete(requestId: Long) {
                                if (cont.isActive) cont.resume(Unit)
                            }
                        }
                    )
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        if (done == null && !rendererGone.get()) {
            delay(4L)
        }
    }

    suspend fun closeAsync() = withContext(Dispatchers.Main) {
        destroyWebViewOnMain()
    }

    override fun close() {
        try {
            webView?.post { destroyWebViewOnMain() }
        } catch (_: Throwable) {
        }
    }

    private fun destroyWebViewOnMain() {
        val wv = webView ?: return
        webView = null
        try {
            wv.stopLoading()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeAllViews()
            wv.destroy()
        } catch (_: Throwable) {
        }
    }
}
