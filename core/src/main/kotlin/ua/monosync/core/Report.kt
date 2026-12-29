package ua.monosync.core

import ua.monosync.core.ai.AiTx
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReportSum(val currency: Currency, val spent: Long, val got: Long, val cats: List<Pair<String, Long>>, val months: List<Triple<YearMonth, Long, Long>>)

/** Operations of a period, both days included, ready to be written to a file. */
class Report(val from: LocalDate, val to: LocalDate, txs: List<AiTx>, private val zone: ZoneId, private val tr: (String) -> String, val locale: Locale) {
    val ops = txs.filter { it.day(zone) in from..to }.sortedByDescending { it.time }
    private val other = tr("Без категорії")
    val sums: List<ReportSum> = ops.filter { !it.transfer }.groupBy { it.currency }.entries.sortedWith(compareBy({ -it.value.size }, { it.key.ordinal })).map { (c, l) ->
        ReportSum(
            c, l.filter { it.isOut }.sumOf { -it.amount }, l.filter { it.isIn }.sumOf { it.amount },
            l.filter { it.isOut }.flatMap { it.parts.entries }.groupBy({ it.key ?: other }, { it.value }).map { it.key to it.value.sum() }.filter { it.second > 0 }.sortedByDescending { it.second },
            l.groupBy { YearMonth.from(it.day(zone)) }.toSortedMap().map { (m, x) -> Triple(m, x.filter { it.isOut }.sumOf { -it.amount }, x.filter { it.isIn }.sumOf { it.amount }) },
        )
    }
    private val dayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    val period = "${dayFmt.format(from)} – ${dayFmt.format(to)}"
    fun name(ext: String) = "monosync $from – $to.$ext"
    private fun kind(t: AiTx) = tr(if (t.transfer) "Переказ" else if (t.amount < 0) "Витрата" else "Надходження")

    // Excel

    private class Sheet(val name: String, val widths: List<Int>, val filter: Boolean) {
        val rows = StringBuilder()
        var count = 0
        fun row(vararg cells: Any?, style: Int = 0) {
            count++
            rows.append("<row r=\"$count\">")
            cells.forEachIndexed { i, v ->
                val ref = "${'A' + i}$count"
                when (v) {
                    null -> {}
                    is Long -> rows.append("<c r=\"$ref\" s=\"${if (style == 3) 4 else 2}\"><v>${Money.toDecimal(v).toPlainString()}</v></c>")
                    is LocalDate -> rows.append("<c r=\"$ref\" s=\"5\"><v>${ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), v)}</v></c>")
                    else -> rows.append("<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString())}</t></is></c>")
                }
            }
            rows.append("</row>")
        }
        fun xml(): String {
            val last = 'A' + widths.size - 1
            return HEAD + "<worksheet xmlns=\"$MAIN\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>" +
                "<cols>" + widths.mapIndexed { i, w -> "<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>" }.joinToString("") + "</cols>" +
                "<sheetData>$rows</sheetData>" + (if (filter && count > 1) "<autoFilter ref=\"A1:$last$count\"/>" else "") + "</worksheet>"
        }
    }

    fun xlsx(): ByteArray {
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val list = Sheet(tr("Операції"), listOf(12, 8, 34, 22, 20, 14, 9, 14, 34), true).apply {
            row(tr("Дата"), tr("Час"), tr("Назва"), tr("Категорія"), tr("Картка"), tr("Сума"), tr("Валюта"), tr("Тип"), tr("Коментар"), style = 1)
            ops.forEach { t -> row(t.day(zone), time.format(Instant.ofEpochMilli(t.time).atZone(zone)), t.description, (listOfNotNull(t.category) + t.tags).joinToString(", ").ifEmpty { null }, t.account, t.amount, t.currency.code, kind(t), t.comment?.ifBlank { null }) }
        }
        val cats = Sheet(tr("Категорії"), listOf(28, 16, 9), true).apply {
            row(tr("Категорія"), tr("Витрачено"), tr("Валюта"), style = 1)
            sums.forEach { s -> s.cats.forEach { (n, v) -> row(n, v, s.currency.code) }; if (s.cats.isNotEmpty()) row(tr("Разом"), s.spent, s.currency.code, style = 3) }
        }
        val months = Sheet(tr("Місяці"), listOf(20, 16, 16, 16, 9), true).apply {
            row(tr("Місяць"), tr("Витрачено"), tr("Надійшло"), tr("Різниця"), tr("Валюта"), style = 1)
            val fmt = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
            sums.forEach { s -> s.months.forEach { (m, out, got) -> row(fmt.format(m), out, got, got - out, s.currency.code) }; row(tr("Разом"), s.spent, s.got, s.got - s.spent, s.currency.code, style = 3) }
        }
        val sheets = listOf(list, cats, months)
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        val files = linkedMapOf(
            "[Content_Types].xml" to HEAD + "<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"$type.styles+xml\"/>" +
                sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"$type.worksheet+xml\"/>" } + "</Types>",
            "_rels/.rels" to HEAD + "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"r1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to HEAD + "<workbook xmlns=\"$MAIN\" xmlns:r=\"$rel\"><sheets>" + sheets.mapIndexed { i, s -> "<sheet name=\"${esc(s.name)}\" sheetId=\"${i + 1}\" r:id=\"r${i + 1}\"/>" }.joinToString("") + "</sheets>" +
                "<definedNames>" + sheets.mapIndexed { i, s -> "<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">'${esc(s.name)}'!\$A\$1:\$${'A' + s.widths.size - 1}\$${s.count}</definedName>" }.joinToString("") + "</definedNames></workbook>",
            "xl/_rels/workbook.xml.rels" to HEAD + "<Relationships xmlns=\"$pkg/relationships\">" + sheets.indices.joinToString("") { "<Relationship Id=\"r${it + 1}\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
                "<Relationship Id=\"r9\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/styles.xml" to HEAD + "<styleSheet xmlns=\"$MAIN\"><numFmts count=\"2\"><numFmt numFmtId=\"164\" formatCode=\"#,##0.00\"/><numFmt numFmtId=\"165\" formatCode=\"dd.mm.yyyy\"/></numFmts>" +
                "<fonts count=\"3\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
                "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1E7F4F\"/></patternFill></fill></fills>" +
                "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"6\"><xf/><xf fontId=\"1\" fillId=\"2\" applyFont=\"1\" applyFill=\"1\"/>" +
                "<xf numFmtId=\"164\" applyNumberFormat=\"1\"/><xf fontId=\"2\" applyFont=\"1\"/><xf numFmtId=\"164\" fontId=\"2\" applyNumberFormat=\"1\" applyFont=\"1\"/><xf numFmtId=\"165\" applyNumberFormat=\"1\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>",
        )
        sheets.forEachIndexed { i, s -> files["xl/worksheets/sheet${i + 1}.xml"] = s.xml() }
        return ByteArrayOutputStream().also { b -> ZipOutputStream(b).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray()
    }

    // PDF

    fun pdf(regular: ByteArray, bold: ByteArray): ByteArray {
        val p = Pdf(regular, bold)
        val left = 40f
        val right = Pdf.WIDTH - 40f
        val ink = 0x15181C
        val sub = 0x7A828C
        val green = 0x1E7F4F
        p.page()
        p.text("monosync", left, 62f, 24f, ink, true)
        p.right(period, right, 62f, 12f, sub)
        var y = 96f
        fun room(need: Float, head: (() -> Unit)? = null) { if (y + need > Pdf.HEIGHT - 48) { p.page(); y = 52f; head?.invoke() } }
        if (ops.isEmpty()) p.text(tr("За цей період операцій немає"), left, y, 12f, sub)
        sums.forEach { s ->
            room(92f)
            val w = (right - left - 20) / 3
            listOf(tr("Витрачено") to s.spent, tr("Надійшло") to s.got, tr("Різниця") to s.got - s.spent).forEachIndexed { i, (n, v) ->
                val x = left + i * (w + 10)
                p.box(x, y, w, 58f, 0xF3F5F4, 10f)
                p.text(n, x + 12, y + 21, 10f, sub)
                p.text(Money.format(v, s.currency), x + 12, y + 43, p.fit(Money.format(v, s.currency), 16f, w - 24, true), if (i == 1) green else ink, true)
            }
            y += 82
            val top = s.cats.firstOrNull()?.second ?: 0
            s.cats.take(12).forEach { (n, v) ->
                room(20f)
                p.text(p.cut(n, 10f, 130f), left, y, 10f, ink)
                p.box(left + 140, y - 8, (right - left - 240) * v / top.coerceAtLeast(1), 9f, green, 4.5f)
                p.right(Money.formatShort(v, s.currency), right, y, 10f, ink, true)
                y += 19
            }
            y += 14
        }
        val fmt = DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
        var day: LocalDate? = null
        if (ops.isNotEmpty()) { room(70f); y += 10; p.text(tr("Операції"), left, y, 16f, ink, true); y += 8 }
        ops.forEach { t ->
            val d = t.day(zone)
            if (d != day) { day = d; room(56f); y += 20; p.text(fmt.format(d), left, y, 10f, sub, true); y += 6; p.line(left, y, right, 0xDDE1E0); y += 15 }
            room(20f)
            p.text(p.cut(t.description, 10f, 220f), left, y, 10f, ink)
            p.text(p.cut(if (t.transfer) kind(t) else t.category ?: "", 9f, 105f), left + 230, y, 9f, sub)
            p.text(p.cut(t.account ?: "", 9f, 80f), left + 340, y, 9f, sub)
            p.right(Money.format(t.amount, t.currency, signed = true), right, y, 10f, if (t.isIn) green else ink, true)
            y += 17
        }
        return p.done()
    }

    private companion object {
        const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        fun esc(s: String) = buildString {
            s.take(32000).forEach { c -> when { c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;"); c < ' ' && c !in "\t\n" -> {}; c == '\uFFFE' || c == '\uFFFF' -> {}; else -> append(c) } }
        }
    }
}
