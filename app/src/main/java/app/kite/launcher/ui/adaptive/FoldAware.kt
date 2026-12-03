package app.kite.launcher.ui.adaptive

import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.roundToInt

/**
 * Keeps pop-ups off the fold of a foldable: dialogs and bottom sheets go in one pane instead of straddling the
 * crease. Unfolded like a book they take the larger side (the left one when the fold is in the middle). Half-folded
 * like a laptop, dialogs sit in the top half when they fit there.
 */

/**
 * Call once anywhere inside a dialog's content. Moves (and if needed narrows) that dialog's window into one pane.
 * Does nothing on phones and tablets, or for full-screen dialogs.
 */
@Composable
fun KeepOffFold() {
    val layout = LocalWindowLayout.current
    val hinge = layout.bookFold ?: layout.tabletop ?: return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val density = LocalDensity.current.density
    val windowW = layout.widthDp * density
    val windowH = layout.heightDp * density
    val margin = 16f * density
    DisposableEffect(window, hinge, windowW, windowH) {
        val decor = window.decorView
        val listener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            placeInPane(window, v.width, v.height, hinge, windowW, windowH, margin)
        }
        decor.addOnLayoutChangeListener(listener)
        if (decor.width > 0) placeInPane(window, decor.width, decor.height, hinge, windowW, windowH, margin)
        onDispose { decor.removeOnLayoutChangeListener(listener) }
    }
}

private fun placeInPane(window: Window, w: Int, h: Int, hinge: Hinge, windowW: Float, windowH: Float, margin: Float) {
    if (w <= 0 || h <= 0) return
    val a = window.attributes
    // Full-screen dialogs (pickers that lay themselves out around the fold) are left alone.
    if (a.width == WindowManager.LayoutParams.MATCH_PARENT) return
    var gravity = a.gravity
    var x = a.x
    var y = a.y
    var width = a.width
    if (hinge.vertical) {
        val leftPane = hinge.left
        val rightPane = windowW - hinge.right
        val useLeft = leftPane >= rightPane
        val paneStart = if (useLeft) 0f else hinge.right
        val pane = if (useLeft) leftPane else rightPane
        if (pane < 200f) return
        val fits = pane - margin * 2f
        // Too wide for the pane (a dialog's minimum width is a share of the whole screen): narrow it.
        val dialogW = if (w > fits) fits.roundToInt().also { width = it } else w
        gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        x = (paneStart + (pane - dialogW) / 2f).roundToInt()
        y = 0
    } else {
        val topPane = hinge.top
        val bottomPane = windowH - hinge.bottom
        when {
            h <= topPane - margin -> {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = ((topPane - h) / 2f).roundToInt()
            }
            h <= bottomPane - margin -> {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (hinge.bottom + (bottomPane - h) / 2f).roundToInt()
            }
            else -> return // fits neither half: leave it centred rather than cut it off
        }
        x = 0
    }
    if (gravity != a.gravity || x != a.x || y != a.y || width != a.width) {
        a.gravity = gravity
        a.x = x
        a.y = y
        a.width = width
        window.attributes = a
    }
}

/** Puts a bottom sheet in one pane of a book-style fold (padding around it, so taps beside it still dismiss it). */
@Composable
fun Modifier.sheetOffFold(): Modifier {
    val layout = LocalWindowLayout.current
    val fold = layout.bookFold ?: return this
    val density = LocalDensity.current.density
    val leftDp = fold.left / density
    val rightDp = layout.widthDp - fold.right / density
    if (leftDp <= 0f || rightDp <= 0f) return this
    return if (leftDp >= rightDp) this.padding(end = (layout.widthDp - leftDp).dp) else this.padding(start = (fold.right / density).dp)
}

/**
 * Material's ModalBottomSheet that stays off the fold. Same named parameters as the ones the app uses, so a
 * file switches to it by importing this instead of the Material one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.sheetOffFold().then(modifier),
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
        content = content,
    )
}
