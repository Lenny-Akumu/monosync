package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReceiptTest {
    private fun receipt(vararg items: Pair<String?, Long>, currency: Currency = Currency.UAH) =
        Receipt(items.map { ReceiptItem("x", it.second, it.first) }, items.sumOf { it.second }, currency)

    @Test fun exact() = assertEquals(mapOf("a" to 300L, "b" to 200L), receipt("a" to 100, "b" to 200, "a" to 200).split(500, "m", Currency.UAH))

    @Test fun missedLinesStayInMainCategory() = assertEquals(mapOf("a" to 300L, "m" to 200L), receipt("a" to 300).split(500, "m", Currency.UAH))

    @Test fun unknownItemsGoToMainCategory() = assertEquals(mapOf("m" to 100L, "a" to 100L), receipt(null to 100, "a" to 100).split(200, "m", Currency.UAH))

    @Test fun discountAndRoundingKeepTheSum() {
        val parts = receipt("a" to 333, "b" to 333, "c" to 335).split(1000, null, Currency.UAH)
        assertEquals(1000L, parts.values.sum())
        assertEquals(mapOf("a" to 900L), receipt("a" to 1000, "b" to -100).split(900, "b", Currency.UAH))
    }

    @Test fun otherCurrencyIsProportional() = assertEquals(mapOf("a" to 3000L, "b" to 1000L), receipt("a" to 60, "b" to 20, currency = Currency.EUR).split(4000, "m", Currency.UAH))

    @Test fun nothingToSplit() = assertEquals(mapOf("m" to 500L), receipt("a" to -5).split(500, "m", Currency.UAH))

    @Test fun json() {
        val r = Receipt(listOf(ReceiptItem("Сир \"Гауда\"", 120, "id"), ReceiptItem("Мило", -5, null)), 115, Currency.UAH, "АТБ", "2026-12-20")
        assertEquals(r, Receipt.fromJson(r.toJson()))
        assertEquals(true, r.toJson().contains("\"c\":\"id\""))
        assertNull(Receipt.fromJson("{}")); assertNull(Receipt.fromJson(null)); assertNull(Receipt.fromJson("oops"))
    }

    @Test fun whenAndFromWhere() {
        val now = java.time.LocalDateTime.of(2026, 12, 28, 12, 0)
        fun r(date: String?, time: String? = null, cur: Currency? = Currency.UAH, cash: Boolean? = null, last4: String? = null) = Receipt(emptyList(), 1, cur, null, date, time, cash, last4)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 27, 18, 5), r("2026-12-27", "18:05").bought(now))
        assertEquals(12, r("2026-12-27").bought(now)!!.hour)
        assertNull(r("2026-12-29").bought(now)); assertNull(r("2026-12-28", "15:00").bought(now)); assertNull(r(null).bought(now))
        val list = listOf(Payer("a", 980, "1111", false), Payer("b", 980, "2222", false), Payer("e", 978, "3333", false), Payer("box", 980, null, true))
        assertEquals("b", r(null, last4 = "2222").payer(list, "a")); assertEquals("box", r(null, cash = true).payer(list, "a"))
        assertEquals("e", r(null, cur = Currency.EUR).payer(list, "a")); assertEquals("a", r(null).payer(list, "a"))
        assertEquals("a", r(null, cash = false).payer(list, "box")); assertEquals("a", r(null, cur = Currency.USD).payer(list, "a"))
    }
}
