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
        Thread.sleep(300)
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
}
