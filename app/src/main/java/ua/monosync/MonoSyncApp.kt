package ua.monosync

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ua.monosync.data.NotionSync
import ua.monosync.data.PcSync
import ua.monosync.data.Repository
import ua.monosync.data.Secrets
import ua.monosync.data.Settings
import ua.monosync.data.db.AppDatabase
import ua.monosync.sync.Notifier
import ua.monosync.sync.SyncScheduler
import ua.monosync.update.UpdateWorker

/** Little memory: a phone with 3 GB or less. */
var weak = false
    private set

class MonoSyncApp : ua.monosync.data.WorldApp(), coil.ImageLoaderFactory {
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(if (weak) 0.08 else 0.15).build() }
        .allowRgb565(weak)
        .components {
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory())
            else add(coil.decode.GifDecoder.Factory())
        }
        .crossfade(!weak)
        .build()

    lateinit var repo: Repository
        private set
    lateinit var notion: NotionSync
        private set
    lateinit var pc: PcSync
        private set
    lateinit var drive: ua.monosync.data.DriveSync
        private set
    lateinit var phoneAi: ua.monosync.ai.device.PhoneAi
        private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) { pc.rest(); drive.rest() }
        if (level >= TRIM_MEMORY_BACKGROUND) scope.launch(Dispatchers.IO) { phoneAi.model.unloadIfFree() }
    }

    override fun onCreate() {
        super.onCreate()
        ua.monosync.guard.Crash.watch(this)
        ua.monosync.i18n.L10n.init(this)
        ua.monosync.guard.Guard.init(this)
        ua.monosync.common.decodePicture = { b -> ua.monosync.ui.components.decodeAndroid(b) }
        weak = getSystemService(android.app.ActivityManager::class.java).let { m -> m.isLowRamDevice || android.app.ActivityManager.MemoryInfo().also(m::getMemoryInfo).totalMem < 3_300_000_000L }
        ua.monosync.common.Lite.on = weak
        repo = Repository(this, AppDatabase.create(this), Settings(this), Secrets(this))
        phoneAi = ua.monosync.ai.device.PhoneAi(this, repo.settings, scope)
        repo.sorter.watch(scope)
        repo.sorter.watchLogos(scope)
        notion = NotionSync(repo)
        pc = PcSync(this, repo).also { it.watch(scope) }
        drive = ua.monosync.data.DriveSync(this, repo, pc).also { it.watch(scope) }
        Notifier.createChannels(this)
        scope.launch {
            if (ua.monosync.data.World.justMoved(baseContext)) runCatching { ua.monosync.widget.redrawAll(this@MonoSyncApp) }
            runCatching { ua.monosync.sync.takeWaiting(this@MonoSyncApp) }
        }
        scope.launch { repo.keepCash() }
        scope.launch(Dispatchers.Default) { repo.keepExtra() }
        scope.launch { repo.settings.flow.map { it.lite }.distinctUntilChanged().collect { ua.monosync.common.Lite.on = it } }
        scope.launch {
            repo.ensureLocalCategories()
            kotlinx.coroutines.delay(5_000)
            runCatching { repo.refreshSubscriptions() }
            SyncScheduler.schedulePeriodic(this@MonoSyncApp)
            UpdateWorker.schedule(this@MonoSyncApp)
            ua.monosync.sync.WeekWorker.plan(this@MonoSyncApp)
        }
    }
}

val Context.app: MonoSyncApp get() = applicationContext as MonoSyncApp
