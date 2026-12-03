package app.kite.launcher.ui.home

import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.AppItem
import app.kite.launcher.DockSlot
import app.kite.launcher.PlacedItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quiet mode home: a big clock, the date and a short list of your apps as plain words.
 * No icons, widgets, badges or suggestions — everything else is one swipe up, in grey.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuietHome(workspace: List<PlacedItem>, dock: List<DockSlot>, actions: HomeActions, shadow: Shadow?) {
    val context = LocalContext.current
    val now by rememberMinuteTicker()
    val is24 = DateFormat.is24HourFormat(context)
    val time = remember(now, is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now)) }
    val date = remember(now) { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)) }

    // Your dock apps first, then the apps on your first home page — at most eight.
    // A phone on its side has room for fewer names under the clock.
    val room = if (app.kite.launcher.ui.adaptive.LocalWindowLayout.current.compactHeight) 4 else 8
    val picks: List<Pair<AppItem, () -> Unit>> = remember(workspace, dock, room) {
        val fromDock = dock.mapIndexedNotNull { i, slot ->
            val app = slot.app?.takeIf { !slot.suggested } ?: return@mapIndexedNotNull null
            app to { actions.dockMenu(i, app, false) }
        }
        val fromHome = workspace
            .filter { it.app != null && it.item.page == 0 }
            .sortedWith(compareBy({ it.item.y }, { it.item.x }))
            .map { placed -> placed.app!! to { actions.appMenu(placed.app, placed.item) } }
        (fromDock + fromHome).distinctBy { it.first.key }.take(room)
    }
    val fg = LocalContentColor.current

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 32.dp),
    ) {
        Spacer(Modifier.padding(top = 56.dp))
        Text(time, style = TextStyle(fontSize = 76.sp, fontWeight = FontWeight.Light, color = fg, shadow = shadow, letterSpacing = (-2).sp))
        Text(date, style = MaterialTheme.typography.titleMedium.copy(shadow = shadow), color = fg.copy(alpha = 0.8f))
        Spacer(Modifier.weight(1f))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            picks.forEach { (app, onMenu) ->
                var bounds: Rect? = null
                Text(
                    app.label,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Normal, shadow = shadow),
                    color = fg,
                    modifier = Modifier
                        .onGloballyPositioned { bounds = it.boundsInRoot() }
                        .combinedClickable(onClick = { actions.launch(app, bounds) }, onLongClick = onMenu)
                        .padding(vertical = 8.dp),
                )
            }
        }
        Spacer(Modifier.weight(0.6f))
        Text(
            "Quiet mode · swipe up for all apps",
            style = MaterialTheme.typography.labelMedium.copy(shadow = shadow),
            color = fg.copy(alpha = 0.55f),
            modifier = Modifier.padding(bottom = 20.dp),
        )
    }
}
