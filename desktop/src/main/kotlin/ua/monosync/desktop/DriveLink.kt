package ua.monosync.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ua.monosync.core.sync.*
import java.util.Properties

/** The Google client this build came with, if any. */
private val builtIn: Pair<String, String>? by lazy {
    val p = Properties()
    DriveLink::class.java.getResourceAsStream("/drive.properties")?.use(p::load)
    val id = p.getProperty("id").orEmpty(); val secret = p.getProperty("secret").orEmpty()
    if (id.isBlank() || secret.isBlank()) null else id to secret
}

/** Keeps this PC and the file in Google Drive the same. */
class DriveLink(private val state: AppState, private val scope: CoroutineScope, private val side: CloudSide, private val rev: () -> String, private val disk: (DriveKey) -> CloudDisk = ::DriveStore) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** The page to open while Google waits for an answer. */
    var waiting by mutableStateOf<String?>(null)
        private set
    val ready get() = builtIn != null
    private val mutex = Mutex()
    private var login: DriveLogin? = null
    private var engine: Pair<DriveKey, CloudSync>? = null
    private var known: String? = null

    fun signIn() {
        val (id, secret) = builtIn ?: (state.prefs.driveId.trim() to state.prefs.driveSecret.trim())
        if (id.isBlank() || secret.isBlank()) { error = "Встав Client ID і секрет"; return }
        stop()
        error = null
        scope.launch(Dispatchers.IO) {
            val l = runCatching { DriveLogin(id, secret) }.getOrElse { error = driveProblem(it); return@launch }
            login = l
            waiting = l.url
            openUrl(l.url)
            val res = runCatching {
                l.await { ok -> "<!doctype html><meta charset=utf-8><title>monosync</title><body style='font:18px system-ui;display:grid;place-items:center;height:90vh'><p>" + tr(if (ok) "Готово, можна повертатись у monosync" else "Вхід скасовано") }
            }
            l.close()
            if (login !== l) return@launch
            login = null; waiting = null
            res.onSuccess { accept(it); run(true) }.onFailure { error = driveProblem(it) }
        }
    }

    fun stop() { login?.close(); login = null; waiting = null }

    /** A key from this PC or from the phone, whichever is newer. */
    fun accept(k: DriveKey) {
        if (k.at <= state.prefs.driveAt) return
        error = null
        state.updatePrefs { it.copy(drive = k, driveAt = k.at, driveSeen = 0) }
    }

    fun leave() {
        stop()
        error = null; engine = null; known = null
        state.updatePrefs { it.copy(drive = null, driveSeen = 0) }
        Store.save(CloudState())
    }

    fun syncNow() = scope.launch(Dispatchers.IO) { run(true) }

    suspend fun run(force: Boolean = false): Boolean = mutex.withLock {
        val key = state.prefs.drive ?: return false
        if (state.prefs.demo) return false
        val sync = engine?.takeIf { it.first == key }?.second ?: CloudSync(disk(key), side, Pictures.box).also { it.state = Store.loadCloud(); engine = key to it }
        val now = rev()
        val dirty = force || now != known
        if (dirty) busy = true
        try {
            val n = sync.run(dirty) { if (state.prefs.drive == key) Store.save(it) }
            // Edits made meanwhile are left for the next round.
            known = if (n == 0) now else null
            error = null
            if (state.prefs.drive == key && (dirty || n > 0 || System.currentTimeMillis() - state.prefs.driveSeen > 60_000)) state.updatePrefs { it.copy(driveSeen = System.currentTimeMillis()) }
            true
        } catch (e: Exception) {
            error = driveProblem(e)
            false
        } finally {
            busy = false
        }
    }

    /** Checks the cloud every ten seconds and sends own changes a moment after they are made. */
    fun follow() = scope.launch(Dispatchers.IO) {
        while (true) {
            val ok = state.prefs.drive == null || run()
            for (i in 0 until if (ok) 5 else 30) {
                delay(2_000)
                if (ok && state.prefs.drive != null && rev() != known) break
            }
        }
    }
}

fun openUrl(url: String) {
    val os = System.getProperty("os.name").lowercase()
    val cmd = if ("win" in os) listOf("rundll32", "url.dll,FileProtocolHandler", url) else listOf(if ("mac" in os) "open" else "xdg-open", url)
    runCatching { ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }
}

@Composable
fun DrivePanel(state: AppState) {
    val p = LocalPal.current
    val d = state.drive
    val key = state.prefs.drive
    val clip = LocalClipboardManager.current
    Panel(Modifier.fillMaxWidth()) {
        T("Google Drive", weight = FontWeight.SemiBold)
        T(
            when {
                key == null -> "Дані лежатимуть у прихованій папці monosync на твоєму Google Drive, а зміни самі з'являтимуться на інших пристроях, навіть у різних мережах. Телефон отримає доступ сам, коли відсканує код з ПК."
                state.prefs.driveSeen > 0 -> "Під'єднано ${key.who}. Остання синхронізація: ${timeOf(state.prefs.driveSeen)}"
                else -> "Під'єднано ${key.who}"
            },
            color = p.sub, size = 13.sp, maxLines = 4, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
        if (key == null && !d.ready && d.waiting == null) Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Input(state.prefs.driveId, { v -> state.updatePrefs { it.copy(driveId = v.trim()) } }, "Client ID", Modifier.fillMaxWidth())
            Input(state.prefs.driveSecret, { v -> state.updatePrefs { it.copy(driveSecret = v.trim()) } }, "Client secret", Modifier.fillMaxWidth(), hidden = true)
            T("Google Cloud Console → Google Auth Platform → Clients → тип Desktop app. У тому ж проєкті ввімкни Google Drive API.", color = p.sub, size = 12.sp, maxLines = 3)
        }
        d.error?.let { T(it, color = p.bad, size = 13.sp, maxLines = 3, modifier = Modifier.padding(bottom = 12.dp)) }
        if (d.waiting != null) {
            T("Увійди в Google у браузері, який щойно відкрився", size = 13.sp, maxLines = 2)
            T("Google пише redirect_uri_mismatch? Значить, у твого клієнта тип Web application. Створи новий клієнт із типом Desktop app і встав його ID та секрет.", color = p.sub, size = 12.sp, maxLines = 4, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        }
        SyncLine(d.busy, null, Modifier.padding(bottom = 12.dp).fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val url = d.waiting
            when {
                url != null -> {
                    Btn("Копіювати посилання", { clip.setText(AnnotatedString(url)) }, icon = Icons.Rounded.ContentCopy)
                    Btn("Скасувати", { d.stop() })
                }
                key == null -> Btn("Під'єднати Google Drive", { d.signIn() }, primary = true, icon = Icons.Rounded.CloudSync)
                else -> {
                    Btn(if (d.busy) "Синхронізую…" else "Синхронізувати", { d.syncNow() }, icon = Icons.Rounded.Sync, spin = d.busy)
                    if (d.error != null) Btn("Увійти знову", { d.signIn() })
                    Btn("Від'єднати", { d.leave() })
                }
            }
        }
    }
}
