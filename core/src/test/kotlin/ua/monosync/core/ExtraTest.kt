package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ExtraTest {
    private val hour = 3600_000L
    private fun row(id: String, h: Int, amount: Long, title: String, mcc: Int? = null, extra: Extra = Extra.NONE, transfer: Boolean = false) = ExtraRow(id, h * hour, amount, 980, title, mcc, transfer, extra)
    private fun run(rows: List<ExtraRow>, marks: Map<String, MarkDays> = emptyMap()): Map<String, Extra> {
        val out = Extras.settle(rows, marks, ZoneOffset.UTC)
        val next = rows.map { ExtraRow(it.id, it.time, it.amount, it.currency, it.title, it.mcc, it.transfer, out[it.id] ?: it.extra) }
        assertEquals("settling twice changes nothing", emptyMap<String, Extra>(), Extras.settle(next, marks, ZoneOffset.UTC))
        return next.associate { it.id to it.extra }
    }

    @Test fun `a refund finds its purchase`() {
        val e = run(listOf(row("a", 1, -50_000, "Rozetka", 5732), row("b", 2, -20_000, "Rozetka", 5732), row("r", 50, 20_000, "Rozetka", 5732)))
        assertEquals(20_000, e.getValue("b").refund); assertEquals(0, e.getValue("a").refund)
        assertEquals(20_000, e.getValue("b").aside(-20_000)); assertEquals(20_000, e.getValue("r").aside(20_000))
    }

    @Test fun `a part of the sum and a word before the shop`() {
        val e = run(listOf(row("a", 1, -50_000, "Rozetka", 5732), row("r", 5, 10_000, "Скасування. Rozetka"), row("r2", 6, 45_000, "Rozetka", 5732)))
        assertEquals(10_000, e.getValue("a").refund)
        assertEquals(null, e.getValue("r2").back)
    }

    @Test fun `money from a person is not a refund`() {
        val e = run(listOf(row("a", 1, -50_000, "Іван П.", 4829), row("r", 5, 50_000, "Іван П.", 4829), row("s", 6, 50_000, "Зарплата")))
        assertTrue(e.values.all { it.isEmpty })
    }

    @Test fun `debts close by themselves`() {
        val shares = Extra.evenly(-90_000, listOf("Іван", "Саша"))
        assertEquals(listOf(30_000L, 30_000L), shares.map { it.sum })
        val e = run(listOf(row("a", 1, -90_000, "Пузата хата", 5812, Extra(shares = shares)), row("i", 3, 10_000, "Іван Петренко"), row("i2", 4, 20_000, "Іван Петренко"), row("s", 5, 30_000, "Олександр К.", 4829)))
        assertEquals(listOf(0L, 0L), e.getValue("a").shares.map { it.left })
        assertEquals("Саша", e.getValue("s").back?.who)
        assertEquals(60_000, e.getValue("a").aside(-90_000))
    }

    @Test fun `two equal debts and an unknown name wait for the user`() {
        val e = run(listOf(row("a", 1, -90_000, "Кафе", 5812, Extra(shares = Extra.evenly(-90_000, listOf("Маша", "Саша")))), row("s", 5, 30_000, "Олександр К.", 4829)))
        assertEquals(null, e.getValue("s").back)
    }

    @Test fun `an unlinked income stays alone and a lost purchase frees its refund`() {
        val e = run(listOf(row("a", 1, -20_000, "Rozetka", 5732, Extra(refund = 20_000)), row("r", 5, 20_000, "Rozetka", 5732, Extra(alone = true)), row("x", 6, 7_000, "АТБ", 5411, Extra(back = Back(3 * hour, -7_000, "АТБ")))))
        assertEquals(0, e.getValue("a").refund)
        assertEquals(null, e.getValue("x").back)
    }

    @Test fun `marks of a period`() {
        val days = mapOf("Карпати" to MarkDays(LocalDate.of(1970, 1, 2), LocalDate.of(1970, 1, 3)))
        val e = run(listOf(row("a", 1, -1, "x"), row("b", 25, -1, "x"), row("c", 26, -1, "x", extra = Extra(off = listOf("Карпати"))), row("d", 27, 1, "y"), row("t", 28, -1, "z", transfer = true)), days)
        assertEquals(listOf("b"), e.filter { "Карпати" in it.value.marks }.keys.toList())
        assertEquals(days["Карпати"], MarkDays.of(days["Карпати"].toString()))
    }

    @Test fun `parts of a receipt shrink evenly`() {
        val n = Extra.net(mapOf("a" to 700L, "b" to 301L), 500)
        assertEquals(501, n.values.sum()); assertEquals(mapOf("a" to 0L), Extra.net(mapOf("a" to 5L), 9))
    }

    @Test fun `a debt written by hand closes too`() {
        val d = mapOf("debt:1" to Owed("Іван", 50_000, 980, hour, "ремонт").toJson(), "debt:2" to Owed("Оля", 7_000, 840, hour).toJson(), "debt:3" to "")
        val rows = listOf(row("i", 24 * 300, 20_000, "Іван П.", 4829), row("s", 24 * 300 + 1, 30_000, "ремонт", 5732))
        val got = Extras.settle(rows + Owed.rows(d), mapOf("Дім" to MarkDays(LocalDate.of(1970, 1, 1), LocalDate.of(1971, 1, 1))), ZoneOffset.UTC)
        val now = Owed.settled(d, d, got)
        assertEquals(20_000, Owed.of(now["debt:1"])!!.got); assertEquals(d["debt:2"], now["debt:2"])
        assertEquals("Іван", got.getValue("i").back?.who); assertEquals(null, got["s"])
        assertEquals(listOf(30_000L, 7_000L), Debt.all(emptyList(), now).flatMap { p -> p.left.map { it.second } }.sortedDescending())
        assertEquals(d, Owed.settled(d, mapOf("debt:1" to "x"), got))
    }

    @Test fun `text and back`() {
        val e = Extra(listOf("Дім"), shares = listOf(Share("Іван", 5, 2)), back = Back(1, -2, "АТБ"))
        assertEquals(e, Extra.of(e.toJson())); assertEquals(null, Extra.NONE.toJson()); assertEquals(Extra.NONE, Extra.of("broken"))
    }

    private fun tx(id: String, day: Long, amount: Long, extra: Extra, category: String = "Кафе") =
        ua.monosync.core.ai.AiTx(day * 24 * hour, amount, Currency.UAH, "x$id", category, null, null, id = id, parts = Extra.net(mapOf<String?, Long>(category to -amount), extra.aside(amount)), extra = extra)

    @Test fun `sums of marks count the own part`() {
        val l = Extra(marks = listOf("Карпати"), shares = listOf(Share("Іван", 30_000)))
        val m = MarkSum.all(listOf(tx("a", 1, -90_000, l), tx("b", 2, -10_000, Extra(listOf("Карпати")), "Паливо"), tx("c", 2, -5, Extra.NONE)), mapOf("Дім" to MarkSum.PLAIN)).associateBy { it.name }
        assertEquals(listOf(Currency.UAH to 70_000L), m.getValue("Карпати").sums)
        assertEquals(listOf("Кафе" to 60_000L, "Паливо" to 10_000L), m.getValue("Карпати").cats.map { it.first to it.third })
        assertTrue(m.getValue("Дім").ops.isEmpty())
    }

    @Test fun `debts of one person come together`() {
        val d = Debt.all(listOf(tx("a", 1, -90_000, Extra(shares = listOf(Share("Іван", 30_000), Share("Оля", 1000, 1000)))), tx("b", 2, -9_000, Extra(shares = listOf(Share("іван ", 3_000, 1_000))))))
        assertEquals(listOf(true, false), d.map { it.open }); assertEquals(32_000, d[0].left.single().second)
    }

    @Test fun `a mark taken away stays away`() {
        val e = Extra(listOf("a", "b")).marked(listOf("b", "c"))
        assertEquals(listOf("b", "c"), e.marks); assertEquals(listOf("a"), e.off); assertEquals(emptyList<String>(), e.marked(listOf("a")).off - listOf("b", "c"))
    }

    @Test fun `choices start with what is owed`() {
        val a = row("a", 1, -90_000, "Кафе", 5812, Extra(shares = listOf(Share("Саша", 30_000)))); val b = row("b", 2, -5_000, "АТБ", 5411)
        val i = row("i", 9, 30_000, "Скасування. АТБ")
        assertEquals(listOf("Саша", null, null), Extras.choices(listOf(a, b, i), i).map { it.who }); assertEquals("АТБ", Extras.choices(listOf(a, b, i), i)[1].title)
        assertEquals(1, Extras.choices(listOf(a, b, i), i, "атб").size)
    }

    @Test fun `english plurals`() = assertEquals(listOf("in 31 days, 1 day", "21 categories", "11 days", "101 cards"), listOf("in 31 day, 1 day", "21 category", "11 days", "101 card").map(Plural::english))
}
