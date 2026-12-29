package ua.monosync.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.random.Random

class CloudTest {
    private val t0 = 1_760_000_000_000L
    private val card = SAccount("m1", "Чорна", 980, "чорн", live = true)

    private class Disk : CloudDisk {
        val all = ArrayList<Pair<DriveFile, ByteArray>>()
        var n = 0
        /** Runs right before the next upload lands. */
        var race: (() -> Unit)? = null
        override fun files() = all.map { it.first }
        override fun read(id: String) = all.first { it.first.id == id }.second
        override fun create(name: String, bytes: ByteArray): DriveFile { hit(); return DriveFile("f${n++}", name, "t${n++}").also { all += it to bytes } }
        override fun update(id: String, bytes: ByteArray): DriveFile {
            hit()
            val i = all.indexOfFirst { it.first.id == id }
            return all[i].first.copy(tag = "t${n++}").also { all[i] = it to bytes }
        }
        private fun hit() = race?.let { race = null; it() }
        val data get() = CloudSync.unpack(all.first { it.first.name == CloudSync.NAME }.second).data
    }

    private inner class Device(disk: CloudDisk, override val same: Boolean, var data: Snapshot) : CloudSide {
        var row = 1000 + Random.nextInt(1000) * 1000
        val dir = Files.createTempDirectory("skins").toFile()
        val box = SkinBox { dir }
        val sync = CloudSync(disk, this, box)
        override fun snapshot(db: String) = if (same) data else data.copy(db = db)
        override fun take(p: Patch, was: Snapshot): Map<String, String> {
            if (same) { data = data.take(p); return emptyMap() }
            val rows = p.txs.filter { it.id.startsWith(NEW) }.associate { it.id.removePrefix(NEW) to "${row++}" }
            data = data.plus(p, rows)
            return rows
        }
        fun go() = sync.run(true) {}
        fun edit(title: String, f: (STx) -> STx) { data = data.copy(txs = data.txs.map { if (it.title == title) f(it) else it }) }
        fun add(t: STx) { data = data.copy(txs = data.txs + t) }
        fun drop(title: String) {
            data = if (same) data.copy(removed = data.removed + data.txs.filter { it.title == title }.map { it.id }, txs = data.txs.filter { it.title != title })
            else data.copy(txs = data.txs.map { if (it.title == title) it.copy(deleted = true) else it })
        }
        val live get() = data.txs.filter { !it.deleted }
        val look get() = live.map { "${it.title} ${it.amount} ${it.comment} ${it.category}" }.sorted()
    }

    private fun tx(id: String, bank: String?, min: Int, amount: Long, title: String) = STx(id, bank, "m1", t0 + min * 60_000L, amount, 980, EXPENSE, title)
    private fun phone(d: Disk, vararg t: STx) = Device(d, false, Snapshot("ph", listOf(card), t.toList()))
    private fun pc(d: Disk, vararg t: STx) = Device(d, true, Snapshot("pc${Random.nextInt()}", listOf(card), t.toList()))

    private fun settle(vararg all: Device) {
        repeat(3) { all.forEach { it.go() } }
        all.forEach { assertEquals("still changing", 0, it.go()) }
        all.drop(1).forEach { assertEquals(all[0].look, it.look) }
    }

    @Test fun phoneAndPcMeetInTheCloud() {
        val d = Disk()
        val a = phone(d, tx("1", "a", 0, -100, "АТБ"), tx("2", null, 5, -200, "Кава"))
        val b = pc(d, tx("a", "a", 0, -100, "АТБ"), tx("own:z", null, 50, -50, "Готівка"))
        settle(a, b)
        assertEquals(3, a.live.size); assertEquals(3, b.live.size)
        b.edit("Кава") { it.copy(comment = "з пк", edited = true) }; a.edit("АТБ") { it.copy(category = "Їжа", edited = true) }
        settle(a, b)
        assertTrue(a.look.any { "з пк" in it } && b.look.any { "Їжа" in it })
        b.drop("Кава"); a.drop("Готівка")
        settle(a, b)
        assertEquals(1, b.live.size)
    }

    @Test fun receiptPhotoTravelsOnce() {
        val d = Disk(); val a = phone(d, tx("1", "a", 0, -100, "АТБ")); val b = pc(d)
        settle(a, b)
        val jpeg = ByteArray(5000) { it.toByte() }
        val id = a.box.keep(jpeg)!!
        a.edit("АТБ") { it.copy(photo = id) }
        settle(a, b)
        assertEquals(id, b.live[0].photo)
        assertTrue(jpeg.contentEquals(java.io.File(b.box.path(id)!!).readBytes()))
        b.edit("АТБ") { it.copy(comment = "ще", edited = true) }
        settle(a, b)
        assertEquals(1, d.all.count { it.first.name.startsWith("skin-") })
        val next = a.box.keep(ByteArray(300) { 7 })!!
        a.edit("АТБ") { it.copy(photo = Photos.join(listOf(id, next)), edited = true) }
        settle(a, b)
        assertEquals(listOf(id, next), Photos.ids(b.live[0].photo))
        assertTrue(Photos.ids(b.live[0].photo).all { b.box.path(it) != null })
    }

    @Test fun nothingIsUploadedTwice() {
        val d = Disk(); val a = phone(d, tx("1", "a", 0, -100, "АТБ"))
        a.go(); val tag = d.files()[0].tag
        a.go(); assertEquals(0, a.sync.run(false) {})
        assertEquals(tag, d.files()[0].tag)
    }

    @Test fun ownRowBecomesTheBanksOne() {
        val d = Disk(); val a = phone(d, tx("1", null, 0, -100, "АТБ")); val b = pc(d); val c = pc(d)
        settle(a, b, c)
        val was = b.live[0].id
        assertTrue(was.startsWith("own:"))
        a.edit("АТБ") { it.copy(bank = "bank1", amount = -140) }
        settle(a, b, c)
        assertEquals("bank1", b.live.single().id); assertEquals("bank1", c.live.single().id); assertEquals(-140L, c.live[0].amount)
    }

    @Test fun pcMeetsTheStatementFirst() {
        val d = Disk(); val a = phone(d, tx("1", null, 0, -100, "АТБ")); val b = pc(d); val c = pc(d)
        settle(a, b, c)
        b.add(tx("bank1", "bank1", 1, -100, "ATB"))
        repeat(4) { listOf(a, b, c).forEach { it.go() } }
        assertEquals(1, a.live.size)
        assertEquals(listOf("bank1"), b.live.map { it.id }); assertEquals(listOf("bank1"), c.live.map { it.id })
    }

    @Test fun overwrittenChangesComeBack() {
        val d = Disk(); val a = phone(d, tx("1", "a", 0, -100, "АТБ")); val b = pc(d); settle(a, b)
        a.edit("АТБ") { it.copy(comment = "телефон", edited = true) }; b.edit("АТБ") { it.copy(category = "Їжа", edited = true) }
        // The phone looks, then the PC uploads, then the phone's upload lands on top.
        d.race = { b.go() }
        a.go()
        assertEquals(null, d.data.txs[0].category)
        settle(a, b)
        assertTrue("телефон" in a.look[0] && "Їжа" in a.look[0])
    }

    @Test fun twoDevicesStartAtOnce() {
        val d = Disk(); val a = phone(d, tx("1", "a", 0, -100, "АТБ")); val b = pc(d, tx("b", "b", 9, -300, "Сільпо"))
        d.race = { b.go() }
        a.go()
        assertEquals(2, d.files().size)
        settle(a, b)
        assertEquals(2, a.live.size)
    }

    @Test fun categoriesSkinsAndIcons() {
        val d = Disk(); val a = phone(d); val b = pc(d); val c = pc(d)
        val pic = java.io.File(b.dir, "x.png").apply { writeBytes(ByteArray(9000) { it.toByte() }) }
        val id = b.box.id(pic.path)!!
        b.data = b.data.copy(accounts = listOf(card.copy(skin = id)), categories = setOf("Кіт"), subIcons = mapOf("netflix" to "#FF0000|"))
        settle(a, b, c)
        assertNotNull(a.box.path(id)); assertNotNull(c.box.path(id))
        assertEquals(id, a.data.accounts[0].skin); assertEquals("#FF0000|", c.data.subIcons["netflix"])
        assertTrue("Кіт" in a.data.categories && "Кіт" in c.data.categories)
        c.data = c.data.copy(categories = emptySet())
        settle(b, c)
        assertTrue(b.data.categories.isEmpty())
    }

    @Test fun phoneAlsoPairedWithThePcMakesNoDoubles() {
        val d = Disk(); val a = phone(d, tx("1", null, 0, -100, "Кава"), tx("2", "a", 3, -70, "АТБ")); val b = pc(d)
        var lan: SyncState? = null
        fun home() {
            val m = Merge(lan, a.data, b.data)
            b.data = b.data.take(m.toPc)
            val rows = a.take(m.toPhone, a.data)
            lan = m.finish(rows, b.data)
        }
        home(); a.go(); b.go(); home(); settle(a, b); home(); settle(a, b)
        assertEquals(2, a.live.size); assertEquals(2, b.live.size)
        a.drop("Кава"); a.go(); home(); settle(a, b); home(); settle(a, b)
        assertEquals(1, b.live.size); assertEquals(1, a.live.size)
    }

    @Test fun chaosSettles() {
        repeat(150) { seed ->
            val r = Random(seed); val d = Disk()
            val all = listOf(phone(d, tx("1", "a", 0, -100, "t0")), pc(d, tx("b", "b", 9, -300, "t1")), pc(d))
            var n = 2
            repeat(25) {
                val x = all[r.nextInt(3)]
                when (r.nextInt(6)) {
                    0 -> n++.let { x.add(if (x.same) tx("own:$n", null, n * 60, -n.toLong(), "t$n") else tx("${5000 + n}", null, n * 60, -n.toLong(), "t$n")) }
                    1 -> x.live.randomOrNull(r)?.let { t -> x.edit(t.title) { it.copy(comment = "c${r.nextInt(99)}", edited = true) } }
                    2 -> x.live.randomOrNull(r)?.let { x.drop(it.title) }
                    3 -> { val y = all[r.nextInt(3)]; if (y !== x) d.race = { y.go() }; x.go(); d.race = null }
                    else -> x.go()
                }
            }
            try { settle(*all.toTypedArray()) } catch (e: Throwable) { throw AssertionError("seed $seed", e) }
            assertEquals("seed $seed", all[0].live.size, all[0].look.toSet().size)
        }
    }

    @Test fun browserAnswer() {
        DriveLogin("id", "secret").use { l ->
            val q = l.url.substringAfter('?').split('&').associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            assertEquals(DriveLogin.SCOPE, q["scope"])
            var code = ""
            val t = thread { code = l.code { if (it) "ok" else "no" } }
            fun open(tail: String) = (URL(q["redirect_uri"] + tail).openConnection() as HttpURLConnection).responseCode
            assertEquals(404, open("/favicon.ico")); assertEquals(404, open("/?code=evil&state=x"))
            assertEquals(200, open("/?state=${q["state"]}&code=4%2Fabc"))
            t.join(3000)
            assertEquals("4/abc", code)
        }
    }

    @Test fun backupRestoresOnAnyDevice() {
        val phone = Device(Disk(), false, Snapshot("a", listOf(SAccount("c1", "Чорна", 980, "k1", live = true)), listOf(STx("5", "b5", "c1", 1_700_000_000_000, -4500, 980, EXPENSE, "Кава", category = "Кафе"), STx("6", null, "c1", 1_700_000_100_000, -100, 980, EXPENSE, "Вода")), categories = setOf("Кафе"), budgets = mapOf("Кафе" to 100000L)))
        val file = java.io.ByteArrayOutputStream().also { Backup.write(it, phone, phone.box, "{}") }.toByteArray()
        assertEquals(2, phone.data.txs.size)
        val opened = Backup.open(file.inputStream())
        assertEquals("{}", opened.look)
        assertEquals(2, opened.data.txs.size)
        for (same in listOf(false, true)) {
            val fresh = Device(Disk(), same, Snapshot("z"))
            assertTrue(opened.restore(fresh, fresh.box) > 0)
            assertEquals(setOf("Кава", "Вода"), fresh.data.txs.map { it.title }.toSet())
            assertEquals(100000L, fresh.data.budgets.getValue("Кафе"))
            val n = fresh.data.txs.size
            Backup.open(file.inputStream()).restore(fresh, fresh.box)
            assertEquals(n, fresh.data.txs.size)
        }
        val back = java.io.ByteArrayOutputStream().also { val pc = Device(Disk(), true, Snapshot("p")); opened.restore(pc, pc.box); Backup.write(it, pc, pc.box) }.toByteArray()
        val other = Device(Disk(), false, Snapshot("y"))
        Backup.open(back.inputStream()).restore(other, other.box)
        assertEquals(2, other.data.txs.size)
        assertTrue(runCatching { Backup.open("hello".byteInputStream()) }.exceptionOrNull() is NotBackup)
    }
}
