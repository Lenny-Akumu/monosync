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
        assertEquals("5–6, 20", pay.main.dates)
        assertEquals(pay, Salary.parse("980;4000000;4500000;5,6,20"))
        assertNull(Salary.parse("off")); assertNull(Salary.parse(null)); assertNull(Salary.parse("980;5;1;3"))
        val book = SortBook().salary(pay)
        assertEquals(pay, book.salary)
        assertNull(book.salary(null).salary)
        assertTrue(pay.main.sums(uah), pay.main.sums(uah).contains("–") && pay.main.sums(uah).endsWith("₴"))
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
        fun next(paid: List<String>, today: String) = pay.next(paid.map { tx(it, it, 42000, "ТОВ") }, d(today), zone)!!
        assertEquals(d("2027-01-06"), next(listOf("2026-12-18"), "2026-12-18").day)
        assertEquals(d("2026-12-20"), next(listOf("2026-12-04"), "2026-12-05").day)
        next(listOf("2026-12-04"), "2026-12-22").let { assertEquals(d("2026-12-23"), it.day); assertTrue(it.late) }
        assertEquals(d("2027-01-06"), next(listOf("2026-12-04"), "2026-12-25").day)
        assertEquals(d("2027-01-06"), next(emptyList(), "2026-12-22").day)
        assertEquals(d("2027-02-28"), Salary(1, 2, uah, setOf(31)).next(emptyList(), d("2027-02-10"), zone)!!.day)
    }

    @Test fun freeMoneyWaitsForIt() {
        val card = AiAccount("Чорна", "card", 1_000_000, 0, uah)
        val f = Forecast.free(listOf(card), emptyList(), emptyList(), emptyList(), uah, d("2026-12-10"), zone, pay)!!
        assertTrue(f.payday); assertEquals(d("2026-12-20"), f.until); assertEquals(10, f.days)
        assertNull(Forecast.free(listOf(AiAccount("$", "card", 100, 0, Currency.USD)), emptyList(), emptyList(), emptyList(), Currency.USD, d("2026-12-10"), zone, pay)!!.salary)
    }

    @Test fun advanceAndTheRest() {
        val s = Salary(980, PayPart(2_500_000, 3_000_000, setOf(28, 29, 30, 31)), PayPart(1_000_000, 1_200_000, setOf(3, 4, 5)))
        assertEquals(s, Salary.parse(s.encode()))
        val a = tx("a", "2026-12-04", 11000, "ТОВ"); val b = tx("b", "2026-11-30", 27000, "ТОВ"); val x = tx("x", "2026-12-15", 11000, "Хтось")
        assertEquals(setOf("a", "b"), Salary.find(listOf(a, b, x), s, SortBook(), zone))
        s.next(listOf(a), d("2026-12-10"), zone)!!.let { assertEquals(d("2026-12-31"), it.day); assertFalse(it.advance) }
        s.next(listOf(a, tx("e", "2026-12-29", 26000, "ТОВ")), d("2026-12-29"), zone)!!.let { assertEquals(d("2027-01-05"), it.day); assertTrue(it.advance && it.sums.contains("10")) }
    }

    @Test fun byTheHourAfterShift() {
        val s = Salary(980, PayPart(1, 1), rate = Rate(15_000, true, 6.0, 10.0, setOf(1, 2, 3), PaidBy.SHIFT))
        assertEquals(s, Salary.parse(s.encode()))
        assertEquals(PayPart(90_000, 150_000), s.rate!!.shift)
        val l = listOf(tx("a", "2026-12-07", 1200, "Кафе"), tx("b", "2026-12-08", 900, "Кафе"), tx("c", "2026-12-09", 1000, "Друг"), tx("d", "2026-12-10", 5000, "Кафе"))
        assertEquals(setOf("a", "b"), Salary.find(l, s, SortBook(), zone))
        assertNull(s.next(l, d("2026-12-10"), zone))
        val f = Forecast.free(listOf(AiAccount("Чорна", "card", 1_000_000, 0, uah)), l, emptyList(), emptyList(), uah, d("2026-12-10"), zone, s, setOf("a", "b"))!!
        assertFalse(f.salary == null); assertEquals(210_000, f.earned)
    }

    @Test fun byTheDayWeeklyAndOnDates() {
        val w = Salary(980, PayPart(1, 1), rate = Rate(100_000, false, work = setOf(1, 2, 3, 4, 5), paid = PaidBy.WEEK, payday = 5))
        val l = listOf(tx("a", "2026-12-04", 5000, "Склад"), tx("b", "2026-12-11", 3000, "Склад"), tx("c", "2026-12-08", 3000, "Склад"))
        assertEquals(setOf("a", "b"), Salary.find(l, w, SortBook(), zone))
        assertEquals(d("2026-12-18"), w.next(l.take(2), d("2026-12-11"), zone)!!.day)
        val m = Salary(980, PayPart(1, 1, setOf(10)), rate = Rate(100_000, false))
        assertEquals(setOf("x", "y"), Salary.find(listOf(tx("x", "2026-12-10", 21000, "Склад"), tx("y", "2026-11-10", 17000, "Склад"), tx("z", "2026-12-20", 17000, "Склад")), m, SortBook(), zone))
        assertNull(Salary.parse(Salary(980, PayPart(1, 1), rate = Rate(100_000, false)).encode()))
    }
}

class MissedPayTest {
    private val zone = java.time.ZoneId.of("Europe/Kyiv")
    private fun at(s: String) = java.time.LocalDateTime.parse(s)
    private fun tx(day: String, sum: Long, name: String, id: String = day + name) = ua.monosync.core.ai.AiTx(at(day + "T12:00").atZone(zone).toInstant().toEpochMilli(), sum, Currency.UAH, name, null, null, null, id = id)
    private val book = ua.monosync.core.ai.SortBook()
    private val plan = Salary(980, PayPart(2_000_000, 2_500_000, setOf(5, 6, 7)), PayPart(500_000, 700_000, setOf(20)))

    @org.junit.Test fun asksAfterThePayday() {
        fun ask(now: String, paid: List<ua.monosync.core.ai.AiTx> = emptyList(), b: ua.monosync.core.ai.SortBook = book) = plan.missed(paid, b, at(now), zone)
        org.junit.Assert.assertNull(ask("2026-05-07T12:00"))
        val m = ask("2026-05-07T20:00")!!
        org.junit.Assert.assertEquals("2026-05-05", m.id); org.junit.Assert.assertFalse(m.advance)
        org.junit.Assert.assertNotNull(ask("2026-05-14T10:00")); org.junit.Assert.assertNull(ask("2026-05-15T10:00"))
        org.junit.Assert.assertTrue(ask("2026-05-21T10:00")!!.advance)
        org.junit.Assert.assertNull(ask("2026-05-08T10:00", listOf(tx("2026-05-06", 2_200_000, "ТОВ"))))
        org.junit.Assert.assertNull(ask("2026-05-08T10:00", b = book.payday(m.id, false)))
        val later = book.paydayLater(m.id, java.time.LocalDate.parse("2026-05-09"))
        org.junit.Assert.assertNull(ask("2026-05-08T10:00", b = later)); org.junit.Assert.assertNotNull(ask("2026-05-09T10:00", b = later))
        // An answered payday is not waited for any more.
        org.junit.Assert.assertEquals("2026-05-20", plan.next(emptyList(), java.time.LocalDate.parse("2026-05-06"), zone, book.payday(m.id, true))!!.day.toString())
    }

    @org.junit.Test fun offersAlikeIncomes() {
        val m = plan.missed(emptyList(), book, at("2026-05-08T10:00"), zone)!!
        val all = listOf(tx("2026-05-06", 1_500_000, "Хтось"), tx("2026-05-07", 10_000, "Друг"), tx("2026-04-20", 2_200_000, "Склад"), tx("2026-05-06", -5_000, "АТБ"))
        org.junit.Assert.assertEquals(listOf("Хтось", "Друг"), Salary.like(m, all, emptySet(), book, zone).map { it.description })
    }

    @org.junit.Test fun cashAnswerCounts() {
        val m = plan.missed(emptyList(), book, at("2026-05-08T10:00"), zone)!!
        val t = ua.monosync.core.ai.AiTx(m.time(at("2026-05-08T10:00"), zone), 2_100_000, Currency.UAH, m.name, null, null, null, id = "c")
        org.junit.Assert.assertEquals(setOf("c"), Salary.find(listOf(t), plan, book, zone))
        org.junit.Assert.assertNull(plan.missed(listOf(t), book, at("2026-05-08T10:00"), zone))
    }

    @org.junit.Test fun asksAboutShifts() {
        val s = Salary(980, PayPart(100_000, 100_000), rate = Rate(100_000, false, paid = PaidBy.SHIFT))
        // Monday, then Sunday after a worked Friday.
        org.junit.Assert.assertNull(s.missed(emptyList(), book.payday("2026-05-08", true), at("2026-05-10T10:00"), zone))
        org.junit.Assert.assertEquals("2026-05-11", s.missed(emptyList(), book, at("2026-05-11T20:00"), zone)!!.id)
        org.junit.Assert.assertNull(s.missed(listOf(tx("2026-05-11", 100_000, "Х")), book, at("2026-05-11T20:00"), zone))
    }
}
