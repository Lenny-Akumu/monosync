package ua.monosync.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/** The demo mode: the app lives in an empty place of its own, the real data waits untouched. */
object World {
    /** Belong to the app itself, not to the data. */
    private val shared = setOf("update", "updates")
    private const val PREFIX = "demo_"
    private const val KEEP = 3000

    var demo = false
        private set

    /** The real place, whatever the mode. */
    fun home(context: Context): Context = (context.applicationContext as? ContextWrapper)?.baseContext ?: context

    private fun flag(base: Context) = File(base.noBackupFilesDir, "demo.on")
    private fun moved(base: Context) = File(base.noBackupFilesDir, "demo.moved")
    private fun waiting(base: Context) = File(base.noBackupFilesDir, "demo.waiting")
    fun dir(base: Context) = File(base.noBackupFilesDir, "demo")

    fun start(base: Context) {
        demo = flag(base).exists()
        if (!demo) wipe(base)
    }

    fun name(prefs: String) = if (demo && prefs !in shared) PREFIX + prefs else prefs

    /** True once after the mode has changed. */
    fun justMoved(base: Context) = moved(base).delete()

    private fun wipe(base: Context) {
        dir(base).deleteRecursively()
        File(base.dataDir, "shared_prefs").listFiles()?.map { it.name.removeSuffix(".bak").removeSuffix(".xml") }
            ?.filter { it.startsWith(PREFIX) }?.distinct()?.forEach { base.deleteSharedPreferences(it) }
    }

    /** What has to be on the disk before the restart. */
    fun mark(base: Context, on: Boolean) {
        if (on) { wipe(base); flag(base).createNewFile() } else flag(base).delete()
        moved(base).createNewFile()
    }

    fun move(activity: Activity, on: Boolean) {
        if (on == demo) return
        mark(home(activity), on)
        runCatching { NotificationManagerCompat.from(activity).cancelAll() }
        val open = activity.packageManager.getLaunchIntentForPackage(activity.packageName)?.component ?: return
        activity.startActivity(Intent.makeRestartActivityTask(open))
        Runtime.getRuntime().exit(0)
    }

    /** A bank notification that came during the demo: it belongs to the real data. */
    class Waiting(val pkg: String, val label: String, val key: String, val at: Long, val title: String?, val text: String?)

    private val gate = Mutex()

    suspend fun keep(context: Context, w: Waiting) = gate.withLock {
        val f = waiting(home(context))
        val line = JSONObject().put("p", w.pkg).put("l", w.label).put("k", w.key).put("a", w.at).put("t", w.title).put("x", w.text).toString()
        val had = if (f.exists()) f.readLines() else emptyList()
        if (line !in had && had.size < KEEP) f.appendText(line + "\n")
    }

    /** They leave the file only after [use] has taken them all. */
    suspend fun collect(context: Context, use: suspend (Waiting) -> Unit): Int = gate.withLock {
        val f = waiting(home(context))
        if (demo || !f.exists()) return@withLock 0
        val all = f.readLines().mapNotNull { l ->
            runCatching {
                JSONObject(l).run { Waiting(getString("p"), getString("l"), getString("k"), getLong("a"), if (has("t")) getString("t") else null, if (has("x")) getString("x") else null) }
            }.getOrNull()
        }
        all.sortedBy { it.at }.forEach { use(it) }
        f.delete()
        all.size
    }
}

/** Every file, database and setting of the app goes through here. */
abstract class WorldApp : android.app.Application() {
    override fun attachBaseContext(base: Context) {
        World.start(base)
        super.attachBaseContext(base)
    }

    private fun inside(name: String) = File(World.dir(baseContext), name).apply { mkdirs() }

    override fun getFilesDir(): File = if (World.demo) inside("files") else super.getFilesDir()
    override fun getNoBackupFilesDir(): File = if (World.demo) inside("keep") else super.getNoBackupFilesDir()
    override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(World.name(name), mode)
    override fun deleteSharedPreferences(name: String) = super.deleteSharedPreferences(World.name(name))
    override fun getDatabasePath(name: String): File =
        if (World.demo) File(name).takeIf { it.isAbsolute } ?: File(inside("databases"), name) else super.getDatabasePath(name)
    override fun deleteDatabase(name: String) = super.deleteDatabase(place(name))
    override fun openOrCreateDatabase(name: String, mode: Int, factory: android.database.sqlite.SQLiteDatabase.CursorFactory?) =
        super.openOrCreateDatabase(place(name), mode, factory)
    override fun openOrCreateDatabase(name: String, mode: Int, factory: android.database.sqlite.SQLiteDatabase.CursorFactory?, handler: android.database.DatabaseErrorHandler?) =
        super.openOrCreateDatabase(place(name), mode, factory, handler)

    private fun place(name: String) = if (World.demo) getDatabasePath(name).path else name
}
