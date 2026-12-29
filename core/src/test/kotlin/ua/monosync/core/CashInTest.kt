package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CashInTest {
    @Test fun findsCashTopUps() {
        listOf("MoneyGram", "MONEY GRAM PAYMENT", "Western Union", "RIA Money Transfer", "Поповнення готівкою", "Поповнення через термінал EasyPay", "iBox", "Cash-in ATM", "Внесення готівки через касу")
            .forEach { assertEquals(it, true, CashIn.matches(null, it)) }
        listOf("Переказ від Марії", "Зарплата", "Кешбек", "Повернення: Сільпо", "Austria Card", "Поповнення картки", "Determinal").forEach { assertEquals(it, false, CashIn.matches(4829, it)) }
        assertEquals(true, CashIn.matches(6011, "ПриватБанк"))
        listOf("WESTERNUNION KYIV", "WU 4412", "Вестерн Юніон", "Маніграм", "Western-Union").forEach { assertEquals(it, true, CashIn.matches(4829, it)) }
        assertEquals(true, CashIn.matches(4829, "Поповнення картки", "Western Union MTCN"))
        assertEquals(false, CashIn.matches(4829, "Поповнення картки", "за каву"))
    }

    @Test fun feeIsTakenFromWhatWasGiven() {
        assertEquals(9_500L, CashIn.paid(10_000, 500))
        assertNull(CashIn.paid(500, 500))
    }
}
