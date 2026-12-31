package ua.monosync.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

object I18n {
    var lang by mutableStateOf("uk")
        private set

    fun apply(choice: String) {
        lang = when (choice) {
            "uk", "en" -> choice
            else -> if (Locale.getDefault().language == "uk") "uk" else "en"
        }
        cache.clear()
    }

    private val dict: Map<String, String> by lazy {
        runCatching {
            val text = I18n::class.java.getResourceAsStream("/i18n/en.json")!!.bufferedReader().readText()
            (Json.parseToJsonElement(text) as JsonObject).mapValues { it.value.jsonPrimitive.content }
        }.getOrDefault(emptyMap())
    }

    private class Pat(val parts: List<String>, val out: String)

    private val patterns by lazy {
        dict.filterKeys { "{}" in it }.map { (k, v) -> Pat(k.split("{}"), v) }.sortedByDescending { it.parts.sumOf { p -> p.length } }
    }

    private val cache = HashMap<String, String>()

    fun tr(s: String): String {
        if (lang != "en" || s.none { it in '\u0400'..'\u04FF' }) return s
        return synchronized(cache) { cache.getOrPut(s) { runCatching { ua.monosync.core.Plural.english(translate(s)) }.getOrDefault(s) } }
    }

    private fun match(p: Pat, s: String): List<String>? {
        val first = p.parts.first()
        val last = p.parts.last()
        if (!s.startsWith(first) || !s.endsWith(last) || s.length < first.length + last.length) return null
        val end = s.length - last.length
        val out = ArrayList<String>()
        var pos = first.length
        for (i in 1 until p.parts.size - 1) {
            val at = s.indexOf(p.parts[i], pos + 1)
            if (at < 0 || at + p.parts[i].length > end) return null
            out += s.substring(pos, at)
            pos = at + p.parts[i].length
        }
        if (end <= pos) return null
        out += s.substring(pos, end)
        return out
    }

    private fun translate(s: String): String {
        dict[s]?.let { return it }
        for (p in patterns) {
            val g = match(p, s) ?: continue
            val o = p.out.split("{}")
            return buildString {
                o.forEachIndexed { i, part ->
                    append(part)
                    if (i < o.size - 1) append(tr(g.getOrElse(i) { "" }))
                }
            }
        }
        return s
    }

    val locale: Locale get() = if (lang == "en") Locale.UK else Locale.forLanguageTag("uk-UA")
}

fun tr(s: String) = I18n.tr(s)
