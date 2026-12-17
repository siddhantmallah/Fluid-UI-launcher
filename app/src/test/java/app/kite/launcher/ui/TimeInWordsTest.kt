package app.kite.launcher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeInWordsTest {
    @Test fun spokenTimes() {
        assertEquals("Six" to "twenty-three", timeInWords(18, 23))
        assertEquals("Twelve" to "o’clock", timeInWords(0, 0))
        assertEquals("Twelve" to "oh five", timeInWords(12, 5))
        assertEquals("Eleven" to "fifty", timeInWords(23, 50))
        assertEquals("One" to "twelve", timeInWords(13, 12))
    }
}
