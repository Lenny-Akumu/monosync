package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BudgetsTest {
    @Test
    fun `every currency has its own limits`() {
        val main = mapOf("Кафе" to 300_000L)
        val more = mapOf(Budgets.key(Currency.EUR, "Кафе") to 6_000L, Budgets.key(Currency.USD, "Таксі") to 2_000L)
        assertEquals(main, Budgets.of(Currency.UAH, main, more))
        assertEquals(mapOf("Кафе" to 6_000L), Budgets.of(Currency.EUR, main, more))
        assertEquals(emptyMap<String, Long>(), Budgets.of(Currency.PLN, main, more))
        assertEquals(setOf(Currency.UAH, Currency.EUR, Currency.USD), Budgets.currencies(main, more))
    }

    @Test
    fun `usual spending skips months without operations`() {
        assertEquals(mapOf("a" to 150L, "b" to 50L), Budgets.usual(listOf(mapOf("a" to 100L, "b" to 100L), emptyMap(), mapOf("a" to 200L)), mapOf("a" to 9L)))
        assertEquals(mapOf("a" to 9L), Budgets.usual(listOf(emptyMap()), mapOf("a" to 9L)))
    }

    @Test
    fun `steps go through round numbers and back`() {
        assertEquals(310_000, Budgets.more(300_000)); assertEquals(290_000, Budgets.less(300_000))
        assertEquals(6_00L * 10, Budgets.suggest(55_30)); assertEquals(320_000, Budgets.suggest(315_000))
        assertEquals(0, Budgets.less(500)); assertEquals(500, Budgets.more(0))
        var v = 0L
        repeat(60) { val n = Budgets.more(v); assertEquals(v, Budgets.less(n)); v = n }
    }
}
