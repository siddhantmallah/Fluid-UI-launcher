package app.kite.launcher.ui.mascot.anime

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The life layer on top of a host's pose: blinks, breathing, glances, hops with anticipation and squash, and the
 * secondary motion that sells it — twin tails, headband ribbons, the ahoge and the skirt all lag, swing and settle
 * on springs, pushed by how the figure actually moves on screen (so a swing or a drag throws the hair around).
 *
 * Hosts set the base pose first (placement, limbs, expression), then call [update] once per frame.
 */
class ChibiLife(seed: Long = 5L) {
    private val rnd = Random(seed)
    private var lastT = -1f

    // Blinks and glances
    private var nextBlink = 1.2f
    private var blinkAt = -10f
    private var doubleBlink = false
    private var nextGlance = 2.5f
    private var glanceUntil = -1f
    private var gx = 0f
    private var gy = 0f
    private var lx = 0f
    private var ly = 0f

    // Hops
    private var hopAt = -10f
    private var hopPower = 1f

    // Marks
    private var lastMark = Mark.None
    private var markAt = 0f

    // Secondary motion
    private val prevL = FloatArray(10)
    private val prevR = FloatArray(10)
    private var chainsFor: Buddy? = null
    private var tracked = false
    private var pwx = 0f
    private var pwy = 0f
    private var vwx = 0f
    private var vwy = 0f
    private var awx = 0f
    private var awy = 0f
    private var ahogeV = 0f
    private var ahoge = 0f
    private var hem = 0f
    private var hemV = 0f

    fun hop(now: Float, power: Float = 1f) {
        hopAt = now
        hopPower = power
    }

    /** True while something quick is happening (a hop, a fresh mark, flying hair), so hosts keep full frame rate. */
    fun busy(now: Float): Boolean = now - hopAt < 0.9f || now - markAt < 0.5f || abs(ahogeV) > 0.4f || hypot(vwx, vwy) > 40f

    /**
     * Adds life to [p]. [look]: where to look (-1..1), or null to glance around on its own. [painter] maps the
     * figure to the screen so the hair can feel the figure's real acceleration; pass the one that will draw it.
     */
    fun update(p: ChibiPose, now: Float, painter: ChibiPainter, animate: Boolean, look: Offset? = null, glances: Boolean = true) {
        p.time = now
        if (p.mark != lastMark) {
            lastMark = p.mark
            markAt = now
        }
        p.markT = if (animate) now - markAt else 1f
        if (!animate) {
            p.eyeOpen = 1f
            p.look = look ?: Offset.Zero
            p.breathe = 1f
            ChibiRig.restChains(p)
            chainsFor = null
            return
        }
        val dt = if (lastT < 0f) 0.016f else (now - lastT).coerceIn(0.001f, 0.05f)
        lastT = now

        // ---- blinks (not when the eyes are drawn closed or as arcs anyway) ----
        if (now >= nextBlink) {
            blinkAt = now
            doubleBlink = rnd.nextFloat() < 0.2f
            nextBlink = now + 2.2f + rnd.nextFloat() * 3.6f
        }
        val b1 = blinkShape(now - blinkAt)
        val b2 = if (doubleBlink) blinkShape(now - blinkAt - 0.28f) else 1f
        p.eyeOpen = min(p.eyeOpen, min(b1, b2))

        // ---- gaze ----
        var tx = 0f
        var ty = 0f
        if (look != null) {
            tx = look.x
            ty = look.y
        } else if (glances) {
            if (now >= nextGlance) {
                gx = (rnd.nextFloat() * 2f - 1f)
                gy = (rnd.nextFloat() * 2f - 1f) * 0.5f
                glanceUntil = now + 0.6f + rnd.nextFloat() * 0.9f
                nextGlance = now + 2.5f + rnd.nextFloat() * 4f
            }
            if (now < glanceUntil) {
                tx = gx
                ty = gy
            }
        }
        val k = min(1f, dt * 14f)
        lx += (tx.coerceIn(-1f, 1f) - lx) * k
        ly += (ty.coerceIn(-1f, 1f) - ly) * k
        p.look = Offset(lx, ly)
        // The face turns a little toward where the eyes go, like a real glance.
        p.turn = (p.turn + lx * 0.35f).coerceIn(-1f, 1f)

        // ---- breathing ----
        val br = sin(now * 2f * PI.toFloat() / 3.4f)
        p.breathe = 1f + 0.012f * br
        p.headDY += 0.022f * br

        // ---- hop: anticipation crouch, stretch on take-off, float, squash on landing ----
        val h = now - hopAt
        if (h in 0f..0.95f) {
            val pw = hopPower
            when {
                h < 0.1f -> {
                    val s = sin(h / 0.1f * PI.toFloat() * 0.5f)
                    p.scaleY *= 1f - 0.13f * s * pw
                    p.scaleX *= 1f + 0.09f * s * pw
                }
                h < 0.56f -> {
                    val f = (h - 0.1f) / 0.46f
                    p.lift += 1.05f * pw * sin(f * PI.toFloat())
                    val st = (1f - f * 2f).coerceIn(0f, 1f)
                    p.scaleY *= 1f + 0.12f * st * pw
                    p.scaleX *= 1f - 0.07f * st * pw
                }
                else -> {
                    val f = (h - 0.56f) / 0.39f
                    val s = exp(-f * 4f) * sin(f * PI.toFloat() * 2.5f)
                    p.scaleY *= 1f - 0.12f * s * pw
                    p.scaleX *= 1f + 0.08f * s * pw
                }
            }
        }

        // ---- how the figure moves on screen: the push the hair feels ----
        val head = painter.toCanvas(p, 0f, 0f)
        if (!tracked) {
            tracked = true
            pwx = head.x; pwy = head.y; vwx = 0f; vwy = 0f; awx = 0f; awy = 0f
        }
        val nvx = (head.x - pwx) / dt
        val nvy = (head.y - pwy) / dt
        val ka = min(1f, dt * 20f)
        awx += (((nvx - vwx) / dt) - awx) * ka
        awy += (((nvy - vwy) / dt) - awy) * ka
        vwx = nvx; vwy = nvy
        pwx = head.x; pwy = head.y
        val r = p.rotation * PI.toFloat() / 180f
        val cr = cos(r)
        val sr = sin(r)
        val unit = p.unit.coerceAtLeast(1f)
        // World acceleration in head units, turned into the figure's own frame.
        val wax = (awx / unit).coerceIn(-260f, 260f)
        val way = (awy / unit).coerceIn(-260f, 260f)
        val lax = wax * cr + way * sr
        val lay = -wax * sr + way * cr
        val g = 16f
        val gxL = g * sr
        val gyL = g * cr
        val fx = gxL - lax
        val fy = gyL - lay

        // Ahoge and front spikes: a stiff little spring.
        val aa = -70f * ahoge - 7f * ahogeV - fx * 0.03f
        ahogeV += aa * dt
        ahoge = (ahoge + ahogeV * dt).coerceIn(-1.1f, 1.1f)
        p.ahoge += ahoge
        // Skirt hem / belt tails
        val ha = -40f * hem - 6f * hemV - fx * 0.05f
        hemV += ha * dt
        hem = (hem + hemV * dt).coerceIn(-1f, 1f)
        p.hemSway += hem

        // Tails / ribbons: verlet chains pulled toward their rest shape.
        if (chainsFor != p.buddy) {
            ChibiRig.restChains(p)
            p.tailL.copyInto(prevL)
            p.tailR.copyInto(prevR)
            chainsFor = p.buddy
        }
        stepChain(p, true, p.tailL, prevL, fx, fy, dt)
        stepChain(p, false, p.tailR, prevR, fx, fy, dt)
    }

    private fun stepChain(p: ChibiPose, left: Boolean, c: FloatArray, prev: FloatArray, fx: Float, fy: Float, dt: Float) {
        val mika = p.buddy == Buddy.Mika
        val side = if (left) -1f else 1f
        val dirs = if (mika) ChibiRig.MikaTail else ChibiRig.TetsuTail
        val seg = if (mika) ChibiRig.MIKA_SEG else ChibiRig.TETSU_SEG
        val (rx, ry) = ChibiRig.chainRoot(p, left)
        c[0] = rx; c[1] = ry
        prev[0] = rx; prev[1] = ry
        val damp = exp(-dt * (if (mika) 3.2f else 2.4f))
        val stiff = min(1f, dt * (if (mika) 9f else 5f))
        val dt2 = dt * dt
        // Tetsu's ribbons flutter a little on their own, like there's always a breeze.
        val flutter = if (mika) 0f else sin(lastT * 9f + (if (left) 1.3f else 0f)) * 6f
        for (i in 1..4) {
            val ix = i * 2
            val iy = ix + 1
            val vx = (c[ix] - prev[ix]) * damp
            val vy = (c[iy] - prev[iy]) * damp
            prev[ix] = c[ix]
            prev[iy] = c[iy]
            c[ix] += vx + (fx + flutter * 0.3f) * dt2
            c[iy] += vy + (fy + flutter) * dt2
            // Toward the rest shape
            val tx = c[ix - 2] + side * dirs[(i - 1) * 2] * seg
            val ty = c[iy - 2] + dirs[(i - 1) * 2 + 1] * seg
            c[ix] += (tx - c[ix]) * stiff
            c[iy] += (ty - c[iy]) * stiff
            // Keep the segment length
            val dx = c[ix] - c[ix - 2]
            val dy = c[iy] - c[iy - 2]
            val d = hypot(dx, dy).coerceAtLeast(1e-4f)
            c[ix] = c[ix - 2] + dx / d * seg
            c[iy] = c[iy - 2] + dy / d * seg
        }
    }

    private fun blinkShape(t: Float): Float = when {
        t < 0f || t > 0.16f -> 1f
        t < 0.06f -> 1f - t / 0.06f
        else -> ((t - 0.06f) / 0.1f).coerceIn(0f, 1f)
    }
}

/** What a standing buddy is doing. */
enum class Act { Idle, Wave, Cheer, Peace, Flex, Think, Surprise, Sleep, Nap, Punch, Point }

/**
 * Choreography for a standing (or sitting) buddy: sets limbs and expression for [act], [at] seconds after it began.
 * Moves use anticipation and overshoot (ease-out-back), so they snap into place and settle like a spring.
 */
object ChibiActs {
    fun apply(p: ChibiPose, act: Act, at: Float, t: Float) {
        val tetsu = p.buddy == Buddy.Tetsu
        ChibiRig.stand(p)
        p.eyes = Eyes.Open
        p.eyeOpen = 1f
        p.mouth = if (tetsu) Mouth.Smirk else Mouth.Smile
        p.blush = if (tetsu) 0.12f else 0.35f
        p.mark = Mark.None
        p.turn = 0f
        p.ahoge = 0f
        p.hemSway = 0f
        p.handShapeL = if (tetsu) Hand.Fist else Hand.Open
        p.handShapeR = p.handShapeL
        val sway = sin(t * 1.7f)
        val e = easeOutBack((at / 0.42f).coerceIn(0f, 1f))
        when (act) {
            Act.Idle -> {
                val out = if (tetsu) 0.3f else 0.2f
                ChibiRig.arm(p, true, out + 0.03f * sway, 0.14f)
                ChibiRig.arm(p, false, out - 0.03f * sway, 0.14f)
                if (tetsu) {
                    ChibiRig.leg(p, true, 0.14f, -0.08f)
                    ChibiRig.leg(p, false, 0.14f, -0.08f)
                }
                p.headTilt = 0.04f * sin(t * 0.9f)
            }
            Act.Wave -> {
                ChibiRig.arm(p, true, 0.2f, 0.12f)
                ChibiRig.arm(p, false, mix(0.2f, 2.55f, e), mix(0.1f, 0.3f + 0.42f * sin(at * 11f), e))
                p.handShapeR = Hand.Open
                p.headTilt = -0.12f * e
                p.turn = 0.12f
                p.eyes = if (tetsu) Eyes.Open else Eyes.Happy
                p.mouth = if (tetsu) Mouth.Grin else Mouth.Open
            }
            Act.Cheer -> {
                val pump = 0.15f * sin(at * 9f)
                ChibiRig.arm(p, true, mix(0.2f, 2.7f, e) + pump, 0.2f)
                ChibiRig.arm(p, false, mix(0.2f, 2.7f, e) - pump, 0.2f)
                p.handShapeL = if (tetsu) Hand.Fist else Hand.Open
                p.handShapeR = p.handShapeL
                p.eyes = Eyes.Happy
                p.mouth = if (tetsu) Mouth.Grin else Mouth.Open
                p.mark = Mark.Sparkles
                p.blush = if (tetsu) 0.25f else 0.6f
                val bounce = max(0f, sin(at * 2f * PI.toFloat() * 1.3f))
                p.lift += 0.42f * bounce * e
                ChibiRig.leg(p, true, 0.05f + 0.25f * bounce, -0.1f)
                ChibiRig.leg(p, false, 0.05f + 0.25f * bounce, -0.1f)
            }
            Act.Peace -> {
                ChibiRig.arm(p, false, mix(0.2f, 1.05f, e), mix(0.1f, 2.3f, e))
                p.handShapeR = Hand.Peace
                ChibiRig.arm(p, true, mix(0.2f, 0.62f, e), mix(0.1f, -1.45f, e))
                p.headTilt = 0.15f * e
                p.eyes = Eyes.Wink
                p.mouth = if (tetsu) Mouth.Grin else Mouth.Cat
                p.mark = Mark.Sparkles
                p.blush = if (tetsu) 0.2f else 0.6f
                p.turn = -0.1f
            }
            Act.Flex -> {
                val pump = 0.08f * sin(at * 7f)
                ChibiRig.arm(p, true, mix(0.2f, 1.55f, e), mix(0.1f, 1.7f + pump, e))
                ChibiRig.arm(p, false, mix(0.2f, 1.55f, e), mix(0.1f, 1.7f - pump, e))
                p.handShapeL = Hand.Fist
                p.handShapeR = Hand.Fist
                p.eyes = if (tetsu) Eyes.Sparkle else Eyes.Determined
                p.mouth = Mouth.Grin
                p.mark = Mark.Sparkles
                ChibiRig.leg(p, true, 0.2f, -0.12f)
                ChibiRig.leg(p, false, 0.2f, -0.12f)
            }
            Act.Think -> {
                ChibiRig.arm(p, false, mix(0.2f, 0.38f, e), mix(0.1f, 2.55f, e))
                ChibiRig.arm(p, true, mix(0.2f, 0.3f, e), mix(0.1f, -0.7f, e))
                p.handShapeR = Hand.Fist
                p.headTilt = 0.13f * e
                p.mouth = Mouth.Flat
                p.mark = Mark.Question
                p.turn = 0.2f
            }
            Act.Surprise -> {
                ChibiRig.arm(p, true, mix(0.2f, 1.0f, e), 0.6f)
                ChibiRig.arm(p, false, mix(0.2f, 1.0f, e), 0.6f)
                p.handShapeL = Hand.Open
                p.handShapeR = Hand.Open
                p.eyes = Eyes.Surprised
                p.mouth = Mouth.O
                p.mark = Mark.Exclaim
                p.blush = 0.2f
            }
            Act.Sleep -> {
                ChibiRig.arm(p, true, 0.08f, 0.05f)
                ChibiRig.arm(p, false, 0.08f, 0.05f)
                p.headTilt = 0.2f + 0.05f * sin(t * 1.2f)
                p.eyes = Eyes.Closed
                p.mouth = Mouth.O
                p.mark = Mark.Zzz
            }
            Act.Nap -> {
                // Sitting with knees up, head nodding.
                ChibiRig.leg(p, true, 0.35f, -0.35f, fold = 0.32f, shin = 0.9f)
                ChibiRig.leg(p, false, 0.35f, -0.35f, fold = 0.32f, shin = 0.9f)
                ChibiRig.arm(p, true, 0.3f, -0.55f)
                ChibiRig.arm(p, false, 0.3f, -0.55f)
                p.headTilt = 0.22f + 0.06f * sin(t * 1.1f)
                p.eyes = Eyes.Closed
                p.mouth = if (tetsu) Mouth.O else Mouth.Cat
                p.mark = Mark.Zzz
                p.blush = if (tetsu) 0.1f else 0.45f
            }
            Act.Punch -> {
                // One-two: the arms take turns shooting straight out to the side.
                val phase = (at * 2.6f) % 2f
                val rightPunch = phase < 1f
                val f = sin((phase % 1f) * PI.toFloat())
                ChibiRig.arm(p, false, if (rightPunch) mix(1.1f, 1.6f, f) else 1.2f, if (rightPunch) mix(2.0f, 0f, f) else 2.2f)
                ChibiRig.arm(p, true, if (!rightPunch) mix(1.1f, 1.6f, f) else 1.2f, if (!rightPunch) mix(2.0f, 0f, f) else 2.2f)
                p.handShapeL = Hand.Fist
                p.handShapeR = Hand.Fist
                p.eyes = Eyes.Determined
                p.mouth = Mouth.Grin
                ChibiRig.leg(p, true, 0.3f, -0.2f)
                ChibiRig.leg(p, false, 0.3f, -0.2f)
                p.turn = if (rightPunch) 0.15f else -0.15f
            }
            Act.Point -> {
                ChibiRig.arm(p, false, mix(0.2f, 1.75f, e), mix(0.1f, 0.15f, e))
                ChibiRig.arm(p, true, mix(0.2f, 0.62f, e), mix(0.1f, -1.45f, e))
                p.handShapeR = Hand.Fist
                p.eyes = Eyes.Open
                p.mouth = if (tetsu) Mouth.Grin else Mouth.Open
                p.turn = 0.25f
            }
        }
    }
}

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Overshoots a little past 1 and settles back: snappy, springy arrivals. */
internal fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val t = x - 1f
    return 1f + c3 * t * t * t + c1 * t * t
}

internal fun smooth01(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}
