package ua.monosync.ai.device

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.system.Os
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.BuildConfig
import ua.monosync.app
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.DeviceAi
import ua.monosync.core.ai.NO_DEVICE_MODEL
import ua.monosync.core.ai.PhoneModelFile
import ua.monosync.core.ai.PhoneModels
import ua.monosync.data.Settings
import ua.monosync.sync.Notifier

/** The model that lives on the phone: its file, its state and what it runs on. */
class PhoneAi(private val context: Context, private val settings: Settings, private val scope: CoroutineScope) {
    enum class Phase { NONE, WAITING, LOADING, CHECKING, READY }

    enum class Unit(val title: String) { NPU("нейропроцесор"), GPU("відеоядро"), CPU("процесор") }

    data class State(val phase: Phase = Phase.NONE, val file: PhoneModelFile? = null, val done: Long = 0, val error: String? = null, val unit: Unit? = null, val testing: Boolean = false)

    private val dir = File(context.noBackupFilesDir, "models").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("phone_ai", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    private val memory = ActivityManager.MemoryInfo().also { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem
    private val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else ""

    /** Models for this phone, the best first. */
    val offers: List<PhoneModelFile> = if (BuildConfig.SMOKE) listOf(PhoneModels.TINY) else PhoneModels.forPhone(soc, memory, "arm64-v8a" in Build.SUPPORTED_ABIS)

    val model = PhoneModel { load() }

    internal fun ready(m: PhoneModelFile) = File(dir, m.id + ".litertlm")
    internal fun part(m: PhoneModelFile) = File(dir, m.id + ".part")

    init {
        DeviceAi.open = { if (_state.value.phase == Phase.READY) model.client() else throw AiException(NO_DEVICE_MODEL) }
        val own = PhoneModels.FILES.firstOrNull { ready(it).length() == it.size }
        val half = PhoneModels.FILES.firstOrNull { part(it).exists() }
        _state.value = when {
            own != null -> State(Phase.READY, own, own.size, unit = unit())
            half != null -> State(Phase.NONE, half, part(half).length())
            else -> State()
        }
        scope.launch {
            // Settings can come from another phone that had the model.
            if (own == null && settings.current().aiModels[DeviceAi.ID]?.isNotBlank() == true) settings.setAiModel(DeviceAi.ID, "")
            if (half != null && own == null) WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK).first().firstOrNull()?.takeIf { !it.state.isFinished }?.let { _state.update { s -> s.copy(phase = Phase.WAITING) } }
        }
        scope.launch {
            while (true) { delay(60_000); if (model.inMemory) model.unloadIfFree(IDLE) }
        }
    }

    private fun unit() = prefs.getString("unit", null)?.let { n -> Unit.entries.firstOrNull { it.name == n } }

    fun download(m: PhoneModelFile, metered: Boolean) {
        val free = dir.usableSpace + part(m).length()
        if (free < m.size + SPARE) { _state.update { it.copy(error = "Замало місця: потрібно ще ${gb(m.size + SPARE - free)}") }; return }
        PhoneModels.FILES.filter { it.id != m.id }.forEach { part(it).delete() }
        _state.value = State(Phase.WAITING, m, part(m).length())
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ModelWorker>().setInputData(workDataOf("id" to m.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (metered) NetworkType.CONNECTED else NetworkType.UNMETERED).build()).build(),
        )
    }

    fun pause() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        _state.update { if (it.phase == Phase.READY) it else it.copy(phase = Phase.NONE) }
    }

    fun delete() = scope.launch(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        _state.value = State()
        settings.setAiModel(DeviceAi.ID, "")
        model.unload()
        dir.listFiles()?.forEach { it.delete() }
        File(context.cacheDir, "litert").deleteRecursively()
        prefs.edit().clear().apply()
    }

    /** Asks the model something small, so that trouble shows here and not in the middle of a chat. */
    fun test() = scope.launch(Dispatchers.IO) { check() }

    private suspend fun check() {
        val file = _state.value.file ?: return
        _state.update { it.copy(testing = true, error = null) }
        val why = try {
            val said = model.client().chat("Answer in one word.", emptyList()).ask("2 + 2 = ?") { _, _ -> "" }
            Log.i(TAG, "self test on ${unit()}: $said")
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "self test failed", e)
            if (file.npu) "Нейропроцесор цього телефона не прийняв модель. Вибери звичайну, вона працює на відеоядрі" else (e as? AiException)?.message ?: "Модель не запустилась на цьому телефоні"
        }
        _state.update { if (it.file?.id == file.id) it.copy(testing = false, error = why) else it }
    }

    internal fun progress(phase: Phase, done: Long) = _state.update { it.copy(phase = phase, done = done, error = null) }

    internal fun failed(why: String) = _state.update { it.copy(phase = Phase.NONE, error = why) }

    internal suspend fun finished(m: PhoneModelFile) {
        model.unload()
        PhoneModels.FILES.filter { it.id != m.id }.forEach { ready(it).delete() }
        File(context.cacheDir, "litert").deleteRecursively()
        prefs.edit().clear().apply()
        _state.value = State(Phase.READY, m, m.size)
        settings.setAiModel(DeviceAi.ID, m.id)
        check()
    }

    private suspend fun load(): Loaded = withContext(Dispatchers.IO) {
        val m = _state.value.file?.takeIf { _state.value.phase == Phase.READY && ready(it).exists() } ?: throw AiException(NO_DEVICE_MODEL)
        strike()
        val cache = File(context.cacheDir, "litert").apply { mkdirs() }
        val libs = context.applicationInfo.nativeLibraryDir
        val order = if (m.npu) listOf(Unit.NPU) else if (BuildConfig.SMOKE) listOf(Unit.CPU) else listOf(Unit.GPU, Unit.CPU)
        var last: Throwable? = null
        for (u in order) {
            if (prefs.getInt("bad_$u", 0) >= STRIKES) continue
            // Stays on disk if the driver takes the whole app down.
            prefs.edit().putString("trying", u.name).commit()
            try {
                if (u == Unit.NPU) { Os.setenv("LD_LIBRARY_PATH", libs, true); Os.setenv("ADSP_LIBRARY_PATH", libs, true) }
                val cpu = Backend.CPU(4)
                fun engine(eyes: Backend?) = Engine(
                    EngineConfig(
                        ready(m).path, when (u) { Unit.NPU -> Backend.NPU(libs); Unit.GPU -> Backend.GPU(); Unit.CPU -> cpu },
                        visionBackend = eyes, maxNumTokens = m.context, cacheDir = cache.path,
                    ),
                ).also { e -> try { e.initialize() } catch (t: Throwable) { runCatching { e.close() }; throw t } }
                val e = if (!m.photos) engine(null) else try { engine(if (u == Unit.CPU) cpu else Backend.GPU()) } catch (t: Exception) { if (u == Unit.CPU) throw t; engine(cpu) }
                prefs.edit().remove("trying").remove("bad_$u").putString("unit", u.name).commit()
                _state.update { it.copy(unit = u) }
                return@withContext Loaded(e, m.context, m.photos)
            } catch (t: Throwable) {
                Log.w(TAG, "$u did not start", t)
                prefs.edit().remove("trying").commit()
                last = t
            }
        }
        throw AiException(if (last is OutOfMemoryError) "Не вистачило пам'яті для ШІ. Закрий інші застосунки й спробуй ще раз" else "Модель не запустилась на цьому телефоні")
    }

    /** The last start ended with a crash inside this backend. */
    private fun strike() {
        val u = prefs.getString("trying", null) ?: return
        val calm = Build.VERSION.SDK_INT >= 30 && (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull()?.reason in
            setOf(ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED, ApplicationExitInfo.REASON_EXIT_SELF, ApplicationExitInfo.REASON_PERMISSION_CHANGE)
        prefs.edit().remove("trying").apply { if (!calm) putInt("bad_$u", prefs.getInt("bad_$u", 0) + 1) }.commit()
    }

    companion object {
        const val WORK = "phone-model"
        private const val TAG = "monosync"
        private const val IDLE = 4 * 60_000L
        private const val STRIKES = 1
        private const val SPARE = 700_000_000L

        fun gb(bytes: Long) = ua.monosync.i18n.tr("%.1f ГБ").format(ua.monosync.i18n.L10n.locale, bytes / 1e9)
    }
}

/** Downloads the model in the background; continues from where it stopped. */
class ModelWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ai = applicationContext.app.phoneAi
        val m = PhoneModels.byId(inputData.getString("id").orEmpty()) ?: return@withContext Result.failure()
        val part = ai.part(m)
        try {
            runCatching { setForeground(Notifier.modelProgress(applicationContext, 0)) }
            if (part.length() > m.size) part.delete()
            if (part.length() < m.size) fetch(ai, m, part)
            ai.progress(PhoneAi.Phase.CHECKING, m.size)
            if (sha256(part) != m.sha256) {
                part.delete()
                ai.failed("Файл моделі пошкоджено, завантаж ще раз")
                return@withContext Result.failure()
            }
            if (!part.renameTo(ai.ready(m))) throw IOException("rename")
            ai.finished(m)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w("monosync", "model download", e)
            if (runAttemptCount < 8) { ai.progress(PhoneAi.Phase.WAITING, part.length()); Result.retry() }
            else { ai.failed("Завантаження зупинилось. Натисни ще раз, воно продовжиться з того ж місця"); Result.failure() }
        }
    }

    private suspend fun fetch(ai: PhoneAi, m: PhoneModelFile, part: File) {
        val from = part.length()
        val c = URL(m.url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
        try {
            val code = c.responseCode
            if (code != 200 && code != 206) throw IOException("http $code")
            RandomAccessFile(part, "rw").use { out ->
                var done = if (code == 206) from else 0L
                out.setLength(done); out.seek(done)
                val buf = ByteArray(1 shl 18)
                var shown = 0L; var pct = -1
                ai.progress(PhoneAi.Phase.LOADING, done)
                c.inputStream.use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (done > m.size) throw IOException("too long")
                        val now = System.currentTimeMillis()
                        if (now - shown > 400) {
                            shown = now; ai.progress(PhoneAi.Phase.LOADING, done)
                            (done * 100 / m.size).toInt().let { if (it != pct) { pct = it; runCatching { setForeground(Notifier.modelProgress(applicationContext, it)) } } }
                        }
                    }
                }
                if (done < m.size) throw IOException("cut")
            }
        } finally {
            c.disconnect()
        }
    }

    private suspend fun sha256(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 20)
        f.inputStream().use { while (true) { currentCoroutineContext().ensureActive(); val n = it.read(buf); if (n < 0) break; d.update(buf, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}
