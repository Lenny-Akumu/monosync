package ua.monosync.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import ua.monosync.common.Loads
import ua.monosync.core.sync.CloudSide
import ua.monosync.core.sync.CloudState
import ua.monosync.core.sync.CloudSync
import ua.monosync.core.sync.DriveKey
import ua.monosync.core.sync.DriveStore
import ua.monosync.core.sync.Patch
import ua.monosync.core.sync.Snapshot
import ua.monosync.core.sync.driveProblem
import ua.monosync.core.sync.syncJson
import ua.monosync.sync.SyncScheduler
import ua.monosync.sync.afterNewCharges
import ua.monosync.widget.BalanceWidget
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Two-way exchange with monosync's file in the user's Google Drive. */
class DriveSync(private val context: Context, private val repo: Repository, private val pc: PcSync) {
    private val file = File(context.filesDir, "drive.gz")
    private val mutex = Mutex()
    private var engine: Pair<DriveKey, CloudSync>? = null
    private val dirty = MutableStateFlow(true)
    private val _status = MutableStateFlow(PcStatus(at = repo.secrets.driveSeen))
    val status: StateFlow<PcStatus> = _status.asStateFlow()

    /** The data of this phone as one side of an exchange; a backup file uses it too. */
    internal val side = object : CloudSide {
        override val same = false
        override fun snapshot(db: String): Snapshot = runBlocking { pc.snapshot(db) }
        override fun take(p: Patch, was: Snapshot): Map<String, String>? = runBlocking {
            repo.exclusive { if (pc.snapshot(was.db).rev() == was.rev()) pc.take(p) else null }
        }
    }

    fun watch(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        pc.onChange {
            dirty.value = true
            if (repo.secrets.drive.value != null) SyncScheduler.driveNow(context, 4)
        }
    }

    /** Runs while the app is on the screen: every ten seconds and soon after a change. */
    suspend fun follow() {
        while (true) {
            if (repo.secrets.drive.value == null) repo.secrets.drive.first { it != null }
            if (run()) withTimeoutOrNull(10_000) { dirty.first { it }; delay(2_000) } else delay(60_000)
        }
    }

    /** Signed in on this phone. Another sign-in may lead to another file, so it is compared from scratch. */
    suspend fun enter(who: String) {
        mutex.withLock {
            val was = repo.secrets.drive.value
            if (was?.own != true || was.who != who) forget()
            repo.secrets.setDrive(DriveKey("", "", "", who, System.currentTimeMillis()))
        }
        run(force = true)
    }

    suspend fun leave() = mutex.withLock { forget() }

    private fun forget() {
        repo.secrets.setDrive(null)
        repo.secrets.driveSeen = 0
        engine = null
        file.delete()
        dirty.value = true
        _status.value = PcStatus()
    }

    suspend fun run(force: Boolean = false): Boolean = mutex.withLock {
        val key = repo.secrets.drive.value ?: return true
        val sync = engine?.takeIf { it.first == key }?.second ?: CloudSync(if (key.own) DriveStore(PhoneTokens(context, key.who)) else DriveStore(key), side, pc.skins).also { it.state = load(); engine = key to it }
        val changed = dirty.value || force
        dirty.value = false
        var load = if (force) Loads.start() else null
        if (changed) _status.value = _status.value.copy(busy = true)
        try {
            val n = withContext(Dispatchers.IO) { sync.run(changed, { if (load == null) load = Loads.start() }, ::save) }
            val now = System.currentTimeMillis()
            if (changed || n > 0 || now - _status.value.at > 60_000) repo.secrets.driveSeen = now
            _status.value = PcStatus(at = now, changes = n)
            if (n > 0) {
                afterNewCharges(context)
                BalanceWidget.refresh(context)
                SyncScheduler.notionNow(context, 2)
            }
            load?.end(true)
            true
        } catch (e: CancellationException) {
            load?.drop()
            dirty.value = true
            _status.value = _status.value.copy(busy = false)
            throw e
        } catch (e: Exception) {
            load?.end(false)
            dirty.value = true
            if (e !is java.io.IOException) repo.logError("Google Drive", e.message ?: e.javaClass.simpleName)
            _status.value = _status.value.copy(busy = false, error = driveProblem(e))
            false
        } finally {
            load?.drop()
        }
    }

    private fun load(): CloudState = runCatching { syncJson.decodeFromString<CloudState>(GZIPInputStream(file.inputStream()).use { it.readBytes().decodeToString() }) }.getOrNull() ?: CloudState()

    private fun save(s: CloudState) {
        val tmp = File(file.path + ".tmp")
        GZIPOutputStream(tmp.outputStream()).use { it.write(syncJson.encodeToString(s).toByteArray()) }
        tmp.renameTo(file)
    }
}
