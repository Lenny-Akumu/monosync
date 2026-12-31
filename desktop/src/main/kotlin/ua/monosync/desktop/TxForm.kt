package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Receipt
import ua.monosync.core.Plural
import ua.monosync.core.ai.SortBook
import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import ua.monosync.core.Payer
import ua.monosync.core.Currency
import java.time.LocalDateTime
import ua.monosync.core.Money
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@Composable
private fun Label(text: String) = T(text, color = LocalPal.current.sub, size = 13.sp, modifier = Modifier.padding(top = 6.dp))

@Composable
fun TxForm(state: AppState, t: Tx, isNew: Boolean, onDone: () -> Unit) {
    val p = LocalPal.current
    val zone = ZoneId.systemDefault()
    val was = remember(t.id) { Instant.ofEpochMilli(t.time).atZone(zone) }
    var name by remember(t.id) { mutableStateOf(t.description) }
    var sum by remember(t.id) { mutableStateOf(if (t.amount == 0L) "" else Money.toDecimal(abs(t.amount)).toPlainString()) }
    var kind by remember(t.id) { mutableStateOf(t.kindNow) }
    var incoming by remember(t.id) { mutableStateOf(t.amount > 0) }
    var accountId by remember(t.id) { mutableStateOf(t.accountId) }
    var otherId by remember(t.id) { mutableStateOf(t.transferId) }
    var category by remember(t.id) { mutableStateOf(if (!t.isTransfer) t.category else null) }
    var tags by remember(t.id) { mutableStateOf(t.tags) }
    var comment by remember(t.id) { mutableStateOf(t.comment ?: "") }
    var date by remember(t.id) { mutableStateOf(was.toLocalDate()) }
    var clock by remember(t.id) { mutableStateOf(hm(t.time)) }
    var calendar by remember(t.id) { mutableStateOf(false) }

    var receipt by remember(t.id) { mutableStateOf(Receipt.fromJson(t.receipt)) }
    val twin = remember(receipt, state.db) { receipt?.takeIf { isNew }?.let(state::twin) }
    LaunchedEffect(state.scanned) {
        val r = state.scanned?.takeIf { isNew } ?: return@LaunchedEffect
        state.scanned = null
        receipt = r; kind = "expense"; incoming = false
        sum = Money.toDecimal(r.total).toPlainString()
        r.store?.let { name = it }
        r.payer(state.cards.map { Payer(it.id, it.currency, it.maskedPan?.takeLast(4), it.isCash) }, accountId)?.let { accountId = it }
        r.bought(LocalDateTime.now())?.let { date = it.toLocalDate(); clock = DateTimeFormatter.ofPattern("HH:mm").format(it) }
        category = r.split(r.total, null, r.currency ?: Currency.UAH).filterKeys { it != null }.maxByOrNull { it.value }?.key ?: category
    }

    val account = state.account(accountId)
    LaunchedEffect(t.accountId) { accountId = t.accountId }
    val cashTarget = state.account(otherId)?.takeIf { kind == "transfer" && it.isCash }
    // A card and cash in different currencies need the sum in both.
    val swap = cashTarget?.takeIf { it.currency != account?.currency }
    var gotText by remember(t.id) { mutableStateOf(t.opAmount?.let { Money.toDecimal(abs(it)).toPlainString() } ?: "") }
    val got = Money.parseMinor(gotText)?.takeIf { it > 0 }
    val minor = Money.parseMinor(sum)?.takeIf { it > 0 }
    val time = runCatching { LocalTime.parse(clock.trim().padStart(5, '0')) }.getOrNull()
    val ready = (swap == null || got != null) && minor != null && time != null && account != null && (kind != "transfer" || ((otherId != null && otherId != accountId) || (!isNew && t.transferId == null && (account.isCash || ua.monosync.core.Limits.isLimit(t.id)))))

    fun save() {
        if (!ready) return
        val sign = when (kind) { "income" -> 1; "transfer" -> if (incoming) 1 else -1; else -> -1 }
        val sameTime = date == was.toLocalDate() && time!!.hour == was.hour && time.minute == was.minute
        // The note, the receipt and the photo could have changed while the form was open.
        val now = state.db.txs.firstOrNull { it.id == t.id } ?: t
        val bill = receipt?.toJson().let { if (it == Receipt.fromJson(t.receipt)?.toJson()) now.receipt else it }
        state.saveTx(now.copy(
            description = name.trim().ifBlank { when (kind) { "income" -> "Надходження"; "transfer" -> "Переказ"; else -> "Витрата" } }, amount = sign * minor!!, currency = account!!.currency,
            accountId = accountId, kind = kind, transferId = if (kind == "transfer") otherId else null, category = if (kind == "expense" || (kind == "income" && t.isIn)) category else null,
            comment = if (comment == (t.comment ?: "")) now.comment else comment.trim().ifBlank { null }, time = if (sameTime) t.time else date.atTime(time).atZone(zone).toInstant().toEpochMilli(),
            receipt = if (kind == "expense") bill else null, edited = true,
            opAmount = if (swap != null) sign * got!! else if (cashTarget != null) null else now.opAmount, opCurrency = if (swap != null) swap.currency else if (cashTarget != null) null else now.opCurrency,
            tags = if (kind == "expense" || (kind == "income" && t.isIn)) tags - setOfNotNull(category) else emptyList(),
            photo = if (kind == "transfer" && state.isCashIn(t.copy(kind = kind, amount = sign.toLong(), accountId = accountId, transferId = otherId))) now.photo else if (kind != "expense") null else if (isNew && receipt != null && state.keepPhoto) state.keepShot(t.id) else now.photo,
        ))
        state.selectedTx = t.id
        onDone()
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(if (isNew) "Нова операція" else "Редагування операції", size = 20.sp, weight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("expense" to "Витрата", "income" to "Надходження", "transfer" to "Переказ").forEach { (k, l) ->
                Chip(l, kind == k) { kind = k; if (k == "income") incoming = true; if (k == "expense") incoming = false }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { Label("Сума" + (account?.let { ", " + state.cur(it).symbol } ?: "")); Input(sum, { v -> sum = v.filter { it.isDigit() || it in ".," }.take(12) }, "0,00", Modifier.fillMaxWidth()) }
            Column(Modifier.weight(2f)) { Label("Назва"); Input(name, { name = it.take(120) }, "Назва операції", Modifier.fillMaxWidth()) }
        }
        Label(if (kind == "transfer") (if (incoming) "На рахунок" else "З рахунку") else "Рахунок")
        FlowRowCompat { state.cards.forEach { a -> Chip("${a.name} · ${state.cur(a).code}", a.id == accountId) { accountId = a.id } }
            if (state.cards.none { it.isCash }) Chip("+ Готівка", false) { state.askCash = "" }
        }
        if (kind == "transfer") {
            Label(if (incoming) "З рахунку" else "На рахунок")
            FlowRowCompat { (state.cards + state.jars).filter { it.id != accountId }.forEach { a -> Chip("${a.name} · ${state.cur(a).code}", a.id == otherId) { otherId = a.id } } }
            if (swap != null) { Label("Сума готівкою, " + state.cur(swap).symbol); Input(gotText, { v -> gotText = v.filter { it.isDigit() || it in ".," }.take(12) }, "0,00", Modifier.width(220.dp)) }
            Btn(if (incoming) "Гроші прийшли на цей рахунок" else "Гроші пішли з цього рахунку", { incoming = !incoming }, icon = Icons.Rounded.SwapHoriz)
        }
        if (kind == "expense") {
            Label("Категорії")
            val auto = state.category(t.copy(category = null, description = name, amount = -1, kind = null))
            CategoryPicker(state, category ?: auto, tags, category == null) { c, l -> category = c; tags = l }
        }
        if (kind == "expense" && isNew) ReceiptPart(state, receipt, account?.let(state::cur) ?: Currency.UAH, category, { receipt = null; state.dropShot() }, t.id)
        if (twin != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.panel2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Ця покупка вже є в операціях: ${twin.description}, ${Money.format(-twin.amount, state.cur(twin))}. Додай чек до неї, щоб не було двох однакових.", size = 13.sp, maxLines = 3)
            Btn("Додати чек до неї", { state.setReceipt(twin.id, receipt); if (state.keepPhoto) state.keepShot(t.id)?.let { state.setPhoto(twin.id, it) }; state.selectedTx = twin.id; onDone() }, icon = Icons.Rounded.ReceiptLong)
        }
        Label("Дата й час")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn(DateTimeFormatter.ofPattern("d MMMM yyyy", I18n.locale).format(date), { calendar = !calendar }, icon = Icons.Rounded.CalendarMonth)
            Input(clock, { v -> clock = v.filter { it.isDigit() || it == ':' }.take(5) }, "12:00", Modifier.width(90.dp))
        }
        if (calendar) DayPicker(date) { date = it; calendar = false }
        Label("Коментар")
        Input(comment, { comment = it.take(500) }, "Коментар", Modifier.fillMaxWidth(), lines = 3)
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn(if (isNew) "Додати" else "Зберегти", ::save, primary = ready)
            Btn("Скасувати", onDone)
            if (!isNew && kind != "transfer") Btn("Картинка", { state.facing = t.description }, icon = Icons.Rounded.Image)
        }
        if (!ready) T(if (minor == null || (swap != null && got == null)) "Впиши суму" else if (time == null) "Час у форматі 14:30" else "Вибери рахунок", color = p.sub, size = 12.sp)
    }
}

/** What the photo gave: every line with its category. */
@Composable
private fun ReceiptPart(state: AppState, r: Receipt?, cur: Currency, main: String?, onDrop: () -> Unit, id: String) {
    val p = LocalPal.current
    Label("Чек")
    if (r == null) Btn("Заповнити з фото чека", { pickReceipt()?.let { state.scan(it) } }, icon = Icons.Rounded.AddPhotoAlternate)
    else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.panel2).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        r.items.forEach { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val c = i.category ?: main
                Avatar(state.categoryIcon(c ?: ""), categoryTint(c ?: ""), 22.dp)
                T(i.name, size = 13.sp, modifier = Modifier.weight(1f))
                T(c ?: "Без категорії", color = p.sub, size = 12.sp)
                T(Money.format(i.amount, r.currency ?: cur), size = 13.sp, weight = FontWeight.SemiBold)
            }
        }
        if (r.uneven) T("Рядки дають ${Money.format(r.items.sumOf { it.amount }, r.currency ?: cur)}, а в чеку ${Money.format(r.total, r.currency ?: cur)}. Перевір, чи весь чек потрапив на фото", color = p.bad, size = 12.sp, maxLines = 3)
        if (state.shot?.first == id) Switcher("Зберегти фото разом із чеком", state.keepPhoto) { state.keepPhoto = !state.keepPhoto }
        Btn("Прибрати чек", onDrop, icon = Icons.Rounded.Close)
    }
    state.receiptError?.takeIf { it.first == id }?.let { T(it.second, color = p.bad, size = 13.sp, maxLines = 4) }
}

/** The first category is the main one, the next ones stand beside it. [auto] is a main one nobody chose yet. */
@Composable
fun CategoryPicker(state: AppState, picked: String?, tags: List<String>, auto: Boolean, onPick: (String?, List<String>) -> Unit) {
    val p = LocalPal.current
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    fun tap(c: String) = SortBook.tap(picked, tags, c, auto && (c == picked || picked.equals("Інше", true))).let { onPick(it.first, it.second) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRowCompat {
            state.categories.forEach { c ->
                val main = c == picked; val on = main || c in tags
                val ink = if (main) p.onAccent else if (on) (if (p.dark) Color(0xFF111111) else Color.White) else p.ink
                Row(
                    Modifier.height(32.dp).clip(CircleShape).background(if (main) p.accent else if (on) p.ink else p.panel2).tap { tap(c) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (main) Icon(Icons.Rounded.Star, tr("Головна категорія"), tint = ink, modifier = Modifier.size(16.dp))
                    else if (on) Icon(Icons.Rounded.StarBorder, null, tint = ink, modifier = Modifier.size(18.dp).clip(CircleShape).tap("Зробити головною") { SortBook.lead(picked, tags, c).let { onPick(it.first, it.second) } })
                    else state.catIcon(c)?.let { Icon(it.image, null, tint = ink, modifier = Modifier.size(16.dp)) }
                    T(c, color = ink, size = 13.sp, weight = FontWeight.Medium)
                }
            }
            Chip("+ Нова", adding) { adding = !adding }
        }
        T("Можна вибрати кілька. Головна, із зіркою, рахується в аналітиці й лімітах.", color = p.sub, size = 12.sp, maxLines = 2)
        if (adding) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Input(name, { name = it.take(32) }, "Назва категорії", Modifier.width(260.dp))
            Btn("Додати", {
                if (name.isNotBlank()) state.addCategory(name).let { if (it != picked && it !in tags) tap(it); name = ""; adding = false }
            }, primary = true)
        }
    }
}

/** The AI asks whether an operation belongs to one of the user's own categories. */
@Composable
fun SortAsk(state: AppState, t: Tx, c: String, named: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    val more = remember(t.id, c, state.db) { state.alike(t, c).size }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.panel).border(1.5.dp, androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFE0559B), Color(0xFF8E7BFF), Color(0xFF3E9BFF))), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, tint = p.link, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            T(if (named) "${t.description}: це «${tr(c)}»?" else "Схоже на «${tr(c)}». Додати категорію?", weight = FontWeight.SemiBold)
            if (more > 0) T("І ще ${Plural.uk(more, "операція", "операції", "операцій")} цього магазину", color = p.sub, size = 12.sp)
        }
        Btn("Ні", { state.refuse(t, c) })
        Btn("Так", { state.accept(t, c) }, primary = true)
    }
}

@Composable
private fun DayPicker(date: LocalDate, onPick: (LocalDate) -> Unit) {
    val p = LocalPal.current
    var ym by remember { mutableStateOf(YearMonth.from(date)) }
    Panel(Modifier.width(330.dp), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(DateTimeFormatter.ofPattern("LLLL yyyy", I18n.locale).format(ym).replaceFirstChar { it.uppercase() }, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconBtn(Icons.Rounded.ChevronLeft, "Попередній місяць", { ym = ym.minusMonths(1) })
            IconBtn(Icons.Rounded.ChevronRight, "Наступний місяць", { ym = ym.plusMonths(1) })
        }
        (List(ym.atDay(1).dayOfWeek.value - 1) { 0 } + (1..ym.lengthOfMonth())).chunked(7).forEach { week ->
            Row {
                week.forEach { d ->
                    if (d == 0) { Spacer(Modifier.weight(1f)); return@forEach }
                    val on = ym.atDay(d) == date
                    Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) p.accent else Color.Transparent).tap { onPick(ym.atDay(d)) }, contentAlignment = Alignment.Center) {
                            T("$d", color = if (on) p.onAccent else p.ink, size = 13.sp)
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
