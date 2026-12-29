package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CashBoxTest {
    @Test
    fun knowsCzechMoney() {
        assertEquals(Currency.CZK, Currency.byIso(203))
        assertEquals(Currency.CZK, Currency.bySymbol("Kč"))
        assertEquals("preset:white", CashBox.skin(Currency.CZK))
    }

    @Test fun atm() {
        assertTrue(CashBox.isAtm(6011, "PRIVATBANK"))
        assertTrue(CashBox.isAtm(null, "Банкомат ПриватБанк"))
        assertTrue(CashBox.isAtm(null, "ATM KYIV"))
        assertFalse(CashBox.isAtm(5411, "Сільпо"))
        assertFalse(CashBox.isAtm(null, "Tatmak"))
        assertFalse(CashBox.isAtm(null, "Metro Cash & Carry"))
    }

    @Test fun effects() {
        val box = CashBox.id(Currency.UAH)
        assertEquals(-500, CashBox.effect(box, 980, box, null, -500, 980, null, null))
        assertEquals(20000, CashBox.effect(box, 980, "card", box, -20000, 980, null, null))
        assertEquals(41000, CashBox.effect(box, 980, "usd", box, -1000, 840, -41000, 980))
        assertEquals(-20000, CashBox.effect(box, 980, "card", box, 20000, 980, null, null))
        assertEquals(0, CashBox.effect(box, 980, "card", "jar", -100, 980, null, null))
    }
}
