package ua.monosync.core

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class LoansTest {
    private val today = LocalDate.of(2026, 6, 20)
    private fun day(m: Int, d: Int) = LocalDate.of(2026, m, d).toEpochDay()
    private val tv = Loan("a", "Телевізор", 980, 1_000_000, 100_000, 10, day(3, 15), match = setOf("rozetka"))

    @Test fun countsPayments() {
        val ops = listOf(LoanOp(day(3, 15), "Rozetka", 100_000, 980), LoanOp(day(4, 16), "Rozetka", 100_000, 980), LoanOp(day(4, 20), "Rozetka", 38_000, 980), LoanOp(day(5, 15), "Сільпо", 100_000, 980))
        val s = Loans.all(listOf(tv), ops, today).single()
        assertEquals(2, s.paidCount); assertEquals(800_000, s.left); assertEquals(LocalDate.of(2026, 5, 15), s.next); assertTrue(s.late)
        assertEquals(200_000, s.due(YearMonth.of(2026, 6)))
        assertEquals(300_000, s.due(YearMonth.of(2026, 7)))
        assertEquals(LocalDate.of(2026, 12, 15), s.last)
        assertEquals(0, s.overpay)
        val more = Loans.all(listOf(tv.copy(before = 1, marks = listOf(LoanMark(day(6, 1), 50_000)))), ops, today).single()
        assertEquals(3, more.paidCount); assertEquals(650_000, more.left); assertFalse(more.late.not())
        assertEquals(50_000, more.due(YearMonth.of(2026, 6)))
    }

    @Test fun closes() {
        val s = Loans.all(listOf(tv.copy(before = 9)), listOf(LoanOp(day(6, 15), "Rozetka", 100_000, 980), LoanOp(day(6, 16), "Rozetka", 100_000, 980)), today).single()
        assertTrue(s.done); assertEquals(null, s.next); assertEquals(1, s.ops.size); assertEquals(0, s.due(YearMonth.of(2026, 6)))
    }

    @Test fun typedNumberWins() {
        val ops = (3..12).map { LoanOp(day(it, 15), "Rozetka", 100_000, 980) }
        val end = LocalDate.of(2026, 12, 20)
        fun paid(l: Loan, more: List<LoanOp> = emptyList()) = Loans.all(listOf(l), ops + more, end).single().paidCount
        val auto = tv.copy(before = 1)
        assertEquals(10, paid(auto))
        val typed = Loans.withPaid(auto.copy(marks = listOf(LoanMark(day(11, 1), 100_000))), 7, end)
        assertEquals(7, paid(typed)); assertEquals(0, paid(Loans.withPaid(auto, 0, end)))
        assertEquals(8, paid(typed, listOf(LoanOp(end.toEpochDay() + 5, "Rozetka", 100_000, 980))))
        assertEquals(8, paid(typed.copy(marks = listOf(LoanMark(end.toEpochDay(), 100_000)))))
        assertEquals(10, paid(Loans.withPaid(typed, null, end)))
    }

    @Test fun twoLoansOfOneShop() {
        val ops = (3..5).flatMap { m -> listOf(LoanOp(day(m, 15), "Rozetka", 100_000, 980), LoanOp(day(m, 15), "Rozetka", 100_000, 980)) }
        assertEquals(listOf(3, 3), Loans.all(listOf(tv, tv.copy(id = "b")), ops, today).map { it.paidCount })
    }

    @Test fun payments() {
        assertEquals(888_488, Loans.annuity(10_000_000, 12, 12.0))
        assertEquals(100_000, Loans.annuity(1_000_000, 10, 0.0))
        assertEquals(119_000, Loans.withFee(1_000_000, 10, 1.9))
        assertEquals(33_334, Loans.annuity(100_000, 3, 0.0))
        assertEquals(100_000, Loans.total(tv.copy(sum = 100_000, payment = 33_334, count = 3)))
        assertEquals(190_000, LoanState(tv.copy(payment = 119_000), emptyList(), today).overpay)
    }

    @Test fun hints() {
        val ops = listOf(LoanOp(day(5, 10), "Покупка частинами Comfy", 50_000, 980), LoanOp(day(6, 10), "Покупка частинами Comfy", 50_000, 980), LoanOp(day(6, 1), "Погашення кредиту", 70_000, 980), LoanOp(day(6, 1), "Кредитна картка", 70_000, 980))
        val h = Loans.hints(emptyList(), ops, today)
        assertEquals(listOf(true, false), h.map { it.parts }); assertEquals(2, h.first().seen)
        assertEquals(1, Loans.hints(listOf(Loans.skip(h.first())), ops, today).size)
        assertTrue(Loans.all(listOf(Loans.skip(h.first())), ops, today).isEmpty())
    }
}
