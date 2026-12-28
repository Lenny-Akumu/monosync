package ua.monosync.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Budgets
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import java.time.YearMonth
import kotlin.math.abs

/** Fills the categories that have usual spending and no limit yet. */
internal fun suggestBudgets(state: AppState, c: Currency) {
    val has = state.budgets(c)
    val fresh = state.usualSpending(c).filterKeys { it !in has }.mapValues { Budgets.suggest(it.value) }
    state.setBudgets(fresh, c)
    state.message = if (fresh.isEmpty()) "Немає категорій з витратами без бюджету" else "Заповнено: ${Plural.uk(fresh.size, "категорія", "категорії", "категорій")}"
}

@Composable
internal fun NoBudget(state: AppState, c: Currency, spent: Long) {
    val p = LocalPal.current
    Panel(Modifier.fillMaxWidth(), padding = 40.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 16.dp.toPx()
                    drawArc(p.panel2, 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18.dp.toPx(), 21.dp.toPx()))))
                }
                Icon(Icons.Rounded.Savings, null, tint = p.accent, modifier = Modifier.size(60.dp))
            }
            T("Бюджету ще немає: ${tr(c.title)}", size = 24.sp, weight = FontWeight.Bold)
            T(if (spent > 0) "Цього місяця вже пішло ${Money.formatShort(spent, c)}. Постав ліміти, і тут буде видно, скільки лишилось на день" else "Постав ліміти, і тут буде видно, скільки лишилось на день", color = p.sub, maxLines = 2)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Налаштувати бюджет", { state.budgetSetup = c }, primary = true, icon = Icons.Rounded.Tune)
                Btn("Підібрати за витратами", { suggestBudgets(state, c); state.budgetSetup = c }, icon = Icons.Rounded.AutoFixHigh)
            }
        }
    }
}

@Composable
internal fun BudgetSetup(state: AppState, c: Currency) {
    val p = LocalPal.current
    val limits = state.budgets(c)
    val usual = remember(state.db, c) { state.usualSpending(c) }
    val order = remember(c) { state.categories.sortedWith(compareByDescending<String> { limits[it] ?: 0L }.thenByDescending { usual[it] ?: 0L }) }
    val names = order + (state.categories + limits.keys).distinct().filter { it !in order }
    val top = maxOf(limits.values.maxOrNull() ?: 0, usual.values.maxOrNull() ?: 0)
    var scale by remember(c) { mutableStateOf(Budgets.scale(top)) }
    LaunchedEffect(top) { if (top >= scale) scale = Budgets.scale(top) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 960.dp
        Column {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBtn(Icons.Rounded.ArrowBack, "Назад", { state.budgetSetup = null })
                T("Налаштування бюджетів", size = if (wide) 30.sp else 24.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Btn("Підібрати за витратами", { suggestBudgets(state, c) }, icon = Icons.Rounded.AutoFixHigh)
                Btn("Готово", { state.budgetSetup = null }, icon = Icons.Rounded.Check, primary = true)
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (wide) T("Валюта бюджету", color = p.sub)
                CurrencySwitch(state, c)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(3.dp, 16.dp).background(p.sub, CircleShape))
                T("скільки йде зазвичай", color = p.sub, size = 13.sp)
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Panel(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
                    LazyColumn(Modifier.weight(1f)) { items(names, { "${c.iso} $it" }) { LimitRow(state, it, limits[it] ?: 0, usual[it] ?: 0, scale, c, wide) { v -> state.setBudget(it, v, c) } } }
                }
                if (wide) Column(Modifier.width(330.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) { Total(state, c, limits); Others(state, c, Modifier.weight(1f)) }
            }
        }
    }
}

/** Which currency is being set up; the white thumb slides to the chosen one. */
@Composable
private fun CurrencySwitch(state: AppState, c: Currency) {
    val p = LocalPal.current
    val list = (state.budgetCurrencies + c).distinct().sortedBy { it.ordinal }
    val w = 128.dp
    val at by animateDpAsState(w * list.indexOf(c), tween(260))
    Box(Modifier.clip(RoundedCornerShape(30.dp)).background(p.panel2).border(1.dp, p.line, RoundedCornerShape(30.dp)).padding(4.dp)) {
        Box(Modifier.offset(x = at).size(w, 52.dp).clip(RoundedCornerShape(26.dp)).background(p.ink))
        Row {
            list.forEach { x ->
                val ink by animateColorAsState(if (x == c) p.bg.copy(alpha = 1f) else p.ink)
                val sum = state.budgets(x).values.sum()
                Row(Modifier.size(w, 52.dp).clip(RoundedCornerShape(26.dp)).tap { state.budgetSetup = x }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    T(x.symbol, color = ink, size = if (x.symbol.length > 2) 12.sp else 18.sp, weight = FontWeight.Bold)
                    Column {
                        T(x.title, color = ink, size = 13.sp, weight = FontWeight.SemiBold)
                        T(if (sum > 0) Money.formatShort(sum, x) else "без бюджету", color = ink.copy(alpha = 0.65f), size = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LimitRow(state: AppState, name: String, limit: Long, usual: Long, scale: Long, c: Currency, wide: Boolean, onLimit: (Long) -> Unit) {
    val p = LocalPal.current
    var drag by remember { mutableStateOf<Long?>(null) }
    val v = drag ?: limit
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(categoryTint(name)).tap("Змінити іконку") { state.editingIcon = name }, contentAlignment = Alignment.Center) { Icon(state.categoryIcon(name), null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        Column(Modifier.width(if (wide) 170.dp else 130.dp)) {
            T(name, size = 15.sp, weight = FontWeight.SemiBold)
            T(if (usual > 0) "зазвичай ${Money.formatShort(usual, c)}" else "витрат не було", color = p.sub, size = 12.sp)
        }
        LimitSlider(v, usual, scale, categoryTint(name), Modifier.weight(1f), { drag = it }) { drag?.let(onLimit); drag = null }
        LimitField(v, c, onLimit)
    }
}

@Composable
private fun LimitSlider(v: Long, usual: Long, scale: Long, color: Color, modifier: Modifier, onDrag: (Long) -> Unit, onEnd: () -> Unit) {
    val p = LocalPal.current
    val part by animateFloatAsState((v.toFloat() / scale).coerceIn(0f, 1f), tween(120))
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    Canvas(
        modifier.height(40.dp).pointerHoverIcon(PointerIcon.Hand).pointerInput(scale) {
            val r = 12.dp.toPx()
            fun at(x: Float) {
                val raw = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * scale.toDouble()
                val s = Budgets.step(raw.toLong())
                drag(Math.round(raw / s) * s)
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume(); at(down.position.x)
                horizontalDrag(down.id) { it.consume(); at(it.position.x) }
                end()
            }
        },
    ) {
        val r = 12.dp.toPx(); val h = 10.dp.toPx(); val y = size.height / 2
        val x = r + (size.width - 2 * r) * part
        drawRoundRect(p.panel2, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h))
        drawRoundRect(color, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h))
        if (usual > 0) drawLine(p.sub, Offset(r + (size.width - 2 * r) * (usual.toFloat() / scale).coerceIn(0f, 1f), y - 11.dp.toPx()), Offset(r + (size.width - 2 * r) * (usual.toFloat() / scale).coerceIn(0f, 1f), y + 11.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(Color.Black.copy(alpha = 0.22f), r + 1.5f.dp.toPx(), Offset(x, y + 1.dp.toPx()))
        drawCircle(Color.White, r, Offset(x, y))
    }
}

@Composable
private fun LimitField(v: Long, c: Currency, onLimit: (Long) -> Unit) {
    val p = LocalPal.current
    var focus by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(v, focus) { if (!focus) text = if (v > 0) (if (v % 100 == 0L) Money.formatShort(v, null) else Money.format(v, null)) else "" }
    Row(
        Modifier.width(126.dp).height(42.dp).clip(RoundedCornerShape(14.dp)).background(p.panel2).border(1.5.dp, if (focus) p.accent else Color.Transparent, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) T("0", color = p.sub, size = 16.sp, weight = FontWeight.SemiBold)
            BasicTextField(
                text,
                { s ->
                    text = s.filter { it.isDigit() || it in ".,  " }.take(11)
                    if (text.isBlank()) onLimit(0) else Money.parseMinor(text)?.let(onLimit)
                },
                singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focus = it.isFocused },
            )
        }
        T(c.symbol, color = p.sub, size = 15.sp)
    }
}

@Composable
private fun Total(state: AppState, c: Currency, limits: Map<String, Long>) {
    val p = LocalPal.current
    val sum = limits.values.sum()
    val before = state.spentIn(YearMonth.now().minusMonths(1), c.iso)
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Разом на місяць", color = p.sub)
            Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 22.dp.toPx(); val box = Size(size.width - w, size.height - w); val at = Offset(w / 2, w / 2)
                    if (sum <= 0) drawArc(p.panel2, 0f, 360f, false, at, box, style = Stroke(w))
                    var from = -90f
                    limits.entries.sortedByDescending { it.value }.forEach { (n, v) ->
                        val turn = 360f * v / sum.coerceAtLeast(1)
                        drawArc(categoryTint(n), from, (turn - if (limits.size > 1) 1.5f else 0f).coerceAtLeast(0.5f), false, at, box, style = Stroke(w))
                        from += turn
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(Money.formatShort(rolled(sum), c), size = 25.sp, weight = FontWeight.Bold)
                    T(Plural.uk(limits.size, "категорія", "категорії", "категорій"), color = p.sub, size = 12.sp)
                }
            }
            if (before > 0) {
                T("Минулого місяця пішло ${Money.formatShort(before, c)}", color = p.sub, size = 13.sp)
                if (sum > 0) T(if (sum >= before) "запас ${Money.formatShort(sum - before, c)}" else "на ${Money.formatShort(abs(before - sum), c)} більше за бюджет", color = if (sum >= before) p.good else p.bad, size = 13.sp, weight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Others(state: AppState, c: Currency, modifier: Modifier) {
    val p = LocalPal.current
    val others = state.budgetCurrencies.filter { it != c }
    Panel(modifier.fillMaxWidth()) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T(if (others.isEmpty()) "Одна валюта" else "Інші валюти", size = 16.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            if (others.isEmpty()) T("Коли з'явиться картка чи готівка в іншій валюті, їй можна буде задати окремий бюджет", color = p.sub, size = 13.sp, maxLines = 4)
            others.forEach { x ->
                val list = state.budgets(x)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).tap { state.budgetSetup = x }.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(p.panel2), contentAlignment = Alignment.Center) { T(x.symbol, size = if (x.symbol.length > 2) 12.sp else 18.sp, weight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) {
                        T(if (list.isEmpty()) "Без бюджету" else "${Money.formatShort(list.values.sum(), x)} на місяць", weight = FontWeight.SemiBold)
                        T(if (list.isEmpty()) "витрачено ${Money.formatShort(state.spentIn(YearMonth.now(), x.iso), x)}" else Plural.uk(list.size, "категорія", "категорії", "категорій"), color = p.sub, size = 12.sp)
                    }
                    if (list.isEmpty()) Box(Modifier.clip(CircleShape).background(p.accent).padding(horizontal = 14.dp, vertical = 7.dp)) { T("Додати", color = p.onAccent, size = 13.sp, weight = FontWeight.SemiBold) }
                    else Icon(Icons.Rounded.ChevronRight, null, tint = p.sub)
                }
            }
            if (state.prefs.linkKey != null) Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.panel2).padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Sync, null, tint = p.accent, modifier = Modifier.size(20.dp))
                T("Бюджети однакові на телефоні й комп'ютері", size = 13.sp, maxLines = 2)
            }
        }
    }
}
