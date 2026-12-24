package com.chandru.cartube

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity(), MotionMonitor.Listener {

    private lateinit var web: WebView
    private lateinit var videoContainer: FrameLayout
    private lateinit var lockOverlay: View
    private lateinit var lockTitle: TextView
    private lateinit var lockText: TextView
    private lateinit var statusChip: TextView
    private lateinit var speedText: TextView
    private lateinit var btnRear: TextView
    private lateinit var rearControls: View

    private lateinit var motion: MotionMonitor
    private lateinit var displayManager: DisplayManager

    private var state = MotionMonitor.State.UNKNOWN
    private var rearWanted = false
    private var rear: RearScreenPresentation? = null
    private var testScreen: TestPresentation? = null

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("cartube", Context.MODE_PRIVATE) }

    /** While not parked, keep forcing the main-screen player to pause (YouTube may autoplay). */
    private val pauseEnforcer = object : Runnable {
        override fun run() {
            if (state != MotionMonitor.State.PARKED) YouTubeWeb.pause(web)
            handler.postDelayed(this, 1_000L)
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = updateRear()
        override fun onDisplayRemoved(displayId: Int) = updateRear()
        override fun onDisplayChanged(displayId: Int) {}
    }

    companion object {
        private const val REQ_CAR = 42
        private const val PREF_REAR_NAME = "rear_display_name"

        /** Screens the driver can see. Video is never sent to these. */
        private val DRIVER_DISPLAY_WORDS = listOf(
            "cluster", "instrument", "meter", "hud", "head-up", "headup",
            "dashboard", "driver", "ic_", "virtual", "overlay", "cast", "wifi", "wireless"
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        web = findViewById(R.id.mainWeb)
        videoContainer = findViewById(R.id.videoContainer)
        lockOverlay = findViewById(R.id.lockOverlay)
        lockTitle = findViewById(R.id.lockTitle)
        lockText = findViewById(R.id.lockText)
        statusChip = findViewById(R.id.statusChip)
        speedText = findViewById(R.id.speedText)
        btnRear = findViewById(R.id.btnRear)
        rearControls = findViewById(R.id.rearControls)

        YouTubeWeb.configure(web, videoContainer) { url -> onMainUrlChanged(url) }
        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(YouTubeWeb.HOME)

        findViewById<View>(R.id.btnBack).setOnClickListener { if (web.canGoBack()) web.goBack() }
        findViewById<View>(R.id.btnHome).setOnClickListener { web.loadUrl(YouTubeWeb.HOME) }
        btnRear.setOnClickListener { onRearButton() }
        btnRear.setOnLongClickListener {
            // Long-press: forget the saved rear screen and set it up again.
            prefs.edit().remove(PREF_REAR_NAME).apply()
            rearWanted = false
            updateRear()
            Toast.makeText(this, "Rear screen setting cleared", Toast.LENGTH_SHORT).show()
            true
        }
        findViewById<View>(R.id.rearPlayPause).setOnClickListener { rear?.togglePlay() }
        findViewById<View>(R.id.rearBack).setOnClickListener { rear?.goBack() }
        findViewById<View>(R.id.rearHome).setOnClickListener { rear?.goHome() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        motion = MotionMonitor(this, this)

        applyState()
        ensureCarPermissions()
    }

    // ---------- Lifecycle ----------

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(displayListener, handler)
        motion.start()
        handler.post(pauseEnforcer)
        updateRear()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onStop() {
        handler.removeCallbacks(pauseEnforcer)
        displayManager.unregisterDisplayListener(displayListener)
        motion.stop()
        dismissTest()
        super.onStop()
    }

    override fun onDestroy() {
        dismissRear()
        dismissTest()
        web.destroy()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    // ---------- Motion ----------

    override fun onMotionUpdate(state: MotionMonitor.State, speedKmh: Float?) {
        speedText.text = if (speedKmh != null) "%.0f".format(speedKmh) else "--"
        if (state != this.state) {
            this.state = state
            if (state != MotionMonitor.State.PARKED) dismissTest()
            applyState()
        }
    }

    private fun applyState() {
        val parked = state == MotionMonitor.State.PARKED
        val rearOn = rear != null

        when (state) {
            MotionMonitor.State.PARKED -> setChip("PARKED", "#1E8E3E")
            MotionMonitor.State.MOVING -> setChip("MOVING", "#D32F2F")
            MotionMonitor.State.UNKNOWN -> setChip("NO CAR SIGNAL", "#3A3D46")
        }

        if (!parked) YouTubeWeb.pause(web)
        web.visibility = if (parked) View.VISIBLE else View.INVISIBLE
        lockOverlay.visibility = if (parked) View.GONE else View.VISIBLE

        when {
            state == MotionMonitor.State.UNKNOWN -> {
                lockTitle.text = "Waiting for the handbrake signal"
                lockText.text = if (rearOn) "The front screen needs the car's handbrake signal. Video continues on the rear screen."
                else "Front-screen video plays only when the car reports the handbrake is ON or the gear is in P."
            }
            rearOn -> {
                lockTitle.text = "Drive safe"
                lockText.text = "Video continues on the rear screen only"
            }
            else -> {
                lockTitle.text = "Drive safe"
                lockText.text = "Video resumes when the car is parked"
            }
        }
        rearControls.visibility = if (rearOn) View.VISIBLE else View.GONE
        btnRear.text = if (rearOn) "Rear: ON" else "Rear screen"
        btnRear.setBackgroundResource(if (rearOn) R.drawable.btn_primary else R.drawable.btn_pill)
    }

    private fun setChip(text: String, color: String) {
        statusChip.text = "●  $text"
        statusChip.backgroundTintList = ColorStateList.valueOf(Color.parseColor(color))
    }

    // ---------- Rear screen ----------

    private fun isDriverDisplay(d: Display): Boolean {
        val name = d.name.lowercase()
        return DRIVER_DISPLAY_WORDS.any { name.contains(it) }
    }

    private fun describe(d: Display): String {
        val size = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            "${d.mode.physicalWidth}×${d.mode.physicalHeight}"
        } else "?"
        return "${d.name}  ($size, id ${d.displayId})"
    }

    private fun otherDisplays(): List<Display> =
        displayManager.displays.filter { it.displayId != Display.DEFAULT_DISPLAY }

    /** The rear display the user confirmed earlier with the screen test, if it is connected now. */
    private fun confirmedRearDisplay(): Display? {
        val saved = prefs.getString(PREF_REAR_NAME, null) ?: return null
        return otherDisplays().firstOrNull { it.name == saved && !isDriverDisplay(it) }
    }

    private fun onRearButton() {
        if (rear != null) {
            rearWanted = false
            updateRear()
            return
        }
        val confirmed = confirmedRearDisplay()
        if (confirmed != null) {
            rearWanted = true
            updateRear()
            return
        }
        // First-time setup needs the car parked so nobody reads test screens while driving.
        if (state == MotionMonitor.State.MOVING) {
            Toast.makeText(this, "Set up the rear screen while the car is parked", Toast.LENGTH_LONG).show()
            return
        }
        showDisplayPicker()
    }

    private fun showDisplayPicker() {
        val all = otherDisplays()
        val usable = all.filterNot { isDriverDisplay(it) }

        if (usable.isEmpty()) {
            val found = if (all.isEmpty()) "Android reports only one screen."
            else "Android reports these extra screens, but they look like driver screens:\n\n" +
                    all.joinToString("\n") { "• " + describe(it) }
            AlertDialog.Builder(this)
                .setTitle("No separate rear screen")
                .setMessage(
                    "$found\n\nYour back-seat screen is most likely a copy (mirror) of the front screen. " +
                            "A mirrored screen shows exactly what the driver sees, so CarTube cannot play video " +
                            "only on the back seat. Video will play on both screens when parked and stop on both when moving."
                )
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val labels = usable.map { describe(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Which screen is the back-seat screen?")
            .setItems(labels) { _, which -> runScreenTest(usable[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Shows a red test page on the chosen display and asks the user where it appeared. */
    private fun runScreenTest(display: Display) {
        dismissTest()
        val test = TestPresentation(this, display, describe(display))
        try {
            test.show()
        } catch (e: WindowManager.InvalidDisplayException) {
            Toast.makeText(this, "That screen can't show apps", Toast.LENGTH_LONG).show()
            return
        }
        testScreen = test

        AlertDialog.Builder(this)
            .setTitle("Screen test")
            .setMessage(
                "A red test page was sent to:\n${describe(display)}\n\nWhere did it appear?"
            )
            .setCancelable(false)
            .setPositiveButton("Yes, back seat") { _, _ ->
                dismissTest()
                prefs.edit().putString(PREF_REAR_NAME, display.name).apply()
                rearWanted = true
                updateRear()
            }
            .setNegativeButton("Somewhere else / nowhere") { _, _ ->
                dismissTest()
                Toast.makeText(this, "Not used. Try another screen, or your rear screen is a mirror.", Toast.LENGTH_LONG).show()
            }
            .show()
    }

    private fun dismissTest() {
        testScreen?.dismiss()
        testScreen = null
    }

    private fun updateRear() {
        val display = if (rearWanted) confirmedRearDisplay() else null
        if (display == null) {
            dismissRear()
            if (rearWanted && prefs.getString(PREF_REAR_NAME, null) != null) {
                Toast.makeText(this, "Back-seat screen not connected", Toast.LENGTH_SHORT).show()
                rearWanted = false
            }
        } else if (rear?.display?.displayId != display.displayId) {
            dismissRear()
            rear = RearScreenPresentation(this, display).also {
                try {
                    it.show()
                } catch (e: WindowManager.InvalidDisplayException) {
                    rear = null
                }
            }
        }
        applyState()
    }

    private fun dismissRear() {
        rear?.dismiss()
        rear = null
    }

    /**
     * When the rear screen is on, a video picked on the main screen is sent to the rear screen
     * instead of playing up front.
     */
    private fun onMainUrlChanged(url: String) {
        val r = rear ?: return
        val id = YouTubeWeb.videoId(url) ?: return
        YouTubeWeb.pause(web)
        r.playUrl("https://m.youtube.com/watch?v=$id")
        if (web.canGoBack()) web.goBack()
        Toast.makeText(this, "Playing on rear screen", Toast.LENGTH_SHORT).show()
    }

    // ---------- Permissions ----------

    private fun missingCarPermissions(): List<String> =
        MotionMonitor.PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

    private fun ensureCarPermissions() {
        val missing = missingCarPermissions()
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQ_CAR)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAR) {
            motion.stop()
            motion.start()
        }
    }
}
