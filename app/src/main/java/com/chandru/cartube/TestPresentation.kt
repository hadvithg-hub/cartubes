package com.chandru.cartube

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/** Shows a big test message on one display so the user can tell which physical screen it is. */
class TestPresentation(outerContext: Context, display: Display, private val label: String) :
    Presentation(outerContext, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val tv = TextView(context).apply {
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            textSize = 44f
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            text = "CarTube screen test\n\n$label\n\nIf you can read this on the BACK-SEAT screen,\ntap \"Yes, back seat\" on the front screen."
        }
        setContentView(tv)
    }
}
