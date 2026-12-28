package ua.monosync.core.ai

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallTest {
    private val sunday = LocalDate.of(2026, 3, 1)

    @Test fun periods() {
        assertEquals(LocalDate.of(2026, 2, 23) to sunday, Small.days("this_week", sunday))
        assertEquals(LocalDate.of(2026, 2, 16) to LocalDate.of(2026, 2, 22), Small.days("last_week", sunday))
        assertEquals(LocalDate.of(2026, 2, 1) to LocalDate.of(2026, 2, 28), Small.days("last_month", sunday))
        assertEquals(LocalDate.of(2026, 1, 1) to sunday, Small.days("last_3_months", sunday))
        assertNull(Small.days("2026", sunday))
    }

    @Test fun cutsLongLists() {
        val s = Small.trim("[" + (1..2000).joinToString(",") + "]", 100)
        assertTrue(s.length < 200 && "cut" in s)
        assertEquals("[1]", Small.trim("[1]"))
    }
}
