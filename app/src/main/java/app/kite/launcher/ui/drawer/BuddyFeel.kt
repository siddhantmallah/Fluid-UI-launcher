package app.kite.launcher.ui.drawer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import app.kite.launcher.ui.mascot.anime.Buddy
import app.kite.launcher.ui.mascot.anime.BuddyFeedback
import app.kite.launcher.ui.mascot.anime.BuddySettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** The buddy's noises. All of them are worked out here from plain waves; there are no recordings. */
internal enum class BuddySound(val seconds: Float) {
    /** A short rubbery chirp while their arms stretch. */
    Squeak(0.09f),
    /** The arms snapping back. */
    Boing(0.55f),
    /** "Whee!", once per circle. */
    Whee(0.5f),
    /** A wobbly groan after too many circles. */
    Dizzy(0.8f),
}

/**
 * How the buddy feels and sounds when you play with them. Everything runs on its own thread, because starting a sound or
 * a vibration can take a few milliseconds and these are asked for in the middle of drawing a frame. The thread and the
 * sounds only exist while the drawer is open and somebody has touched the buddy.
 */
internal class BuddyFeel(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    @Suppress("DEPRECATION")
    private val vibrator = (app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.takeIf { it.hasVibrator() }
    private val fine = vibrator?.hasAmplitudeControl() == true
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val tracks = HashMap<BuddySound, AudioTrack>() // only touched on the thread

    private fun post(block: () -> Unit) {
        val h = handler ?: HandlerThread("buddy-feel").also { it.start(); thread = it }.let { Handler(it.looper) }.also { handler = it }
        h.post { runCatching(block) }
    }

    /** Makes the sounds ready, so the first one isn't late. */
    fun warm() {
        if (BuddySettings.feedback == BuddyFeedback.Sound) post { BuddySound.entries.forEach { track(it) } }
    }

    fun release() {
        val h = handler ?: return
        h.post {
            tracks.values.forEach { runCatching { it.release() } }
            tracks.clear()
        }
        thread?.quitSafely()
        thread = null
        handler = null
    }

    /** One pull of the arms: [stretch] 0..1. Squeaks only while stretching further, not on the way back. */
    fun stretch(stretch: Float, further: Boolean, buddy: Buddy) {
        buzz(8 + (10 * stretch).toLong(), 0.18f + 0.6f * stretch)
        if (further) play(BuddySound.Squeak, buddy, 0.85f + 0.9f * stretch, 0.25f + 0.45f * stretch)
    }

    /** Let go: the further the arms were stretched, the bigger the spring back. */
    fun snap(stretch: Float, buddy: Buddy) {
        buzz(18 + (26 * stretch).toLong(), 0.35f + 0.65f * stretch)
        play(BuddySound.Boing, buddy, 1.15f - 0.3f * stretch, 0.35f + 0.5f * stretch)
    }

    /** Once round. [inARow] counts circles made without stopping: each is a little higher and stronger. */
    fun circle(inARow: Int, buddy: Buddy) {
        buzz(34, (0.55f + 0.15f * inARow).coerceAtMost(1f))
        play(BuddySound.Whee, buddy, (0.94f + 0.07f * inARow).coerceAtMost(1.4f), 0.8f)
    }

    fun dizzy(buddy: Buddy) = play(BuddySound.Dizzy, buddy, 1f, 0.7f)

    private fun buzz(ms: Long, strength: Float) {
        val v = vibrator ?: return
        if (BuddySettings.feedback == BuddyFeedback.Off) return
        post {
            val amplitude = if (fine) (strength * 255).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
            val effect = VibrationEffect.createOneShot(ms, amplitude)
            // Marked as touch feedback, so the phone's own touch-vibration switch and strength apply.
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
            }
        }
    }

    private fun play(sound: BuddySound, buddy: Buddy, rate: Float, volume: Float) {
        if (BuddySettings.feedback != BuddyFeedback.Sound) return
        post {
            // Nothing on silent or vibrate, and nothing over a call.
            if (audio == null || audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.mode != AudioManager.MODE_NORMAL) return@post
            val track = track(sound) ?: return@post
            if (track.playState != AudioTrack.PLAYSTATE_STOPPED) track.stop()
            track.reloadStaticData()
            // Tetsu is the bigger one: the same noises, deeper.
            track.playbackRate = (BuddySynth.RATE * rate * (if (buddy == Buddy.Tetsu) 0.62f else 1f)).toInt()
            track.setVolume(volume.coerceIn(0f, 1f))
            track.play()
        }
    }

    private fun track(sound: BuddySound): AudioTrack? = tracks[sound] ?: runCatching {
        val pcm = BuddySynth.render(sound)
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(BuddySynth.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
            .also {
                it.write(pcm, 0, pcm.size)
                tracks[sound] = it
            }
    }.getOrNull()
}

internal object BuddySynth {
    const val RATE = 24000

    fun render(sound: BuddySound): ShortArray {
        val n = (sound.seconds * RATE).toInt()
        val out = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / RATE.toFloat()
            val k = i / n.toFloat()
            val pitch = when (sound) {
                BuddySound.Squeak -> 620f + 520f * k * k
                // A plucked ruler: the note flutters fast, then slower and shallower as it settles.
                BuddySound.Boing -> 210f + 150f * exp(-5f * k) * (1f + 0.55f * sin(2f * PI.toFloat() * (17f * t - 8f * t * t)))
                // Up and over, with a little vibrato at the top.
                BuddySound.Whee -> 520f + 560f * sin(PI.toFloat() * k.pow(0.8f)) + 14f * sin(2f * PI.toFloat() * 7f * t)
                BuddySound.Dizzy -> 560f - 260f * k + 70f * sin(2f * PI.toFloat() * 5f * t)
            }
            phase += 2.0 * PI * pitch / RATE
            val p = phase.toFloat()
            val voice = when (sound) {
                BuddySound.Squeak -> sin(p) + 0.35f * sin(2f * p) + 0.2f * sin(3f * p)
                BuddySound.Boing -> sin(p) + 0.5f * sin(2f * p) * exp(-6f * k) + 0.22f * sin(3f * p) * exp(-9f * k)
                // Strong second harmonic, weak rest: closer to a small voice than to a beep.
                BuddySound.Whee, BuddySound.Dizzy -> 0.8f * sin(p) + 0.55f * sin(2f * p + 0.4f) + 0.16f * sin(3f * p) + 0.08f * sin(4f * p)
            }
            val attack = (t / 0.008f).coerceAtMost(1f)
            val body = when (sound) {
                BuddySound.Squeak -> sin(PI.toFloat() * k)
                BuddySound.Boing -> exp(-4.2f * k)
                BuddySound.Whee -> 0.65f + 0.35f * sin(PI.toFloat() * k)
                BuddySound.Dizzy -> 0.9f - 0.4f * k
            }
            // Fade the last bit right down to nothing, or it ends in a click.
            val tail = ((n - 1 - i) / (0.03f * RATE)).coerceAtMost(1f)
            out[i] = voice * attack * body * tail
        }
        val peak = out.maxOf { abs(it) }.coerceAtLeast(0.001f)
        return ShortArray(n) { (out[it] / peak * 0.7f * Short.MAX_VALUE).toInt().toShort() }
    }
}

/**
 * Notices a finger going round in circles, wherever the circle is: it adds up how much the direction of travel turns and
 * reports each full turn. Back-and-forth shaking turns both ways and cancels out.
 */
internal class CircleCounter(private val step: Float) {
    private var x = 0f
    private var y = 0f
    private var heading = Float.NaN
    private var turned = 0f
    private var started = false

    fun reset() {
        started = false
        heading = Float.NaN
        turned = 0f
    }

    /** True when the finger has just gone once round. */
    fun move(nx: Float, ny: Float): Boolean {
        if (!started) {
            started = true
            x = nx
            y = ny
            return false
        }
        val dx = nx - x
        val dy = ny - y
        if (hypot(dx, dy) < step) return false
        x = nx
        y = ny
        val now = atan2(dy, dx)
        val before = heading
        heading = now
        if (before.isNaN()) return false
        var d = now - before
        if (d > PI.toFloat()) d -= TAU
        if (d < -PI.toFloat()) d += TAU
        // Doubling back isn't turning.
        if (abs(d) > 2.3f) {
            turned = 0f
            return false
        }
        turned += d
        if (abs(turned) < TAU * 0.95f) return false
        turned = 0f
        return true
    }

    private companion object {
        const val TAU = (2.0 * PI).toFloat()
    }
}
