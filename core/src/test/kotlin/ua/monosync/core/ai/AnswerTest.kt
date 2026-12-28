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

    private fun chart(unit: String, vararg p: Pair<String, Double>, title: String = "Витрати у гривнях") =
        "```chart\n{\"type\":\"bars\",\"title\":\"$title\",\"unit\":\"$unit\",\"items\":[${p.joinToString(",") { "{\"label\":\"${it.first}\",\"value\":${it.second}}" }}]}\n```"

    @Test fun chartInsteadOfTheSameList() {
        val uah = chart("₴", "Перекази" to 2380.32, "Підписки" to 532.05, "Розваги" to 354.0, "Інше" to 100.0)
        val eur = chart("€", "Підписки" to 22.89, "Зв'язок" to 21.0, title = "Витрати в євро")
        val parts = Answer.parse(
            "Цього місяця ти витратив **3 366,37 ₴** та **74,86 €**.\n\n## Витрати в гривнях\n- Перекази: 2 380,32 ₴\n- **Підписки**: 532,05 ₴\n- Розваги — 354,00 ₴ (10%)\n- Без категорії: 100,00 ₴\n\n$uah\n" +
                "## Витрати в євро\n$eur\n- Підписки: 22,89 €\n- Зв'язок: 21,00 €\n\nПора глянути підписки.",
        )
        assertEquals(listOf("Text", "Heading", "Chart", "Heading", "Chart", "Text"), parts.map { it::class.simpleName })
        assertEquals(null, (parts[2] as Part.Chart).title); assertEquals(4, (parts[2] as Part.Chart).points.size)
        val table = Answer.parse("| Що | Сума |\n|---|---|\n| Перекази | 2 380,32 ₴ |\n| Підписки | 532,05 ₴ |\n\n$uah")
        assertEquals(1, table.size); assertEquals("Витрати у гривнях", (table[0] as Part.Chart).title)
    }

    @Test fun listsWithMoreThanTheChartStay() {
        val c = chart("₴", "Кафе" to 650.0, "Таксі" to 300.0)
        assertEquals(3, Answer.parse("- Кафе: 650 ₴, майже все в Aroma Kava\n- Таксі: 300 ₴\n$c").size)
        assertEquals(3, Answer.parse("- Кафе: 650 ₴\n- Книги: 120 ₴\n$c").size)
        assertEquals(3, Answer.parse("$c\n1. Постав ліміт на кафе\n2. Спробуй проїзний").size)
        assertEquals(2, Answer.parse("| Що | Сума | Разів |\n|---|---|---|\n| Кафе | 650 ₴ | 9 |\n| Таксі | 300 ₴ | 2 |\n\n$c").size)
    }
}
