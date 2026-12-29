package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.monosync.core.Limits.Point

class LimitsTest {
    private fun moves(t: Limits.Track) = t.moves.map { Triple(it.after, it.from, it.to) }

    @Test fun `a cut between operations and after them`() {
        val ops = listOf(Point(1, -50_00, 950_00), Point(2, 200_00, 1150_00), Point(3, -10_00, 140_00))
        val t = Limits.track(ops, 0)
        assertEquals(listOf(Triple(2L, 1000_00L, 0L)), moves(t))
        assertEquals(listOf(1000_00L, 1000_00L, 0L), t.levels)
        assertEquals(listOf(Triple(2L, 1000_00L, 0L)), moves(Limits.track(ops.take(2), 0, Point(9, 0, 150_00))))
        assertEquals(0, Limits.track(ops.take(2), 1000_00, Point(9, 0, 1150_00)).moves.size)
    }

    @Test fun `two cuts in a row`() {
        val t = Limits.track(listOf(Point(1, 0, 5000_00), Point(2, -1_00, 2999_00), Point(3, -1_00, 998_00)), 1000_00)
        assertEquals(listOf(Triple(1L, 5000_00L, 3000_00L), Triple(2L, 3000_00L, 1000_00L)), moves(t))
    }

    @Test fun `other gaps are not a limit`() {
        assertEquals(0, Limits.track(listOf(Point(1, 0, 900_00), Point(2, -50_00, 1350_00)), 0).moves.size)
        assertEquals(0, Limits.track(listOf(Point(1, 0, 900_00), Point(2, -50_00, 812_34)), 0).moves.size)
        // Swapped rows of the same second.
        assertEquals(0, Limits.track(listOf(Point(1, 0, 1000_00), Point(2, -200_00, 700_00), Point(2, -100_00, 900_00), Point(3, -100_00, 600_00)), 0).moves.size)
        assertEquals(0, Limits.track(listOf(Point(1, 0, null), Point(2, -50_00, 100_00)), 0).moves.size)
    }

    @Test fun `a cancelled hold nearby does not hide the cut`() {
        val t = Limits.track(listOf(Point(1, 0, 1500_00), Point(2, -100_00, 1500_00), Point(3, -50_00, 450_00)), 0)
        assertEquals(listOf(Triple(2L, 1000_00L, 0L)), moves(t))
    }

    @Test fun `saved balances tell the old limit`() {
        // The gap is uneven: a cancelled hold of 37 UAH came together with the cut.
        val ops = listOf(Point(1, 0, 1500_00, 500_00), Point(2, -100_00, 1400_00, 400_00), Point(3, -50_00, 387_00, 387_00))
        val t = Limits.track(ops, 0)
        assertEquals(listOf(Triple(2L, 1000_00L, 0L)), moves(t))
        assertEquals(listOf(1000_00L, 1000_00L, 0L), t.levels)
        assertEquals(0, Limits.track(ops.take(2), 1000_00).moves.size)
        assertEquals(0, Limits.track(listOf(Point(1, 0, 500_00, 500_00)), 1000_00).moves.size)
    }

    @Test fun `news of the limit are told from purchases`() {
        assertTrue(Limits.isNews("Кредитний ліміт змінено", "Тепер він 0₴"))
        assertTrue(Limits.isNews("monobank", "Кредитний ліміт на Чорній картці зменшено до 0₴"))
        assertTrue(!Limits.isNews("👉💳 10.00₴", "З Білої картки\nБаланс -1 004.46₴\nКредитний ліміт зменшено на 10₴ до 5004.46₴"))
        assertTrue(!Limits.isNews("АТБ", "−412.80₴\nЗ Чорної картки"))
        assertEquals(1000_00L to 0L, Limits.sums("limit:a:100000:0:1"))
    }

    @Test fun `one change is written once`() {
        val m = Limits.Move(1000, 1000_00, 0)
        val id = Limits.newId("a", m.from, m.to, emptyList())
        assertTrue(Limits.isLimit(id))
        assertTrue(Limits.written("a", m, mapOf(id to 5000L)))
        assertTrue(Limits.written("a", m, mapOf(id to null)))
        assertFalse(Limits.written("a", m, mapOf(id to 500L)))
        assertFalse(Limits.written("b", m, mapOf(id to 5000L)))
        assertEquals(id.dropLast(1) + "2", Limits.newId("a", m.from, m.to, listOf(id)))
    }
}
