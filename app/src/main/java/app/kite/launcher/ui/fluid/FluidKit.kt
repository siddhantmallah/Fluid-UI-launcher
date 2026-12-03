package app.kite.launcher.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * Shared pieces of the Fluid design that every screen can use. The rule they all follow: animate, then stop.
 * Nothing here keeps drawing once it has settled (an animation that never ends cost half a CPU core in 1.2.3).
 */

/** Where the last finger went down, in screen pixels. The activities record it in dispatchTouchEvent. */
object FluidTouch {
    @Volatile var last: Offset? = null
}

/**
 * Material's AlertDialog, but in Fluid design it pours out of the spot you tapped: a round drop that
 * wobbles open into the card. Same parameters, so files switch to it with an import alias.
 */
@Composable
fun FluidAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    // On a foldable, the dialog's window moves into one pane instead of straddling the fold.
    val confirm: @Composable () -> Unit = {
        app.kite.launcher.ui.adaptive.KeepOffFold()
        confirmButton()
    }
    if (!LocalFluid.current) {
        MaterialAlertDialog(onDismissRequest, confirm, modifier, dismissButton, icon, title, text, properties = properties)
        return
    }
    // Two springs a little out of step: width overshoots while height catches up, so it lands like jelly.
    val wide = remember { Animatable(0f) }
    val tall = remember { Animatable(0f) }
    val from = remember { FluidTouch.last }
    val origin = remember { arrayOf<Offset?>(null) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.coroutineScope {
            launch { wide.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f)) }
            launch { tall.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 420f)) }
        }
    }
    MaterialAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirm,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = properties,
        modifier = modifier
            .onGloballyPositioned { c ->
                if (origin[0] == null && from != null) {
                    val center = c.localToScreen(Offset(c.size.width / 2f, c.size.height / 2f))
                    origin[0] = from - center
                }
            }
            .graphicsLayer {
                val w = wide.value
                val h = tall.value
                val p = min(w, h).coerceIn(0f, 1f)
                val travel = origin[0] ?: Offset.Zero
                translationX = travel.x * (1f - p)
                translationY = travel.y * (1f - p)
                scaleX = 0.12f + 0.88f * w
                scaleY = 0.12f + 0.88f * h
                alpha = (p * 2.5f).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin.Center
                // A circle at first, spreading into the card's rounded corners.
                shape = DropShape(p)
                clip = p < 0.999f
            },
    )
}

/** Rounded rectangle whose corners go from fully round (0) to 28dp (1). */
private class DropShape(private val p: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val round = size.minDimension / 2f
        val card = with(density) { 28.dp.toPx() }
        val r = card + (round - card) * (1f - p) * (1f - p)
        return Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
    }
}

/**
 * A switch whose thumb is a drop of liquid: it stretches into a pill while it travels and squashes as it lands.
 * Plain Material switch outside Fluid design.
 */
@Composable
fun LiquidSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    if (!LocalFluid.current) {
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier)
        return
    }
    val cs = MaterialTheme.colorScheme
    val pos = remember { Animatable(if (checked) 1f else 0f) }
    LaunchedEffect(checked) { pos.animateTo(if (checked) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 520f)) }
    Canvas(
        modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .size(52.dp, 32.dp),
    ) {
        val p = pos.value
        val track = lerp(cs.surfaceContainerHighest, cs.primary, p.coerceIn(0f, 1f))
        drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2f))
        if (p < 0.5f) {
            drawRoundRect(
                cs.outline,
                cornerRadius = CornerRadius(size.height / 2f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
                alpha = 1f - p * 2f,
            )
        }
        // Mid-travel the drop stretches (up to 1.7× wide) and thins; the spring's overshoot squashes it on landing.
        val travel = 1f - abs(p.coerceIn(0f, 1f) * 2f - 1f)
        val over = abs(p - p.coerceIn(0f, 1f)) * 6f
        val base = size.height * (0.5f + 0.25f * p.coerceIn(0f, 1f))
        val w = base * (1f + 0.7f * travel - 0.12f * over)
        val h = base * (1f - 0.18f * travel + 0.12f * over)
        val inset = (size.height - size.height * 0.75f) / 2f
        val cx = inset + size.height * 0.375f + (size.width - 2f * inset - size.height * 0.75f) * p
        val thumb = if (p > 0.5f) cs.onPrimary else cs.outline
        drawRoundRect(
            thumb,
            topLeft = Offset(cx - w / 2f, size.height / 2f - h / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(h / 2f),
        )
    }
}

/**
 * Rows of a screen pour in one after another when it opens, then never animate again (rows that scroll into
 * view later just appear). Provide one [PourIn] per screen.
 */
class PourIn {
    internal val opened = android.os.SystemClock.uptimeMillis()
    internal var next = 0
}

val LocalPourIn = compositionLocalOf<PourIn?> { null }

@Composable
fun Modifier.pourIn(): Modifier {
    val pour = LocalPourIn.current ?: return this
    if (!LocalFluid.current) return this
    val index = remember { if (android.os.SystemClock.uptimeMillis() - pour.opened < 500) pour.next++ else -1 }
    if (index < 0) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(index * 28L)
        progress.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 300f))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 28.dp.toPx()
        val s = 0.94f + 0.06f * p
        scaleX = s
        scaleY = s
    }
}
