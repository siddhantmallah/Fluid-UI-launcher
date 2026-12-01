package app.kite.launcher.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback

class CoordsHolder {
    var value: LayoutCoordinates? = null
    fun toRoot(local: Offset): Offset = value?.takeIf { it.isAttached }?.localToRoot(local) ?: local
    fun boundsInRoot(): Rect? = value?.takeIf { it.isAttached }?.boundsInRoot()
}

/**
 * Launcher-style gestures for one item: tap, long-press (haptic), and long-press-then-drag.
 * Releasing a long-press without moving calls [onLongRelease] (open a menu); moving starts a drag.
 * Positions given to drag callbacks are root (window) coordinates.
 */
class ItemGestureCallbacks(
    val onTap: (() -> Unit)?,
    val onLongRelease: () -> Unit,
    val onDragStart: ((root: Offset, local: Offset) -> Unit)? = null,
    val onDrag: (root: Offset) -> Unit = {},
    val onDragEnd: () -> Unit = {},
)

@Composable
fun Modifier.itemGestures(callbacks: ItemGestureCallbacks, interaction: MutableInteractionSource? = null): Modifier {
    val cb by rememberUpdatedState(callbacks)
    val coords = remember { CoordsHolder() }
    val haptics = LocalHapticFeedback.current
    return this
        .onGloballyPositioned { coords.value = it }
        .pointerInput(Unit) {
            awaitEachGesture {
                // requireUnconsumed = false: inner tap targets (clock, date) must not block long-press.
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume() // keep the home screen's own long-press from firing too
                val press = PressInteraction.Press(down.position)
                interaction?.tryEmit(press)

                var cancelled = false
                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation().also { if (it == null) cancelled = true }
                }
                if (cancelled) {
                    interaction?.tryEmit(PressInteraction.Cancel(press))
                    return@awaitEachGesture
                }
                if (up != null) {
                    interaction?.tryEmit(PressInteraction.Release(press))
                    up.consume()
                    cb.onTap?.invoke()
                    return@awaitEachGesture
                }

                // Long press.
                interaction?.tryEmit(PressInteraction.Cancel(press))
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                var dragging = false
                var ended = false
                var total = Offset.Zero
                try {
                    while (true) {
                        // Initial pass: children (e.g. the clock's tap target) never see these events.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUp() || !change.pressed) {
                            change.consume()
                            break
                        }
                        total += change.positionChange()
                        change.consume()
                        val start = cb.onDragStart
                        if (!dragging && start != null && total.getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                            start(coords.toRoot(change.position), change.position)
                        }
                        if (dragging) cb.onDrag(coords.toRoot(change.position))
                    }
                    ended = true
                    if (dragging) cb.onDragEnd() else cb.onLongRelease()
                } finally {
                    // The item may leave the screen mid-drag; never leave a drag hanging.
                    if (!ended && dragging) cb.onDragEnd()
                }
            }
        }
}
