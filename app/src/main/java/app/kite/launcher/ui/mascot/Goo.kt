package app.kite.launcher.ui.mascot

import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * The classic two-circle metaball bridge (tangent points + cubic handles), the same gooey neck the charging drop
 * uses, written into [out] (reset first) so callers can reuse one Path per frame. [v] is how thick the neck is
 * (0.5 = fat, near 0 = about to snap). Returns false when no neck can form.
 */
fun gooNeck(
    out: Path,
    c1x: Float, c1y: Float, r1: Float,
    c2x: Float, c2y: Float, r2: Float,
    v: Float,
    handle: Float = 2.4f,
): Boolean {
    out.reset()
    val d = hypot(c2x - c1x, c2y - c1y)
    if (r1 <= 0f || r2 <= 0f || v <= 0f || d <= abs(r1 - r2) + 0.5f) return false
    var u1 = 0f
    var u2 = 0f
    if (d < r1 + r2) {
        u1 = acos(((r1 * r1 + d * d - r2 * r2) / (2 * r1 * d)).coerceIn(-1f, 1f))
        u2 = acos(((r2 * r2 + d * d - r1 * r1) / (2 * r2 * d)).coerceIn(-1f, 1f))
    }
    val between = atan2(c2y - c1y, c2x - c1x)
    val spread = acos(((r1 - r2) / d).coerceIn(-1f, 1f))
    val pi = PI.toFloat()
    val a1 = between + u1 + (spread - u1) * v
    val a2 = between - u1 - (spread - u1) * v
    val a3 = between + pi - u2 - (pi - u2 - spread) * v
    val a4 = between - pi + u2 + (pi - u2 - spread) * v
    val p1x = c1x + r1 * cos(a1)
    val p1y = c1y + r1 * sin(a1)
    val p2x = c1x + r1 * cos(a2)
    val p2y = c1y + r1 * sin(a2)
    val p3x = c2x + r2 * cos(a3)
    val p3y = c2y + r2 * sin(a3)
    val p4x = c2x + r2 * cos(a4)
    val p4y = c2y + r2 * sin(a4)
    val total = r1 + r2
    val d2 = min(v * handle, hypot(p1x - p3x, p1y - p3y) / total) * min(1f, d * 2 / total)
    val h1x = p1x + r1 * d2 * cos(a1 - pi / 2)
    val h1y = p1y + r1 * d2 * sin(a1 - pi / 2)
    val h2x = p2x + r1 * d2 * cos(a2 + pi / 2)
    val h2y = p2y + r1 * d2 * sin(a2 + pi / 2)
    val h3x = p3x + r2 * d2 * cos(a3 + pi / 2)
    val h3y = p3y + r2 * d2 * sin(a3 + pi / 2)
    val h4x = p4x + r2 * d2 * cos(a4 - pi / 2)
    val h4y = p4y + r2 * d2 * sin(a4 - pi / 2)
    out.moveTo(p1x, p1y)
    out.cubicTo(h1x, h1y, h3x, h3y, p3x, p3y)
    out.lineTo(p4x, p4y)
    out.cubicTo(h4x, h4y, h2x, h2y, p2x, p2y)
    out.close()
    return true
}
