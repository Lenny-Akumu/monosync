package ua.monosync.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.monosync.core.ai.AiChat
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiTool
import ua.monosync.core.ai.readSlip

class CashSlipTest {
    private val zone = ZoneId.of("Europe/Kyiv")
    private val today = LocalDate.of(2026, 12, 29)
    private val at = LocalDateTime.of(2026, 12, 28, 14, 30).atZone(zone).toInstant().toEpochMilli()
    private val uah = Currency.UAH

    private fun client(small: Boolean, vararg answers: String?) = object : AiClient {
        var n = 0
        override val small = small
        override fun chat(system: String, tools: List<AiTool>): AiChat = error("")
        override fun json(system: String, user: String, schema: JsonObject, photos: List<ByteArray>) = answers[n++]
        override fun models() = emptyList<String>()
        override fun close() {}
    }
    private fun form(sum: Any, fee: Any, total: Any, cur: String = "UAH", date: String = "28.12.2026", time: String = "14:32", card: String = "") =
        """{"is_receipt":true,"amount":$sum,"fee":$fee,"total":$total,"currency":"$cur","date":"$date","time":"$time","card_last4":"$card"}"""
    private fun slip(json: String) = client(false, json).readSlip(listOf(ByteArray(0)), today)
    private fun op(sum: Long = 200_000, own: Boolean = false, fee: Long = 0, card: String? = "4417") = SlipOp(sum, uah, fee = fee, time = at, card = card, own = own, cards = mapOf("0921" to "white"))

    @Test fun matches() {
        assertTrue(slip(form(2000, 0, 2000, card = "4417")).check(op(), zone).fine)
        assertTrue(slip(form(2000, 40, 2040)).check(op(fee = 4_000), zone).fine)
    }

    @Test fun findsTheFee() {
        assertEquals(SlipCheck(fee = 4_000), slip(form(2000, 40, 2040)).check(op(), zone))
        assertEquals(SlipCheck(fee = 4_000), slip(form(2000, 0, 2040)).check(op(), zone))
        assertEquals(SlipCheck(fee = 4_000), slip(form(0, 40, 2040)).check(op(), zone))
        // Held from the sum: 2000 given, 1960 came.
        assertEquals(SlipCheck(fee = 4_000), slip(form(2000, 40, 2000)).check(op(196_000), zone))
        assertEquals(SlipCheck(fee = 4_000), slip(form(2000, 0, 0)).check(op(196_000), zone))
        assertEquals(SlipCheck(fee = 4_000), slip(form(2000, 40, 1960)).check(op(196_000), zone))
    }

    @Test fun bankIsRight() {
        val c = slip(form(3500, 0, 3500, date = "12.12.2026", card = "1111")).check(op(), zone)
        assertEquals(SlipCheck(notes = listOf(SlipNote.SUM, SlipNote.DATE, SlipNote.CARD)), c)
        assertTrue(slip(form(2000, 0, 2000, date = "26.12.2026")).check(op(), zone).fine)
    }

    @Test fun ownIsCorrected() {
        val c = slip(form(3500, 35, 3535, date = "27 грудня 2026", time = "09:05:11", card = "0921")).check(op(own = true), zone)
        assertEquals(SlipCheck(350_000, null, 3_500, LocalDateTime.of(2026, 12, 27, 9, 5).atZone(zone).toInstant().toEpochMilli(), "white"), c)
        assertTrue(slip(form(2000, 0, 2000)).check(op(own = true), zone).fine)
    }

    @Test fun otherCurrency() {
        val eur = SlipOp(200_000, uah, Currency.EUR, 4_000, time = at)
        assertEquals(SlipCheck(given = 4_200, fee = 100), slip(form(42, 1, 43, "EUR")).check(eur, zone))
        assertTrue(slip(form(2000, 0, 2000)).check(eur, zone).fine)
        assertEquals(listOf(SlipNote.CURRENCY), slip(form(42, 0, 42, "USD")).check(eur, zone).notes)
    }

    @Test fun pages() {
        val s = client(true, """{"is_receipt":false}""", form(2000, 0, 0, date = "", time = ""), form(0, 40, 2040, card = "4417")).readSlip(List(3) { ByteArray(0) }, today)
        assertEquals(listOf(200_000L, 4_000L, 204_000L), listOf(s.sum, s.fee, s.total)); assertEquals(LocalTime.of(14, 32), s.time); assertEquals("4417", s.last4)
        assertThrows(AiException::class.java) { slip("""{"is_receipt":false}""") }
        assertThrows(AiException::class.java) { client(false, null).readSlip(listOf(ByteArray(0)), today) }
    }
}
