package app.kite.launcher.ui.home

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.kite
import app.kite.launcher.system.SystemStats
import app.kite.launcher.ui.fluid.FluidSensors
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
import app.kite.launcher.ui.mascot.anime.rememberBuddy
import app.kite.launcher.ui.mascot.anime.rememberBuddyMotion
import app.kite.launcher.ui.mascot.gooNeck
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Taps on the pet from the home grid (the grid owns the gestures, so it reports taps here). */
object OtterPoke {
    internal val last = mutableLongStateOf(0L)
    fun poke() {
        last.longValue = System.currentTimeMillis()
    }
}

/** What the home-screen buddy is up to. */
private enum class PetMood { Idle, Happy, Sleepy, Charging, Low }

/**
 * The home screen buddy (Mika or Tetsu) standing in a little pool of liquid. Reacts to the phone (nothing leaves
 * it): naps at night (22:00–06:00) or after a couple of quiet minutes, glows and powers up while charging, wilts
 * under 15 %, cheers when a notification arrives and when you tap them. Between all that they fidget: Mika waves
 * and wonders, Tetsu shadow-boxes and flexes. Hops leave the pool on a gooey neck and land with a splash.
 * Transparent-backed; scales to any cell size and only shows its caption when there's room.
 *
 * (The name is historical: the pet used to be an otter. Callers and the saved layout still use it.)
 */
@Composable
fun OtterPet(w: Int, h: Int, textColor: Color, shadow: Shadow?, modifier: Modifier = Modifier, visible: Boolean = true) {
    val context = LocalContext.current
    val view = LocalView.current
    val buddy = rememberBuddy()
    val battery by SystemStats.battery(context).collectAsStateWithLifecycle()
    val arrival by context.kite.notifications.arrival.collectAsStateWithLifecycle()
    val minute by rememberMinuteTicker()
    val poke by OtterPoke.last
    val motion = rememberBuddyMotion()

    // Animation clock: read only while drawing, so the frame loop never recomposes the grid.
    val clock = remember { mutableFloatStateOf(0f) }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val active = visible && resumed.isAtLeast(Lifecycle.State.RESUMED)
    val scene = remember { PetScene() }

    // Re-evaluate the mood while a happy window is open (so it ends on time) and now and then for dozing off.
    val tick = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lastActive = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleResumeEffect(Unit) {
        lastActive.longValue = System.currentTimeMillis()
        tick.longValue = lastActive.longValue
        onPauseOrDispose { }
    }
    LaunchedEffect(arrival, poke) {
        tick.longValue = System.currentTimeMillis()
        repeat(6) {
            delay(1000)
            tick.longValue = System.currentTimeMillis()
        }
    }
    LaunchedEffect(active) {
        while (active) {
            delay(20_000)
            tick.longValue = System.currentTimeMillis()
        }
    }
    val now = tick.longValue
    val hour = remember(minute) { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val night = hour >= 22 || hour < 6
    val pokedFor = (now - poke).takeIf { poke > 0 && it in 0..2200 }
    val arrivedFor = arrival?.let { now - it.time }?.takeIf { it in 0..4000 }
    val low = !battery.charging && battery.percent in 1..14
    val dozing = now - maxOf(lastActive.longValue, poke, arrival?.time ?: 0L) > 120_000
    val mood = when {
        pokedFor != null || arrivedFor != null -> PetMood.Happy
        low -> PetMood.Low
        night || dozing -> PetMood.Sleepy
        battery.charging -> PetMood.Charging
        else -> PetMood.Idle
    }
    val caption = when {
        arrivedFor != null -> if (arrival?.message == true) "New message" else "New notification"
        low -> "Battery low · ${battery.percent}%"
        battery.charging -> if (battery.full || battery.percent >= 100) "Charged · 100%" else "Charging · ${battery.percent}%"
        mood == PetMood.Sleepy && night -> "Asleep"
        else -> ""
    }
    scene.mood = mood
    scene.buddy = buddy
    scene.fromNotification = arrivedFor != null && pokedFor == null

    // Hops: a big one with a giggle when poked, a small happy one when something arrives.
    LaunchedEffect(poke) {
        if (poke > 0 && System.currentTimeMillis() - poke < 1500) {
            lastActive.longValue = poke
            scene.life.hop(clock.floatValue, 1f)
            scene.moodAt = clock.floatValue
            repeat(3) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                delay(85)
            }
        }
    }
    LaunchedEffect(arrival) {
        val a = arrival ?: return@LaunchedEffect
        if (System.currentTimeMillis() - a.time < 3000) {
            scene.life.hop(clock.floatValue, 0.7f)
            scene.pingAt = clock.floatValue
            scene.moodAt = clock.floatValue
        }
    }

    LaunchedEffect(active, motion) {
        if (!active || !motion) return@LaunchedEffect
        val base = clock.floatValue
        val origin = withFrameNanos { it }
        while (true) {
            var t = 0f
            withFrameNanos { t = base + (it - origin) / 1e9f; clock.floatValue = t }
            // Resting buddies breathe, blink and sway: ~30 fps is plenty (napping: ~20). Moves get every frame.
            if (!scene.busy(t)) delay(if (scene.mood == PetMood.Sleepy) 48L else 28L)
        }
    }

    BoxWithConstraints(
        modifier.fillMaxSize().semantics { contentDescription = buddy.label + if (caption.isNotEmpty()) ", $caption" else "" },
        contentAlignment = Alignment.Center,
    ) {
        val showCaption = caption.isNotEmpty() && maxHeight >= 100.dp && maxWidth >= 72.dp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                scene.draw(this, clock.floatValue, battery.charging, FluidSensors.tilt, motion)
            }
            if (showCaption) {
                Text(
                    caption,
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp, shadow = shadow),
                    color = textColor.copy(alpha = textColor.alpha * 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

/** The buddy and their pool. Keeps its paths and brushes, so drawing a frame allocates nothing. */
private class PetScene {
    val life = ChibiLife(seed = 11L)
    private val painter = ChibiPainter()
    private val pose = ChibiPose()
    private val neck = Path()
    private var lastLanding = -10f
    private var wasUp = false

    var mood = PetMood.Idle
    var buddy = Buddy.Mika
    var fromNotification = false
    /** Clock time the current happy moment began. */
    var moodAt = -10f
    /** Clock time of the last notification "ping" (the dot over the buddy's head). */
    var pingAt = -10f

    // Fidgets between moods: one every ~14 s while idle.
    private var fidget: Act? = null
    private var fidgetAt = -10f
    private var nextFidget = 6f
    private var fidgetSeq = 0
    private var lastMood = PetMood.Idle

    private val teal = Color(0xFF22B3A3)
    private val light = lerp(teal, Color.White, 0.45f)
    private val deep = lerp(teal, Color(0xFF0B3F73), 0.5f)
    private val ping = Color(0xFFFF7A59)
    private val poolBrush = Brush.radialGradient(
        0f to deep.copy(alpha = 0.55f), 0.62f to teal.copy(alpha = 0.45f), 0.9f to light.copy(alpha = 0.5f), 1f to light.copy(alpha = 0.0f),
        center = Offset.Zero, radius = 1f,
    )
    private val lipBrush = Brush.verticalGradient(
        0f to teal.copy(alpha = 0f), 0.35f to teal.copy(alpha = 0.45f), 1f to deep.copy(alpha = 0.2f),
        startY = 0f, endY = 1f,
    )
    private var strokePx = -1f
    private var rim = Stroke(2f)
    private var ring = Stroke(1.5f)

    fun busy(t: Float): Boolean = life.busy(t) || fidget != null || t - moodAt < 2.4f || t - pingAt < 3.5f || t - lastLanding < 1.1f

    fun draw(scope: DrawScope, t: Float, charging: Boolean, tilt: Offset, animate: Boolean) = with(scope) {
        val w = size.width
        val h = size.height
        if (w < 4f || h < 4f) return@with
        // Head units: the buddy is ~5.4 units tall with headroom for hops and marks.
        val unit = min(h / 5.6f, w / 3.8f)
        val rx = unit * 1.75f
        val ry = unit * 0.36f
        val cx = w / 2f
        val poolY = h - ry - unit * 0.12f - max(0f, h - 5.8f * unit) * 0.4f
        val sw = max(1.2f, unit * 0.05f)
        if (sw != strokePx) {
            strokePx = sw
            rim = Stroke(sw, cap = StrokeCap.Round)
            ring = Stroke(sw * 0.8f)
        }
        val tx = if (animate) tilt.x.coerceIn(-1f, 1f) else 0f
        val tetsu = buddy == Buddy.Tetsu

        // ---- what they're doing ----
        if (mood != lastMood) {
            lastMood = mood
            fidget = null
            nextFidget = t + 8f
        }
        if (animate && mood == PetMood.Idle && fidget == null && t >= nextFidget) {
            val list = if (tetsu) TetsuFidgets else MikaFidgets
            fidget = list[fidgetSeq % list.size]
            fidgetSeq++
            fidgetAt = t
        }
        if (fidget != null && (t - fidgetAt > 2.6f || mood != PetMood.Idle)) {
            fidget = null
            nextFidget = t + 12f + (fidgetSeq * 5) % 7
        }
        val act = when (mood) {
            PetMood.Happy -> if (fromNotification) Act.Wave else if (tetsu) Act.Flex else Act.Cheer
            PetMood.Sleepy -> Act.Nap
            PetMood.Low -> Act.Nap
            PetMood.Charging -> if (tetsu) Act.Punch else Act.Peace
            PetMood.Idle -> fidget ?: Act.Idle
        }
        val actAt = when {
            mood == PetMood.Happy -> t - moodAt
            fidget != null -> t - fidgetAt
            else -> 3f
        }

        // ---- the buddy's pose (needed first: the pool reacts to hops) ----
        if (pose.buddy != buddy) {
            pose.buddy = buddy
            pose.frame()
            ChibiRig.restChains(pose)
        }
        pose.unit = unit
        pose.anchor = ChibiAnchor.Feet
        pose.x = cx + tx * unit * 0.25f
        pose.y = poolY + unit * 0.08f // stands a little way into the pool
        pose.rotation = tx * 4f
        pose.scaleX = 1f
        pose.scaleY = 1f
        pose.lift = 0f
        ChibiActs.apply(pose, act, if (animate) actAt else 3f, t)
        when (mood) {
            PetMood.Low -> {
                pose.eyes = Eyes.Sleepy
                pose.mark = Mark.Sweat
            }
            PetMood.Charging -> {
                pose.mark = Mark.Bolt
                pose.glow = 0.6f + 0.25f * sin(t * 2.6f)
            }
            PetMood.Happy -> if (fromNotification) pose.mark = Mark.Exclaim else if (!tetsu) pose.mark = Mark.Heart
            else -> Unit
        }
        if (charging && mood != PetMood.Charging) pose.glow = 0.3f
        life.update(pose, t, painter, animate)
        val up = pose.lift > 0.15f
        if (wasUp && !up) lastLanding = t
        wasUp = up

        // ---- pool ----
        withTransform({
            translate(cx, poolY)
            scale(rx, ry, Offset.Zero)
        }) { drawCircle(poolBrush, 1f, Offset.Zero) }
        drawArc(
            Color.White, 196f, 148f, false,
            topLeft = Offset(cx - rx * 0.86f, poolY - ry * 0.86f), size = Size(rx * 1.72f, ry * 1.72f),
            alpha = 0.55f, style = rim,
        )
        if (animate) {
            val idle = (t % 3.6f) / 3.6f
            ripple(cx, poolY, rx, ry, idle, 0.22f)
            val sinceLand = t - lastLanding
            if (sinceLand in 0f..1.1f) ripple(cx, poolY, rx, ry, sinceLand / 1.1f, 0.6f)
        }
        // Gooey neck while their feet leave the pool; it thins and snaps on the way up.
        val lift = pose.lift
        if (lift > 0.02f && lift < 0.75f) {
            val v = 0.55f * (1f - lift / 0.75f)
            val feet = painter.toCanvas(pose, 0f, max(pose.footL[1], pose.footR[1]))
            val r2 = unit * 0.32f
            if (gooNeck(neck, cx, poolY + ry * 0.1f, unit * 0.45f, feet.x, feet.y, r2, v)) drawPath(neck, teal, alpha = 0.9f)
        }

        // ---- the buddy ----
        painter.draw(this, pose)

        // Charging: bubbles rising out of the pool around them.
        if (charging) {
            for (i in 0..3) {
                val ph = ((t / 2f) + i / 4f) % 1f
                val by = poolY - ph * unit * 4f
                val bx = cx + (if (i % 2 == 0) -1f else 1f) * unit * (1.2f + 0.2f * sin(ph * 9f + i))
                val a = (if (ph < 0.15f) ph / 0.15f else 1f - (ph - 0.15f) / 0.85f) * 0.8f
                drawCircle(Color.White, unit * (0.06f + 0.025f * i), Offset(bx, by), alpha = a)
            }
        }

        // Front lip of the pool over their feet, so they stand *in* the water.
        clipRect(cx - rx, poolY, cx + rx, poolY + ry + 2f) {
            withTransform({
                translate(cx, poolY)
                scale(rx * 0.62f, ry, Offset.Zero)
            }) { drawCircle(lipBrush, 1f, Offset.Zero) }
        }
        drawArc(
            Color.White, 20f, 140f, false,
            topLeft = Offset(cx - rx * 0.6f, poolY - ry * 0.8f), size = Size(rx * 1.2f, ry * 1.6f),
            alpha = 0.3f, style = ring,
        )

        // Splash drops thrown up by a landing.
        val sl = t - lastLanding
        if (sl in 0f..0.6f) {
            val q = sl / 0.6f
            for (i in 0..4) {
                val dir = (i - 2) / 2f
                val x = cx + dir * rx * 0.45f + dir * unit * 2.4f * sl
                val y = poolY - unit * (3.6f - kotlin.math.abs(dir) * 1.4f) * sl + 0.5f * unit * 24f * sl * sl
                drawCircle(teal, unit * 0.09f * (1f - q * 0.5f), Offset(x, y), alpha = 1f - q)
            }
        }

        // Notification ping: a dot that pops over their head, then fades.
        val sp = t - pingAt
        if (sp in 0f..3.5f) {
            val pop = 1f + 0.35f * exp(-6f * sp) * sin(14f * sp)
            val a = if (sp < 2.8f) 1f else 1f - (sp - 2.8f) / 0.7f
            val c = painter.toCanvas(pose, -1.25f, -1.3f)
            drawCircle(Color.White, unit * 0.22f * pop, c, alpha = a)
            drawCircle(ping, unit * 0.16f * pop, c, alpha = a)
        }
    }

    private fun DrawScope.ripple(cx: Float, cy: Float, rx: Float, ry: Float, q: Float, strength: Float) {
        val k = 0.4f + q * 0.8f
        val a = strength * (1f - q) * (if (q < 0.1f) q / 0.1f else 1f)
        if (a <= 0.01f) return
        drawOval(Color.White, Offset(cx - rx * k, cy - ry * k), Size(rx * k * 2f, ry * k * 2f), alpha = a, style = ring)
    }

    private companion object {
        val MikaFidgets = arrayOf(Act.Wave, Act.Think, Act.Peace)
        val TetsuFidgets = arrayOf(Act.Punch, Act.Flex, Act.Think)
    }
}
