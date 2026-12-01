package app.kite.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.DotStyle

/** Notification count for an app (0 = no dot). Provided once at the launcher root. */
val LocalBadges = compositionLocalOf<(AppEntry) -> Int> { { 0 } }

val LocalDotStyle = compositionLocalOf { DotStyle.Off }

/** Pixel-style notification dot, or a small count pill when "Numbers" is chosen. */
@Composable
fun NotificationBadge(count: Int, iconSize: Dp, modifier: Modifier = Modifier) {
    val style = LocalDotStyle.current
    if (count <= 0 || style == DotStyle.Off) return
    val cs = MaterialTheme.colorScheme
    if (style == DotStyle.Numbers) {
        val min = iconSize * 0.38f
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .heightIn(min = min)
                .widthIn(min = min)
                .background(cs.primary, CircleShape)
                .border(1.5.dp, cs.surface, CircleShape)
                .padding(horizontal = 4.dp),
        ) {
            Text(
                if (count > 99) "99+" else count.toString(),
                style = TextStyle(
                    fontSize = (iconSize.value * 0.22f).coerceIn(9f, 14f).sp,
                    lineHeight = (iconSize.value * 0.24f).coerceIn(10f, 15f).sp,
                    fontWeight = FontWeight.Bold,
                    color = cs.onPrimary,
                ),
            )
        }
    } else {
        Box(
            modifier
                .size(iconSize * 0.26f)
                .background(cs.primary, CircleShape)
                .border(1.5.dp, cs.surface, CircleShape),
        )
    }
}
