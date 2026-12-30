package ua.monosync.core

import java.net.URLEncoder

/** A bug report for GitHub Issues without personal data. */
object BugReport {
    private const val NEW = "https://github.com/Lenny-Akumu/monosync/issues/new"
    private const val LIMIT = 6500
    private val mail = Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+")
    private val query = Regex("(https?://[^\\s?]+)\\?\\S+")
    private val key = Regex("(?=[\\w-]*\\d)(?=[\\w-]*[A-Za-z])[\\w-]{20,}")
    private val digits = Regex("\\d(?:[\\d* ]{2,}\\d)")

    fun clean(s: String): String = Veil.text(s.replace(mail, "<email>").replace(query, "$1").replace(key, "<key>")).replace(digits, "#")

    /** Lines of the code stay, words of the error are cleaned. */
    fun trace(s: String): String = s.lines().joinToString("\n") { l ->
        if (l.trimStart().startsWith("at ") || l.trimStart().startsWith("... ")) l.trim().prependIndent("  ") else clean(l)
    }.trim()

    fun body(what: String, app: String, device: String, errors: List<String>, crash: String?): String = buildString {
        append(what.trim().ifBlank { "—" }).append("\n\n")
        append("**monosync** ").append(app).append("\n**").append("Device").append("** ").append(device).append('\n')
        if (errors.isNotEmpty()) errors.distinct().take(8).joinTo(this, "\n", "\n**Errors**\n```\n", "\n```\n") { clean(it).take(300) }
        crash?.let { append("\n**Crash**\n```\n").append(trace(it).take(2500)).append("\n```\n") }
    }

    fun title(what: String): String = clean(what.trim().lineSequence().firstOrNull().orEmpty()).take(80).ifBlank { "Bug" }

    fun url(what: String, body: String): String {
        fun code(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        var text = body
        var out = code(text)
        while (out.length > LIMIT) {
            text = text.dropLast((text.length / 12).coerceAtLeast(20)).dropLastWhile { it.isHighSurrogate() }
            out = code("$text\n…" + if (Regex("```").findAll(text).count() % 2 == 1) "\n```" else "")
        }
        return "$NEW?title=${code(title(what))}&body=$out"
    }
}
