package ua.monosync.core

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import ua.monosync.core.ai.SortBook

class ShopSitesTest {
    @Test fun `finds the site of a shop`() {
        mapOf(
            "Сільпо" to "silpo.ua", "Сільпо №12" to "silpo.ua", "АТБ" to "atbmarket.com", "ATB 1093" to "atbmarket.com", "АТБ-маркет" to "atbmarket.com",
            "Нова пошта" to "novapost.com", "Аптека 9-1-1" to "apteka911.ua", "Rozetka" to "rozetka.com.ua", "ROZETKA.COM.UA" to "rozetka.com.ua",
            "WWW.SOMESHOP.STORE" to "someshop.store", "LIQPAY*shop.example.com" to "shop.example.com", "H&M" to "hm.com",
        ).forEach { (n, s) -> assertEquals(n, s, ShopSites.of(n)) }
    }

    @Test fun `does not guess`() {
        listOf("Іван П.", "На каву", "Metro Pizza Львів", "Переказ на картку", "test@gmail.com", "Eva Kowalska Studio", "Єва Іваненко", "12.05", "liqpay.ua", "").forEach { assertNull(it, ShopSites.of(it)) }
    }

    @Test fun `asks only for new shops`() {
        val names = listOf("Сільпо", "Сільпо", "АТБ", "Rozetka", "Іван П.")
        val book = SortBook().face("АТБ", "|photo:x").with(mapOf(ShopSites.tried("Rozetka", 100)))
        assertEquals(listOf("Сільпо"), ShopSites.wanted(names, book, 101).map { it.first })
        assertEquals(listOf("Сільпо", "Rozetka"), ShopSites.wanted(names, book, 140).map { it.first })
        assertEquals(emptyList<Any>(), ShopSites.wanted(listOf("Сільпо"), SortBook().face("Сільпо", null), 1))
        assertEquals(1, ShopSites.wanted(listOf("Сільпо"), SortBook().face("Сільпо", null), 1) { true }.size)
    }

    @Test fun `uses the site the AI has named`() {
        val names = listOf("Сільпо", "Кавʼярня Вишня", "Кавʼярня Вишня", "Двір")
        assertEquals(listOf("Кавʼярня Вишня", "Двір"), ShopSites.unknown(names, SortBook()))
        val book = SortBook().with(mapOf(ShopSites.said("Кавʼярня Вишня", "https://www.Vyshnia.ua/menu"), ShopSites.said("Двір", null)))
        assertEquals(emptyList<String>(), ShopSites.unknown(names, book))
        assertEquals(listOf("Сільпо" to "silpo.ua", "Кавʼярня Вишня" to "vyshnia.ua"), ShopSites.wanted(names, book, 1))
        listOf("не знаю", "liqpay.ua", "a b.ua", "").forEach { assertEquals("-", ShopSites.said("Двір", it).second) }
    }
}
