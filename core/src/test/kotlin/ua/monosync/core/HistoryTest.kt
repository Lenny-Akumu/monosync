package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HistoryTest {
    private val day = LocalDate.of(2026, 3, 31)

    @Test fun period() {
        assertEquals(45, History.days(45, false, day))
        assertEquals(366, History.days(9000, false, day))
        assertEquals(31, History.days(1, true, day))
        assertEquals(90, History.days(3, true, day))
        assertEquals(365, History.days(99, true, day))
        assertNull(History.days(0, true, day)); assertNull(History.days(null, false, day))
    }

    @Test fun windows() {
        val to = 2_000_000_000L
        val from = to - 183 * 86_400L
        val w = History.windows(from, to)
        assertEquals(to, w.first().last); assertEquals(from, w.last().first)
        w.zipWithNext { a, b -> assertEquals(a.first, b.last) }
        assertTrue(w.all { it.last - it.first <= 31 * 86_400L })
        assertEquals(1, History.windows(to - 86_400, to).size)
        assertEquals(0, History.windows(to, to).size)
    }
}
