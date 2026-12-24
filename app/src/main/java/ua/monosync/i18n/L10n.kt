package ua.monosync.i18n

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        prefs?.edit()?.putString("lang", value)?.apply()
        choice = value
        cache.clear()
    }

    private class Pattern(val rx: Regex, val out: String)

    private val dict: Map<String, String> by lazy {
        runCatching {
            val text = app!!.assets.open("en.json").bufferedReader().use { it.readText() }
            (Json.parseToJsonElement(text) as JsonObject).mapValues { it.value.jsonPrimitive.content }
        }.getOrDefault(emptyMap())
    }
    private val patterns: List<Pattern> by lazy {
        dict.filterKeys { "{}" in it && it != "{}" }.entries
            .sortedByDescending { it.key.replace("{}", "").length }
            .map { (k, v) -> Pattern(Regex("^" + k.split("{}").joinToString("(.+?)") { Regex.escape(it) } + "$", RegexOption.DOT_MATCHES_ALL), v) }
    }
    private val fragments: List<Pair<String, String>> by lazy {
        dict.filter { (k, _) -> "{}" !in k && (k.length >= 12 || (k.length >= 5 && (k.first().isWhitespace() || k.last().isWhitespace()))) }
            .entries.sortedByDescending { it.key.length }.map { it.key to it.value }
    }
    private val cache = HashMap<String, String>()
    private val cyr = Regex("[А-Яа-яІіЇїЄєҐґ]")

    fun tr(s: String): String {
        if (!en || s.isEmpty() || !cyr.containsMatchIn(s)) return s
        synchronized(cache) { cache[s]?.let { return it } }
        val out = translate(s)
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
            val m = p.rx.matchEntire(s) ?: continue
            var i = 0
            return Regex("\\{}").replace(p.out) { _ -> tr(m.groupValues.getOrElse(++i) { "" }).replace("$", "\\$") }
        }
        var r = s
        for ((k, v) in fragments) if (k in r) r = r.replace(k, v)
        return r
    }
}

fun tr(s: String) = L10n.tr(s)
