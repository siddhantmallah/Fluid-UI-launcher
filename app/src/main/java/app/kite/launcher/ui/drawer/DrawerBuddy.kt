package app.kite.launcher.ui.drawer

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kite.launcher.ui.mascot.anime.Buddy
import app.kite.launcher.ui.mascot.anime.ChibiAnchor
import app.kite.launcher.ui.mascot.anime.ChibiLife
import app.kite.launcher.ui.mascot.anime.ChibiPainter
import app.kite.launcher.ui.mascot.anime.ChibiPose
import app.kite.launcher.ui.mascot.anime.ChibiRig
import app.kite.launcher.ui.mascot.anime.Eyes
import app.kite.launcher.ui.mascot.anime.Hand
import app.kite.launcher.ui.mascot.anime.Mark
import app.kite.launcher.ui.mascot.anime.Mouth
import app.kite.launcher.ui.mascot.anime.rememberBuddy
import app.kite.launcher.ui.mascot.anime.rememberBuddyMotion
import app.kite.launcher.ui.mascot.anime.rememberDrawerBuddy
import app.kite.launcher.ui.mascot.gooNeck
import kotlin.math.atan2
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Extra room the drawer header keeps at the top while the buddy hangs there, so it never covers tabs or apps. */
internal val DrawerBuddyBand = 78.dp

/**
 * What the drawer tells the buddy: how far the list scrolled since the last frame and where the finger is. Plain fields,
 * written from input callbacks and read once per frame by [DrawerBuddy]; nothing here triggers recomposition.
 */
internal object DrawerBuddyBus {
    /** Scroll consumed by the app list since the buddy last looked (nested-scroll sign: negative = finger moving up). */
    var scroll = 0f
    var fingerX = 0f
    var fingerY = 0f
    var fingerDown = false
    /** Uptime (ms) of the last touch anywhere in the drawer. */
    var touchAt = 0L
    /** The drawer's layout, to turn its touches into window coordinates. */
    var drawerCoords: LayoutCoordinates? = null

    /** Observes the list's scrolling without consuming any of it. */
    val scrollObserver = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            scroll += consumed.y
            return Offset.Zero
        }
    }
}

/** Reports every touch in the drawer to the buddy (window coordinates), without consuming anything. */
internal fun Modifier.drawerBuddyTouches(): Modifier =
    this
        .onPlaced { DrawerBuddyBus.drawerCoords = it }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull() ?: continue
                    val at = DrawerBuddyBus.drawerCoords?.takeIf { it.isAttached }?.localToWindow(c.position) ?: c.position
                    DrawerBuddyBus.fingerX = at.x
                    DrawerBuddyBus.fingerY = at.y
                    DrawerBuddyBus.fingerDown = c.pressed
                    DrawerBuddyBus.touchAt = c.uptimeMillis
                }
            }
        }

/**
 * The drawer buddy (Mika or Tetsu, whichever you picked). When the app drawer opens, the camera hole wells up with
 * liquid and the buddy drops out of it, catching the lens with both hands, and hangs there. Scroll and they swing;
 * swing hard enough and they loop right over the camera (and come out dizzy). They watch your finger, kick their
 * legs, and now and then do something with the camera: wave, pose for a selfie (with a flash), polish the lens,
 * do pull-ups up to it, flex. Leave them alone and they doze off. Tap for a reaction, long-press to wave, or grab
 * them: their arms stretch like taffy and spring back when you let go. Closing the drawer slurps them back in.
 *
 * Draws only while the drawer is showing, takes touches only on the buddy's own body, and can be turned off in
 * Settings ([app.kite.launcher.ui.mascot.anime.BuddySettings]).
 */
@Composable
fun DrawerBuddy(controller: DrawerController, modifier: Modifier = Modifier) {
    val enabled = rememberDrawerBuddy()
    val buddy = rememberBuddy()
    val visible by remember { derivedStateOf { controller.progress > 0f } }
    if (!enabled || !visible) return

    val view = LocalView.current
    val density = LocalDensity.current
    val motion = rememberBuddyMotion()
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val active = resumed.isAtLeast(Lifecycle.State.RESUMED)
    val statusTop = WindowInsets.statusBars.getTop(density)
    val feel = remember { BuddyFeel(view.context) }
    val sim = remember { BuddySim(feel, density.density) }
    sim.buddy = buddy
    DisposableEffect(feel) { onDispose { feel.release() } }
    val clock = remember { mutableFloatStateOf(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableFloatStateOf(0f) }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(active, motion) {
        if (!active || !motion) return@LaunchedEffect
        val base = clock.floatValue
        val start = withFrameNanos { it }
        while (true) {
            var t = 0f
            withFrameNanos { t = base + (it - start) / 1e9f; clock.floatValue = t }
            if (sim.calm) delay(26)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                rootCoords = it
                origin = it.positionInWindow()
                width = it.size.width.toFloat()
            },
    ) {
        val px = density.density
        val lens = remember(origin, width, statusTop) { findBuddyLens(view, origin, width, statusTop, px) }
        Canvas(Modifier.fillMaxSize()) {
            sim.frame(this, clock.floatValue, controller.progress, lens, statusTop.toFloat(), px, motion, origin)
        }
        // Touch target that follows the buddy's body; the rest of the screen stays the drawer's.
        val hit = 60.dp
        val hitPx = with(density) { hit.toPx() }
        val boxCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Box(
            Modifier
                .offset {
                    clock.floatValue // re-place every frame
                    IntOffset((sim.bodyX - hitPx / 2).roundToInt(), (sim.bodyY - hitPx / 2).roundToInt())
                }
                .size(hit)
                .onPlaced { boxCoords[0] = it }
                .semantics {
                    contentDescription = buddy.label
                    onClick("Say hi") { sim.tap(clock.floatValue); true }
                    onLongClick("Wave") { sim.wave(clock.floatValue); true }
                }
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    val longMs = viewConfiguration.longPressTimeoutMillis
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (sim.bodyScale < 0.6f) return@awaitEachGesture
                        down.consume()
                        feel.warm()
                        var dragging = false
                        var longFired = false
                        val startPos = down.position
                        val startTime = down.uptimeMillis
                        while (true) {
                            val wait = if (dragging || longFired) Long.MAX_VALUE else (longMs - (down.uptimeMillis - startTime)).coerceAtLeast(1L)
                            val ev = withTimeoutOrNull(wait) { awaitPointerEvent() }
                            if (ev == null) {
                                if (!dragging && !longFired) {
                                    longFired = true
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    sim.wave(clock.floatValue)
                                }
                                continue
                            }
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                if (!dragging && !longFired) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    sim.tap(clock.floatValue)
                                }
                                break
                            }
                            if (!dragging && !longFired && (ch.position - startPos).getDistance() > slop) dragging = true
                            if (dragging) {
                                ch.consume()
                                // The box moves with the buddy, so map the finger into the overlay through the placed layouts.
                                val root = rootCoords
                                val box = boxCoords[0]
                                if (root != null && box != null && root.isAttached && box.isAttached) {
                                    val p = root.localPositionOf(box, ch.position)
                                    sim.dragTo(p.x, p.y, clock.floatValue)
                                }
                            }
                        }
                        sim.release(clock.floatValue)
                    }
                },
        )
    }
}

/** Where the front camera sits, in overlay pixels. */
internal class BuddyLens(val x: Float, val y: Float, val r: Float)

/** Finds the punch-hole (or notch) camera like the charging animation does; without one, the top middle. */
private fun findBuddyLens(view: android.view.View, origin: Offset, width: Float, statusTop: Int, density: Float): BuddyLens {
    if (Build.VERSION.SDK_INT >= 28) {
        val rects = view.rootWindowInsets?.displayCutout?.boundingRects.orEmpty()
        val top = rects.filter { it.top <= 4 && it.width() > 0 }.minByOrNull { abs(it.exactCenterX() - origin.x - width / 2) }
        if (top != null) {
            val r = min(top.width(), top.height()) / 2f
            val cy = if (top.width() > top.height() * 1.6f) top.bottom - r else top.exactCenterY()
            return BuddyLens(top.exactCenterX() - origin.x, cy - origin.y, r.coerceAtMost(28f * density))
        }
    }
    return BuddyLens(width / 2, statusTop / 2f - origin.y.coerceAtMost(0f), 5f * density)
}

/** Camera tricks, in the order each buddy cycles through them. */
private enum class Trick { Wave, Selfie, Polish, PullUps, Flex, Loop }

private val MikaTricks = arrayOf(Trick.Wave, Trick.Selfie, Trick.PullUps, Trick.Polish, Trick.Loop)
private val TetsuTricks = arrayOf(Trick.PullUps, Trick.Flex, Trick.Wave, Trick.Loop, Trick.Selfie)

/**
 * The buddy on the lens: a damped pendulum (angle around the camera, free to loop all the way round) on stretchy
 * arms (a spring on the hang length), fed by the drawer's scrolling, the finger and the buddy's own tricks.
 * Plain fields; one instance per drawer; nothing allocates per frame.
 */
private class BuddySim(private val feel: BuddyFeel, density: Float) {
    var buddy = Buddy.Mika
    private val painter = ChibiPainter()
    private val life = ChibiLife(seed = 23L)
    private val pose = ChibiPose()
    private val neck = Path()
    private val star = Path()
    private var ringStroke = Stroke(3f)
    private var strokeDensity = -1f

    private val goo = Color(0xFF22B3A3)
    private val gooLight = Color(0xFF9BEFE4)

    // Pendulum (radians, 0 = hanging straight down, positive = body to the right) and arm length (head units).
    private var angle = 0f
    private var spin = 0f
    private var hang = 0f
    private var hangV = 0f
    private var lastT = -1f
    private var scrollV = 0f
    /** The angle the current swing is measured from; moves on by a full turn each time they go over the top. */
    private var lapFrom = 0f
    private var dizzyUntil = -1f

    // Opening / closing
    private var opened = false
    private var openAt = 0f

    // Reactions and tricks
    private var tapAt = -10f
    private var tapCount = 0
    private var waveUntil = -1f
    private var lastActivity = 0f
    private var nextTrick = 8f
    private var trick: Trick? = null
    private var trickAt = -10f
    private var trickSeq = 0
    private var flashAt = -10f
    private var sparkleAt = -10f

    // Dragging
    private var dragging = false
    private var dragX = 0f
    private var dragY = 0f
    private var releasedAt = -10f
    private val circles = CircleCounter(7f * density)
    private var circled = false // the finger has just gone round once
    private var notch = 0
    private var lapAt = -10f
    private var laps = 0 // circles without a pause

    /** Body centre and size, for the touch target. */
    var bodyX = -1000f
        private set
    var bodyY = -1000f
        private set
    var bodyScale = 0f
        private set

    /** True when nothing is moving much, so the frame loop can relax. */
    var calm = false
        private set

    private val restHang = 1.5f
    private val up = Offset(0f, -1f)
    private val TAU = (2.0 * PI).toFloat()

    fun tap(t: Float) {
        tapCount = if (t - tapAt < 2.5f) tapCount + 1 else 1
        tapAt = t
        lastActivity = t
        trick = null
        // A little bounce up the arms and a kick.
        hangV -= 7f
        spin += if (angle >= 0f) -1.2f else 1.2f
        life.hop(t, 0.35f)
    }

    fun wave(t: Float) {
        waveUntil = t + 2.4f
        lastActivity = t
        trick = null
    }

    fun dragTo(x: Float, y: Float, t: Float) {
        if (!dragging) {
            circles.reset()
            notch = stretchNotch()
        }
        dragging = true
        if (circles.move(x, y)) circled = true
        dragX = x
        dragY = y
        lastActivity = t
        trick = null
    }

    fun release(t: Float) {
        if (dragging) {
            releasedAt = t
            val s = stretched()
            if (s > 0.06f) feel.snap(s, buddy)
            lapFrom = (angle / TAU).roundToInt() * TAU
        }
        dragging = false
    }

    /** How far the arms are pulled past where they hang by themselves, 0..1. */
    private fun stretched(): Float = ((hang - restHang) / 3.2f).coerceIn(0f, 1f)

    private fun stretchNotch(): Int = (stretched() * 10f).toInt()

    private fun lap(t: Float, byHand: Boolean) {
        laps = if (t - lapAt < 2.5f) laps + 1 else 1
        lapAt = t
        dizzyUntil = t + 2.2f
        sparkleAt = t
        // Their own loops and the ones from scrolling stay quiet; only what you do to them by hand makes noise.
        if (byHand) feel.circle(laps, buddy)
    }

    fun frame(scope: DrawScope, t: Float, progress: Float, lens: BuddyLens, statusTop: Float, dp: Float, animate: Boolean, origin: Offset) = with(scope) {
        if (dp != strokeDensity) {
            strokeDensity = dp
            ringStroke = Stroke(1.6f * dp)
        }
        val dt = if (lastT < 0f) 0.016f else (t - lastT).coerceIn(0f, 0.05f)
        lastT = t
        if (pose.buddy != buddy) {
            pose.buddy = buddy
            pose.frame()
            ChibiRig.restChains(pose)
        }
        val tetsu = buddy == Buddy.Tetsu

        // ---- sizes: the buddy fits between the lens and the bottom of the header band ----
        val gripX = lens.x
        val gripY = lens.y + lens.r * 0.55f
        val bandBottom = statusTop + DrawerBuddyBand.value * dp - 2f * dp
        val room = bandBottom - gripY
        val unit = (room / (restHang + 3.45f)).coerceIn(9f * dp, 16f * dp)

        // ---- open / close ----
        if (!opened && progress >= 0.95f) {
            opened = true
            openAt = t
            hang = 0f
            hangV = 0f
            angle = 0f
            spin = 0f
            lapFrom = 0f
            lastActivity = t
            nextTrick = t + 6f
            trick = null
        }
        val close = if (opened) smooth((progress - 0.5f) / 0.45f) else 0f
        if (opened && progress < 0.52f) opened = false
        if (!animate) {
            hang = restHang
            angle = 0f
            spin = 0f
        }
        if (close <= 0.001f) {
            bodyScale = 0f
            bodyX = -1000f
            calm = true
            return@with
        }
        val since = if (animate) t - openAt else 10f
        // 0..0.35 s: the lens wells up; then the buddy drops out.
        val well = smooth(since / 0.35f)
        val out = since >= 0.32f

        // ---- input ----
        val scrolled = DrawerBuddyBus.scroll
        DrawerBuddyBus.scroll = 0f
        if (animate && dt > 0f) {
            val v = scrolled / dt / dp
            scrollV += (v - scrollV) * min(1f, dt * 10f)
            if (abs(scrolled) > 0.5f) lastActivity = t
        }
        val touchRecent = android.os.SystemClock.uptimeMillis() - DrawerBuddyBus.touchAt < 600
        if (touchRecent) lastActivity = t

        // ---- tricks ----
        val idleFor = t - lastActivity
        if (animate && !dragging && trick == null && out && t >= nextTrick && idleFor > 3f && idleFor < 28f) {
            val list = if (tetsu) TetsuTricks else MikaTricks
            trick = list[trickSeq % list.size]
            trickSeq++
            trickAt = t
            nextTrick = t + 10f + ((trickSeq * 37) % 6)
        }
        val tt = t - trickAt
        val trickLen = when (trick) {
            Trick.Wave -> 2.4f
            Trick.Selfie -> 2.6f
            Trick.Polish -> 2.8f
            Trick.PullUps -> if (tetsu) 3.2f else 3.0f
            Trick.Flex -> 2.4f
            Trick.Loop -> 4.5f
            null -> 0f
        }
        if (trick != null && tt > trickLen) trick = null
        val pullUp = if (trick == Trick.PullUps) pullUpCurve(tt, tetsu) else 0f

        // ---- physics ----
        val targetHang = restHang * (1f - 0.8f * pullUp)
        if (animate) {
            if (!out) {
                hang = 0f
                hangV = 9f // ready to drop
            } else if (dragging) {
                val dx = dragX - gripX
                val dy = max(dragY - gripY, -room)
                val target = atan2(dx, dy)
                // Arms stretch toward the finger (the body's middle sits ~1.3 units below the head).
                val newHang = (hypot(dx, dy) / unit - 1.3f).coerceIn(restHang * 0.6f, restHang + 3.2f)
                val step = wrap(target - angle)
                if (dt > 0f) {
                    spin = (step / dt).coerceIn(-12f, 12f)
                    hangV = ((newHang - hang) / dt).coerceIn(-60f, 60f)
                }
                angle += step
                hang = newHang
                val at = stretchNotch()
                if (at != notch) {
                    feel.stretch(stretched(), at > notch, buddy)
                    notch = at
                }
                if (circled) {
                    circled = false
                    lap(t, true)
                }
            } else {
                var acc = -24f * sin(angle) - 0.9f * spin
                acc += -scrollV * 0.0055f
                // The loop trick: pump with the swing until it goes over the top.
                if (trick == Trick.Loop && tt < 3.2f && dizzyUntil < trickAt) {
                    val dir = if (abs(spin) < 0.2f) 1f else sign(spin)
                    acc += 9f * dir * (if (cos(angle) > 0f) 1f else 0.4f)
                }
                spin += acc * dt
                angle += spin * dt
                // Going over the top makes them dizzy. A bit past it, so wobbling at the very top counts once.
                if (abs(angle - lapFrom) > PI.toFloat() * 1.12f) {
                    lapFrom += TAU * sign(angle - lapFrom)
                    lap(t, t - releasedAt < 4f)
                }
                // Once it's hanging calmly again, fold the angle back into -π..π.
                if (abs(spin) < 1.5f && abs(angle) > PI.toFloat() && abs(angle - lapFrom) < PI.toFloat()) {
                    angle -= lapFrom
                    lapFrom = 0f
                }
                if (laps >= 3 && t - lapAt > 0.7f && t - releasedAt > 0.45f) {
                    if (t - releasedAt < 6f) feel.dizzy(buddy)
                    laps = 0
                }
                val la = -110f * (hang - targetHang) - 11f * hangV
                hangV += la * dt
                hang = (hang + hangV * dt).coerceIn(0f, restHang + 3.4f)
            }
        }

        // ---- mood ----
        val sinceTap = t - tapAt
        val sleepy = animate && idleFor > 32f && trick == null && !dragging
        val dizzy = t < dizzyUntil
        val waving = t < waveUntil || trick == Trick.Wave

        // ---- pose: placement ----
        val grow = (if (!animate) 1f else smooth((since - 0.32f) / 0.3f)) * (0.25f + 0.75f * close)
        pose.unit = unit * (0.35f + 0.65f * grow)
        pose.anchor = ChibiAnchor.Point
        pose.x = gripX
        pose.y = gripY
        pose.rotation = -angle * 180f / PI.toFloat()
        pose.lift = 0f
        // Stretch along the arms with speed, squash when they bounce up.
        val st = (hangV / 40f).coerceIn(-0.12f, 0.16f)
        pose.scaleX = 1f - st * 0.5f
        pose.scaleY = 1f + st

        // ---- pose: body ----
        ChibiRig.stand(pose)
        pose.eyes = Eyes.Open
        pose.eyeOpen = 1f
        pose.mouth = if (tetsu) Mouth.Smirk else Mouth.Smile
        pose.blush = if (tetsu) 0.12f else 0.4f
        pose.mark = Mark.None
        pose.turn = (-spin * 0.06f).coerceIn(-0.4f, 0.4f)
        pose.ahoge = 0f
        pose.hemSway = 0f
        pose.handShapeL = Hand.Fist
        pose.handShapeR = Hand.Fist
        pose.glow = 0f
        var gaze: Offset? = null
        val gripTop = -hang.coerceAtLeast(0.15f) - 0.15f
        val oneHand = waving || trick == Trick.Selfie || trick == Trick.Polish || trick == Trick.Flex
        // Hands on the lens; the free hand (if any) does the trick.
        ChibiRig.reach(pose, false, 0.24f, gripTop)
        if (oneHand) {
            // Hanging from the right hand: the body tips a little toward it.
            pose.rotation += 7f
            when {
                waving -> {
                    ChibiRig.arm(pose, true, 2.5f, 0.3f + 0.45f * sin(t * 11f))
                    pose.handShapeL = Hand.Open
                    pose.eyes = if (tetsu) Eyes.Open else Eyes.Happy
                    pose.mouth = if (tetsu) Mouth.Grin else Mouth.Open
                }
                trick == Trick.Selfie -> {
                    ChibiRig.arm(pose, true, 1.0f, 2.35f)
                    pose.handShapeL = Hand.Peace
                    pose.eyes = Eyes.Wink
                    pose.mouth = if (tetsu) Mouth.Grin else Mouth.Cat
                    pose.blush = if (tetsu) 0.2f else 0.6f
                    pose.headTilt = -0.15f
                    gaze = up
                    if (tt > 1.0f && flashAt < trickAt) flashAt = t
                    if (tt > 1.0f) pose.mark = Mark.Sparkles
                }
                trick == Trick.Polish -> {
                    // Rub the lens in little circles with the free hand.
                    val w = tt * 9f
                    ChibiRig.reach(pose, true, -0.12f + cos(w) * 0.22f, gripTop + 0.05f + sin(w) * 0.14f)
                    pose.handShapeL = Hand.Open
                    pose.eyes = if (tt > 2.2f) Eyes.Happy else Eyes.Determined
                    pose.mouth = if (tt > 2.2f) (if (tetsu) Mouth.Grin else Mouth.Open) else Mouth.Flat
                    if (tt > 2.2f && sparkleAt < trickAt) sparkleAt = t
                    gaze = up
                }
                trick == Trick.Flex -> {
                    ChibiRig.arm(pose, true, 1.55f, 1.7f + 0.1f * sin(tt * 8f))
                    pose.eyes = Eyes.Sparkle
                    pose.mouth = Mouth.Grin
                    pose.mark = Mark.Sparkles
                }
            }
        } else {
            ChibiRig.reach(pose, true, -0.24f, gripTop)
        }
        // Legs dangle and kick, and trail behind the swing.
        val kick = if (sleepy) 0.03f else 0.12f
        val trail = (-spin * 0.09f).coerceIn(-0.5f, 0.5f)
        val k1 = sin(t * 3.1f)
        val k2 = sin(t * 3.1f + PI.toFloat())
        ChibiRig.leg(pose, true, 0.06f + kick * k1 - trail, 0.08f + 0.2f * max(0f, k1), shin = 1f - 0.25f * max(0f, k1))
        ChibiRig.leg(pose, false, 0.06f + kick * k2 + trail, 0.08f + 0.2f * max(0f, k2), shin = 1f - 0.25f * max(0f, k2))
        // Expressions for what's going on.
        when {
            !out || since < 0.75f -> {
                pose.eyes = Eyes.Surprised
                pose.mouth = Mouth.O
                pose.mark = Mark.Exclaim
            }
            since < 2.2f && trick == null && !dragging -> {
                pose.eyes = if (tetsu) Eyes.Sparkle else Eyes.Happy
                pose.mouth = if (tetsu) Mouth.Grin else Mouth.Open
                pose.mark = Mark.Sparkles
            }
            dragging && !dizzy -> {
                pose.eyes = if (tetsu) Eyes.Determined else Eyes.Surprised
                pose.mouth = if (tetsu) Mouth.Grin else Mouth.Wavy
                pose.mark = Mark.Sweat
                pose.blush = if (tetsu) 0.2f else 0.7f
            }
            dizzy -> {
                pose.eyes = if (tetsu) Eyes.Sparkle else Eyes.Dizzy
                pose.mouth = if (tetsu) Mouth.Grin else Mouth.Wavy
                pose.mark = if (tetsu) Mark.Sparkles else Mark.None
            }
            sinceTap < 1.6f -> {
                val annoyed = tapCount >= 4
                pose.eyes = when {
                    sinceTap < 0.25f -> Eyes.Surprised
                    annoyed -> Eyes.Determined
                    else -> Eyes.Happy
                }
                pose.mouth = when {
                    sinceTap < 0.25f -> Mouth.O
                    annoyed -> Mouth.Flat
                    tetsu -> Mouth.Grin
                    else -> Mouth.Open
                }
                pose.mark = when {
                    annoyed -> Mark.Anger
                    tetsu -> Mark.Exclaim
                    else -> Mark.Heart
                }
                pose.blush = if (tetsu) 0.3f else 0.75f
            }
            trick == Trick.PullUps -> {
                val strain = !tetsu && pullUp > 0.5f
                pose.eyes = when {
                    tetsu -> Eyes.Determined
                    tt > 2.4f -> Eyes.Happy
                    strain -> Eyes.Closed
                    else -> Eyes.Determined
                }
                pose.mouth = when {
                    tetsu -> Mouth.Grin
                    tt > 2.4f -> Mouth.Open
                    else -> Mouth.Wavy
                }
                pose.mark = if (tetsu) Mark.None else if (tt > 2.4f) Mark.Sparkles else Mark.Sweat
                gaze = up
            }
            trick == Trick.Loop -> {
                pose.eyes = Eyes.Determined
                pose.mouth = if (tetsu) Mouth.Grin else Mouth.Open
            }
            sleepy -> {
                pose.eyes = Eyes.Closed
                pose.mouth = Mouth.O
                pose.mark = Mark.Zzz
                pose.headTilt = 0.18f + 0.05f * sin(t * 1.3f)
            }
            t - releasedAt < 1.2f -> {
                pose.eyes = Eyes.Surprised
                pose.mouth = Mouth.Wavy
                pose.mark = Mark.Sweat
            }
        }
        pose.anchorX = if (oneHand) 0.24f else 0f
        pose.anchorY = gripTop

        // Gaze: the trick's target, else the finger, else the scroll direction, else their own glances.
        val body = painter.toCanvas(pose, 0f, 1.2f)
        val look: Offset? = when {
            gaze != null -> gaze
            DrawerBuddyBus.fingerDown && touchRecent && !dragging -> {
                val fx = DrawerBuddyBus.fingerX - origin.x - body.x
                val fy = DrawerBuddyBus.fingerY - origin.y - body.y
                Offset((fx / (140f * dp)).coerceIn(-1f, 1f), (fy / (220f * dp)).coerceIn(-1f, 1f))
            }
            abs(scrollV) > 60f -> Offset(0f, (scrollV / 900f).coerceIn(-0.9f, 0.9f))
            else -> null
        }
        life.update(pose, t, painter, animate, look, glances = !sleepy)

        bodyScale = grow
        bodyX = body.x
        bodyY = body.y

        // ---- draw: lens ring, goo, the buddy, then camera effects ----
        val a = smooth(close / 0.3f)
        // The lens wells up, ripples while they drop out, and stays rimmed in liquid.
        val ripple = if (animate && since < 1.2f) sin(since * 18f) * (1f - since / 1.2f) else 0f
        drawCircle(goo, lens.r + (1.2f + 1.5f * ripple) * dp, Offset(lens.x, lens.y), alpha = 0.9f * a, style = ringStroke)
        // A liquid blob swells out of the lens on a gooey neck, carries the buddy out, then drains back
        // (and comes back to slurp them in while the drawer closes).
        val carry = if (!out) well else max(1f - smooth((since - 0.32f) / 0.4f), 1f - close)
        if (animate && carry > 0.01f) {
            val blobR = (lens.r * 0.9f + 6f * dp) * carry
            val drop = if (!out) well * 7f * dp else (4f + 10f * carry) * dp
            val cy = lens.y + lens.r + drop
            val v = (0.6f - drop / (40f * dp)).coerceIn(0.1f, 0.6f)
            if (gooNeck(neck, lens.x, lens.y, lens.r + 1f * dp, lens.x, cy, blobR, v)) drawPath(neck, goo, alpha = a)
            drawCircle(goo, blobR, Offset(lens.x, cy), alpha = a)
            drawCircle(gooLight, blobR * 0.28f, Offset(lens.x - blobR * 0.35f, cy - blobR * 0.35f), alpha = a * 0.8f)
        }
        if (out) painter.draw(this, pose, alpha = smooth(grow / 0.25f))
        // Selfie flash and lens sparkles.
        val fl = t - flashAt
        if (fl in 0f..0.6f) {
            val k = 1f - fl / 0.6f
            drawCircle(Color.White, lens.r + (6f + 40f * (1f - k)) * dp, Offset(lens.x, lens.y), alpha = 0.85f * k * k * a)
        }
        val sp = t - sparkleAt
        if (sp in 0f..1.2f) {
            val k = 1f - sp / 1.2f
            for (i in 0..3) {
                val ang = i * 1.57f + sp * 2f
                val r = lens.r + (6f + 16f * sp) * dp
                sparkle(lens.x + cos(ang) * r, lens.y + sin(ang) * r * 0.7f + 4f * dp, (3f + 3f * k) * dp, a * k)
            }
        }

        calm = !dragging && abs(spin) < 0.05f && abs(hangV) < 0.2f && abs(scrollV) < 20f && !life.busy(t) &&
            trick == null && since > 2.5f && sinceTap > 1.8f && t > waveUntil && !dizzy && fl > 0.6f && sp > 1.2f
    }

    /** 0 hanging .. 1 chin at the lens. Tetsu does three quick ones; Mika one big, wobbly effort. */
    private fun pullUpCurve(tt: Float, tetsu: Boolean): Float = if (tetsu) {
        if (tt > 3f) 0f else (0.5f - 0.5f * cos(tt * 2f * PI.toFloat())).let { it * it }
    } else {
        when {
            tt < 1.6f -> smooth(tt / 1.6f) * (0.85f + 0.06f * sin(tt * 30f))
            tt < 2.3f -> 0.92f
            else -> 0.92f * (1f - smooth((tt - 2.3f) / 0.5f))
        }
    }

    private fun DrawScope.sparkle(x: Float, y: Float, r: Float, alpha: Float) {
        star.reset()
        star.moveTo(x, y - r)
        star.quadraticTo(x, y, x + r, y)
        star.quadraticTo(x, y, x, y + r)
        star.quadraticTo(x, y, x - r, y)
        star.quadraticTo(x, y, x, y - r)
        star.close()
        drawPath(star, Color(0xFFFFF1A8), alpha = alpha)
    }

    private fun wrap(x: Float): Float {
        var v = x
        val tau = 2f * PI.toFloat()
        while (v > PI.toFloat()) v -= tau
        while (v < -PI.toFloat()) v += tau
        return v
    }

    private fun smooth(x: Float): Float {
        val q = x.coerceIn(0f, 1f)
        return q * q * (3 - 2 * q)
    }
}
