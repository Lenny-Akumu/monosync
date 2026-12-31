package ua.monosync.i18n

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

object L10n {
    const val SYSTEM = "system"
    const val UK = "uk"
    const val EN = "en"

    private var prefs: SharedPreferences? = null
    private var app: Context? = null
    var choice by mutableStateOf(SYSTEM)
        private set

    val lang: String get() = if (choice == SYSTEM) systemLang() else choice
    val en: Boolean get() = lang == EN
    val locale: Locale get() = if (en) Locale.UK else Locale.forLanguageTag("uk-UA")

    fun systemLang(): String = if (Locale.getDefault().language in setOf("uk")) UK else EN

    fun init(context: Context) {
        app = context.applicationContext
        prefs = context.getSharedPreferences("l10n", Context.MODE_PRIVATE)
        choice = prefs?.getString("lang", SYSTEM) ?: SYSTEM
    }

    fun set(value: String) {
        prefs?.edit()?.putString("lang", value)?.commit()
        synchronized(cache) { cache.clear() }
        choice = value
    }

    private class Pattern(val parts: List<String>, val out: String) {
        fun match(s: String): List<String>? {
            val first = parts.first()
            val last = parts.last()
            if (!s.startsWith(first) || s.length < first.length + last.length + parts.size - 1) return null
            val end = s.length - last.length
            if (!s.endsWith(last)) return null
            val groups = ArrayList<String>(parts.size - 1)
            var pos = first.length
            for (i in 1 until parts.size - 1) {
                val at = s.indexOf(parts[i], pos + 1)
                if (at < 0 || at > end) return null
                groups += s.substring(pos, at)
                pos = at + parts[i].length
            }
            if (end <= pos) return null
            groups += s.substring(pos, end)
            return groups
        }
    }

    private val dict: Map<String, String> by lazy {
        runCatching {
            val text = app!!.assets.open("en.json").bufferedReader().use { it.readText() }
            val o = org.json.JSONObject(text)
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
    }
    private val patterns: List<Pattern> by lazy {
        dict.filterKeys { "{}" in it && it != "{}" }.entries
            .sortedByDescending { it.key.replace("{}", "").length }
            .map { (k, v) -> Pattern(k.split("{}"), v) }
    }
    private val fragments: List<Pair<String, String>> by lazy {
        dict.filter { (k, _) -> "{}" !in k && (k.length >= 12 || (k.length >= 5 && (k.first().isWhitespace() || k.last().isWhitespace()))) }
            .entries.sortedByDescending { it.key.length }.map { it.key to it.value }
    }
    private val cache = HashMap<String, String>()
    private fun hasCyrillic(s: String) = s.any { it in '\u0400'..'\u04FF' }

    fun tr(s: String): String = try {
        trOrThrow(s)
    } catch (e: Throwable) {
        s
    }

    private fun trOrThrow(s: String): String {
        if (!en || s.isEmpty() || !hasCyrillic(s)) return s
        synchronized(cache) { cache[s]?.let { return it } }
        val out = ua.monosync.core.Plural.english(translate(s))
        synchronized(cache) {
            if (cache.size > 3000) cache.clear()
            cache[s] = out
        }
        return out
    }

    private fun translate(s: String): String {
        dict[s]?.let { return it }
        val trimmed = s.trim()
        if (trimmed != s) dict[trimmed]?.let { return s.replace(trimmed, it) }
        for (p in patterns) {
            val g = p.match(s) ?: continue
            val sb = StringBuilder()
            val outParts = p.out.split("{}")
            outParts.forEachIndexed { i, part ->
                sb.append(part)
                if (i < outParts.size - 1) sb.append(tr(g.getOrElse(i) { "" }))
            }
            return sb.toString()
        }
        var r = s
        for ((k, v) in fragments) if (k in r) r = r.replace(k, v)
        return r
    }
}

fun tr(s: String) = L10n.tr(s)
