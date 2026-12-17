package app.kite.launcher.ui.fluid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The phone's sensors feeding the fluid UI — only while the home screen is on screen:
 *  - [tilt]: how far you've tipped the phone from the way you're holding it (−1…1 each axis, smoothed).
 *    The wallpaper drifts with it, glass highlights catch the light, the Today sun and page dots sway.
 *  - [bright]: you're in direct sunlight — glass panels turn more solid so they stay readable.
 *  - a firm shake calls back (shake to undo).
 * Values are read at draw time, so tilting redraws a few layers without recomposing anything.
 */
object FluidSensors {
    var tilt by mutableStateOf(Offset.Zero)
        internal set
    var bright by mutableStateOf(false)
        internal set
}

/**
 * Sensor events arrive here, off the main thread: at game rate the gravity and motion sensors deliver ~100 events
 * a second between them, and on the main thread each one queued behind (and between) frames. Only the smoothed
 * result is handed to the main thread, and only when it actually moved. One thread for the whole process.
 */
private val sensorHandler: Handler by lazy {
    Handler(HandlerThread("kite-sensors").apply { start() }.looper)
}

/**
 * Carries values from the sensor thread to Compose state on the main thread. Posts are coalesced (at most one
 * pending tilt), and once [stop]ped nothing late lands: [stop] and the posted work both run on the main thread.
 */
private class SensorRelay {
    private val main = Handler(Looper.getMainLooper())
    private var live = true
    private val tilt = AtomicReference<Offset?>(null)
    private val tiltPosted = AtomicBoolean(false)
    private val applyTilt = Runnable {
        tiltPosted.set(false)
        val next = tilt.getAndSet(null)
        if (live && next != null) FluidSensors.tilt = next
    }

    fun tilt(value: Offset) {
        tilt.set(value)
        if (tiltPosted.compareAndSet(false, true)) main.post(applyTilt)
    }

    fun bright(value: Boolean) = main.post { if (live) FluidSensors.bright = value }

    fun run(block: () -> Unit) = main.post { if (live) block() }

    /** Main thread only. */
    fun stop() {
        live = false
        main.removeCallbacks(applyTilt)
    }
}

@Composable
fun FluidSensorEffect(enabled: Boolean, onShake: () -> Unit, paused: Boolean = false) {
    val context = LocalContext.current
    val shake by rememberUpdatedState(onShake)
    LifecycleResumeEffect(enabled, paused) {
        if (!enabled) {
            FluidSensors.tilt = Offset.Zero
            FluidSensors.bright = false
            return@LifecycleResumeEffect onPauseOrDispose { }
        }
        // Paused (a panel covers home): stop listening but keep the last tilt, so nothing jumps; holding the
        // phone would otherwise redraw the drawer ~60 times a second.
        if (paused) return@LifecycleResumeEffect onPauseOrDispose { }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val gravity = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val motion = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val light = sm.getDefaultSensor(Sensor.TYPE_LIGHT)

        var baseX = Float.NaN
        var baseY = Float.NaN
        var fx = 0f
        var fy = 0f
        var peaks = 0
        var lastPeak = 0L
        var lastShake = 0L
        // Everything above is only touched on the sensor thread; this is the last value handed to Compose.
        var published = FluidSensors.tilt
        var bright = FluidSensors.bright
        val relay = SensorRelay()

        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                        val x = e.values[0] / SensorManager.GRAVITY_EARTH
                        val y = e.values[1] / SensorManager.GRAVITY_EARTH
                        if (baseX.isNaN()) {
                            baseX = x
                            baseY = y
                        }
                        // The neutral pose slowly follows how you hold the phone, so only changes count.
                        baseX += (x - baseX) * 0.012f
                        baseY += (y - baseY) * 0.012f
                        fx += ((x - baseX) * 2.4f - fx) * 0.2f
                        fy += ((y - baseY) * 2.4f - fy) * 0.2f
                        val next = Offset((-fx).coerceIn(-1f, 1f), fy.coerceIn(-1f, 1f))
                        // Ignore sensor noise, so a phone lying still causes no redraws at all.
                        if (abs(next.x - published.x) > 0.006f || abs(next.y - published.y) > 0.006f) {
                            published = next
                            relay.tilt(next)
                        }
                    }
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                        if (m > 13f) {
                            val t = SystemClock.uptimeMillis()
                            peaks = if (t - lastPeak < 450) peaks + 1 else 1
                            lastPeak = t
                            if (peaks >= 3 && t - lastShake > 1500) {
                                lastShake = t
                                peaks = 0
                                relay.run { shake() }
                            }
                        }
                    }
                    Sensor.TYPE_LIGHT -> {
                        val lux = e.values[0]
                        // Hysteresis so it doesn't flicker at the edge.
                        val next = if (!bright && lux > 9000f) true else if (bright && lux < 4000f) false else bright
                        if (next != bright) {
                            bright = next
                            relay.bright(next)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        // Game rate stays: the smoothing above is tuned per sample at that rate, and the UI rate (~16 Hz) would
        // make the wallpaper drift visibly steppier and could miss the short peaks of a shake.
        // Registered from the sensor thread: each call is a round trip to the system (1-4 ms each, three sensors), and
        // this runs as the drawer passes halfway, so on the main thread it dropped a frame in the middle of the swipe.
        // The handler runs them in order, so a quick open-and-close can't leave a listener behind.
        sensorHandler.post {
            gravity?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME, sensorHandler) }
            motion?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME, sensorHandler) }
            light?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL, sensorHandler) }
        }
        onPauseOrDispose {
            sensorHandler.post { sm.unregisterListener(listener) }
            relay.stop()
            FluidSensors.tilt = Offset.Zero
        }
    }
}
