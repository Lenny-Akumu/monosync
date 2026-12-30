package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportIdsTest {
    private val row = StatementRow(1_700_000_000_000, -10_000, Currency.UAH, "АТБ", card = "1234")

    @Test fun bothDevicesKnowEachOther() {
        val a = ImportIds("privat").next(row); val b = ImportIds("privat").next(row)
        assertTrue(b.all.containsAll(listOf(a.phone, a.pc)))
        assertEquals(4 + 40, a.phone.length); assertEquals(4 + 32, a.pc.length)
    }

    @Test fun equalRowsStayApart() {
        val ids = ImportIds("privat")
        assertNotEquals(ids.next(row).phone, ids.next(row).phone)
        assertNotEquals(a(ImportIds("privat")), a(ImportIds("pumb")))
    }

    private fun a(ids: ImportIds) = ids.next(row).pc
}
