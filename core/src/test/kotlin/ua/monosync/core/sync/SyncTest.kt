package ua.monosync.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Socket

class SyncTest {
    private val t0 = 1_760_000_000_000L
    private val card = SAccount("m1", "Чорна", 980, "чорн", live = true)

    /** Two devices that take patches the way the apps do. */
    private class World(var phone: Snapshot, var pc: Snapshot) {
        var state: SyncState? = null
        var ids = 0
        var row = 1000
        lateinit var last: Merge
        fun sync() {
            val m = Merge(state, phone, pc) { "x${ids++}" }
            last = m
            pc = pc.take(m.toPc)
            val rows = m.toPhone.txs.filter { it.id.startsWith(NEW) }.associate { it.id.removePrefix(NEW) to "${row++}" }
            phone = phone.plus(m.toPhone, rows)
            state = m.finish(rows, pc)
        }
        fun settle() { sync(); sync(); assertTrue("${last.toPhone} ${last.toPc}", last.toPhone.isEmpty && last.toPc.isEmpty) }
        fun p(id: String, f: (STx) -> STx) { phone = phone.copy(txs = phone.txs.map { if (it.id == id) f(it) else it }) }
        fun c(id: String, f: (STx) -> STx) { pc = pc.copy(txs = pc.txs.map { if (it.id == id) f(it).copy(edited = true) else it }) }
        fun dropPc(id: String) { pc = pc.copy(txs = pc.txs.filter { it.id != id }, removed = pc.removed + id) }
    }

    private fun tx(id: String, bank: String?, min: Int, amount: Long, account: String = "m1", kind: String = if (amount > 0) INCOME else EXPENSE, title: String = "АТБ", other: String? = null) =
        STx(id, bank, account, t0 + min * 60_000L, amount, 980, kind, title, other)

    private fun world(p: List<STx> = emptyList(), c: List<STx> = emptyList(), pa: List<SAccount> = listOf(card), ca: List<SAccount> = listOf(card)) =
        World(Snapshot("ph", pa, p), Snapshot("pc", ca, c))

    @Test fun bothSidesGetEverything() {
        val w = world(listOf(tx("1", "a", 0, -100), tx("2", null, 5, -200)), listOf(tx("a", "a", 0, -100), tx("b", "b", 9, -300), tx("own:z", null, 20, -50)))
        w.settle()
        assertEquals(4, w.phone.txs.size)
        assertEquals(setOf("a", "b", "own:z", "own:x0"), w.pc.txs.map { it.id }.toSet())
    }

    @Test fun editsTravelBothWaysAndPhoneWinsATie() {
        val w = world(listOf(tx("1", "a", 0, -100)), listOf(tx("a", "a", 0, -100)))
        w.settle()
        w.c("a") { it.copy(category = "Їжа", comment = "з пк") }
        w.p("1") { it.copy(title = "Сільпо") }
        w.settle()
        assertEquals(listOf("Їжа", "з пк", "Сільпо"), w.phone.txs[0].let { listOf(it.category, it.comment, it.title) })
        assertEquals(listOf("Їжа", "з пк", "Сільпо"), w.pc.txs[0].let { listOf(it.category, it.comment, it.title) })
        w.c("a") { it.copy(amount = -111) }; w.p("1") { it.copy(amount = -222) }
        w.settle()
        assertEquals(-222L, w.pc.txs[0].amount)
        w.p("1") { it.copy(comment = null) }
        w.settle()
        assertNull(w.pc.txs[0].comment)
    }

    @Test fun iconsAndOwnSkinsTravel() {
        val w = world()
        w.phone = w.phone.copy(subIcons = mapOf("netflix" to "#FF0000|"), accounts = listOf(card.copy(skin = "own:1")))
        w.settle()
        assertEquals("#FF0000|", w.pc.subIcons["netflix"])
        assertEquals("own:1", w.pc.accounts[0].skin)
        w.pc = w.pc.copy(subIcons = emptyMap(), accounts = listOf(card.copy(skin = "own:2")))
        w.settle()
        assertTrue(w.phone.subIcons.isEmpty())
        assertEquals("own:2", w.phone.accounts[0].skin)
    }

    @Test fun categoryIconsTravel() {
        val w = world()
        w.phone = w.phone.copy(catIcons = mapOf("Вейпи" to "vape"))
        w.settle()
        assertEquals("vape", w.pc.catIcons["Вейпи"])
        w.pc = w.pc.copy(catIcons = emptyMap())
        w.settle()
        assertTrue(w.phone.catIcons.isEmpty())
    }

    @Test fun tagsPhotosAndSortingTravel() {
        val w = world(listOf(tx("1", "a", 0, -100).copy(category = "Готівка")), listOf(tx("a", "a", 0, -100).copy(category = "Готівка")))
        w.settle()
        w.p("1") { it.copy(tags = listOf("Вейпи"), photo = "own:1") }
        w.phone = w.phone.copy(sorting = mapOf("c|вейпи" to "vape*"))
        w.settle()
        assertEquals(listOf("Вейпи") to "own:1", w.pc.txs[0].let { it.tags to it.photo })
        w.c("a") { it.copy(category = "Вейпи", tags = listOf("Готівка"), photo = null) }
        w.pc = w.pc.copy(sorting = w.pc.sorting + ("n|атб|вейпи" to "1"))
        w.settle()
        assertEquals(Triple("Вейпи", listOf("Готівка"), null), w.phone.txs[0].let { Triple(it.category, it.tags, it.photo) })
        assertEquals(2, w.phone.sorting.size)
        // Both sides changed: a category is never the main one and an extra one at once.
        w.p("1") { it.copy(category = "Готівка") }; w.c("a") { it.copy(tags = listOf("Готівка", "Їжа")) }
        w.settle()
        assertEquals("Готівка" to listOf("Їжа"), w.pc.txs[0].let { it.category to it.tags })
    }

    @Test fun loansTravel() {
        val w = world()
        val l = ua.monosync.core.Loan("l", "Ноутбук", 980, 100_000, 10_000, 10, 20_000)
        w.phone = w.phone.copy(loans = mapOf("l" to l)); w.settle()
        assertEquals(l, w.pc.loans["l"])
        w.pc = w.pc.copy(loans = mapOf("l" to l.copy(before = 2))); w.settle()
        assertEquals(2, w.phone.loans["l"]!!.before)
        w.phone = w.phone.copy(loans = mapOf("l" to l.copy(gone = true))); w.settle()
        assertTrue(w.pc.loans["l"]!!.gone)
    }

    @Test fun picturesAreCopiedInPieces() {
        val a = java.nio.file.Files.createTempDirectory("a").toFile(); val b = java.nio.file.Files.createTempDirectory("b").toFile()
        val src = java.io.File(a, "x.gif").apply { writeBytes(ByteArray(SkinBox.PIECE * 2 + 77) { (it * 31).toByte() }) }
        val from = SkinBox { a }; val to = SkinBox { b }
        val id = from.id(src.path)!!
        assertNull(to.path(id))
        repeat(3) { assertTrue(to.write(from.read(id, it)!!)) }
        assertTrue(java.io.File(to.path(id)!!).readBytes().contentEquals(src.readBytes()))
        assertNull(from.read(id, 3))
        assertTrue(!to.write(SkinPart("own:../../x", "jpg")))
        assertTrue(!to.write(SkinPart("own:" + "0".repeat(32), "jpg", 0, 1, "AAAA")))
    }

    @Test fun onlyThePairedPcRings() {
        val key = Pairing.newKey()
        val got = java.util.concurrent.LinkedBlockingQueue<Boolean>()
        Bell(key) { got += it }.use { bell ->
            Bell.ring("127.0.0.1", bell.port, Pairing.newKey(), true)
            assertNull(got.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS))
            Bell.ring("127.0.0.1", bell.port, key, true)
            assertEquals(true, got.poll(3, java.util.concurrent.TimeUnit.SECONDS))
        }
    }

    @Test fun deletionsTravelBothWays() {
        val w = world(listOf(tx("1", "a", 0, -100), tx("2", null, 5, -200)), listOf(tx("a", "a", 0, -100)))
        w.settle()
        w.p("1") { it.copy(deleted = true) }
        w.dropPc("own:x0")
        w.settle()
        assertTrue(w.pc.txs.isEmpty() && w.phone.txs.all { it.deleted })
        assertTrue("a" in w.pc.removed)
    }

    @Test fun broughtBackAfterASync() {
        val w = world(listOf(tx("1", "a", 0, -100), tx("2", "b", 5, -200)), listOf(tx("a", "a", 0, -100), tx("b", "b", 5, -200)))
        w.settle()
        val kept = w.pc.txs.first { it.id == "b" }
        w.p("1") { it.copy(deleted = true) }; w.dropPc("b")
        w.settle()
        assertTrue(w.pc.txs.isEmpty() && w.phone.txs.all { it.deleted })
        w.p("1") { it.copy(deleted = false) }
        w.pc = w.pc.copy(txs = listOf(kept), removed = w.pc.removed - "b")
        w.settle()
        assertEquals(setOf("a", "b"), w.pc.txs.map { it.id }.toSet())
        assertEquals(listOf("1", "2"), w.phone.txs.filter { !it.deleted }.map { it.id })
        assertTrue(w.pc.removed.isEmpty())
        w.p("1") { it.copy(deleted = true) }
        w.settle()
        assertEquals(listOf("b"), w.pc.txs.map { it.id })
    }

    @Test fun notificationRowMeetsTheStatement() {
        // The PC downloaded the statement before the phone did.
        val w = world(listOf(tx("1", null, 0, -100, title = "ATB 12")), listOf(tx("a", "a", 1, -100)))
        w.settle()
        assertEquals("a", w.phone.txs.single().bank)
        // The other way round: the PC first got the row from the phone.
        val v = world(listOf(tx("1", null, 0, -100)))
        v.settle()
        v.p("1") { it.copy(bank = "a") }
        v.settle()
        assertEquals(listOf("a"), v.pc.txs.map { it.id })
        // Both downloaded it.
        val u = world(listOf(tx("1", null, 0, -100)))
        u.settle()
        u.p("1") { it.copy(bank = "a") }
        u.pc = u.pc.copy(txs = u.pc.txs + tx("a", "a", 0, -100))
        u.settle()
        assertEquals(listOf("a"), u.pc.txs.map { it.id })
        assertEquals(1, u.phone.txs.size)
        // The PC alone downloaded it after the exchange.
        val s = world(listOf(tx("1", null, 0, -100)))
        s.settle()
        s.pc = s.pc.copy(txs = s.pc.txs + tx("a", "a", 0, -100))
        s.settle()
        assertEquals(listOf("a"), s.pc.txs.map { it.id })
        assertEquals("a", s.phone.txs.single().bank)
    }

    @Test fun equalPurchasesStayApart() {
        val w = world(listOf(tx("1", null, 0, -100), tx("2", null, 3, -100)), listOf(tx("a", "a", 0, -100), tx("b", "b", 3, -100)))
        w.settle()
        assertEquals(mapOf("1" to "a", "2" to "b"), w.phone.txs.associate { it.id to it.bank })
        val m = world(listOf(tx("1", null, 0, -100)), listOf(tx("own:1", null, 1, -100)))
        m.settle()
        assertEquals(2, m.pc.txs.size)
    }

    @Test fun ownTransferKeepsBothRowsOnThePcAndOneOnThePhone() {
        val two = listOf(card, card.copy(id = "m2", name = "Біла", key = "біл"))
        val w = world(
            listOf(tx("1", "a", 0, -500, kind = TRANSFER, other = "m2"), tx("2", "b", 0, 500, "m2").copy(deleted = true)),
            listOf(tx("a", "a", 0, -500, kind = TRANSFER, other = "m2"), tx("b", "b", 0, 500, "m2", TRANSFER, other = "m1")), two, two,
        )
        w.settle()
        assertEquals(2, w.pc.txs.size)
        val v = world(c = w.pc.txs, pa = two, ca = two)
        v.settle()
        assertEquals(1, v.phone.txs.count { !it.deleted })
        assertEquals(2, v.pc.txs.size)
    }

    @Test fun takenApartTransferKeepsTheIncome() {
        val two = listOf(card, card.copy(id = "m2", name = "Біла", key = "біл"))
        fun pair() = world(
            listOf(tx("1", "a", 0, -500, kind = TRANSFER, other = "m2"), tx("2", "b", 0, 500, "m2").copy(deleted = true)),
            listOf(tx("a", "a", 0, -500, kind = TRANSFER, other = "m2"), tx("b", "b", 0, 500, "m2", TRANSFER, other = "m1")), two, two,
        ).apply { settle() }
        fun check(w: World) {
            w.sync(); w.settle()
            assertEquals(listOf(EXPENSE, INCOME), w.pc.txs.sortedBy { it.amount }.map { it.kind })
            assertEquals(listOf(EXPENSE, INCOME), w.phone.txs.filter { !it.deleted }.sortedBy { it.amount }.map { it.kind })
        }
        check(pair().apply { c("a") { it.copy(kind = EXPENSE, other = null) } })
        check(pair().apply { c("a") { it.copy(kind = EXPENSE, other = null) }; c("b") { it.copy(kind = INCOME, other = null) } })
        check(pair().apply { p("1") { it.copy(kind = EXPENSE, other = null, edited = true) } })
        // A transfer deleted on the phone goes away with both sides.
        val gone = pair().apply { p("1") { it.copy(deleted = true) }; sync(); settle() }
        assertEquals(0, gone.pc.txs.size)
    }

    @Test fun accountsMeetByIdPrefixAndName() {
        val w = world(
            listOf(tx("1", null, 0, -100, "notif:чорн"), tx("2", null, 0, -70, "ua:privat:1111:UAH")), listOf(tx("a", "a", 0, -100)),
            listOf(card.copy(id = "notif:чорн", live = false), SAccount("ua:privat:1111:UAH", "Приват", 980, "privat"), SAccount("cash:UAH", "Готівка", 980, "cash")), listOf(card, SAccount("bank:privat:2222:UAH", "Приват 2", 980, "privat2")),
        )
        w.settle()
        assertEquals(setOf("m1", "bank:privat:2222:UAH", "bank:privat:1111:UAH", "cash:UAH"), w.pc.accounts.map { it.id }.toSet())
        assertEquals(setOf("notif:чорн", "ua:privat:1111:UAH", "ua:privat:2222:UAH", "cash:UAH"), w.phone.accounts.map { it.id }.toSet())
        assertEquals("a", w.phone.txs.first { it.id == "1" }.bank)
        assertEquals("bank:privat:1111:UAH", w.pc.txs.first { it.amount == -70L }.account)
        // Removed on one device: neither brought back nor removed on the other.
        w.phone = w.phone.copy(accounts = w.phone.accounts.filter { it.id != "ua:privat:2222:UAH" })
        w.settle()
        assertEquals(4, w.pc.accounts.size)
        assertEquals(3, w.phone.accounts.size)
    }

    @Test fun balanceIsTheFreshest() {
        val w = world(pa = listOf(card.copy(balance = 10, at = 5)), ca = listOf(card.copy(balance = 20, at = 9)))
        w.settle()
        assertEquals(20L, w.phone.accounts[0].balance)
        w.phone = w.phone.copy(accounts = listOf(w.phone.accounts[0].copy(balance = 7, at = 12)))
        w.settle()
        assertEquals(7L, w.pc.accounts[0].balance)
    }

    @Test fun lists() {
        val w = world()
        w.phone = w.phone.copy(categories = setOf("Їжа"), budgets = mapOf("Їжа" to 500), subs = setOf("netflix"))
        w.pc = w.pc.copy(categories = setOf("Хобі"), budgets = mapOf("Їжа" to 900, "Хобі" to 100))
        w.settle()
        assertEquals(setOf("Їжа", "Хобі"), w.phone.categories)
        assertEquals(mapOf("Їжа" to 500L, "Хобі" to 100L), w.pc.budgets)
        w.phone = w.phone.copy(categories = setOf("Їжа"), budgets = mapOf("Їжа" to 500), subs = emptySet())
        w.settle()
        assertEquals(setOf("Їжа"), w.pc.categories)
        assertEquals(mapOf("Їжа" to 500L), w.pc.budgets)
        assertTrue(w.pc.subs.isEmpty())
    }

    @Test fun startingOverOnThePcDeletesNothing() {
        val w = world(listOf(tx("1", "a", 0, -100)), listOf(tx("a", "a", 0, -100)))
        w.settle()
        w.pc = Snapshot("other")
        w.settle()
        assertEquals(listOf("a"), w.pc.txs.map { it.id })
        assertEquals(1, w.phone.txs.count { !it.deleted })
    }

    @Test fun codeRoundTrip() {
        val p = Pairing(listOf("192.168.1.7", "10.0.0.2"), 47123, Pairing.newKey(), "ПК & я")
        assertEquals(p, Pairing.parse(" " + p.code() + "\n"))
        assertNull(Pairing.parse("https://example.com"))
        assertNull(Pairing.parse(p.code().replace("192.168.1.7", "evil.host").replace(",10.0.0.2", "")))
    }

    @Test fun link() {
        val key = Pairing.newKey()
        val big = Snapshot("pc", txs = List(20_000) { tx("id$it", null, it, -it.toLong()) })
        var got: Patch? = null
        LinkServer(key) { r -> if (r.op == "push") { got = r.patch; SyncReply(SyncReply.OK) } else SyncReply(SyncReply.OK, big) }.use { s ->
            val pair = Pairing(listOf("127.0.0.1"), s.port, key)
            LinkClient.connect(pair).use { c ->
                assertEquals(big, c.ask(SyncRequest("pull")).snapshot)
                assertEquals(SyncReply.OK, c.ask(SyncRequest("push", patch = Patch(removed = setOf("q")))).status)
            }
            assertEquals(setOf("q"), got!!.removed)
            assertTrue(runCatching { LinkClient.connect(pair.copy(key = Pairing.newKey())) }.exceptionOrNull() is WrongKey)
            Socket("127.0.0.1", s.port).use { it.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".repeat(8).toByteArray()); it.getOutputStream().flush(); assertTrue(runCatching { it.getInputStream().read() }.getOrDefault(-1) == -1) }
        }
    }

    @Test fun subscriptionEditsTravel() {
        val w = world()
        w.settle()
        w.pc = w.pc.copy(subInfo = mapOf("bro 500" to SSub("Зал", 500, 980, "MONTHLY", was = 480)))
        w.settle()
        assertEquals("Зал", w.phone.subInfo["bro 500"]!!.name)
        // The phone knows another last price, that alone is not a change.
        w.phone = w.phone.copy(subInfo = w.phone.subInfo.mapValues { it.value.copy(was = 490) })
        w.sync()
        assertTrue(w.last.toPc.isEmpty && w.last.toPhone.isEmpty)
        w.phone = w.phone.copy(subInfo = w.phone.subInfo.mapValues { it.value.copy(hidden = true) })
        w.settle()
        assertTrue(w.pc.subInfo["bro 500"]!!.hidden)
    }

    @Test fun `the fingerprint and files stay the same without the whole text in memory`() {
        val s = Snapshot("db", marks = mapOf("Їжа \"й\" 🍕\n\\" to "2027-01-03:2027-01-07", "x".repeat(20_000) + "ї" to "-"), debts = mapOf("debt:1" to "{}"))
        val text = syncJson.encodeToString(Snapshot.serializer(), s)
        val old = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(old, s.rev())
        val file = java.io.ByteArrayOutputStream().also { s.zip(it) }.toByteArray()
        assertEquals(text, java.util.zip.GZIPInputStream(file.inputStream()).readBytes().decodeToString())
        assertEquals(s, unzip<Snapshot>(file.inputStream()))
    }
}
