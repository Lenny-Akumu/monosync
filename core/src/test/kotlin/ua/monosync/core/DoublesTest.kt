package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DoublesTest {
    private val min = 60_000L
    private fun row(id: String, at: Long, card: String = "black", sum: Long = -25_000, title: String = "Сільпо", kind: String = "EXPENSE", balance: Long? = null, bank: Boolean = false, idle: Boolean = false, real: Boolean = false) =
        DoubleRow(id, card, at * min, sum, 980, title, kind, balance, bank, idle, real = real)

    @Test fun copyOnTheUnusedCardIsTheDouble() =
        assertEquals(mapOf("b" to "a"), Doubles.find(listOf(row("b", 0, "diia", idle = true), row("a", 1))))

    @Test fun twoOperationsThreeTimesEach() {
        val rows = listOf("Сільпо" to -25_000L, "АТБ" to -8_000L).flatMapIndexed { n, (t, s) ->
            listOf(row("$n-bank", n * 2L, sum = s, title = t, bank = true, balance = 100), row("$n-push", n * 2L, sum = s, title = t), row("$n-diia", n * 2L + 1, "diia", sum = s, title = t, idle = true))
        }
        assertEquals(mapOf("0-push" to "0-bank", "0-diia" to "0-bank", "1-push" to "1-bank", "1-diia" to "1-bank"), Doubles.find(rows))
    }

    @Test fun repeatedPurchasesAreReal() {
        assertEquals(emptyMap<String, String>(), Doubles.find(listOf(row("a", 0, balance = 90_000), row("b", 2, balance = 65_000))))
        assertEquals(emptyMap<String, String>(), Doubles.find(listOf(row("a", 0, bank = true), row("b", 1, bank = true))))
    }

    @Test fun sameBalanceIsOnePush() = assertEquals(mapOf("b" to "a"), Doubles.find(listOf(row("a", 0, balance = 90_000), row("b", 2, balance = 90_000))))

    @Test fun differentThingsStay() = assertEquals(
        emptyMap<String, String>(),
        Doubles.find(listOf(row("a", 0), row("b", 1, title = "Rozetka"), row("c", 30), row("d", 1, sum = 25_000), row("e", 1, kind = "TRANSFER"), row("f", 1, sum = -25_100))),
    )

    @Test fun answerIsRemembered() {
        assertEquals(emptyMap<String, String>(), Doubles.find(listOf(row("a", 0), row("b", 1, real = true))))
        assertEquals(mapOf("c" to "a"), Doubles.find(listOf(row("a", 0), row("b", 1, real = true), row("c", 2))))
        assertEquals(true, Extra.of(Extra(real = true).toJson()).real)
    }

    @Test fun titles() {
        assertEquals(true, Doubles.alike("Сільпо", "СІЛЬПО, Київ"))
        assertEquals(true, Doubles.alike("Переказ на картку", "Переказ на картку *1234"))
        assertEquals(false, Doubles.alike("АТБ", "Нова пошта"))
    }
}
