package app.kite.launcher.ui.mascot.anime

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.kite.launcher.kite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

/** Preference keys for the buddy. */
object BuddyKeys {
    /** Which buddy you picked (a [Buddy] name). */
    val buddy = stringPreferencesKey("buddy_character")
    /**
     * The buddy hanging from the camera in the app drawer. Stored inverted ("off"); a missing key follows
     * [app.kite.launcher.data.Keys.calmDefaults]. (Same key the old drawer buddy used, so the switch carries over.)
     */
    val drawerBuddyOff = booleanPreferencesKey("drip_drawer_buddy_off")
    /** A [BuddyFeedback] name. */
    val feedback = stringPreferencesKey("buddy_feedback")
}

/** What happens when you pull the drawer buddy or swing them round. */
enum class BuddyFeedback(val label: String) { Sound("Sound and vibration"), Vibrate("Vibration only"), Off("Nothing") }

/** The buddy switches, cached in memory so the drawer, the widget, setup and Settings agree instantly. */
object BuddySettings {
    private val drawer = mutableStateOf(false)
    private val chosen = mutableStateOf(Buddy.Mika)
    private val feel = mutableStateOf(BuddyFeedback.Sound)
    private var loaded = false
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val drawerBuddy: Boolean get() = drawer.value
    val buddy: Buddy get() = chosen.value
    val feedback: BuddyFeedback get() = feel.value

    suspend fun load(context: Context) {
        val prefs = context.kite.prefs
        // Never switched: on for people who updated (they had it), off for calm-default installs.
        drawer.value = prefs.value(BuddyKeys.drawerBuddyOff)?.not() ?: !prefs.calmDefaults()
        chosen.value = prefs.value(BuddyKeys.buddy)?.let { n -> Buddy.entries.firstOrNull { it.name == n } } ?: Buddy.Mika
        feel.value = prefs.value(BuddyKeys.feedback)?.let { n -> BuddyFeedback.entries.firstOrNull { it.name == n } } ?: BuddyFeedback.Sound
        loaded = true
    }

    fun setDrawerBuddy(context: Context, on: Boolean) {
        drawer.value = on
        val app = context.applicationContext
        io.launch { app.kite.prefs.put(BuddyKeys.drawerBuddyOff, !on) }
    }

    fun setBuddy(context: Context, b: Buddy) {
        chosen.value = b
        val app = context.applicationContext
        io.launch { app.kite.prefs.put(BuddyKeys.buddy, b.name) }
    }

    fun setFeedback(context: Context, f: BuddyFeedback) {
        feel.value = f
        val app = context.applicationContext
        io.launch { app.kite.prefs.put(BuddyKeys.feedback, f.name) }
    }

    internal val isLoaded: Boolean get() = loaded
}

/** Loads the buddy settings once per process. */
@Composable
private fun EnsureBuddyLoaded() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { if (!BuddySettings.isLoaded) BuddySettings.load(context) }
}

/** Whether the buddy hangs from the camera in the app drawer (off on calm-default installs). */
@Composable
fun rememberDrawerBuddy(): Boolean {
    EnsureBuddyLoaded()
    return BuddySettings.drawerBuddy
}

/** The buddy you picked (default Mika). */
@Composable
fun rememberBuddy(): Buddy {
    EnsureBuddyLoaded()
    return BuddySettings.buddy
}

/** False when the system's animator duration scale is 0 (animations off): the buddies then hold still. */
@Composable
fun rememberBuddyMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f) > 0f
    }
}

/**
 * A standing buddy that fills [modifier]'s box (feet near the bottom, room above for hops and marks). Breathes,
 * blinks, glances, and its hair and ribbons move on springs. [act] picks the pose; a new [hopKey] makes it hop.
 * Everything animates in the draw phase, so it never recomposes its parent.
 */
@Composable
fun BuddyFigure(
    buddy: Buddy,
    modifier: Modifier = Modifier,
    act: Act = Act.Idle,
    look: Offset? = null,
    animate: Boolean = true,
    hopKey: Any? = null,
    /** Turns the figure a little to one side (-1..1) on top of what the act does. */
    turn: Float = 0f,
) {
    val motion = animate && rememberBuddyMotion()
    val painter = remember { ChibiPainter() }
    val life = remember { ChibiLife(seed = buddy.ordinal + 3L) }
    val pose = remember { ChibiPose() }
    val clock = remember { mutableFloatStateOf(0f) }
    val actStart = remember { mutableFloatStateOf(0f) }
    val actNow = rememberUpdatedState(act)
    LaunchedEffect(act) { actStart.floatValue = clock.floatValue }
    LaunchedEffect(motion) {
        if (!motion) return@LaunchedEffect
        val base = clock.floatValue
        val origin = withFrameNanos { it }
        while (true) {
            var now = 0f
            withFrameNanos { now = base + (it - origin) / 1e9f; clock.floatValue = now }
            // At rest the buddy only breathes, blinks and sways: ~30 fps is plenty. Moves get every frame.
            if (actNow.value == Act.Idle && !life.busy(now) || actNow.value == Act.Sleep || actNow.value == Act.Nap) delay(26)
        }
    }
    LaunchedEffect(hopKey) { if (hopKey != null) life.hop(clock.floatValue) }
    Canvas(modifier) {
        val now = clock.floatValue
        val w = size.width
        val h = size.height
        if (pose.buddy != buddy) {
            pose.buddy = buddy
            pose.frame()
            ChibiRig.restChains(pose)
        }
        // About 5.6 head units tall (ahoge and marks included) and 3.8 wide (tails and raised arms).
        pose.unit = min(h / 5.7f, w / 3.9f)
        pose.anchor = ChibiAnchor.Feet
        pose.x = w / 2f
        pose.y = h - pose.unit * 0.25f
        pose.rotation = 0f
        pose.scaleX = 1f
        pose.scaleY = 1f
        pose.lift = 0f
        ChibiActs.apply(pose, act, if (motion) now - actStart.floatValue else 2f, now)
        pose.turn = (pose.turn + turn).coerceIn(-1f, 1f)
        life.update(pose, now, painter, motion, look)
        // A soft contact shadow that shrinks as the buddy leaves the ground.
        val lift = pose.lift.coerceAtLeast(0f)
        val sh = (1f - lift * 0.5f).coerceIn(0.4f, 1f)
        drawOval(
            androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.16f * sh),
            topLeft = Offset(w / 2f - pose.unit * 0.9f * sh, pose.y - pose.unit * 0.12f),
            size = androidx.compose.ui.geometry.Size(pose.unit * 1.8f * sh, pose.unit * 0.26f),
        )
        painter.draw(this, pose)
    }
}
