package app.kite.launcher.ui.home

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal val PauseNight = Color(0xFF060B17)
internal val PauseInk = Color(0xFF0B1422)
internal val PauseMint = Color(0xFF8FE3CF)
internal val PauseSky = Color(0xFF9DBBFF)
internal val PauseLilac = Color(0xFFC3B3FF)

private const val PauseTau = 6.2831855f
private const val PauseMotes = 84
private const val PauseRingDots = 72
private const val PauseBlobPoints = 72
private const val PauseRippleLife = 2.4f

/**
 * Everything the breath screen draws, in one pass: an aurora that brightens and shifts hue with the breath, motes
 * that drift in on the inhale and out on the exhale, ripples released at each turn, a ring of light that fills over
 * the five seconds, and a glassy liquid orb (inner light, caustic, rim light, specular) that swells and morphs.
 *
 * All geometry, brushes and strokes are made once (or once per size), so a frame allocates nothing on the Kotlin side.
 */
@Stable
internal class BreathScene {
    /** Seconds since the pause appeared; the only thing that ticks every frame. */
    val clock = mutableFloatStateOf(0f)

    // ---- motes: fixed per-particle constants -------------------------------------------------------------
    private val moteAngle = FloatArray(PauseMotes)
    private val moteDist = FloatArray(PauseMotes)
    private val moteSpin = FloatArray(PauseMotes)
    private val moteSize = FloatArray(PauseMotes)
    private val motePhase = FloatArray(PauseMotes)
    private val moteFollow = FloatArray(PauseMotes)
    private val moteTint = IntArray(PauseMotes)
    private val moteTints = arrayOf(PauseMint, PauseSky, PauseLilac, Color.White)

    init {
        val rnd = java.util.Random(11)
        for (i in 0 until PauseMotes) {
            moteAngle[i] = rnd.nextFloat() * PauseTau
            // sqrt spreads them evenly over the area instead of bunching at the middle.
            moteDist[i] = 0.78f + sqrt(rnd.nextFloat()) * 1.7f
            moteSpin[i] = (0.015f + rnd.nextFloat() * 0.05f) * if (rnd.nextBoolean()) 1f else -1f
            moteSize[i] = 0.7f + rnd.nextFloat() * rnd.nextFloat() * 1.9f
            motePhase[i] = rnd.nextFloat() * PauseTau
            moteFollow[i] = 0.35f + rnd.nextFloat() * 0.65f
            moteTint[i] = rnd.nextInt(moteTints.size)
        }
    }

    // ---- ring of light -----------------------------------------------------------------------------------
    private val dotCos = FloatArray(PauseRingDots) { cos(-PI.toFloat() / 2 + it * PauseTau / PauseRingDots) }
    private val dotSin = FloatArray(PauseRingDots) { sin(-PI.toFloat() / 2 + it * PauseTau / PauseRingDots) }
    private val dotColors = Array(PauseRingDots) { i ->
        val f = i / (PauseRingDots - 1f)
        if (f < 0.5f) lerp(PauseMint, PauseSky, f * 2f) else lerp(PauseSky, PauseLilac, (f - 0.5f) * 2f)
    }

    // ---- orb outline, rebuilt in place ---------------------------------------------------------------------
    private val body = Path()
    private val bx = FloatArray(PauseBlobPoints)
    private val by = FloatArray(PauseBlobPoints)

    // ---- ripples (a small ring buffer of release times) ----------------------------------------------------
    private val rippleAt = FloatArray(4) { -100f }
    private val rippleSize = FloatArray(4)
    private var rippleNext = 0

    /** Sends a ripple out from the orb's edge, at its current size [expand]. */
    fun release(expand: Float) {
        rippleAt[rippleNext] = clock.floatValue
        rippleSize[rippleNext] = expand
        rippleNext = (rippleNext + 1) % rippleAt.size
    }

    // Strokes are immutable, so keep one per quarter pixel of width.
    private val strokes = arrayOfNulls<Stroke>(96)
    private fun stroke(widthPx: Float): Stroke {
        val i = (widthPx * 4f).roundToInt().coerceIn(1, strokes.size - 1)
        return strokes[i] ?: Stroke(i / 4f).also { strokes[i] = it }
    }

    // ---- unit-space brushes (radius 1 at the origin; placed with a transform) ------------------------------
    private val haloBrush = Brush.radialGradient(
        0f to PauseMint.copy(alpha = 0.40f), 0.46f to PauseMint.copy(alpha = 0.22f),
        0.7f to PauseSky.copy(alpha = 0.07f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val bodyBrush = Brush.radialGradient(
        0f to Color(0xFF0B1C36).copy(alpha = 0.74f),
        0.52f to Color(0xFF113052).copy(alpha = 0.64f),
        0.78f to Color(0xFF226A86).copy(alpha = 0.56f),
        0.92f to PauseMint.copy(alpha = 0.60f),
        1f to Color(0xFFEFFFFA).copy(alpha = 0.92f),
        center = Offset(0f, 0.05f), radius = 1.04f,
    )
    private val lilacGlow = Brush.radialGradient(
        0f to PauseLilac.copy(alpha = 0.6f), 0.5f to PauseLilac.copy(alpha = 0.2f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val mintGlow = Brush.radialGradient(
        0f to PauseMint.copy(alpha = 0.6f), 0.5f to PauseMint.copy(alpha = 0.2f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val causticBrush = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.7f), 0.35f to PauseMint.copy(alpha = 0.42f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val specBrush = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.9f), 0.45f to Color.White.copy(alpha = 0.32f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val sparkBrush = Brush.radialGradient(
        0f to Color.White, 0.22f to PauseMint.copy(alpha = 0.6f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val tealAura = Brush.radialGradient(
        0f to Color(0xFF2FB89E), 0.55f to Color(0xFF2FB89E).copy(alpha = 0.35f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val skyAura = Brush.radialGradient(
        0f to Color(0xFF4C6CF0), 0.55f to Color(0xFF4C6CF0).copy(alpha = 0.35f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )
    private val lilacAura = Brush.radialGradient(
        0f to Color(0xFF8A62F0), 0.55f to Color(0xFF8A62F0).copy(alpha = 0.35f), 1f to Color.Transparent,
        center = Offset.Zero, radius = 1f,
    )

    // ---- size-dependent brushes ----------------------------------------------------------------------------
    private var laidOut = Size.Zero
    private var rimBrush: Brush = haloBrush
    private var nightBrush: Brush = haloBrush
    private var vignetteBrush: Brush = haloBrush
    private val grainBrush: Brush by lazy { ShaderBrush(ImageShader(pauseNoise(), TileMode.Repeated, TileMode.Repeated)) }

    private fun layout(size: Size, c: Offset) {
        if (size == laidOut) return
        laidOut = size
        // Light from the upper left: a bright rim there, a refracted mint glint lower right.
        rimBrush = Brush.sweepGradient(
            0f to PauseSky.copy(alpha = 0.35f),
            0.125f to PauseMint.copy(alpha = 0.85f),
            0.25f to PauseSky.copy(alpha = 0.4f),
            0.375f to PauseLilac.copy(alpha = 0.2f),
            0.5f to Color.White.copy(alpha = 0.5f),
            0.625f to Color.White.copy(alpha = 0.95f),
            0.75f to Color.White.copy(alpha = 0.55f),
            0.875f to PauseLilac.copy(alpha = 0.3f),
            1f to PauseSky.copy(alpha = 0.35f),
            center = c,
        )
        nightBrush = Brush.verticalGradient(listOf(PauseNight, Color(0xFF0A1B28), PauseNight), 0f, size.height)
        vignetteBrush = Brush.radialGradient(
            0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f),
            center = c, radius = maxOf(size.width, size.height) * 0.72f,
        )
    }

    private val aurora: PauseAurora? =
        if (Build.VERSION.SDK_INT >= 33) runCatching { PauseAurora() }.getOrNull() else null

    /**
     * Draws the whole scene. [phase] is the breath (0..1 in, 1..2 out), [expand] the orb's size 0..1, [progress]
     * the five-second gate 0..1, [appear] the entrance 0..1. [still] is the reduced-motion version.
     */
    fun DrawScope.drawScene(phase: Float, expand: Float, progress: Float, appear: Float, ready: Boolean, still: Boolean) {
        val c = center
        layout(size, c)
        val t = clock.floatValue
        val ringR = min(min(size.width * 0.41f, size.height * 0.2f), 160.dp.toPx())
        val orbR = ringR * (0.54f + 0.24f * expand) * (0.88f + 0.12f * appear)
        background(t, expand, ringR)
        motes(t, expand, ringR, orbR, appear)
        if (!still) ripples(t, ringR)
        ring(t, progress, ringR, appear, ready && !still)
        orb(t, expand, phase, orbR, appear, still)
    }

    // ---- layers --------------------------------------------------------------------------------------------

    private fun DrawScope.background(t: Float, e: Float, ringR: Float) {
        val fx = aurora
        if (fx != null && Build.VERSION.SDK_INT >= 33) {
            fx.update(size.width, size.height, center.x, center.y, ringR, t, e)
            drawRect(fx.brush)
            return
        }
        // Gradient fallback: the same composition from soft radial washes.
        val w = size.width
        val h = size.height
        drawRect(nightBrush)
        unitOval(tealAura, w * (0.3f + 0.14f * sin(t * 0.13f)), h * (0.19f + 0.02f * sin(t * 0.21f)), w * 0.95f, h * 0.15f, 0.16f + 0.22f * e)
        unitOval(lilacAura, w * (0.78f + 0.1f * sin(t * 0.11f + 2f)), h * 0.27f, w * 0.75f, h * 0.12f, 0.12f + 0.14f * (1f - e))
        unitOval(skyAura, w * (0.5f + 0.16f * sin(t * 0.09f + 4f)), h * 0.83f, w * 1.0f, h * 0.15f, 0.12f + 0.14f * e)
        unitOval(if (e > 0.5f) tealAura else skyAura, center.x, center.y, ringR * 2.3f, ringR * 2.3f, 0.1f + 0.18f * e)
        drawRect(vignetteBrush)
        drawRect(grainBrush, alpha = 0.035f)
    }

    private fun DrawScope.motes(t: Float, e: Float, ringR: Float, orbR: Float, appear: Float) {
        val c = center
        val unit = 1.dp.toPx()
        val w = size.width
        val h = size.height
        for (i in 0 until PauseMotes) {
            // Inhale draws them toward the orb; the exhale lets them drift back out.
            val pull = e * moteFollow[i] * 0.48f
            val d = ringR * moteDist[i] * (1f - pull) + unit * 5f * sin(t * 0.7f + motePhase[i])
            val a = moteAngle[i] + moteSpin[i] * (t + e * 6f)
            val x = c.x + cos(a) * d * 0.9f
            val y = c.y + sin(a) * d * 1.55f
            if (x < -8f || x > w + 8f || y < -8f || y > h + 8f) continue
            val twinkle = 0.55f + 0.45f * sin(t * (1.1f + moteFollow[i]) + motePhase[i] * 3f)
            // Fade as they reach the orb, as if it drank them in.
            val near = ((d - orbR) / (ringR * 0.32f)).coerceIn(0f, 1f)
            val alpha = (twinkle * near * appear * (0.4f + 0.5f * e)).coerceIn(0f, 1f)
            if (alpha < 0.01f) continue
            val tint = moteTints[moteTint[i]]
            val r = moteSize[i] * unit
            val p = Offset(x, y)
            drawCircle(tint, r * 3.4f, p, alpha * 0.13f, blendMode = BlendMode.Plus)
            drawCircle(tint, r, p, alpha * 0.9f, blendMode = BlendMode.Plus)
        }
    }

    private fun DrawScope.ripples(t: Float, ringR: Float) {
        val unit = 1.dp.toPx()
        for (k in rippleAt.indices) {
            val age = t - rippleAt[k]
            if (age < 0f || age > PauseRippleLife + 0.5f) continue
            for (echo in 0..1) {
                val a = (age - echo * 0.24f) / PauseRippleLife
                if (a <= 0f || a >= 1f) continue
                val left = 1f - a
                val ease = 1f - left * left * left
                val r0 = ringR * (0.54f + 0.24f * rippleSize[k])
                val r = r0 + ease * ringR * (1.05f + 0.3f * echo)
                val alpha = left * left * if (echo == 0) 0.55f else 0.28f
                drawCircle(
                    if (echo == 0) PauseMint else PauseLilac, r, center, alpha,
                    style = stroke(unit * (2.4f * left + 0.6f)), blendMode = BlendMode.Plus,
                )
            }
        }
    }

    private fun DrawScope.ring(t: Float, progress: Float, ringR: Float, appear: Float, breathing: Boolean) {
        val unit = 1.dp.toPx()
        val c = center
        val glow = if (breathing) 0.72f + 0.28f * sin(t * 1.3f) else 1f
        val lit = progress * PauseRingDots
        for (i in 0 until PauseRingDots) {
            val p = Offset(c.x + dotCos[i] * ringR, c.y + dotSin[i] * ringR)
            val on = (lit - i).coerceIn(0f, 1f)
            if (on < 1f) drawCircle(Color.White, unit * 1.05f, p, 0.14f * (1f - on) * appear)
            if (on > 0f) {
                val col = dotColors[i]
                drawCircle(col, unit * 4.4f, p, 0.16f * on * appear * glow, blendMode = BlendMode.Plus)
                drawCircle(col, unit * (1.05f + 0.75f * on), p, 0.95f * on * appear * glow)
            }
        }
        if (progress > 0.002f && progress < 0.998f) {
            // The leading spark.
            val a = -PI.toFloat() / 2 + progress * PauseTau
            val x = c.x + cos(a) * ringR
            val y = c.y + sin(a) * ringR
            unitOval(sparkBrush, x, y, unit * 18f, unit * 18f, 0.9f * appear)
            drawCircle(Color.White, unit * 2.4f, Offset(x, y), appear)
        }
    }

    private fun DrawScope.orb(t: Float, e: Float, phase: Float, orbR: Float, appear: Float, still: Boolean) {
        val c = center
        unitOval(haloBrush, c.x, c.y, orbR * 1.95f, orbR * 1.95f, (0.5f + 0.5f * e) * appear)

        // The surface ripples most mid-breath, when the air moves fastest, and calms at the turns.
        val motion = if (still || phase >= 2f) 0f else sin(PI.toFloat() * (phase % 1f))
        buildBlob(c, orbR, t, 0.016f + 0.03f * motion)

        clipPath(body) {
            withTransform({ translate(c.x, c.y); scale(orbR, orbR, Offset.Zero) }) {
                drawCircle(bodyBrush, 1.3f, Offset.Zero, appear)
            }
            // Liquid light turning inside the glass: mint grows on the inhale, lilac on the exhale.
            val la = t * 0.31f
            unitOval(lilacGlow, c.x + cos(la) * orbR * 0.36f, c.y + sin(la) * orbR * 0.3f, orbR * 0.8f, orbR * 0.8f, (0.26f + 0.3f * (1f - e)) * appear)
            val ma = 2f - t * 0.23f
            unitOval(mintGlow, c.x + cos(ma) * orbR * 0.3f, c.y + sin(ma) * orbR * 0.34f, orbR * 0.75f, orbR * 0.75f, (0.2f + 0.45f * e) * appear)
            // Light focused through the bottom of the sphere.
            unitOval(causticBrush, c.x + orbR * 0.1f, c.y + orbR * 0.62f, orbR * 0.62f, orbR * 0.32f, (0.38f + 0.35f * e) * appear)
        }
        // Rim light, crisp and then bloomed.
        drawPath(body, rimBrush, appear * 0.9f, style = stroke(1.6.dp.toPx()))
        drawPath(body, rimBrush, appear * 0.16f, style = stroke(7.dp.toPx()), blendMode = BlendMode.Plus)
        // Specular highlight and a glint.
        withTransform({
            translate(c.x - orbR * 0.4f, c.y - orbR * 0.52f)
            rotate(-34f, Offset.Zero)
            scale(orbR * 0.3f, orbR * 0.13f, Offset.Zero)
        }) { drawCircle(specBrush, 1f, Offset.Zero, 0.78f * appear) }
        drawCircle(Color.White, orbR * 0.028f, Offset(c.x - orbR * 0.14f, c.y - orbR * 0.73f), 0.8f * appear)
    }

    private fun buildBlob(c: Offset, r: Float, t: Float, wobble: Float) {
        val n = PauseBlobPoints
        for (i in 0 until n) {
            val a = i * PauseTau / n
            val k = 1f + wobble * (0.55f * sin(3 * a + t * 0.8f) + 0.35f * sin(5 * a - t * 1.15f) + 0.45f * sin(2 * a + t * 0.47f + 1.3f))
            bx[i] = c.x + cos(a) * r * k
            by[i] = c.y + sin(a) * r * k
        }
        body.reset()
        body.moveTo((bx[n - 1] + bx[0]) / 2, (by[n - 1] + by[0]) / 2)
        for (i in 0 until n) {
            val j = if (i == n - 1) 0 else i + 1
            body.quadraticTo(bx[i], by[i], (bx[i] + bx[j]) / 2, (by[i] + by[j]) / 2)
        }
        body.close()
    }

    /** A unit radial [brush] stretched to an ellipse of radii [rx], [ry] at ([x], [y]), added onto what's below. */
    private fun DrawScope.unitOval(brush: Brush, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
        if (alpha <= 0.005f) return
        withTransform({ translate(x, y); scale(rx, ry, Offset.Zero) }) {
            drawCircle(brush, 1f, Offset.Zero, alpha.coerceAtMost(1f), blendMode = BlendMode.Plus)
        }
    }
}

/** Film grain for the gradient fallback. */
private fun pauseNoise(): androidx.compose.ui.graphics.ImageBitmap {
    val n = 128
    val rnd = java.util.Random(5)
    val px = IntArray(n * n) {
        val v = rnd.nextInt(256)
        android.graphics.Color.argb(255, v, v, v)
    }
    return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** The living background on API 33+: two aurora curtains and a glow around the orb that follow the breath. */
@RequiresApi(33)
private class PauseAurora {
    val shader = RuntimeShader(PAUSE_AURORA_SKSL)
    val brush = ShaderBrush(shader)

    // Set every uniform once up front, so a driver that rejects the shader falls back here, not mid-frame.
    init { update(1f, 1f, 0f, 0f, 1f, 0f, 0f) }

    fun update(w: Float, h: Float, cx: Float, cy: Float, ring: Float, t: Float, breath: Float) {
        shader.setFloatUniform("uRes", w, h)
        shader.setFloatUniform("uCenter", cx, cy)
        shader.setFloatUniform("uRing", ring)
        shader.setFloatUniform("uTime", t)
        shader.setFloatUniform("uBreath", breath.coerceIn(0f, 1.2f))
    }
}

private const val PAUSE_AURORA_SKSL = """
uniform float2 uRes;
uniform float2 uCenter;
uniform float uRing;
uniform float uTime;
uniform float uBreath;

half4 main(float2 fc) {
    float t = uTime;
    float b = uBreath;
    float2 q = fc / uRes.y;
    float2 w = q;
    w.x += 0.050 * sin(q.y * 3.7 + t * 0.21);
    w.y += 0.040 * sin(q.x * 4.3 - t * 0.17);
    w += 0.020 * float2(sin(w.y * 11.0 - t * 0.37), sin(w.x * 9.0 + t * 0.29));
    float mid = uCenter.y / uRes.y;

    float d1 = (w.y - (mid - 0.31 + 0.05 * sin(w.x * 5.0 + t * 0.19))) * 7.0;
    float rays1 = 0.62 + 0.38 * sin(w.x * 23.0 + 2.0 * sin(w.x * 7.0 + t * 0.30) + t * 0.12);
    float c1 = exp(-d1 * d1) * rays1;

    float d2 = (w.y - (mid + 0.32 + 0.04 * sin(w.x * 4.0 - t * 0.15))) * 6.0;
    float rays2 = 0.70 + 0.30 * sin(w.x * 17.0 - t * 0.10 + 2.5 * sin(w.x * 5.0 - t * 0.23));
    float c2 = exp(-d2 * d2) * rays2;

    float2 p = (fc - uCenter) / uRing;
    float glow = exp(-dot(p, p) * (1.5 - 0.6 * b));

    float3 teal = float3(0.18, 0.72, 0.62);
    float3 sky = float3(0.30, 0.43, 1.00);
    float3 lilac = float3(0.56, 0.40, 1.00);
    float3 indigo = float3(0.15, 0.17, 0.52);

    float3 col = float3(0.018, 0.030, 0.064);
    col += mix(lilac, teal, b) * c1 * (0.15 + 0.22 * b);
    col += mix(sky, lilac, b) * c2 * (0.11 + 0.15 * b);
    col += mix(indigo, teal * 0.8, b) * glow * (0.18 + 0.28 * b);

    float2 v = (fc - 0.5 * uRes) / uRes.y;
    col *= 1.0 - 0.55 * smoothstep(0.30, 0.85, length(v * float2(1.25, 0.95)));

    float n = fract(52.9829189 * fract(dot(fc, float2(0.06711056, 0.00583715))));
    col += (n - 0.5) * 0.022;
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""
