package app.kite.launcher.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A row for widgets that shrink: children go in left to right and the first one that wouldn't fit whole
 * is left out, with everything after it — so a narrow widget drops its extras instead of cutting a word
 * in half. With [squeezeFirst] the first child may take less than it wants (its text ellipsizes) rather
 * than disappear.
 */
@Composable
fun FitRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    squeezeFirst: Boolean = true,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placed = ArrayList<Placeable>(measurables.size)
        var used = 0
        for ((i, m) in measurables.withIndex()) {
            val start = if (placed.isEmpty()) 0 else used + gap
            val room = maxW - start
            if (room <= 0) break
            val wants = m.maxIntrinsicWidth(loose.maxHeight)
            if (wants > room && !(i == 0 && squeezeFirst)) break
            val p = m.measure(loose.copy(maxWidth = room))
            placed += p
            used = start + p.width
        }
        val height = (placed.maxOfOrNull { it.height } ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
        val width = used.coerceIn(constraints.minWidth, maxW)
        layout(width, height) {
            var x = 0
            placed.forEach { p ->
                p.placeRelative(x, verticalAlignment.align(p.height, height))
                x += p.width + gap
            }
        }
    }
}
