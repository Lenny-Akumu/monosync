package ua.monosync.core.ai

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SortingTest {
    private val own = listOf("Вейпи", "Риболовля")
    private fun tx(title: String, category: String? = "Інше", items: List<String> = emptyList(), tags: List<String> = emptyList()) = SortTx(title, 5999, items, category, tags)

    private class Fake(val asked: ArrayList<String>, vararg answers: String?) : AiClient {
        val left = answers.toMutableList()
        override fun chat(system: String, tools: List<AiTool>): AiChat = error("no chat")
        override fun json(system: String, user: String, schema: JsonObject, photos: List<ByteArray>): String? { asked += user; return left.removeFirst() }
        override fun models() = emptyList<String>()
        override fun close() {}
    }

    @Test fun learnsWordsThenAsksOnlyAboutUnknownShops() {
        val asked = ArrayList<String>()
        val txs = listOf(tx("VapeShop Lviv"), tx("Smoke Point"), tx("Smoke Point"), tx("Сільпо", "Продукти"), tx("Кіоск", "Вейпи", listOf("Картридж Vaporesso XROS")))
        val got = SortBook().learn({ Fake(asked, """{"rows":[{"n":0,"words":["картридж*","vape*","XROS"]},{"n":1,"words":["вудк*"]}]}""", """{"rows":[{"n":0,"category":"Вейпи"},{"n":1,"category":""}]}""") }, txs, own)!!
        val book = SortBook(got)
        assertTrue("Картридж Vaporesso" in asked[0])
        assertTrue("0. Smoke Point" in asked[1] && "Сільпо" in asked[1] && "VapeShop" !in asked[1] && "Кіоск" !in asked[1])
        assertEquals("Вейпи", book.suggest(tx("VapeShop Lviv"), own))
        assertEquals("Вейпи", book.suggest(tx("Smoke Point"), own))
        assertNull(book.suggest(tx("Сільпо", "Продукти"), own))
        assertEquals("Риболовля", book.suggest(tx("Epicentr", items = listOf("Вудка спінінг")), own))
        assertNull(book.learn({ error("nothing to ask") }, txs, own))
        // One more category reopens the shops that fitted none, but not the words already learned.
        val more = own + "Кава з Олею"
        assertEquals(listOf("сільпо"), book.unknown(txs, more).map { it.shop })
        assertEquals(listOf("Кава з Олею"), book.unlearned(more, setOf("Вейпи")))
    }

    @Test fun noMeansNo() {
        val book = SortBook(mapOf("c|вейпи" to "vape*", "a|smoke point" to "вейпи"))
        assertNull(book.refuse(tx("Smoke Point"), "Вейпи").suggest(tx("Smoke Point"), own))
        assertNull(book.settle("smoke point", own).suggest(tx("Smoke Point"), own))
        assertEquals("Вейпи", book.settle("smoke point", own).suggest(tx("Smoke Point"), own + "Нова"))
        assertNull(book.suggest(tx("Smoke Point", tags = listOf("Вейпи")), own))
        assertNull(book.suggest(tx("Smoke Point", "Риболовля"), own))
        val bill = SortTx("Витрата", null, listOf("Vape pod"), "Готівка", generic = true)
        assertEquals("Вейпи", book.suggest(bill, own))
        assertNull(book.refuse(bill, "Вейпи").suggest(bill, own))
    }

    @Test fun ownCategoryLeadsAndTheOldOneStays() {
        val o = setOf<String>("Вейпи", "Риболовля"); val other = setOf<String?>("Інше")
        assertEquals("Вейпи" to listOf("Готівка"), SortBook.place("Готівка", emptyList(), "Вейпи", o, other))
        assertEquals("Вейпи" to emptyList<String>(), SortBook.place("Інше", emptyList(), "Вейпи", o, other))
        assertEquals("Риболовля" to listOf("Вейпи"), SortBook.place("Риболовля", emptyList(), "Вейпи", o, other))
    }

    @Test fun tapsAddRemoveAndLead() {
        val none = emptyList<String>()
        assertEquals("a" to none, SortBook.tap("x", none, "a", auto = true))
        assertEquals("a" to listOf("b"), SortBook.tap("a", none, "b"))
        assertEquals("a" to none, SortBook.tap("a", listOf("b"), "b"))
        assertEquals("b" to listOf("c"), SortBook.tap("a", listOf("b", "c"), "a"))
        assertEquals(null to none, SortBook.tap("a", none, "a"))
        assertEquals("c" to listOf("a", "b"), SortBook.lead("a", listOf("b", "c"), "c"))
    }

    @Test fun agreedShopsGoWithoutAsking() {
        val b = SortBook().agree("smoke point", "Вейпи")
        assertEquals("Вейпи", b.agreed("smoke point", own))
        assertNull(b.settle("smoke point", own, "Продукти").agreed("smoke point", own))
        assertEquals("Риболовля", b.settle("smoke point", own, "Риболовля").agreed("smoke point", own))
    }

    @Test fun standardCategoriesAreNotOwn() {
        assertEquals(listOf("Вейпи"), SortBook.own(listOf("Продукти", "Готівка", "Інше", "Вейпи")) { it })
    }

    @Test fun judgesPayeesOnce() {
        val asked = ArrayList<String>()
        val pays = listOf("OnTaxi", "Aroma", "Брата").map { AiTx(1, -100, ua.monosync.core.Currency.UAH, it, null, null, null) }
        val got = SortBook().judge({ Fake(asked, """{"rows":[{"n":0,"kind":"ride"},{"n":1,"kind":"castle"}]}""") }, pays)
        val book = SortBook(got)
        assertEquals(listOf("ride", "other", "other"), pays.map { book.kinds[it.key] })
        assertTrue("0. OnTaxi" in asked[0])
        assertTrue(book.judge({ error("nothing to ask") }, pays).isEmpty())
    }
}
