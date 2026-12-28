package ua.monosync.core.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs
import kotlin.math.roundToLong

/** A chat answer split into parts the app can draw. */
sealed interface Part {
    data class Heading(val text: String) : Part
    data class Text(val text: String) : Part
    data class Item(val text: String, val mark: String?, val level: Int = 0) : Part
    data class Tip(val text: String) : Part
    data class Table(val head: List<String>, val rows: List<List<String>>) : Part
    data class Stats(val items: List<Stat>) : Part
    data class Chart(val type: Type, val title: String?, val unit: String, val points: List<Point>) : Part {
        enum class Type { BARS, DONUT, LINE, PROGRESS }
    }

    /** Buttons of the app, next to the account they are about. */
    data class Buttons(val account: String?, val items: List<AppAction>) : Part

    data class Stat(val label: String, val value: String, val note: String?)
    data class Point(val label: String, val value: Double, val max: Double? = null)
}

data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false)

object Answer {
    private val heading = Regex("""^#{1,6}\s+(.+?)\s*#*$""")
    private val bullet = Regex("""^(\s*)[-*•]\s+(.+)$""")
    private val number = Regex("""^(\s*)(\d{1,2})[.)]\s+(.+)$""")
    private val divider = Regex("""^\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?$""")
    private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
    private val inline = Regex("""\*\*(.+?)\*\*|`([^`]+)`|(?<![\p{L}\d*])\*(?=\S)([^*]+?)(?<=\S)\*(?![\p{L}\d*])""")

    fun parse(text: String): List<Part> {
        val out = mutableListOf<Part>()
        val para = mutableListOf<String>()
        fun flush() { if (para.isNotEmpty()) out += Part.Text(para.joinToString("\n")); para.clear() }
        val lines = text.replace("\r", "").lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i++].trimEnd()
            val t = line.trim()
            if (t.startsWith("```")) {
                flush()
                val body = mutableListOf<String>()
                while (i < lines.size && !lines[i].trim().startsWith("```")) body += lines[i++]
                i++
                val code = body.joinToString("\n").trim()
                if (code.startsWith("{")) block(code)?.let { out += it } else if (code.isNotEmpty()) out += Part.Text(code)
                continue
            }
            if (t.isEmpty() || rule.matches(t)) { flush(); continue }
            if ('|' in t && i < lines.size && '|' in lines[i] && divider.matches(lines[i].trim())) {
                flush(); i++
                val head = cells(t)
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && '|' in lines[i]) rows += cells(lines[i++]).let { r -> List(head.size) { r.getOrElse(it) { "" } } }
                out += Part.Table(head, rows)
                continue
            }
            val part = heading.find(t)?.let { Part.Heading(it.groupValues[1].replace("**", "")) }
                ?: bullet.find(line)?.let { Part.Item(it.groupValues[2], null, level(it.groupValues[1])) }
                ?: number.find(line)?.let { Part.Item(it.groupValues[3], it.groupValues[2], level(it.groupValues[1])) }
                ?: if (t.startsWith(">")) Part.Tip(t.trimStart('>', ' ')) else null
            if (part == null) { para += t; continue }
            flush()
            val last = out.lastOrNull()
            if (part is Part.Tip && last is Part.Tip) out[out.lastIndex] = Part.Tip(last.text + "\n" + part.text) else out += part
        }
        flush()
        return tidy(out)
    }

    private val pair = Regex("""^(.{1,60}?)\s*[:—–-]\s+[−-]?(\d[\d\s\u00A0\u202F]*(?:[.,]\d{1,2})?)\s*[^\s\d]{0,4}(?:\s*\(\d+(?:[.,]\d+)?\s*%\))?[.;,]?$""")
    private val amount = Regex("""^[−-]?(\d[\d\s\u00A0\u202F]*(?:[.,]\d{1,2})?)\s*[^\s\d]{0,4}$""")

    /** Leaves out lists, tables and titles that say the same as the chart next to them. */
    private fun tidy(parts: List<Part>): List<Part> {
        val out = parts.toMutableList()
        fun value(s: String?) = s?.filter { it.isDigit() || it in ".," }?.replace(',', '.')?.toDoubleOrNull()
        fun same(values: List<Double?>, c: Part.Chart) = values.size > 1 && values.all { v -> v != null && c.points.any { abs(abs(it.value) - v) < 1 } }
        fun repeats(from: Int, to: Int, c: Part.Chart): Boolean {
            val run = out.subList(from, to)
            (run.singleOrNull() as? Part.Table)?.let { t -> return t.head.size == 2 && same(t.rows.map { value(amount.find(plain(it[1]))?.groupValues?.get(1)) }, c) }
            return run.all { it is Part.Item } && same(run.map { value(pair.find(plain((it as Part.Item).text))?.groupValues?.get(2)) }, c)
        }
        var i = 0
        while (i < out.size) {
            val c = out[i] as? Part.Chart
            if (c == null) { i++; continue }
            var from = i
            while (from > 0 && out[from - 1] is Part.Item) from--
            if (from == i && out.getOrNull(i - 1) is Part.Table) from--
            if (from < i && repeats(from, i, c)) { out.subList(from, i).clear(); i = from }
            var to = i + 1
            while (out.getOrNull(to) is Part.Item) to++
            if (to == i + 1 && out.getOrNull(to) is Part.Table) to++
            if (to > i + 1 && repeats(i + 1, to, c)) out.subList(i + 1, to).clear()
            val head = out.getOrNull(i - 1) as? Part.Heading
            if (head != null && c.title != null && words(head.text) == words(c.title)) out[i] = c.copy(title = null)
            i++
        }
        return out
    }

    private fun plain(s: String) = s.replace("**", "").replace("`", "").trim()
    private fun words(s: String) = s.lowercase().split(Regex("""[^\p{L}\d]+""")).filter { it.length > 2 }.toSet()

    fun spans(text: String): List<Span> = buildList {
        var at = 0
        inline.findAll(text).forEach { m ->
            if (m.range.first > at) add(Span(text.substring(at, m.range.first)))
            val (bold, code, italic) = m.destructured
            add(if (bold.isNotEmpty()) Span(bold, bold = true) else if (code.isNotEmpty()) Span(code, bold = true) else Span(italic, italic = true))
            at = m.range.last + 1
        }
        if (at < text.length) add(Span(text.substring(at)))
    }

    fun amount(v: Double, unit: String = ""): String {
        val cents = (abs(v) * 100).roundToLong()
        val whole = if (cents >= 100_00) (cents + 50) / 100 else cents / 100
        val rest = if (cents >= 100_00) 0 else cents % 100
        val digits = whole.toString().reversed().chunked(3).joinToString("\u00A0").reversed()
        return (if (v < 0 && cents > 0) "−" else "") + digits + (if (rest > 0) "," + rest.toString().padStart(2, '0').trimEnd('0') else "") +
            (if (unit.isEmpty()) "" else if (unit == "%") "%" else "\u00A0$unit")
    }

    private fun level(indent: String) = if (indent.replace("\t", "  ").length >= 2) 1 else 0
    private fun cells(row: String) = row.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

    private fun block(code: String): Part? {
        val o = runCatching { Json.parseToJsonElement(code) as JsonObject }.getOrNull() ?: return null
        o.arr("buttons")?.let { list ->
            val card = o.str("card")?.trim()?.takeIf { it.isNotEmpty() }
            val all = list.mapNotNull { b -> (b as? JsonObject)?.let { AppAction.of(it, card) } }.take(7)
            return Part.Buttons(card, all).takeIf { all.isNotEmpty() || card != null }
        }
        val items = o.arr("items").orEmpty().mapNotNull { it as? JsonObject }
        val type = o.str("type")?.trim()?.lowercase()
        if (type == "stats") {
            return Part.Stats(items.mapNotNull { s -> Part.Stat(s.str("label") ?: return@mapNotNull null, s.str("value") ?: return@mapNotNull null, s.str("note")?.takeIf { it.isNotBlank() }) }.take(6)).takeIf { it.items.isNotEmpty() }
        }
        val kind = when (type) {
            "bars", "bar" -> Part.Chart.Type.BARS
            "donut", "pie" -> Part.Chart.Type.DONUT
            "line" -> Part.Chart.Type.LINE
            "progress" -> Part.Chart.Type.PROGRESS
            else -> return null
        }
        var points = items.mapNotNull { p -> Part.Point(p.str("label").orEmpty().trim(), num(p.str("value")) ?: return@mapNotNull null, num(p.str("max"))?.takeIf { it > 0 }) }
        if (kind == Part.Chart.Type.DONUT) {
            points = points.filter { it.value > 0 }.sortedByDescending { it.value }
            if (points.size > 7) points = points.take(6) + Part.Point("…", points.drop(6).sumOf { it.value })
        }
        points = if (kind == Part.Chart.Type.LINE) points.take(62) else points.take(12)
        if (points.isEmpty() || kind == Part.Chart.Type.LINE && points.size < 2) return null
        return Part.Chart(kind, o.str("title")?.takeIf { it.isNotBlank() }, o.str("unit").orEmpty().trim(), points)
    }

    private fun num(s: String?): Double? = s?.filter { it.isDigit() || it in ".,-−" }?.replace('−', '-')?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }
}
