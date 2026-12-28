package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BankPushTest {
    private fun p(t: String) = BankPush.parse(null, t)!!

    @Test fun privatPurchase() {
        val r = p("156.40UAH Продукти Сільпо, Київ 5*12 19:05 Бал. 3 210.55UAH Кред. ліміт 20 000UAH")
        assertEquals(15640, r.amountMinor); assertEquals(Direction.OUT, r.direction)
        assertEquals(321055L, r.balanceMinor); assertEquals("12", r.cardKey)
        assertEquals(Currency.UAH, r.currency)
    }

    @Test fun privatIncoming() {
        val r = p("500.00UAH Переказ через додаток Приват24. Вiдправник: Іван 5*12 10:01 Бал. 900.00UAH")
        assertEquals(Direction.IN, r.direction); assertEquals(50000, r.amountMinor)
        assertEquals(Direction.IN, p("+12 000.00UAH Зарплата 5*12 09:00 Бал. 13 500.00UAH").direction)
    }

    @Test fun foreignWithBracket() {
        val r = p("-10€(480.20₴) SHOP BERLIN 4*22 18:12 Бал. 1 000.00₴")
        assertEquals(48020, r.amountMinor); assertEquals(Direction.OUT, r.direction)
        assertEquals(Currency.UAH, r.currency)
    }

    @Test fun pumbStyle() {
        val r = p("Оплата\n245.00UAH SILPO KYIV UA  12-05-2026 13:10  Картка: *4321  Доступно: 7 120.00UAH")
        assertEquals(24500, r.amountMinor); assertEquals(712000L, r.balanceMinor); assertEquals("4321", r.cardKey)
        assertEquals(Direction.OUT, r.direction)
    }

    @Test fun abankFeeFirst() {
        val r = p("Комiсiя: 5.00 ₴ Баланс: 1 000.00 ₴\n💸 300.00 ₴ Переказ на картку")
        assertEquals(30000, r.amountMinor); assertEquals(100000L, r.balanceMinor)
    }

    @Test fun latinWithKeyedSum() {
        val r = p("Popovnennia rakhunku: 15.01.2026 10:07. Kartka 5351***2207. Suma 900.00UAH. Dostupno 1 030.00UAH")
        assertEquals(Direction.IN, r.direction); assertEquals(90000, r.amountMinor); assertEquals(103000L, r.balanceMinor)
    }

    @Test fun refundIsIncome() {
        assertEquals(Direction.IN, p("VIDMINA 20/11 12:03: Splata za tovar. Kartka *8319. Suma: -92.81 UAH. Dostupno: 150.00 UAH").direction)
    }

    @Test fun groupedThousands() {
        assertEquals(411556, p("Na vash rahunok 2620******1883 nadijshlo 4,115.56 UAH. Zalyshok 4279.03 UAH").amountMinor)
    }

    @Test fun ignoresCodesAndDeclines() {
        assertNull(BankPush.parse(null, "Код підтвердження 1234 для оплати 100.00 UAH"))
        assertNull(BankPush.parse("ВІДМОВА", "Недостатньо коштів 250.00 UAH SHOP"))
    }

    @Test fun banks() {
        assertEquals("privat", UaBanks.byPackage("ua.privatbank.ap24")?.key)
        assertNull(UaBanks.byPackage("com.ftband.mono"))
    }

    @Test fun unknownCurrencyIsNotHryvnias() {
        assertEquals(null, BankPush.parse(null, "Оплата 250.00 CZK Albert. Баланс 1000.00 UAH"))
        val p = BankPush.parse(null, "Оплата 250.00 CZK Albert, списано 430.00 UAH. Баланс 1000.00 UAH")!!
        assertEquals(43000L, p.amountMinor)
        assertEquals(Currency.UAH, p.currency)
    }
}
