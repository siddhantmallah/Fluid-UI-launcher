package app.kite.launcher.ui.adaptive

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.catch
import kotlin.math.max
import kotlin.math.min

/** Material window size classes: width breaks at 600 / 840 dp, height at 480 / 900 dp. */
enum class SizeClass { Compact, Medium, Expanded }

/** A fold or hinge, in window pixels. */
@Immutable
data class Hinge(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Runs top to bottom (a book), rather than side to side (a laptop / tabletop). */
    val vertical: Boolean,
    /** Half-folded (book or tabletop posture) rather than flat. */
    val halfOpened: Boolean,
    /** The two sides are separate areas: a physical hinge, or a half-folded screen. */
    val separating: Boolean,
) {
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
}

/** Where two side-by-side panes go inside an area, so the hinge falls in the gap between them (px, area-relative). */
@Immutable
data class PaneSplit(val start: Float, val paneWidth: Float, val gap: Float) {
    val secondStart get() = start + paneWidth + gap
}

/**
 * The window the app is drawn in right now, for layouts that adapt to phones, wide phones, foldables and
 * tablets: size classes, orientation, and the fold when there is one. Read it through [LocalWindowLayout].
 */
@Immutable
data class WindowLayout(
    val widthDp: Float = 400f,
    val heightDp: Float = 800f,
    val hinge: Hinge? = null,
) {
    val widthClass: SizeClass get() = when {
        widthDp < 600f -> SizeClass.Compact
        widthDp < 840f -> SizeClass.Medium
        else -> SizeClass.Expanded
    }
    val heightClass: SizeClass get() = when {
        heightDp < 480f -> SizeClass.Compact
        heightDp < 900f -> SizeClass.Medium
        else -> SizeClass.Expanded
    }

    /** A phone on its side, or a short multi-window slot: too short for a stacked dock and search bar. */
    val compactHeight: Boolean get() = heightClass == SizeClass.Compact
    val landscape: Boolean get() = widthDp > heightDp
    val wide: Boolean get() = widthClass != SizeClass.Compact

    /** An unfolded foldable held like a book: a fold top to bottom, so content goes in panes either side of it. */
    val bookFold: Hinge? get() = hinge?.takeIf { it.vertical }

    /** Half-folded like a laptop: the top half shows content, the bottom half holds the controls. */
    val tabletop: Hinge? get() = hinge?.takeIf { !it.vertical && (it.halfOpened || it.separating) }

    /** A fold that content shouldn't straddle (a book fold always; a side-to-side one only when it's bent or a real hinge). */
    val avoidHinge: Hinge? get() = bookFold ?: tabletop

    /** How wide a column of text and controls should get before it's centred with margins. */
    val readableWidth: Dp get() = when (widthClass) {
        SizeClass.Compact -> Dp.Infinity
        SizeClass.Medium -> 600.dp
        SizeClass.Expanded -> 720.dp
    }

    /**
     * Splits an area (window px: its left edge and width) into two equal panes around a vertical fold, or null
     * when there's no fold in it (or it's too far off-centre to split evenly). [minGap] is kept clear around the fold.
     */
    fun splitAround(areaLeft: Float, areaWidth: Float, minGap: Float): PaneSplit? {
        val fold = bookFold ?: return null
        val hl = fold.left - areaLeft
        val hr = fold.right - areaLeft
        if (hl <= 0f || hr >= areaWidth) return null
        val gap = (hr - hl).coerceAtLeast(0f) + minGap
        val center = (hl + hr) / 2f
        val pane = min(center - gap / 2f, areaWidth - center - gap / 2f)
        if (pane < areaWidth * 0.3f) return null
        return PaneSplit(start = center - gap / 2f - pane, paneWidth = pane, gap = gap)
    }
}

val LocalWindowLayout = staticCompositionLocalOf { WindowLayout() }

/** Measures the window and watches the fold (Jetpack WindowManager), and provides [LocalWindowLayout]. */
@Composable
fun ProvideWindowLayout(content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val container = LocalWindowInfo.current.containerSize
    var hinge by remember { mutableStateOf<Hinge?>(null) }
    if (activity != null) {
        LaunchedEffect(activity) {
            // Devices without WindowManager extensions just report no folds; never let this take the app down.
            runCatching { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }.getOrNull()
                ?.catch { hinge = null }
                ?.collect { info ->
                    hinge = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.let { f ->
                        val b = f.bounds
                        Hinge(
                            left = b.left.toFloat(),
                            top = b.top.toFloat(),
                            right = b.right.toFloat(),
                            bottom = b.bottom.toFloat(),
                            vertical = f.orientation == FoldingFeature.Orientation.VERTICAL,
                            halfOpened = f.state == FoldingFeature.State.HALF_OPENED,
                            separating = f.isSeparating,
                        )
                    }
                }
        }
    }
    val w = if (container.width > 0) container.width / density.density else config.screenWidthDp.toFloat()
    val h = if (container.height > 0) container.height / density.density else config.screenHeightDp.toFloat()
    val layout = remember(w, h, hinge) { WindowLayout(w, h, hinge) }
    CompositionLocalProvider(LocalWindowLayout provides layout, content = content)
}

/**
 * Keeps a column of content readable on big screens: full width on phones, centred and capped on tablets
 * ([cap], default [WindowLayout.readableWidth]). On a foldable that is half-folded like a book (or has a real
 * hinge) it keeps to the start side so nothing runs across the fold. For screens that fill the window.
 */
@Composable
fun Modifier.readableWidth(cap: Dp = Dp.Unspecified): Modifier {
    val window = LocalWindowLayout.current
    val density = LocalDensity.current
    val fold = window.bookFold?.takeIf { it.separating || it.halfOpened }
    if (fold != null) {
        val pane = with(density) { fold.left.toDp() } - 12.dp
        return this.fillMaxWidth().wrapContentWidth(Alignment.Start).width(pane.coerceAtLeast(280.dp))
    }
    val max = if (cap != Dp.Unspecified) cap else window.readableWidth
    if (max == Dp.Infinity) return this
    return this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max)
}

/** The home grid a fresh install starts with on this device: phones 4 × 5, wide phones 5 × 5, tablets 6 × 5. */
object DeviceGrid {
    data class Grid(val columns: Int, val rows: Int, val drawerColumns: Int)

    /** A foldable keeps its phone grid; unfolded, the home shows two of those pages side by side. */
    /** Declares a hinge, or at least has a hinge-angle sensor (not every foldable declares the feature). */
    fun isFoldable(context: Context): Boolean = Build.VERSION.SDK_INT >= 30 && runCatching {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) ||
            context.getSystemService(android.hardware.SensorManager::class.java)
                ?.getDefaultSensor(android.hardware.Sensor.TYPE_HINGE_ANGLE) != null
    }.getOrDefault(false)

    fun defaults(context: Context): Grid {
        val config = context.resources.configuration
        val sw = config.smallestScreenWidthDp
        val longSide = max(config.screenWidthDp, config.screenHeightDp)
        return when {
            isFoldable(context) -> Grid(4, 5, 4)
            sw >= 600 -> Grid(6, 5, 6)
            // Wide phones (e.g. 16:10 screens): a fifth column instead of oversized gaps.
            sw >= 480 -> Grid(5, 5, 5)
            longSide in 1 until 600 -> Grid(4, 4, 4) // small, squat screens
            else -> Grid(4, 5, 4)
        }
    }
}
