package app.kite.launcher.ui.drawer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import app.kite.launcher.ui.mascot.gooNeck
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The drawer's top edge while it's being pulled: a tongue of liquid. The middle leads on a rounded crest, the
 * flanks curve down into the lagging sides (concave, then convex: the S-curve that reads as liquid rather
 * than a stiff arch), and a bead runs ahead of the crest on a gooey neck, melting back in as the drawer lands.
 *
 * It is filled, never used as a clip: clipping to a path that changes every frame makes the GPU rebuild
 * full-screen masks and stutter. All the Paths are reused, so a frame allocates nothing.
 */
internal class LiquidEdge {
    private val body = Path()
    private val bead = Path()
    private val neck = Path()
    private val joined = Path()
    private val out = Path()

    /**
     * The edge down to [h], a whole pixel just below the sagging sides; the caller fills everything under it with a
     * plain rectangle. Only the strip that's actually curved is a path: the GPU can't fill a shape like this
     * directly, so it's painted on the CPU and uploaded each frame, and as a full-height path that was a 1440 x 3120
     * upload per frame of every drawer swipe.
     * [p] drawer progress, [sag] how far the sides lag behind the middle (px), [depth] the largest sag.
     */
    fun edge(w: Float, h: Float, p: Float, sag: Float, depth: Float): Path {
        val cx = w / 2f
        // Profile: the sides sit at [sag], the crest at 0, joined by a bell curve.
        body.rewind()
        body.moveTo(0f, h)
        body.lineTo(0f, sag)
        val steps = 28
        val sigma = 0.24f
        for (i in 1..steps) {
            val u = i / steps.toFloat() // 0..1 across the width
            val x = u * w
            val d = (u - 0.5f) / sigma
            val y = sag * (1f - exp(-d * d))
            val pu = (i - 0.5f) / steps
            val pd = (pu - 0.5f) / sigma
            val px = pu * w
            val py = sag * (1f - exp(-pd * pd))
            body.quadraticTo(px, py, x, y)
        }
        body.lineTo(w, sag)
        body.lineTo(w, h)
        body.close()

        // The bead: biggest and furthest ahead mid-swipe, gone at either end.
        val s = sin(PI.toFloat() * p).coerceAtLeast(0f)
        val rb = depth * 0.2f * s
        if (rb < 2f) return body
        val gap = depth * 0.34f * s * s
        val beadY = -gap - rb * 0.2f
        bead.rewind()
        bead.addOval(Rect(Offset(cx, beadY), rb))
        // A notional circle sitting in the crest, for the neck to grow out of. A fat neck reads as goo; a thin one
        // read as a lollipop stick.
        val rc = rb * 2.2f
        val hasNeck = gooNeck(neck, cx, beadY, rb, cx, rc * 0.75f, rc, v = (0.62f - gap / (depth * 2f)).coerceIn(0.38f, 0.62f), handle = 2.8f)
        joined.op(body, bead, PathOperation.Union)
        if (!hasNeck) return joined
        out.op(joined, neck, PathOperation.Union)
        return out
    }
}
