package ua.monosync.core.sync

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class NotBackup : IOException("not a backup")

/**
 * All data in one file, readable on a phone and on a PC. It goes the same way as the file in the cloud,
 * so restoring adds what is missing and leaves the rest alone. Keys and tokens never get in.
 */
object Backup {
    const val EXT = "monosync"
    private const val LOOK = "look.json"
    private const val MAX = 512L shl 20

    fun name(day: java.time.LocalDate = java.time.LocalDate.now()) = "monosync $day.$EXT"

    fun look(of: Map<String, String>): String = Json.encodeToString(of)

    private class Shelf : CloudDisk {
        val list = LinkedHashMap<String, ByteArray>()
        override fun files() = list.keys.map { DriveFile(it, it, "1") }
        override fun read(id: String) = list.getValue(id)
        override fun create(name: String, bytes: ByteArray) = DriveFile(name, name, "2").also { list[name] = bytes }
        override fun update(id: String, bytes: ByteArray) = create(id, bytes)
    }

    /** [look] are settings of the device itself, without anything secret. */
    fun write(to: OutputStream, side: CloudSide, skins: SkinBox, look: String? = null) {
        val shelf = Shelf()
        CloudSync(shelf, object : CloudSide by side {
            override fun take(p: Patch, was: Snapshot): Map<String, String> = emptyMap()
        }, skins).run(true) {}
        ZipOutputStream(to).use { z ->
            (shelf.list + listOfNotNull(look?.let { LOOK to it.toByteArray() })).forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
        }
    }

    class Opened internal constructor(private val shelf: CloudDisk, val look: String?, val data: Snapshot) {
        val looks: Map<String, String> get() = look?.let { runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()

        /** Returns how much was added. */
        fun restore(side: CloudSide, skins: SkinBox): Int = CloudSync(shelf, side, skins).run(true) {}
    }

    fun open(from: InputStream): Opened {
        val shelf = Shelf()
        var look: String? = null
        var room = MAX
        ZipInputStream(from).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = File(e.name).name
                if (e.isDirectory || name != e.name || shelf.list.size > 20_000) continue
                val b = ByteArrayOutputStream()
                val buf = ByteArray(1 shl 16)
                while (true) { val n = z.read(buf); if (n < 0) break; room -= n; if (room < 0) throw NotBackup(); b.write(buf, 0, n) }
                if (name == LOOK) look = b.toByteArray().decodeToString() else shelf.list[name] = b.toByteArray()
            }
        }
        val file = shelf.list[CloudSync.NAME] ?: throw NotBackup()
        val cloud = try { CloudSync.unpack(file) } catch (e: Exception) { throw NotBackup() }
        if (cloud.v > 1) throw CloudNeedsUpdate()
        return Opened(shelf, look, cloud.data)
    }
}
