package com.chandru.cartube

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Display
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout

/**
 * YouTube player shown on a separate (rear-seat) display.
 * It keeps playing while the car moves, because only rear passengers can see it.
 */
class RearScreenPresentation(outerContext: Context, display: Display) :
    Presentation(outerContext, display) {

    lateinit var web: WebView
        private set

    private var pendingUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
        web = WebView(context)
        root.addView(
            web,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        setContentView(root)

        YouTubeWeb.configure(web, root)
        web.loadUrl(pendingUrl ?: YouTubeWeb.HOME)
        pendingUrl = null
    }

    /** Opens a video on the rear screen and tries to start it automatically. */
    fun playUrl(url: String) {
        if (!::web.isInitialized) {
            pendingUrl = url
            return
        }
        web.loadUrl(url)
        web.postDelayed({ YouTubeWeb.play(web) }, 2_500L)
    }

    fun togglePlay() { if (::web.isInitialized) YouTubeWeb.toggle(web) }

    fun goBack() { if (::web.isInitialized && web.canGoBack()) web.goBack() }

    fun goHome() { if (::web.isInitialized) web.loadUrl(YouTubeWeb.HOME) }

    override fun onStop() {
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onStop()
    }
}
