package ua.monosync.core

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

data class StatementRow(
    val time: Long,
    val amountMinor: Long,
    val currency: Currency?,
    val description: String,
    val balanceMinor: Long? = null,
    val card: String? = null,
    val mcc: Int? = null,
    val category: String? = null,
    val operationMinor: Long? = null,
    val operationCurrency: Currency? = null,
    val hasTime: Boolean = true,
    /** The moment earlier versions read from the same row, when it differs. */
    val localTime: Long? = null,
)

class StatementException(message: String) : Exception(message)

/** Reads bank statement exports (CSV or XLSX) by recognising column names. */
object StatementImport {
    /** Ukrainian banks print Kyiv time wherever the phone is. */
    private val kyiv: ZoneId = runCatching { ZoneId.of("Europe/Kyiv") }.getOrElse { ZoneId.of("Europe/Kiev") }

    fun read(bytes: ByteArray, zone: ZoneId = kyiv): List<StatementRow> {
        val table = when {
            bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> Xlsx.read(bytes)
            bytes.size > 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() ->
                throw StatementException("Старий формат XLS не підтримується. Збережи виписку як XLSX або CSV")
            bytes.size > 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() ->
                throw StatementException("PDF не підтримується. Вивантаж виписку в Excel або CSV")
            else -> Csv.parse(decode(bytes))
        }
        return rows(table, zone)
    }

    fun decode(bytes: ByteArray): String {
        val b = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) bytes.copyOfRange(3, bytes.size) else bytes
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString()
        } catch (_: CharacterCodingException) {
            String(b, Charset.forName("windows-1251"))
        }
    }

    private enum class Col { DATE, TIME, AMOUNT, OP_AMOUNT, CUR, OP_CUR, DEBIT, CREDIT, DESC, CATEGORY, MCC, BALANCE, CARD }

    private fun norm(h: String) = h.lowercase().replace(Regex("(?<=[\\u0400-\\u04ff])i|i(?=[\\u0400-\\u04ff])"), "і")
        .replace(Regex("\\s+"), " ").trim()

    private fun classify(h: String): Col? {
        val s = norm(h)
        fun has(vararg w: String) = w.any { s.contains(it) }
        return when {
            s.isEmpty() -> null
            has("mcc") -> Col.MCC
            has("залишок", "баланс", "остаток", "balance") -> Col.BALANCE
            has("кешбек", "cashback", "комісі", "комисси", "commission", "fee", "курс", "rate") -> null
            has("валюта операц", "валюта транзакц", "operation currency", "transaction currency") -> Col.OP_CUR
            has("сума в валюті операц", "сума в валюті транзакц", "сумма в валюте операц", "сумма в валюте транзакц", "operation amount", "original amount") -> Col.OP_AMOUNT
            has("валюта", "currency") -> Col.CUR
            has("витрат", "списан", "дебет", "debit", "expense", "outflow", "видаток") -> Col.DEBIT
            has("надходжен", "зарахуван", "поступлен", "кредит", "credit", "income", "inflow", "прихід") && !has("ліміт", "limit") -> Col.CREDIT
            has("сума", "сумма", "amount", "sum") -> Col.AMOUNT
            has("дата", "date") -> Col.DATE
            s == "час" || s == "время" || s == "time" -> Col.TIME
            has("категорі", "category") -> Col.CATEGORY
            has("опис", "деталі", "призначен", "описание", "назначение", "description", "details", "контрагент", "merchant", "одержувач", "назва", "коментар", "payee") -> Col.DESC
            has("картк", "карта", "card", "рахунок") -> Col.CARD
            else -> null
        }
    }

    private fun rows(table: List<List<String>>, zone: ZoneId): List<StatementRow> {
        var header = -1
        var map: Map<Col, Int> = emptyMap()
        for ((i, r) in table.withIndex().take(40)) {
            val m = LinkedHashMap<Col, Int>()
            r.forEachIndexed { j, h ->
                val c = classify(h) ?: return@forEachIndexed
                // The first "amount" column of a kind wins; card-currency sums come before operation sums.
                if (c !in m) m[c] = j
            }
            if (Col.DATE in m && (Col.AMOUNT in m || Col.DEBIT in m || Col.CREDIT in m)) { header = i; map = m; break }
        }
        if (header < 0) throw StatementException("Не знайшов колонок з датою й сумою")
        val out = ArrayList<StatementRow>()
        for (r in table.drop(header + 1)) {
            fun cell(c: Col) = map[c]?.let { r.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
            val dateCell = cell(Col.DATE) ?: continue
            val (dt, hasTime) = parseDate(dateCell, cell(Col.TIME)) ?: continue
            val amount = cell(Col.AMOUNT)?.let(::money)
                ?: run {
                    val d = cell(Col.DEBIT)?.let(::money)?.let { -kotlin.math.abs(it) }
                    val c = cell(Col.CREDIT)?.let(::money)?.let { kotlin.math.abs(it) }
                    when {
                        d != null && d != 0L -> d
                        c != null && c != 0L -> c
                        else -> null
                    }
                } ?: continue
            if (amount == 0L) continue
            val op = cell(Col.OP_AMOUNT)?.let(::money)
            val cur = cell(Col.CUR)?.let(::currencyOf)
            val opCur = cell(Col.OP_CUR)?.let(::currencyOf)
            out += StatementRow(
                time = dt.atZone(zone).toInstant().toEpochMilli(),
                amountMinor = amount,
                currency = cur,
                description = cell(Col.DESC) ?: cell(Col.CATEGORY) ?: if (amount > 0) "Надходження" else "Витрата",
                balanceMinor = cell(Col.BALANCE)?.let(::money),
                card = cell(Col.CARD)?.let { c -> Regex("(\\d{4})\\D*$").find(c)?.groupValues?.get(1) ?: c },
                mcc = cell(Col.MCC)?.toIntOrNull(),
                category = cell(Col.CATEGORY),
                operationMinor = op?.let { if ((it < 0) != (amount < 0)) -it else it }?.takeIf { opCur != null && opCur != cur },
                operationCurrency = opCur?.takeIf { it != cur },
                hasTime = hasTime,
                localTime = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().takeIf { it != dt.atZone(zone).toInstant().toEpochMilli() },
            )
        }
        if (out.isEmpty()) throw StatementException("У файлі немає операцій")
        return out
    }

    private fun money(s: String): Long? {
        val t = s.replace(Regex("[\\s\\u00A0\\u202F]"), "").replace(Regex("[^0-9,.\\-−+]"), "")
        if (t.isEmpty() || t.none { it.isDigit() }) return null
        // Machine numbers from XLSX ("-1234.5") keep the dot as decimal.
        if (Regex("^[-+]?\\d+\\.\\d+$").matches(t) && t.substringAfter('.').length != 3) return Money.parseDecimal(t)
        return Money.parseMinor(t)
    }

    private fun currencyOf(s: String): Currency? = Currency.byCode(s.trim()) ?: Currency.bySymbol(s) ?: s.trim().toIntOrNull()?.let { Currency.byIso(it) }

    private val dateTimes = listOf(
        "dd.MM.yyyy HH:mm:ss", "dd.MM.yyyy HH:mm", "dd.MM.yy HH:mm:ss", "dd.MM.yy HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm", "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm",
    ).map { DateTimeFormatter.ofPattern(it) }
    private val dates = listOf("dd.MM.yyyy", "dd.MM.yy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy").map { DateTimeFormatter.ofPattern(it) }
    private val times = listOf("HH:mm:ss", "HH:mm").map { DateTimeFormatter.ofPattern(it) }

    private fun parseDate(raw: String, timeRaw: String?): Pair<LocalDateTime, Boolean>? {
        val s = raw.trim().replace(Regex("\\s+"), " ").removeSuffix(".000")
        s.toDoubleOrNull()?.takeIf { it > 20000 && it < 80000 }?.let { serial ->
            val day = LocalDate.of(1899, 12, 30).plusDays(serial.toLong())
            val secs = Math.round((serial - serial.toLong()) * 86400)
            return day.atStartOfDay().plusSeconds(secs) to (secs > 0)
        }
        for (f in dateTimes) runCatching { return LocalDateTime.parse(s, f) to true }
        for (f in dates) runCatching {
            val d = LocalDate.parse(s, f)
            val t = timeRaw?.let { tr ->
                tr.toDoubleOrNull()?.takeIf { it < 1 }?.let { LocalTime.ofSecondOfDay(Math.round(it * 86400).coerceAtMost(86399)) }
                    ?: times.firstNotNullOfOrNull { tf -> runCatching { LocalTime.parse(tr.trim(), tf) }.getOrNull() }
            }
            return (if (t != null) d.atTime(t) else d.atTime(12, 0)) to (t != null)
        }
        return null
    }
}

object Csv {
    fun parse(text: String): List<List<String>> {
        val lines = text.lineSequence().take(50).filter { it.isNotBlank() }.toList()
        val delim = listOf(';', ',', '\t', '|').maxByOrNull { d -> lines.sumOf { l -> l.count { it == d } } } ?: ';'
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                !quoted && c == delim -> { row += cell.toString(); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear()
                    if (row.any { it.isNotBlank() }) rows += row
                    row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        row += cell.toString()
        if (row.any { it.isNotBlank() }) rows += row
        return rows
    }
}

object Xlsx {
    fun read(bytes: ByteArray): List<List<String>> {
        val files = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet")) files[e.name] = z.readBytes()
            }
        }
        val strings = files["xl/sharedStrings.xml"]?.let(::sharedStrings).orEmpty()
        val sheet = files.keys.filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: 99 }
            ?: throw StatementException("У файлі немає аркушів")
        return sheet(files[sheet]!!, strings)
    }

    private fun sax(bytes: ByteArray, h: DefaultHandler) {
        val f = SAXParserFactory.newInstance().apply { isNamespaceAware = false }
        f.newSAXParser().parse(ByteArrayInputStream(bytes), h)
    }

    private fun sharedStrings(bytes: ByteArray): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inT = false
        sax(bytes, object : DefaultHandler() {
            override fun startElement(u: String?, l: String?, q: String, a: Attributes?) {
                when (q) { "si" -> sb.clear(); "t" -> inT = true }
            }
            override fun endElement(u: String?, l: String?, q: String) {
                when (q) { "si" -> out += sb.toString(); "t" -> inT = false }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) { if (inT) sb.append(ch, start, length) }
        })
        return out
    }

    private fun col(ref: String): Int = ref.takeWhile { it.isLetter() }.fold(0) { acc, c -> acc * 26 + (c.uppercaseChar() - 'A' + 1) } - 1

    private fun sheet(bytes: ByteArray, strings: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        var type: String? = null
        var ref = 0
        val sb = StringBuilder()
        var inV = false
        sax(bytes, object : DefaultHandler() {
            override fun startElement(u: String?, l: String?, q: String, a: Attributes?) {
                when (q) {
                    "row" -> row = ArrayList()
                    "c" -> { type = a?.getValue("t"); ref = a?.getValue("r")?.let(::col) ?: row.size; sb.clear() }
                    "v", "t" -> inV = true
                }
            }
            override fun endElement(u: String?, l: String?, q: String) {
                when (q) {
                    "v", "t" -> inV = false
                    "c" -> {
                        val raw = sb.toString()
                        val v = if (type == "s") raw.toIntOrNull()?.let { strings.getOrNull(it) } ?: "" else raw
                        while (row.size < ref) row += ""
                        row += v
                    }
                    "row" -> if (row.any { it.isNotBlank() }) rows += row
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) { if (inV) sb.append(ch, start, length) }
        })
        return rows
    }
}
