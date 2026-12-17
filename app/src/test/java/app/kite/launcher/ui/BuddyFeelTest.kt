package app.kite.launcher.ui.drawer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuddyFeelTest {
    private fun CircleCounter.count(points: List<Pair<Float, Float>>) = points.count { move(it.first, it.second) }

    @Test fun circlesAreCounted() {
        val circle = (0..(3.2f * 40).toInt()).map { val a = it / 40f * 2f * PI.toFloat(); 300f + 120f * cos(a) to 500f + 120f * sin(a) }
        assertEquals(3, CircleCounter(8f).count(circle))
        assertEquals(3, CircleCounter(8f).count(circle.map { (x, y) -> -x to y }))
    }

    @Test fun shakingAndPullingAreNotCircles() {
        val shake = (0..200).map { 300f + 150f * sin(it * 0.3f) to 500f + (it % 3) }
        assertEquals(0, CircleCounter(8f).count(shake))
        assertEquals(0, CircleCounter(8f).count((0..80).map { 300f + it to 200f + it * 9f }))
    }

    @Test fun soundsAreAudibleAndEndQuietly() {
        BuddySound.entries.forEach { s ->
            val pcm = BuddySynth.render(s)
            assertTrue(s.name, pcm.maxOf { abs(it.toInt()) } in 20000..24000)
            assertTrue(s.name, abs(pcm.first().toInt()) < 500 && abs(pcm.last().toInt()) < 500)
        }
    }
}
