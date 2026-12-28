package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class PagesTest {
    private val zone = ZoneId.of("Europe/Kyiv")
    private fun ms(d: String) = LocalDate.parse(d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val dec = YearMonth.of(2026, 12)

    @Test fun chargeDays() {
        fun of(p: Period, last: String, next: String, m: YearMonth) = p.days(ms(last), ms(next), m, zone).map { it.dayOfMonth }
        assertEquals(listOf(5), of(Period.MONTHLY, "2026-12-05", "2027-01-05", dec))
        assertEquals(listOf(5), of(Period.MONTHLY, "2026-12-05", "2027-01-05", YearMonth.of(2027, 3)))
        assertEquals(listOf(28), of(Period.MONTHLY, "2026-12-31", "2027-01-31", YearMonth.of(2027, 2)))
        assertEquals(listOf(31), of(Period.MONTHLY, "2026-12-31", "2027-01-31", YearMonth.of(2027, 3)))
        assertEquals(listOf(21, 28), of(Period.WEEKLY, "2026-12-21", "2026-12-28", dec))
        assertEquals(emptyList<Int>(), of(Period.YEARLY, "2026-12-01", "2027-12-01", YearMonth.of(2027, 5)))
        assertEquals(11_940L, Period.MONTHLY.yearly(995)); assertEquals(100L, Period.YEARLY.monthly(1200))
    }

    @Test fun rates() {
        assertEquals("1 € = 48,78 ₴", Exchange.rate(-100_000, Currency.UAH, 2050, Currency.EUR))
        assertEquals("1 € = 48,78 ₴", Exchange.rate(2050, Currency.EUR, -100_000, Currency.UAH))
        assertEquals("1 € = 1,1500 $", Exchange.rate(-1000, Currency.EUR, 1150, Currency.USD))
        assertNull(Exchange.rate(5, Currency.UAH, 5, Currency.UAH))
    }

    @Test fun jarFromText() {
        val jars = listOf(Triple("e", "€", 978), Triple("s", "Банка «На море»", 980), Triple("s2", "На море", 978))
        assertEquals("e", Jars.linked("Часткове зняття банки «€»", 978, jars))
        assertEquals("s", Jars.linked("Поповнення «на море»", 980, jars))
        assertEquals("s2", Jars.linked("З банки «На море»", 978, jars))
        assertNull(Jars.linked("Поповнення банки «Чужа»", 980, jars)); assertNull(Jars.linked("Кафе «€»", 978, jars))
    }

    @Test fun jarSavings() {
        val rows = listOf(
            JarMove("card", "jar", "Переказ", -50_000, 980, dec),
            JarMove("card", null, "Поповнення «Відпустка»", -10_000, 980, dec),
            JarMove("card", null, "Поповнення «Відпустка 2»", -70_000, 980, dec),
            JarMove("jar", "card", "На банку", 30_000, 980, dec.minusMonths(1)),
            JarMove("card", "jar", "На банку", -30_000, 980, dec.minusMonths(1)),
            JarMove("card", "jar", "євро", -1_000, 978, dec),
        )
        val s = Jars.saved("jar", "Банка «Відпустка»", 980, rows)
        assertEquals(mapOf(dec to 60_000L, dec.minusMonths(1) to 30_000L), s)
        assertEquals(10_000L, Jars.pace(s, dec))
        assertEquals(YearMonth.of(2027, 3), Jars.reached(75_000, 100_000, 10_000, dec))
        assertNull(Jars.reached(100_000, 100_000, 10_000, dec)); assertNull(Jars.reached(0, 100_000, 0, dec)); assertNull(Jars.reached(0, null, 5, dec))
    }
}
