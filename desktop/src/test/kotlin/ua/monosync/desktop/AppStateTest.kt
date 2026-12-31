package ua.monosync.desktop

import ua.monosync.core.sync.*
import org.junit.BeforeClass
import org.junit.Test
import ua.monosync.core.ai.ChatLine
import ua.monosync.core.ai.Plan
import ua.monosync.core.ai.Step
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

    @Test fun startsWithAnOwnPicture() {
        val s = fresh()
        val pic = java.io.File(Pictures.dir.apply { mkdirs() }, "old.jpg").apply { writeBytes(ByteArray(300) { it.toByte() }) }.path
        s.saveCard(s.cards.first().copy(skin = pic))
        s.updatePrefs { it.copy(ownSkins = emptyList()) }
        s.flush()
        val again = AppState()
        again.shelve()
        assertEquals(listOf(pic), again.prefs.ownSkins)
        again.editCard(again.cards.first().id, "", 0, null)
        assertTrue(java.io.File(pic).exists())
    }

    @Test fun demoHidesAndGivesBack() {
        val s = fresh()
        s.setNote(s.db.txs.first().id, "справжнє"); s.flush()
        val was = Store.loadDb()
        Store.mark(true); Store.begin()
        try {
            assertTrue(Store.demo)
            val d = AppState()
            assertTrue(d.db.txs.isEmpty() && d.db.accounts.isEmpty() && d.intro)
            Lock.load(); assertFalse(Lock.closed)
            d.loadDemo(); d.setNote(d.db.txs.first().id, "з демо"); d.flush()
            Store.mark(false); d.flush()
        } finally { Store.mark(false); Store.begin() }
        assertFalse(Store.demo); assertFalse(java.io.File(Store.root, "demo").exists())
        assertEquals(was, Store.loadDb())
        assertEquals("справжнє", AppState().db.let { db -> db.txs.first { it.note == "справжнє" }.note })
    }

    @Test fun lockOpensOnlyWithItsCode() {
        Lock.set(ua.monosync.core.Pass.make("0427", true)); assertFalse(Lock.closed)
        Lock.load(); assertTrue(Lock.closed)
        repeat(5) { assertFalse(Lock.matches("1111")) }
        assertTrue(Lock.waitMs() in 1..30_000)
        assertFalse(Lock.matches("0427"))
        Store.save(PassFile(Lock.pass, 5, 0)); Lock.load()
        assertTrue(Lock.matches("0427")); assertEquals(0, Lock.waitMs())
        Lock.set(null); Lock.close(); assertFalse(Lock.closed)
        Lock.load(); assertFalse(Lock.closed)
    }

    @Test fun leanIsTheSameAtAnyRate() {
        fun after(hz: Int, sec: Float): Float {
            val l = ua.monosync.common.Lean(); l.next(0f, 5f, 1f / hz)
            var x = 0f
            repeat((hz * sec).toInt()) { x = l.next(-2f, 5f, 1f / hz).x }
            return x
        }
        for (sec in listOf(0.2f, 1f, 3f)) for (hz in listOf(25, 100, 200, 400)) assertEquals(after(50, sec), after(hz, sec), 0.03f)
        assertTrue(after(200, 1f) > 0.4f)
    }

    @Test fun jarsViewIsRemembered() {
        val s = fresh(); assertFalse(s.prefs.jarGlass)
        s.updatePrefs { it.copy(jarGlass = true) }; s.flush()
        assertTrue(AppState().prefs.jarGlass)
    }

    @Test fun copiesAreAskedAbout() {
        val s = fresh(); val t = s.db.txs.first { it.amount < 0 }
        assertTrue(s.doubles.isEmpty())
        s.updateDb { d -> d.copy(txs = d.txs + t.copy(id = "own:1", time = t.time + 60_000) + t.copy(id = "own:2", time = t.time + 90_000)) }
        assertEquals(setOf("own:1", "own:2"), s.doubles.keys)
        s.answerDouble("own:1", true); s.answerDouble("own:2", false); s.flush()
        assertTrue(s.doubles.isEmpty())
        assertEquals(listOf("own:2"), AppState().db.txs.map { it.id }.filter { it.startsWith("own:") })
    }

    @Test fun linuxTheme() {
        assertEquals(true, portalDark("(<<uint32 1>>,)")); assertEquals(false, portalDark("(<<uint32 2>>,)")); assertNull(portalDark("(<<uint32 0>>,)")); assertNull(portalDark("Error"))
        assertEquals(true, kdeDark("[Colors:Window]\nBackgroundNormal=32,35,38")); assertEquals(false, kdeDark("[Colors:Window]\nBackgroundNormal=239,240,241")); assertNull(kdeDark(""))
    }

    @Test fun notesAndCategories() {
        val s = fresh()
        val t = s.db.txs.first { it.amount < 0 }
        s.setNote(t.id, "обід"); s.setCategory(t.id, "Кафе")
        assertEquals("Кафе", s.category(s.db.txs.first { it.id == t.id }))
        assertEquals(1, s.txs(query = "обід").size)
    }

    @Test fun systemColours() {
        fun hex(c: androidx.compose.ui.graphics.Color?) = c?.let(ua.monosync.common.Accent::hex)
        assertEquals("#0078D7", hex(windowsAccent("    AccentColor    REG_DWORD    0xffd77800")))
        assertEquals("#3584E4", hex(portalAccent("(<<(0.207843, 0.517647, 0.894118)>>,)")))
        assertEquals(null, hex(portalAccent("(<<(-1.0, -1.0, -1.0)>>,)")))
        assertEquals("#3DAEE9", hex(kdeAccent("[Colors:Selection]\nBackgroundNormal=61,174,233\n[General]\nName=x")))
    }

    @Test fun brandsAreKnownByName() {
        fun b(n: String) = ua.monosync.common.brandOf(n)?.id
        assertEquals("claude", b("CLAUDE.AI SUBSCRIPTION")); assertEquals("netflix", b("Netflix.com")); assertEquals("youtube", b("GOOGLE *YouTube Premium"))
        assertEquals("oracle", b("Oracle")); assertEquals(null, b("Фен Philips SenseIQ")); assertEquals(null, b("Metal shop"))
    }

    @Test fun subIconIsKept() {
        val s = fresh()
        val r = subRows(s.db).first()
        s.setSubIcon(r, "#112233|letter")
        assertEquals("#112233|letter", snapshotOf(s.db, s.prefs).subIcons[r.found.key])
        s.setSubIcon(r, null)
        assertTrue(s.db.subIcons.isEmpty())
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
        s.editCard("b", "Щоденна", 5, "anim:aurora")
        s.toggleHidden("a")
        s.moveCardTo("b", 0)
        s.mergeClient(c.copy(accounts = c.accounts.map { it.copy(balance = it.balance + 1) }))
        assertEquals(listOf("b", "a"), s.cards.map { it.id })
        s.account("b")!!.let { assertEquals("Щоденна", it.name); assertEquals(5, it.color); assertEquals(701, it.balance) }
        assertTrue(s.account("a")!!.hidden)
        assertEquals("Відпустка", s.jars.single().name)
    }

    @Test fun lean() {
        val l = ua.monosync.common.Lean()
        repeat(50) { l.next(0f, 6f) }
        assertEquals(androidx.compose.ui.geometry.Offset.Zero, l.next(0f, 6f))
        var o = l.next(-3f, 6f)
        repeat(20) { o = l.next(-3f, 6f) }
        assertTrue(o.x > 0.6f && o.x <= 1f && kotlin.math.abs(o.y) < 0.01f)
        repeat(1500) { o = l.next(-3f, 6f) }
        assertTrue(o.x < 0.05f)
        repeat(30) { o = l.next(50f, -50f) }
        assertTrue(o.x >= -1f && o.y >= -1f)
    }

    @Test fun dragTarget() {
        val h = listOf(100f, 100f, 60f)
        fun at(from: Int, dy: Float) = ua.monosync.common.dropIndex(h, 10f, from, dy)
        assertEquals(0, at(0, 40f)); assertEquals(1, at(0, 60f)); assertEquals(2, at(0, 145f)); assertEquals(2, at(0, 900f))
        assertEquals(2, at(2, -49f)); assertEquals(1, at(2, -60f)); assertEquals(0, at(2, -900f)); assertEquals(0, at(0, -50f))
    }

    @Test fun statementRange() {
        val now = 2_000_000_000L
        assertEquals(now - 31 * 86400, syncFrom(0, now))
        assertEquals(now - 91 * 86400, syncFrom((now - 90 * 86400) * 1000, now))
        assertEquals(now - 183 * 86400, syncFrom((now - 3600) * 1000, now, 183))
        assertEquals(now - 7 * 86400, syncFrom(0, now, 7))
        assertEquals(now - 91 * 86400, syncFrom((now - 90 * 86400) * 1000, now, 7))
        assertEquals(now - 3600 - 86400, syncFrom((now - 3600) * 1000, now))
    }

    @Test fun patterns() {
        I18n.apply("en")
        assertTrue(tr("Ліміт Monobank: ще 12 с").contains("12"))
        assertEquals(false, tr("Виписка Чорна (1/3)").any { it in '\u0400'..'\u04FF' })
        I18n.apply("uk")
    }

    private fun row(time: Long, amount: Long, name: String, card: String? = "1234", balance: Long? = null) =
        ua.monosync.core.StatementRow(time = time, amountMinor = amount, description = name, card = card, currency = ua.monosync.core.Currency.UAH, balanceMinor = balance)

    @Test fun statementImport() {
        val s = AppState().apply { resetData() }
        val rows = listOf(row(3000, -500, "Кава", balance = 9500), row(2000, -100, "Метро", balance = 10000), row(2000, -100, "Метро", balance = 10100))
        s.importRows("privat", "ПриватБанк", rows).let { assertEquals(3, it.added) }
        s.importRows("privat", "ПриватБанк", rows).let { assertEquals(0, it.added); assertEquals(3, it.skipped) }
        val a = s.cards.single()
        assertEquals(9500, a.balance); assertEquals("ПриватБанк •1234", a.name)
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("a", type = "black"))))
        assertEquals(2, s.cards.size)
        s.removeTx(s.db.txs.first().id)
        assertEquals(0, s.importRows("privat", "ПриватБанк", rows).added)
        s.removeBank("privat")
        assertEquals(listOf("a"), s.cards.map { it.id }); assertTrue(s.db.txs.isEmpty())
    }

    @Test fun currenciesAndTransfers() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("uah", type = "black"), MonoAccount("eur", currencyCode = 978, type = "black"))))
        val now = System.currentTimeMillis() / 1000
        s.mergeItems(s.account("uah")!!, listOf(MonoItem("1", now, "Переказ на картку", 4829, -100000, 978, -2000), MonoItem("2", now - 50, "Сільпо", 5411, -2000, 980, -2000)))
        assertEquals(980, s.db.txs.first { it.id == "1" }.currency)
        assertEquals(2, s.db.txs.count { it.isOut })
        s.mergeItems(s.account("eur")!!, listOf(MonoItem("3", now + 1, "З Чорної картки", 4829, 2000, 980, 100000)))
        assertTrue(s.db.txs.filter { it.id != "2" }.all { it.isTransfer })
        assertEquals(2000, s.spentIn(java.time.YearMonth.now()))
        val old = Db(listOf(Account("uah", "Ч")), listOf(Tx("1", "uah", 1, "x", amount = -100000, currency = 978)))
        fixCurrencies(old).txs.single().let { assertEquals(980, it.currency); assertEquals(978, it.opCurrency) }
    }

    @Test fun transferGoesFromTheNamedCard() {
        val now = System.currentTimeMillis() / 1000
        val friend = MonoItem("f", now - 300, "Bro", 4829, -10_000)
        val got = MonoItem("g", now, "З Чорної картки", 4829, 206, 980, 10_000)
        val sent = MonoItem("s", now - 1, "Переказ на картку", 4829, -10_000, 978, -206)
        fun fresh() = AppState().apply {
            resetData()
            mergeClient(MonoClient(accounts = listOf(MonoAccount("dia", type = "madeInUkraine"), MonoAccount("eur", currencyCode = 978, type = "black"), MonoAccount("uah", type = "black"))))
        }
        fun check(s: AppState) {
            val by = s.db.txs.associateBy { it.id }
            assertEquals("uah", by["g"]!!.transferId); assertEquals("eur", by["s"]!!.transferId)
            assertTrue(by["f"]!!.isOut); assertNull(by["f"]!!.transferId)
        }
        val s = fresh()
        s.mergeItems(s.account("dia")!!, listOf(friend)); s.mergeItems(s.account("eur")!!, listOf(got)); s.mergeItems(s.account("uah")!!, listOf(sent))
        check(s)
        // What an earlier version paired wrongly is put right by the next sync.
        val old = fresh()
        old.updateDb { d -> d.copy(txs = listOf(
            Tx("g", "eur", now * 1000, "З Чорної картки", 4829, 206, 978, kind = "transfer", transferId = "dia", opAmount = 10_000, opCurrency = 980),
            Tx("s", "uah", now * 1000 - 1000, "Переказ на картку", 4829, -10_000, kind = "expense", category = "Перекази", opAmount = -206, opCurrency = 978),
            Tx("f", "dia", now * 1000 - 300_000, "Bro", 4829, -10_000, kind = "transfer", transferId = "eur"),
        )) }
        repeat(2) { old.mergeItems(old.account("dia")!!, emptyList()); check(old) }
    }

    @Test fun aFeeDoesNotSplitTheTransfer() {
        val now = System.currentTimeMillis() / 1000
        val s = AppState().apply { resetData(); mergeClient(MonoClient(accounts = listOf(MonoAccount("uah", type = "black"), MonoAccount("w", type = "white")))) }
        s.mergeItems(s.account("uah")!!, listOf(MonoItem("o", now, "На Білу картку", 4829, -10_600, 980, -10_000), MonoItem("shop", now + 5, "Сільпо", 5411, -10_000)))
        s.mergeItems(s.account("w")!!, listOf(MonoItem("i", now + 1, "З Чорної картки", 4829, 10_000, 980, 10_000)))
        assertEquals(setOf("o", "i"), s.db.txs.filter { it.isTransfer }.mapTo(HashSet()) { it.id })
    }

    @Test fun takingApartOneSideFreesTheOther() {
        val s = AppState().apply { resetData() }
        s.updateDb { d -> d.copy(txs = listOf(
            Tx("in", "b", 2_000, "Bro", 4829, 500, kind = "transfer", transferId = "a"), Tx("out", "a", 1_000, "Bro", 4829, -500, kind = "transfer", transferId = "b"),
        )) }
        s.saveTx(s.db.txs.first { it.id == "out" }.copy(kind = "expense", transferId = null, edited = true))
        val by = s.db.txs.associateBy { it.id }
        assertTrue(by["in"]!!.isIn); assertNull(by["in"]!!.transferId); assertTrue(by["out"]!!.isOut)
    }

    @Test fun editedTransferFindsItsOtherSide() {
        val s = AppState().apply { resetData() }
        fun at(id: String) = s.db.txs.first { it.id == id }
        s.updateDb { d -> d.copy(txs = listOf(
            Tx("in", "b", 2_000, "Bro", 4829, 500, kind = "transfer", transferId = "a"), Tx("out", "a", 1_000, "Bro", 4829, -500, kind = "transfer", transferId = "b"),
        )) }
        s.saveTx(at("out").copy(kind = "expense", transferId = null, edited = true))
        s.saveTx(at("out").copy(kind = "transfer", transferId = "b"))
        assertTrue(at("in").isTransfer); assertEquals("a", at("in").transferId)
        s.saveTx(at("out").copy(transferId = "c"))
        assertTrue(at("in").isIn); assertNull(at("in").transferId); assertEquals(2, s.db.txs.size)
    }

    @Test fun fileImportedOnThePhoneIsKnown() {
        val s = AppState().apply { resetData() }
        val row = ua.monosync.core.StatementRow(1_700_000_000_000, -10_000, ua.monosync.core.Currency.UAH, "АТБ")
        val id = ua.monosync.core.ImportIds("privat").next(row).phone
        s.updateDb { it.copy(txs = listOf(Tx(id, "bank:privat:main:UAH", row.time, "АТБ", amount = -10_000))) }
        assertEquals(0, s.importRows("privat", "ПриватБанк", listOf(row)).added)
    }

    @Test fun editsSurviveSync() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("a", type = "black"))))
        val items = listOf(MonoItem("1", 1000, "Кава", 5814, -500), MonoItem("2", 1001, "Чай", 5814, -300))
        s.mergeItems(s.account("a")!!, items)
        s.saveTx(s.db.txs.first { it.id == "1" }.copy(description = "Кава з Олею", amount = -700, edited = true))
        s.removeTx("2")
        s.mergeItems(s.account("a")!!, items)
        s.db.txs.single().let { assertEquals("Кава з Олею", it.description); assertEquals(-700, it.amount) }
    }

    @Test fun budgetsPerCurrency() {
        val eur = ua.monosync.core.Currency.EUR
        val s = AppState().apply { loadDemo() }
        s.setBudget("Кафе", 100000); s.setBudget("Кафе", 5000, eur)
        assertEquals(100000L, s.budgets(ua.monosync.core.Currency.UAH)["Кафе"])
        assertEquals(5000L, s.budgets(eur)["Кафе"])
        s.setBudget("Кафе", null, eur)
        assertTrue(s.budgets(eur).isEmpty())
        assertEquals(100000L, s.budgets(ua.monosync.core.Currency.UAH)["Кафе"])
    }

    @Test fun drillAndStats() {
        val s = fresh()
        val ym = java.time.YearMonth.now().minusMonths(1)
        val st = statsOf(s, ym, ua.monosync.core.Currency.UAH)
        assertEquals(s.spentIn(ym), st.spent); assertEquals(st.spent, st.days.sum()); assertEquals(st.spent, st.cats.sumOf { it.spent })
        val c = st.cats.first()
        s.drill(OpsFilter.month(ym, "out", c.name, 980))
        assertEquals(c.count, s.shown().size); assertEquals(c.spent, s.shown().sumOf { -it.amount })
        val t = s.shown().first()
        s.toggleSub(t)
        assertTrue(subscriptions(s.db).any { it.name == t.description })
        assertEquals("Нова", s.addCategory(" Нова ")); assertTrue("Нова" in s.categories)
    }

    /** Every confirmed change is saved, and undoing brings everything back. */
    @Test fun chatCommands() = kotlinx.coroutines.runBlocking {
        val s = fresh(); val h = PcHost(s)
        val a = s.homeCards.first(); val other = s.cards.first { it.id != a.id }
        val t = s.db.txs.first { it.isOut && it.accountId == a.id }
        fun step(v: Step.Verb) = Step(v, op = t.id, account = a.id)
        val sub = subRows(s.db).first { !it.hidden }.shown
        val all = listOf(
            step(Step.Verb.ADD).copy(amount = 100_00, name = "Кава", at = 5, category = "Продукти"),
            step(Step.Verb.ADD).copy(kind = "transfer", amount = 5_00, name = "Переказ", at = 5, to = s.jars.first().id),
            step(Step.Verb.EDIT).copy(amount = 777, name = "Інше"),
            step(Step.Verb.DELETE), Step(Step.Verb.BUDGET, amount = 900, category = "Продукти"), Step(Step.Verb.CASH, amount = 50_00),
            Step(Step.Verb.ACCOUNT, account = other.id, name = "Моя", main = true), Step(Step.Verb.CATEGORY, name = "Космос"),
            step(Step.Verb.SUB), Step(Step.Verb.UNSUB, name = sub.name, currency = sub.currencyIso), Step(Step.Verb.SETTING, key = "snow", value = "off"),
        )
        for (p in all) {
            val db = s.db; val prefs = s.prefs
            val undo = h.apply(p)
            assertTrue(s.db != db || s.prefs != prefs, p.verb.name)
            when (p.verb) {
                Step.Verb.EDIT -> s.db.txs.first { it.id == t.id }.let { assertEquals(-777L to "Інше", it.amount to it.description) }
                Step.Verb.ACCOUNT -> { assertEquals(other.id, s.homeCards.first().id); assertEquals("Моя", s.homeCards.first().name) }
                Step.Verb.CASH -> assertEquals(50_00L, s.cards.first { it.isCash }.balance)
                Step.Verb.UNSUB -> assertTrue(subscriptions(s.db).none { it.name == sub.name })
                else -> Unit
            }
            undo()
            assertEquals(db.txs.sortedBy { it.id }, s.db.txs.sortedBy { it.id }, p.verb.name)
            assertEquals(db.accounts.map { Triple(it.id, it.name, it.balance) }, s.db.accounts.sortedBy { x -> db.accounts.indexOfFirst { it.id == x.id } }.map { Triple(it.id, it.name, it.balance) }, p.verb.name)
            assertEquals(db.subs to db.subInfo, s.db.subs to s.db.subInfo, p.verb.name)
            assertEquals(s.cards.map { it.id }.filter { !it.startsWith("cash") }.first(), db.accounts.filter { !it.isJar }.minByOrNull { it.order }!!.id, p.verb.name)
            assertEquals(prefs, s.prefs, p.verb.name)
        }
        assertTrue(runCatching { h.apply(step(Step.Verb.DELETE).copy(op = "none")) }.isFailure)
        assertEquals(44 + 4, Recorder.wav(ByteArray(4)).size)
    }

    @Test fun chatConfirm() = kotlinx.coroutines.runBlocking {
        val s = fresh(); val n = s.db.txs.size
        suspend fun until(f: () -> Boolean) = kotlinx.coroutines.withTimeout(5000) { while (!f()) kotlinx.coroutines.delay(10) }
        val step = Step(Step.Verb.ADD, amount = 1_00, name = "Кава", account = s.homeCards.first().id, at = System.currentTimeMillis())
        s.desk.lines = listOf(ChatLine(true, "додай"), ChatLine(false, "Перевір", plan = Plan(listOf(step))))
        s.desk.ask("так"); until { s.desk.canUndo(1) }
        assertEquals(n + 1, s.db.txs.size)
        s.desk.confirm(1); kotlinx.coroutines.delay(100); assertEquals(n + 1, s.db.txs.size)
        until { s.desk.chats.isNotEmpty() }
        s.desk.back(1); until { s.db.txs.size == n }
        assertEquals(Plan.State.UNDONE, s.desk.lines[1].plan!!.state)
        s.desk.lines = s.desk.lines + ChatLine(false, "Ще", plan = Plan(listOf(step.copy(account = "gone"))))
        kotlinx.coroutines.delay(100); s.desk.confirm(2); until { s.desk.lines.last().error }
        assertEquals(Plan.State.WAIT, s.desk.lines[2].plan!!.state)
        s.desk.lines = s.desk.lines.dropLast(1); kotlinx.coroutines.delay(100)
        s.desk.ask("ні"); assertEquals(2, s.desk.fixing); assertEquals(n, s.db.txs.size)
        val c = s.desk.chats.first(); s.desk.fresh(); assertTrue(s.desk.lines.isEmpty())
        s.desk.open(c); assertEquals(3, s.desk.lines.size)
        kotlinx.coroutines.delay(300)
        assertEquals("додай", Store.loadChats().single().title)
        s.resetData(); kotlinx.coroutines.delay(300); assertTrue(Store.loadChats().isEmpty())
    }

    @Test fun newestRelease() {
        fun rel(tag: String, vararg n: String) = """{"tag_name":"$tag","assets":[${n.joinToString { """{"name":"$it","browser_download_url":"u/$it","digest":"sha256:ab"}""" }}]}"""
        val body = "[" + listOf(rel("v1.0.90", "a.apk"), rel("desktop-v1.0.9", "MonoSync-1.0.9.msi"), rel("desktop-v1.0.12", "monosync_1.0.12_amd64.deb", "MonoSync-1.0.12.msi")).joinToString() + "]"
        Updater.pick(body, Setup.MSI)!!.let { assertEquals(12, it.code); assertEquals("ab", it.sha256); assertEquals("MonoSync-1.0.12.msi", it.file) }
        assertEquals(null, Updater.pick(body, Setup.PACMAN))
        assertEquals(null, Updater.pick(body, null))
    }

    @Test fun cash() {
        val s = AppState().apply { resetData() }
        val card = MonoAccount("c1", 100_000)
        s.mergeClient(MonoClient(accounts = listOf(card)))
        val box = s.setCash(ua.monosync.core.Currency.UAH, 50_000)
        assertEquals(50_000, s.account(box)!!.balance)
        val now = System.currentTimeMillis() / 1000 + 5
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("w1", now, "Банкомат", 6011, -20_000), MonoItem("w0", now - 90_000, "Банкомат", 6011, -9_900)))
        assertEquals(70_000, s.account(box)!!.balance)
        assertTrue(s.db.txs.first { it.id == "w1" }.isTransfer && s.db.txs.first { it.id == "w0" }.isOut)
        s.saveTx(Tx("own:1", box, now * 1000, "Ринок", amount = -5_000, kind = "expense", edited = true))
        s.setCash(ua.monosync.core.Currency.UAH, 60_000)
        assertEquals(60_000, s.account(box)!!.balance)
        s.removeTx("own:1")
        assertEquals(65_000, s.account(box)!!.balance)
        s.mergeClient(MonoClient(accounts = listOf(card)))
        assertEquals(65_000, s.account(box)!!.balance)
    }

    @Test fun slipFixesTopUp() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        val uah = s.setCash(ua.monosync.core.Currency.UAH, 500_000)
        val now = System.currentTimeMillis() + 5_000
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("m1", now / 1000, "MoneyGram", 6010, 200_000)))
        s.fromCash(s.cashQuestion()!!, s.account(uah)!!, 200_000, 0)
        fun op() = s.db.txs.first { it.id == "m1" }
        assertTrue(s.isCashIn(op()))
        val slip = ua.monosync.core.CashSlip(200_000, 4_000, 204_000, ua.monosync.core.Currency.UAH, null, null, null)
        val c = slip.check(s.slipOp(op()))
        assertEquals(ua.monosync.core.SlipCheck(fee = 4_000), c)
        s.applySlip("m1", c)
        assertEquals(296_000, s.account(uah)!!.balance)
        assertTrue(slip.check(s.slipOp(op())).fine)
        s.applySlip("m1", ua.monosync.core.SlipCheck(fee = 5_000, time = now - 600_000))
        assertEquals(-5_000, s.db.txs.single { it.accountId == uah && it.isOut }.amount)
        assertEquals(5_000, s.slipOp(op()).fee)
    }

    @Test fun cashTopUp() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        val uah = s.setCash(ua.monosync.core.Currency.UAH, 500_000)
        val usd = s.setCash(ua.monosync.core.Currency.USD, 50_000)
        val now = System.currentTimeMillis() / 1000 + 5
        fun came(id: String, title: String, at: Long) = s.mergeItems(s.account("c1")!!, listOf(MonoItem(id, at, title, 6010, 200_000)))
        came("old", "MoneyGram", now - 90_000)
        assertEquals(null, s.cashQuestion())
        came("m1", "MoneyGram", now)
        assertEquals(setOf(uah, usd), s.cashBoxes(s.cashQuestion()!!).map { it.id }.toSet())
        s.fromCash(s.cashQuestion()!!, s.account(uah)!!, 204_000, 4_000)
        assertEquals(296_000, s.account(uah)!!.balance)
        val moved = s.db.txs.first { it.id == "m1" }
        assertTrue(moved.isTransfer && moved.transferId == uah)
        assertEquals(-4_000, s.db.txs.single { it.accountId == uah && it.isOut }.amount)
        assertEquals(null, s.cashQuestion())
        came("m2", "MoneyGram", now + 10)
        s.fromCash(s.cashQuestion()!!, s.account(usd)!!, 5_000, 100)
        assertEquals(45_000, s.account(usd)!!.balance)
        came("m3", "MoneyGram", now + 20)
        s.notCash(s.cashQuestion()!!)
        assertEquals(null, s.cashQuestion())
        assertEquals("income", s.db.txs.first { it.id == "m3" }.kindNow)
        came("m4", "MoneyGram", now + 30)
        s.cashLater(s.cashQuestion()!!)
        assertEquals(null, s.cashQuestion())
    }

    @Test fun jarMoves() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000, currencyCode = 978))))
        val now = System.currentTimeMillis() / 1000
        val item = MonoItem("j1", now, "Часткове зняття банки «€»", 4829, 400)
        s.mergeItems(s.account("c1")!!, listOf(item))
        assertNull(s.db.txs.single().transferId)
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000, currencyCode = 978)), jars = listOf(MonoJar("jar1", "€", 978, 500))))
        val t = s.db.txs.single()
        assertEquals("transfer", t.kind); assertEquals("jar1", t.transferId); assertEquals(-400L, s.otherSide(t))
        s.saveTx(t.copy(kind = "income", transferId = null, edited = true))
        s.mergeItems(s.account("c1")!!, listOf(item))
        assertEquals("income", s.db.txs.single().kind)
    }

    @Test fun receiptTwin() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("p1", System.currentTimeMillis() / 1000 - 3600, "АТБ", 5411, -15_050)))
        val r = ua.monosync.core.Receipt(listOf(ua.monosync.core.ReceiptItem("Сир", 15_050, null)), 15_050, ua.monosync.core.Currency.UAH)
        assertEquals("p1", s.twin(r)?.id)
        s.setReceipt("p1", r)
        assertNull(s.twin(r))
    }

    @Test fun loans() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        val now = System.currentTimeMillis() / 1000
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("p1", now - 40 * 86_400, "Покупка частинами Comfy", 5732, -50_000), MonoItem("p2", now - 10 * 86_400, "Покупка частинами Comfy", 5732, -50_000)))
        s.newLoan("Покупка частинами Comfy", 50_000, 980, java.time.LocalDate.now().minusDays(40).toEpochDay())
        s.saveLoan(s.editingLoan!!.copy(sum = 500_000, count = 10))
        assertEquals(2, loanStates(s.db).single().paidCount)
        s.payLoan(loanStates(s.db).single())
        assertEquals(350_000, loanStates(s.db).single().left)
        assertEquals(s.db.loans, snapshotOf(s.db, s.prefs).loans)
        s.saveLoan(s.db.loans.values.single().copy(gone = true))
        assertTrue(loanStates(s.db).isEmpty())
    }

    private class Disk : CloudDisk {
        val all = LinkedHashMap<String, Pair<DriveFile, ByteArray>>()
        private var n = 0
        override fun files() = all.values.map { it.first }
        override fun read(id: String) = all.getValue(id).second
        override fun create(name: String, bytes: ByteArray) = DriveFile("f${n++}", name, "t${n++}").also { all[it.id] = it to bytes }
        override fun update(id: String, bytes: ByteArray) = all.getValue(id).first.copy(tag = "t${n++}").also { all[id] = it to bytes }
    }

    @Test fun driveBetweenTwoPcs() = kotlinx.coroutines.runBlocking {
        val disk = Disk()
        val key = DriveKey("id", "secret", "refresh", "me", 1)
        fun AppState.bank() {
            mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000)), jars = listOf(MonoJar("j1", "Відпустка", balance = 5_000, currencyCode = 980))))
            mergeItems(account("c1")!!, listOf(MonoItem("x1", 1_700_000_000, "Сільпо", 5411, -4_000)))
        }
        val s = AppState().apply { resetData(); bank() }
        s.cloudDisk = { disk }
        s.drive.accept(key)
        assertTrue(s.drive.run(true))
        val t = s.db.txs.first { it.isOut }
        s.setNote(t.id, "з хмари")
        s.setJarColor(s.jars.first().id, androidx.compose.ui.graphics.Color(0xFFFF7A00))
        assertTrue(s.drive.run(true))
        s.resetData(); s.bank()
        s.cloudDisk = { disk }
        s.drive.accept(key.copy(at = 2))
        assertTrue(s.drive.run(true))
        assertEquals("з хмари", s.db.txs.first { it.id == t.id }.note)
        assertEquals("tint:#FF7A00", s.jars.first().skin)
    }

    @Test fun phoneLink() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        val now = System.currentTimeMillis() / 1000
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("w1", now, "АТБ", 5411, -20_000)))
        s.setCash(ua.monosync.core.Currency.UAH, 5_000)
        val phone = Snapshot("ph", listOf(SAccount("notif:чорн", "Моя чорна", 980, "чорн", balance = 90_000, at = Long.MAX_VALUE / 2), SAccount("notif:біл", "Біла", 980, "біл")),
            listOf(STx("1", null, "notif:чорн", now * 1000 + 3000, -20_000, 980, EXPENSE, "ATB", category = "Їжа"), STx("2", null, "notif:біл", now * 1000, -700, 980, EXPENSE, "Кава", comment = "з собою")),
            categories = setOf("Їжа"), budgets = mapOf("Їжа" to 100L))
        fun pull(rev: String = "") = s.answer(SyncRequest("pull", rev))
        val pc = pull().snapshot!!
        assertEquals(SyncReply.SAME, pull(pc.rev()).status)
        val m = Merge(null, phone, pc)
        assertEquals(SyncReply.CONFLICT, s.answer(SyncRequest("push", "old", m.toPc)).status)
        val after = s.answer(SyncRequest("push", pc.rev(), m.toPc)).snapshot!!
        assertEquals(after.rev(), pull().snapshot!!.rev())
        assertEquals("Їжа", s.db.txs.first { it.id == "w1" }.category)
        assertEquals("Моя чорна", s.account("c1")!!.name)
        assertEquals(90_000, s.account("c1")!!.balance)
        assertEquals("з собою", s.db.txs.first { it.amount == -700L }.note)
        assertTrue("Їжа" in s.prefs.categories && s.prefs.budgets["Їжа"] == 100L)
        assertEquals(2, m.toPhone.txs.count { it.id.startsWith(NEW) || it.id == "1" })
        // The white card from the phone becomes the one from the API, the purchase meets its statement.
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000), MonoAccount("c2", 7, type = "white"))))
        assertEquals("c2", s.db.txs.first { it.amount == -700L }.accountId)
        s.mergeItems(s.account("c2")!!, listOf(MonoItem("w2", now + 60, "Coffee", 5814, -700)))
        assertEquals(listOf("w2"), s.db.txs.filter { it.amount == -700L }.map { it.id })
        assertEquals("з собою", s.db.txs.first { it.id == "w2" }.note)
    }

    @Test fun mouseBackAndForward() {
        val st = AppState()
        fun go(f: () -> Unit) { f(); st.track(st.spot) }
        go { st.open(Screen.HOME) }
        go { st.open(Screen.ANALYTICS) }
        go { st.analyticsTab = 2 }
        go { st.drill(OpsFilter("out", "Продукти")) }
        go { st.ops = st.ops.copy(query = "сіль") }
        st.askPeriod = true
        st.goBack()
        assertEquals(false to Screen.OPS, st.askPeriod to st.screen)
        st.goBack()
        assertEquals(Screen.ANALYTICS to 2, st.screen to st.analyticsTab)
        st.goBack(); assertEquals(0, st.analyticsTab)
        st.goBack(); assertEquals(Screen.HOME, st.screen)
        st.goBack(); assertEquals(Screen.HOME, st.screen)
        repeat(3) { st.goForward(); st.track(st.spot) }
        assertEquals(Screen.OPS, st.screen)
        assertEquals("сіль" to "Продукти", st.ops.query to st.ops.category)
        st.goBack(); go { st.open(Screen.CARDS) }
        st.goForward(); assertEquals(Screen.CARDS, st.screen)
        assertEquals(listOf(-1, 1, 0), listOf(4, 5, 6).map { sideStep(it, false) })
        assertEquals(listOf(0, 0, -1, 1), listOf(4, 5, 6, 7).map { sideStep(it, true) })
    }

    @Test fun editsOneSubscriptionOfAMerchant() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        val day = 24 * 3600L
        val now = System.currentTimeMillis() / 1000
        s.mergeItems(s.account("c1")!!, (0..3).flatMap { i -> listOf(MonoItem("a$i", now - (5 + 30 * i) * day, "Bro", 5411, -50_000), MonoItem("b$i", now - (15 + 30 * i) * day, "Bro", 5411, -5_000)) })
        fun row(v: Long) = subRows(s.db).first { it.found.amountMinor == v }
        assertEquals(2, subRows(s.db).size)
        s.saveSub(row(50_000), "Спортзал", 60_000, ua.monosync.core.Period.YEARLY)
        s.saveSub(row(5_000), name = "Хмара")
        assertEquals(setOf("Спортзал" to 60_000L, "Хмара" to 5_000L), subscriptions(s.db).map { it.name to it.amountMinor }.toSet())
        assertEquals(ua.monosync.core.Period.YEARLY, row(50_000).shown.period)
        s.saveSub(row(5_000), "Хмара 2")
        assertEquals(2, s.db.subInfo.size)
        s.hideSub(row(50_000))
        assertEquals(listOf("Хмара 2"), subscriptions(s.db).map { it.name })
        s.saveSub(row(50_000))
        assertEquals(2, subscriptions(s.db).size)
        assertEquals("Спортзал", row(50_000).shown.name)
    }

    @Test fun monthNumbersFollowTheFilters() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000), MonoAccount("c2", 5_000))))
        val now = System.currentTimeMillis() / 1000
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("a", now, "Shop", 5411, -7_000), MonoItem("b", now, "Bus", 4111, -1_000), MonoItem("c", now, "Pay", 0, 50_000)))
        s.mergeItems(s.account("c2")!!, listOf(MonoItem("d", now, "Shop", 5411, -500)))
        val day = java.time.LocalDate.now().dayOfMonth - 1
        assertEquals(8_500L to 50_000L, monthSums(s).let { it.spent to it.income })
        assertEquals(8_500L, monthSums(s).days[day])
        s.accountFilter = "c1"
        assertEquals(8_000L, monthSums(s).spent)
        s.ops = OpsFilter(category = "Продукти")
        assertEquals(7_000L, monthSums(s).spent)
        assertEquals(listOf("Продукти" to 7_000L, "Транспорт" to 1_000L), monthSums(s).categories)
        val before = java.time.YearMonth.now().minusMonths(1)
        s.ops = OpsFilter(from = before.atDay(1), to = before.atEndOfMonth())
        assertEquals(before to 0L, monthSums(s).let { it.ym to it.spent })
    }

    @Test fun severalCategories() {
        val s = AppState().apply { resetData() }
        s.mergeClient(MonoClient(accounts = listOf(MonoAccount("c1", 100_000))))
        val now = System.currentTimeMillis() / 1000
        s.mergeItems(s.account("c1")!!, listOf(MonoItem("a", now, "VapeCity", 5993, -7_000), MonoItem("b", now - 90, "VapeCity", 5993, -1_000), MonoItem("c", now - 99, "Vape Room", 5993, -900)))
        s.addCategory("Вейпи")
        s.updateDb { it.copy(sorting = mapOf("c|вейпи" to "vape*")) }
        fun tx(id: String) = s.db.txs.first { it.id == id }
        assertEquals("Вейпи", s.suggest(tx("a")))
        assertEquals(2, s.questions().size)
        s.accept(tx("a"), "Вейпи")
        assertEquals("Вейпи", s.category(tx("b")))
        s.refuse(tx("c"), "Вейпи")
        assertEquals(0, s.questions().size)
        s.setCategory("a", "Вейпи", listOf("Готівка"))
        assertEquals(listOf("Готівка"), tx("a").tags)
        val id = Pictures.box.keep(byteArrayOf(1, 2, 3))!!
        s.setPhoto("a", id)
        assertEquals(id, tx("a").photo)
        assertTrue(java.io.File(Pictures.box.path(id)!!).isFile)
        val two = ua.monosync.core.sync.Photos.join(listOf(id, Pictures.box.keep(byteArrayOf(4, 5))!!))!!
        s.setPhoto("a", two)
        assertEquals(2, ua.monosync.core.sync.Photos.ids(tx("a").photo).size)
    }

    @Test fun iconsFollowTheName() {
        val all = ua.monosync.common.CatIcons.all
        assertEquals(all.size, all.map { it.id }.toSet().size)
        listOf("Сигарети" to "smoking", "Вейпи" to "vape", "Пиво з друзями" to "beer", "Кава" to "cafe", "Кіт" to "pets", "Подарунки мамі" to "gifts", "Донати ЗСУ" to "donate", "Барбер" to "haircut", "Бар" to "cocktail", "Діти" to "kids", "Піца" to "pizza", "Будинок" to "home").forEach { (n, id) -> assertEquals(id, ua.monosync.common.CatIcons.guess(n)?.id, n) }
        assertNull(ua.monosync.common.CatIcons.guess("Щось своє"))
    }

    @Test fun colorsNeverRepeat() {
        val cats = ua.monosync.core.Mcc.groups.map { it.key to it.title } + listOf("Вейпи", "Кава", "Донати", "Дитина", "Спорт", "Їжа вдома", "Авто").map { null to it } + ("groceries" to "Базар")
        val got = ua.monosync.common.CatTints.assign(cats)
        assertEquals(cats.size, got.values.toSet().size)
        assertEquals(got, ua.monosync.common.CatTints.assign(cats.reversed()))
        assertEquals(60, ua.monosync.common.CatTints.assign((1..60).map { null to "К$it" }).size)
    }

    @Test fun creditLimitChangesAreWritten() {
        fun client(balance: Long, limit: Long) = MonoClient(accounts = listOf(MonoAccount("a", balance, limit)))
        fun limits(s: AppState) = s.db.txs.filter { it.id.startsWith("limit:") }
        val now = System.currentTimeMillis()
        val seen = AppState()
        seen.mergeClient(client(1000_00, 1000_00)); seen.mergeClient(client(150_00, 0))
        val row = limits(seen).single()
        assertEquals(-1000_00L, row.amount)
        assertTrue(row.isTransfer && !row.isOut)
        assertEquals("Кредитний ліміт", seen.category(row))
        // The same change found later in the statement adds nothing.
        val t = now / 1000 - 3600
        val items = listOf(MonoItem("2", t, "З єврової картки", amount = 200_00, balance = 1150_00), MonoItem("1", t - 60, "Сільпо", amount = -50_00, balance = 950_00))
        val said = ua.monosync.core.Limits.Point(now, 0, 150_00)
        seen.mergeLimits("a", items, said)
        assertEquals(1, limits(seen).size)

        val late = AppState()
        late.mergeClient(MonoClient(accounts = listOf(MonoAccount("b", 150_00, 0)))); late.mergeItems(late.account("b")!!, items)
        assertEquals(0, limits(late).count { it.accountId == "b" })
        repeat(2) { late.mergeLimits("b", items, said) }
        assertEquals(row.id.replace(":a:", ":b:"), limits(late).single { it.accountId == "b" }.id)
        assertEquals(t * 1000 + 1000, limits(late).single { it.accountId == "b" }.time)
        assertEquals("Кредитний ліміт зменшено", limits(late).first { it.accountId == "b" }.description)
    }

    @Test fun searchOpensEverything() {
        val s = AppState().apply { loadDemo() }
        s.saveLoan(ua.monosync.core.Loan("l1", "iPhone 16", 980, 4200000, 350000, 12, LocalDate.now().toEpochDay()))
        val items = searchItems(s)
        assertEquals(items.size, items.map { it.id }.toSet().size)
        val book = ua.monosync.core.SearchBook(items)
        fun go(q: String) { s.search(q); assertTrue(s.searching); s.openFound(book.find(q).first()); assertFalse(s.searching) }
        go("iphone"); assertEquals(Screen.LOANS, s.screen)
        go("кредити"); assertEquals(Screen.LOANS, s.screen)
        go("акцентний"); assertEquals(Screen.SETTINGS to Part.LOOK, s.screen to s.part)
        go("google drive"); assertEquals(Part.LINKS, s.part)
        go("оновлення"); assertEquals(Part.APP, s.part)
        go("приватбанк"); assertEquals(Screen.BANKS, s.screen)
        go("продукти"); assertEquals("Продукти", s.ops.category)
        go(s.cards.first().maskedPan!!.takeLast(4)); assertEquals(s.cards.first().id, s.accountFilter)
        go("курс"); assertTrue(s.ratesOpen); assertTrue(s.closeTop())
        go("excel"); assertTrue(s.exporting); assertTrue(s.closeTop())
        s.search(); assertTrue(s.closeTop()); assertFalse(s.searching)
        s.accountFilter = null
        assertEquals(s.txs(query = "сільпо").size, s.opsOf(ua.monosync.core.ai.SeekOps("сільпо")).size)
        val out = s.opsOf(ua.monosync.core.ai.SeekOps("", "expense", "Продукти"))
        s.drill(OpsFilter("out", "Продукти"))
        assertEquals(s.shown().size, out.size)
        assertTrue(out.isNotEmpty())
    }

    @Test fun tuneCanBeRead() = tune().use { assertTrue(it.format.sampleRate == 22050f && it.frameLength > 20 * 22050) }
}
