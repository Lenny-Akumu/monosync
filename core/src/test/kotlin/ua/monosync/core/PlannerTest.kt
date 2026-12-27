package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlannerTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun dayLimit() {
        val a = Planner.dayLimit(31_000, 10_000, 500, d("2026-12-11"))
        assertEquals(1000, a.perDay)
        assertEquals(500, a.left)
        assertEquals(0.5f, a.used)
        assertEquals(21_000, Planner.dayLimit(31_000, 10_000, 0, d("2026-12-31")).perDay)
        val over = Planner.dayLimit(1000, 5000, 200, d("2026-12-11"))
        assertEquals(-200, over.left)
        assertTrue(over.used > 1)
        assertEquals(0f, Planner.dayLimit(1000, 5000, 0, d("2026-12-11")).used)
    }

    @Test
    fun payday() {
        assertNull(Planner.payday(emptyList()))
        val incomes = listOf(d("2026-10-05") to 40_000L, d("2026-10-20") to 500L, d("2026-11-04") to 41_000L, d("2026-12-05") to 40_000L)
        assertEquals(5, Planner.payday(incomes))
        assertEquals(d("2027-01-05"), Planner.nextPayday(5, d("2026-12-05")))
        assertEquals(d("2026-12-05"), Planner.nextPayday(5, d("2026-12-04")))
        assertEquals(d("2027-02-28"), Planner.nextPayday(31, d("2027-01-31")))
        assertEquals(0f, Planner.paydayProgress(5, d("2026-12-05")))
        assertEquals(10f / 31, Planner.paydayProgress(5, d("2026-12-15")))
    }

    @Test
    fun heat() {
        assertEquals(emptyMap<Int, Int>(), Planner.heat(emptyMap()))
        assertEquals(mapOf(3 to 4), Planner.heat(mapOf(2 to 0L, 3 to 7L)))
        assertEquals(mapOf(1 to 1, 2 to 2, 3 to 3, 4 to 4), Planner.heat(mapOf(1 to 10L, 2 to 20L, 3 to 30L, 4 to 9_000_000L)))
    }

    @Test
    fun running() = assertEquals(listOf(5L, 5L, 12L), Planner.running(mapOf(1 to 5L, 3 to 7L), 3))
}
