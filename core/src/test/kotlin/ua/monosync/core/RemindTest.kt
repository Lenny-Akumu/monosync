package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindTest {
    private val due = 1_800_000_000_000L

    private fun told(days: Set<Int>, lefts: Iterable<Int>, start: Long = 0): List<Int> {
        var mark = start
        return lefts.filter { left ->
            val step = Remind.step(days, left) ?: return@filter false
            Remind.isNew(mark, due, step).also { if (it) mark = Remind.mark(due, step) }
        }
    }

    @Test fun eachChosenDayOnce() {
        assertEquals(listOf(3, 1), told(setOf(1, 3), listOf(9, 7, 5, 4, 3, 3, 2, 1, 1, 0, -1)))
        assertEquals(listOf(7, 5, 3, 2, 1, 0), told(Remind.choices.toSet(), 10 downTo -2))
        assertEquals(listOf(0), told(setOf(0), 7 downTo -1))
    }

    @Test fun missedDayIsToldLater() {
        assertEquals(listOf(2, 0), told(setOf(1, 3), listOf(6, 2, 0)))
        assertEquals(listOf(0), told(setOf(1, 3), listOf(0)))
    }

    @Test fun oldMarkMeansTold() {
        assertEquals(emptyList<Int>(), told(setOf(3), 3 downTo 0, due))
        assertTrue(Remind.isNew(due, due + 30L * 86_400_000, 3))
        assertFalse(Remind.isNew(Remind.mark(due, 1), due, 3))
    }

    @Test fun saved() {
        assertEquals("1,3", Remind.save(setOf(3, 1)))
        assertEquals(setOf(1, 3), Remind.load("1,3"))
        assertNull(Remind.load("")); assertNull(Remind.load(null)); assertNull(Remind.step(setOf(3), -1))
    }
}
