package ua.monosync.desktop

import org.junit.BeforeClass
import org.junit.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppStateTest {
    companion object {
        @JvmStatic @BeforeClass
        fun dir() { System.setProperty("monosync.dir", Files.createTempDirectory("ms").toString()) }
    }

    private fun fresh() = AppState().apply { resetData(); loadDemo() }
    private fun AppState.ids() = cards.map { it.id }

    @Test fun moveAndSwap() {
        val s = fresh()
        val start = s.ids()
        s.moveCard(start[0], 1)
        assertEquals(listOf(start[1], start[0]) + start.drop(2), s.ids())
        s.moveCard(s.ids()[0], -1)
        assertEquals(listOf(start[1], start[0]) + start.drop(2), s.ids())
        s.swapCards(start[0], start[3])
        assertEquals(listOf(start[1], start[3], start[2], start[0]), s.ids())
        s.makePrimary(start[2])
        assertEquals(start[2], s.ids()[0])
        s.moveCardTo(start[2], 99)
        assertEquals(start[2], s.ids().last())
    }

    @Test fun editPersists() {
        val s = fresh()
        val a = s.cards.first()
        s.saveCard(a.copy(name = "Моя", color = 4, renamed = true))
        s.toggleHidden(a.id)
        s.flush()
        val again = AppState()
        val b = again.account(a.id)!!
        assertEquals("Моя", b.name); assertEquals(4, b.color); assertTrue(b.hidden)
        assertTrue(again.homeCards.none { it.id == a.id })
    }

    @Test fun notesAndCategories() {
        val s = fresh()
        val t = s.db.txs.first { it.amount < 0 }
        s.setNote(t.id, "обід"); s.setCategory(t.id, "Кафе")
        assertEquals("Кафе", s.category(s.db.txs.first { it.id == t.id }))
        assertEquals(1, s.txs(query = "обід").size)
    }

    @Test fun english() {
        I18n.apply("en")
        assertEquals("Cards", tr("Картки"))
        I18n.apply("uk")
    }

    @Test fun editorRename() {
        val s = fresh()
        val id = s.cards.first().id
        s.editCard(id, "  Моя  ", 2)
        s.account(id)!!.let { assertEquals("Моя", it.name); assertTrue(it.renamed); assertEquals(2, it.color) }
        s.editCard(id, "   ", 3)
        s.account(id)!!.let { assertEquals("Моя", it.name); assertTrue(it.renamed); assertEquals(3, it.color) }
        s.editCard(id, "Чорна", 3)
        assertEquals(false, s.account(id)!!.renamed)
    }

    @Test fun reorderWithHidden() {
        val s = fresh()
        val home = s.homeCards.map { it.id }
        s.toggleHidden(home[0])
        s.moveCardTo(home[2], 0)
        assertEquals(home[2], s.cards.first().id)
        s.makePrimary(home[1])
        assertEquals(home[1], s.homeCards.first().id)
        assertEquals(s.cards.size, s.cards.map { it.order }.toSet().size)
    }

    @Test fun mergeKeepsUserChoices() {
        val s = AppState().apply { resetData() }
        val c = MonoClient(accounts = listOf(
            MonoAccount("a", balance = 1500, creditLimit = 1000, type = "black", maskedPan = listOf("537541******4417")),
            MonoAccount("b", balance = 700, type = "white"),
        ), jars = listOf(MonoJar("j", "Відпустка", balance = 50)))
        s.mergeClient(c)
        assertEquals(listOf("a", "b"), s.cards.map { it.id })
        s.account("a")!!.let { assertEquals(500, it.balance); assertEquals(1500, it.available()); assertEquals("Чорна", it.name) }
        s.editCard("b", "Щоденна", 5)
        s.toggleHidden("a")
        s.moveCardTo("b", 0)
        s.mergeClient(c.copy(accounts = c.accounts.map { it.copy(balance = it.balance + 1) }))
        assertEquals(listOf("b", "a"), s.cards.map { it.id })
        s.account("b")!!.let { assertEquals("Щоденна", it.name); assertEquals(5, it.color); assertEquals(701, it.balance) }
        assertTrue(s.account("a")!!.hidden)
        assertEquals("Відпустка", s.jars.single().name)
    }

    @Test fun statementRange() {
        val now = 2_000_000_000L
        assertEquals(now - 31 * 86400, syncFrom(0, now))
        assertEquals(now - 31 * 86400, syncFrom((now - 90 * 86400) * 1000, now))
        assertEquals(now - 3600 - 86400, syncFrom((now - 3600) * 1000, now))
    }

    @Test fun patterns() {
        I18n.apply("en")
        assertTrue(tr("Ліміт Monobank: ще 12 с").contains("12"))
        assertEquals(false, tr("Виписка Чорна (1/3)").any { it in '\u0400'..'\u04FF' })
        I18n.apply("uk")
    }
}
