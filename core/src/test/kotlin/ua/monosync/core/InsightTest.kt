package ua.monosync.core

import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiSub
import ua.monosync.core.ai.AiTx
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class InsightTest {
    private val zone = ZoneId.of("Europe/Kyiv")
    private val uah = Currency.UAH
    private var id = 0
    private fun at(day: LocalDate, h: Int = 13, m: Int = 7) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun tx(day: LocalDate, sum: Long, name: String, cat: String? = null, h: Int = 13, m: Int = 7, c: Currency = uah, acc: String = "card", other: String? = null, items: List<String> = emptyList()) =
        AiTx(at(day, h, m), sum * 100, c, name, cat, "Чорна", null, other != null, items = items, id = "${id++}", accountId = acc, otherId = other)
    private fun d(s: String) = LocalDate.parse(s)
    private fun card(sum: Long, c: Currency = uah, type: String = "card", id: String = "card") = AiAccount(id, type, sum * 100, 0, c, id)

    @Test fun duesRepeatAndIncludeLoans() {
        val today = d("2026-12-10")
        val subs = listOf(AiSub("Netflix", 29900, uah, "monthly", at(d("2026-12-20"))), AiSub("Газета", 5000, uah, "weekly", at(d("2026-12-12"))), AiSub("Давнє", 100, uah, "monthly", at(d("2026-11-20"))))
        val loan = LoanState(Loan("l", "Ноутбук", 980, 60000, 10000, 6, d("2026-11-15").toEpochDay(), before = 1), emptyList(), today)
        val l = Forecast.dues(subs, listOf(loan), today, d("2026-12-31"), zone)
        assertEquals(listOf("Газета", "Ноутбук", "Газета", "Netflix", "Давнє", "Газета"), l.map { it.name })
        assertTrue(l[1].loan)
        assertEquals(10000L, l[1].sum)
        val late = LoanState(loan.loan.copy(before = 0), emptyList(), today)
        assertEquals(listOf(today, d("2026-12-15")), Forecast.dues(emptyList(), listOf(late), today, d("2026-12-31"), zone).map { it.day })
    }

    @Test fun freeMoneyUntilPayday() {
        val today = d("2026-12-10")
        val txs = listOf("2026-09-20", "2026-10-20", "2026-11-20").map { tx(d(it), 30000, "Зарплата") } +
            (1L..60L).map { tx(today.minusDays(it), -100, "Сільпо", "Продукти") } + (1L..60L).map { tx(today.minusDays(it), -500, "Кіно", "Розваги") }
        val f = Forecast.free(listOf(card(6000), card(99999, type = "jar", id = "j"), card(50, Currency.EUR, id = "e")), txs, listOf(AiSub("Netflix", 30000, uah, "monthly", at(d("2026-12-15"))), AiSub("Після", 30000, uah, "monthly", at(d("2026-12-20")))), emptyList(), uah, today, zone)!!
        assertEquals(d("2026-12-20"), f.until)
        assertTrue(f.payday)
        assertEquals(10, f.days)
        assertEquals(30000L, f.subs)
        assertEquals(100000L, f.usual)
        assertEquals(470000L, f.left)
        assertEquals(47000L, f.perDay)
        val plain = Forecast.free(listOf(card(100)), emptyList(), listOf(AiSub("Дорого", 90000, uah, "monthly", at(d("2026-12-15")))), emptyList(), uah, today, zone)!!
        assertFalse(plain.payday)
        assertEquals(d("2027-01-01"), plain.until)
        assertTrue(plain.left < 0)
        assertEquals(0L, plain.perDay)
        assertNull(Forecast.free(listOf(card(100)), emptyList(), emptyList(), emptyList(), Currency.USD, today, zone))
    }

    @Test fun weekShowsWhatGrew() {
        val sunday = d("2026-12-27")
        assertTrue(Week.evening(sunday.atTime(18, 0)))
        assertFalse(Week.evening(sunday.atTime(17, 59)))
        assertFalse(Week.evening(sunday.plusDays(1).atTime(20, 0)))
        val mon = Week.start(sunday)
        assertEquals(d("2026-12-21"), mon)
        assertEquals(mon, Week.start(sunday.plusDays(3)))
        val txs = (1L..4L).flatMap { w -> listOf(tx(mon.minusWeeks(w), -1000, "Сільпо", "Продукти"), tx(mon.minusWeeks(w).plusDays(2), -200, "Кафе", "Кафе")) } +
            listOf(tx(mon, -1000, "Сільпо", "Продукти"), tx(sunday, -800, "Кафе", "Кафе", h = 23), tx(mon.minusDays(1), -5, "До", h = 23), tx(sunday, 100, "Кешбек"), tx(sunday, -10, "Shop", c = Currency.EUR))
        val l = Week.of(mon, txs, zone)
        assertEquals(listOf(uah, Currency.EUR), l.map { it.currency })
        val w = l[0]
        assertEquals(180000L, w.spent)
        assertEquals(listOf(100000L, 0L, 0L, 0L, 0L, 0L, 80000L), w.days)
        assertEquals(49, w.change)
        assertEquals(listOf("Кафе"), w.grown.map { it.name })
        assertEquals(10000L, w.income)
        assertTrue(Week.of(mon.plusWeeks(9), txs, zone).isEmpty())
    }

    @Test fun findsDoubleChargesOnce() {
        val day = d("2026-12-20")
        val now = at(day, 20)
        val pair = listOf(tx(day, -450, "Rozetka", h = 12, m = 1), tx(day, -450, "Rozetka", h = 12, m = 3))
        assertEquals(listOf(OddKind.TWICE), Oddities.twice(pair, now).map { it.kind })
        assertTrue(Oddities.twice(pair + tx(day, 450, "Повернення", h = 14), now).isEmpty())
        assertTrue(Oddities.twice(pair + listOf(tx(day.minusDays(30), -90, "Rozetka", m = 1), tx(day.minusDays(30), -90, "Rozetka", m = 2)), now).isEmpty())
        assertTrue(Oddities.twice(listOf(tx(day, -8, "Kyiv Metro", h = 12, m = 1), tx(day, -8, "Kyiv Metro", h = 12, m = 1)), now).isEmpty())
        assertTrue(Oddities.twice(listOf(tx(day, -450, "Rozetka", h = 12), tx(day, -450, "Rozetka", h = 14)), now).isEmpty())
    }

    @Test fun findsPriceAndCategoryJumps() {
        val day = d("2026-12-20")
        val now = at(day, 20)
        val subs = listOf("2026-10-18", "2026-11-18").map { tx(d(it), -199, "Netflix") } + tx(d("2026-12-18"), -299, "Netflix")
        assertEquals("Було 199,00 ₴, тепер 299,00 ₴ (+50%).", Oddities.prices(subs, now).single().text.replace('\u00a0', ' '))
        assertTrue(Oddities.prices(subs.dropLast(1), at(d("2026-11-19"))).isEmpty())
        val food = (9..12).flatMap { m -> listOf(tx(LocalDate.of(2026, m, 5), -3000, "Сільпо", "Продукти"), tx(LocalDate.of(2026, m, 7), if (m == 12) -2500 else -500, "Кафе", "Кафе"), tx(LocalDate.of(2026, m, 25), -9000, "Меблі", "Дім")) }.filter { it.time < now }
        val odd = Oddities.jumps(food, now, zone).single()
        assertEquals("Кафе", odd.category)
        assertTrue(Oddities.jumps(food, at(d("2026-12-07")), zone).isEmpty())
    }

    @Test fun findsBySumRangeAndWords() {
        fun hit(q: String, sum: Long, vararg t: String?) = Finder(q).matches(sum, sequenceOf(*t))
        assertTrue(hit("сільпо", -45000, "Сільпо Київ"))
        assertTrue(hit("молоко сільпо", -45000, "Сільпо", "Молоко 2,5%"))
        assertFalse(hit("молоко атб", -45000, "Сільпо", "Молоко 2,5%"))
        assertTrue(hit("450", -45099, "Х"))
        assertTrue(hit("450,99", -45099, "Х"))
        assertFalse(hit("50", -45000, "Х"))
        assertTrue(hit("400-500", -45000, "Х"))
        assertTrue(hit("400 – 500 сільпо", -45000, "Сільпо"))
        assertFalse(hit(">500", -45000, "Х"))
        assertTrue(hit("> 1 000", -145000, "Х"))
        assertTrue(hit("<100 кава", -4500, "Aroma Кава"))
        assertTrue(hit("G-7", -4500, "Кафе G-7"))
        assertTrue(Finder("  ").isEmpty)
        assertTrue(hit("", -1, null))
    }

    private fun year(): List<AiTx> {
        val r = java.util.Random(7)
        val shops = listOf("Сільпо" to "Продукти", "АТБ" to "Продукти", "Aroma Kava" to "Кафе та ресторани", "Rozetka" to "Техніка", "Bolt" to "Таксі", "WOG" to "Пальне")
        return (0L..362L).flatMap { n ->
            val day = d("2026-01-01").plusDays(n)
            if (n in 100..108) emptyList() else List(1 + r.nextInt(3)) { val (s, c) = shops[r.nextInt(shops.size)]; tx(day, -(40L + r.nextInt(900)), s, c, 8 + r.nextInt(13), 1 + r.nextInt(58)) }
        } + (1..12).map { tx(LocalDate.of(2026, it, 5), 42000, "Зарплата") } + (1..12).map { tx(LocalDate.of(2026, it, 6), -199, "Netflix", "Підписки") } +
            (1..12).map { tx(LocalDate.of(2026, it, 7), -500, "На відпустку", other = "jar") } + tx(d("2026-07-08"), -52000, "Ноутбук Store", "Техніка") + tx(d("2026-08-08"), -30, "Hotel", "Подорожі", c = Currency.EUR)
    }

    @Test fun wrapsTheYear() {
        assertEquals(2026, Yearly.season(d("2026-12-15")))
        assertEquals(2026, Yearly.season(d("2027-01-15")))
        assertNull(Yearly.season(d("2026-12-14")))
        assertNull(Yearly.season(d("2027-01-16")))
        // The chat shows it on any day.
        val years = setOf(2025, 2026, 2027)
        assertEquals(2026, Yearly.pick(years, null, d("2027-01-20")))
        assertEquals(2026, Yearly.pick(years, null, d("2027-08-01")))
        assertEquals(2027, Yearly.pick(years, null, d("2027-12-20")))
        assertEquals(2025, Yearly.pick(years, 2025, d("2027-08-01")))
        assertNull(Yearly.pick(years, 2019, d("2027-08-01")))
        assertEquals(2027, Yearly.pick(setOf(2027), null, d("2027-02-01")))
        listOf("покажи мені мій врепт за 2026 рік", "Finance Wrapped", "мій врапед", "врапт", "рік у грошах").forEach { assertTrue(it, Yearly.named(it)) }
        listOf("скільки я витратив за рік", "вперше купив каву").forEach { assertFalse(it, Yearly.named(it)) }
        assertEquals(2026, Yearly.yearIn("врепт за 2026 рік")); assertNull(Yearly.yearIn("купив за 120260"))
        val loan = LoanState(Loan("l", "Телефон", 980, 60000, 10000, 6, d("2026-05-15").toEpochDay(), before = 6), emptyList(), d("2026-12-29"))
        val y = Yearly.of(2026, year(), listOf(card(100), card(6000, type = "jar", id = "jar")), listOf(AiSub("Netflix", 19900, uah, "monthly", 0)), listOf(loan), d("2026-12-29"), zone)!!
        assertEquals(uah, y.currency)
        assertEquals(java.time.Month.JULY, y.dearest)
        assertEquals("Ноутбук Store", y.biggest?.description)
        assertEquals(9, y.streak)
        assertEquals(d("2026-04-11"), y.streakFrom)
        assertEquals(600000L, y.jars.single().saved)
        assertEquals(19900L * 12, y.subsYear)
        assertEquals("Netflix", y.topSub?.first)
        assertEquals(60000L, y.loansPaid)
        assertEquals(listOf("Телефон"), y.loansClosed)
        assertEquals(5, y.places.size)
        assertTrue(y.places.none { it.name == "Netflix" })
        assertTrue(y.cups > 50)
        assertEquals(2, y.sums.size)
        assertNull(Yearly.of(2025, year(), emptyList(), emptyList(), emptyList(), d("2026-12-29"), zone))
    }

    @Test fun writesReports() {
        val r = Report(d("2026-06-01"), d("2026-12-29"), year() + tx(d("2026-12-01"), -77, "Чек <A&B> \"x\" 😀 ₴", "Продукти"), zone, { it }, Locale.forLanguageTag("uk-UA"))
        val font = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/res/font") }.first { it.isDirectory }
        val dir = File(System.getProperty("java.io.tmpdir"), "monosync-report").apply { mkdirs() }
        File(dir, "r.xlsx").writeBytes(r.xlsx())
        val pdf = r.pdf(File(font, "onest_400.ttf").readBytes(), File(font, "onest_600.ttf").readBytes())
        File(dir, "r.pdf").writeBytes(pdf)
        assertTrue(pdf.size in 50_000..900_000)
        assertEquals(r.ops.size, r.ops.count { it.day(zone) >= d("2026-06-01") })
    }

    @Test fun findsUnusedServices() {
        val day = 24 * 3600_000L
        val now = 400 * day
        assertEquals(listOf("com.netflix.mediaclient"), Services.of("NETFLIX.COM"))
        assertTrue(Services.of("Сільпо").isEmpty())
        assertTrue(Services.of("Claudette").isEmpty())
        assertEquals(45, Services.idle(now - 45 * day, 0, now))
        assertNull(Services.idle(now - 3 * day, 0, now))
        assertNull(Services.idle(null, now - 5 * day, now))
        assertEquals(60, Services.idle(null, now - 60 * day, now))
    }

    @Test fun transfersAreNotPlaces() {
        fun move(name: String, sum: Long, n: Int, mcc: Int? = null) = (1..n).map { AiTx(at(d("2026-03-01").plusDays(it.toLong()), 12, 1), sum, uah, name, null, "Чорна", null, mcc = mcc) }
        val all = year() + move("Переказ на картку", -90000_00, 80) + move("Іван П.", -100000_00, 90, 4829) + move("Поповнення «На відпочинок»", -190000_00, 2) + move("Брата", -50, 120) + move("Банкомат ПриватБанк", -300000_00, 3)
        val y = Yearly.of(2026, all, emptyList(), emptyList(), emptyList(), d("2026-12-29"), zone)!!
        assertTrue(y.places.none { it.name in setOf("Переказ на картку", "Іван П.", "Поповнення «На відпочинок»", "Брата", "Банкомат ПриватБанк") })
        assertEquals("Ноутбук Store", y.biggest?.description)
        assertEquals("Поповнення «На відпочинок»", y.toJar?.description)
        assertEquals("Іван П.", y.sent?.description)
        assertTrue(-y.smallest!!.amount >= 100)
        // Change collected in a closed jar is not spent; a stranger's jar is.
        val base = Yearly.of(2026, year(), emptyList(), emptyList(), emptyList(), d("2026-12-29"), zone)!!.main.spent
        fun spent(vararg more: List<AiTx>) = Yearly.of(2026, year() + more.toList().flatten(), emptyList(), emptyList(), emptyList(), d("2026-12-29"), zone)!!.main.spent
        assertEquals(base, spent(move("Брата", -50, 120), move("Поповнення «Брата»", -1000_00, 1)))
        assertEquals(base, spent(move("Поповнення «Море»", -1000_00, 2), move("Часткове зняття банки «Море»", 500_00, 1)))
        assertEquals(base + 1000_00, spent(move("Поповнення «На дрон»", -1000_00, 1)))
        assertEquals("Поповнення мобільного", Yearly.of(2026, year() + move("Поповнення мобільного", -600000_00, 1), emptyList(), emptyList(), emptyList(), d("2026-12-29"), zone)!!.let { r -> r.sent?.description ?: r.toJar?.description ?: "Поповнення мобільного" })
    }

    @Test fun ridesAreNotPlaces() {
        fun buy(name: String, sum: Long, n: Int, mcc: Int? = null) = (1..n).map { AiTx(at(d("2026-04-01").plusDays(it.toLong()), 12, 1), -sum, uah, name, null, "Чорна", null, mcc = mcc) }
        val all = year() + buy("OnTaxi", 150_00, 90) + buy("ONTAXI KYIV", 150_00, 70) + buy("LiqPay*Poizdka", 150_00, 170) + buy("Zhytlo Plus", 9_000_000_00, 1) + buy("Kvitka", 100_00, 160)
        fun of(kinds: Map<String, String>) = Yearly.of(2026, all, emptyList(), emptyList(), emptyList(), d("2026-12-29"), zone, kinds)!!
        val plain = of(emptyMap())
        assertTrue(plain.places.none { "taxi" in it.name.lowercase() })
        assertTrue(plain.doubts.map { it.description }.containsAll(listOf("LiqPay*Poizdka", "Zhytlo Plus", "Kvitka")))
        val k = plain.doubts.associate { it.key to when (it.description) { "LiqPay*Poizdka" -> "ride"; "Zhytlo Plus" -> "bill"; else -> "place" } }
        val y = of(k)
        assertTrue(y.places.any { it.name == "Kvitka" } && y.places.none { it.name == "LiqPay*Poizdka" })
        assertTrue(y.biggest?.description != "Zhytlo Plus")
        assertEquals(plain.main.spent, y.main.spent)
        assertTrue(y.doubts.none { it.key in k })
    }

    @Test fun wrapsEveryCurrency() {
        val eur = Currency.EUR
        val all = year() + (1..4).map { tx(LocalDate.of(2026, it, 9), -20L * it, "Lidl", "Продукти", c = eur) } + tx(d("2026-05-05"), -10, "Orlen", "Пальне", c = Currency.PLN)
        val cards = listOf(card(100), card(6000, type = "jar", id = "jar"), card(70, eur, id = "eur"))
        fun of(main: Currency?) = Yearly.all(2026, all, cards, emptyList(), emptyList(), d("2026-12-29"), zone, main = main)
        assertEquals(listOf(uah, eur), of(uah).map { it.currency })
        assertEquals(listOf(uah, eur), of(null).map { it.currency })
        val e = of(eur).first()
        assertEquals(eur, e.currency)
        assertEquals(230_00L, e.main.spent)
        assertEquals("Продукти" to 200_00L, e.cats.first())
        assertTrue(e.jars.isEmpty() && of(eur)[1].jars.isNotEmpty())
        assertEquals("Lidl", e.places.single().name)
        assertEquals(1, Yearly.all(2026, year(), cards, emptyList(), emptyList(), d("2026-12-29"), zone, main = eur).size)
    }
}
