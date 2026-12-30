package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovesTest {
    @Test fun `the title names the other card`() {
        assertTrue(Moves.fits("З Чорної картки", true, "black", 980))
        assertFalse(Moves.fits("З Чорної картки", true, "madeInUkraine", 980))
        assertFalse(Moves.fits("З Чорної картки", true, "black", 978))
        assertTrue(Moves.fits("З єврової картки", true, "black", 978))
        assertFalse(Moves.fits("На білу картку", false, "black", 980))
        assertTrue(Moves.fits("На білу картку", false, "white", 980))
    }

    @Test fun `other titles say nothing`() {
        for (t in listOf("Переказ на картку", "Bro", "до Банки", "З картки ПУМБ", "На зелену картку")) {
            assertNull(Moves.named(t, true)); assertNull(Moves.named(t, false))
        }
        assertNull(Moves.named("З Чорної картки", false))
        assertEquals("чорн", Moves.named("З Чорної картки", true))
    }
}
