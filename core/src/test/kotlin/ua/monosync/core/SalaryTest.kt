package ua.monosync.core

import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.SortBook
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class SalaryTest {
    private val uah = Currency.UAH
    private val zone = ZoneOffset.UTC
    private val pay = Salary(4_000_000, 4_500_000, uah, setOf(5, 6, 20))
    private fun d(s: String) = LocalDate.parse(s)
    private fun tx(id: String, day: String, sum: Long, who: String, cur: Currency = uah, transfer: Boolean = false) =
        AiTx(d(day).atTime(12, 0).toInstant(zone).toEpochMilli(), sum * 100, cur, who, null, null, null, transfer, id = id)
    private fun find(vararg t: AiTx, book: SortBook = SortBook()) = Salary.find(t.toList(), pay, book, zone)

    @Test fun keepsItself() {
        assertEquals(pay, Salary.parse(pay.encode()))
        assertEquals("5–6, 20", pay.dates)
        assertNull(Salary.parse("off")); assertNull(Salary.parse(null)); assertNull(Salary.parse("980;5;1;3"))
        val book = SortBook().salary(pay)
        assertEquals(pay, book.salary)
        assertNull(book.salary(null).salary)
        assertTrue(pay.sums, pay.sums.contains("–") && pay.sums.endsWith("₴"))
    }

    @Test fun bySumAndDay() {
        assertEquals(setOf("a", "b"), find(tx("a", "2026-12-04", 42000, "ТОВ Ромашка"), tx("b", "2026-12-21", 40000, "ТОВ Ромашка"), tx("c", "2026-12-13", 42000, "Хтось"), tx("d", "2026-12-05", 900, "Друг"),
            tx("e", "2026-12-20", 42000, "Своя", transfer = true), tx("f", "2026-12-20", 42000, "Долари", Currency.USD), tx("g", "2026-12-05", -42000, "Ноутбук")))
        assertEquals(setOf("a"), find(tx("a", "2026-12-05", 41000, "Перший"), tx("b", "2026-12-08", 44000, "Другий")))
    }

    @Test fun wordsAndAnswers() {
        val all = arrayOf(tx("a", "2026-12-05", 41000, "Іван П."), tx("b", "2026-12-06", 31000, "Аванс за грудень"))
        assertEquals(setOf("b"), find(*all))
        assertEquals(setOf("a", "b"), find(*all, book = SortBook().paySay(all[0].key, true)))
        assertEquals(emptySet<String>(), find(all[0], book = SortBook().paySay(all[0].key, false)))
        assertEquals(emptySet<String>(), find(all[0], book = SortBook(mapOf("v|" + all[0].key to "no"))))
        val two = arrayOf(tx("a", "2026-12-05", 41000, "Перший"), tx("b", "2026-12-08", 44000, "ТОВ Робота"))
        assertEquals(setOf("b"), find(*two, book = SortBook(mapOf("v|" + two[1].key to "yes"))))
        assertEquals(listOf("a"), Salary.doubts(all.toList() + tx("c", "2026-11-05", 41000, "Іван П."), pay, SortBook(), zone).map { it.id })
        assertTrue(Salary.named("моя зарплата") && Salary.named("ЗП грудень")); assertFalse(Salary.named("зпродаж"))
    }

    @Test fun nextPayday() {
        fun next(paid: List<String>, today: String) = pay.next(paid.map(::d), d(today))
        assertEquals(d("2027-01-06"), next(listOf("2026-12-18"), "2026-12-18").day)
        assertEquals(d("2026-12-20"), next(listOf("2026-12-04"), "2026-12-05").day)
        next(listOf("2026-12-04"), "2026-12-22").let { assertEquals(d("2026-12-23"), it.day); assertTrue(it.late) }
        assertEquals(d("2027-01-06"), next(listOf("2026-12-04"), "2026-12-25").day)
        assertEquals(d("2027-01-06"), next(emptyList(), "2026-12-22").day)
        assertEquals(d("2027-02-28"), Salary(1, 2, uah, setOf(31)).next(emptyList(), d("2027-02-10")).day)
    }

    @Test fun freeMoneyWaitsForIt() {
        val card = AiAccount("Чорна", "card", 1_000_000, 0, uah)
        val f = Forecast.free(listOf(card), emptyList(), emptyList(), emptyList(), uah, d("2026-12-10"), zone, pay)!!
        assertTrue(f.payday); assertEquals(d("2026-12-20"), f.until); assertEquals(10, f.days)
        assertNull(Forecast.free(listOf(AiAccount("$", "card", 100, 0, Currency.USD)), emptyList(), emptyList(), emptyList(), Currency.USD, d("2026-12-10"), zone, pay)!!.salary)
    }
}
