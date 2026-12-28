package ua.monosync.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SubLoanTest {
    @Test fun startsWithTheFirstPayment() {
        val day = LocalDate.of(2026, 6, 5)
        val ops = (0L..3L).map { LoanOp(day.plusMonths(it).toEpochDay(), "Rozetka", 100_00, 980) } + LoanOp(day.minusMonths(2).toEpochDay(), "Rozetka", 990_00, 980)
        val l = Loans.ofSub("Телефон", setOf(ops[0].key), 100_00, 980, 0, ops)
        assertEquals(day.toEpochDay(), l.first)
        val s = Loans.all(listOf(l.copy(count = 10, sum = 1000_00)), ops, day.plusMonths(3)).single()
        assertEquals(4, s.paidCount); assertEquals(600_00L, s.left)
    }

    @Test fun startsWithTheNextOneWhenNothingWasPaid() = assertEquals(777L, Loans.ofSub("X", setOf("x"), 5, 980, 777, emptyList()).first)
}
