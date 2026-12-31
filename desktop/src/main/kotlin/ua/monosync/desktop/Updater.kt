package ua.monosync.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

class Release(val code: Int, val name: String, val url: String, val file: String, val size: Long, val sha256: String?, val page: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Latest : UpdateState
    class Available(val release: Release) : UpdateState
    class Busy(val release: Release, val progress: Float) : UpdateState
    class Failed(val message: String, val release: Release? = null) : UpdateState
}

/** How this copy got onto the computer; the update goes the same way. */
enum class Setup(val suffix: String) {
    MSI(".msi"), WIN_PORTABLE("-windows-portable.zip"), PACMAN(".pkg.tar.zst"), DEB("_amd64.deb"), LINUX_PORTABLE("-linux-x64.tar.gz")
}

fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

object Updater {
    @Serializable private class Asset(val name: String, val size: Long = 0, val browser_download_url: String, val digest: String? = null)
    @Serializable private class Entry(val tag_name: String, val draft: Boolean = false, val prerelease: Boolean = false, val html_url: String = "", val assets: List<Asset> = emptyList())

    internal var api = "https://api.github.com/repos/Lenny-Akumu/monosync/releases?per_page=60"
    private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val tag = Regex("""^desktop-v(\d+\.\d+\.(\d+))$""")

    /** Null when run from sources. */
    val versionName: String? = System.getProperty("monosync.version")
    val version: Int? = versionName?.substringAfterLast('.')?.toIntOrNull()

    private val windows = System.getProperty("os.name").lowercase().contains("win")
    private val root: File? = File(System.getProperty("java.home")).let { if (windows) it.parentFile else it.parentFile?.parentFile }
    private val exe: File? get() = root?.let { if (windows) File(it, "MonoSync.exe") else File(it, "bin/MonoSync") }?.takeIf { it.exists() }

    val setup: Setup? by lazy {
        val app = exe ?: return@lazy null
        if (windows) {
            val installed = listOf("LOCALAPPDATA", "ProgramFiles").mapNotNull(System::getenv).any { app.path.startsWith(it + "\\MonoSync\\", true) }
            if (installed) Setup.MSI else Setup.WIN_PORTABLE
        } else when {
            ok("pacman", "-Qo", app.path) -> Setup.PACMAN
            ok("dpkg", "-S", app.path) -> Setup.DEB
            else -> Setup.LINUX_PORTABLE
        }
    }

    private fun ok(vararg cmd: String) = runCatching {
        ProcessBuilder(*cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().run { waitFor(10, TimeUnit.SECONDS) && exitValue() == 0 }
    }.getOrDefault(false)

    fun latest(): Release? {
        val req = HttpRequest.newBuilder(URI(api)).header("Accept", "application/vnd.github+json").timeout(Duration.ofSeconds(30)).build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() != 200) error("HTTP ${res.statusCode()}")
        return pick(res.body(), setup)
    }

    internal fun pick(body: String, setup: Setup?): Release? = json.decodeFromString<List<Entry>>(body).filter { !it.draft && !it.prerelease }.mapNotNull { r ->
        val m = tag.find(r.tag_name) ?: return@mapNotNull null
        val a = r.assets.firstOrNull { setup != null && it.name.endsWith(setup.suffix) } ?: return@mapNotNull null
        Release(m.groupValues[2].toInt(), m.groupValues[1], a.browser_download_url, a.name, a.size, a.digest?.substringAfter("sha256:", "")?.ifEmpty { null }, r.html_url)
    }.maxByOrNull { it.code }

    private fun dir(): File {
        val base = if (windows) System.getenv("LOCALAPPDATA")?.let { File(it, "MonoSyncUpdate") }
        else (System.getenv("XDG_CACHE_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".cache")).let { File(it, "monosync") }
        return File(base ?: Store.root, "updates").apply { mkdirs() }
    }

    private const val STALL = 30_000_000_000L

    private fun download(r: Release, progress: (Float) -> Unit): File {
        val sha = r.sha256 ?: error("У релізі немає контрольної суми, онови вручну")
        dir().listFiles()?.forEach { it.deleteRecursively() }
        val out = File(dir(), File(r.file).name)
        val res = http.send(HttpRequest.newBuilder(URI(r.url)).timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofInputStream())
        if (res.statusCode() != 200) error("Не вдалося завантажити оновлення")
        val md = MessageDigest.getInstance("SHA-256")
        var done = 0L; var last = 0f
        val beat = java.util.concurrent.atomic.AtomicLong(System.nanoTime())
        var stalled = false
        res.body().use { input ->
            val guard = kotlin.concurrent.fixedRateTimer(daemon = true, period = 2000) {
                if (System.nanoTime() - beat.get() > STALL) { stalled = true; cancel(); runCatching { input.close() } }
            }
            try {
            out.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    beat.set(System.nanoTime())
                    o.write(buf, 0, n); md.update(buf, 0, n); done += n
                    val p = if (r.size > 0) (done.toFloat() / r.size).coerceAtMost(1f) else 0f
                    if (p - last >= 0.01f) { last = p; progress(p) }
                }
            }
            } catch (e: java.io.IOException) { if (!stalled) throw e } finally { guard.cancel() }
        }
        if (stalled) { out.delete(); error("Завантаження зупинилось, спробуй ще раз") }
        if (!hex(md.digest()).equals(sha, true)) { out.delete(); error("Файл пошкоджений, спробуй ще раз") }
        return out
    }

    /** The app starts again after this copy quits; false when run from sources. */
    fun restart(): Boolean {
        val app = exe ?: return false
        if (windows) powershell("", app) else relaunch(app)
        return true
    }

    /** Returns once the caller may quit: the new version is in place or a helper installs it after the exit. */
    fun install(r: Release, progress: (Float) -> Unit) {
        val app = exe ?: error("Ця копія не вміє оновлюватись")
        val how = setup ?: error("Ця копія не вміє оновлюватись")
        if ((how == Setup.WIN_PORTABLE || how == Setup.LINUX_PORTABLE) && !Files.isWritable(root!!.toPath())) error("Немає прав змінювати папку застосунку")
        val file = download(r, progress)
        progress(1f)
        when (how) {
            Setup.MSI -> powershell("Start-Process msiexec -ArgumentList ${q("/i \"${file.path}\" /passive /norestart")} -Wait", app)
            Setup.WIN_PORTABLE -> powershell(swapWindows(unzip(file)), app)
            Setup.LINUX_PORTABLE -> relaunch(app, swapLinux(untar(file)))
            Setup.PACMAN -> system(app, file, "pacman", "-U", "--noconfirm", file.path)
            Setup.DEB -> system(app, file, "apt-get", "install", "-y", file.path)
        }
    }

    // linux
    private fun s(v: String) = "'" + v.replace("'", "'\\''") + "'"

    /** With the launcher's own marker inherited, the new copy quits at once. */
    private fun clean(b: ProcessBuilder) = b.apply { environment().remove("_JPACKAGE_LAUNCHER") }

    private fun relaunch(app: File, before: String = ""): Process {
        val script = "while kill -0 ${ProcessHandle.current().pid()} 2>/dev/null; do sleep 0.3; done\n$before\nexec ${s(app.path)}"
        return clean(ProcessBuilder("/bin/sh", "-c", script)).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    }

    private fun system(app: File, file: File, vararg cmd: String) {
        // Started first: the package replaces the runtime this process spawns helpers from.
        val next = relaunch(app)
        val admin = if (System.getProperty("user.name") == "root") emptyList() else listOf("pkexec")
        val code = runCatching { ProcessBuilder(admin + cmd).redirectErrorStream(true).redirectOutput(File(dir(), "install.log")).start().waitFor() }.getOrDefault(-1)
        if (code != 0) {
            next.destroy()
            error("Не вдалося встановити. Команда для терміналу: sudo ${cmd.first()} ${if (cmd.first() == "pacman") "-U" else "install"} ${file.path}")
        }
    }

    private fun untar(file: File): File {
        val to = stage()
        if (!ok("tar", "-xzf", file.path, "-C", to.path)) error("Не вдалося розпакувати оновлення")
        return File(to, "MonoSync").takeIf { File(it, "bin/MonoSync").exists() } ?: error("Не вдалося розпакувати оновлення")
    }

    /** Next to the app, so that moving it into place is a rename. */
    private fun stage() = File(root, ".update").apply { deleteRecursively(); mkdirs() }

    private fun swapLinux(new: File): String {
        val old = File(root, ".old")
        return "rm -rf ${s(old.path)}; mkdir ${s(old.path)}\n" + new.list()!!.joinToString("\n") { n ->
            val here = s(File(root, n).path); val back = s(File(old, n).path)
            "[ -e $here ] && mv $here $back; mv ${s(File(new, n).path)} $here || mv $back $here"
        } + "\nrm -rf ${s(old.path)} ${s(File(root, ".update").path)}"
    }

    // windows
    private fun q(v: String) = "'" + v.replace("'", "''") + "'"

    private fun powershell(script: String, app: File) {
        // Encoded, so that a Cyrillic user name in the path survives any console code page.
        val full = "\$ProgressPreference='SilentlyContinue'\n" +
            "Get-Process | Where-Object { \$_.Path -and \$_.Path.StartsWith(${q(root!!.path + "\\")}) } | Wait-Process -Timeout 120 -ErrorAction SilentlyContinue\n" +
            "$script\nStart-Process ${q(app.path)}"
        clean(ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", Base64.getEncoder().encodeToString(full.toByteArray(Charsets.UTF_16LE))))
            .directory(dir()).redirectErrorStream(true).redirectOutput(File(dir(), "install.log")).start()
    }

    private fun unzip(file: File): File {
        val to = stage()
        ZipInputStream(file.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val f = File(to, e.name.replace('\\', '/'))
                if (!f.canonicalPath.startsWith(to.canonicalPath + File.separator)) error("Не вдалося розпакувати оновлення")
                if (e.isDirectory || e.name.endsWith("\\")) f.mkdirs() else { f.parentFile.mkdirs(); f.outputStream().use { z.copyTo(it) } }
            }
        }
        return File(to, "MonoSync").takeIf { File(it, "MonoSync.exe").exists() } ?: error("Не вдалося розпакувати оновлення")
    }

    private fun swapWindows(new: File): String {
        val old = File(root, ".old")
        return "Remove-Item -LiteralPath ${q(old.path)} -Recurse -Force -ErrorAction SilentlyContinue\nNew-Item -ItemType Directory -Force ${q(old.path)} | Out-Null\n" +
            new.list()!!.joinToString("\n") { n ->
                val here = q(File(root, n).path); val back = q(File(old, n).path)
                "if (Test-Path -LiteralPath $here) { Move-Item -LiteralPath $here $back }\n" +
                    "try { Move-Item -LiteralPath ${q(File(new, n).path)} $here -ErrorAction Stop } catch { Move-Item -LiteralPath $back $here }"
            } + "\nRemove-Item -LiteralPath ${q(old.path)},${q(File(root, ".update").path)} -Recurse -Force -ErrorAction SilentlyContinue"
    }
}

/** Updates the packaged app from a local server, to prove the whole way in CI. */
fun selfUpdate(url: String): Nothing {
    require(url.startsWith("http://127.0.0.1:")) { "local only" }
    Updater.api = url
    val code = runCatching {
        val r = Updater.latest() ?: error("no release")
        println("SELF UPDATE ${Updater.versionName} (${Updater.setup}) -> ${r.name}")
        check(r.code > Updater.version!!)
        Updater.install(r) {}
    }.onFailure { it.printStackTrace() }.isSuccess
    kotlin.system.exitProcess(if (code) 0 else 1)
}
