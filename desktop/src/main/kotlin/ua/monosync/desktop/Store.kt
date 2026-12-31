package ua.monosync.desktop

import kotlinx.serialization.Serializable
import ua.monosync.core.CashBox
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable
data class Account(
    val id: String,
    val name: String,
    val currency: Int = 980,
    val balance: Long = 0,
    val creditLimit: Long = 0,
    val maskedPan: String? = null,
    val type: String = "black",
    val isJar: Boolean = false,
    val goal: Long? = null,
    val color: Int = -1,
    val hidden: Boolean = false,
    val order: Int = 0,
    val renamed: Boolean = false,
    /** "preset:<id>", "anim:<id>" or a path to an own picture. */
    val skin: String? = null,
    /** When the balance was read. */
    val balanceAt: Long = 0,
    /** Known only from the phone, not from the bank's API. */
    val ext: Boolean = false,
) {
    val isBank get() = id.startsWith("bank:")
    val isCash get() = CashBox.isCash(id)
}

@Serializable
data class Tx(
    val id: String,
    val accountId: String,
    val time: Long,
    val description: String,
    val mcc: Int = 0,
    val amount: Long,
    val currency: Int = 980,
    val balance: Long? = null,
    val comment: String? = null,
    val note: String? = null,
    val category: String? = null,
    val receipt: String? = null,
    val kind: String? = null,
    val transferId: String? = null,
    val opAmount: Long? = null,
    val opCurrency: Int? = null,
    val edited: Boolean = false,
    /** Categories next to the main one. */
    val tags: List<String> = emptyList(),
    /** The kept receipt photo, an id for [Pictures.box]. */
    val photo: String? = null,
    /** Marks, shares and refunds, see [ua.monosync.core.Extra]. */
    val extra: String? = null,
) {
    val more by lazy { ua.monosync.core.Extra.of(extra) }
    val aside get() = if (isTransfer) 0 else more.aside(amount)
    /** What it cost the user. */
    val cost get() = -amount - aside
    val gain get() = amount - aside
    val isTransfer get() = kind == "transfer"
    val isOut get() = amount < 0 && !isTransfer
    val isIn get() = amount > 0 && !isTransfer
    val kindNow get() = kind ?: if (amount > 0) "income" else "expense"
}

@Serializable
data class Prefs(
    val token: String? = null,
    val style: String = Style.PANES.id,
    val lang: String = "system",
    /** The size of everything in the window, percent. */
    val scale: Int = 100,
    /** The welcome was shown. */
    val met: Boolean = false,
    /** Own card pictures to go back to, see [ua.monosync.core.sync.OwnShelf]. */
    val ownSkins: List<String> = emptyList(),
    val lastSync: Long = 0,
    val demo: Boolean = false,
    val aiProvider: String = "claude",
    val aiKeys: Map<String, String> = emptyMap(),
    val aiModels: Map<String, String> = emptyMap(),
    val aiUrl: String = "",
    val mode: String = Mode.SYSTEM.id,
    val askReceipt: Boolean = true,
    val yearMusic: Boolean = true,
    val aiSort: Boolean = true,
    val logos: Boolean = true,
    /** Less motion and memory; null turns it on by itself on weak computers. */
    val lite: Boolean? = null,
    val snow: Boolean = true,
    val hush: Boolean = false,
    /** Jars are drawn as jars, not as bars. */
    val jarGlass: Boolean = false,
    val winterIcon: Boolean = false,
    val slim: Boolean? = null,
    val categories: List<String> = emptyList(),
    val closed: Set<String> = emptySet(),
    val budgets: Map<String, Long> = emptyMap(),
    val moreBudgets: Map<String, Long> = emptyMap(),
    val cash: String = ua.monosync.common.Cash.TILES,
    val linkKey: String? = null,
    val linkPort: Int = 0,
    val phoneSeen: Long = 0,
    val phoneName: String = "",
    /** Where to ring the phone: "host:port". */
    val phoneAt: String = "",
    val accent: String = ua.monosync.common.Accent.STYLE,
    val driveId: String = "",
    val driveSecret: String = "",
    val drive: ua.monosync.core.sync.DriveKey? = null,
    /** Age of the last key seen here: one that was disconnected does not come back from the phone. */
    val driveAt: Long = 0,
    val driveSeen: Long = 0,
    /** Oddities that were already looked at. */
    val calm: Set<String> = emptySet(),
    /** What the AI said about a week, by its first day and language. */
    val weeks: Map<String, String> = emptyMap(),
)

@Serializable
data class Db(val accounts: List<Account> = emptyList(), val txs: List<Tx> = emptyList(), val removed: Set<String> = emptySet(), val subs: Set<String> = emptySet(),
    val subInfo: Map<String, ua.monosync.core.sync.SSub> = emptyMap(),
    val subIcons: Map<String, String> = emptyMap(),
    val loans: Map<String, ua.monosync.core.Loan> = emptyMap(),
    val sorting: Map<String, String> = emptyMap(),
    val catIcons: Map<String, String> = emptyMap(),
    val marks: Map<String, String> = emptyMap(),
    val debts: Map<String, String> = emptyMap(),
    val id: String = java.util.UUID.randomUUID().toString())

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
object Store {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    /** The real place, whatever the mode. */
    val root: File by lazy {
        val os = System.getProperty("os.name").lowercase()
        val base = when {
            os.contains("win") -> System.getenv("APPDATA")?.let { File(it, "MonoSync") }
            else -> (System.getenv("XDG_CONFIG_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".config")).let { File(it, "monosync") }
        } ?: File(System.getProperty("user.home"), ".monosync")
        System.getProperty("monosync.dir")?.let(::File) ?: base
    }

    private val flag get() = File(root, "demo.on")
    private val away get() = File(root, "demo")

    /** In the demo mode the app lives in an empty folder of its own, the real data waits untouched. */
    var demo = false
        private set
    val dir: File get() = if (demo) away else root

    fun begin() { demo = flag.exists(); if (!demo) away.deleteRecursively() }

    fun mark(on: Boolean) { if (on) { away.deleteRecursively(); root.mkdirs(); flag.createNewFile() } else flag.delete() }

    private var lock: java.nio.channels.FileLock? = null

    /** Two copies would overwrite each other's data. */
    fun claim(): Boolean = try {
        root.mkdirs()
        lock = java.io.RandomAccessFile(File(root, "lock"), "rw").channel.tryLock()
        lock != null
    } catch (e: java.nio.channels.OverlappingFileLockException) { false } catch (e: java.io.IOException) { true }

    private fun file(name: String) = File(dir, name)

    fun loadPrefs(): Prefs = read("prefs.json") ?: Prefs()
    fun loadDb(): Db = read("data.json") ?: Db()
    fun loadPass(): PassFile = read("pass.json") ?: PassFile()
    fun save(p: PassFile) = write("pass.json", p)
    fun save(p: Prefs) = write("prefs.json", p)
    fun loadCloud(): ua.monosync.core.sync.CloudState = read("cloud.json") ?: ua.monosync.core.sync.CloudState()
    fun save(c: ua.monosync.core.sync.CloudState) = write("cloud.json", c)
    fun loadChats(): List<ua.monosync.core.ai.Chat> = read("chats.json") ?: emptyList()
    fun save(c: List<ua.monosync.core.ai.Chat>) = write("chats.json", c)
    fun save(d: Db) = write("data.json", d)

    private inline fun <reified T> read(name: String): T? {
        val f = file(name)
        if (!f.exists()) return null
        return runCatching { f.inputStream().buffered().use { json.decodeFromStream<T>(it) } }.getOrElse {
            // keep a broken file instead of overwriting it on the next save
            runCatching { Files.copy(f.toPath(), file("$name.bad").toPath(), StandardCopyOption.REPLACE_EXISTING) }
            null
        }
    }

    private inline fun <reified T> write(name: String, value: T) = put(name) { json.encodeToStream(value, it) }

    @Synchronized
    private fun put(name: String, fill: (java.io.OutputStream) -> Unit) {
        try {
            dir.mkdirs()
            val tmp = file("$name.tmp")
            tmp.delete()
            tmp.createNewFile()
            tmp.setReadable(false, false); tmp.setReadable(true, true)
            tmp.setWritable(false, false); tmp.setWritable(true, true)
            java.io.FileOutputStream(tmp).use { f -> f.buffered().also(fill).flush(); f.fd.sync() }
            try {
                Files.move(tmp.toPath(), file(name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file(name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: java.io.IOException) {
            System.err.println("monosync: cannot save $name: ${e.message}")
        }
    }
}
