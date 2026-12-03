package app.kite.launcher.system

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.roundToInt

/** How the volume panel looks when you press the volume keys. [System] leaves Android's own panel alone. */
enum class VolumeStyle(val label: String) {
    System("Android default"),
    IOS("iOS"),
    Pixel("Pixel"),
    OneUI("One UI"),
    ColorOS("ColorOS"),
    HarmonyOS("HarmonyOS"),
    HyperOS("HyperOS"),
    Dots("Dot matrix"),
    Minimal("Minimal line"),
}

/**
 * Custom volume panels. With a style picked, the accessibility helper takes the volume keys (only those),
 * changes the media volume itself and shows one of these panels instead of the system one.
 * Calls, the lock screen with the screen off, and the Android default style are left to the system.
 */
object VolumePanel {
    @Volatile var style: VolumeStyle = VolumeStyle.System
        set(value) {
            field = value
            onStyleChanged?.invoke()
        }

    /** Set by the accessibility helper so it can start or stop filtering keys when the style changes. */
    @Volatile var onStyleChanged: (() -> Unit)? = null

    private var view: PanelView? = null
    private val main = Handler(Looper.getMainLooper())
    private val hide = Runnable { dismiss() }

    /** Called by the accessibility helper for every key event. Returns true when we handled it. */
    fun onKey(context: Context, event: KeyEvent): Boolean {
        if (style == VolumeStyle.System) return false
        val up = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        val down = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!up && !down) return false
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        // Calls and screen-off presses stay with the system.
        if (audio.mode != AudioManager.MODE_NORMAL) return false
        if (context.getSystemService(PowerManager::class.java)?.isInteractive != true) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            runCatching {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            }
            show(context)
        }
        return true
    }

    private fun level(audio: AudioManager): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
    }

    fun show(context: Context) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val existing = view
        if (existing != null && existing.style == style) {
            existing.animateTo(level(audio))
        } else {
            dismiss(immediately = true)
            val wm = context.getSystemService(WindowManager::class.java) ?: return
            val v = PanelView(context, style, audio)
            v.level = level(audio)
            val params = WindowManager.LayoutParams(
                v.panelWidth,
                v.panelHeight,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                x = if (style == VolumeStyle.Minimal) 0 else (14 * context.resources.displayMetrics.density).roundToInt()
                y = -(context.resources.displayMetrics.heightPixels * 0.06f).roundToInt()
                windowAnimations = 0
            }
            if (runCatching { wm.addView(v, params) }.isFailure) return
            view = v
            v.enter()
        }
        main.removeCallbacks(hide)
        main.postDelayed(hide, 2600)
    }

    internal fun keepAlive() {
        main.removeCallbacks(hide)
        // The expanded panel has more to read and four sliders to reach, so it stays longer.
        main.postDelayed(hide, if (view?.expanded == true) 6000 else 2600)
    }

    /** The three dots: grow the panel into every volume (media, call, ring, alarm) plus a sound settings link. */
    internal fun expand(v: View, width: Int, height: Int) {
        val wm = v.context.getSystemService(WindowManager::class.java) ?: return
        val params = v.layoutParams as? WindowManager.LayoutParams ?: return
        params.width = width
        params.height = height
        runCatching { wm.updateViewLayout(v, params) }
        keepAlive()
    }

    fun dismiss(immediately: Boolean = false) {
        val v = view ?: return
        view = null
        main.removeCallbacks(hide)
        val remove = { runCatching { v.context.getSystemService(WindowManager::class.java)?.removeView(v) } }
        if (immediately) remove() else v.exit { remove() }
    }

    /** Draws one panel style; drag on it to set the volume. */
    @SuppressLint("ViewConstructor")
    private class PanelView(context: Context, val style: VolumeStyle, private val audio: AudioManager) : View(context) {
        private val d = resources.displayMetrics.density
        private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        private val accent = if (Build.VERSION.SDK_INT >= 31) context.getColor(android.R.color.system_accent1_300) else Color.rgb(138, 180, 248)
        private val accentDark = if (Build.VERSION.SDK_INT >= 31) context.getColor(android.R.color.system_accent1_600) else Color.rgb(26, 115, 232)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val shadowPad = 10 * d

        var level = 0f
            set(value) {
                field = value.coerceIn(0f, 1f)
                invalidate()
            }
        private var animator: ValueAnimator? = null
        private var dragging = false

        /** True once the three dots were tapped: one column per volume stream. */
        var expanded = false
            private set
        private val streams = intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_RING, AudioManager.STREAM_ALARM)
        private val streamNames = arrayOf("Media", "Call", "Ring", "Alarm")
        private val columns = Array(streams.size) { RectF() }
        private val settingsRow = RectF()
        private var activeColumn = -1

        // Panel body size (without shadow padding), per style.
        private val collapsedW: Float = d * when (style) {
            VolumeStyle.IOS -> 56f
            VolumeStyle.Pixel -> 52f
            VolumeStyle.OneUI -> 62f
            VolumeStyle.ColorOS -> 76f
            VolumeStyle.HarmonyOS -> 44f
            VolumeStyle.HyperOS -> 68f
            VolumeStyle.Dots -> 38f
            VolumeStyle.Minimal -> 6f
            VolumeStyle.System -> 0f
        }
        private val collapsedH: Float = d * when (style) {
            VolumeStyle.IOS -> 180f
            VolumeStyle.Pixel -> 268f
            VolumeStyle.OneUI -> 250f
            VolumeStyle.ColorOS -> 230f
            VolumeStyle.HarmonyOS -> 236f
            VolumeStyle.HyperOS -> 270f
            VolumeStyle.Dots -> 252f
            VolumeStyle.Minimal -> 300f
            VolumeStyle.System -> 0f
        }
        private val bodyW: Float get() = if (expanded) 236 * d else collapsedW
        private val bodyH: Float get() = if (expanded) 318 * d else collapsedH
        val panelWidth: Int get() = (bodyW + shadowPad * 2).roundToInt()
        val panelHeight: Int get() = (bodyH + shadowPad * 2).roundToInt()

        /** The part of the panel that works as the slider track, in view coordinates. */
        private val track = RectF()

        init {
            if (Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null) // shadow layers
            alpha = 0f
        }

        fun enter() {
            translationX = 24 * d
            animate().alpha(1f).translationX(0f).setDuration(260).setInterpolator(OvershootInterpolator(1.1f)).start()
        }

        fun exit(done: () -> Unit) {
            animate().alpha(0f).translationX(20 * d).setDuration(200).setInterpolator(DecelerateInterpolator()).withEndAction(done).start()
        }

        fun animateTo(target: Float) {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(level, target).apply {
                duration = 180
                interpolator = DecelerateInterpolator()
                addUpdateListener { level = it.animatedValue as Float }
                start()
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    VolumePanel.dismiss()
                    return true
                }
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    if (expanded) {
                        touchExpanded(event)
                        return true
                    }
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && style == VolumeStyle.Pixel && event.y < track.top - 4 * d) {
                        cycleRinger()
                        return true
                    }
                    // The three dots under the slider. (Before, this touch was read as "slide to 0" and muted.)
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && style == VolumeStyle.Pixel && event.y > track.bottom + 4 * d) {
                        expanded = true
                        animator?.cancel()
                        VolumePanel.expand(this, panelWidth, panelHeight)
                        invalidate()
                        return true
                    }
                    // A finger that went down on the ringer or the dots never drags the slider.
                    if (event.actionMasked == MotionEvent.ACTION_MOVE && !dragging) return true
                    dragging = true
                    animator?.cancel()
                    val f = ((track.bottom - event.y) / track.height()).coerceIn(0f, 1f)
                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val index = (f * max).roundToInt()
                    if (index != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0) }
                    }
                    level = f
                    VolumePanel.keepAlive()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (expanded) {
                        activeColumn = -1
                        invalidate()
                        return true
                    }
                    dragging = false
                    animateTo(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat())
                }
            }
            return true
        }

        private fun touchExpanded(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (settingsRow.contains(event.x, event.y)) {
                    val intent = android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                    VolumePanel.dismiss()
                    return
                }
                activeColumn = columns.indexOfFirst { event.x >= it.left - 6 * d && event.x <= it.right + 6 * d && event.y >= it.top - 10 * d }
            }
            val i = activeColumn
            if (i < 0) return
            val col = columns[i]
            val f = ((col.bottom - event.y) / col.height()).coerceIn(0f, 1f)
            val stream = streams[i]
            val max = audio.getStreamMaxVolume(stream)
            val min = if (Build.VERSION.SDK_INT >= 28) runCatching { audio.getStreamMinVolume(stream) }.getOrDefault(0) else 0
            val index = (f * max).roundToInt().coerceAtLeast(min)
            if (index != audio.getStreamVolume(stream)) {
                // Ring at 0 can need Do Not Disturb access; the slider then simply stops at 1.
                runCatching { audio.setStreamVolume(stream, index, 0) }
            }
            if (stream == AudioManager.STREAM_MUSIC) level = streamLevel(stream)
            invalidate()
            VolumePanel.keepAlive()
        }

        private fun streamLevel(stream: Int): Float =
            audio.getStreamVolume(stream) / audio.getStreamMaxVolume(stream).coerceAtLeast(1).toFloat()

        // Expanded: every volume as a Pixel pill, sound settings underneath.
        private fun drawExpanded(c: Canvas, b: RectF) {
            val surface = if (dark) Color.rgb(31, 31, 35) else Color.rgb(242, 240, 247)
            shadowed(surface, 12 * d)
            c.drawRoundRect(b, 28 * d, 28 * d, paint)
            val pad = 14 * d
            val gap = 10 * d
            val colW = (b.width() - pad * 2 - gap * (streams.size - 1)) / streams.size
            val top = b.top + pad
            val bottom = b.bottom - 74 * d
            for (i in streams.indices) {
                val left = b.left + pad + i * (colW + gap)
                val col = columns[i]
                col.set(left, top, left + colW, bottom)
                flat(if (dark) Color.rgb(52, 52, 58) else Color.rgb(220, 218, 230))
                c.drawRoundRect(col, colW / 2, colW / 2, paint)
                val lvl = if (streams[i] == AudioManager.STREAM_MUSIC) level else streamLevel(streams[i])
                val fillTop = col.bottom - (col.height() - colW) * lvl - colW
                flat(if (i == activeColumn) accentDark else accent)
                c.drawRoundRect(col.left, fillTop, col.right, col.bottom, colW / 2, colW / 2, paint)
                val iconColor = if (i == activeColumn) Color.WHITE else Color.rgb(20, 20, 30)
                val cy = col.bottom - colW / 2
                when (streams[i]) {
                    AudioManager.STREAM_MUSIC -> speaker(c, col.centerX(), cy, 16 * d, iconColor, lvl)
                    AudioManager.STREAM_VOICE_CALL -> handset(c, col.centerX(), cy, 16 * d, iconColor)
                    AudioManager.STREAM_RING -> bell(c, col.centerX(), cy, 16 * d, iconColor, if (lvl <= 0f) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL)
                    else -> alarm(c, col.centerX(), cy, 16 * d, iconColor)
                }
                text.textSize = 11 * d
                text.color = if (dark) Color.rgb(220, 220, 228) else Color.rgb(40, 40, 50)
                c.drawText(streamNames[i], col.centerX(), bottom + 18 * d, text)
            }
            settingsRow.set(b.left + pad, b.bottom - 46 * d, b.right - pad, b.bottom - pad)
            flat(if (dark) Color.rgb(52, 52, 58) else Color.rgb(226, 224, 236))
            c.drawRoundRect(settingsRow, settingsRow.height() / 2, settingsRow.height() / 2, paint)
            text.textSize = 13 * d
            text.color = if (dark) Color.WHITE else Color.rgb(30, 30, 40)
            c.drawText("Sound settings", settingsRow.centerX(), settingsRow.centerY() + 4.5f * d, text)
        }

        private fun handset(c: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
            val s = size / 20f
            flat(color)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3.2f * s
            paint.strokeCap = Paint.Cap.ROUND
            c.drawArc(RectF(cx - 7 * s, cy - 7 * s, cx + 7 * s, cy + 7 * s), 110f, 140f, false, paint)
            paint.style = Paint.Style.FILL
            c.drawCircle(cx - 3.5f * s, cy - 6.4f * s, 2.2f * s, paint)
            c.drawCircle(cx - 3.5f * s, cy + 6.4f * s, 2.2f * s, paint)
        }

        private fun alarm(c: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
            val s = size / 20f
            flat(color)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.8f * s
            paint.strokeCap = Paint.Cap.ROUND
            c.drawCircle(cx, cy + s, 6.5f * s, paint)
            c.drawLine(cx, cy + s, cx, cy - 3 * s, paint)
            c.drawLine(cx, cy + s, cx + 3 * s, cy + 2.5f * s, paint)
            c.drawLine(cx - 8 * s, cy - 5 * s, cx - 5 * s, cy - 8 * s, paint)
            c.drawLine(cx + 8 * s, cy - 5 * s, cx + 5 * s, cy - 8 * s, paint)
        }

        private fun cycleRinger() {
            val next = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            // Silent needs Do Not Disturb access on some phones; fall back to normal.
            if (runCatching { audio.ringerMode = next }.isFailure) runCatching { audio.ringerMode = AudioManager.RINGER_MODE_NORMAL }
            invalidate()
            VolumePanel.keepAlive()
        }

        override fun onDraw(canvas: Canvas) {
            val body = RectF(shadowPad, shadowPad, shadowPad + bodyW, shadowPad + bodyH)
            if (expanded) {
                drawExpanded(canvas, body)
                return
            }
            when (style) {
                VolumeStyle.IOS -> drawIos(canvas, body)
                VolumeStyle.Pixel -> drawPixel(canvas, body)
                VolumeStyle.OneUI -> drawOneUi(canvas, body)
                VolumeStyle.ColorOS -> drawColorOs(canvas, body)
                VolumeStyle.HarmonyOS -> drawHarmony(canvas, body)
                VolumeStyle.HyperOS -> drawHyper(canvas, body)
                VolumeStyle.Dots -> drawDots(canvas, body)
                VolumeStyle.Minimal -> drawMinimal(canvas, body)
                VolumeStyle.System -> Unit
            }
        }

        private fun shadowed(color: Int, radius: Float = 14 * d) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.color = color
            paint.setShadowLayer(radius, 0f, 3 * d, Color.argb(70, 0, 0, 0))
        }

        private fun flat(color: Int) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.color = color
        }

        /** Fills [rect] from the bottom up to [level], clipped to the rounded shape. */
        private fun fillLevel(canvas: Canvas, rect: RectF, radius: Float, color: Int, shader: Shader? = null) {
            val save = canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
            flat(color)
            paint.shader = shader
            canvas.drawRect(rect.left, rect.bottom - rect.height() * level, rect.right, rect.bottom, paint)
            canvas.restoreToCount(save)
        }

        private fun percent() = "${(level * 100).roundToInt()}"

        // iOS: frosted capsule, white fill, speaker at the bottom.
        private fun drawIos(c: Canvas, b: RectF) {
            val r = 22 * d
            shadowed(if (dark) Color.argb(220, 44, 44, 46) else Color.argb(235, 236, 236, 240))
            c.drawRoundRect(b, r, r, paint)
            track.set(b)
            fillLevel(c, b, r, if (dark) Color.WHITE else Color.WHITE)
            if (!dark) {
                // Light mode: a soft edge so white-on-light still reads.
                paint.reset(); paint.isAntiAlias = true; paint.style = Paint.Style.STROKE; paint.strokeWidth = d; paint.color = Color.argb(30, 0, 0, 0)
                c.drawRoundRect(b, r, r, paint)
            }
            speaker(c, b.centerX(), b.bottom - 26 * d, 20 * d, if (level > 0.18f) Color.rgb(60, 60, 67) else if (dark) Color.WHITE else Color.rgb(60, 60, 67))
        }

        // Pixel: ringer button on top, accent pill slider with a thumb, settings dots below.
        private fun drawPixel(c: Canvas, b: RectF) {
            val surface = if (dark) Color.rgb(31, 31, 35) else Color.rgb(242, 240, 247)
            shadowed(surface, 12 * d)
            c.drawRoundRect(b, b.width() / 2, b.width() / 2, paint)
            val ringer = RectF(b.left + 6 * d, b.top + 6 * d, b.right - 6 * d, b.top + 6 * d + (b.width() - 12 * d))
            flat(if (dark) accentDark else accent)
            c.drawOval(ringer, paint)
            bell(c, ringer.centerX(), ringer.centerY(), 18 * d, if (dark) Color.WHITE else Color.rgb(20, 20, 30), audio.ringerMode)
            track.set(b.left + 6 * d, ringer.bottom + 10 * d, b.right - 6 * d, b.bottom - 34 * d)
            flat(if (dark) Color.rgb(52, 52, 58) else Color.rgb(220, 218, 230))
            c.drawRoundRect(track, track.width() / 2, track.width() / 2, paint)
            val fillTop = track.bottom - (track.height() - track.width()) * level - track.width()
            flat(accent)
            c.drawRoundRect(track.left, fillTop, track.right, track.bottom, track.width() / 2, track.width() / 2, paint)
            speaker(c, track.centerX(), track.bottom - track.width() / 2, 16 * d, if (dark) Color.rgb(20, 20, 30) else Color.rgb(20, 20, 30))
            flat(if (dark) Color.rgb(200, 200, 210) else Color.rgb(90, 90, 100))
            for (i in -1..1) c.drawCircle(b.centerX() + i * 6 * d, b.bottom - 17 * d, 2 * d, paint)
        }

        // One UI: big soft pill, blue fill, value on top.
        private fun drawOneUi(c: Canvas, b: RectF) {
            val r = 26 * d
            shadowed(if (dark) Color.argb(230, 40, 40, 44) else Color.argb(240, 250, 250, 252))
            c.drawRoundRect(b, r, r, paint)
            val inner = RectF(b.left + 7 * d, b.top + 34 * d, b.right - 7 * d, b.bottom - 7 * d)
            track.set(inner)
            flat(if (dark) Color.rgb(60, 60, 66) else Color.rgb(226, 228, 233))
            c.drawRoundRect(inner, r - 7 * d, r - 7 * d, paint)
            fillLevel(c, inner, r - 7 * d, Color.rgb(56, 132, 255))
            text.textSize = 15 * d
            text.color = if (dark) Color.WHITE else Color.rgb(30, 30, 34)
            c.drawText(percent(), b.centerX(), b.top + 24 * d, text)
            speaker(c, inner.centerX(), inner.bottom - 22 * d, 20 * d, Color.WHITE)
        }

        // ColorOS: wide glassy slab, light gradient fill, percentage inside.
        private fun drawColorOs(c: Canvas, b: RectF) {
            val r = 28 * d
            shadowed(if (dark) Color.argb(200, 30, 30, 34) else Color.argb(170, 255, 255, 255), 18 * d)
            c.drawRoundRect(b, r, r, paint)
            track.set(b)
            val grad = LinearGradient(0f, b.bottom, 0f, b.top, Color.WHITE, Color.argb(235, 235, 240, 255), Shader.TileMode.CLAMP)
            fillLevel(c, b, r, Color.WHITE, grad)
            val onFill = level > 0.82f
            text.textSize = 13 * d
            text.color = if (onFill || !dark) Color.rgb(40, 40, 48) else Color.WHITE
            c.drawText("${percent()}%", b.centerX(), b.top + 26 * d, text)
            speaker(c, b.centerX(), b.bottom - 28 * d, 22 * d, if (level > 0.15f) Color.rgb(40, 40, 48) else if (dark) Color.WHITE else Color.rgb(40, 40, 48))
        }

        // HarmonyOS: slim capsule with a rounded fill and the number underneath.
        private fun drawHarmony(c: Canvas, b: RectF) {
            val r = b.width() / 2
            shadowed(if (dark) Color.argb(225, 36, 36, 40) else Color.argb(240, 255, 255, 255))
            c.drawRoundRect(b, r, r, paint)
            val inner = RectF(b.left + 8 * d, b.top + 10 * d, b.right - 8 * d, b.bottom - 34 * d)
            track.set(inner)
            flat(if (dark) Color.rgb(64, 64, 70) else Color.rgb(230, 232, 236))
            c.drawRoundRect(inner, inner.width() / 2, inner.width() / 2, paint)
            val top = inner.bottom - (inner.height() - inner.width()) * level - inner.width()
            flat(Color.rgb(10, 89, 247))
            c.drawRoundRect(inner.left, top, inner.right, inner.bottom, inner.width() / 2, inner.width() / 2, paint)
            text.textSize = 12 * d
            text.color = if (dark) Color.WHITE else Color.rgb(25, 25, 30)
            c.drawText(percent(), b.centerX(), b.bottom - 14 * d, text)
        }

        // HyperOS: tall rounded slab, translucent fill with a big speaker.
        private fun drawHyper(c: Canvas, b: RectF) {
            val r = 24 * d
            shadowed(if (dark) Color.argb(210, 28, 28, 30) else Color.argb(225, 238, 238, 240))
            c.drawRoundRect(b, r, r, paint)
            track.set(b)
            fillLevel(c, b, r, if (dark) Color.argb(240, 245, 245, 245) else Color.WHITE)
            if (dragging || animator?.isRunning == true) {
                text.textSize = 16 * d
                text.color = if (level > 0.88f) Color.rgb(30, 30, 30) else if (dark) Color.WHITE else Color.rgb(30, 30, 30)
                c.drawText(percent(), b.centerX(), b.top + 28 * d, text)
            }
            speaker(c, b.centerX(), b.bottom - 30 * d, 26 * d, if (level > 0.16f) Color.rgb(30, 30, 30) else if (dark) Color.WHITE else Color.rgb(30, 30, 30))
        }

        // Dot matrix: a column of dots on black, one red dot marks the level.
        private fun drawDots(c: Canvas, b: RectF) {
            val r = b.width() / 2
            shadowed(Color.rgb(12, 12, 12))
            c.drawRoundRect(b, r, r, paint)
            val count = 16
            val top = b.top + 16 * d
            val bottom = b.bottom - 16 * d
            track.set(b.left, top, b.right, bottom)
            val step = (bottom - top) / (count - 1)
            val lit = (level * count).roundToInt()
            for (i in 0 until count) {
                val y = bottom - i * step
                flat(
                    when {
                        i == lit - 1 -> Color.rgb(215, 25, 33)
                        i < lit -> Color.WHITE
                        else -> Color.rgb(60, 60, 60)
                    },
                )
                c.drawCircle(b.centerX(), y, 3.6f * d, paint)
            }
        }

        // Minimal: a hairline on the screen edge.
        private fun drawMinimal(c: Canvas, b: RectF) {
            track.set(b)
            flat(Color.argb(90, 128, 128, 128))
            c.drawRoundRect(b, b.width() / 2, b.width() / 2, paint)
            fillLevel(c, b, b.width() / 2, accent)
        }

        private fun speaker(c: Canvas, cx: Float, cy: Float, size: Float, color: Int, lvl: Float = level) {
            val s = size / 20f
            flat(color)
            val body = Path().apply {
                moveTo(cx - 8 * s, cy - 3 * s)
                lineTo(cx - 4 * s, cy - 3 * s)
                lineTo(cx + 1 * s, cy - 8 * s)
                lineTo(cx + 1 * s, cy + 8 * s)
                lineTo(cx - 4 * s, cy + 3 * s)
                lineTo(cx - 8 * s, cy + 3 * s)
                close()
            }
            c.drawPath(body, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.8f * s
            paint.strokeCap = Paint.Cap.ROUND
            if (lvl <= 0.001f) {
                c.drawLine(cx + 4 * s, cy - 4 * s, cx + 10 * s, cy + 4 * s, paint)
                c.drawLine(cx + 10 * s, cy - 4 * s, cx + 4 * s, cy + 4 * s, paint)
            } else {
                c.drawArc(RectF(cx - 2 * s, cy - 5 * s, cx + 8 * s, cy + 5 * s), -50f, 100f, false, paint)
                if (lvl > 0.5f) c.drawArc(RectF(cx - 4 * s, cy - 9 * s, cx + 12 * s, cy + 9 * s), -50f, 100f, false, paint)
            }
        }

        private fun bell(c: Canvas, cx: Float, cy: Float, size: Float, color: Int, mode: Int) {
            val s = size / 20f
            flat(color)
            if (mode == AudioManager.RINGER_MODE_VIBRATE) {
                // Phone with shake marks.
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.8f * s
                c.drawRoundRect(cx - 4 * s, cy - 7 * s, cx + 4 * s, cy + 7 * s, 1.5f * s, 1.5f * s, paint)
                c.drawLine(cx - 8 * s, cy - 3 * s, cx - 8 * s, cy + 3 * s, paint)
                c.drawLine(cx + 8 * s, cy - 3 * s, cx + 8 * s, cy + 3 * s, paint)
                return
            }
            val p = Path().apply {
                moveTo(cx - 7 * s, cy + 5 * s)
                cubicTo(cx - 6 * s, cy + 2 * s, cx - 6 * s, cy - 7 * s, cx, cy - 7 * s)
                cubicTo(cx + 6 * s, cy - 7 * s, cx + 6 * s, cy + 2 * s, cx + 7 * s, cy + 5 * s)
                close()
            }
            c.drawPath(p, paint)
            c.drawCircle(cx, cy + 7.5f * s, 1.8f * s, paint)
            if (mode == AudioManager.RINGER_MODE_SILENT) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f * s
                paint.strokeCap = Paint.Cap.ROUND
                c.drawLine(cx - 8 * s, cy - 8 * s, cx + 8 * s, cy + 8 * s, paint)
            }
        }
    }
}
