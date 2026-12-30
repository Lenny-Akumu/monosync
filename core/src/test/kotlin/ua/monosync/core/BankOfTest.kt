package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BankOfTest {
    @Test fun `the id tells the bank`() {
        assertEquals("privat", BankOf.key("ua:privat:1234:UAH"))
        assertEquals("privat", BankOf.key("bank:privat:main:EUR"))
        assertEquals("com.my", BankOf.key("ua:app:com.my:main:UAH"))
        assertEquals(BankOf.EU, BankOf.key("eb:abc"))
        assertEquals(BankOf.MONO, BankOf.key("card:чорна"))
        assertEquals(BankOf.MONO, BankOf.key("kKGVoZuHWzqVoZuH"))
    }

    @Test fun `mono goes first and cash last`() {
        assertEquals(listOf("mono", "pumb", "privat", CashBox.TYPE), BankOf.list(listOf("cash:UAH", "bank:pumb:1:UAH", "abc", "bank:privat:2:UAH", "ua:pumb:3:USD")))
        assertEquals(emptyList<String>(), BankOf.choice(listOf("abc", "cash:UAH")))
    }

    @Test fun `names`() {
        assertEquals("ПриватБанк", BankOf.title("privat"))
        assertEquals("Мій банк", BankOf.title("com.my", mapOf("com.my" to "Мій банк")))
    }
}
