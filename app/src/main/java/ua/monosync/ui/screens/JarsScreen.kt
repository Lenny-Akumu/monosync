package ua.monosync.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.semantics.Role
import ua.monosync.common.LocalSlosh
import ua.monosync.common.jarSign
import ua.monosync.common.roadSign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.monosync.common.Road
import ua.monosync.common.jarIcon
import ua.monosync.common.JarGlass
import ua.monosync.common.TintPicker
import ua.monosync.common.jarColor
import ua.monosync.common.jarOwnColor
import ua.monosync.common.jarSkin
import ua.monosync.common.jarTint
import ua.monosync.i18n.tr
import ua.monosync.ui.theme.pickerInk
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.luminance
import ua.monosync.core.Currency
import ua.monosync.core.JarMove
import ua.monosync.core.Jars
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.Uk
import ua.monosync.ui.components.dayOf
import ua.monosync.ui.components.isWide
import ua.monosync.ui.components.rememberSlosh
import ua.monosync.ui.theme.LocalMoneyColors
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private class JarInfo(val a: AccountEntity, val month: Long, val due: YearMonth?) {
    val name = Jars.title(a.name)
    val saved = a.balance ?: 0
    val goal = a.goal?.takeIf { it > 0 }
    val rest = goal?.let { (it - saved).coerceAtLeast(0) }
    val part = goal?.let { saved.toFloat() / it } ?: 0f
}

private fun monthText(m: YearMonth): String =
    DateTimeFormatter.ofPattern(if (m < YearMonth.now().plusMonths(11)) "LLLL" else "LLLL yyyy", Uk).format(m.atDay(1)).lowercase()

@Composable
fun JarsScreen(accounts: List<AccountEntity>, transactions: List<TransactionEntity>, glass: Boolean, onGlass: (Boolean) -> Unit, onBack: () -> Unit, onTint: (AccountEntity, String?) -> Unit = { _, _ -> }, onOpen: (AccountEntity) -> Unit) {
    var paint by rememberSaveable { mutableStateOf<String?>(null) }
    val jars = remember(accounts, transactions) {
        val now = YearMonth.now()
        val list = accounts.filter { it.isJar && it.confirmed && !it.hidden }.sortedBy { it.sortOrder }
        val ids = list.map { it.id }.toSet()
        val rows = transactions.filter { it.kind == Kind.TRANSFER || it.accountId in ids || "«" in it.description }
            .map { JarMove(it.accountId, it.transferAccountId, it.description, it.amount, it.currency, YearMonth.from(dayOf(it.time))) }
        list.map { j ->
            val saved = Jars.saved(j.id, j.name, j.currency, rows)
            JarInfo(j, saved[now] ?: 0, Jars.reached(j.balance ?: 0, j.goal, Jars.pace(saved, now), now))
        }
    }
    val slosh = rememberSlosh(jars.isNotEmpty() && (glass || paint != null))
    CompositionLocalProvider(LocalSlosh provides slosh) {
    SubScreenWith({ SubScreenBar("Банки", onBack) { if (jars.isNotEmpty()) ViewSwitch(glass, onGlass) } }) {
        if (jars.isEmpty()) { Hint("Банок поки немає. Створи банку в monobank, і вона з'явиться тут після синхронізації"); return@SubScreenWith }
        fun by(v: (JarInfo) -> Long) = jars.groupBy { it.a.cur }.map { (c, l) -> c to l.sumOf(v) }.sortedBy { it.first.ordinal }
        val plus = jars.any { it.month > 0 }
        TwoPanes({
            Row(Modifier.height(IntrinsicSize.Max).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Відкладено", by { it.saved }.map { (c, v) -> Money.formatShort(v, c) })
                Tile("Цей місяць", by { it.month }.map { (c, v) -> (if (v > 0) "+" else "") + Money.formatShort(v, c) }, if (plus) LocalMoneyColors.current.income else Color.Unspecified)
            }
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!glass) jars.forEachIndexed { i, j -> JarRoad(j, i, { paint = j.a.id }) { onOpen(j.a) } }
                else jars.withIndex().chunked(2).forEach { line ->
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        line.forEach { (i, j) -> JarTile(j, i, { paint = j.a.id }) { onOpen(j.a) } }
                        if (line.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    jars.indexOfFirst { it.a.id == paint }.takeIf { it >= 0 }?.let { i ->
        val a = jars[i].a
        AlertDialog(
            onDismissRequest = { paint = null },
            title = { Text("Колір банки") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    JarGlass(jars[i].name, jars[i].goal?.let { jars[i].part }, jarColor(a.skin, i), isDark(), bigNumber(26), Modifier.size(120.dp, 138.dp))
                    Text(jars[i].name, style = MaterialTheme.typography.titleMedium)
                    TintPicker(jarOwnColor(a.skin), jarTint(i), pickerInk(), Modifier.fillMaxWidth()) { onTint(a, it?.let(::jarSkin)) }
                }
            },
            confirmButton = { TextButton(onClick = { paint = null }) { Text("Готово") } },
        )
    }
    }
}

@Composable
internal fun isDark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
internal fun RowScope.Tile(title: String, values: List<String>, color: Color = Color.Unspecified) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(scheme.surfaceContainerLow).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        values.forEachIndexed { i, v -> FitLine(v, bigNumber(if (i == 0) 25 else 19, color)) }
    }
}

/** Bars or jars, in the corner of the page. */
@Composable
private fun ViewSwitch(glass: Boolean, pick: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.padding(end = 12.dp).clip(CircleShape).background(scheme.surfaceContainerHigh).padding(4.dp)) {
        listOf(false to roadSign, true to jarSign).forEach { (id, icon) ->
            val on = glass == id
            Box(Modifier.size(40.dp, 32.dp).clip(CircleShape).background(if (on) scheme.inverseSurface else Color.Transparent).selectable(on, role = Role.RadioButton) { pick(id) }, contentAlignment = Alignment.Center) {
                Icon(icon, tr(if (id) "Вигляд: банка" else "Вигляд: боковий графік"), tint = if (on) scheme.inverseOnSurface else scheme.onSurface, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.JarTile(j: JarInfo, i: Int, onPaint: () -> Unit, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)).background(scheme.surfaceContainerLow)
            .combinedClickable(onLongClickLabel = tr("Змінити колір"), onLongClick = onPaint, onClick = onClick).padding(horizontal = 12.dp, vertical = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(j.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        JarGlass(j.name, j.goal?.let { j.part }, jarColor(j.a.skin, i), isDark(), bigNumber(22), Modifier.padding(top = 10.dp, bottom = 8.dp).size(96.dp, 122.dp))
        FitLine(Money.formatShort(j.saved, j.a.cur), bigNumber(20))
        Text(
            when {
                j.goal == null -> "Без цілі"
                j.rest == 0L -> "Ціль досягнуто"
                j.due != null -> "з ${Money.formatShort(j.goal, j.a.cur)}, ${monthText(j.due)}"
                else -> "з ${Money.formatShort(j.goal, j.a.cur)}"
            }, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun JarRoad(j: JarInfo, i: Int, onPaint: () -> Unit, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val part by animateFloatAsState(if (shown) j.part.coerceIn(0f, 1f) else 0f, tween(700, i * 70), label = "road")
    Road(part, jarColor(j.a.skin, i), scheme.surfaceContainerLow, RoundedCornerShape(28.dp), Modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(28.dp)).clickable(onClick = onClick)) { over ->
        val ink = if (over) Color.White else scheme.onSurface
        val sub = if (over) Color.White.copy(alpha = 0.85f) else scheme.onSurfaceVariant
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (over) Color.Black.copy(alpha = 0.3f) else scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) { Icon(jarIcon(j.name), null, tint = ink, modifier = Modifier.size(19.dp)) }
                    Text(j.name, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FitLine(Money.formatShort(j.saved, j.a.cur), bigNumber(27, ink))
                Text(
                    when {
                        j.rest == null -> "Без цілі"
                        j.rest == 0L -> "Ціль досягнуто"
                        j.due != null -> "ще ${Money.formatShort(j.rest, j.a.cur)}, ${monthText(j.due)}"
                        else -> "ще ${Money.formatShort(j.rest, j.a.cur)}"
                    }, style = MaterialTheme.typography.labelLarge, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (j.goal != null) Text("${(j.part * 100).toInt().coerceAtMost(999)}%", style = bigNumber(24, ink), modifier = Modifier.padding(start = 10.dp))
            IconButton(onClick = onPaint, modifier = Modifier.padding(start = 4.dp)) { Icon(Icons.Rounded.Palette, tr("Змінити колір"), tint = if (j.part > 0.95f) ink else scheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
        }
    }
}
