package ua.monosync.desktop

import androidx.compose.ui.graphics.Color
import java.io.File
import java.util.concurrent.TimeUnit

/** The accent colour chosen in Windows, GNOME or KDE; null when the system does not tell it. */
fun systemAccent(): Color? = runCatching { if (System.getProperty("os.name").lowercase().contains("win")) windows() else portal() ?: kde() }.getOrNull()

internal fun windowsAccent(out: String): Color? = Regex("AccentColor\\s+REG_DWORD\\s+0x([0-9a-fA-F]+)").find(out)?.groupValues?.get(1)?.toLongOrNull(16)
    ?.let { v -> Color((v and 0xFF).toInt(), (v shr 8 and 0xFF).toInt(), (v shr 16 and 0xFF).toInt()) }

internal fun portalAccent(out: String): Color? = Regex("\\(\\s*(-?[\\d.eE+-]+),\\s*(-?[\\d.eE+-]+),\\s*(-?[\\d.eE+-]+)\\s*\\)").find(out)?.groupValues?.drop(1)?.mapNotNull { it.toFloatOrNull() }
    ?.takeIf { l -> l.size == 3 && l.all { it in 0f..1f } }?.let { Color(it[0], it[1], it[2]) }

internal fun kdeAccent(text: String): Color? {
    var section = ""
    val found = HashMap<String, Color>()
    text.lines().forEach { l ->
        if (l.startsWith("[")) section = l.trim()
        val v = l.substringAfter('=', "").split(',').mapNotNull { it.trim().toIntOrNull() }
        if (v.size >= 3 && v.all { it in 0..255 }) found[section + l.substringBefore('=').trim()] = Color(v[0], v[1], v[2])
    }
    return found["[General]AccentColor"] ?: found["[Colors:Selection]BackgroundNormal"]
}

private fun windows() = windowsAccent(run("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\DWM", "/v", "AccentColor"))

private fun portal() = portalAccent(
    run("gdbus", "call", "--session", "--timeout", "2", "--dest", "org.freedesktop.portal.Desktop", "--object-path", "/org/freedesktop/portal/desktop", "--method", "org.freedesktop.portal.Settings.Read", "org.freedesktop.appearance", "accent-color"),
)

private fun kde() = File(System.getenv("XDG_CONFIG_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".config"), "kdeglobals").takeIf { it.exists() }?.let { kdeAccent(it.readText()) }

private fun run(vararg cmd: String): String = runCatching {
    val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
    if (!p.waitFor(3, TimeUnit.SECONDS)) { p.destroyForcibly(); return "" }
    p.inputStream.bufferedReader().readText()
}.getOrDefault("")
