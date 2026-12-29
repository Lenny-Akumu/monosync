package ua.monosync.core.sync

import kotlinx.serialization.Serializable
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** A piece of a card picture on its way to the other device. */
@Serializable
data class SkinPart(val id: String, val ext: String = "jpg", val part: Int = 0, val parts: Int = 1, val data: String = "")

/** Own card pictures in [dir], known on every device by their content: "own:<hash>". */
class SkinBox(private val dir: () -> File) {
    private val known = ConcurrentHashMap<String, Triple<Long, Long, String>>()

    fun id(path: String): String? {
        val f = File(path)
        if (!f.isFile) return null
        known[path]?.let { (time, size, id) -> if (time == f.lastModified() && size == f.length()) return id }
        return (PREFIX + sha(f)).also { known[path] = Triple(f.lastModified(), f.length(), it) }
    }

    fun path(id: String): String? {
        if (!right(id)) return null
        val files = dir().listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".part") }
        return (files.firstOrNull { it.nameWithoutExtension == name(id) } ?: files.firstOrNull { id(it.path) == id })?.path
    }

    fun read(id: String, part: Int): SkinPart? {
        val f = File(path(id) ?: return null)
        val parts = ((f.length() + PIECE - 1) / PIECE).toInt().coerceAtLeast(1)
        if (part !in 0 until parts) return null
        val bytes = RandomAccessFile(f, "r").use { r -> r.seek(part.toLong() * PIECE); ByteArray(minOf(PIECE.toLong(), f.length() - part.toLong() * PIECE).toInt()).also(r::readFully) }
        return SkinPart(id, f.extension.lowercase(), part, parts, Base64.getEncoder().encodeToString(bytes))
    }

    /** Pieces come in order; the last one is kept only when the whole matches its name. */
    fun write(p: SkinPart): Boolean {
        if (!right(p.id) || p.ext !in listOf("jpg", "jpeg", "png", "webp", "gif") || p.part !in 0 until p.parts || p.parts > 16) return false
        if (path(p.id) != null) return true
        val tmp = File(dir().apply { mkdirs() }, name(p.id) + ".part")
        if (p.part == 0) tmp.delete() else if (tmp.length() != p.part.toLong() * PIECE) return false
        tmp.appendBytes(Base64.getDecoder().decode(p.data))
        if (p.part < p.parts - 1) return true
        if (PREFIX + sha(tmp) != p.id) { tmp.delete(); return false }
        return tmp.renameTo(File(dir(), "${name(p.id)}.${p.ext}"))
    }

    fun put(id: String, ext: String, bytes: ByteArray) = write(SkinPart(id, ext, data = Base64.getEncoder().encodeToString(bytes)))

    /** Keeps a receipt photo and returns its id. */
    fun keep(jpeg: ByteArray): String? = (PREFIX + short(MessageDigest.getInstance("SHA-256").digest(jpeg))).takeIf { put(it, "jpg", jpeg) }

    fun name(id: String) = "s" + id.removePrefix(PREFIX)
    private fun right(id: String) = Regex("own:[0-9a-f]{32}").matches(id)

    private fun sha(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val buf = ByteArray(1 shl 16); while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return short(md.digest())
    }

    private fun short(b: ByteArray) = b.take(16).joinToString("") { "%02x".format(it) }

    companion object {
        const val PREFIX = "own:"
        const val PIECE = 3 shl 20
        fun own(skin: String?) = skin?.startsWith(PREFIX) == true
    }
}

/** A long receipt keeps several photos in one field, top to bottom. */
object Photos {
    fun ids(field: String?): List<String> = field?.split(' ')?.filter { it.isNotEmpty() }.orEmpty()
    fun join(ids: List<String>): String? = ids.distinct().joinToString(" ").ifEmpty { null }
}

/** Card pictures and receipt photos the other side needs; [there] already has the photos it knows. */
fun Patch.pictures(there: Snapshot?): Set<String> {
    val known = there?.txs?.flatMapTo(HashSet()) { Photos.ids(it.photo) }.orEmpty()
    return (accounts.mapNotNull { it.skin } + txs.flatMap { Photos.ids(it.photo) }.filter { it !in known }).filterTo(LinkedHashSet(), SkinBox::own)
}
