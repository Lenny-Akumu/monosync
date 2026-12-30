package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationParserTest {

    @Test
    fun whiteCardTransferWithCreditLimit() {
        val p = NotificationParser.parse(
            "👉💳 10.00₴",
            "З Білої картки\nБаланс -1 004.46₴ 🥷\nКредитний ліміт зменшено на 10₴ до 5004.46₴",
        )
        assertNotNull(p)
        p!!
        assertEquals(1000L, p.amountMinor)
        assertEquals(Currency.UAH, p.currency)
        // The balance belongs to the card that received the money.
        assertEquals(Direction.IN, p.direction)
        assertEquals("Білої", p.otherCard)
        assertNull(p.cardKey)
        assertEquals(-100446L, p.balanceMinor)
        assertEquals("З Білої картки", p.description)
        assertEquals(1, p.notes.size)
    }

    @Test
    fun euroCardWithRate() {
        val p = NotificationParser.parse("👉💳 49.90₴  Курс 49.9₴", "З єврової картки\nБаланс 70.79₴ 🐇")!!
        assertEquals(4990L, p.amountMinor)
        assertEquals(49.9, p.rate!!, 0.0001)
        assertEquals("єврової", p.otherCard)
        assertEquals(Direction.IN, p.direction)
        assertEquals(7079L, p.balanceMinor)
        assertEquals(100L, p.accountAmountMinor(Currency.EUR))
    }

    @Test
    fun merchantPurchase() {
        val p = NotificationParser.parse("🛒 АТБ-Маркет", "−412.80₴\nЗ Чорної картки\nБаланс 24 318.40₴")!!
        assertEquals(41280L, p.amountMinor)
        assertEquals(Direction.OUT, p.direction)
        assertEquals("АТБ-Маркет", p.description)
        assertEquals("чорн", p.cardKey)
        assertEquals(2431840L, p.balanceMinor)
    }

    @Test
    fun incomingTransfer() {
        val p = NotificationParser.parse("💰 +1 500.00₴", "На Чорну картку\nВід: Олена Коваль\nБаланс 25 818.40₴")!!
        assertEquals(150000L, p.amountMinor)
        assertEquals(Direction.IN, p.direction)
        assertEquals("чорн", p.cardKey)
        assertEquals("Олена Коваль", p.description)
    }

    @Test
    fun jarTopUp() {
        val p = NotificationParser.parse("🫙 500.00₴", "На банку «Відпустка»")!!
        assertEquals(Direction.OUT, p.direction)
        assertEquals("Відпустка", p.jarName)
        assertEquals("Поповнення банки «Відпустка»", p.description)
        assertEquals(Direction.IN, p.jarFlow)
        assertEquals("jar:відпустка", p.jarKey)
    }

    @Test
    fun jarTopUpFromCardWithJarBalance() {
        val p = NotificationParser.parse(
            "Поповнення банки «Відпустка»",
            "−500.00₴\nЗ Чорної картки\nУ банці вже 3 500.00₴\nБаланс 20 000.00₴",
        )!!
        assertEquals(50000L, p.amountMinor)
        assertEquals("Відпустка", p.jarName)
        assertEquals(Direction.IN, p.jarFlow)
        assertEquals(Direction.OUT, p.direction)
        assertEquals("чорн", p.cardKey)
        assertEquals(350000L, p.jarBalanceMinor)
        assertEquals(2000000L, p.balanceMinor)
    }

    @Test
    fun someoneToppedUpJar() {
        val p = NotificationParser.parse("🫙 +200.00₴", "Від: Олена К.\nНа банку «Подарунок»")!!
        assertEquals(Direction.IN, p.jarFlow)
        assertEquals(true, p.externalJarTopUp)
        assertEquals("Подарунок", p.jarName)
    }

    @Test
    fun moneyFromJarToCard() {
        val p = NotificationParser.parse("З банки «Відпустка»", "+1 000.00₴\nНа Чорну картку")!!
        assertEquals(Direction.OUT, p.jarFlow)
        assertEquals(Direction.IN, p.direction)
        assertEquals("чорн", p.cardKey)
        assertEquals(100000L, p.amountMinor)
    }

    @Test
    fun singleLineWithMerchantAfterAmount() {
        val p = NotificationParser.parse("monobank", "Uklon 186.00₴, Баланс 12 000.00₴")!!
        assertEquals(18600L, p.amountMinor)
        assertEquals(1200000L, p.balanceMinor)
        assertEquals("Uklon", p.description)
    }

    @Test
    fun promoIsIgnored() {
        assertNull(NotificationParser.parse("Новий кешбек", "Обирайте категорії на жовтень"))
    }

    @Test
    fun keysMatchApiTypes() {
        assertEquals(CardKeys.normalize("Білої"), CardKeys.keyForApi("white", Currency.UAH))
        assertEquals(CardKeys.normalize("Чорну"), CardKeys.keyForApi("black", Currency.UAH))
        assertEquals(CardKeys.normalize("єврової"), CardKeys.keyForApi("black", Currency.EUR))
        assertEquals("Біла картка", CardKeys.displayName("Білої"))
    }

    @Test
    fun money() {
        assertEquals(100446L, Money.parseMinor("1 004.46"))
        assertEquals(100446L, Money.parseMinor("1 004,46"))
        assertEquals("−1 004,46 ₴", Money.format(-100446, Currency.UAH))
        assertEquals("groceries", Mcc.group(5411)?.key)
    }

    @Test
    fun rateWithEquation() {
        val p = NotificationParser.parse("👉💳 60.00₴", "Курс 1 EUR = 49.90 UAH\nЗ Єврової картки")!!
        assertEquals(6000L, p.amountMinor)
        assertEquals(49.9, p.rate!!, 0.0001)
        assertEquals(120L, p.accountAmountMinor(Currency.EUR))
        assertEquals("Єврової", p.otherCard)
    }

    @Test
    fun rateLineFirst() {
        val p = NotificationParser.parse("Курс 1€ = 49.9₴", "−60.00₴\nЗ Єврової картки")!!
        assertEquals(6000L, p.amountMinor)
        assertEquals(Currency.UAH, p.currency)
    }

    @Test
    fun crossCurrencyNeedsApp() {
        val p = NotificationParser.parse("Netflix", "−9.99$\nКурс 41.29₴\nЗ Єврової картки")!!
        assertNull(p.accountAmountMinor(Currency.EUR))
        assertEquals(Currency.USD, p.currency)
    }

    @Test
    fun hryvniaWithoutRateIsNotRelabelled() {
        val p = NotificationParser.parse("👉💳 60.00₴", "Сільпо")!!
        assertEquals(Currency.UAH, p.currency)
        assertNull(p.accountAmountMinor(Currency.EUR))
    }

    @Test
    fun digitsInMerchantNotGlued() {
        val p = NotificationParser.parse("monobank", "Кафе 24/7 600.00₴, Баланс 1 000.00₴")!!
        assertEquals(60000L, p.amountMinor)
    }

    @Test
    fun merchantStartingWithVid() {
        val p = NotificationParser.parse("👉💳 450.00₴", "Відродження аптека")!!
        assertEquals(Direction.OUT, p.direction)
        assertEquals("Відродження аптека", p.description)
        val q = NotificationParser.parse("monobank", "Tokyo Sushi 450.00₴")!!
        assertEquals(45000L, q.amountMinor)
        assertEquals("Tokyo Sushi", q.description)
    }

    @Test
    fun spacedDashIsNotMinus() {
        val p = NotificationParser.parse("Повернення коштів - 60.00₴", "На Чорну картку")!!
        assertEquals(Direction.IN, p.direction)
    }

    @Test
    fun mobileTopUpIsExpense() {
        val p = NotificationParser.parse("👉💳 100.00₴", "Поповнення Київстар")!!
        assertEquals(Direction.OUT, p.direction)
    }

    @Test
    fun cashbackCredit() {
        val p = NotificationParser.parse("Кешбек 12.40₴", "Зараховано на Чорну картку")!!
        assertEquals(1240L, p.amountMinor)
        assertEquals(Direction.IN, p.direction)
        assertEquals("чорн", p.cardKey)
    }

    @Test
    fun bracketedHryvniaGivesRate() {
        val p = NotificationParser.parse("Netflix", "−9.99$ (−412.50₴)\nЗ Чорної картки")!!
        assertEquals(999L, p.amountMinor)
        assertEquals("Netflix", p.description)
        assertEquals(41250L, p.accountAmountMinor(Currency.UAH))
    }

    @Test
    fun noBreakSpaceBeforeCurrency() {
        val p = NotificationParser.parse("👉💳 1\u00A0500.00\u00A0₴", "Сільпо")!!
        assertEquals(150000L, p.amountMinor)
    }

    @Test
    fun transferToCard() {
        val p = NotificationParser.parse("Переказ на картку", "−500.00₴\nЗ Чорної картки\nБаланс 1 000.00₴")!!
        assertEquals(Direction.OUT, p.direction)
        assertEquals("чорн", p.cardKey)
        assertEquals("Переказ на картку", p.description)
    }

    @Test
    fun incomeWordsWithoutSign() {
        assertEquals(Direction.IN, NotificationParser.parse("Поповнення", "500.00₴\nВід: Олена К.")!!.direction)
        assertEquals(Direction.IN, NotificationParser.parse("Повернення коштів", "120.00₴\nRozetka")!!.direction)
        assertEquals(Direction.IN, NotificationParser.parse("Скасування", "Сільпо 250.00₴")!!.direction)
        assertEquals(Direction.IN, NotificationParser.parse("Зарахування", "15 000.00₴\nЗарплата")!!.direction)
        val cashback = NotificationParser.parse("Кешбек 12.40₴", null)!!
        assertEquals(Direction.IN, cashback.direction)
        assertEquals(1240L, cashback.amountMinor)
    }

    @Test
    fun outgoingDespiteIncomeLikeWords() {
        assertEquals(Direction.OUT, NotificationParser.parse("Зняття готівки", "1 000.00₴\nБанкомат ПриватБанк\nЗ Чорної картки")!!.direction)
        assertEquals(Direction.OUT, NotificationParser.parse("👉💳 1 000.00₴", "Повернення кредиту")!!.direction)
        assertEquals(Direction.OUT, NotificationParser.parse("👉💳 100.00₴", "Поповнення +380671234567")!!.direction)
        assertEquals(Direction.OUT, NotificationParser.parse("👉💳 85.00₴", "Кав'ярня Безповернення")!!.direction)
    }

    @Test
    fun cashbackNoteDoesNotTurnPurchaseIntoIncome() {
        val p = NotificationParser.parse("👉💳 412.80₴", "АТБ\nКешбек 4.12₴")!!
        assertEquals(Direction.OUT, p.direction)
        assertEquals(41280L, p.amountMinor)
        assertEquals(listOf("Кешбек 4.12₴"), p.notes)
    }

    @Test
    fun wordsInsideMerchantNames() {
        val p = NotificationParser.parse("👉💳 45.00₴", "Бонусна кава")!!
        assertEquals("Бонусна кава", p.description)
        assertEquals(0, p.notes.size)
        val q = NotificationParser.parse("👉💳 300.00₴", "Оплата Ощадбанку «Електрика»")!!
        assertNull(q.jarName)
        assertEquals(Direction.OUT, q.direction)
    }

    @Test
    fun maskedCardIsCounterpart() {
        val p = NotificationParser.parse("Поповнення з картки •••• 1234", "+2 000.00₴\nНа Чорну картку")!!
        assertEquals(Direction.IN, p.direction)
        assertEquals("чорн", p.cardKey)
        assertEquals("•••• 1234", p.counterpartPhrase)
        val q = NotificationParser.parse("Переказ на картку •••• 5678", "300.00₴")!!
        assertEquals(Direction.OUT, q.direction)
        assertNull(q.cardKey)
        assertEquals("•••• 5678", q.counterpartPhrase)
        val r = NotificationParser.parse("👉💳 700.00₴", "З картки *4321")!!
        assertEquals(Direction.IN, r.direction)
        val full = NotificationParser.parse("Поповнення", "+300.00₴\nз картки 5168****1234")!!
        assertEquals("•••• 1234", full.counterpartPhrase)
    }

    @Test
    fun amountAfterCardWordIsNotMask() {
        val a = NotificationParser.parse("Переказ на картку 1500.00₴", "")!!
        assertEquals(150000L, a.amountMinor)
        assertEquals(Direction.OUT, a.direction)
        val b = NotificationParser.parse("З картки 1500₴", "")!!
        assertEquals(150000L, b.amountMinor)
    }

    @Test
    fun apiDecimals() {
        assertEquals(1250L, Money.parseDecimal("12.500"))
        assertEquals(-340L, Money.parseDecimal("-3.4"))
        assertNull(Money.parseDecimal("12,5"))
    }

    @Test
    fun russianAndEnglishCards() {
        val p = NotificationParser.parse("👉💳 100.00₴", "С черной карты\nОстаток 900.00₴")!!
        assertEquals("чорн", p.cardKey)
        assertEquals(Direction.OUT, p.direction)
        assertEquals(90000L, p.balanceMinor)
        val q = NotificationParser.parse("Возврат", "50.00₴\nНа белую карту")!!
        assertEquals("біл", q.cardKey)
        assertEquals(Direction.IN, q.direction)
        val e = NotificationParser.parse("Refund 20.00 EUR", "To Euro card")!!
        assertEquals("євров", e.cardKey)
        assertEquals(Direction.IN, e.direction)
    }

    @Test
    fun moneyParsing() {
        assertEquals(100446L, Money.parseMinor("1.004,46"))
        assertEquals(100446L, Money.parseMinor("1,004.46"))
        assertEquals(150000L, Money.parseMinor("1,500"))
        assertEquals(100000000L, Money.parseMinor("1.000.000"))
        assertEquals(150L, Money.parseMinor("1,5"))
        assertEquals(150000L, Money.parseMinor("1\u202F500 ₴"))
        assertEquals(150000L, Money.parseMinor("1 500 грн"))
        assertEquals(-50L, Money.parseMinor("−0,5"))
        assertEquals(0L, Money.parseMinor("-0"))
        assertNull(Money.parseMinor("abc"))
        assertNull(Money.parseMinor("1.5.6"))
        assertNull(Money.parseMinor("12a34"))
        assertNull(Money.parseMinor(""))
        assertNull(Money.parseMinor("999999999999999999999"))
    }

    @Test
    fun moneyFormatting() {
        assertEquals("0\u00A0₴", Money.formatShort(-49))
        assertEquals("200\u00A0₴", Money.formatShort(19999))
        assertEquals("−1\u202F235\u00A0₴", Money.formatShort(-123450))
        assertEquals("0,00\u00A0₴", Money.format(0, signed = true))
        assertEquals("1\u202F000\u202F000,00", Money.format(100000000, null))
        assertTrue(Money.format(Long.MIN_VALUE, null).startsWith("−92"))
    }

    @Test
    fun merchantGroups() {
        assertEquals("transport", Mcc.groupForMerchant("Kyiv Metro")?.key)
        assertEquals("groceries", Mcc.groupForMerchant("METRO Cash&Carry")?.key)
        assertEquals("cafe", Mcc.groupForMerchant("Bolt Food")?.key)
        assertEquals("taxi", Mcc.groupForMerchant("BOLT.EU/O/2312")?.key)
        assertEquals("groceries", Mcc.groupForMerchant("Сiльпо")?.key)
        assertEquals("groceries", Mcc.groupForMerchant("ATБ-Маркет")?.key)
        assertEquals("health", Mcc.groupForMerchant("Аптеки Доброго Дня")?.key)
        assertEquals("cafe", Mcc.groupForMerchant("McDonald's")?.key)
        assertNull(Mcc.groupForMerchant("Aromateque"))
        assertNull(Mcc.groupForMerchant("UPGRADE store"))
        assertNull(Mcc.groupForMerchant("Форантек"))
    }

    @Test
    fun categoryMatching() {
        val fuel = Mcc.groups.first { it.key == "fuel" }
        assertEquals("Авто", Mcc.matchCategory(fuel, listOf("Догляд (care)", "Авто")) { it })
        val pets = Mcc.groups.first { it.key == "pets" }
        assertNull(Mcc.matchCategory(pets, listOf("Carpets")) { it })
        val home = Mcc.groups.first { it.key == "home" }
        assertEquals("Дім", Mcc.matchCategory(home, listOf("Домашні тварини", "Дім")) { it })
        val fun_ = Mcc.groups.first { it.key == "fun" }
        assertEquals("Розваги", Mcc.matchCategory(fun_, listOf("Кіно і театр", "Розваги")) { it })
    }

    @Test
    fun mccCodesBelongToOneGroup() {
        val all = Mcc.groups.flatMap { it.codes }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun declinedPaymentIsNotAnOperation() {
        assertNull(NotificationParser.parse("Netflix", "Відмова: недостатньо коштів\n−299 ₴"))
        assertNull(NotificationParser.parse("Spotify", "Payment declined 199 UAH"))
        assertNull(NotificationParser.parse("Discord", "Потрібно поповнити картку\n279.99 ₴"))
    }

    @Test
    fun feeGoesToNotes() {
        for (fee in listOf("Комісія 6,00 грн", "💸 Комісія 6,00 грн", "Комісія: 6.00₴", "В т.ч. комісія 6.00₴")) {
            for (p in listOf(
                NotificationParser.parse("👉💳 2 006.35₴", "$fee\nBro\nЗ Чорної картки\nБаланс 135.00₴"),
                NotificationParser.parse("Bro", "$fee\n−2 006.35₴\nЗ Чорної картки"),
                NotificationParser.parse("👉💳 2 006.35₴ Bro", "З Чорної картки\n$fee"),
            )) {
                assertEquals(fee, "Bro", p!!.description)
                assertEquals(200635L, p.amountMinor)
                assertEquals(1, p.notes.size)
                assertTrue(p.notes[0].startsWith("Комісія") && "6" in p.notes[0])
            }
        }
        assertEquals("Bro", NotificationParser.parse("Bro, комісія 6.00₴", "−2 006.35₴")!!.description)
        assertNull(NotificationParser.parse("👉💳 2 006.35₴", "💸 Комісія 6,00 грн\nЗ Чорної картки")!!.description)
        assertEquals(600L, NotificationParser.parse("Комісія 6.00₴", "З Чорної картки")!!.amountMinor)
    }

    @Test
    fun feeInStatement() {
        assertEquals("Bro" to "Комісія 6,00 грн", Fees.name("Комісія 6,00 грн", "Bro", -200635))
        assertEquals("Bro" to "Комісія 6,00 грн", Fees.name("Bro (комісія 6,00 грн)", null, -200635))
        assertEquals(null to "Комісія 6,00 грн", Fees.name("Комісія 6,00 грн", null, -200635))
        assertEquals("Комісія 6,00 грн" to null, Fees.name("Комісія 6,00 грн", "Bro", -600))
        assertEquals("Coffee 6" to null, Fees.name("Coffee 6", null, -600))
    }

    @Test
    fun arrowsTellWhichCardThePushIsAbout() {
        val sent = NotificationParser.parse("💳👉 100.00₴", "На Чорну картку\nБаланс 50.00₴")!!
        assertEquals(Direction.OUT, sent.direction)
        assertEquals("Чорну", sent.otherCard)
        val dia = NotificationParser.parse("👉💳 100.00₴", "З картки Дія\nБаланс 50.00₴")!!
        assertEquals("Дія", dia.otherCard)
        assertEquals("madeInUkraine", CardKeys.guessType(CardKeys.normalize(dia.otherCard!!)))
        assertNull(NotificationParser.parse("👉💳 100.00₴", "Сільпо\nЗ Чорної картки")!!.otherCard)
        assertNull(NotificationParser.parse("−100.00₴", "З Чорної картки")!!.otherCard)
        assertNull(NotificationParser.parse("👉💳 100.00₴", "На Чорну картку")!!.otherCard)
    }

    @Test
    fun doubtfulPushes() {
        fun unsure(a: String, b: String) = NotificationParser.unsure(a, b, NotificationParser.parse(a, b)!!)
        assertTrue(unsure("100.00₴", "З Білої картки\nБаланс -5.00₴"))
        for ((a, b) in listOf("👉💳 100.00₴" to "З Білої картки", "−100.00₴" to "З Білої картки", "АТБ" to "100.00₴\nЗ Білої картки", "🛒 100.00₴" to "Сільпо")) assertTrue(a, !unsure(a, b))
    }

    @Test
    fun sumsOfTheText() {
        assertEquals(setOf(123_456L, 200L, 500_000L), NotificationParser.sums("Оплата 1 234,56₴, комісія 2 грн, картка 1234, залишок ₴5000"))
        assertTrue(NotificationParser.sums("Код 1234, діє 5 хв").isEmpty())
    }
}
