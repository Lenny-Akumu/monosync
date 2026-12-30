package ua.monosync.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Request
import ua.monosync.BuildConfig
import ua.monosync.common.Loads
import ua.monosync.data.remote.Http
import java.io.File
import java.security.MessageDigest

@Serializable
private data class GhAsset(val name: String, val size: Long = 0, val browser_download_url: String, val digest: String? = null)

@Serializable
private data class GhRelease(val tag_name: String, val draft: Boolean = false, val prerelease: Boolean = false, val html_url: String = "", val assets: List<GhAsset> = emptyList())

data class Release(val code: Int, val name: String, val url: String, val size: Long, val sha256: String?, val page: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Ready(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

object Updater {
    private const val API = "https://api.github.com/repos/Lenny-Akumu/monosync/releases?per_page=15"
    private val tagRx = Regex("""^v\d+\.\d+\.(\d+)$""")

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val current: Int get() = if (BuildConfig.SMOKE || BuildConfig.DEBUG) Int.MAX_VALUE else BuildConfig.VERSION_CODE

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun launchCheck() { scope.launch { check() } }

    @Volatile private var lastAuto = 0L

    /** Every start checks; coming back to an open app checks once in a while. */
    fun launchAutoCheck(context: Context, start: Boolean = false) {
        val now = System.currentTimeMillis()
        if (now - lastAuto < if (start) 5_000L else 10 * 60_000L) return
        lastAuto = now
        val app = context.applicationContext
        scope.launch { check(quiet = true)?.let { UpdateWorker.notifyOnce(app, it) } }
    }
    fun launchDownload(context: Context, r: Release) { scope.launch { download(context.applicationContext, r) } }
    fun launchInstall(context: Context, r: Release) { scope.launch { install(context.applicationContext, r) } }

    fun launchUpdate(context: Context, canInstall: () -> Boolean) {
        scope.launch {
            val r = when (val s = _state.value) {
                is UpdateState.Available -> s.release
                is UpdateState.Ready -> s.release
                is UpdateState.Failed -> s.release
                else -> null
            } ?: check(quiet = true) ?: return@launch
            if (_state.value !is UpdateState.Ready) download(context.applicationContext, r)
            if (_state.value is UpdateState.Ready && canInstall()) install(context.applicationContext, r)
        }
    }

    suspend fun latest(): Release? {
        val body = Http.call("GET", API, mapOf("Accept" to "application/vnd.github+json"))
        val list = Http.json.decodeFromString(ListSerializer(GhRelease.serializer()), body)
        return list.asSequence()
            .filter { !it.draft && !it.prerelease }
            .mapNotNull { r ->
                val code = tagRx.find(r.tag_name)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val apk = r.assets.firstOrNull { it.name.endsWith(".apk") } ?: return@mapNotNull null
                Release(code, r.tag_name.removePrefix("v"), apk.browser_download_url, apk.size,
                    apk.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"), r.html_url)
            }
            .maxByOrNull { it.code }
    }

    suspend fun check(quiet: Boolean = false): Release? {
        val busy = _state.value
        if (busy is UpdateState.Downloading || busy is UpdateState.Checking) return null
        if (!quiet) _state.value = UpdateState.Checking
        return runCatching { latest() }
            .onFailure { if (!quiet) _state.value = UpdateState.Failed(it.message ?: "Не вдалося перевірити оновлення") }
            .getOrNull()
            ?.let { r ->
                if (r.code > current) {
                    if (_state.value !is UpdateState.Ready || (_state.value as UpdateState.Ready).release.code != r.code)
                        _state.value = UpdateState.Available(r)
                    r
                } else {
                    if (!quiet) _state.value = UpdateState.UpToDate
                    null
                }
            }
    }

    private fun file(context: Context, r: Release) = File(File(context.cacheDir, "updates").apply { mkdirs() }, "monosync-${r.code}.apk")

    suspend fun download(context: Context, r: Release) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(r, 0f)
        val load = Loads.start(exact = true)
        runCatching {
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "updates")
                dir.listFiles()?.forEach { if (it.name != file(context, r).name) it.delete() }
                val out = file(context, r)
                val tmp = File(dir, out.name + ".part")
                val md = MessageDigest.getInstance("SHA-256")
                Http.client.newCall(Request.Builder().url(r.url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val body = resp.body ?: error("Порожня відповідь")
                    val total = body.contentLength().takeIf { it > 0 } ?: r.size
                    var done = 0L
                    var last = 0f
                    body.byteStream().use { input ->
                        tmp.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                md.update(buf, 0, n)
                                done += n
                                val p = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                                if (p - last >= 0.01f) { last = p; load.part(p); _state.value = UpdateState.Downloading(r, p) }
                            }
                        }
                    }
                }
                val hash = md.digest().joinToString("") { "%02x".format(it) }
                if (r.sha256 != null && !hash.equals(r.sha256, true)) {
                    tmp.delete()
                    error("Файл пошкоджений, спробуй ще раз")
                }
                if (!tmp.renameTo(out)) error("Не вдалося зберегти файл")
            }
        }.onSuccess {
            load.end(true)
            _state.value = UpdateState.Ready(r)
        }.onFailure {
            if (it is CancellationException) { load.drop(); _state.value = UpdateState.Available(r); throw it }
            load.end(false)
            _state.value = UpdateState.Failed(it.message ?: "Не вдалося завантажити", r)
        }
    }

    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent(context: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    suspend fun install(context: Context, r: Release) {
        val apk = file(context, r)
        if (!apk.exists()) { _state.value = UpdateState.Available(r); return }
        runCatching {
            withContext(Dispatchers.IO) {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    apk.inputStream().use { input ->
                        session.openWrite("monosync.apk", 0, apk.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                    val intent = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
                }
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Loads.start().end(false)
            _state.value = UpdateState.Failed(it.message ?: "Не вдалося встановити", r)
        }
    }

    internal fun installFailed(message: String, quiet: Boolean = false) {
        if (!quiet) Loads.start().end(false)
        val r = when (val s = _state.value) {
            is UpdateState.Ready -> s.release
            is UpdateState.Failed -> s.release
            else -> null
        }
        _state.value = UpdateState.Failed(message, r)
    }

    fun cleanup(context: Context) {
        File(context.cacheDir, "updates").listFiles()?.forEach { f ->
            val code = Regex("""monosync-(\d+)\.apk""").find(f.name)?.groupValues?.get(1)?.toIntOrNull()
            if (code == null || code <= current) f.delete()
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val info = android.app.ActivityManager.RunningAppProcessInfo()
                android.app.ActivityManager.getMyMemoryState(info)
                if (info.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
                    runCatching { context.startActivity(confirm) }
                else UpdateWorker.confirmNotification(context, confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.installFailed("Встановлення скасовано", quiet = true)
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Updater.installFailed("Підпис не збігається з установленою версією. Встанови APK вручну зі сторінки релізу")
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updater.installFailed("Бракує місця на телефоні")
            else -> Updater.installFailed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Не вдалося встановити")
        }
    }
}
