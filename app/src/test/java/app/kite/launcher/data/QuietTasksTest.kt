package app.kite.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class QuietTasksTest {
    private val list = listOf(
        QuietTask(1, "Call the bank"),
        QuietTask(2, "Pay rent", doneAt = 500),
        QuietTask(3, "Walk", doneAt = 1500),
        QuietTask(4, "Read"),
    )

    @Test
    fun tickedTasksClearTheNextDay() =
        assertEquals(listOf(1L, 3L, 4L), QuietTasks.current(list, midnight = 1000).map { it.id })

    @Test
    fun openTasksComeFirst() =
        assertEquals(listOf(1L, 4L, 3L, 2L), QuietTasks.ordered(list).map { it.id })
}
