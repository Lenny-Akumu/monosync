package ua.monosync.core

import org.junit.Test
import org.junit.Assert.assertEquals

class VeilTest {
    private fun plain(s: String) = Veil.text(s).replace(Regex("[\\u00A0\\u202F]"), " ")

    @Test fun hidesSums() {
        assertEquals("•••• ₴", plain(Money.format(1_248_055)))
        assertEquals("•••• ₴", plain(Money.format(-48_600, signed = true)))
        assertEquals("•••• ₴ кредитних | •••• ₴ власних", Veil.text("10 000 ₴ кредитних | 2 481 ₴ власних"))
        assertEquals("•••• zł · •••• CHF", Veil.text("12,50 zł · 1 000 CHF"))
        for (c in Currency.entries) assertEquals("•••• ${c.symbol}", plain(Money.formatShort(1_234_567_00, c)))
    }

    @Test fun keepsOtherNumbers() {
        listOf("•• 4417", "30 грудня, 12:00", "+73% проти минулого", "5 карток", "Топ-3", "2026", "10 krokiv").forEach { assertEquals(it, Veil.text(it)) }
        assertEquals("30 грудня · •••• ₴", Veil.text("30 грудня · 1 200 ₴"))
    }

    @Test fun rangesMatchText() {
        val s = "Чорна 4417 · 12 480,55 ₴, борг 3 ₴"
        assertEquals(listOf("12 480,55", "3"), Veil.ranges(s).map { s.substring(it) })
    }
}
