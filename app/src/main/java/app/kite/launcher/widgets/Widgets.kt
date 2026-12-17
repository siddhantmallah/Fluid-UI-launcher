package app.kite.launcher.widgets

import android.widget.RemoteViews
import android.widget.ProgressBar
import android.graphics.Bitmap
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.util.SizeF
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import app.kite.launcher.system.AppLock
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/** How long a widget's endless spinners play before they rest (see KiteWidgetHostView.calmSpinners). */
private const val ANIMATE_MS = 10_000L

/**
 * Widget view that lets the launcher take over on long-press (to move / resize it),
 * while normal taps and scrolls still reach the widget.
 *
 * A widget whose app is locked (App lock) doesn't pass taps on until you've unlocked that app: a widget's buttons
 * fire the app's own PendingIntents straight from Android, with no public hook for a launcher to step in, so the
 * only place to ask first is here, before the touch reaches the widget. The first tap asks for your fingerprint, face
 * or PIN; after that the widget works normally until the screen turns off. Until then its content is covered too
 * (a lock and the app's name), so a locked mail or chat app's widget doesn't show your messages.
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

    /** In a stack: vertical swipes the widget has no use for flip the stack. */
    var stacked = false
    private var lastDy = 0f
    private var downInStrip = false

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastDownTime = -1L
    private var longPressed = false
    private var dragging = false
    /** This gesture is held back because the widget's app is locked. */
    private var guarded = false

    /** The widget's app is locked and not unlocked yet: its content is covered. */
    private var covered = false
    private val lockListener: () -> Unit = { post { refreshCover() } }
    private val density = context.resources.displayMetrics.density
    private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(0xE6, 0x26, 0x27, 0x2C) }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val hintPaint = Paint(titlePaint).apply {
        color = Color.argb(0xB3, 0xFF, 0xFF, 0xFF)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, context.resources.displayMetrics)
        typeface = Typeface.DEFAULT
    }
    private val lockIcon by lazy {
        ContextCompat.getDrawable(context, android.R.drawable.ic_lock_lock)?.mutate()?.apply { setTint(Color.WHITE) }
    }
    private val coverRect = RectF()
    private var cachedLabel: String? = null

    /** Every widget gets rounded corners, like on Pixel (see [widgetCornerRadius]). */
    private val cornerRadius: Float = widgetCornerRadius(context)

    init {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val l = view.paddingLeft
                val t = view.paddingTop
                val r = view.width - view.paddingRight
                val b = view.height - view.paddingBottom
                if (r <= l || b <= t) return
                outline.setRoundRect(l, t, r, b, minOf(cornerRadius, (r - l) / 2f, (b - t) / 2f))
            }
        }
        clipToOutline = true
    }

    /** Rounds the widget's own background view (see [roundBackground]). */
    private val backgroundOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            if (view.width <= 0 || view.height <= 0) return
            outline.setRoundRect(0, 0, view.width, view.height, minOf(cornerRadius, view.width / 2f, view.height / 2f))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        roundBackground()
    }

    /**
     * Rounding this view's own edges isn't enough: many widgets (Gallery, older ones) draw a smaller, square card in
     * the middle of their cell, and that card's corners stayed square. Like Pixel's launcher, find the widget's
     * background — the view with id `background`, or else the shallowest big view with a background — and clip that to
     * rounded corners too. Runs after every layout, since a widget update can swap views.
     */
    private fun roundBackground() {
        val bg = findBackground() ?: return
        if (bg.outlineProvider !== backgroundOutline) {
            bg.outlineProvider = backgroundOutline
            bg.clipToOutline = true
        } else {
            bg.invalidateOutline()
        }
    }

    private fun findBackground(): View? {
        if (childCount == 0) return null
        findViewById<View>(android.R.id.background)?.takeIf { it !== this && it.isShown }?.let { return it }
        // Otherwise, level by level, the biggest visible view with a background, if it's a real card (a sixth of the
        // widget or more). Gallery's white card sits three levels down, centred in a frame much bigger than itself.
        val area = (width - paddingLeft - paddingRight).toLong() * (height - paddingTop - paddingBottom)
        if (area <= 0) return null
        var level: List<View> = (0 until childCount).map(::getChildAt)
        repeat(5) {
            level.filter { it.visibility == VISIBLE && it.background != null }
                .maxByOrNull { it.width.toLong() * it.height }
                ?.takeIf { it.width.toLong() * it.height >= area / 6 }
                ?.let { return it }
            level = level.filterIsInstance<ViewGroup>().filter { it.visibility == VISIBLE }.flatMap { g -> (0 until g.childCount).map(g::getChildAt) }
            if (level.isEmpty()) return null
        }
        return null
    }

    /**
     * Android puts 8 dp of empty space around every widget by default, on top of the gap the home grid already
     * leaves, so widgets looked smaller than the spot they took. The grid's own gap is enough.
     */
    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        setPadding(0, 0, 0, 0)
    }

    /** Where this widget really draws something, px inside it (null when that can't be told, or it draws nothing). */
    fun drawnBounds(): android.graphics.Rect? = runCatching {
        if (width <= 0 || height <= 0 || covered) return null
        // Through a Picture, since widgets may hold hardware bitmaps that a plain canvas refuses to draw.
        val picture = android.graphics.Picture()
        super.dispatchDraw(picture.beginRecording(width, height))
        picture.endRecording()
        val scale = 4
        val w = (width / scale).coerceAtLeast(1)
        val h = (height / scale).coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(picture, w, h, Bitmap.Config.HARDWARE).copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        var l = w
        var t = h
        var r = -1
        var b = -1
        for (y in 0 until h) for (x in 0 until w) if (px[y * w + x] ushr 24 > 40) {
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
        if (r < 0) null else android.graphics.Rect(l * scale, t * scale, (r + 1) * scale, (b + 1) * scale)
    }.getOrNull()

    /**
     * A widget can hold a spinner that never ends (Duolingo's pulsing "!" badge is one), and that alone redrew the
     * screen 120 times a second for as long as the home screen was showing. Spinners play for a while whenever the
     * widget appears or updates, then rest as a still picture.
     *
     * Neither stop() nor setVisible(false) ends an endless animated vector: it runs on the render thread for as long
     * as its view is drawn. So the view itself is hidden, with a picture of it in the parent's overlay instead.
     */
    private class Resting(val bar: ProgressBar, val parent: ViewGroup, val still: Drawable)

    private val resting = ArrayList<Resting>()
    private val calm = Runnable { calmSpinners(this) }

    private fun calmSpinners(group: ViewGroup) {
        for (i in 0 until group.childCount) {
            val view = group.getChildAt(i)
            when {
                view.visibility != VISIBLE -> Unit
                view is ProgressBar -> if (view.isIndeterminate && view.indeterminateDrawable is Animatable) rest(view, group)
                view is ViewGroup -> calmSpinners(view)
            }
        }
    }

    private fun rest(bar: ProgressBar, parent: ViewGroup) {
        if (bar.width <= 0 || bar.height <= 0) return
        val picture = Bitmap.createBitmap(bar.width, bar.height, Bitmap.Config.ARGB_8888)
        bar.draw(Canvas(picture))
        val still = BitmapDrawable(resources, picture).apply { setBounds(bar.left, bar.top, bar.right, bar.bottom) }
        parent.overlay.add(still)
        bar.visibility = INVISIBLE
        resting += Resting(bar, parent, still)
    }

    /** Puts the real spinners back (they start again by themselves) and lets them play for a while. */
    private fun playSpinners() {
        resting.forEach {
            it.parent.overlay.remove(it.still)
            it.bar.visibility = VISIBLE
        }
        resting.clear()
        removeCallbacks(calm)
        if (isShown) postDelayed(calm, ANIMATE_MS)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) playSpinners() else removeCallbacks(calm)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        playSpinners()
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        // Before the update, so it finds the widget's views as their app left them.
        playSpinners()
        super.updateAppWidget(remoteViews)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        AppLock.addListener(lockListener)
        refreshCover()
    }

    override fun onDetachedFromWindow() {
        AppLock.removeListener(lockListener)
        super.onDetachedFromWindow()
    }

    private fun refreshCover() {
        val now = lockKey()?.let(AppLock::needsUnlock) == true
        if (now == covered) return
        covered = now
        contentDescription = if (now) "${appLabel() ?: "Widget"}, locked. Double-tap to unlock" else null
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!covered) {
            super.dispatchDraw(canvas)
            return
        }
        // Covered: none of the widget's own views are drawn, only a lock and the app's name.
        coverRect.set(paddingLeft.toFloat(), paddingTop.toFloat(), (width - paddingRight).toFloat(), (height - paddingBottom).toFloat())
        if (coverRect.width() <= 0f || coverRect.height() <= 0f) return
        val radius = minOf(24f * density, coverRect.height() / 2f, coverRect.width() / 2f)
        canvas.drawRoundRect(coverRect, radius, radius, coverPaint)
        val icon = 22f * density
        val roomForText = coverRect.height() > 88f * density && coverRect.width() > 72f * density
        val cx = coverRect.centerX()
        val top = if (roomForText) coverRect.centerY() - icon - 6f * density else coverRect.centerY() - icon / 2f
        lockIcon?.let {
            it.setBounds((cx - icon / 2f).toInt(), top.toInt(), (cx + icon / 2f).toInt(), (top + icon).toInt())
            it.draw(canvas)
        }
        if (roomForText) {
            val maxW = coverRect.width() - 24f * density
            val title = TextUtils.ellipsize(appLabel() ?: "Locked", TextPaint(titlePaint), maxW, TextUtils.TruncateAt.END).toString()
            canvas.drawText(title, cx, top + icon + 22f * density, titlePaint)
            canvas.drawText("Tap to unlock", cx, top + icon + 40f * density, hintPaint)
        }
    }

    // While covered, screen readers hear "locked" instead of the widget's content, and a double-tap asks to unlock.
    override fun addChildrenForAccessibility(outChildren: ArrayList<View>) {
        if (!covered) super.addChildrenForAccessibility(outChildren)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (covered && action == AccessibilityNodeInfo.ACTION_CLICK) {
            askToUnlock()
            return true
        }
        return super.performAccessibilityAction(action, arguments)
    }

    /**
     * A list inside a widget claims every vertical swipe, even when it's already at its end, so a stack used to get
     * stuck on it. In a stack the claim only counts while the list can really move that way, and never for a swipe
     * down the stack's dots at the right edge: those always flip.
     */
    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && stacked && !longPressed && (downInStrip || !canMove(this, lastDy))) return
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    /** Whether anything under the finger can still scroll the way it's moving ([dy] px so far). */
    private fun canMove(view: View, dy: Float): Boolean {
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        if (downX < at[0] || downX > at[0] + view.width || downY < at[1] || downY > at[1] + view.height) return false
        if (view !== this && view.isShown && view.canScrollVertically(if (dy > 0) -1 else 1)) return true
        return view is ViewGroup && (0 until view.childCount).any { canMove(view.getChildAt(it), dy) }
    }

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

    private fun appLabel(): String? {
        cachedLabel?.let { return it }
        val info = appWidgetInfo ?: return null
        val pm = context.packageManager
        return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }
            .getOrElse { info.loadLabel(pm) }
            .also { cachedLabel = it }
    }

    private fun askToUnlock() {
        val key = lockKey() ?: return
        val label = appLabel() ?: return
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
                lastDy = 0f
                downInStrip = ev.x > width - 32f * density
                removeCallbacks(longPress)
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                lastDy = ev.rawY - downY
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

/**
 * The corner radius (px) widgets are clipped to: the system's widget radius on Android 12+ (kept between 16 and
 * 28 dp, since some skins report 0 or very large values), 20 dp before that. Without it, widgets whose apps draw a
 * plain square background showed hard square corners, alone and inside stacks.
 */
fun widgetCornerRadius(context: Context): Float {
    val density = context.resources.displayMetrics.density
    val fallback = 20f * density
    val system = if (Build.VERSION.SDK_INT >= 31) {
        runCatching { context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) }.getOrDefault(fallback)
    } else fallback
    return system.coerceIn(16f * density, 28f * density)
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

    /** Widget ids the saved home screens already use (see [allocate]). */
    private var claimed: Set<Int> = emptySet()

    /**
     * A new widget id. Android can lose a widget and later hand out its number again while the home screen still
     * remembers the old one; two places would then share one widget, and one of them showed nothing. Those are skipped.
     */
    fun allocate(): Int {
        val skipped = ArrayList<Int>()
        var id = host.allocateAppWidgetId()
        while (id in claimed && skipped.size < 100) {
            skipped += id
            id = host.allocateAppWidgetId()
        }
        skipped.forEach { runCatching { host.deleteAppWidgetId(it) } }
        return id
    }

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
        claimed = claimed - id
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Frees widget ids no longer on the home screen (e.g. after a crash mid-setup). */
    fun cleanup(valid: Set<Int>) {
        claimed = valid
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

    /**
     * The smallest part of a widget's w × h cells that still holds everything it draws, as (dx, dy, w, h) in cells;
     * null when it already fills its spot. Some widgets (Duolingo) keep one fixed shape and leave the rest empty.
     */
    fun tightSpot(id: Int, w: Int, h: Int, cellWidthPx: Float, cellHeightPx: Float): IntArray? {
        val view = views[id] ?: return null
        val drawn = view.drawnBounds() ?: return null
        // A little over a whole cell is fine: the widget scales down to it.
        fun cells(px: Int, cell: Float, max: Int) = ceil(px / cell - 0.2f).toInt().coerceIn(1, max)
        val nw = cells(drawn.width(), cellWidthPx, w)
        val nh = cells(drawn.height(), cellHeightPx, h)
        if (nw == w && nh == h) return null
        val dx = (drawn.exactCenterX() / cellWidthPx - nw / 2f).roundToInt().coerceIn(0, w - nw)
        val dy = (drawn.exactCenterY() / cellHeightPx - nh / 2f).roundToInt().coerceIn(0, h - nh)
        return intArrayOf(dx, dy, nw, nh)
    }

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
        // Gone (its app was removed): any size will do. Holding it to its size froze every stack it was in.
        if (info == null) return ResizeSpec(1, 1, cols, rows)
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
        // A widget that says it has one fixed size can still be resized: our cells differ from a standard grid's, so
        // its declared size often leaves empty margins (Duolingo), and one made smaller has to be able to grow back.
        // (Its current size used to be the limit, so shrinking it was for good.) It may go a little under its
        // declared minimum, since those widgets scale to the room they get.
        fun loose(px: Int, cell: Float, max: Int) = ceil(px * 0.7f / cell.coerceAtLeast(1f)).toInt().coerceIn(1, max)
        if (mode and AppWidgetProviderInfo.RESIZE_HORIZONTAL == 0) { minW = loose(minWpx, cellWidthPx, cols); maxW = cols }
        if (mode and AppWidgetProviderInfo.RESIZE_VERTICAL == 0) { minH = loose(minHpx, cellHeightPx, rows); maxH = rows }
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
