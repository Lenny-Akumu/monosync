package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DateQueryTest {
    private val today = LocalDate.parse("2026-06-20")
    private fun d(s: String) = LocalDate.parse(s)
    private fun check(q: String, from: String, to: String = from, rest: String = "") {
        val r = DateQuery(q, today)
        assertEquals(q, d(from) to d(to), r.period)
        assertEquals(q, rest, r.rest.trim().replace(Regex(" +"), " "))
    }

    @Test fun days() {
        listOf("12.05.2025", "12/05/2025", "12.5.25", "2025-05-12", "12 травня 2025", "12 травня 2025 року", "за 12.05.2025", "12 трав 2025", "12 May 2025").forEach { check(it, "2025-05-12") }
        check("12 травня", "2026-05-12"); check("12 грудня", "2025-12-12"); check("12/05", "2026-05-12")
        check("сьогодні", "2026-06-20"); check("Вчора", "2026-06-19")
        check("сільпо 12.05.2025", "2025-05-12", rest = "сільпо")
    }

    @Test fun monthsAndYears() {
        listOf("травень", "Травень 2026", "за травень", "у травні", "травнь", "05.2026", "2026 травень", "трав. 2026").forEach { check(it, "2026-05-01", "2026-05-31") }
        listOf("травень 2025", "травня 2025р.", "may 2025").forEach { check(it, "2025-05-01", "2025-05-31") }
        check("грудень", "2025-12-01", "2025-12-31")
        check("2025 рік", "2025-01-01", "2025-12-31"); check("минулий місяць", "2026-05-01", "2026-05-31")
        check("кава травень 2025", "2025-05-01", "2025-05-31", "кава")
    }

    @Test fun periods() {
        listOf("12.05.2026 і 15.05.2026", "12.05.2026 - 15.05.2026", "12.05.2026 15.05.2026", "з 12.05.2026 по 15.05.2026", "від 12.05 до 15.05.2026", "12-15 травня", "12 і 15 травня 2026", "15.05.2026 – 12.05.2026", "12.05-15.05", "12.05.2026-15.05.2026", "12 травня - 15 травня")
            .forEach { check(it, "2026-05-12", "2026-05-15") }
        check("березень - травень 2025", "2025-03-01", "2025-05-31"); check("листопад - січень 2026", "2025-11-01", "2026-01-31")
        check("листопад - січень", "2025-11-01", "2026-01-31"); check("травень - липень", "2026-05-01", "2026-07-31")
        check("з 12.05.2026", "2026-05-12", "2026-06-20")
        check("атб 12.05.2026 і 15.05.2026 >500", "2026-05-12", "2026-05-15", "атб >500")
    }

    @Test fun notDates() = listOf("сільпо", "100-300", ">500", "450,99", "99.90", "2025", "32.05.2025", "G-7", "1 500", "сервіс", "квітка").forEach { assertNull(it, DateQuery(it, today).period) }

    @Test fun findsWithDates() {
        fun hit(q: String, sum: Long, day: String, vararg t: String) = Finder(q, today).matches(sum, sequenceOf(*t)) { d(day) }
        assertTrue(hit("12.05.2025", -100, "2025-05-12", "Х")); assertFalse(hit("12.05.2025", -100, "2025-05-13", "Х"))
        assertTrue(hit("атб травень >100", -50000, "2026-05-30", "АТБ")); assertFalse(hit("атб травень >100", -5000, "2026-05-30", "АТБ")); assertFalse(hit("атб травень", -5000, "2026-05-30", "Сільпо"))
        assertTrue(hit("12.05", -1205, "2026-01-01", "Х")); assertTrue(hit("12.05", -5000, "2026-05-12", "Х")); assertFalse(hit("12.05", -5000, "2026-05-13", "Х"))
        assertTrue(hit("99.90", -9990, "2026-01-01", "Х")); assertTrue(hit("2025", -202500, "2026-01-01", "Х"))
    }
}
