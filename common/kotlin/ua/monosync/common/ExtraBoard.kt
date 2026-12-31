package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Back
import ua.monosync.core.Currency
import ua.monosync.core.Debt
import ua.monosync.core.Extra
import ua.monosync.core.MarkSum
import ua.monosync.core.Money
import ua.monosync.core.Owed
import ua.monosync.core.Plural
import ua.monosync.core.Share
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ExtraActions(
    val tx: (String) -> Unit, val ops: (String) -> Unit, val days: (String) -> Unit, val add: (String) -> Unit,
    val rename: (String, String) -> Unit, val remove: (String) -> Unit, val paid: (String, String, Boolean) -> Unit,
    /** A debt written by hand: a new one has no id, a removed one has no debt. */
    val owe: (String?, Owed?) -> Unit = { _, _ -> },
)

private fun day(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
private fun ops(n: Int) = Plural.uk(n, "операція", "операції", "операцій")
private fun plain(v: Long) = if (v <= 0) "" else Money.toDecimal(v).stripTrailingZeros().toPlainString()

@Composable
private fun BoardLook.round(icon: ImageVector, label: String, back: Color = soft, tint: Color = ink, onClick: () -> Unit) = Box(
    Modifier.size(40.dp).hint(tr(label)).clip(CircleShape).background(back).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = tr(label) }, Alignment.Center,
) { Mark(icon, tint, 20.dp) }

@Composable
private fun BoardLook.line(value: String, hint: String, modifier: Modifier, number: Boolean = false, done: () -> Unit = {}, onChange: (String) -> Unit) = Box(
    modifier.height(44.dp).clip(RoundedCornerShape(16.dp)).background(soft).padding(horizontal = 14.dp), if (number) Alignment.CenterEnd else Alignment.CenterStart,
) {
    if (value.isEmpty()) say(hint, 15, sub)
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, cursorBrush = SolidColor(accent),
        textStyle = text.copy(color = ink, fontSize = 15.sp, textAlign = if (number) TextAlign.End else TextAlign.Start),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences.takeIf { !number } ?: KeyboardCapitalization.None, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions { done() },
    )
}

@Composable
private fun BoardLook.adder(hint: String, onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val add = { name.trim().take(40).takeIf { it.isNotEmpty() }?.let { onAdd(it); name = "" }; Unit }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        line(name, hint, Modifier.weight(1f), done = add) { name = it }
        val on = name.isNotBlank()
        round(Icons.Rounded.Add, "Додати", if (on) accent else soft, if (on) onAccent else sub, add)
    }
}

@Composable
private fun BoardLook.chip(name: String, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.height(38.dp).clip(CircleShape).background(if (on) accent else soft).clickable(role = Role.Checkbox, onClick = onClick).semantics { selected = on }.padding(horizontal = 14.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    if (on) Mark(Icons.Rounded.Check, onAccent, 17.dp)
    say(name, 14, if (on) onAccent else ink, FontWeight.SemiBold)
}

/** Marks of one operation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarksEdit(all: List<String>, on: List<String>, look: BoardLook, modifier: Modifier = Modifier, onChange: (List<String>) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val names = (all + on).distinct()
    if (names.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        names.forEach { n -> look.chip(n, n in on) { onChange(if (n in on) on - n else on + n) } }
    }
    look.adder("Нова мітка") { n -> (names.firstOrNull { it.equals(n, true) } ?: n).let { if (it !in on) onChange(on + it) } }
}

/** Who owes what for a purchase of [total]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitEdit(total: Long, cur: Currency, shares: List<Share>, known: List<String>, look: BoardLook, modifier: Modifier = Modifier, onChange: (List<Share>) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    fun even(l: List<Share>) = Extra.evenly(total, l.map { it.name }).mapIndexed { i, s -> l[i].copy(sum = s.sum) }
    var equal by remember { mutableStateOf(shares.isEmpty() || even(shares) == shares) }
    var typed by remember { mutableStateOf(emptyMap<String, String>()) }
    fun put(l: List<Share>) { onChange(if (equal) even(l) else l) }
    fun add(n: String) { if (shares.none { it.name.equals(n, true) }) put(shares + Share(n, 0)) }
    shares.forEach { s ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                look.say(s.name, 16, weight = FontWeight.SemiBold)
                look.say(if (s.left == 0L && s.sum > 0) "Повернуто" else if (s.got > 0) "Повернуто ${Money.formatShort(s.got, cur)}" else "Ще не повернуто", 12, if (s.left == 0L && s.sum > 0) look.good else look.sub)
            }
            look.line(typed[s.name]?.takeIf { !equal } ?: plain(s.sum), "0", Modifier.width(104.dp), number = true) { v ->
                val t = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10)
                equal = false; typed = typed + (s.name to t)
                onChange(shares.map { if (it.name == s.name) it.copy(sum = Money.parseMinor(t) ?: 0) else it })
            }
            look.round(Icons.Rounded.Check, if (s.done) "Ще не повернуто" else "Повернуто", if (s.done) look.accent else look.soft, if (s.done) look.onAccent else look.ink) { onChange(shares.map { if (it.name == s.name) it.copy(done = !it.done) else it }) }
            look.round(Icons.Rounded.Close, "Прибрати") { typed = typed - s.name; put(shares - s) }
        }
    }
    look.adder("Ім'я людини", ::add)
    val more = known.filter { n -> shares.none { it.name.equals(n, true) } }.take(8)
    if (more.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { more.forEach { n -> look.chip(n, false) { add(n) } } }
    if (shares.isNotEmpty()) {
        val rest = total - shares.sumOf { it.sum }
        Row(verticalAlignment = Alignment.CenterVertically) {
            look.say(if (rest < 0) "Частки більші за всю суму" else "Твоя частка ${Money.formatShort(rest, cur)}", 15, if (rest < 0) look.bad else look.ink, FontWeight.SemiBold, Modifier.weight(1f), lines = 2)
            if (!equal) look.button("Порівну", false) { equal = true; typed = emptyMap(); onChange(even(shares)) }
        }
    }
    look.say("У витратах рахується лише твоя частка. Коли людина переказує гроші на картку, борг закривається сам.", 13, look.sub, lines = 3)
}

/** Which purchase an income pays back. */
@Composable
fun BackEdit(now: Back?, cur: Currency, look: BoardLook, modifier: Modifier = Modifier, find: (String) -> List<Back>, onPick: (Back?) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var q by remember { mutableStateOf("") }
    look.say("Повернені гроші віднімаються від покупки й не рахуються надходженням.", 13, look.sub, lines = 3)
    @Composable fun item(title: String, note: String, sum: String?, on: Boolean, go: () -> Unit) = Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (on) look.accent else look.soft).clickable(role = Role.RadioButton, onClick = go).semantics { selected = on }.padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            look.say(title, 15, if (on) look.onAccent else look.ink, FontWeight.SemiBold)
            look.say(note, 12, if (on) look.onAccent else look.sub)
        }
        sum?.let { look.num(it, 15, if (on) look.onAccent else look.ink) }
    }
    item("Ні, це окреме надходження", "Рахується як завжди", null, now == null) { onPick(null) }
    look.line(q, "Знайти покупку", Modifier.fillMaxWidth()) { q = it }
    fun same(a: Back, b: Back) = a.sum == b.sum && a.title == b.title && a.who == b.who && a.time == b.time
    (listOfNotNull(now.takeIf { q.isEmpty() }) + find(q).filter { now == null || !same(it, now) }).forEach { b ->
        val date = periodName(day(b.time), day(b.time), look.locale)
        item(b.title, b.who?.let { "$it · $date" } ?: date, Money.formatShort(-b.sum, cur), now != null && same(b, now)) { onPick(b) }
    }
}

/** Marks and debts; [open] is the mark that is looked at. */
@Composable
fun ExtraBoard(marks: List<MarkSum>, debts: List<Debt>, owed: Boolean, open: String?, wide: Boolean, look: BoardLook, act: ExtraActions, modifier: Modifier = Modifier, loose: Map<String, Owed> = emptyMap(), people: List<String> = emptyList(), onTab: (Boolean) -> Unit, onOpen: (String?) -> Unit) {
    val mark = marks.firstOrNull { it.name == open }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 10.dp)) {
        if (mark != null) { MarkPage(mark, wide, look, act, onOpen); return@Column }
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(look.soft).padding(4.dp)) {
            listOf("Мітки", "Мені винні").forEachIndexed { i, n ->
                val on = owed == (i == 1)
                Box(Modifier.weight(1f).height(40.dp).clip(CircleShape).background(if (on) look.accent else look.accent.copy(alpha = 0f)).clickable(role = Role.Tab) { onTab(i == 1) }.semantics { selected = on }, Alignment.Center) {
                    look.say(n, 14, if (on) look.onAccent else look.ink, FontWeight.SemiBold)
                }
            }
        }
        if (owed) Debts(debts, loose, people, look, act) else Marks(marks, wide, look, act, onOpen)
    }
}

@Composable
private fun Marks(list: List<MarkSum>, wide: Boolean, look: BoardLook, act: ExtraActions, onOpen: (String?) -> Unit) {
    val today = LocalDate.now()
    Slab(look, look.panel) {
        if (list.isEmpty()) {
            look.say("Міток поки немає", 18, weight = FontWeight.SemiBold)
            look.say("Мітка збирає витрати з різних категорій: поїздка, ремонт, день народження. Їй можна задати дні, і тоді нові витрати отримають її самі.", 14, look.sub, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp), lines = 5)
        }
        look.adder("Нова мітка") { act.add(it); onOpen(it) }
    }
    list.chunked(if (wide) 2 else 1).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            row.forEach { m ->
                Slab(look, look.panel, Modifier.weight(1f), onClick = { onOpen(m.name) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(groupTint(null, m.name)), Alignment.Center) { Mark(MenuIcons.Marks.fill, Color.White, 21.dp) }
                        Column(Modifier.weight(1f)) {
                            look.say(m.name, 17, weight = FontWeight.SemiBold)
                            val note = listOfNotNull(ops(m.ops.size), m.days?.let { periodName(it.from, it.to, look.locale) }).joinToString(" · ")
                            look.say(note, 13, if (m.on(today)) look.good else look.sub)
                        }
                        Column(horizontalAlignment = Alignment.End) { m.sums.take(2).forEach { (c, v) -> look.num(Money.formatShort(v, c), if (m.sums.size > 1) 16 else 19) } }
                    }
                }
            }
            if (wide && row.size == 1) Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun OpLine(title: String, note: String, sum: String, look: BoardLook, good: Boolean = false, end: @Composable () -> Unit = {}, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { look.say(title, 15, weight = FontWeight.Medium); look.say(note, 12, if (good) look.good else look.sub) }
    look.num(sum, 15, if (good) look.sub else look.ink)
    end()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkPage(m: MarkSum, wide: Boolean, look: BoardLook, act: ExtraActions, onOpen: (String?) -> Unit) {
    var name by remember(m.name) { mutableStateOf<String?>(null) }
    var sure by remember(m.name) { mutableStateOf(false) }
    val rename = { name?.trim()?.take(40)?.takeIf { it.isNotEmpty() && it != m.name }?.let { act.rename(m.name, it); onOpen(it) }; name = null }
    Slab(look, look.panel) {
        val edited = name
        if (edited == null) look.say(m.name, 22, weight = FontWeight.Bold, lines = 2)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            look.line(edited, "Назва", Modifier.weight(1f), done = { rename() }) { name = it }
            look.round(Icons.Rounded.Check, "Зберегти", look.accent, look.onAccent) { rename() }
        }
        if (m.sums.isEmpty()) look.say("Витрат ще немає", 15, look.sub, modifier = Modifier.padding(top = 6.dp))
        m.sums.forEach { (c, v) -> look.num(Money.format(v, c), if (m.sums.size > 1) 24 else 34) }
        look.say(ops(m.ops.size), 13, look.sub)
        look.say(m.days?.let { "Нові витрати отримують мітку самі: ${periodName(it.from, it.to, look.locale)}" } ?: "Задай дні, і всі витрати за них отримають цю мітку самі", 14, if (m.on(LocalDate.now())) look.good else look.sub, modifier = Modifier.padding(top = 8.dp), lines = 3)
        FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            look.button(if (m.days == null) "Задати дні" else "Змінити дні", m.days == null) { act.days(m.name) }
            if (name == null) look.button("Перейменувати", false) { name = m.name }
            look.button(if (sure) "Точно видалити?" else "Видалити", false) { if (sure) { act.remove(m.name); onOpen(null) } else sure = true }
        }
    }
    val cats: @Composable (Modifier) -> Unit = { mod ->
        if (m.cats.isNotEmpty()) Slab(look, look.panel, mod) {
            look.say("Категорії", 16, weight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
            m.cats.take(12).forEach { (n, c, v) ->
                val top = m.cats.first { it.second == c }.third
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { look.say(n ?: "Без категорії", 14, modifier = Modifier.weight(1f)); look.num(Money.formatShort(v, c), 14) }
                LoanSteps(v.toFloat() / top.coerceAtLeast(1), 1, groupTint(null, n ?: "Інше"), look.soft, Modifier.padding(top = 5.dp).fillMaxWidth().height(7.dp))
            }
        }
    }
    val list: @Composable (Modifier) -> Unit = { mod ->
        if (m.ops.isNotEmpty()) Slab(look, look.panel, mod) {
            look.say("Операції", 16, weight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            m.ops.take(SHOWN).forEach { t -> day(t.time).let { d -> OpLine(t.description, listOfNotNull(periodName(d, d, look.locale), t.category?.let(look.tr)).joinToString(" · "), Money.formatShort(t.cost, t.currency), look) { act.tx(t.id) } } }
            if (m.ops.size > SHOWN) Box(Modifier.padding(top = 8.dp)) { look.button("Показати всі", false) { act.ops(m.name) } }
        }
    }
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { cats(Modifier.weight(1f)); list(Modifier.weight(1f)) } else { cats(Modifier); list(Modifier) }
}

private const val SHOWN = 20

@Composable
private fun Debts(list: List<Debt>, loose: Map<String, Owed>, people: List<String>, look: BoardLook, act: ExtraActions) {
    val sums = list.flatMap { it.left }.groupBy({ it.first }, { it.second }).map { (c, l) -> c to l.sum() }.sortedByDescending { it.second }
    /** Null while nothing is edited, empty for a new debt. */
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    Slab(look, look.panel) {
        if (list.isEmpty()) {
            look.say("Ніхто нічого не винен", 18, weight = FontWeight.SemiBold)
            look.say("Додай борг тут або відкрий покупку й натисни «Розділити». Борг закриється сам, коли гроші прийдуть на картку.", 14, look.sub, modifier = Modifier.padding(top = 4.dp), lines = 5)
        } else {
            look.say("Мають повернути", 13, look.sub)
            if (sums.isEmpty()) look.say("Усе повернуто", 22, look.good, FontWeight.Bold)
            sums.forEach { (c, v) -> look.num(Money.format(v, c), if (sums.size > 1) 24 else 32) }
        }
        if (edit == null) Box(Modifier.padding(top = 12.dp)) { look.button("Додати борг", true) { edit = "" } }
    }
    edit?.takeIf { it.isEmpty() || it in loose }?.let { id ->
        key(id) { Slab(look, look.panel) { OweEdit(loose[id], people, look, onClose = { edit = null }) { act.owe(id.ifEmpty { null }, it); edit = null } } }
    }
    list.forEach { d ->
        Slab(look, look.panel) {
            Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                look.say(d.who, 18, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (d.open) Column(horizontalAlignment = Alignment.End) { d.left.forEach { (c, v) -> look.num(Money.formatShort(v, c), 19) } } else look.say("Усе повернуто", 14, look.good, FontWeight.SemiBold)
            }
            d.rows.take(SHOWN).forEach { (t, s) ->
                val date = day(t.time).let { periodName(it, it, look.locale) }
                val closed = s.left == 0L
                OpLine(t.description.ifBlank { look.tr("Борг") }, look.tr(date) + " · " + look.tr(if (closed) "Повернуто" else if (s.got > 0) "Повернуто ${Money.formatShort(s.got, t.currency)}" else "Ще не повернуто"), Money.formatShort(if (closed) s.sum else s.left, t.currency), look, closed, {
                    if (!closed || s.done) look.round(Icons.Rounded.Check, if (s.done) "Ще не повернуто" else "Повернуто", if (s.done) look.accent else look.soft, if (s.done) look.onAccent else look.ink) { act.paid(t.id, s.name, !s.done) }
                }) { if (Owed.isId(t.id)) edit = t.id else act.tx(t.id) }
            }
        }
    }
}

private val DATE = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OweEdit(now: Owed?, people: List<String>, look: BoardLook, onClose: () -> Unit, onSave: (Owed?) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    var who by rememberSaveable { mutableStateOf(now?.who.orEmpty()) }
    var sum by rememberSaveable { mutableStateOf(plain(now?.sum ?: 0)) }
    var cur by rememberSaveable { mutableStateOf(now?.cur ?: Currency.UAH) }
    var note by rememberSaveable { mutableStateOf(now?.note.orEmpty()) }
    var date by rememberSaveable { mutableStateOf((now?.let { day(it.time) } ?: LocalDate.now()).format(DATE)) }
    var sure by remember { mutableStateOf(false) }
    val on = runCatching { LocalDate.parse(date.trim(), DATE) }.getOrNull()?.takeIf { it <= LocalDate.now() && it.year >= 2000 }
    val minor = Money.parseMinor(sum) ?: 0
    look.say(if (now == null) "Новий борг" else "Змінити борг", 18, weight = FontWeight.Bold)
    look.line(who, "Ім'я людини", Modifier.fillMaxWidth()) { who = it.take(40) }
    people.filter { !it.equals(who.trim(), true) }.take(6).takeIf { it.isNotEmpty() && who.isBlank() }?.let { l ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { l.forEach { n -> look.chip(n, false) { who = n } } }
    }
    look.line(sum, "Скільки винен", Modifier.fillMaxWidth(), number = true) { v -> sum = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        (listOf(Currency.UAH, Currency.USD, Currency.EUR, Currency.PLN, Currency.GBP) + cur).distinct().forEach { c -> look.chip(c.symbol, c == cur) { cur = c } }
    }
    look.line(note, "За що (необов'язково)", Modifier.fillMaxWidth()) { note = it.take(80) }
    look.line(date, "Дата: 31.12.2026", Modifier.fillMaxWidth()) { date = it.take(10) }
    if (on == null) look.say("Дата має бути минулою або сьогоднішньою, наприклад 05.03.2026", 13, look.bad, lines = 2)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val ready = who.isNotBlank() && minor > 0 && on != null
        look.button("Зберегти", ready) {
            if (ready) {
                val time = now?.time?.takeIf { day(it) == on } ?: if (on == LocalDate.now()) System.currentTimeMillis() else on!!.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                onSave((now ?: Owed("", 0, 0, 0)).copy(who = who.trim(), sum = minor, currency = cur.iso, time = time, note = note.trim()))
            }
        }
        look.button("Скасувати", false) { onClose() }
        if (now != null) look.button(if (sure) "Точно видалити?" else "Видалити", false) { if (sure) onSave(null) else sure = true }
    }
}
