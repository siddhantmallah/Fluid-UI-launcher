package app.kite.launcher.ui.fluid

import android.app.Activity
import android.app.Dialog
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.RoundedRectBlurRegion
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/**
 * Glass over a wallpaper this app isn't allowed to see. Android keeps the picture to itself (and a live wallpaper isn't
 * even a picture), so the glass can't bend it; but Android will blur it for us, behind shapes we name:
 *  - Android 17 and newer blurs any number of rounded shapes behind a [SurfaceView] ([BlurRegionHost]), so the dock,
 *    folders, chips and the search bar are all real glass, also while they slide with a page;
 *  - Android 12 to 16 can only blur behind a whole window, so each piece that stays put gets a small empty window of its
 *    own underneath the launcher ([BlurWindowHost]).
 *
 * Every piece of glass on the home screen adds itself here; the host turns them into blur.
 */
@Stable
class SystemGlass(val everyPiece: Boolean) {
    class Piece {
        var coords: LayoutCoordinates? = null
        var radius = 0f
    }

    internal class Spot(val bounds: Rect, val radius: Float)

    internal val pieces = LinkedHashSet<Piece>()
    private var changes by mutableIntStateOf(0)

    fun changed() {
        changes++
    }

    /** Where each piece is now. Reading this notices pieces moving, coming and going. */
    internal fun spot(piece: Piece, window: Size): Spot? {
        val c = piece.coords?.takeIf { it.isAttached } ?: return null
        // The middle as it is on screen, the size as laid out: a tile mid-bounce is back to its own size a moment later.
        val middle = c.boundsInRootUnclipped().center
        val size = c.size.toSize()
        val bounds = Rect(middle.x - size.width / 2, middle.y - size.height / 2, middle.x + size.width / 2, middle.y + size.height / 2)
        if (size.minDimension < 1f || !bounds.overlaps(Rect(0f, 0f, window.width, window.height))) return null
        return Spot(bounds, piece.radius.coerceAtMost(size.minDimension / 2))
    }

    internal fun watch(): Int = changes

    private fun LayoutCoordinates.boundsInRootUnclipped(): Rect {
        var root = this
        while (true) root = root.parentLayoutCoordinates ?: break
        return root.localBoundingBoxOf(this, clipBounds = false)
    }
}

/** Set where Android blurs the wallpaper behind each piece of glass; null where it can't, or where the lens does it. */
val LocalSystemGlass = staticCompositionLocalOf<SystemGlass?> { null }

/** Adds this piece of glass to [glass], so the wallpaper is blurred behind it. */
internal fun Modifier.blurredBySystem(glass: SystemGlass, shape: Shape): Modifier = composed {
    val piece = remember { SystemGlass.Piece() }
    val density = LocalDensity.current
    DisposableEffect(glass, piece) {
        glass.pieces += piece
        glass.changed()
        onDispose {
            glass.pieces -= piece
            glass.changed()
        }
    }
    onGloballyPositioned {
        piece.coords = it
        piece.radius = (shape as? CornerBasedShape)?.topStart?.toPx(it.size.toSize(), density) ?: 0f
        glass.changed()
    }
}

/** How much Android blurs behind glass: soft enough that icons stand clear of it, less as the glass gets clearer. */
internal fun GlassLook.systemBlurPx(density: Density): Float = with(density) { (24f - 15f * (if (on) amount else 0.35f)).dp.toPx() }

/** Blurs the wallpaper behind every piece in [glass]. [level] fades it with the home screen, 0..1, read every frame. */
@Composable
fun SystemGlassHost(glass: SystemGlass, level: () -> Float) {
    val blur = LocalGlass.current.systemBlurPx(LocalDensity.current)
    when {
        Build.VERSION.SDK_INT >= 37 -> BlurRegionHost(glass, blur, level)
        Build.VERSION.SDK_INT >= 31 -> BlurWindowHost(glass, blur, level)
    }
}

/**
 * One see-through surface under the whole launcher; Android blurs what's behind it wherever we say. The shapes are handed
 * over while the frame is being drawn, so they travel with the same frame as the rims and icons on top of them.
 */
@RequiresApi(37)
@Composable
private fun BlurRegionHost(glass: SystemGlass, blur: Float, level: () -> Float) {
    var surface by remember { mutableStateOf<SurfaceView?>(null) }
    AndroidView(
        factory = { context ->
            SurfaceView(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                holder.setFormat(PixelFormat.TRANSLUCENT)
                // Nothing is ever painted on it, so a tiny picture stretched over the screen does.
                holder.setFixedSize(8, 8)
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        runCatching {
                            val canvas = holder.lockCanvas() ?: return@runCatching
                            canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                            holder.unlockCanvasAndPost(canvas)
                        }
                        glass.changed()
                    }

                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                    override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
                })
                surface = this
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            glass.watch()
            val view = surface ?: return@drawBehind
            val alpha = level().coerceIn(0f, 1f)
            val regions = if (alpha <= 0.01f) emptyList() else glass.pieces.mapNotNull { piece ->
                glass.spot(piece, size)?.let { spot ->
                    RoundedRectBlurRegion().apply {
                        setBounds(RectF(spot.bounds.left, spot.bounds.top, spot.bounds.right, spot.bounds.bottom))
                        setCornerRadii(spot.radius)
                        setAlpha(alpha)
                        setBlurRadius(blur)
                    }
                }
            }
            // A phone that refuses gets plain glass, never a home screen that won't open.
            runCatching { if (regions != view.blurRegions) view.setBlurRegions(regions) }
        },
    )
}

@RequiresApi(31)
@Composable
private fun BlurWindowHost(glass: SystemGlass, blur: Float, level: () -> Float) {
    val activity = LocalActivity.current ?: return
    val windows = remember(activity) { IdentityHashMap<SystemGlass.Piece, BlurWindow>() }
    DisposableEffect(windows) {
        onDispose {
            windows.values.forEach { it.close() }
            windows.clear()
        }
    }
    LaunchedEffect(glass, blur, windows) {
        val decor = activity.window.decorView
        snapshotFlow {
            glass.watch()
            // In steps: each one is a call to the window manager.
            (level().coerceIn(0f, 1f) * 8f).roundToInt() / 8f
        }.collect { alpha ->
            (windows.keys - glass.pieces).forEach { windows.remove(it)?.close() }
            glass.pieces.forEach { piece ->
                val spot = glass.spot(piece, Size(decor.width.toFloat(), decor.height.toFloat()))
                if (spot == null) windows.remove(piece)?.close()
                else windows.getOrPut(piece) { BlurWindow(activity) }.show(spot, (blur * alpha).roundToInt())
            }
        }
    }
}

/** An empty, untouchable window with round corners under the launcher's own, for the blur Android puts behind it. */
@RequiresApi(31)
private class BlurWindow(activity: Activity) {
    private val back = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT) }
    private var at = android.graphics.Rect()
    private var corner = -1f
    private var blur = -1
    private val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar).apply {
        setCancelable(false)
        window?.run {
            // "Media" windows sit behind the window they belong to: above the wallpaper, below everything we draw.
            setType(WindowManager.LayoutParams.TYPE_APPLICATION_MEDIA)
            setFormat(PixelFormat.TRANSLUCENT)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            )
            setWindowAnimations(0)
            setBackgroundDrawable(back)
            setContentView(View(context))
            decorView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            attributes = attributes.apply {
                gravity = Gravity.TOP or Gravity.LEFT
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
    }

    fun show(spot: SystemGlass.Spot, radius: Int) {
        val window = dialog.window ?: return
        val b = android.graphics.Rect(
            spot.bounds.left.roundToInt(), spot.bounds.top.roundToInt(), spot.bounds.right.roundToInt(), spot.bounds.bottom.roundToInt(),
        )
        if (spot.radius != corner) {
            corner = spot.radius
            back.cornerRadius = corner
            window.setBackgroundDrawable(back)
        }
        if (b != at) {
            at = b
            window.attributes = window.attributes.apply {
                x = b.left
                y = b.top
                width = b.width()
                height = b.height()
            }
        }
        if (radius != blur) {
            blur = radius
            window.setBackgroundBlurRadius(radius)
        }
        // The launcher can be going away just as this asks for a window under it.
        if (!dialog.isShowing) runCatching { dialog.show() }
    }

    fun close() {
        runCatching { dialog.dismiss() }
    }
}
