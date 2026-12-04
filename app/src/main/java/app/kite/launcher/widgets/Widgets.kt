package app.kite.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import app.kite.launcher.system.AppLock
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Widget view that lets the launcher take over on long-press (to move / resize it),
 * while normal taps and scrolls still reach the widget.
 *
 * A widget whose app is locked (App lock) doesn't pass taps on until you've unlocked that app: a widget's buttons
 * fire the app's own PendingIntents straight from Android, with no public hook for a launcher to step in, so the
 * only place to ask first is here, before the touch reaches the widget. The first tap asks for your fingerprint, face
 * or PIN; after that the widget works normally until the screen turns off. What the widget shows stays visible.
 */
class KiteWidgetHostView(context: Context) : AppWidgetHostView(context) {
    interface Listener {
        fun onLongPress()
        fun onLongRelease()
        fun onDragStart(rawX: Float, rawY: Float)
        fun onDrag(rawX: Float, rawY: Float)
        fun onDragEnd()
    }

    var listener: Listener? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastDownTime = -1L
    private var longPressed = false
    private var dragging = false
    /** This gesture is held back because the widget's app is locked. */
    private var guarded = false

    private val longPress = Runnable {
        longPressed = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        parent?.requestDisallowInterceptTouchEvent(true)
        listener?.onLongPress()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // Once long-pressed, keep every remaining event (including the final UP) away from the widget,
        // so letting go doesn't also "click" whatever button was under the finger.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) guarded = lockKey()?.let(AppLock::needsUnlock) == true
        val wasLongPressed = longPressed
        handle(ev)
        return guarded || wasLongPressed || longPressed
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val tap = guarded && ev.actionMasked == MotionEvent.ACTION_UP && !longPressed && hypot(ev.rawX - downX, ev.rawY - downY) <= slop
        if (ev.actionMasked != MotionEvent.ACTION_DOWN || ev.downTime != lastDownTime) handle(ev)
        if (tap) askToUnlock()
        if (!longPressed && !guarded) super.onTouchEvent(ev)
        return true
    }

    private fun lockKey(): String? {
        val info = appWidgetInfo ?: return null
        if (AppLock.locked.value.isEmpty()) return null
        return AppLock.keyFor(info.provider.packageName, info.profile)
    }

    private fun askToUnlock() {
        val key = lockKey() ?: return
        val info = appWidgetInfo ?: return
        val pm = context.packageManager
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }
            .getOrElse { info.loadLabel(pm) }
        // Unlocking is all this tap does; the widget answers taps from the next one on.
        AppLock.open(key, label) {}
    }

    private fun handle(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastDownTime = ev.downTime
                longPressed = false
                dragging = false
                downX = ev.rawX
                downY = ev.rawY
                removeCallbacks(longPress)
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = hypot(ev.rawX - downX, ev.rawY - downY) > slop
                if (!longPressed) {
                    if (moved) removeCallbacks(longPress)
                } else {
                    if (!dragging && moved) {
                        dragging = true
                        listener?.onDragStart(ev.rawX, ev.rawY)
                    }
                    if (dragging) listener?.onDrag(ev.rawX, ev.rawY)
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (longPressed) {
                    if (dragging) listener?.onDragEnd() else listener?.onLongRelease()
                }
                longPressed = false
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                if (dragging) listener?.onDragEnd()
                longPressed = false
                dragging = false
            }
        }
    }
}

class KiteWidgetHost(context: Context, hostId: Int) : AppWidgetHost(context, hostId) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        KiteWidgetHostView(context)
}

data class ResizeSpec(val minW: Int, val minH: Int, val maxW: Int, val maxH: Int) {
    val horizontal: Boolean get() = maxW > minW
    val vertical: Boolean get() = maxH > minH

    /** Room both specs allow (for a stack: every widget in it has to cope), always including the current size. */
    fun and(other: ResizeSpec, w: Int, h: Int) = ResizeSpec(
        maxOf(minW, other.minW).coerceAtMost(w),
        maxOf(minH, other.minH).coerceAtMost(h),
        minOf(maxW, other.maxW).coerceAtLeast(w),
        minOf(maxH, other.maxH).coerceAtLeast(h),
    )
}

/** How far Fluid AI's own widgets can shrink and grow (each also copes below its minimum, e.g. inside a stack). */
fun builtinSpec(type: app.kite.launcher.data.ItemType, w: Int, h: Int, cols: Int, rows: Int): ResizeSpec = when (type) {
    app.kite.launcher.data.ItemType.Clock -> ResizeSpec(minOf(2, w), 1, cols, rows)
    app.kite.launcher.data.ItemType.Glance -> ResizeSpec(minOf(3, w), 1, cols, maxOf(2, h))
    app.kite.launcher.data.ItemType.Today -> ResizeSpec(minOf(3, w), minOf(2, h), cols, rows)
    app.kite.launcher.data.ItemType.Health -> ResizeSpec(minOf(2, w), 1, cols, rows)
    app.kite.launcher.data.ItemType.Pet -> ResizeSpec(1, 1, cols, maxOf(3, h).coerceAtMost(rows))
    else -> ResizeSpec(w, h, w, h)
}

/** Owns the AppWidgetHost: creating, sizing and removing widgets. */
class Widgets(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host = KiteWidgetHost(context.applicationContext, HOST_ID)
    private val views = HashMap<Int, KiteWidgetHostView>()

    fun startListening() {
        runCatching { host.startListening() }
    }

    fun stopListening() {
        runCatching { host.stopListening() }
    }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun allocate(): Int = host.allocateAppWidgetId()

    /** Reuses one view per widget so it keeps its state when the home screen recomposes. */
    fun view(context: Context, id: Int): KiteWidgetHostView? {
        views[id]?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        val info = info(id) ?: return null
        val view = host.createView(context, id, info) as? KiteWidgetHostView ?: return null
        views[id] = view
        return view
    }

    fun releaseViews() = views.clear()

    fun delete(id: Int) {
        views.remove(id)
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Frees widget ids no longer on the home screen (e.g. after a crash mid-setup). */
    fun cleanup(valid: Set<Int>) {
        runCatching { host.appWidgetIds.filter { it !in valid }.forEach(::delete) }
    }

    fun providers(): List<AppWidgetProviderInfo> {
        val profiles = context.getSystemService(LauncherApps::class.java).profiles
        return profiles.flatMap { user -> runCatching { manager.getInstalledProvidersForProfile(user) }.getOrDefault(emptyList()) }
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
    }

    /** Pixel's "Widgets" in an app's long-press menu shows only when the app has home screen widgets. */
    fun hasWidgets(packageName: String, user: android.os.UserHandle): Boolean = runCatching {
        manager.getInstalledProvidersForPackage(packageName, user).any { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
    }.getOrDefault(false)

    fun updateSize(id: Int, widthDp: Float, heightDp: Float) {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp.toInt())
            if (Build.VERSION.SDK_INT >= 31) {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(widthDp, heightDp)))
            }
        }
        runCatching { manager.updateAppWidgetOptions(id, options) }
    }

    /** Default size in cells, the same way the system launcher works it out. */
    fun span(info: AppWidgetProviderInfo, cellWidthPx: Float, cellHeightPx: Float, cols: Int, rows: Int): Pair<Int, Int> {
        // The widget's own default size, in our (often roomier) cells — so a small widget takes only the rows it
        // needs instead of the extra empty space a standard grid's "target" cell count would give it.
        val fitW = ceil(info.minWidth / cellWidthPx.coerceAtLeast(1f) - 0.02f).toInt().coerceIn(1, cols)
        val fitH = ceil(info.minHeight / cellHeightPx.coerceAtLeast(1f) - 0.02f).toInt().coerceIn(1, rows)
        val floorH = if (info.minResizeHeight > 0) ceil(info.minResizeHeight / cellHeightPx.coerceAtLeast(1f) - 0.02f).toInt().coerceIn(1, rows) else 1
        if (Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            val h = if (info.minHeight > 0) minOf(info.targetCellHeight, maxOf(fitH, floorH)) else info.targetCellHeight
            return info.targetCellWidth.coerceIn(1, cols) to h.coerceIn(1, rows)
        }
        return fitW to fitH
    }

    fun resizeSpec(info: AppWidgetProviderInfo?, currentW: Int, currentH: Int, cellWidthPx: Float, cellHeightPx: Float, cols: Int, rows: Int): ResizeSpec {
        if (info == null) return ResizeSpec(currentW, currentH, currentW, currentH)
        val mode = info.resizeMode
        val minWpx = if (info.minResizeWidth > 0) info.minResizeWidth else info.minWidth
        val minHpx = if (info.minResizeHeight > 0) info.minResizeHeight else info.minHeight
        var minW = ceil(minWpx / cellWidthPx.coerceAtLeast(1f)).toInt().coerceIn(1, cols)
        var minH = ceil(minHpx / cellHeightPx.coerceAtLeast(1f)).toInt().coerceIn(1, rows)
        var maxW = cols
        var maxH = rows
        if (Build.VERSION.SDK_INT >= 31) {
            if (info.maxResizeWidth > 0) maxW = ceil(info.maxResizeWidth / cellWidthPx).toInt().coerceIn(minW, cols)
            if (info.maxResizeHeight > 0) maxH = ceil(info.maxResizeHeight / cellHeightPx).toInt().coerceIn(minH, rows)
        }
        // Even a fixed-size widget may get shorter, down to the rows its own default height needs: our rows are
        // often taller than a standard grid's, so its "target" span leaves big empty margins (e.g. Duolingo).
        // Width stays fixed — many widgets draw wider than the minimum they declare.
        val fitH = if (info.minHeight > 0) ceil(info.minHeight / cellHeightPx.coerceAtLeast(1f) - 0.02f).toInt().coerceIn(1, rows) else currentH
        if (mode and AppWidgetProviderInfo.RESIZE_HORIZONTAL == 0) { minW = currentW; maxW = currentW }
        if (mode and AppWidgetProviderInfo.RESIZE_VERTICAL == 0) { minH = minOf(currentH, fitH); maxH = currentH }
        return ResizeSpec(minW.coerceAtMost(currentW), minH.coerceAtMost(currentH), maxW.coerceAtLeast(currentW), maxH.coerceAtLeast(currentH))
    }

    /** Whether a widget can be shown at w × h cells (e.g. to join a stack of that size). */
    fun fitsFootprint(info: AppWidgetProviderInfo, w: Int, h: Int, cellWidthPx: Float, cellHeightPx: Float, cols: Int, rows: Int): Boolean {
        val (dw, dh) = span(info, cellWidthPx, cellHeightPx, cols, rows)
        val spec = resizeSpec(info, dw, dh, cellWidthPx, cellHeightPx, cols, rows)
        return w in spec.minW..spec.maxW && h in spec.minH..spec.maxH
    }

    fun needsConfiguration(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT >= 31 &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0 &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
        ) return false
        return true
    }

    companion object {
        const val HOST_ID = 0x4B17
    }
}
