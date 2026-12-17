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
    /** With more than one row, what doesn't fit on the first carries on below it. */
    rows: Int = 1,
    rowSpacing: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val lines = arrayListOf(ArrayList<Placeable>(measurables.size))
        var used = 0
        var widest = 0
        for ((i, m) in measurables.withIndex()) {
            val wants = m.maxIntrinsicWidth(loose.maxHeight)
            var start = if (lines.last().isEmpty()) 0 else used + gap
            if (wants > maxW - start && lines.size < rows && start > 0) {
                lines += ArrayList<Placeable>()
                start = 0
            }
            val room = maxW - start
            if (room <= 0) break
            if (wants > room && !(i == 0 && squeezeFirst)) break
            val p = m.measure(loose.copy(maxWidth = room))
            lines.last() += p
            used = start + p.width
            widest = maxOf(widest, used)
        }
        val heights = lines.map { line -> line.maxOfOrNull { it.height } ?: 0 }
        val between = rowSpacing.roundToPx()
        val height = (heights.sum() + between * (lines.count { it.isNotEmpty() } - 1).coerceAtLeast(0)).coerceIn(constraints.minHeight, constraints.maxHeight)
        val width = widest.coerceIn(constraints.minWidth, maxW)
        layout(width, height) {
            var y = 0
            lines.forEachIndexed { n, line ->
                val h = if (lines.size == 1) height else heights[n]
                var x = 0
                line.forEach { p ->
                    p.placeRelative(x, y + verticalAlignment.align(p.height, h))
                    x += p.width + gap
                }
                y += h + between
            }
        }
    }
}
