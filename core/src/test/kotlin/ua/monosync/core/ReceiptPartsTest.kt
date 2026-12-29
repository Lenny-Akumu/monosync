package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptPartsTest {
    private fun lines(vararg parts: String) = parts.flatMapIndexed { i, p ->
        p.split(", ").map { s -> s.removeSuffix("*").split(' ').let { SeenLine(ReceiptItem(it[0], it[1].toLong() * 100, null), i + 1, s.endsWith("*")) } }
    }

    private fun join(total: Long?, marked: Boolean, vararg parts: String) =
        ReceiptParts.join(lines(*parts), total?.let { it * 100 }, marked).joinToString { "${it.name} ${it.amount / 100}" }

    @Test fun overlapCountsOnce() {
        assertEquals("сир 90, хліб 20, сік 30", join(140, false, "сир 90, хліб 20", "хліб 20, сік 30"))
        assertEquals("сир 90, хліб 20, сік 30, чай 50", join(190, false, "сир 90, хліб 20", "хліб 20, сік 30", "хліб 20, сік 30, чай 50"))
    }

    @Test fun equalPurchasesStay() {
        assertEquals("сир 90, хліб 20, хліб 20, сік 30", join(160, false, "сир 90, хліб 20", "хліб 20, сік 30"))
        assertEquals("сир 90, хліб 20, хліб 20, сік 30", join(160, false, "сир 90, хліб 20, хліб 20", "хліб 20, хліб 20, сік 30"))
        assertEquals("хліб 20, хліб 20, хліб 20, сік 30", join(90, false, "хліб 20, хліб 20", "хліб 20, хліб 20, сік 30"))
    }

    @Test fun totalCorrectsTheModel() {
        assertEquals("сир 90, хліб 20, сік 30", join(140, true, "сир 90, хліб 20", "хліб 20, сік 30"))
        assertEquals("сир 90, хліб 20, хліб 20, сік 30", join(160, true, "сир 90, хліб 20", "хліб 20*, сік 30"))
    }

    @Test fun withoutTotalTheModelDecides() {
        assertEquals("сир 90, хліб 20, сік 30", join(null, true, "сир 90, хліб 20", "хліб 20*, сік 30"))
        assertEquals("сир 90, хліб 20, хліб 20, сік 30", join(null, true, "сир 90, хліб 20", "хліб 20, сік 30"))
        assertEquals("сир 90, хліб 20, сік 30", join(null, true, "сир 90, хліб 20", "сир 90, хліб 20, сік 30"))
        assertEquals("сир 90, хліб 20, сік 30", join(null, false, "сир 90, хліб 20", "хліб 20, сік 30"))
    }

    @Test fun partsWithoutOverlapAndNamesReadDifferently() {
        assertEquals("сир 90, сік 30", join(120, false, "сир 90", "сік 30"))
        assertEquals("сир 90, молоко2,5% 45, сік 30", join(165, false, "сир 90, молоко2,5% 45", "молоко2.5% 45, сік 30"))
        assertEquals("сир 90, хліб 20, чай 20", join(130, false, "сир 90, хліб 20", "чай 20"))
    }

    @Test fun manyEqualLinesEndInTime() {
        val same = List(40) { "хліб 20" }.joinToString()
        assertEquals(60, join(1200, false, same, same, same).split(", ").size)
        join(7, false, same, same, same, same, same)
    }
}
