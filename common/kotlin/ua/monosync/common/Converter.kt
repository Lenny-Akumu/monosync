package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.RateBook
import ua.monosync.core.RateFrom
import ua.monosync.core.RateTable
import ua.monosync.core.Rates
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The rates for the home page: [mine] are the currencies of the user's cards, [mono] is on when the bank is connected. */
class RateDoor(val book: RateBook, val mine: List<Currency>, val mono: Boolean, val open: () -> Unit)

val LocalRates = staticCompositionLocalOf<RateDoor?> { null }

private val dayMonth = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val clock = DateTimeFormatter.ofPattern("HH:mm")

/** The way to the converter, with the rates the user needs most on it. */
@Composable
fun RateRow(look: BoardLook, modifier: Modifier = Modifier) {
    val door = LocalRates.current ?: return
    val t = door.book.best(door.mono)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth > 560.dp
        val list = (door.mine.map { it.code } + listOf("EUR", "USD", "PLN", "GBP")).filter { it != "UAH" }.distinct().take(if (wide) 4 else 2)
            .mapNotNull { c -> t?.price(c, "UAH")?.let { c to it } }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp)).background(look.panel)
                .clickable(role = Role.Button, onClickLabel = look.tr("Конвертер валют"), onClick = door.open).padding(horizontal = 18.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Mark(Icons.Rounded.CurrencyExchange, look.accent, 20.dp)
            if (wide || list.isEmpty()) look.say("Конвертер валют", 15, weight = FontWeight.SemiBold, modifier = if (list.isEmpty()) Modifier.weight(1f) else Modifier)
            if (list.isNotEmpty()) {
                Row(Modifier.weight(1f), if (wide) Arrangement.spacedBy(20.dp, Alignment.End) else Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    list.forEach { (c, v) -> look.num("1 ${Rates.symbol(c)} = ${Rates.rate(v)} ₴", 14) }
                }
                if (wide) look.say(t!!.from.title, 13, look.sub)
            }
            Mark(Icons.Rounded.ChevronRight, look.sub, 20.dp)
        }
    }
}

private fun number(s: String) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it < 1e13 }

@Composable
private fun IconSpot(icon: ImageVector, label: String, look: BoardLook, size: Dp = 40.dp, onClick: () -> Unit) = Box(
    Modifier.size(size).hint(look.tr(label)).clip(CircleShape).background(look.soft).background(look.ink.copy(alpha = 0.03f)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = look.tr(label) }, contentAlignment = Alignment.Center,
) { Mark(icon, look.ink, size / 2) }

@Composable
private fun Coin(code: String, look: BoardLook, size: Dp = 34.dp) = Box(Modifier.size(size).clip(CircleShape).background(look.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
    val s = Rates.symbol(code)
    look.say(s, if (s.length > 2) 11 else 16, weight = FontWeight.Bold)
}

/** Counts one currency in another by the rate of the bank, of the National Bank or of the world market. */
@Composable
fun Converter(
    book: RateBook, mono: Boolean, mine: List<Currency>, busy: Boolean, look: BoardLook, modifier: Modifier = Modifier, title: @Composable (String) -> Unit,
    onRefresh: () -> Unit, onPick: (String, String, RateFrom?) -> Unit, onClose: () -> Unit,
) {
    val table = book.best(mono)
    val a = book.a; val b = book.b
    // The side typed last stays as it is, the other one is counted.
    var typed by remember { mutableStateOf("100") }
    var below by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(0) }
    val v = number(typed)
    val price = table?.price(a, b)
    val top = if (!below) typed else if (v != null && price != null) Rates.sum(v / price) else ""
    val low = if (below) typed else if (v != null && price != null) Rates.sum(v * price) else ""
    fun pair(x: String, y: String) = onPick(x, y, book.pick)

    if (choosing != 0) {
        val taken = if (choosing == 1) a else b
        CurrencyList(book, mono, mine, taken, look, modifier, title, { choosing = 0 }) { c ->
            if (choosing == 1) pair(c, if (c == b) a else b) else pair(if (c == a) b else a, c)
            choosing = 0
        }
        return
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { title("Конвертер валют") }
            IconSpot(Icons.Rounded.Refresh, "Оновити курс", look, onClick = onRefresh)
            IconSpot(Icons.Rounded.Close, "Закрити", look, onClick = onClose)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(contentAlignment = Alignment.CenterEnd) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Side("Маю", a, top, look, { choosing = 1 }) { typed = it; below = false }
                    Side("Отримаю", b, low, look, { choosing = 2 }) { typed = it; below = true }
                }
                Box(
                    Modifier.padding(end = 128.dp).size(42.dp).hint(look.tr("Поміняти місцями")).clip(CircleShape).background(look.accent).clickable(role = Role.Button) { pair(b, a) }
                        .semantics { contentDescription = look.tr("Поміняти місцями") }, contentAlignment = Alignment.Center,
                ) { Mark(Icons.Rounded.SwapVert, look.onAccent, 24.dp) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                look.say("За яким курсом рахувати", 15, weight = FontWeight.SemiBold)
                book.shown(mono).forEach { f -> Source(f, book.table(f), f == table?.from, a, b, busy, look) { onPick(a, b, f) } }
            }
            if (table != null) Board(table, mine, b, look) { c -> pair(c, if (c == b) a else b) }
            val uri = LocalUriHandler.current
            look.say(
                "Світовий курс: ExchangeRate-API", 12, look.sub,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { runCatching { uri.openUri(Rates.WORLD_SITE) } }.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun Side(label: String, code: String, value: String, look: BoardLook, onCode: () -> Unit, onValue: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(look.soft).background(look.ink.copy(alpha = 0.03f)).padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        look.say(label, 13, look.sub)
        val meter = rememberTextMeasurer()
        BoxWithConstraints {
            // The whole sum has to be seen on a narrow screen too.
            val size = remember(value, constraints.maxWidth, look) {
                (28 downTo 13).firstOrNull { meter.measure(value, look.number.copy(fontSize = it.sp, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false).size.width < constraints.maxWidth * 0.97f } ?: 12
            }
            if (value.isEmpty()) look.num("0", size, look.sub.copy(alpha = 0.6f))
            BasicTextField(
                value, { s -> onValue(s.filter { it.isDigit() || it == '.' || it == ',' }.take(14)) }, Modifier.fillMaxWidth().semantics { contentDescription = look.tr(label) }, singleLine = true,
                textStyle = look.number.copy(color = look.ink, fontSize = size.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(look.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
    }
    Row(
        Modifier.clip(CircleShape).background(look.panel).background(look.ink.copy(alpha = 0.06f)).clickable(role = Role.Button, onClickLabel = look.tr("Вибрати валюту"), onClick = onCode).padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Coin(code, look, 32.dp)
        look.say(code, 15, weight = FontWeight.SemiBold)
        Mark(Icons.Rounded.ExpandMore, look.sub, 18.dp)
    }
}

/** One source with its own answer, so that they can be compared at once. */
@Composable
private fun Source(f: RateFrom, t: RateTable?, on: Boolean, a: String, b: String, busy: Boolean, look: BoardLook, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val price = t?.price(a, b)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (on) look.accent.copy(alpha = 0.12f) else look.soft).background(look.ink.copy(alpha = if (on) 0f else 0.03f)).border(1.5.dp, if (on) look.accent else look.accent.copy(alpha = 0f), shape)
            .clickable(enabled = price != null, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            look.say(f.title, 15, weight = FontWeight.SemiBold)
            look.say(
                when {
                    t == null -> if (busy) "Завантажую…" else "Не вдалося завантажити"
                    price == null -> "Такої валюти тут немає"
                    f == RateFrom.MONO -> "Оновлено ${at(t)}"
                    t.day != null -> (if (f == RateFrom.NBU) "Офіційний курс на {}" else "Ринковий курс на {}").let { look.tr(it.replace("{}", LocalDate.ofEpochDay(t.day!!).format(dayMonth))) }
                    else -> "Оновлено ${at(t)}"
                }, 12, look.sub, lines = 2,
            )
        }
        if (price != null) Column(horizontalAlignment = Alignment.End) {
            look.num("1 ${Rates.symbol(a)} = ${Rates.rate(price)} ${Rates.symbol(b)}", 15)
            val cost = t.cost(a, b)
            if (cost != null && cost / price > 1.0001) look.say("Купити 1 ${Rates.symbol(a)}: ${Rates.rate(cost)} ${Rates.symbol(b)}", 12, look.sub)
        }
    }
}

private fun at(t: RateTable): String {
    val x = Instant.ofEpochMilli(t.at).atZone(ZoneId.systemDefault())
    return if (x.toLocalDate() == LocalDate.now()) x.format(clock) else x.format(dayMonth) + " " + x.format(clock)
}

/** What the usual currencies cost in the lower one. */
@Composable
private fun Board(t: RateTable, mine: List<Currency>, base: String, look: BoardLook, onClick: (String) -> Unit) {
    val rows = (mine.map { it.code } + Rates.popular).distinct().filter { it != base }.mapNotNull { c -> t.price(c, base)?.let { Triple(c, it, t.cost(c, base) ?: it) } }.take(9)
    if (rows.isEmpty()) return
    val two = rows.any { (_, x, y) -> y / x > 1.0001 }
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
            look.say("Курси до ${Rates.symbol(base)}", 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (two) { Cell { look.say("Купівля", 12, look.sub) }; Cell { look.say("Продаж", 12, look.sub) } }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).background(look.ink.copy(alpha = 0.03f)).padding(vertical = 4.dp)) {
            rows.forEach { (c, x, y) ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onClick(c) }.padding(start = 12.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Coin(c, look, 32.dp)
                    Column(Modifier.weight(1f)) {
                        look.say(c, 14, weight = FontWeight.SemiBold)
                        look.say(Rates.name(c, look.locale), 12, look.sub)
                    }
                    Cell { look.num(Rates.rate(x), 14) }
                    if (two) Cell { look.num(Rates.rate(y), 14) }
                }
            }
        }
    }
}

@Composable
private fun Cell(content: @Composable () -> Unit) = Box(Modifier.width(68.dp).padding(end = 12.dp), contentAlignment = Alignment.CenterEnd) { content() }

@Composable
private fun CurrencyList(
    book: RateBook, mono: Boolean, mine: List<Currency>, on: String, look: BoardLook, modifier: Modifier, title: @Composable (String) -> Unit, onBack: () -> Unit, onPick: (String) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val all = remember(book.tables, mine, mono) {
        val have = book.shown(mono).flatMapTo(HashSet()) { book.table(it)?.codes.orEmpty() }
        (mine.map { it.code } + Rates.popular).distinct().let { first -> first + (have - first.toSet()).sortedBy { Rates.name(it, look.locale) } }.map { it to Rates.name(it, look.locale) }
    }
    val list = all.filter { (c, n) -> q.isBlank() || c.contains(q.trim(), true) || n.contains(q.trim(), true) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            IconSpot(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", look, onClick = onBack)
            Box(Modifier.weight(1f)) { title("Валюта") }
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(look.soft).background(look.ink.copy(alpha = 0.03f)).padding(horizontal = 16.dp, vertical = 13.dp)) {
            if (q.isEmpty()) look.say("Назва або код", 16, look.sub)
            BasicTextField(q, { q = it.take(30) }, Modifier.fillMaxWidth().semantics { contentDescription = look.tr("Назва або код") }, singleLine = true, textStyle = look.text.copy(color = look.ink, fontSize = 16.sp), cursorBrush = SolidColor(look.accent))
        }
        LazyColumn(Modifier.weight(1f, fill = false).height(460.dp).padding(top = 8.dp)) {
            if (list.isEmpty()) item { look.say("Нічого не знайдено", 14, look.sub, modifier = Modifier.padding(12.dp)) }
            items(list, key = { it.first }) { (c, n) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (c == on) look.soft else look.soft.copy(alpha = 0f)).clickable(role = Role.Button) { onPick(c) }.padding(horizontal = 10.dp, vertical = 9.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Coin(c, look, 36.dp)
                    look.say(n, 15, modifier = Modifier.weight(1f))
                    look.say(c, 14, look.sub, FontWeight.SemiBold)
                }
            }
        }
    }
}
