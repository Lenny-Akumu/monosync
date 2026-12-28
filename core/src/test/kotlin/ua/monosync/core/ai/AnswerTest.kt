package ua.monosync.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTest {
    @Test
    fun `answer is split into parts`() {
        val parts = Answer.parse(
            """
            ## Де зекономити
            За місяць пішло **6 412 ₴**.

            1. Розваги
               - Steam
            - Підписки

            | Стаття | Сума |
            |---|---:|
            | Кафе | 650 ₴ |
            | Таксі |

            > Почни з підписок
            > Це найлегше

            ```chart
            {"type":"donut","title":"Куди","unit":"₴","items":[{"label":"Кафе","value":650},{"label":"Розваги","value":"1 847,24"},{"label":"Нуль","value":0}]}
            ```
            ```chart
            {"type":"stats","items":[{"label":"Витрачено","value":"6 412 ₴","note":"+7%"}]}
            ```
            """.trimIndent(),
        )
        assertEquals(Part.Heading("Де зекономити"), parts[0])
        assertEquals(Part.Text("За місяць пішло **6 412 ₴**."), parts[1])
        assertEquals(listOf(Part.Item("Розваги", "1"), Part.Item("Steam", null, 1), Part.Item("Підписки", null)), parts.subList(2, 5))
        assertEquals(Part.Table(listOf("Стаття", "Сума"), listOf(listOf("Кафе", "650 ₴"), listOf("Таксі", ""))), parts[5])
        assertEquals(Part.Tip("Почни з підписок\nЦе найлегше"), parts[6])
        assertEquals(listOf(1847.24, 650.0), (parts[7] as Part.Chart).points.map { it.value })
        assertEquals("+7%", (parts[8] as Part.Stats).items[0].note)
    }

    @Test
    fun `broken charts are dropped and the text stays`() {
        val parts = Answer.parse("Текст\n```chart\n{\"type\":\"bars\",\"items\":[\n```\nще\n```chart\n{\"type\":\"line\",\"items\":[{\"label\":\"a\",\"value\":1}]}")
        assertEquals(listOf(Part.Text("Текст"), Part.Text("ще")), parts)
        assertTrue(Answer.parse("").isEmpty())
        assertEquals(listOf(Part.Text("a\nb")), Answer.parse("a\nb"))
    }

    @Test
    fun `stars in shop names are not formatting`() {
        assertEquals(listOf(Span("LIQPAY*SHOP 5*3")), Answer.spans("LIQPAY*SHOP 5*3"))
        assertEquals(listOf(Span("a "), Span("b", bold = true), Span(" "), Span("c", italic = true)), Answer.spans("a **b** *c*"))
    }

    @Test
    fun `amounts are short`() {
        assertEquals("6\u00A0413\u00A0₴", Answer.amount(6412.69, "₴"))
        assertEquals("21,96\u00A0€", Answer.amount(21.96, "€"))
        assertEquals("−5%", Answer.amount(-5.0, "%"))
        assertEquals("22,9", Answer.amount(22.9))
    }

    @Test fun buttons() {
        val p = Answer.parse("Ось:\n```app\n{\"card\":\"Євро\",\"buttons\":[{\"do\":\"add\",\"amount\":\"85,5\",\"kind\":\"expense\"},{\"do\":\"open\",\"page\":\"nowhere\"},{\"do\":\"budget\",\"category\":\"Кафе\"},{\"do\":\"hack\"},{\"do\":\"open\",\"page\":\"budgets\"}]}\n```").last() as Part.Buttons
        assertEquals(listOf(AppAction.Verb.ADD, AppAction.Verb.OPEN), p.items.map { it.verb })
        assertEquals(8550L, p.items[0].amount); assertEquals("Євро", p.items[0].account); assertEquals("Бюджети", p.items[1].label)
        assertEquals("Чорна", AppAction.find(listOf("Чорна", "Чорна 2"), "чорна") { it })
        assertEquals(null, AppAction.find(listOf("Картка А", "Картка Б"), "картка") { it })
        assertEquals("Біла картка", AppAction.find(listOf("Біла картка", "Євро"), "біла") { it })
    }

    @Test fun guideKnowsTheDevice() {
        assertTrue("Сканувати код" in guide(Device.PHONE) && "Три панелі" !in guide(Device.PHONE))
        assertTrue("Три панелі" in guide(Device.PC) && "budgets" in guide(Device.PC))
    }
}
