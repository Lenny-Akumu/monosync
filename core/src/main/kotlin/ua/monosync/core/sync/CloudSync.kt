package ua.monosync.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** The shared file. [data] looks like a PC's snapshot, [seen] tells whose changes are inside. */
@Serializable
data class CloudFile(val data: Snapshot, val seen: Map<String, Long> = emptyMap(), val renamed: Map<String, String> = emptyMap(), val v: Int = 1)

/** What a device remembers. [before] is the state from before its last upload, for the case somebody overwrote it. */
@Serializable
data class CloudState(val me: String = UUID.randomUUID().toString(), val seq: Long = 0, val tag: String = "", val now: SyncState? = null, val before: SyncState? = null)

class CloudNeedsUpdate : IOException("newer format")

/** The device's own data. */
interface CloudSide {
    val same: Boolean
    fun snapshot(db: String): Snapshot
    /** Applies changes if the data still is [was], returns the phone's ids of new rows, null when something has changed meanwhile. */
    fun take(p: Patch, was: Snapshot): Map<String, String>?
}

/** Keeps a device and one file in the user's cloud the same. */
class CloudSync(private val disk: CloudDisk, private val side: CloudSide, private val skins: SkinBox) {
    var state = CloudState()

    /** Returns how many changes were made on this device. Without [dirty] an unchanged file ends the work at once. */
    fun run(dirty: Boolean, save: (CloudState) -> Unit): Int {
        repeat(4) {
            val files = disk.files()
            val entry = files.firstOrNull { it.name == NAME }
            if (entry != null && entry.tag == state.tag && !dirty) return 0
            val file = entry?.let { unpack(disk.read(it.id)) } ?: CloudFile(Snapshot(UUID.randomUUID().toString()))
            if (file.v > 1) throw CloudNeedsUpdate()

            val seen = file.seen[state.me] ?: 0
            val lost = seen < state.seq
            var base = if (lost) state.before else state.now
            val was = side.snapshot((base ?: state.now)?.phone?.db ?: UUID.randomUUID().toString())
            var mine = was
            val renamed = HashMap<String, String>()
            if (side.same) {
                mine = mine.copy(txs = mine.txs + mine.removed.map { STx(it, it, "", 0, 0, 0, EXPENSE, "", deleted = true) })
                mine.txs.forEach { t -> if (t.bank == null) file.renamed[base?.txs?.get(t.id) ?: t.id]?.let { renamed[t.id] = it } }
                mine = mine.rename(renamed)
                base = base?.let { b -> b.copy(txs = b.txs.entries.associate { (p, c) -> (renamed[p] ?: p) to (file.renamed[c] ?: c) }, phone = b.phone.rename(renamed), pc = b.pc.rename(file.renamed)) }
            }

            val m = Merge(base, mine, file.data, side.same)
            val toMe = if (renamed.isEmpty()) m.toPhone else m.toPhone.copy(renamed = m.toPhone.renamed + renamed)
            var after = file.data
            var tag = entry?.tag.orEmpty()
            var seq = if (lost) seen else state.seq
            val push = entry == null || !m.toPc.isEmpty
            if (push) {
                sendSkins(files, m.toPc)
                after = after.take(m.toPc)
                seq = maxOf(seq, state.seq) + 1
                val bytes = pack(file.copy(data = after, seen = file.seen + (state.me to seq), renamed = file.renamed + m.toPc.renamed))
                // Drive has no conditional upload, so look once more right before it.
                if (disk.files().firstOrNull { it.name == NAME }?.let { it.id to it.tag } != entry?.let { it.id to it.tag }) return@repeat
                tag = (if (entry == null) disk.create(NAME, bytes) else disk.update(entry.id, bytes)).tag
            }
            fetchSkins(files, toMe)
            val rows = if (toMe.isEmpty) emptyMap() else side.take(toMe, was) ?: return@repeat
            val own = if (side.same) side.snapshot(was.db) else null
            state = state.copy(seq = seq, tag = tag, now = m.finish(rows, after, own), before = if (push) base else state.before)
            save(state)
            return toMe.size
        }
        throw IOException("data keeps changing")
    }

    private fun Snapshot.rename(names: Map<String, String>): Snapshot {
        if (names.isEmpty()) return this
        val list = LinkedHashMap<String, STx>()
        txs.forEach { t -> val to = names[t.id]; if (to == null) list[t.id] = t else if (to !in list) list[to] = t.copy(id = to, bank = to) }
        return copy(txs = list.values.toList())
    }

    private fun skinName(id: String) = "skin-" + id.removePrefix(SkinBox.PREFIX)

    private fun sendSkins(files: List<DriveFile>, p: Patch) = p.accounts.mapNotNull { it.skin }.filter(SkinBox::own).distinct().forEach { id ->
        if (files.any { it.name.substringBeforeLast('.') == skinName(id) }) return@forEach
        val f = File(skins.path(id) ?: return@forEach)
        disk.create("${skinName(id)}.${f.extension.lowercase()}", f.readBytes())
    }

    private fun fetchSkins(files: List<DriveFile>, p: Patch) = p.accounts.mapNotNull { it.skin }.filter(SkinBox::own).distinct().forEach { id ->
        if (skins.path(id) != null) return@forEach
        val f = files.firstOrNull { it.name.substringBeforeLast('.') == skinName(id) } ?: return@forEach
        skins.put(id, f.name.substringAfterLast('.'), disk.read(f.id))
    }

    companion object {
        const val NAME = "monosync.json.gz"
        fun pack(f: CloudFile): ByteArray = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(syncJson.encodeToString(f).toByteArray()) } }.toByteArray()
        fun unpack(b: ByteArray): CloudFile = syncJson.decodeFromString(GZIPInputStream(b.inputStream()).use { it.readBytes().decodeToString() })
    }
}
