package app.kite.launcher.ui.setup

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import app.kite.launcher.ui.mascot.anime.Act
import app.kite.launcher.ui.mascot.anime.Buddy
import app.kite.launcher.ui.mascot.anime.ChibiActs
import app.kite.launcher.ui.mascot.anime.ChibiAnchor
import app.kite.launcher.ui.mascot.anime.ChibiLife
import app.kite.launcher.ui.mascot.anime.ChibiPainter
import app.kite.launcher.ui.mascot.anime.ChibiPose
import app.kite.launcher.ui.mascot.anime.ChibiRig
import app.kite.launcher.ui.mascot.anime.Eyes
import app.kite.launcher.ui.mascot.anime.Mark
import app.kite.launcher.ui.mascot.anime.Mouth
import app.kite.launcher.ui.theme.rememberGoogleFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The first thing a new user sees: a title card in the style of an anime opening. Letterbox bars, a light slash
 * that opens onto a summer sky (towering clouds, sun flare, telephone wires, falling petals), a speed-line burst as
 * Mika and Tetsu leap in, then the title slams down with a flash and a shake, the katakana banner drops, and an
 * episode ribbon wipes across: 第1話 — welcome home. Tap to skip ahead; tap again and the scene is cut in two by a
 * sword-slash wipe that opens onto setup.
 *
 * All one Canvas, animated in the draw phase: nothing recomposes per frame.
 */
@Composable
internal fun AnimeCover(onStart: () -> Unit, reduced: Boolean, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 8)
    val display = rememberGoogleFont("Dela Gothic One", "sans-serif-black", FontWeight.Normal)
    val clock = remember { mutableFloatStateOf(if (reduced) INTRO_END else 0f) }
    var exitAt by remember { mutableFloatStateOf(-1f) }
    var skipTo by remember { mutableFloatStateOf(-1f) }
    var started by remember { mutableStateOf(false) }
    // Downloadable fonts arrive a moment after first frame: re-measure the titles when they might have.
    var fontTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(400); fontTick++
        kotlinx.coroutines.delay(1200); fontTick++
    }
    val scene = remember { CoverScene() }
    // Keep "Tap to start" above the navigation bar or a tablet's taskbar.
    scene.bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density).toFloat()
    // Unfolded like a book: keep the pill off the fold, centred on the right-hand half.
    scene.foldRight = app.kite.launcher.ui.adaptive.LocalWindowLayout.current.bookFold?.takeIf { it.separating || it.halfOpened }?.right?.toFloat() ?: 0f
    LaunchedEffect(reduced) {
        var base = clock.floatValue
        var origin = withFrameNanos { it }
        var slammed = false
        while (true) {
            withFrameNanos { now ->
                if (skipTo >= 0f) {
                    base = skipTo
                    origin = now
                    skipTo = -1f
                }
                clock.floatValue = base + (now - origin) / 1e9f
            }
            val t = clock.floatValue
            if (!slammed && t >= SLAM) {
                slammed = true
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            }
            if (exitAt >= 0f && t - exitAt > EXIT_LEN && !started) {
                started = true
                onStart()
            }
        }
    }
    val texts = remember(display, fontTick, density.density) { CoverTexts.measure(measurer, display, density.density) }

    Box(
        modifier
            .fillMaxSize()
            .semantics {
                contentDescription = "Fluid AI. Episode 1, welcome home. Tap to start."
                onClick("Start") {
                    if (exitAt < 0f) exitAt = clock.floatValue
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    val t = clock.floatValue
                    when {
                        exitAt >= 0f -> Unit
                        t < INTRO_END -> skipTo = INTRO_END
                        else -> {
                            exitAt = t
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            scene.draw(this, clock.floatValue, exitAt, texts, !reduced)
        }
    }
}

private const val SLAM = 1.3f
private const val INTRO_END = 2.4f
private const val EXIT_LEN = 0.62f

/** The cover's text, measured once per font/size and drawn every frame from the cached layouts. */
private class CoverTexts(
    val title: TextLayoutResult,
    val kana: List<TextLayoutResult>,
    val episode: TextLayoutResult,
    val episodeEn: TextLayoutResult,
    val tap: TextLayoutResult,
    val tagline: TextLayoutResult,
) {
    companion object {
        fun measure(m: TextMeasurer, display: FontFamily, density: Float): CoverTexts {
            val title = m.measure("FLUID AI", TextStyle(fontFamily = display, fontSize = 64.sp, letterSpacing = 1.sp), constraints = Constraints())
            val kana = "フルイド・エーアイ".map {
                m.measure(it.toString(), TextStyle(fontFamily = display, fontSize = 24.sp, color = Color.White))
            }
            val episode = m.measure("第1話「ようこそ、新しいホームへ」", TextStyle(fontFamily = display, fontSize = 17.sp, color = Color.White))
            val episodeEn = m.measure("EPISODE 01 — WELCOME HOME", TextStyle(fontWeight = FontWeight.Black, fontSize = 11.sp, letterSpacing = 3.sp, color = Color.White))
            val tap = m.measure("TAP TO START", TextStyle(fontWeight = FontWeight.Black, fontSize = 16.sp, letterSpacing = 6.sp))
            val tagline = m.measure("a home screen with a little life in it", TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.5.sp, color = Color.White))
            return CoverTexts(title, kana, episode, episodeEn, tap, tagline)
        }
    }
}

/** Everything on the cover. Plain fields and reused paths: drawing a frame allocates (almost) nothing. */
private class CoverScene {
    /** Height (px) of the navigation bar / taskbar along the bottom edge. */
    var bottomInset = 0f
    /** Right edge (px) of a vertical fold, or 0 when there is none. */
    var foldRight = 0f
    private val painter = ChibiPainter()
    private val mika = ChibiPose().apply { buddy = Buddy.Mika; frame(); ChibiRig.restChains(this) }
    private val tetsu = ChibiPose().apply { buddy = Buddy.Tetsu; frame(); ChibiRig.restChains(this) }
    private val mikaLife = ChibiLife(seed = 31L)
    private val tetsuLife = ChibiLife(seed = 47L)
    private val path = Path()
    private val cut = Path()
    private var wire = Stroke(2.2f, cap = StrokeCap.Round)
    private val outline = Stroke(10f, join = StrokeJoin.Round)

    private val skyTop = Color(0xFF2A62D8)
    private val skyMid = Color(0xFF5FA4F2)
    private val skyLow = Color(0xFFD3ECFF)
    private val cloudShade = Color(0xFFB9D2EE)
    private val cloudDeep = Color(0xFF9DBBE0)
    private val city = Color(0xFF8DB0DD)
    private val pole = Color(0xFF1B2747)
    private val navy = Color(0xFF13204A)
    private val red = Color(0xFFE6283C)
    private val pink = Color(0xFFFF3D7F)
    private val petal = Color(0xFFFFC3D8)
    private val petalLight = Color(0xFFFFE6EF)

    // Petals: fixed pseudo-random seeds (x, phase, speed, size).
    private val petals = FloatArray(40 * 4).also {
        var s = 1234567L
        fun rnd(): Float {
            s = (s * 6364136223846793005L + 1442695040888963407L)
            return ((s ushr 33) and 0xFFFFFF).toFloat() / 0xFFFFFF.toFloat()
        }
        for (i in 0 until 40) {
            it[i * 4] = rnd()
            it[i * 4 + 1] = rnd()
            it[i * 4 + 2] = 0.06f + rnd() * 0.08f
            it[i * 4 + 3] = 0.6f + rnd() * 0.8f
        }
    }

    fun draw(scope: DrawScope, t: Float, exitAt: Float, texts: CoverTexts, animate: Boolean) = with(scope) {
        val w = size.width
        val h = size.height
        val e = if (exitAt >= 0f) ((t - exitAt) / EXIT_LEN).coerceIn(0f, 1f) else 0f
        if (e <= 0f) {
            scene(t, texts, animate, 0f)
        } else {
            // Sword-slash wipe: a bright cut runs corner to corner, then the two halves slide apart.
            val k = ease(((e - 0.22f) / 0.78f).coerceIn(0f, 1f))
            val dx = w * 0.9f * k
            val dy = h * 0.35f * k
            cut.reset()
            cut.moveTo(0f, 0f); cut.lineTo(w, 0f); cut.lineTo(w, h * 0.38f); cut.lineTo(0f, h * 0.62f); cut.close()
            clipPath(cut) { withTransform({ translate(-dx, -dy) }) { scene(t, texts, animate, e) } }
            cut.reset()
            cut.moveTo(0f, h * 0.62f); cut.lineTo(w, h * 0.38f); cut.lineTo(w, h); cut.lineTo(0f, h); cut.close()
            clipPath(cut) { withTransform({ translate(dx, dy) }) { scene(t, texts, animate, e) } }
            // The blade's flash along the cut.
            val flash = if (e < 0.22f) e / 0.22f else 1f - (e - 0.22f) / 0.5f
            if (flash > 0f) {
                val run = min(1f, e / 0.18f)
                drawLine(Color.White, Offset(0f, h * 0.62f), Offset(w * run, h * 0.62f - h * 0.24f * run), strokeWidth = 10f + 30f * flash, alpha = flash.coerceIn(0f, 1f), cap = StrokeCap.Round)
            }
        }
    }

    private fun DrawScope.scene(t: Float, texts: CoverTexts, animate: Boolean, exit: Float) {
        val w = size.width
        val h = size.height
        val dp = density
        // Screen shake after the title slam.
        val sh = t - SLAM
        val shake = if (animate && sh in 0f..0.35f) (1f - sh / 0.35f) * 9f * dp else 0f
        withTransform({ translate(sin(t * 90f) * shake, cos(t * 77f) * shake * 0.6f) }) {
            // ---- sky, opened by a light slit ----
            val open = ease(((t - 0.2f) / 0.45f).coerceIn(0f, 1f))
            drawRect(Color.Black)
            val half = h * 0.5f * open
            clipRectSafe(0f, h / 2f - half, w, h / 2f + half) {
                sky(t, w, h, animate)
                // Speed-line burst behind the characters as they leap in.
                val burst = when {
                    t < 0.55f -> 0f
                    t < 0.8f -> (t - 0.55f) / 0.25f
                    t < 1.7f -> 1f - (t - 0.8f) / 0.9f * 0.85f
                    else -> 0.15f
                }
                if (burst > 0.01f) speedLines(w / 2f, h * 0.62f, max(w, h), t, burst)
                buddies(t, w, h, animate)
                titles(t, w, h, texts, animate)
            }
            // The opening light slit.
            if (t < 0.7f) {
                val run = ease((t / 0.25f).coerceIn(0f, 1f))
                val a = (1f - ((t - 0.25f) / 0.45f).coerceIn(0f, 1f))
                drawLine(Color.White, Offset(w * 0.5f - w * 0.6f * run, h / 2f), Offset(w * 0.5f + w * 0.6f * run, h / 2f), strokeWidth = 4f * dp + half * 0.15f, alpha = a)
            }
            // Flash frame on the slam.
            if (animate && sh in 0f..0.22f) drawRect(Color.White, alpha = (1f - sh / 0.22f) * 0.85f)
            // Cinematic letterbox, retracting once the title has landed.
            val lb = h * 0.085f * (1f - ease(((t - 1.9f) / 0.6f).coerceIn(0f, 1f)))
            if (lb > 0.5f) {
                drawRect(Color.Black, Offset.Zero, Size(w, lb))
                drawRect(Color.Black, Offset(0f, h - lb), Size(w, lb))
            }
        }
    }

    private fun DrawScope.clipRectSafe(l: Float, top: Float, r: Float, b: Float, block: DrawScope.() -> Unit) {
        if (b - top < 0.5f) return
        clipRect(l, top, r, b) { block() }
    }

    // ---- background --------------------------------------------------------------------------------

    private fun DrawScope.sky(t: Float, w: Float, h: Float, animate: Boolean) {
        val dp = density
        drawRect(Brush.verticalGradient(0f to skyTop, 0.42f to skyMid, 0.78f to skyLow, 1f to Color.White))
        // Sun and lens flare, top right.
        val sun = Offset(w * 0.82f, h * 0.14f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), Color(0x66FFF6D0), Color.Transparent), sun, w * 0.42f), w * 0.42f, sun)
        for (i in 0..5) {
            val a = (t * 0.06f + i / 6f) * 2f * PI.toFloat()
            val len = w * (0.5f + 0.15f * sin(t * 0.7f + i))
            path.reset()
            path.moveTo(sun.x, sun.y)
            path.lineTo(sun.x + cos(a - 0.05f) * len, sun.y + sin(a - 0.05f) * len)
            path.lineTo(sun.x + cos(a + 0.05f) * len, sun.y + sin(a + 0.05f) * len)
            path.close()
            drawPath(path, Color.White, alpha = 0.12f)
        }
        val flareDir = Offset(-w * 0.55f, h * 0.38f)
        for ((f, r) in FLARES) {
            drawCircle(Color.White, r * w, Offset(sun.x + flareDir.x * f, sun.y + flareDir.y * f), alpha = 0.16f)
        }
        // Towering cumulus, drifting slowly.
        val drift = if (animate) (t * 6f * dp) else 0f
        cloud(w * 0.14f - drift * 0.5f, h * 0.62f, w * 0.34f)
        cloud(w * 0.78f - drift * 0.35f, h * 0.68f, w * 0.42f)
        cloud(w * 0.42f - drift * 0.2f, h * 0.76f, w * 0.5f)
        // Hazy city along the bottom.
        var x = -w * 0.02f
        var i = 0
        while (x < w) {
            val bw = w * (0.05f + (i * 37 % 7) * 0.012f)
            val bh = h * (0.05f + (i * 53 % 9) * 0.012f)
            drawRect(city, Offset(x, h * 0.9f - bh), Size(bw - 2f * dp, bh + h * 0.1f), alpha = 0.75f)
            x += bw
            i++
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f)), startY = h * 0.8f, endY = h), Offset(0f, h * 0.8f), Size(w, h * 0.2f))
        // Telephone pole and sagging wires: the most anime thing a sky can have.
        val px = w * 0.08f
        val top = h * 0.47f
        drawRect(pole, Offset(px - 5f * dp, top), Size(10f * dp, h - top))
        for (k in 0..1) {
            val by = top + 6f * dp + k * 18f * dp
            drawRect(pole, Offset(px - 34f * dp, by), Size(68f * dp, 5f * dp))
        }
        if (wire.width != 1.6f * dp) wire = Stroke(1.6f * dp, cap = StrokeCap.Round)
        for (k in 0..2) {
            val y0 = top + 8f * dp + k * 9f * dp
            path.reset()
            path.moveTo(px + 30f * dp - k * 25f * dp, y0)
            path.quadraticTo(w * 0.55f, y0 + h * (0.07f + k * 0.015f), w * 1.1f, y0 - h * 0.05f + k * 12f * dp)
            drawPath(path, pole, alpha = 0.85f, style = wire)
        }
        // Petals blowing across.
        petals(t, w, h, animate)
    }

    private fun DrawScope.cloud(cx: Float, cy: Float, s: Float) {
        // Shaded base first, then the sunlit puffs on top, slightly up and right.
        for (j in CLOUD.indices step 3) {
            drawCircle(cloudDeep, CLOUD[j + 2] * s, Offset(cx + CLOUD[j] * s, cy + CLOUD[j + 1] * s + s * 0.08f))
        }
        for (j in CLOUD.indices step 3) {
            drawCircle(cloudShade, CLOUD[j + 2] * s * 0.98f, Offset(cx + CLOUD[j] * s + s * 0.02f, cy + CLOUD[j + 1] * s + s * 0.03f))
        }
        for (j in CLOUD.indices step 3) {
            drawCircle(Color.White, CLOUD[j + 2] * s * 0.86f, Offset(cx + CLOUD[j] * s + s * 0.05f, cy + CLOUD[j + 1] * s - s * 0.02f))
        }
    }

    private fun DrawScope.petals(t: Float, w: Float, h: Float, animate: Boolean) {
        val dp = density
        for (i in 0 until 40) {
            val bx = petals[i * 4]
            val ph = petals[i * 4 + 1]
            val sp = petals[i * 4 + 2]
            val sz = petals[i * 4 + 3] * 7f * dp
            val f = if (animate) (ph + t * sp) % 1f else ph
            val x = ((bx + f * 0.45f + 0.04f * sin(t * 1.3f + i)) % 1.1f) * w - w * 0.05f
            val y = f * h * 1.1f - h * 0.05f
            val rot = (t * 90f * (if (i % 2 == 0) 1f else -1f) + i * 40f)
            val flip = cos(t * 2.5f + i)
            withTransform({
                rotate(rot, Offset(x, y))
                scale(1f, 0.35f + 0.65f * abs(flip), Offset(x, y))
            }) {
                path.reset()
                path.moveTo(x, y - sz)
                path.quadraticTo(x + sz * 0.9f, y - sz * 0.2f, x, y + sz)
                path.quadraticTo(x - sz * 0.9f, y - sz * 0.2f, x, y - sz)
                path.close()
                drawPath(path, if (i % 3 == 0) petalLight else petal, alpha = 0.92f)
            }
        }
    }

    private fun DrawScope.speedLines(cx: Float, cy: Float, r: Float, t: Float, a: Float) {
        for (i in 0 until 48) {
            val ang = i / 48f * 2f * PI.toFloat() + (i % 3) * 0.03f
            val jitter = ((i * 73 + (t * 30f).toInt() * 31) % 17) / 17f
            val inner = r * (0.28f + 0.12f * jitter)
            path.reset()
            path.moveTo(cx + cos(ang - 0.012f) * r, cy + sin(ang - 0.012f) * r)
            path.lineTo(cx + cos(ang) * inner, cy + sin(ang) * inner)
            path.lineTo(cx + cos(ang + 0.012f) * r, cy + sin(ang + 0.012f) * r)
            path.close()
            drawPath(path, Color.White, alpha = a * 0.75f)
        }
    }

    // ---- characters ---------------------------------------------------------------------------------

    private fun DrawScope.buddies(t: Float, w: Float, h: Float, animate: Boolean) {
        val unit = min(w / 8.2f, h / 15f)
        val groundY = h * 0.9f
        // They leap in from either side, smear while fast, and land with a squash.
        val inT = ((t - 0.6f) / 0.5f).coerceIn(0f, 1f)
        val k = easeOutBack(inT)
        val speed = if (inT in 0.01f..0.6f) 1f - inT / 0.6f else 0f
        place(mika, unit, w * 0.31f - (1f - k) * w * 0.8f, groundY, -4f, speed)
        place(tetsu, unit, w * 0.69f + (1f - k) * w * 0.8f, groundY, 4f, speed)
        val since = t - 1.1f
        ChibiActs.apply(mika, if (since < 0f) Act.Surprise else Act.Peace, max(0f, since), t)
        ChibiActs.apply(tetsu, if (since < 0f) Act.Surprise else Act.Flex, max(0f, since), t)
        // Land: a quick squash.
        if (since in 0f..0.3f) {
            val s = sin(since / 0.3f * PI.toFloat()) * 0.12f
            for (p in arrayOf(mika, tetsu)) { p.scaleY *= 1f - s; p.scaleX *= 1f + s * 0.7f }
        }
        if (since < 0f) {
            mika.lift = 1.2f * sin(inT * PI.toFloat())
            tetsu.lift = 1.2f * sin(inT * PI.toFloat())
            mika.mark = Mark.None
            tetsu.mark = Mark.None
        }
        // After the slam: Mika winks at you, Tetsu grins.
        if (t > SLAM + 0.2f) {
            tetsu.eyes = Eyes.Sparkle
            tetsu.mouth = Mouth.Grin
        }
        mika.turn += 0.25f
        tetsu.turn -= 0.25f
        mikaLife.update(mika, t, painter, animate)
        tetsuLife.update(tetsu, t, painter, animate)
        // Back-to-back: Tetsu a touch behind.
        painter.draw(this, tetsu)
        painter.draw(this, mika)
    }

    private fun place(p: ChibiPose, unit: Float, x: Float, y: Float, rot: Float, smear: Float) {
        p.unit = unit
        p.anchor = ChibiAnchor.Feet
        p.x = x
        p.y = y
        p.rotation = rot * (1f + smear * 2f)
        p.scaleX = 1f + smear * 0.35f
        p.scaleY = 1f - smear * 0.15f
        p.lift = 0f
    }

    // ---- titles -------------------------------------------------------------------------------------

    private fun DrawScope.titles(t: Float, w: Float, h: Float, tx: CoverTexts, animate: Boolean) {
        val dp = density
        // FLUID AI: slams down from huge, overshoots, settles. Italic by skewing the canvas.
        val st = t - (SLAM - 0.18f)
        if (st > 0f) {
            val k = (st / 0.3f).coerceIn(0f, 1f)
            val scale = 1f + (1f - easeOutBack(k)) * 1.6f
            val tw = tx.title.size.width.toFloat()
            val th = tx.title.size.height.toFloat()
            val fit = min(1f, w * 0.86f / tw)
            val cx = w / 2f
            val cy = h * 0.2f
            withTransform({
                translate(cx, cy)
                scale(scale * fit, scale * fit, Offset.Zero)
            }) {
                drawContext.canvas.save()
                drawContext.canvas.skew(-0.2f, 0f)
                val o = Offset(-tw / 2f, -th / 2f)
                drawText(tx.title, color = pink, topLeft = o + Offset(6f * dp, 6f * dp), alpha = k, drawStyle = Fill)
                drawText(tx.title, color = navy, topLeft = o, alpha = k, drawStyle = outline)
                drawText(
                    tx.title,
                    brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFDDF6FF), Color(0xFF9FE7FF)), startY = o.y, endY = o.y + th),
                    topLeft = o, alpha = k, drawStyle = Fill,
                )
                drawContext.canvas.restore()
            }
            // Tagline under the title.
            val ta = ((t - SLAM - 0.4f) / 0.4f).coerceIn(0f, 1f)
            if (ta > 0f) {
                val lw = tx.tagline.size.width.toFloat()
                val o = Offset(cx - lw / 2f, cy + th * fit * 0.55f + (1f - ta) * 10f * dp)
                drawText(tx.tagline, color = navy, topLeft = o + Offset(1.5f * dp, 1.5f * dp), alpha = ta * 0.6f, drawStyle = Fill)
                drawText(tx.tagline, topLeft = o, alpha = ta, drawStyle = Fill)
            }
        }
        // Katakana banner drops down the right edge.
        val kt = ((t - SLAM - 0.15f) / 0.45f).coerceIn(0f, 1f)
        if (kt > 0f) {
            val k = easeOutBack(kt)
            val bw = 40f * dp
            var bh = 12f * dp
            for (c in tx.kana) bh += c.size.height * 0.92f
            val bx = w - bw - 14f * dp
            val by = h * 0.28f - (1f - k) * (bh + h * 0.3f)
            drawRect(navy, Offset(bx + 4f * dp, by + 4f * dp), Size(bw, bh))
            drawRect(red, Offset(bx, by), Size(bw, bh))
            var y = by + 6f * dp
            for (c in tx.kana) {
                drawText(c, topLeft = Offset(bx + (bw - c.size.width) / 2f, y), drawStyle = Fill)
                y += c.size.height * 0.92f
            }
        }
        // Episode ribbon wipes in from the left.
        val et = ((t - SLAM - 0.4f) / 0.5f).coerceIn(0f, 1f)
        if (et > 0f) {
            val k = ease(et)
            val rh = tx.episode.size.height + tx.episodeEn.size.height + 18f * dp
            val ry = h * 0.36f
            val rw = max(tx.episode.size.width, tx.episodeEn.size.width) + 56f * dp
            path.reset()
            path.moveTo(-10f, ry)
            path.lineTo(rw * k, ry)
            path.lineTo(rw * k - 22f * dp, ry + rh)
            path.lineTo(-10f, ry + rh)
            path.close()
            drawPath(path, navy, alpha = 0.92f)
            drawRect(red, Offset(0f, ry - 4f * dp), Size(rw * k, 4f * dp))
            clipPath(path) {
                drawText(tx.episode, topLeft = Offset(20f * dp, ry + 7f * dp), drawStyle = Fill)
                drawText(tx.episodeEn, topLeft = Offset(22f * dp, ry + 9f * dp + tx.episode.size.height), alpha = 0.8f, drawStyle = Fill)
            }
        }
        // TAP TO START, pulsing.
        val pt = ((t - INTRO_END + 0.3f) / 0.4f).coerceIn(0f, 1f)
        if (pt > 0f) {
            val pulse = if (animate) 0.65f + 0.35f * (0.5f + 0.5f * sin((t - INTRO_END) * 4f)) else 1f
            val lw = tx.tap.size.width.toFloat()
            val cx = if (foldRight > 0f && foldRight < w - lw) (foldRight + w) / 2f else w / 2f
            val o = Offset(cx - lw / 2f, minOf(h * 0.945f, h - bottomInset - 18f * dp) - tx.tap.size.height)
            val padX = 22f * dp
            val padY = 10f * dp
            drawRoundRect(
                navy, Offset(o.x - padX, o.y - padY), Size(lw + padX * 2f, tx.tap.size.height + padY * 2f),
                androidx.compose.ui.geometry.CornerRadius(999f), alpha = pt * 0.88f,
            )
            drawText(tx.tap, color = Color.White, topLeft = o, alpha = pt * pulse, drawStyle = Fill)
        }
    }

    private fun ease(x: Float): Float {
        val q = x.coerceIn(0f, 1f)
        return 1f - (1f - q) * (1f - q) * (1f - q)
    }

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val q = x - 1f
        return 1f + c3 * q * q * q + c1 * q * q
    }

    private companion object {
        /** Lens flare: (distance along the flare line, radius as a fraction of the width). */
        val FLARES = listOf(0.35f to 0.025f, 0.55f to 0.05f, 0.7f to 0.018f, 1.0f to 0.07f)
        /** A cumulus as (x, y, r) puffs in units of its size. */
        val CLOUD = floatArrayOf(
            -0.42f, 0.05f, 0.2f, -0.2f, -0.12f, 0.27f, 0.05f, -0.28f, 0.3f, 0.3f, -0.1f, 0.25f, 0.5f, 0.06f, 0.18f,
            -0.05f, 0.1f, 0.3f, 0.25f, 0.12f, 0.24f, -0.3f, 0.16f, 0.2f,
        )
    }
}
