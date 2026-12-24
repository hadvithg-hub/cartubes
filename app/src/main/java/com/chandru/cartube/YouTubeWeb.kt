package com.chandru.cartube

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/** Shared WebView setup + small JS helpers for controlling the YouTube player. */
object YouTubeWeb {

    const val HOME = "https://m.youtube.com"

    private val allowedHosts = listOf(
        "youtube.com", "youtu.be", "google.com", "googlevideo.com",
        "gstatic.com", "ytimg.com", "googleusercontent.com", "accounts.google.co.in"
    )

    /**
     * @param container FrameLayout that holds the WebView at index 0.
     *                  Fullscreen video is inserted at index 1 so any overlay above it stays on top.
     * @param onUrlChanged called whenever the page URL changes (works for YouTube's in-page navigation too).
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun configure(web: WebView, container: FrameLayout, onUrlChanged: ((String) -> Unit)? = null) {
        web.setBackgroundColor(Color.BLACK)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host ?: return true
                // Stay inside YouTube / Google sign-in; block everything else (ads, external apps).
                return allowedHosts.none { host == it || host.endsWith(".$it") }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (url != null) onUrlChanged?.invoke(url)
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            private var customView: View? = null
            private var customCallback: CustomViewCallback? = null

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customCallback = callback
                view.setBackgroundColor(Color.BLACK)
                val index = minOf(1, container.childCount)
                container.addView(
                    view, index,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }

            override fun onHideCustomView() {
                customView?.let { container.removeView(it) }
                customView = null
                customCallback?.onCustomViewHidden()
                customCallback = null
            }
        }
    }

    fun pause(web: WebView) = js(web, "v.pause();")
    fun play(web: WebView) = js(web, "v.play();")
    fun toggle(web: WebView) = js(web, "if (v.paused) { v.play(); } else { v.pause(); }")

    private fun js(web: WebView, body: String) {
        web.evaluateJavascript(
            "(function(){document.querySelectorAll('video').forEach(function(v){try{$body}catch(e){}});})();",
            null
        )
    }

    /** Returns the YouTube video id if the URL is a watch / shorts page, else null. */
    fun videoId(url: String): String? {
        val uri = android.net.Uri.parse(url)
        val path = uri.path ?: return null
        return when {
            path.startsWith("/watch") -> uri.getQueryParameter("v")
            path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
            uri.host?.endsWith("youtu.be") == true -> path.trim('/')
            else -> null
        }?.takeIf { it.isNotBlank() }
    }
}
