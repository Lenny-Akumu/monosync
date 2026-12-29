package ua.monosync.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.monosync.core.ai.AiChat
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiTool
import ua.monosync.core.ai.readLoan

class LoanShotTest {
    private val today = LocalDate.of(2026, 12, 28)
    private val blank = Loan("a", "", 980, 0, 0, 0, today.plusMonths(1).toEpochDay())

    private fun read(answer: String?) = object : AiClient {
        override fun chat(system: String, tools: List<AiTool>): AiChat = error("")
        override fun json(system: String, user: String, schema: JsonObject, photos: List<ByteArray>) = answer
        override fun models() = emptyList<String>()
        override fun close() {}
    }.readLoan(ByteArray(0), today)

    private fun state(l: Loan) = Loans.all(listOf(l), emptyList(), today).single()

    @Test fun details() {
        val l = read("""{"name":"Фен Philips","kind":"parts","currency":"UAH","price":12999,"payment":928.5,"payments_total":14,"payments_made":13,"left":0,"first_date":"2025-12-03","next_date":"","payments":[]}""").over(blank, today)
        assertEquals("Фен Philips", l.name); assertEquals(1_299_900, l.sum); assertEquals(92_850, l.payment); assertEquals(14, l.count)
        val s = state(l)
        assertEquals(13, s.paidCount); assertEquals(LocalDate.of(2027, 1, 3), s.next)
        assertEquals(14, s.schedule.size); assertEquals(LocalDate.of(2025, 12, 3), s.schedule[0].day); assertEquals(1, s.schedule.count { !it.paid })
        assertEquals(s.total, s.schedule.sumOf { it.sum })
    }

    @Test fun scheduleOnly() {
        val l = read("""{"name":"","kind":"","currency":"UAH","price":0,"payment":0,"payments_total":0,"payments_made":0,"left":0,"first_date":"","next_date":"","payments":[
            {"date":"2026-10-05","amount":1000,"paid":true},{"date":"2026-11-07","amount":1000,"paid":true},{"date":"2026-12-05","amount":1000,"paid":true},{"date":"2027-01-05","amount":1000,"paid":false}]}""").over(blank.copy(name = "Авто"), today)
        val s = state(l)
        assertEquals("Авто", l.name); assertEquals(4, l.count); assertEquals(3, s.paidCount); assertEquals(400_000, s.total)
        assertEquals(LocalDate.of(2026, 11, 7), s.schedule[1].day); assertEquals(LocalDate.of(2027, 1, 5), s.next)
    }

    @Test fun correctsAnOldOne() {
        val old = blank.copy(name = "Фен", sum = 1_299_900, payment = 92_850, count = 14, first = LocalDate.of(2025, 12, 3).toEpochDay(), before = 14, color = "#112233")
        val l = LoanShot(left = 185_700).over(old, today)
        assertEquals("Фен", l.name); assertEquals("#112233", l.color); assertEquals(12, state(l).paidCount)
        assertEquals(old.first, l.first); assertEquals(14, l.count)
        val more = LoanShot(pays = listOf(LoanShotPay(LocalDate.of(2026, 11, 3), 92_850, true), LoanShotPay(LocalDate.of(2026, 12, 3), 92_850, true)), paid = 13)
        val twice = more.over(more.over(l, today), today)
        assertEquals(2, twice.history.size); assertEquals(13, state(twice).paidCount); assertEquals(old.first, twice.first)
        assertEquals(12, state(LoanShot(first = LocalDate.of(2026, 1, 3), next = LocalDate.of(2027, 1, 3)).over(old, today)).paidCount)
        assertEquals(LocalDate.of(2026, 1, 3).toEpochDay(), LoanShot(paid = 12, next = LocalDate.of(2027, 1, 3)).over(old, today).first)
    }

    @Test fun datesAsPrinted() {
        fun d(s: String, past: Boolean = false) = ShotDate.parse(s, today, past)?.toString()
        assertEquals("2027-01-03", d("3 січня 2027")); assertEquals("2027-01-03", d("03.01.27 р.")); assertEquals("2027-01-03", d("2027-01-03"))
        assertEquals("2026-12-05", d("5 грудня", true)); assertEquals("2027-01-05", d("5 січ.")); assertEquals("2026-10-05", d("05.10", true)); assertEquals("2026-03-04", d("Mar 4, 2026"))
        assertEquals("2026-05-09", d("9 травня 2026")); assertEquals(null, d("завтра")); assertEquals(null, d("31.02.2026"))
        val s = read("""{"name":"Ноутбук","price":0,"payment":0,"payments_total":0,"payments_made":0,"left":0,"first_date":"","next_date":"","payments":[
            {"date":"5 листопада","amount":2500,"paid":true},{"date":"5 грудня","amount":2500,"paid":true},{"date":"5 січня","amount":2500,"paid":false}]}""").over(blank, today)
        assertEquals(listOf("2026-11-05", "2026-12-05", "2027-01-05"), state(s).schedule.map { "${it.day}" }); assertEquals(2, state(s).paidCount)
    }

    @Test fun smallModelMistakes() {
        val a = read("""{"name":"Фен","kind":"parts","currency":"UAH","price":12999,"payment":928.5,"payments_total":14,"payments_made":0,"left":1857,"first_date":"3 січня 2027","next_date":"3 січня 2026",
            "payments":[{"date":"3 січня 2027","amount":928.5,"paid":false},{"date":"3 січня 2026","amount":928.5,"paid":false}]}""").over(blank, today)
        assertEquals(12, state(a).paidCount); assertEquals(LocalDate.of(2026, 1, 3).toEpochDay(), a.first); assertEquals(LocalDate.of(2027, 1, 3), state(a).next)
        val b = read("""{"name":"Ноутбук","price":2500,"payment":2500,"payments_total":4,"payments_made":3,"left":2500,"first_date":"5 вересня","next_date":"5 жовтня","payments":[]}""").over(blank, today)
        assertEquals(2, state(LoanShot(payment = 100, count = 4, paid = 1, pays = listOf(LoanShotPay(today.minusMonths(1), 100, true), LoanShotPay(today, 100, true))).over(blank, today)).paidCount)
        assertEquals(1_000_000, b.sum); assertEquals(3, state(b).paidCount)
    }

    @Test fun refusesOther() {
        assertThrows(AiException::class.java) { read(null) }
        val e = assertThrows(AiException::class.java) { read("""{"name":"кіт","price":5,"payments":[]}""") }
        assertTrue(e.message!!.contains("скріншот"))
    }
}
