package ua.monosync.ui.screens

import ua.monosync.data.db.gain
import ua.monosync.data.db.more
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ua.monosync.common.groupTint
import ua.monosync.core.Budgets
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.data.db.limit
import ua.monosync.data.db.limits
import ua.monosync.data.db.spentByCategory
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.dayOf
import ua.monosync.ui.components.image
import ua.monosync.ui.theme.LocalLook
import ua.monosync.ui.theme.LocalMoneyColors
import java.time.YearMonth

fun budgetCurrencies(accounts: List<AccountEntity>, categories: List<CategoryEntity>, main: Currency): List<Currency> =
    (accounts.filter { it.confirmed && !it.hidden && !it.isJar }.map { it.cur } + categories.flatMap { it.limits(main).keys }).distinct().sortedBy { it.ordinal }

/** A limit for every category as an envelope, separate for each currency. */
@Composable
fun BudgetsScreen(
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    main: Currency,
    start: Currency,
    fill: Boolean,
    onBack: () -> Unit,
    onLimits: (Currency, Map<String, Long>) -> Unit,
    onLeave: (Map<String, Long>) -> Unit,
    onNewCategory: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var iso by rememberSaveable { mutableStateOf(start.iso) }
    val cur = Currency.byIso(iso) ?: main
    // Quick taps must not wait for the database.
    val draft = remember { mutableStateMapOf<Pair<Int, String>, Long>() }
    val unsent = remember { mutableStateMapOf<String, Long>() }
    fun limitOf(c: CategoryEntity, x: Currency) = draft[x.iso to c.id] ?: c.limit(x, main)
    fun set(limits: Map<String, Long>) {
        limits.forEach { (id, v) -> draft[iso to id] = v; if (cur == main) unsent[id] = v }
        onLimits(cur, limits)
    }

    val send by rememberUpdatedState(onLeave)
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        fun flush() { if (unsent.isNotEmpty()) { send(unsent.toMap()); unsent.clear() } }
        val watch = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) flush() }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); flush() }
    }

    val currencies = remember(accounts, categories, main, iso) { (budgetCurrencies(accounts, categories, main) + cur).distinct().sortedBy { it.ordinal } }
    val visible = remember(accounts) { accounts.filter { it.confirmed && !it.hidden }.map { it.id }.toSet() }
    val byMonth = remember(transactions, visible, cur) { transactions.filter { it.accountId in visible && it.cur == cur }.groupBy { YearMonth.from(dayOf(it.time)) } }
    val past = (1L..3L).map { YearMonth.now().minusMonths(it) }
    val usual = remember(byMonth) {
        fun of(ym: YearMonth) = byMonth[ym].orEmpty().filter { it.kind == Kind.EXPENSE }.spentByCategory().mapValues { it.value.first }
        Budgets.usual(past.map(::of), of(YearMonth.now()))
    }
    val income = remember(byMonth) {
        fun of(ym: YearMonth) = byMonth[ym].orEmpty().filter { it.kind == Kind.INCOME }.sumOf { it.gain }.let { if (it > 0) mapOf("" to it) else emptyMap() }
        Budgets.usual(past.map(::of), of(YearMonth.now()))[""] ?: 0
    }
    fun suggest() {
        val fresh = categories.filter { limitOf(it, cur) <= 0 }.mapNotNull { c -> usual[c.id]?.let { c.id to Budgets.suggest(it) } }.toMap()
        if (fresh.isNotEmpty()) set(fresh)
    }
    var filled by rememberSaveable { mutableStateOf(!fill) }
    LaunchedEffect(usual, categories) { if (!filled && usual.isNotEmpty() && categories.isNotEmpty()) { filled = true; suggest() } }

    // The order stays while the limits change under the fingers.
    val order = remember(cur, categories.size, usual) { categories.sortedWith(compareByDescending<CategoryEntity> { limitOf(it, cur) > 0 }.thenByDescending { maxOf(limitOf(it, cur), usual[it.id] ?: 0) }).map { it.id } }
    val byId = categories.associateBy { it.id }
    val rows = order.mapNotNull { byId[it] }
    val total = categories.sumOf { limitOf(it, cur) }
    var typing by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Box {
            SubScreenBar("Бюджети", onBack)
            FilledTonalIconButton(onClick = ::suggest, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 8.dp)) { Icon(Icons.Rounded.AutoFixHigh, ua.monosync.i18n.tr("Підібрати за витратами")) }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(158.dp), Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp + (ua.monosync.ui.components.LocalFinance.current ?: WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())),
            horizontalArrangement = Arrangement.spacedBy(11.dp), verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (currencies.size > 1 || total > 0) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        currencies.forEach { c ->
                            val sum = categories.sumOf { limitOf(it, c) }
                            Wallet(c, sum, categories.count { limitOf(it, c) > 0 }, c == cur) { iso = c.iso }
                        }
                    }
                    if (total > 0) Split(rows.map { it to limitOf(it, cur) }.filter { it.second > 0 }, total, income, cur)
                    else Text("Постав ліміт категоріям або натисни чарівну паличку: вона підбере суми за твоїми витратами", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            items(rows, key = { it.id }) { c ->
                val v = limitOf(c, cur)
                val icon = c.image()
                val tint = groupTint(c.groupKey, c.name)
                if (v > 0) Envelope(c.name, icon, tint, v, usual[c.id] ?: 0, cur, onLess = { set(mapOf(c.id to Budgets.less(v))) }, onMore = { set(mapOf(c.id to Budgets.more(v))) }, onType = { typing = c.id })
                else EmptyEnvelope(c.name, icon, tint, usual[c.id] ?: 0, cur) { val u = usual[c.id] ?: 0; if (u > 0) set(mapOf(c.id to Budgets.suggest(u))) else typing = c.id }
            }
            item { EmptyEnvelope("Нова категорія", Icons.Rounded.Add, scheme.onSurfaceVariant, 0, cur, onNewCategory) }
        }
    }
    typing?.let { id -> byId[id]?.let { c ->
        var text by rememberSaveable(id) { mutableStateOf(limitOf(c, cur).takeIf { it > 0 }?.let { Money.toDecimal(it).toPlainString() }.orEmpty()) }
        val v = if (text.isBlank()) 0L else Money.parseMinor(text)
        AlertDialog(
            onDismissRequest = { typing = null },
            title = { Text(c.name) },
            text = {
                OutlinedTextField(
                    text, { s -> text = s.filter { it.isDigit() || it in ".," }.take(10) }, singleLine = true,
                    label = { Text("${cur.symbol} на місяць") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            },
            confirmButton = { TextButton(enabled = v != null, onClick = { set(mapOf(id to (v ?: 0))); typing = null }) { Text("Зберегти") } },
            dismissButton = { TextButton(onClick = { set(mapOf(id to 0)); typing = null }) { Text("Прибрати") } },
        )
    } }
}

@Composable
private fun number(size: Int, color: Color = Color.Unspecified) = TextStyle(
    fontFamily = LocalLook.current.display, fontWeight = if (LocalLook.current.bento) FontWeight.Bold else FontWeight.Black, fontSize = size.sp, color = color, fontFeatureSettings = "tnum",
)

@Composable
private fun Wallet(c: Currency, sum: Long, n: Int, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (on) scheme.inverseSurface else scheme.surfaceContainerLow, label = "wallet")
    val fg = if (on) scheme.inverseOnSurface else scheme.onSurface
    Column(Modifier.width(172.dp).clip(RoundedCornerShape(26.dp)).background(bg).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(c.title, style = MaterialTheme.typography.labelLarge, color = fg.copy(alpha = 0.7f), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (on) Icon(Icons.Rounded.Check, null, tint = fg, modifier = Modifier.size(20.dp))
        }
        FitLine(if (sum > 0) Money.formatShort(sum, c) else "Немає", number(25, fg))
        Text(if (n > 0) Plural.uk(n, "конверт", "конверти", "конвертів") else "додати", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f))
    }
}

@Composable
private fun Split(parts: List<Pair<CategoryEntity, Long>>, total: Long, income: Long, cur: Currency) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val free = income - total
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (income > 0) Row {
            Text("${Money.formatShort(total, cur)} з ${Money.formatShort(income, cur)} доходу", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (free >= 0) "ще ${Money.formatShort(free, cur)} вільно" else "на ${Money.formatShort(-free, cur)} більше", style = MaterialTheme.typography.labelLarge, color = if (free >= 0) money.income else money.warning, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().height(16.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            parts.forEach { (c, v) -> Box(Modifier.weight(v.toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(groupTint(c.groupKey, c.name))) }
            if (free > 0) Box(Modifier.weight(free.toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(scheme.surfaceContainerHighest))
        }
    }
}

@Composable
private fun Envelope(name: String, icon: ImageVector, tint: Color, v: Long, usual: Long, cur: Currency, onLess: () -> Unit, onMore: () -> Unit, onType: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(26.dp)).background(tint).drawBehind {
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width / 2, size.height * 0.42f); lineTo(size.width, 0f); close() }, Color.White.copy(alpha = 0.13f))
        }.clickable(onClick = onType).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.weight(1f))
        FitLine(Money.formatShort(v, cur), number(26, Color.White).copy(textAlign = TextAlign.Center))
        Text(if (usual > 0) "зазвичай ${Money.formatShort(usual, cur)}" else "витрат не було", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Round(Icons.Rounded.Remove, "Менше", onLess)
            Round(Icons.Rounded.Add, "Більше", onMore)
        }
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, ua.monosync.i18n.tr(label), tint = Color.White, modifier = Modifier.size(20.dp)) }

@Composable
private fun EmptyEnvelope(name: String, icon: ImageVector, tint: Color, usual: Long, cur: Currency, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.outlineVariant
    Column(
        Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(26.dp)).drawBehind {
            val w = 2.dp.toPx()
            drawRoundRect(line, cornerRadius = CornerRadius(26.dp.toPx()), style = Stroke(w * 2, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))))
        }.clickable(onClick = onClick).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = scheme.onSurface, modifier = Modifier.size(22.dp)) }
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(if (usual > 0) "зазвичай ${Money.formatShort(usual, cur)}" else "Додати", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
    }
}
