package app.kite.launcher.ui.mascot.anime

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The two Fluid AI buddies: original chibi anime characters, drawn entirely with Canvas paths (no images), so they
 * stay crisp at any size and every part can move.
 *
 * Mika: chestnut twin tails tied with teal scrunchies, big amber eyes, white blouse with a teal sailor collar and a
 * rose bow, navy pleated skirt. Bright and curious.
 * Tetsu: spiky black hair, a crimson headband with long tails, sharp gold eyes, a sleeveless white training vest,
 * black belt and wrapped fists. Trains hard, grins harder.
 */
enum class Buddy(val label: String, val tagline: String) {
    Mika("Mika", "Bright, curious, always waving"),
    Tetsu("Tetsu", "Trains hard, grins harder"),
}

enum class Eyes { Open, Happy, Closed, Wink, Surprised, Determined, Sparkle, Dizzy, Sleepy }
enum class Mouth { Smile, Open, Grin, O, Cat, Wavy, Flat, Smirk }
enum class Mark { None, Exclaim, Question, Heart, Sweat, Anger, Zzz, Sparkles, Bolt }
enum class Hand { Open, Fist, Peace }

/** Which point of the figure sits at [ChibiPose.x], [ChibiPose.y]. */
enum class ChibiAnchor { Feet, Hands, Center, Head, Point }

/** Colours for one buddy. Cel shading: a base and a shadow tone per material, one warm ink for every line. */
internal class ChibiLook(
    val ink: Color,
    val skin: Color,
    val skinShade: Color,
    val hair: Color,
    val hairShade: Color,
    val hairLight: Color,
    val irisTop: Color,
    val irisMid: Color,
    val irisLow: Color,
    val top: Color,
    val topShade: Color,
    val accent: Color,
    val accent2: Color,
    val bottom: Color,
    val bottomShade: Color,
    val legwear: Color,
    val shoes: Color,
    val blush: Color,
) {
    val irisBrush: Brush = Brush.verticalGradient(0f to irisTop, 0.45f to irisMid, 1f to irisLow, startY = 0.18f, endY = 0.56f)

    companion object {
        val Mika = ChibiLook(
            ink = Color(0xFF3B2226), skin = Color(0xFFFFE8DC), skinShade = Color(0xFFF6C3B1),
            hair = Color(0xFF8B4A2B), hairShade = Color(0xFF5E2D1B), hairLight = Color(0xFFD08A5E),
            irisTop = Color(0xFF3A170C), irisMid = Color(0xFF9C4C1E), irisLow = Color(0xFFF2B263),
            top = Color(0xFFFFFFFF), topShade = Color(0xFFD7DDEB), accent = Color(0xFF22B3A3), accent2 = Color(0xFFE5486A),
            bottom = Color(0xFF2E3A5C), bottomShade = Color(0xFF1E2642), legwear = Color(0xFF27232F), shoes = Color(0xFF6B3A26),
            blush = Color(0xFFFF8FA0),
        )
        val Tetsu = ChibiLook(
            ink = Color(0xFF231A1E), skin = Color(0xFFF7D3B8), skinShade = Color(0xFFDC9C7C),
            hair = Color(0xFF22212E), hairShade = Color(0xFF111018), hairLight = Color(0xFF5E668E),
            irisTop = Color(0xFF3A2208), irisMid = Color(0xFFBB7A1C), irisLow = Color(0xFFF8CF5A),
            top = Color(0xFFF8F6F1), topShade = Color(0xFFD0CCC2), accent = Color(0xFFD8323C), accent2 = Color(0xFF9E1E2A),
            bottom = Color(0xFF35374B), bottomShade = Color(0xFF24253A), legwear = Color(0xFFF1EDE4), shoes = Color(0xFF1B1B21),
            blush = Color(0xFFFF9C8A),
        )

        fun of(b: Buddy) = if (b == Buddy.Mika) Mika else Tetsu
    }
}

/**
 * One frame of a buddy. Mutable on purpose: hosts keep one, set it every frame and hand it to [ChibiPainter],
 * allocating nothing. Everything below [unit] is in "head units": the head is a circle of radius 1 centred on the
 * origin, y grows downward, and the feet are about 3.1 below the head's centre.
 */
class ChibiPose {
    var buddy = Buddy.Mika

    // ---- placement (px) ----
    var x = 0f
    var y = 0f
    /** Pixels per head unit. */
    var unit = 20f
    var anchor = ChibiAnchor.Feet
    /** The anchor point in figure units when [anchor] is [ChibiAnchor.Point]. */
    var anchorX = 0f
    var anchorY = 0f
    /** Degrees, clockwise, around the anchor. */
    var rotation = 0f
    var scaleX = 1f
    var scaleY = 1f
    /** Raised this many units straight up in the figure's own frame (hops). */
    var lift = 0f

    // ---- skeleton (units, figure frame) ----
    val shoulderL = floatArrayOf(-0.4f, 1.18f)
    val shoulderR = floatArrayOf(0.4f, 1.18f)
    val elbowL = FloatArray(2)
    val elbowR = FloatArray(2)
    val handL = FloatArray(2)
    val handR = FloatArray(2)
    val hipL = floatArrayOf(-0.17f, 2.02f)
    val hipR = floatArrayOf(0.17f, 2.02f)
    val kneeL = FloatArray(2)
    val kneeR = FloatArray(2)
    val footL = FloatArray(2)
    val footR = FloatArray(2)
    var handShapeL = Hand.Open
    var handShapeR = Hand.Open
    /** Head tilt (radians, around the neck) and offset (units). */
    var headTilt = 0f
    var headDX = 0f
    var headDY = 0f
    /** Torso squash for breathing (1 = rest). */
    var breathe = 1f

    // ---- face ----
    /** -1..1: which way the face is turned (features slide that way, like a three-quarter view). */
    var turn = 0f
    /** Where the eyes look, -1..1 per axis. */
    var look = Offset.Zero
    var eyes = Eyes.Open
    /** 1 open, 0 shut (blinks). */
    var eyeOpen = 1f
    var mouth = Mouth.Smile
    var blush = 0.35f
    var mark = Mark.None
    /** Seconds since [mark] appeared (drives its pop and drift). */
    var markT = 0f

    // ---- secondary motion, written by [ChibiLife] (rest shape otherwise) ----
    /** Five nodes (x, y) per chain: Mika's twin tails, or Tetsu's headband tails. */
    val tailL = FloatArray(10)
    val tailR = FloatArray(10)
    /** Mika's ahoge (the springy strand on top) / Tetsu's front spikes: sway in radians. */
    var ahoge = 0f
    /** Skirt / belt tails sway, -1..1. */
    var hemSway = 0f

    /** Seconds; sparkles and marks animate with it. */
    var time = 0f
    /** Lens-flash or charge glow around the figure, 0..1. */
    var glow = 0f

    init {
        ChibiRig.stand(this)
        ChibiRig.restChains(this)
    }

    /** Copies the shoulder/hip spacing for [buddy] (Tetsu is broader). Call after changing [buddy]. */
    fun frame() {
        val sw = if (buddy == Buddy.Tetsu) 0.6f else 0.4f
        val hw = if (buddy == Buddy.Tetsu) 0.22f else 0.17f
        shoulderL[0] = -sw; shoulderR[0] = sw
        shoulderL[1] = 1.18f; shoulderR[1] = 1.18f
        hipL[0] = -hw; hipR[0] = hw
        hipL[1] = 2.02f; hipR[1] = 2.02f
    }
}

/** Pose helpers: set limbs from angles, reach for a point, rest the chains. */
object ChibiRig {
    const val UPPER_ARM = 0.46f
    const val FOREARM = 0.42f
    const val THIGH = 0.55f
    const val SHIN = 0.52f

    /**
     * Sets an arm from angles. [raise]: 0 = hanging down, π/2 = straight out to the side, π = straight up.
     * [bend] turns the forearm further the same way (positive folds it up and in).
     */
    fun arm(p: ChibiPose, left: Boolean, raise: Float, bend: Float, reach: Float = 1f) {
        val side = if (left) -1f else 1f
        val s = if (left) p.shoulderL else p.shoulderR
        val e = if (left) p.elbowL else p.elbowR
        val h = if (left) p.handL else p.handR
        val k = if (p.buddy == Buddy.Tetsu) 1.08f else 1f
        e[0] = s[0] + side * sin(raise) * UPPER_ARM * k * reach
        e[1] = s[1] + cos(raise) * UPPER_ARM * k * reach
        h[0] = e[0] + side * sin(raise + bend) * FOREARM * k * reach
        h[1] = e[1] + cos(raise + bend) * FOREARM * k * reach
    }

    /** Stretches an arm (rubber-hose style) so its hand lands on ([hx], [hy]), bowing out around the head. */
    fun reach(p: ChibiPose, left: Boolean, hx: Float, hy: Float) {
        val side = if (left) -1f else 1f
        val s = if (left) p.shoulderL else p.shoulderR
        val e = if (left) p.elbowL else p.elbowR
        val h = if (left) p.handL else p.handR
        h[0] = hx; h[1] = hy
        val mx = (s[0] + hx) / 2f
        val my = (s[1] + hy) / 2f
        // Where the curve passes the head, keep it outside the hair (radius ~1.1 plus the arm's own width).
        val clear = if (my < 1.0f && my > -1.4f) 1.18f * sqrt((1f - ((my + 0.05f) / 1.25f).let { it * it }).coerceAtLeast(0.12f)) + 0.1f else 0f
        e[0] = side * max(abs(mx), clear)
        e[1] = my
    }

    fun leg(p: ChibiPose, left: Boolean, spread: Float, bend: Float, fold: Float = 1f, shin: Float = 1f) {
        val side = if (left) -1f else 1f
        val hip = if (left) p.hipL else p.hipR
        val kn = if (left) p.kneeL else p.kneeR
        val ft = if (left) p.footL else p.footR
        kn[0] = hip[0] + side * sin(spread) * THIGH * fold
        kn[1] = hip[1] + cos(spread) * THIGH * fold
        ft[0] = kn[0] + side * sin(spread + bend) * SHIN * shin
        ft[1] = kn[1] + cos(spread + bend) * SHIN * shin
    }

    /** A relaxed standing pose. */
    fun stand(p: ChibiPose) {
        p.frame()
        arm(p, true, 0.22f, 0.12f)
        arm(p, false, 0.22f, 0.12f)
        leg(p, true, 0.05f, -0.03f)
        leg(p, false, 0.05f, -0.03f)
        p.handShapeL = Hand.Open
        p.handShapeR = Hand.Open
        p.headTilt = 0f
        p.headDX = 0f
        p.headDY = 0f
    }

    /** Hair / ribbon chains in their resting shape (used until [ChibiLife] runs them). */
    fun restChains(p: ChibiPose) {
        for (left in listOf(true, false)) {
            val c = if (left) p.tailL else p.tailR
            val side = if (left) -1f else 1f
            val (rx, ry) = chainRoot(p, left)
            c[0] = rx; c[1] = ry
            val dirs = if (p.buddy == Buddy.Mika) MikaTail else TetsuTail
            val seg = if (p.buddy == Buddy.Mika) MIKA_SEG else TETSU_SEG
            for (i in 1..4) {
                c[i * 2] = c[i * 2 - 2] + side * dirs[(i - 1) * 2] * seg
                c[i * 2 + 1] = c[i * 2 - 1] + dirs[(i - 1) * 2 + 1] * seg
            }
        }
    }

    internal const val MIKA_SEG = 0.5f
    internal const val TETSU_SEG = 0.3f
    /** Rest direction of each tail segment (x outward, y down), normalised enough. */
    internal val MikaTail = floatArrayOf(0.75f, 0.66f, 0.35f, 0.94f, 0.08f, 1f, -0.12f, 0.99f)
    internal val TetsuTail = floatArrayOf(0.85f, 0.5f, 0.8f, 0.6f, 0.7f, 0.7f, 0.6f, 0.8f)

    /** Where a chain starts, following the head's tilt and offset. */
    internal fun chainRoot(p: ChibiPose, left: Boolean): Pair<Float, Float> {
        val side = if (left) -1f else 1f
        val lx: Float
        val ly: Float
        if (p.buddy == Buddy.Mika) {
            lx = side * 1.0f; ly = -0.5f
        } else {
            // Both headband tails come off the knot on the right side of the head.
            lx = 1.02f; ly = -0.12f + (if (left) 0.06f else -0.02f)
        }
        return headPoint(p, lx, ly)
    }

    /** A point given in head space, in figure space (after tilt around the neck and the head offset). */
    internal fun headPoint(p: ChibiPose, hx: Float, hy: Float): Pair<Float, Float> {
        val c = cos(p.headTilt)
        val s = sin(p.headTilt)
        val dx = hx
        val dy = hy - NECK_Y
        return Pair(dx * c - dy * s + p.headDX, dx * s + dy * c + NECK_Y + p.headDY)
    }

    internal const val NECK_Y = 0.95f
}

/**
 * Draws a [ChibiPose]. Owns every Path and Stroke it uses and reuses them, so a frame allocates nothing. Draws in head
 * units under one transform, so the same numbers work at 18 dp and at 200 dp.
 */
class ChibiPainter {
    private val a = Path()
    private val b = Path()
    private val c = Path()
    private val head = Path()
    private val tube = Path()
    private val pts = FloatArray(64)

    private val ol = 0.055f
    private val inkStroke = Stroke(ol * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val line = Stroke(0.05f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val lineThin = Stroke(0.03f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val lineBold = Stroke(0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val lashStroke = Stroke(0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val glowStroke = Stroke(0.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val hairLine = Stroke(0.04f, cap = StrokeCap.Round)
    private val ringStroke = Stroke(0.08f, cap = StrokeCap.Round)

    /** Where the anchor sits in figure units. */
    private fun anchorOf(p: ChibiPose, out: FloatArray) {
        when (p.anchor) {
            ChibiAnchor.Feet -> {
                out[0] = (p.footL[0] + p.footR[0]) / 2f
                out[1] = max(p.footL[1], p.footR[1]) + 0.1f
            }
            ChibiAnchor.Hands -> {
                out[0] = (p.handL[0] + p.handR[0]) / 2f
                out[1] = min(p.handL[1], p.handR[1])
            }
            ChibiAnchor.Center -> { out[0] = 0f; out[1] = 1.0f }
            ChibiAnchor.Head -> { out[0] = 0f; out[1] = 0f }
            ChibiAnchor.Point -> { out[0] = p.anchorX; out[1] = p.anchorY }
        }
    }

    private val anchorTmp = FloatArray(2)

    /** Maps a figure-space point to canvas pixels (for hit boxes and effects). */
    fun toCanvas(p: ChibiPose, fx: Float, fy: Float): Offset {
        anchorOf(p, anchorTmp)
        val lx = (fx - anchorTmp[0]) * p.unit * p.scaleX
        val ly = (fy - anchorTmp[1] - p.lift) * p.unit * p.scaleY
        val r = p.rotation * PI.toFloat() / 180f
        return Offset(p.x + lx * cos(r) - ly * sin(r), p.y + lx * sin(r) + ly * cos(r))
    }

    fun draw(scope: DrawScope, p: ChibiPose, alpha: Float = 1f) = with(scope) {
        if (alpha <= 0.01f || p.unit <= 0.5f) return@with
        val look = ChibiLook.of(p.buddy)
        anchorOf(p, anchorTmp)
        val ax = anchorTmp[0]
        val ay = anchorTmp[1] + p.lift
        withTransform({
            translate(p.x, p.y)
            rotate(p.rotation, Offset.Zero)
            scale(p.unit * p.scaleX, p.unit * p.scaleY, Offset.Zero)
            translate(-ax, -ay)
        }) {
            if (p.glow > 0.01f) drawGlow(p, look, alpha)
            drawBackChains(p, look, alpha)
            drawBackHair(p, look, alpha)
            drawLegs(p, look, alpha)
            drawTorso(p, look, alpha)
            val lFront = p.handL[1] < p.shoulderL[1] - 0.35f
            val rFront = p.handR[1] < p.shoulderR[1] - 0.35f
            if (!lFront) drawArm(p, look, true, alpha)
            if (!rFront) drawArm(p, look, false, alpha)
            drawHead(p, look, alpha)
            if (lFront) drawArm(p, look, true, alpha)
            if (rFront) drawArm(p, look, false, alpha)
            drawMark(p, look, alpha)
        }
    }

    // ---- glow -------------------------------------------------------------------------------------

    private fun DrawScope.drawGlow(p: ChibiPose, look: ChibiLook, alpha: Float) {
        val pulse = 0.75f + 0.25f * sin(p.time * 3f)
        drawCircle(
            Brush.radialGradient(listOf(look.accent.copy(alpha = 0.45f * p.glow * pulse), Color.Transparent), Offset(0f, 1.1f), 2.6f),
            radius = 2.6f, center = Offset(0f, 1.1f), alpha = alpha,
        )
    }

    // ---- tubes (limbs, tails) ---------------------------------------------------------------------

    /**
     * A tapered tube along the quadratic curve through ([sx], [sy]) → ([ex], [ey]) at its middle → ([hx], [hy]),
     * width [w0] at the start and [w1] at the end (with an optional bulge near the start). Written into [tube].
     */
    private fun buildTube(sx: Float, sy: Float, ex: Float, ey: Float, hx: Float, hy: Float, w0: Float, w1: Float, bulge: Float = 0f, from: Float = 0f, to: Float = 1f) {
        val n = 12
        val cx = 2f * ex - (sx + hx) / 2f
        val cy = 2f * ey - (sy + hy) / 2f
        for (i in 0..n) {
            val t = from + (to - from) * i / n
            val u = 1f - t
            val px = u * u * sx + 2f * u * t * cx + t * t * hx
            val py = u * u * sy + 2f * u * t * cy + t * t * hy
            // Tangent
            var tx = 2f * u * (cx - sx) + 2f * t * (hx - cx)
            var ty = 2f * u * (cy - sy) + 2f * t * (hy - cy)
            val len = hypot(tx, ty).coerceAtLeast(1e-4f)
            tx /= len; ty /= len
            val w = (w0 + (w1 - w0) * t + bulge * sin((t / 0.6f).coerceAtMost(1f) * PI.toFloat())) / 2f
            pts[i * 4] = px - ty * w
            pts[i * 4 + 1] = py + tx * w
            pts[i * 4 + 2] = px + ty * w
            pts[i * 4 + 3] = py - tx * w
        }
        tube.reset()
        tube.moveTo(pts[0], pts[1])
        for (i in 1..n) tube.lineTo(pts[i * 4], pts[i * 4 + 1])
        // Round end cap
        val endMx = (pts[n * 4] + pts[n * 4 + 2]) / 2f
        val endMy = (pts[n * 4 + 1] + pts[n * 4 + 3]) / 2f
        tube.quadraticTo(
            endMx + (pts[n * 4] - pts[(n - 1) * 4]) * 1.4f + (endMx - pts[n * 4]) * 0f,
            endMy + (pts[n * 4 + 1] - pts[(n - 1) * 4 + 1]) * 1.4f,
            pts[n * 4 + 2], pts[n * 4 + 3],
        )
        for (i in n - 1 downTo 0) tube.lineTo(pts[i * 4 + 2], pts[i * 4 + 3])
        val stMx = (pts[0] + pts[2]) / 2f
        val stMy = (pts[1] + pts[3]) / 2f
        tube.quadraticTo(stMx - (pts[4] - pts[0]) * 1.4f, stMy - (pts[5] - pts[1]) * 1.4f, pts[0], pts[1])
        tube.close()
    }

    private fun DrawScope.fillInk(path: Path, fill: Color, look: ChibiLook, alpha: Float) {
        drawPath(path, look.ink, alpha = alpha, style = inkStroke)
        drawPath(path, fill, alpha = alpha)
    }

    // ---- chains: twin tails / headband tails ------------------------------------------------------

    private fun chainPath(c: FloatArray, widths: FloatArray) {
        for (i in 0..4) {
            val px = c[i * 2]
            val py = c[i * 2 + 1]
            val j0 = max(0, i - 1)
            val j1 = min(4, i + 1)
            var tx = c[j1 * 2] - c[j0 * 2]
            var ty = c[j1 * 2 + 1] - c[j0 * 2 + 1]
            val len = hypot(tx, ty).coerceAtLeast(1e-4f)
            tx /= len; ty /= len
            val w = widths[i] / 2f
            pts[i * 4] = px - ty * w
            pts[i * 4 + 1] = py + tx * w
            pts[i * 4 + 2] = px + ty * w
            pts[i * 4 + 3] = py - tx * w
        }
        a.reset()
        a.moveTo(pts[0], pts[1])
        for (i in 1..4) {
            val mx = (pts[(i - 1) * 4] + pts[i * 4]) / 2f
            val my = (pts[(i - 1) * 4 + 1] + pts[i * 4 + 1]) / 2f
            a.quadraticTo(pts[(i - 1) * 4], pts[(i - 1) * 4 + 1], mx, my)
        }
        a.quadraticTo(pts[16], pts[17], c[8], c[9])
        a.quadraticTo(pts[18], pts[19], (pts[18] + pts[14]) / 2f, (pts[19] + pts[15]) / 2f)
        for (i in 3 downTo 0) {
            val mx = (pts[(i + 1) * 4 + 2] + pts[i * 4 + 2]) / 2f
            val my = (pts[(i + 1) * 4 + 3] + pts[i * 4 + 3]) / 2f
            a.quadraticTo(pts[(i + 1) * 4 + 2], pts[(i + 1) * 4 + 3], mx, my)
        }
        a.lineTo(pts[2], pts[3])
        a.close()
    }

    private val mikaTailW = floatArrayOf(0.3f, 0.46f, 0.4f, 0.26f, 0.04f)
    private val tetsuTailW = floatArrayOf(0.16f, 0.15f, 0.14f, 0.13f, 0.06f)

    private fun DrawScope.drawBackChains(p: ChibiPose, look: ChibiLook, alpha: Float) {
        if (p.buddy == Buddy.Mika) {
            for (c in arrayOf(p.tailL, p.tailR)) {
                chainPath(c, mikaTailW)
                fillInk(a, look.hair, look, alpha)
                // A shade along the underside and a light strand along the top: reads as a soft, round lock.
                b.reset()
                b.moveTo(c[2], c[3])
                b.quadraticTo(c[4], c[5], c[6], c[7])
                drawPath(b, look.hairShade, alpha = alpha * 0.55f, style = lineBold)
                b.reset()
                b.moveTo(c[0] * 0.98f + c[2] * 0.02f, c[1])
                b.quadraticTo(c[2], c[3] - 0.05f, c[4], c[5])
                drawPath(b, look.hairLight, alpha = alpha * 0.7f, style = hairLine)
            }
        } else {
            // Headband tails: two flat ribbons flowing from the knot.
            for (c in arrayOf(p.tailR, p.tailL)) {
                chainPath(c, tetsuTailW)
                fillInk(a, look.accent, look, alpha)
                b.reset()
                b.moveTo(c[2], c[3])
                b.quadraticTo(c[4], c[5], c[6], c[7])
                drawPath(b, look.accent2, alpha = alpha * 0.6f, style = hairLine)
            }
        }
    }

    // ---- hair -------------------------------------------------------------------------------------

    private fun DrawScope.headSpace(p: ChibiPose, block: DrawScope.() -> Unit) {
        withTransform({
            translate(p.headDX, p.headDY)
            rotate(p.headTilt * 180f / PI.toFloat(), Offset(0f, ChibiRig.NECK_Y))
        }) { block() }
    }

    private fun DrawScope.drawBackHair(p: ChibiPose, look: ChibiLook, alpha: Float) = headSpace(p) {
        val tx = -p.turn * 0.06f
        a.reset()
        if (p.buddy == Buddy.Mika) {
            a.moveTo(-1.12f + tx, -0.02f)
            a.arcTo(androidx.compose.ui.geometry.Rect(-1.12f + tx, -1.17f, 1.12f + tx, 1.07f), 180f, 180f, false)
            a.lineTo(1.1f + tx, 0.7f)
            a.quadraticTo(1.08f + tx, 1.02f, 0.78f + tx, 1.0f)
            a.lineTo(-0.78f + tx, 1.0f)
            a.quadraticTo(-1.08f + tx, 1.02f, -1.1f + tx, 0.7f)
            a.close()
        } else {
            spikes(a, tx, 0f, back = true, sway = p.ahoge)
        }
        fillInk(a, look.hairShade, look, alpha)
        // Scrunchies sit on top of the back hair, at the tails' roots.
        if (p.buddy == Buddy.Mika) {
            for (left in booleanArrayOf(true, false)) {
                val sx = (if (left) -1.0f else 1.0f)
                drawCircle(look.ink, 0.17f, Offset(sx, -0.5f), alpha = alpha)
                drawCircle(look.accent, 0.13f, Offset(sx, -0.5f), alpha = alpha)
                drawCircle(Color.White, 0.04f, Offset(sx - 0.04f, -0.55f), alpha = alpha * 0.8f)
            }
        }
    }

    /** Tetsu's spiky silhouette (back layer) around the head; [sway] bends the tips. */
    private fun spikes(path: Path, tx: Float, ty: Float, back: Boolean, sway: Float) {
        val n = 9
        val lens = TetsuSpikes
        val cx = tx
        val cy = -0.12f + ty
        path.moveTo(cx - 1.0f, cy + 0.55f)
        for (i in 0 until n) {
            val f = i / (n - 1f)
            val ang = (200f - f * 220f) * PI.toFloat() / 180f // 200° (left, a bit down) over the top to -20°
            val nxt = (200f - (i + 0.5f) / (n - 1f) * 220f) * PI.toFloat() / 180f
            val r0 = 1.02f
            val r1 = 1.04f + lens[i] * (if (back) 1f else 0.6f)
            val tipA = ang - 0.12f + sway * 0.25f * (0.4f + f)
            val bx = cx + cos(ang) * r0
            val by = cy - sin(ang) * r0
            val tipx = cx + cos(tipA) * r1
            val tipy = cy - sin(tipA) * r1
            if (i == 0) path.lineTo(bx, by)
            path.quadraticTo((bx + tipx) / 2f - sin(tipA) * 0.08f, (by + tipy) / 2f - cos(tipA) * 0.08f, tipx, tipy)
            if (i < n - 1) {
                val vx = cx + cos(nxt) * (r0 + 0.04f)
                val vy = cy - sin(nxt) * (r0 + 0.04f)
                path.quadraticTo((tipx + vx) / 2f, (tipy + vy) / 2f + 0.04f, vx, vy)
            }
        }
        path.lineTo(cx + 1.0f, cy + 0.55f)
        path.close()
    }

    private val TetsuSpikes = floatArrayOf(0.32f, 0.5f, 0.62f, 0.72f, 0.78f, 0.7f, 0.62f, 0.5f, 0.36f)

    // ---- legs, torso, arms ------------------------------------------------------------------------

    private fun DrawScope.drawLegs(p: ChibiPose, look: ChibiLook, alpha: Float) {
        val tetsu = p.buddy == Buddy.Tetsu
        for (left in booleanArrayOf(true, false)) {
            val hip = if (left) p.hipL else p.hipR
            val kn = if (left) p.kneeL else p.kneeR
            val ft = if (left) p.footL else p.footR
            if (tetsu) {
                buildTube(hip[0], hip[1] - 0.06f, kn[0], kn[1], ft[0], ft[1], 0.34f, 0.27f)
                fillInk(tube, look.bottom, look, alpha)
                // A fold line at the knee
                drawLine(look.bottomShade, Offset(kn[0] - 0.08f, kn[1]), Offset(kn[0] + 0.06f, kn[1] + 0.03f), strokeWidth = 0.04f, alpha = alpha, cap = StrokeCap.Round)
            } else {
                buildTube(hip[0], hip[1] - 0.1f, kn[0], kn[1], ft[0], ft[1], 0.2f, 0.15f)
                fillInk(tube, look.skin, look, alpha)
                // Knee socks over the shin.
                buildTube(hip[0], hip[1] - 0.1f, kn[0], kn[1], ft[0], ft[1], 0.2f, 0.15f, from = 0.56f, to = 1f)
                drawPath(tube, look.legwear, alpha = alpha)
                drawLine(look.top, Offset(pts[0], pts[1]), Offset(pts[2], pts[3]), strokeWidth = 0.035f, alpha = alpha * 0.55f)
            }
            // Shoe: a rounded wedge pointing outward a little.
            val side = if (left) -1f else 1f
            val sx = ft[0] + side * 0.04f
            val sy = ft[1] + 0.04f
            a.reset()
            a.addOval(androidx.compose.ui.geometry.Rect(sx - 0.17f, sy - 0.1f, sx + 0.17f, sy + 0.1f))
            fillInk(a, look.shoes, look, alpha)
            drawCircle(Color.White, 0.035f, Offset(sx - side * 0.06f, sy - 0.04f), alpha = alpha * 0.45f)
        }
    }

    private fun DrawScope.drawTorso(p: ChibiPose, look: ChibiLook, alpha: Float) {
        val br = p.breathe
        if (p.buddy == Buddy.Mika) {
            // Pleated skirt (behind the blouse hem).
            val sw = p.hemSway * 0.07f
            a.reset()
            a.moveTo(-0.34f, 1.74f)
            a.lineTo(0.34f, 1.74f)
            a.lineTo(0.62f + sw, 2.28f)
            a.quadraticTo(0.47f + sw, 2.33f, 0.31f + sw, 2.28f)
            a.quadraticTo(0.16f + sw, 2.33f, 0f + sw, 2.28f)
            a.quadraticTo(-0.16f + sw, 2.33f, -0.31f + sw, 2.28f)
            a.quadraticTo(-0.47f + sw, 2.33f, -0.62f + sw, 2.28f)
            a.close()
            fillInk(a, look.bottom, look, alpha)
            for (k in -2..2) {
                if (k == 0) continue
                val x0 = k * 0.13f
                drawLine(look.bottomShade, Offset(x0, 1.8f), Offset(x0 * 1.85f + sw, 2.27f), strokeWidth = 0.045f, alpha = alpha)
            }
            // Blouse
            a.reset()
            a.moveTo(-0.3f, 1.06f)
            a.quadraticTo(-0.44f, 1.1f, -0.42f, 1.3f)
            a.lineTo(-0.36f, 1.82f * br + (1 - br) * 1.06f)
            a.quadraticTo(0f, 1.88f, 0.36f, 1.82f * br + (1 - br) * 1.06f)
            a.lineTo(0.42f, 1.3f)
            a.quadraticTo(0.44f, 1.1f, 0.3f, 1.06f)
            a.close()
            fillInk(a, look.top, look, alpha)
            clipPath(a) { drawRect(look.topShade, Offset(0.16f, 1.0f), Size(0.4f, 0.95f), alpha = alpha * 0.8f) }
            // Sailor collar: a teal V with a white stripe.
            b.reset()
            b.moveTo(-0.32f, 1.07f)
            b.lineTo(0f, 1.42f)
            b.lineTo(0.32f, 1.07f)
            b.lineTo(0.2f, 1.06f)
            b.lineTo(0f, 1.27f)
            b.lineTo(-0.2f, 1.06f)
            b.close()
            fillInk(b, look.accent, look, alpha)
            drawLine(Color.White, Offset(-0.26f, 1.1f), Offset(0f, 1.36f), strokeWidth = 0.025f, alpha = alpha * 0.9f)
            drawLine(Color.White, Offset(0.26f, 1.1f), Offset(0f, 1.36f), strokeWidth = 0.025f, alpha = alpha * 0.9f)
            // Rose bow
            val bowY = 1.36f
            for (sd in floatArrayOf(-1f, 1f)) {
                c.reset()
                c.moveTo(0f, bowY)
                c.quadraticTo(sd * 0.12f, bowY - 0.16f, sd * 0.2f, bowY - 0.05f)
                c.quadraticTo(sd * 0.21f, bowY + 0.08f, 0f, bowY)
                c.close()
                fillInk(c, look.accent2, look, alpha)
                c.reset()
                c.moveTo(sd * 0.02f, bowY + 0.02f)
                c.lineTo(sd * 0.1f + p.hemSway * 0.03f, bowY + 0.24f)
                c.lineTo(sd * 0.03f + p.hemSway * 0.03f, bowY + 0.2f)
                c.close()
                fillInk(c, look.accent2, look, alpha)
            }
            drawCircle(look.ink, 0.07f, Offset(0f, bowY), alpha = alpha)
            drawCircle(look.accent2, 0.045f, Offset(0f, bowY), alpha = alpha)
        } else {
            // Training vest: broad shoulders tapering to the belt, open at the chest.
            a.reset()
            a.moveTo(-0.38f, 1.02f)
            a.quadraticTo(-0.7f, 1.04f, -0.66f, 1.3f)
            a.quadraticTo(-0.52f, 1.6f, -0.44f, 1.98f * br + (1 - br) * 1.02f)
            a.lineTo(0.44f, 1.98f * br + (1 - br) * 1.02f)
            a.quadraticTo(0.52f, 1.6f, 0.66f, 1.3f)
            a.quadraticTo(0.7f, 1.04f, 0.38f, 1.02f)
            a.close()
            fillInk(a, look.top, look, alpha)
            clipPath(a) { drawRect(look.topShade, Offset(0.26f, 0.95f), Size(0.5f, 1.1f), alpha = alpha * 0.85f) }
            // Chest showing through the V, with pecs and abs.
            b.reset()
            b.moveTo(-0.3f, 1.03f)
            b.lineTo(0f, 1.72f)
            b.lineTo(0.3f, 1.03f)
            b.close()
            fillInk(b, look.skin, look, alpha)
            clipPath(b) {
                drawRect(look.skinShade, Offset(0.08f, 1.0f), Size(0.3f, 0.8f), alpha = alpha * 0.5f)
                c.reset()
                c.moveTo(-0.24f, 1.28f)
                c.quadraticTo(-0.12f, 1.38f, -0.01f, 1.3f)
                c.moveTo(0.24f, 1.28f)
                c.quadraticTo(0.12f, 1.38f, 0.01f, 1.3f)
                c.moveTo(0f, 1.32f)
                c.lineTo(0f, 1.62f)
                c.moveTo(-0.07f, 1.46f)
                c.lineTo(-0.02f, 1.47f)
                c.moveTo(0.07f, 1.46f)
                c.lineTo(0.02f, 1.47f)
                drawPath(c, look.ink, alpha = alpha * 0.7f, style = lineThin)
            }
            // Lapel edges
            drawLine(look.topShade, Offset(-0.3f, 1.05f), Offset(-0.02f, 1.7f), strokeWidth = 0.05f, alpha = alpha)
            // Belt with a knot and two tails.
            a.reset()
            a.moveTo(-0.47f, 1.93f)
            a.lineTo(0.47f, 1.93f)
            a.lineTo(0.46f, 2.07f)
            a.lineTo(-0.46f, 2.07f)
            a.close()
            fillInk(a, look.shoes, look, alpha)
            val sw = p.hemSway * 0.1f
            for (sd in floatArrayOf(-1f, 1f)) {
                c.reset()
                c.moveTo(sd * 0.04f, 2.04f)
                c.lineTo(sd * 0.16f + sw, 2.36f)
                c.lineTo(sd * 0.05f + sw, 2.37f)
                c.close()
                fillInk(c, look.shoes, look, alpha)
            }
            drawCircle(look.ink, 0.1f, Offset(0f, 2.0f), alpha = alpha)
            drawCircle(Color(0xFF34343E), 0.07f, Offset(0f, 2.0f), alpha = alpha)
        }
        // Neck, with the chin's shadow.
        a.reset()
        a.addRect(androidx.compose.ui.geometry.Rect(-0.13f, 0.82f, 0.13f, 1.12f))
        fillInk(a, p.buddy.let { look.skin }, look, alpha)
        drawRect(look.skinShade, Offset(-0.13f, 0.82f), Size(0.26f, 0.12f), alpha = alpha)
    }

    private fun DrawScope.drawArm(p: ChibiPose, look: ChibiLook, left: Boolean, alpha: Float) {
        val s = if (left) p.shoulderL else p.shoulderR
        val e = if (left) p.elbowL else p.elbowR
        val h = if (left) p.handL else p.handR
        val tetsu = p.buddy == Buddy.Tetsu
        if (tetsu) {
            buildTube(s[0], s[1] - 0.04f, e[0], e[1], h[0], h[1], 0.3f, 0.21f, bulge = 0.08f)
            fillInk(tube, look.skin, look, alpha)
            // Wrist wraps
            buildTube(s[0], s[1] - 0.04f, e[0], e[1], h[0], h[1], 0.3f, 0.23f, from = 0.8f, to = 1f)
            drawPath(tube, look.legwear, alpha = alpha)
            drawPath(tube, look.ink, alpha = alpha * 0.5f, style = lineThin)
        } else {
            buildTube(s[0], s[1], e[0], e[1], h[0], h[1], 0.16f, 0.12f)
            fillInk(tube, look.skin, look, alpha)
            // Puffed short sleeve.
            // Sleeves keep their length when the arm stretches.
            val armLen = hypot(e[0] - s[0], e[1] - s[1]) + hypot(h[0] - e[0], h[1] - e[1])
            buildTube(s[0], s[1] - 0.02f, e[0], e[1], h[0], h[1], 0.27f, 0.12f, from = 0f, to = (0.3f / armLen.coerceAtLeast(0.1f)).coerceIn(0.08f, 0.34f))
            fillInk(tube, look.top, look, alpha)
            drawPath(tube, look.accent, alpha = alpha * 0.9f, style = lineThin)
        }
        drawHand(p, look, left, h[0], h[1], e, alpha)
    }

    private fun DrawScope.drawHand(p: ChibiPose, look: ChibiLook, left: Boolean, hx: Float, hy: Float, e: FloatArray, alpha: Float) {
        val tetsu = p.buddy == Buddy.Tetsu
        val r = if (tetsu) 0.16f else 0.12f
        val shape = if (left) p.handShapeL else p.handShapeR
        // Direction the hand points (from the elbow).
        var dx = hx - e[0]
        var dy = hy - e[1]
        val l = hypot(dx, dy).coerceAtLeast(1e-3f)
        dx /= l; dy /= l
        if (shape == Hand.Peace) {
            for (k in floatArrayOf(-0.32f, 0.12f)) {
                val ca = cos(k)
                val sa = sin(k)
                val fx = dx * ca - dy * sa
                val fy = dx * sa + dy * ca
                buildTube(hx, hy, hx + fx * 0.16f, hy + fy * 0.16f, hx + fx * 0.32f, hy + fy * 0.32f, 0.1f, 0.08f)
                fillInk(tube, look.skin, look, alpha)
            }
        }
        val fill = if (tetsu) look.legwear else look.skin
        drawCircle(look.ink, r + ol, Offset(hx, hy), alpha = alpha)
        drawCircle(fill, r, Offset(hx, hy), alpha = alpha)
        if (shape == Hand.Fist || tetsu) {
            // Knuckle line
            drawLine(look.ink, Offset(hx - dy * r * 0.6f, hy + dx * r * 0.6f), Offset(hx + dy * r * 0.6f, hy - dx * r * 0.6f), strokeWidth = 0.025f, alpha = alpha * 0.6f)
        } else {
            // Thumb
            drawCircle(look.ink, r * 0.45f + ol * 0.7f, Offset(hx - dy * r * 0.8f * (if (left) -1 else 1), hy + dx * r * 0.8f * (if (left) -1 else 1)), alpha = alpha)
            drawCircle(fill, r * 0.45f, Offset(hx - dy * r * 0.8f * (if (left) -1 else 1), hy + dx * r * 0.8f * (if (left) -1 else 1)), alpha = alpha)
        }
    }

    // ---- head -------------------------------------------------------------------------------------

    private fun DrawScope.drawHead(p: ChibiPose, look: ChibiLook, alpha: Float) = headSpace(p) {
        val tetsu = p.buddy == Buddy.Tetsu
        val ft = p.turn * 0.2f // face features follow the turn
        // Ears (Tetsu's show; Mika's are under her hair).
        if (tetsu) {
            for (sd in floatArrayOf(-1f, 1f)) {
                val ex = sd * 0.97f - p.turn * 0.08f
                a.reset()
                a.addOval(androidx.compose.ui.geometry.Rect(ex - 0.13f, 0.08f, ex + 0.13f, 0.42f))
                fillInk(a, look.skin, look, alpha)
                drawCircle(look.skinShade, 0.06f, Offset(ex, 0.25f), alpha = alpha)
            }
        }
        // Face
        head.reset()
        head.moveTo(-1f, 0f)
        head.arcTo(androidx.compose.ui.geometry.Rect(-1f, -1f, 1f, 1f), 180f, 180f, false)
        head.cubicTo(1f, 0.52f, 0.52f + ft * 0.3f, 0.93f, ft * 0.25f, 0.99f)
        head.cubicTo(-0.52f + ft * 0.3f, 0.93f, -1f, 0.52f, -1f, 0f)
        head.close()
        fillInk(head, look.skin, look, alpha)
        // Hair shadow on the forehead: the bangs' shape, dropped a little, clipped to the face.
        clipPath(head) {
            a.reset()
            if (tetsu) frontSpikes(a, ft * 0.5f, 0.12f, p.ahoge) else bangs(a, ft * 0.5f, 0.1f)
            drawPath(a, look.skinShade, alpha = alpha)
            // Cheek shading on the far side of the turn.
            drawCircle(look.skinShade, 0.9f, Offset(-1.55f + ft * 1.2f, 0.45f), alpha = alpha * 0.35f)
        }
        // Blush
        if (p.blush > 0.02f) {
            for (sd in floatArrayOf(-1f, 1f)) {
                val bx = sd * 0.56f + ft
                drawOval(look.blush, Offset(bx - 0.18f, 0.5f), Size(0.36f, 0.16f), alpha = alpha * p.blush * 0.55f)
                if (p.blush > 0.45f) {
                    for (k in 0..2) {
                        val hx = bx - 0.1f + k * 0.08f
                        drawLine(look.blush, Offset(hx + 0.03f, 0.53f), Offset(hx - 0.02f, 0.63f), strokeWidth = 0.025f, alpha = alpha * (p.blush - 0.3f), cap = StrokeCap.Round)
                    }
                }
            }
        }
        drawEyes(p, look, ft, alpha)
        drawMouth(p, look, ft, alpha)
        // Nose: a tiny tick.
        drawLine(look.skinShade, Offset(0.04f + ft * 1.05f, 0.53f), Offset(0.0f + ft * 1.05f, 0.57f), strokeWidth = 0.04f, alpha = alpha, cap = StrokeCap.Round)
        // Front hair
        a.reset()
        if (tetsu) frontSpikes(a, ft * 0.5f, 0f, p.ahoge) else bangs(a, ft * 0.5f, 0f)
        fillInk(a, look.hair, look, alpha)
        if (tetsu) {
            // Headband over the hair; the front spikes poke out below it.
            b.reset()
            b.moveTo(-1.04f, -0.2f)
            b.quadraticTo(0f + ft * 0.4f, -0.44f, 1.04f, -0.2f)
            b.lineTo(1.03f, -0.02f)
            b.quadraticTo(0f + ft * 0.4f, -0.26f, -1.03f, -0.02f)
            b.close()
            fillInk(b, look.accent, look, alpha)
            drawLine(look.accent2, Offset(-0.9f, -0.06f), Offset(0.9f, -0.06f), strokeWidth = 0.03f, alpha = alpha * 0.5f)
            // The knot on the right.
            drawCircle(look.ink, 0.15f, Offset(1.02f, -0.12f), alpha = alpha)
            drawCircle(look.accent, 0.1f, Offset(1.02f, -0.12f), alpha = alpha)
        }
        // Glossy "angel ring": a few bright dashes across the crown.
        if (!tetsu) {
            for (k in 0..3) {
                val start = 205f + k * 33f
                drawArc(look.hairLight, start, 20f, false, Offset(-0.78f + ft * 0.5f, -0.86f), Size(1.56f, 1.2f), alpha = alpha * 0.9f, style = ringStroke)
            }
            drawAhoge(p, look, ft, alpha)
        } else {
            for (k in 0..2) {
                val sx = -0.55f + k * 0.45f + ft * 0.5f
                drawLine(look.hairLight, Offset(sx, -0.7f), Offset(sx + 0.12f, -0.95f), strokeWidth = 0.06f, alpha = alpha * 0.8f, cap = StrokeCap.Round)
            }
            // Band-aid on the cheek.
            val bx = 0.62f + ft
            withTransform({ rotate(-24f, Offset(bx, 0.6f)) }) {
                drawRoundRect(look.ink, Offset(bx - 0.17f, 0.54f), Size(0.34f, 0.13f), androidx.compose.ui.geometry.CornerRadius(0.06f), alpha = alpha)
                drawRoundRect(Color(0xFFF4D6B0), Offset(bx - 0.15f, 0.555f), Size(0.3f, 0.1f), androidx.compose.ui.geometry.CornerRadius(0.05f), alpha = alpha)
                drawRect(Color(0xFFE8BE92), Offset(bx - 0.05f, 0.555f), Size(0.1f, 0.1f), alpha = alpha)
            }
        }
    }

    /** Mika's bangs: a soft crown with pointed locks over the forehead and long side locks framing the face. */
    private fun bangs(path: Path, tx: Float, ty: Float) {
        path.moveTo(-1.13f + tx, 0.15f + ty)
        path.arcTo(androidx.compose.ui.geometry.Rect(-1.13f + tx, -1.15f + ty, 1.13f + tx, 1.11f + ty), 172f, 196f, false)
        // Right side lock, down past the cheek.
        path.quadraticTo(1.1f + tx, 0.6f + ty, 0.96f + tx, 1.0f + ty)
        path.quadraticTo(0.86f + tx, 0.55f + ty, 0.78f + tx, 0.22f + ty)
        // Bangs, right to left: lock tips and the dips between them.
        val tips = BangTips
        for (i in tips.indices step 4) {
            path.quadraticTo(tips[i] + tx, tips[i + 1] + ty, tips[i + 2] + tx, tips[i + 3] + ty)
        }
        path.quadraticTo(-0.86f + tx, 0.55f + ty, -0.96f + tx, 1.0f + ty)
        path.quadraticTo(-1.1f + tx, 0.6f + ty, -1.13f + tx, 0.15f + ty)
        path.close()
    }

    private val BangTips = floatArrayOf(
        0.72f, 0.0f, 0.66f, 0.16f,
        0.6f, -0.04f, 0.46f, -0.14f,
        0.4f, -0.06f, 0.3f, 0.02f,
        0.22f, -0.14f, 0.12f, -0.2f,
        0.06f, -0.06f, -0.02f, 0.06f,
        -0.06f, -0.1f, -0.18f, -0.18f,
        -0.28f, -0.08f, -0.36f, 0.02f,
        -0.44f, -0.1f, -0.52f, -0.12f,
        -0.62f, 0.0f, -0.68f, 0.16f,
        -0.74f, 0.04f, -0.78f, 0.22f,
    )

    /** Tetsu's front spikes falling over the headband. */
    private fun frontSpikes(path: Path, tx: Float, ty: Float, sway: Float) {
        path.moveTo(-1.05f + tx, -0.05f + ty)
        path.arcTo(androidx.compose.ui.geometry.Rect(-1.07f + tx, -1.17f + ty, 1.07f + tx, 0.97f + ty), 183f, 174f, false)
        val tips = FrontTips
        val sw = sway * 0.12f
        for (i in tips.indices step 4) {
            val tip = (i / 4) % 2 == 0
            path.quadraticTo(tips[i] + tx, tips[i + 1] + ty, tips[i + 2] + tx + (if (tip) sw else 0f), tips[i + 3] + ty)
        }
        path.close()
    }

    private val FrontTips = floatArrayOf(
        0.98f, 0.0f, 0.8f, 0.14f,
        0.74f, -0.12f, 0.6f, -0.2f,
        0.52f, -0.05f, 0.34f, 0.06f,
        0.32f, -0.15f, 0.16f, -0.26f,
        0.06f, -0.08f, -0.1f, 0.02f,
        -0.14f, -0.16f, -0.3f, -0.24f,
        -0.4f, -0.04f, -0.58f, 0.08f,
        -0.6f, -0.12f, -0.72f, -0.2f,
        -0.84f, -0.04f, -0.9f, 0.1f,
        -0.96f, -0.02f, -1.05f, -0.05f,
    )

    private fun DrawScope.drawAhoge(p: ChibiPose, look: ChibiLook, ft: Float, alpha: Float) {
        val bx = 0.08f + ft * 0.4f
        val by = -1.1f
        val s = p.ahoge
        val ex = bx + 0.18f + s * 0.25f
        val ey = by - 0.32f
        val hx = bx + 0.02f + s * 0.45f
        val hy = by - 0.52f + abs(s) * 0.08f
        buildTube(bx, by + 0.06f, ex, ey, hx, hy, 0.12f, 0.025f)
        fillInk(tube, look.hair, look, alpha)
    }

    // ---- eyes -------------------------------------------------------------------------------------

    private fun DrawScope.drawEyes(p: ChibiPose, look: ChibiLook, ft: Float, alpha: Float) {
        val tetsu = p.buddy == Buddy.Tetsu
        for (left in booleanArrayOf(true, false)) {
            val sd = if (left) -1f else 1f
            // The near eye (on the turned side) is a touch bigger.
            val ex = sd * (if (tetsu) 0.42f else 0.43f) + ft * 1.1f
            val near = 1f + sd * p.turn * 0.08f
            val kind = when (p.eyes) {
                Eyes.Wink -> if (left) Eyes.Open else Eyes.Happy
                else -> p.eyes
            }
            val open = if (kind == Eyes.Sleepy) min(p.eyeOpen, 0.45f) else p.eyeOpen
            when {
                kind == Eyes.Happy -> happyEye(look, ex, sd, alpha)
                kind == Eyes.Closed || open < 0.18f -> closedEye(look, ex, sd, alpha)
                kind == Eyes.Dizzy -> dizzyEye(look, ex, p.time * (if (left) 1f else -1f), alpha)
                else -> withTransform({ scale(near, open * near, Offset(ex, 0.46f)) }) {
                    if (tetsu) sharpEye(p, look, ex, sd, kind, alpha) else bigEye(p, look, ex, sd, kind, alpha)
                }
            }
            // Brows
            val by = if (tetsu) 0.14f else 0.05f
            val angry = tetsu || kind == Eyes.Determined
            val raise = if (kind == Eyes.Surprised) -0.1f else 0f
            drawLine(
                if (tetsu) look.hairShade else look.hairShade.copy(alpha = 0.85f),
                Offset(ex + sd * 0.2f, by - 0.03f + raise + (if (angry) -0.04f else 0f)),
                Offset(ex - sd * 0.14f, by + raise + (if (angry) 0.06f else -0.01f)),
                strokeWidth = if (tetsu) 0.09f else 0.045f,
                alpha = alpha,
                cap = StrokeCap.Round,
            )
        }
    }

    private fun DrawScope.bigEye(p: ChibiPose, look: ChibiLook, ex: Float, sd: Float, kind: Eyes, alpha: Float) {
        val surprised = kind == Eyes.Surprised
        // White of the eye
        a.reset()
        a.moveTo(ex - 0.18f, 0.24f)
        a.quadraticTo(ex, 0.15f, ex + 0.18f, 0.24f)
        a.quadraticTo(ex + 0.2f, 0.56f, ex, 0.6f)
        a.quadraticTo(ex - 0.2f, 0.56f, ex - 0.18f, 0.24f)
        a.close()
        drawPath(a, Color.White, alpha = alpha)
        val lx = p.look.x * 0.06f
        val ly = p.look.y * 0.05f
        clipPath(a) {
            val ir = if (surprised) 0.6f else 1f
            val cx = ex + lx
            val cy = 0.42f + ly
            drawOval(look.irisBrush, Offset(cx - 0.16f * ir, cy - 0.21f * ir), Size(0.32f * ir, 0.42f * ir), alpha = alpha)
            drawOval(look.irisTop, Offset(cx - 0.075f * ir, cy - 0.1f * ir), Size(0.15f * ir, 0.2f * ir), alpha = alpha * 0.85f)
            // Upper-lid shadow on the eye.
            drawRect(look.irisTop, Offset(ex - 0.25f, 0.12f), Size(0.5f, 0.14f), alpha = alpha * 0.25f)
            // Highlights: a big soft one, a small sharp one, a glint at the bottom.
            drawOval(Color.White, Offset(cx - 0.11f, cy - 0.15f), Size(0.11f, 0.13f), alpha = alpha)
            drawCircle(Color.White, 0.03f, Offset(cx + 0.07f, cy + 0.1f), alpha = alpha * 0.9f)
            if (kind == Eyes.Sparkle) {
                star(cx + 0.02f, cy, 0.09f, Color.White, alpha)
                star(cx - 0.06f, cy + 0.1f, 0.05f, Color.White, alpha)
            }
        }
        // Upper lashes: thick, with a flick at the outer corner.
        b.reset()
        b.moveTo(ex - sd * 0.17f, 0.25f)
        b.quadraticTo(ex, 0.13f, ex + sd * 0.2f, 0.23f)
        b.lineTo(ex + sd * 0.29f, 0.17f)
        drawPath(b, look.ink, alpha = alpha, style = lashStroke)
        // Lower lash
        drawLine(look.ink, Offset(ex - 0.06f, 0.605f), Offset(ex + 0.06f, 0.605f), strokeWidth = 0.03f, alpha = alpha * 0.7f, cap = StrokeCap.Round)
        if (kind == Eyes.Determined) drawRect(look.skin, Offset(ex - 0.25f, 0.06f), Size(0.5f, 0.17f), alpha = alpha)
    }

    private fun DrawScope.sharpEye(p: ChibiPose, look: ChibiLook, ex: Float, sd: Float, kind: Eyes, alpha: Float) {
        val surprised = kind == Eyes.Surprised
        val open = if (surprised) 0.08f else 0f
        // Almond: straight, angled top lid; rounded lower lid.
        a.reset()
        a.moveTo(ex - sd * 0.17f, 0.33f - open)
        a.lineTo(ex + sd * 0.2f, 0.27f - open)
        a.quadraticTo(ex + sd * 0.16f, 0.52f + open, ex - sd * 0.02f, 0.5f + open)
        a.quadraticTo(ex - sd * 0.16f, 0.48f, ex - sd * 0.17f, 0.33f - open)
        a.close()
        drawPath(a, Color.White, alpha = alpha)
        val lx = p.look.x * 0.06f
        val ly = p.look.y * 0.04f
        clipPath(a) {
            val ir = if (surprised) 0.55f else 1f
            val cx = ex + lx + sd * 0.01f
            val cy = 0.4f + ly
            drawCircle(look.irisBrush, 0.13f * ir, Offset(cx, cy), alpha = alpha)
            drawCircle(look.irisTop, 0.055f * ir, Offset(cx, cy), alpha = alpha)
            drawRect(look.irisTop, Offset(ex - 0.25f, 0.2f), Size(0.5f, 0.1f), alpha = alpha * 0.3f)
            drawCircle(Color.White, 0.04f, Offset(cx - 0.05f, cy - 0.05f), alpha = alpha)
            if (kind == Eyes.Sparkle) star(cx + 0.03f, cy + 0.02f, 0.07f, Color.White, alpha)
        }
        b.reset()
        b.moveTo(ex - sd * 0.19f, 0.34f - open)
        b.lineTo(ex + sd * 0.22f, 0.26f - open)
        b.lineTo(ex + sd * 0.27f, 0.3f - open)
        drawPath(b, look.ink, alpha = alpha, style = lashStroke)
        drawLine(look.ink, Offset(ex + sd * 0.12f, 0.49f), Offset(ex - sd * 0.02f, 0.5f), strokeWidth = 0.03f, alpha = alpha * 0.7f, cap = StrokeCap.Round)
    }

    private fun DrawScope.happyEye(look: ChibiLook, ex: Float, sd: Float, alpha: Float) {
        b.reset()
        b.moveTo(ex - 0.16f, 0.42f)
        b.quadraticTo(ex, 0.18f, ex + 0.16f, 0.42f)
        drawPath(b, look.ink, alpha = alpha, style = lashStroke)
    }

    private fun DrawScope.closedEye(look: ChibiLook, ex: Float, sd: Float, alpha: Float) {
        b.reset()
        b.moveTo(ex - 0.17f, 0.36f)
        b.quadraticTo(ex, 0.48f, ex + 0.17f, 0.36f)
        drawPath(b, look.ink, alpha = alpha, style = lashStroke)
        drawLine(look.ink, Offset(ex + sd * 0.16f, 0.37f), Offset(ex + sd * 0.23f, 0.33f), strokeWidth = 0.04f, alpha = alpha, cap = StrokeCap.Round)
    }

    private fun DrawScope.dizzyEye(look: ChibiLook, ex: Float, t: Float, alpha: Float) {
        b.reset()
        val turns = 2.2f
        val steps = 22
        for (i in 0..steps) {
            val f = i / steps.toFloat()
            val ang = f * turns * 2f * PI.toFloat() + t * 6f
            val r = 0.02f + f * 0.15f
            val x = ex + cos(ang) * r
            val y = 0.36f + sin(ang) * r
            if (i == 0) b.moveTo(x, y) else b.lineTo(x, y)
        }
        drawPath(b, look.ink, alpha = alpha, style = line)
    }

    private fun DrawScope.star(x: Float, y: Float, r: Float, color: Color, alpha: Float) {
        c.reset()
        c.moveTo(x, y - r)
        c.quadraticTo(x, y, x + r, y)
        c.quadraticTo(x, y, x, y + r)
        c.quadraticTo(x, y, x - r, y)
        c.quadraticTo(x, y, x, y - r)
        c.close()
        drawPath(c, color, alpha = alpha)
    }

    // ---- mouth ------------------------------------------------------------------------------------

    private fun DrawScope.drawMouth(p: ChibiPose, look: ChibiLook, ft: Float, alpha: Float) {
        val mx = ft * 1.1f
        val my = 0.72f
        val mouthDark = Color(0xFF8E2B3A)
        val tongue = Color(0xFFFF8E9E)
        when (p.mouth) {
            Mouth.Smile -> {
                b.reset()
                b.moveTo(mx - 0.09f, my - 0.02f)
                b.quadraticTo(mx, my + 0.06f, mx + 0.09f, my - 0.02f)
                drawPath(b, look.ink, alpha = alpha, style = line)
            }
            Mouth.Open -> {
                b.reset()
                b.moveTo(mx - 0.13f, my - 0.04f)
                b.quadraticTo(mx, my - 0.01f, mx + 0.13f, my - 0.04f)
                b.quadraticTo(mx + 0.1f, my + 0.16f, mx, my + 0.16f)
                b.quadraticTo(mx - 0.1f, my + 0.16f, mx - 0.13f, my - 0.04f)
                b.close()
                drawPath(b, mouthDark, alpha = alpha)
                clipPath(b) { drawOval(tongue, Offset(mx - 0.08f, my + 0.06f), Size(0.16f, 0.14f), alpha = alpha) }
                drawPath(b, look.ink, alpha = alpha, style = lineThin)
            }
            Mouth.Grin -> {
                b.reset()
                b.moveTo(mx - 0.2f, my - 0.05f)
                b.quadraticTo(mx, my - 0.02f, mx + 0.22f, my - 0.08f)
                b.quadraticTo(mx + 0.14f, my + 0.15f, mx, my + 0.14f)
                b.quadraticTo(mx - 0.14f, my + 0.13f, mx - 0.2f, my - 0.05f)
                b.close()
                drawPath(b, mouthDark, alpha = alpha)
                clipPath(b) {
                    drawRect(Color.White, Offset(mx - 0.24f, my - 0.1f), Size(0.48f, 0.1f), alpha = alpha)
                    drawOval(tongue, Offset(mx - 0.08f, my + 0.06f), Size(0.18f, 0.12f), alpha = alpha)
                }
                // A fang
                c.reset()
                c.moveTo(mx + 0.07f, my - 0.01f)
                c.lineTo(mx + 0.14f, my - 0.02f)
                c.lineTo(mx + 0.11f, my + 0.06f)
                c.close()
                drawPath(c, Color.White, alpha = alpha)
                drawPath(b, look.ink, alpha = alpha, style = lineThin)
            }
            Mouth.O -> {
                drawOval(mouthDark, Offset(mx - 0.06f, my - 0.04f), Size(0.12f, 0.14f), alpha = alpha)
                drawOval(look.ink, Offset(mx - 0.06f, my - 0.04f), Size(0.12f, 0.14f), alpha = alpha, style = lineThin)
            }
            Mouth.Cat -> {
                b.reset()
                b.moveTo(mx - 0.13f, my - 0.03f)
                b.quadraticTo(mx - 0.065f, my + 0.07f, mx, my - 0.01f)
                b.quadraticTo(mx + 0.065f, my + 0.07f, mx + 0.13f, my - 0.03f)
                drawPath(b, look.ink, alpha = alpha, style = line)
            }
            Mouth.Wavy -> {
                b.reset()
                b.moveTo(mx - 0.14f, my)
                for (k in 0..3) {
                    val x0 = mx - 0.14f + k * 0.07f
                    b.quadraticTo(x0 + 0.035f, my + (if (k % 2 == 0) -0.05f else 0.05f), x0 + 0.07f, my)
                }
                drawPath(b, look.ink, alpha = alpha, style = line)
            }
            Mouth.Flat -> drawLine(look.ink, Offset(mx - 0.08f, my), Offset(mx + 0.08f, my), strokeWidth = 0.045f, alpha = alpha, cap = StrokeCap.Round)
            Mouth.Smirk -> {
                b.reset()
                b.moveTo(mx - 0.1f, my + 0.01f)
                b.quadraticTo(mx + 0.02f, my + 0.05f, mx + 0.13f, my - 0.05f)
                drawPath(b, look.ink, alpha = alpha, style = line)
            }
        }
    }

    // ---- marks ------------------------------------------------------------------------------------

    private fun DrawScope.drawMark(p: ChibiPose, look: ChibiLook, alpha: Float) {
        if (p.mark == Mark.None) return
        val t = p.markT
        val pop = when {
            t < 0f -> 0f
            t < 0.18f -> (t / 0.18f) * 1.25f
            t < 0.32f -> 1.25f - (t - 0.18f) / 0.14f * 0.25f
            else -> 1f
        }
        if (pop <= 0f) return
        val mx = 1.25f
        val my = -1.25f
        when (p.mark) {
            Mark.Exclaim -> withTransform({ scale(pop, pop, Offset(mx, my + 0.3f)) }) {
                drawLine(look.ink, Offset(mx, my - 0.3f), Offset(mx, my + 0.08f), strokeWidth = 0.22f, alpha = alpha, cap = StrokeCap.Round)
                drawLine(Color(0xFFFF5A5F), Offset(mx, my - 0.3f), Offset(mx, my + 0.08f), strokeWidth = 0.13f, alpha = alpha, cap = StrokeCap.Round)
                drawCircle(look.ink, 0.12f, Offset(mx, my + 0.32f), alpha = alpha)
                drawCircle(Color(0xFFFF5A5F), 0.07f, Offset(mx, my + 0.32f), alpha = alpha)
            }
            Mark.Question -> withTransform({ scale(pop, pop, Offset(mx, my + 0.3f)) }) {
                b.reset()
                b.moveTo(mx - 0.16f, my - 0.18f)
                b.quadraticTo(mx - 0.1f, my - 0.42f, mx + 0.08f, my - 0.36f)
                b.quadraticTo(mx + 0.26f, my - 0.24f, mx + 0.06f, my - 0.04f)
                b.quadraticTo(mx - 0.02f, my + 0.04f, mx, my + 0.12f)
                drawPath(b, look.ink, alpha = alpha, style = Stroke(0.12f, cap = StrokeCap.Round))
                drawCircle(look.ink, 0.07f, Offset(mx, my + 0.32f), alpha = alpha)
            }
            Mark.Heart -> {
                val rise = (t * 0.5f).coerceAtMost(0.6f)
                val hx = mx - 0.1f
                val hy = my + 0.1f - rise
                withTransform({ scale(pop, pop, Offset(hx, hy)) }) { heart(hx, hy, 0.24f, Color(0xFFFF5C8A), look, alpha * (1f - (t - 2f).coerceIn(0f, 1f))) }
            }
            Mark.Sweat -> {
                val sx = 1.0f
                val sy = -0.45f + (t * 0.25f).coerceAtMost(0.25f)
                c.reset()
                c.moveTo(sx, sy - 0.22f)
                c.quadraticTo(sx + 0.16f, sy + 0.02f, sx, sy + 0.08f)
                c.quadraticTo(sx - 0.16f, sy + 0.02f, sx, sy - 0.22f)
                c.close()
                withTransform({ scale(pop, pop, Offset(sx, sy)) }) {
                    drawPath(c, Color(0xFFA9E4FF), alpha = alpha)
                    drawPath(c, Color(0xFF3C88C8), alpha = alpha, style = lineThin)
                    drawCircle(Color.White, 0.03f, Offset(sx - 0.03f, sy - 0.01f), alpha = alpha)
                }
            }
            Mark.Anger -> withTransform({ scale(pop * (1f + 0.08f * sin(t * 18f)), pop * (1f + 0.08f * sin(t * 18f)), Offset(0.85f, -0.85f)) }) {
                val cx = 0.85f
                val cy = -0.85f
                for (k in 0..3) {
                    val ang = (45f + k * 90f) * PI.toFloat() / 180f
                    val ox = cx + cos(ang) * 0.1f
                    val oy = cy + sin(ang) * 0.1f
                    b.reset()
                    b.moveTo(ox + cos(ang + 0.9f) * 0.1f, oy + sin(ang + 0.9f) * 0.1f)
                    b.quadraticTo(ox + cos(ang) * 0.06f, oy + sin(ang) * 0.06f, ox + cos(ang - 0.9f) * 0.1f, oy + sin(ang - 0.9f) * 0.1f)
                    drawPath(b, Color(0xFFE2343E), alpha = alpha, style = Stroke(0.06f, cap = StrokeCap.Round))
                }
            }
            Mark.Zzz -> {
                for (k in 0..2) {
                    val f = ((t * 0.45f + k / 3f) % 1f)
                    val zx = 1.0f + f * 0.6f + sin(f * 6f) * 0.1f
                    val zy = -0.9f - f * 1.0f
                    val s = 0.12f + f * 0.12f
                    b.reset()
                    b.moveTo(zx - s, zy - s)
                    b.lineTo(zx + s, zy - s)
                    b.lineTo(zx - s, zy + s)
                    b.lineTo(zx + s, zy + s)
                    drawPath(b, look.ink, alpha = alpha * (1f - f) * pop.coerceAtMost(1f), style = Stroke(0.06f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            Mark.Sparkles -> {
                for (k in 0..3) {
                    val ph = p.time * 2.4f + k * 1.7f
                    val tw = 0.5f + 0.5f * sin(ph)
                    val ang = k * 1.6f + 0.4f
                    val sx = cos(ang) * 1.45f
                    val sy = 0.1f + sin(ang) * 1.3f - 0.4f
                    star(sx, sy, (0.08f + 0.1f * tw) * pop.coerceAtMost(1f), Color(0xFFFFE07A), alpha)
                }
            }
            Mark.Bolt -> withTransform({ scale(pop, pop, Offset(mx, my)) }) {
                c.reset()
                c.moveTo(mx + 0.06f, my - 0.32f)
                c.lineTo(mx - 0.16f, my + 0.04f)
                c.lineTo(mx - 0.01f, my + 0.04f)
                c.lineTo(mx - 0.08f, my + 0.32f)
                c.lineTo(mx + 0.17f, my - 0.06f)
                c.lineTo(mx + 0.02f, my - 0.06f)
                c.close()
                drawPath(c, look.ink, alpha = alpha, style = lineBold)
                drawPath(c, Color(0xFFFFCD45), alpha = alpha)
            }
            Mark.None -> Unit
        }
    }

    private fun DrawScope.heart(x: Float, y: Float, r: Float, color: Color, look: ChibiLook, alpha: Float) {
        c.reset()
        c.moveTo(x, y + r * 0.9f)
        c.cubicTo(x - r * 1.3f, y + r * 0.1f, x - r * 0.9f, y - r * 0.95f, x, y - r * 0.35f)
        c.cubicTo(x + r * 0.9f, y - r * 0.95f, x + r * 1.3f, y + r * 0.1f, x, y + r * 0.9f)
        c.close()
        drawPath(c, look.ink, alpha = alpha, style = line)
        drawPath(c, color, alpha = alpha)
        drawCircle(Color.White, r * 0.18f, Offset(x - r * 0.42f, y - r * 0.3f), alpha = alpha * 0.8f)
    }
}
