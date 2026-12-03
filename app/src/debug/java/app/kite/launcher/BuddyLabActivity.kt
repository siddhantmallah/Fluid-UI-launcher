package app.kite.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.ui.mascot.anime.Act
import app.kite.launcher.ui.mascot.anime.Buddy
import app.kite.launcher.ui.mascot.anime.BuddyFigure

/** Debug-only gallery of the buddies (adb: am start -n app.fluidai.launcher.dev/app.kite.launcher.BuddyLabActivity --es page acts). */
class BuddyLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = intent.getStringExtra("page") ?: "big"
        setContent {
            when (page) {
                "acts" -> Acts()
                "cover" -> app.kite.launcher.ui.setup.AnimeCover(onStart = { finish() }, reduced = false)
                "glass" -> GlassLab(
                    lens = intent.getBooleanExtra("lens", true),
                    clarity = intent.getFloatExtra("clarity", 0.6f),
                    dark = intent.getBooleanExtra("dark", false),
                )
                else -> Big()
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun Big() {
    Row(Modifier.fillMaxSize().background(Color(0xFFE9EEF6)).statusBarsPadding()) {
        BuddyFigure(Buddy.Mika, Modifier.weight(1f).fillMaxSize().padding(8.dp), act = Act.Idle)
        BuddyFigure(Buddy.Tetsu, Modifier.weight(1f).fillMaxSize().padding(8.dp), act = Act.Idle)
    }
}

@androidx.compose.runtime.Composable
private fun Acts() {
    val acts = listOf(Act.Wave, Act.Cheer, Act.Peace, Act.Flex, Act.Think, Act.Surprise, Act.Nap, Act.Punch)
    Column(Modifier.fillMaxSize().background(Color(0xFF20263A)).statusBarsPadding()) {
        acts.chunked(4).forEach { row ->
            for (b in Buddy.entries) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    row.forEach { a ->
                        Box(Modifier.weight(1f).fillMaxSize()) {
                            BuddyFigure(b, Modifier.fillMaxSize(), act = a)
                            Text(a.name, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(4.dp))
                        }
                    }
                }
            }
        }
    }
}
