package com.chandru.cartube

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * Decides PARKED / MOVING from the car's own signals (no GPS):
 *  - Parking brake (handbrake) ON  -> PARKED
 *  - Gear in P and not rolling     -> PARKED
 *  - Otherwise                     -> MOVING
 *
 * Signals come from the Android Automotive car API (android.car), read by reflection so the
 * app still installs on head units without it. If the car gives no signal at all, the state
 * is UNKNOWN and the front screen stays locked (fail-safe).
 */
class MotionMonitor(private val context: Context, private val listener: Listener) {

    enum class State { UNKNOWN, MOVING, PARKED }

    interface Listener {
        fun onMotionUpdate(state: State, speedKmh: Float?)
    }

    companion object {
        // Vehicle property IDs (Android Automotive VehiclePropertyIds)
        private const val PROP_PARKING_BRAKE_ON = 0x11200402
        private const val PROP_PERF_VEHICLE_SPEED = 0x11600207
        private const val PROP_GEAR_SELECTION = 0x11400400
        private const val GEAR_PARK = 0x0004
        private const val AREA_GLOBAL = 0

        private const val STILL_KMH = 1f
        private const val POLL_MS = 500L

        /** Car permissions needed to read the signals above. */
        val PERMISSIONS = arrayOf(
            "android.car.permission.CAR_POWERTRAIN",
            "android.car.permission.CAR_SPEED"
        )
    }

    var state = State.UNKNOWN
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var car: Any? = null
    private var propertyManager: Any? = null

    private val poller = object : Runnable {
        override fun run() {
            poll()
            handler.postDelayed(this, POLL_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        connect()
        handler.post(poller)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(poller)
        try {
            car?.javaClass?.getMethod("disconnect")?.invoke(car)
        } catch (t: Throwable) {
        }
        car = null
        propertyManager = null
    }

    /** True if this head unit exposes the Android Automotive car API at all. */
    fun isCarApiAvailable(): Boolean = connect()

    private fun connect(): Boolean {
        if (propertyManager != null) return true
        return try {
            val carClass = Class.forName("android.car.Car")
            val c = carClass.getMethod("createCar", Context::class.java).invoke(null, context)
                ?: return false
            val pm = carClass.getMethod("getCarManager", String::class.java).invoke(c, "property")
            car = c
            propertyManager = pm
            pm != null
        } catch (t: Throwable) {
            false
        }
    }

    private fun read(method: String, propId: Int): Any? {
        val pm = propertyManager ?: return null
        return try {
            pm.javaClass
                .getMethod(method, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(pm, propId, AREA_GLOBAL)
        } catch (t: Throwable) {
            null
        }
    }

    private fun poll() {
        if (!connect()) {
            update(State.UNKNOWN, null)
            return
        }
        val brakeOn = read("getBooleanProperty", PROP_PARKING_BRAKE_ON) as? Boolean
        val speedMs = read("getFloatProperty", PROP_PERF_VEHICLE_SPEED) as? Float
        val gear = read("getIntProperty", PROP_GEAR_SELECTION) as? Int

        val kmh = speedMs?.let { kotlin.math.abs(it) * 3.6f }
        val still = kmh == null || kmh <= STILL_KMH

        val newState = when {
            brakeOn == null && gear == null && kmh == null -> State.UNKNOWN
            brakeOn == true && still -> State.PARKED
            gear == GEAR_PARK && still -> State.PARKED
            else -> State.MOVING
        }
        update(newState, kmh)
    }

    private fun update(newState: State, kmh: Float?) {
        state = newState
        listener.onMotionUpdate(state, kmh)
    }
}
