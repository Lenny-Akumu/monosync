package ua.monosync.core

import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import ua.monosync.core.ai.readSeek

class SearchTest {
    private val own = listOf(
        SearchItem(SearchKind.LOAN, "iPhone 16", "ПУМБ"), SearchItem(SearchKind.JAR, "На відпустку"), SearchItem(SearchKind.BANK, "ПриватБанк"),
        SearchItem(SearchKind.CARD, "Чорна картка", words = "UAH гривня 4821"), SearchItem(SearchKind.SUB, "Netflix"),
    )
    private val book = SearchBook(SearchMap.phone + own)

    private fun top(q: String) = book.find(q).firstOrNull()?.title

    @Test fun `finds pages, functions and own things`() {
        assertEquals("Кредити", top("кредити"))
        assertEquals("Кредити", top("Кред"))
        assertEquals("Аналітика", top("аналітика"))
        assertEquals("Конвертер валют", top("курс долара"))
        assertEquals("Акцентний колір", top("де змінити колір"))
        assertEquals("iPhone 16", top("iphone"))
        assertEquals("На відпустку", top("відпустка"))
        assertEquals("ПриватБанк", top("приват"))
        assertEquals("Чорна картка", top("4821"))
        assertEquals("Netflix", top("netflix"))
        assertEquals("Експорт операцій", top("excel"))
        assertEquals("Зарплата", top("зарплату"))
    }

    @Test fun `forgives typos and the wrong layout`() {
        assertEquals("Підписки", top("підпсики"))
        assertEquals("Netflix", top("netfilx"))
        assertEquals("Кредити", top("rhtlbnb"))
        assertEquals("Netflix", top("туеадшч"))
        assertEquals("Зимова іконка", top("pbvjdf srjyrf"))
        assertEquals("Зимова іконка", top("зимова иконка"))
        assertEquals("Акцентний колір", top("де змінити колір"))
    }

    @Test fun `knows english names`() {
        val en = SearchBook(SearchMap.phone) { if (it == "Банки") "Jars" else it }
        assertEquals("Банки", en.find("jars").first().title)
        assertEquals("Підписки", en.find("subscriptions").first().title)
    }

    @Test fun `finds nothing for a real question`() {
        assertTrue(book.find("скільки пішло на каву влітку").isEmpty())
        assertTrue(book.find("").isEmpty())
        assertTrue(book.find("сільпо").isEmpty())
    }

    @Test fun `every place has its own id`() {
        for (l in listOf(SearchMap.phone, SearchMap.pc)) assertEquals(l.size, l.map { it.id }.distinct().size)
    }

    @Test fun `alternatives in a search`() {
        val f = Finder("сільпо | silpo >200")
        assertTrue(f.matches(-10000, sequenceOf("Сільпо")))
        assertTrue(f.matches(-30000, sequenceOf("SILPO 12")))
        assertTrue(!f.matches(-10000, sequenceOf("SILPO 12")))
        assertTrue(!f.matches(-30000, sequenceOf("АТБ")))
        assertTrue(Finder("|").isEmpty)
        assertTrue(Finder("сільпо |").matches(-1, sequenceOf("Сільпо")))
    }

    @Test fun `reads the answer of the model`() {
        fun read(s: String) = readSeek(Json.parseToJsonElement(s) as JsonObject, own, listOf("Кафе", "Продукти"), listOf("Чорна картка"))
        val r = read("""{"places":[2,99],"operations":true,"texts":["кава","aroma","500"],"kind":"expense","category":"кафе","account":"","from":"2026-06-01","to":"2026-08-31","min":0,"max":150}""")
        assertEquals(listOf("На відпустку"), r.places.map { it.title })
        val o = r.ops!!
        assertEquals("Кафе", o.category)
        assertNull(o.account)
        fun fits(sum: Long, name: String, day: String, cat: String = "Кафе") = o.fits(sum, false, listOf(cat), listOf("Чорна картка"), sequenceOf(name), LocalDate.parse(day))
        assertTrue(fits(-9000, "Aroma Kava", "2026-08-31"))
        assertTrue(!fits(-19000, "Aroma Kava", "2026-08-31"))
        assertTrue(!fits(-9000, "Aroma Kava", "2026-09-01"))
        assertTrue(!fits(9000, "Aroma Kava", "2026-07-01"))
        assertTrue(!fits(-9000, "Aroma Kava", "2026-07-01", "Продукти"))
        assertTrue(read("""{"places":[],"operations":true,"texts":[],"kind":"any","category":"","min":0,"max":0}""").isEmpty)
        assertTrue(read("""{}""").isEmpty)
    }
}
