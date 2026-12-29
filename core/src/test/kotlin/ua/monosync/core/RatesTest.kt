package ua.monosync.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Locale

class RatesTest {
    private val mono = """[{"currencyCodeA":840,"currencyCodeB":980,"date":1767000000,"rateBuy":41.0,"rateSell":41.5},{"currencyCodeA":978,"currencyCodeB":980,"date":1767000000,"rateBuy":48.0,"rateSell":49.0},
        {"currencyCodeA":978,"currencyCodeB":840,"date":1767000000,"rateBuy":1.15,"rateSell":1.17},{"currencyCodeA":985,"currencyCodeB":980,"date":1767000000,"rateCross":11.4}]"""
    private val nbu = """[{"r030":978,"txt":"Євро","rate":48.5,"cc":"EUR","exchangedate":"29.12.2026","special":null},{"r030":840,"txt":"Долар США","rate":41.2,"cc":"USD","exchangedate":"29.12.2026"}]"""
    private val world = """{"result":"success","time_last_update_unix":1767000000,"time_next_update_unix":1767086400,"base_code":"USD","rates":{"USD":1,"EUR":0.85,"UAH":41.3,"JPY":150}}"""

    @Test fun bankBuysAndSells() {
        val t = Rates.parse(RateFrom.MONO, mono, 5)
        assertEquals(48.0, t.price("EUR", "UAH")!!, 1e-9)
        assertEquals(49.0, t.cost("EUR", "UAH")!!, 1e-9)
        assertEquals(1 / 49.0, t.price("UAH", "EUR")!!, 1e-9)
        assertEquals(1.15, t.price("EUR", "USD")!!, 1e-9)
        assertEquals(11.4 / 49.0, t.price("PLN", "EUR")!!, 1e-9)
        assertNull(t.price("JPY", "UAH"))
    }

    @Test fun officialAndWorld() {
        val n = Rates.parse(RateFrom.NBU, nbu, 5)
        assertEquals(48.5 / 41.2, n.price("EUR", "USD")!!, 1e-9)
        assertEquals("2026-12-29", java.time.LocalDate.ofEpochDay(n.day!!).toString())
        val w = Rates.parse(RateFrom.WORLD, world, 5)
        assertEquals(41.3 / 0.85, w.price("EUR", "UAH")!!, 1e-9)
        assertEquals(1_767_086_400_000, w.next)
        assertThrows(Exception::class.java) { Rates.parse(RateFrom.WORLD, """{"result":"error"}""", 5) }
    }

    @Test fun keepsAndRefreshes() {
        val f = File.createTempFile("rates", ".json").apply { delete() }
        val calls = ArrayList<String>()
        var down = false
        fun keeper() = RateKeeper(f, { u -> calls += u; if (down) error("no network"); if ("mono" in u) mono else if ("bank.gov" in u) nbu else world })
        val k = keeper()
        val start = 1_767_000_100_000
        assertTrue(k.refresh(false, now = start)); assertEquals(2, calls.size); assertNull(k.book.table(RateFrom.MONO))
        assertTrue(k.refresh(true, now = start + 1)); assertEquals(3, calls.size)
        assertEquals(RateFrom.MONO, k.book.best(true)!!.from); assertEquals(RateFrom.NBU, k.book.best(false)!!.from)
        k.refresh(true, now = start + 6 * 60_000); assertEquals(4, calls.size)
        k.refresh(true, now = start + 70 * 60_000); assertEquals(6, calls.size)
        k.pick("USD", "PLN", RateFrom.WORLD)
        down = true
        assertFalse(k.refresh(true, now = start + 100 * 3_600_000))
        val again = keeper().book
        assertEquals(listOf("USD", "PLN"), listOf(again.a, again.b)); assertEquals(3, again.tables.size); assertEquals(RateFrom.WORLD, again.best(true)!!.from)
        f.delete()
    }

    @Test fun writesNumbers() {
        assertEquals("48,50", Rates.rate(48.5)); assertEquals("1,98", Rates.rate(1.98)); assertEquals("5,00", Rates.rate(5.0)); assertEquals("10,00", Rates.rate(10.0)); assertEquals("1,1534", Rates.rate(1.15342)); assertEquals("0,00667", Rates.rate(1 / 150.0))
        assertEquals("1\u00A0234\u00A0567,80", Rates.sum(1_234_567.8)); assertEquals("0,00", Rates.sum(0.0))
        assertEquals("€", Rates.symbol("EUR")); assertEquals("NOK", Rates.symbol("NOK")); assertEquals("JPY", Rates.symbol("JPY"))
        assertEquals("Євро", Rates.name("EUR", Locale.forLanguageTag("uk")))
    }
}
