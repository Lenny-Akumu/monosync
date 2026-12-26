package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StatementTest {
    private val utc = ZoneOffset.UTC

    @Test fun monoCsv() {
        val csv = "\uFEFF\"Дата i час операції\",\"Деталі операції\",\"MCC\",\"Сума в валюті картки (UAH)\",\"Сума в валюті операції\",\"Валюта\",\"Курс\",\"Сума комісій (UAH)\",\"Сума кешбеку (UAH)\",\"Залишок після операції\"\n" +
            "\"03.01.2026 12:15:00\",\"Сільпо\",\"5411\",\"-245.50\",\"-245.50\",\"UAH\",\"—\",\"0.00\",\"0.00\",\"1000.00\"\n" +
            "\"02.01.2026 09:00:00\",\"Від: Іван\",\"4829\",\"500.00\",\"500.00\",\"UAH\",\"—\",\"0.00\",\"0.00\",\"1245.50\"\n"
        val r = StatementImport.read(csv.toByteArray(), utc)
        assertEquals(2, r.size)
        assertEquals(-24550, r[0].amountMinor); assertEquals("Сільпо", r[0].description); assertEquals(5411, r[0].mcc)
        assertEquals(100000L, r[0].balanceMinor); assertEquals(50000, r[1].amountMinor)
        assertEquals(1767442500000L, r[0].time)
    }

    @Test fun privatStyleSemicolonCp1251() {
        val csv = "Виписка з карти\n" +
            "Дата;Категорія;Картка;Опис операції;Сума в валюті карти;Валюта карти;Сума в валюті транзакції;Валюта транзакції;Залишок на кінець періоду;Валюта залишку\n" +
            "05.01.2026 18:44:00;Супермаркети;5168 **** **** 1234;MERCADONA;-1 593,37;UAH;-31,23;EUR;86 063,16;UAH\n"
        val r = StatementImport.read(csv.toByteArray(charset("windows-1251")), utc)
        assertEquals(1, r.size)
        val x = r[0]
        assertEquals(-159337, x.amountMinor); assertEquals("1234", x.card); assertEquals(Currency.UAH, x.currency)
        assertEquals(-3123L, x.operationMinor); assertEquals(Currency.EUR, x.operationCurrency); assertEquals("MERCADONA", x.description)
    }

    @Test fun debitCreditColumns() {
        val csv = "Date,Time,Description,Debit,Credit\n2026-01-05,14:30,Coffee,45.00,\n2026-01-06,,Salary,,1200.00\n"
        val r = StatementImport.read(csv.toByteArray(), utc)
        assertEquals(-4500, r[0].amountMinor); assertEquals(true, r[0].hasTime)
        assertEquals(120000, r[1].amountMinor); assertEquals(false, r[1].hasTime)
    }

    @Test fun xlsx() {
        val shared = "<?xml version=\"1.0\"?><sst><si><t>Дата</t></si><si><t>Опис</t></si><si><t>Сума</t></si><si><t>АТБ</t></si></sst>"
        val sheet = "<?xml version=\"1.0\"?><worksheet><sheetData>" +
            "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c><c r=\"C1\" t=\"s\"><v>2</v></c></row>" +
            "<row r=\"2\"><c r=\"A2\"><v>46027.5</v></c><c r=\"B2\" t=\"s\"><v>3</v></c><c r=\"C2\"><v>-99.9</v></c></row>" +
            "</sheetData></worksheet>"
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            z.putNextEntry(ZipEntry("xl/sharedStrings.xml")); z.write(shared.toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml")); z.write(sheet.toByteArray()); z.closeEntry()
        }
        val r = StatementImport.read(bos.toByteArray(), utc)
        assertEquals(1, r.size); assertEquals(-9990, r[0].amountMinor); assertEquals("АТБ", r[0].description)
        assertEquals(java.time.LocalDateTime.of(2026, 1, 5, 12, 0).toInstant(utc).toEpochMilli(), r[0].time)
    }
}
