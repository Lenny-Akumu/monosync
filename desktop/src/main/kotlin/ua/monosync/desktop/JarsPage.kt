package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.Road
import ua.monosync.common.jarIcon
import ua.monosync.common.JarGlass
import ua.monosync.common.TintPicker
import ua.monosync.common.jarColor
import ua.monosync.common.jarOwnColor
import ua.monosync.common.jarSkin
import ua.monosync.common.jarSign
import ua.monosync.common.roadSign
import ua.monosync.common.jarTint
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.ui.text.TextStyle
import ua.monosync.core.Currency
import ua.monosync.core.JarMove
import ua.monosync.core.Jars
import ua.monosync.core.Money
import ua.monosync.core.Plural
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

class JarInfo(val a: Account, val cur: Currency, val month: Long, val due: YearMonth?) {
    val name = Jars.title(a.name)
    val goal = a.goal?.takeIf { it > 0 }
    val rest = goal?.let { (it - a.balance).coerceAtLeast(0) }
    val part = goal?.let { a.balance.toFloat() / it } ?: 0f
}

fun jarInfo(state: AppState): List<JarInfo> {
    val now = YearMonth.now()
    val from = state.monthStart(now.minusMonths(3))
    val zone = ZoneId.systemDefault()
    val ids = state.jars.map { it.id }.toSet()
    val rows = state.db.txs.filter { it.time >= from && (it.isTransfer || it.accountId in ids || "«" in it.description) }
        .map { JarMove(it.accountId, it.transferId, it.description, it.amount, it.currency, YearMonth.from(Instant.ofEpochMilli(it.time).atZone(zone))) }
    return state.jars.map { j ->
        val saved = Jars.saved(j.id, j.name, j.currency, rows)
        JarInfo(j, state.cur(j), saved[now] ?: 0, Jars.reached(j.balance, j.goal, Jars.pace(saved, now), now))
    }
}

fun dueMonth(m: YearMonth): String = monthName(m, if (m.year == YearMonth.now().year || m < YearMonth.now().plusMonths(11)) "LLLL" else "LLLL yyyy").lowercase()

@Composable
fun JarsScreen(state: AppState) {
    val p = LocalPal.current
    val jars = remember(state.db) { jarInfo(state) }
    Column(Modifier.fillMaxSize()) {
        Header("Банки", if (jars.isEmpty()) null else Plural.uk(jars.size, "банка", "банки", "банок")) { if (jars.isNotEmpty()) ViewSwitch(state) }
        if (jars.isEmpty()) {
            T("Банок поки немає", size = 18.sp, weight = FontWeight.SemiBold)
            T("Створи банку в monobank, і вона з'явиться тут після синхронізації", color = p.sub, maxLines = 3, modifier = Modifier.padding(top = 6.dp))
            return
        }
        fun by(v: (JarInfo) -> Long) = jars.groupBy { it.cur }.map { (c, l) -> c to l.sumOf(v) }.sortedBy { it.first.ordinal }
        val next = jars.filter { it.due != null }.minByOrNull { it.due!! }
        Row(Modifier.height(IntrinsicSize.Max).padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Fact("Відкладено", by { it.a.balance }.map { (c, v) -> Money.formatShort(v, c) })
            Fact("Цього місяця", by { it.month }.map { (c, v) -> (if (v > 0) "+" else "") + Money.formatShort(v, c) }, p.good.takeIf { jars.sumOf { it.month } > 0 })
            Fact("До всіх цілей", by { it.rest ?: 0 }.map { (c, v) -> Money.formatShort(v, c) })
            Fact("Найближча ціль", next?.let { listOf(it.name, dueMonth(it.due!!)) } ?: listOf("—"))
        }
        if (state.prefs.jarGlass) BoxWithConstraints(Modifier.weight(1f)) {
            val columns = (maxWidth / 250.dp).toInt().coerceIn(2, 6)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                jars.withIndex().chunked(columns).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        line.forEach { (i, j) -> Box(Modifier.weight(1f)) { JarActions(state, j) { JarTile(state, j, i) } } }
                        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else BoxWithConstraints(Modifier.weight(1f)) {
            val h = ((maxHeight - 16.dp * (jars.size - 1)) / jars.size).coerceIn(112.dp, 190.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                jars.forEachIndexed { i, j ->
                    JarActions(state, j) { JarRoad(state, j, i, Modifier.fillMaxWidth().height(h)) }
                }
            }
        }
    }
}

@Composable
private fun JarActions(state: AppState, j: JarInfo, content: @Composable () -> Unit) = ContextMenuArea(items = {
    listOf(
        MenuItem(tr("Показати операції"), Icons.Rounded.ReceiptLong) { state.drill(OpsFilter(query = j.name)) },
        MenuItem(tr("Змінити колір"), Icons.Rounded.Palette) { state.editingJar = j.a.id },
    )
}, content = content)

/** Bars or jars, in the corner of the page. */
@Composable
private fun ViewSwitch(state: AppState) {
    val p = LocalPal.current
    Row(Modifier.clip(CircleShape).background(p.panel2).padding(4.dp)) {
        listOf(false to roadSign, true to jarSign).forEach { (id, icon) ->
            val on = state.prefs.jarGlass == id
            Box(Modifier.size(42.dp, 32.dp).clip(CircleShape).background(if (on) p.ink else Color.Transparent).tap(if (id) "Вигляд: банка" else "Вигляд: боковий графік") { state.updatePrefs { it.copy(jarGlass = id) } }, contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (on) p.bg.copy(alpha = 1f) else p.ink, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun JarTile(state: AppState, j: JarInfo, i: Int) {
    val p = LocalPal.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(p.radius.dp)).background(p.panel).tap(lift = true) { state.drill(OpsFilter(query = j.name)) }.padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        T(j.name, size = 16.sp, weight = FontWeight.SemiBold)
        JarGlass(j.name, j.goal?.let { j.part }, jarColor(j.a.skin, i), p.dark, TextStyle(fontFamily = if (p.cash) Onest else null, fontSize = 27.sp), Modifier.padding(top = 12.dp, bottom = 10.dp).size(126.dp, 160.dp))
        T(Money.formatShort(j.a.balance, j.cur), size = 24.sp, weight = FontWeight.Bold)
        T(
            when {
                j.goal == null -> "Без цілі"
                j.rest == 0L -> "Ціль досягнуто"
                j.due != null -> "з ${Money.formatShort(j.goal, j.cur)}, ${dueMonth(j.due)}"
                else -> "з ${Money.formatShort(j.goal, j.cur)}"
            }, color = p.sub, size = 13.sp,
        )
    }
}

@Composable
private fun RowScope.Fact(title: String, values: List<String>, color: Color? = null) {
    val p = LocalPal.current
    Panel(Modifier.weight(1f).fillMaxHeight(), padding = 18.dp) {
        T(title, color = p.sub, size = 13.sp)
        values.forEach { T(it, size = if (values.size > 1) 18.sp else 21.sp, weight = FontWeight.Bold, color = color ?: p.ink) }
    }
}

@Composable
private fun JarRoad(state: AppState, j: JarInfo, i: Int, modifier: Modifier) {
    val p = LocalPal.current
    Road(grown(j.part.coerceIn(0f, 1f), i * 60), jarColor(j.a.skin, i), p.panel, RoundedCornerShape(p.radius.dp), modifier.tap(lift = true) { state.drill(OpsFilter(query = j.name)) }) { over ->
        val ink = if (over) Color.White else p.ink
        val sub = if (over) Color.White.copy(alpha = 0.85f) else p.sub
        Row(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(if (over) Color.Black.copy(alpha = 0.3f) else p.panel2), contentAlignment = Alignment.Center) { Icon(jarIcon(j.name), null, tint = ink, modifier = Modifier.size(30.dp)) }
            Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
                T(j.name, color = ink, size = 22.sp, weight = FontWeight.SemiBold)
                T(
                    when {
                        j.rest == null -> "Без цілі"
                        j.rest == 0L -> "Ціль досягнуто"
                        j.due != null -> "ще ${Money.formatShort(j.rest, j.cur)}, орієнтовно ${dueMonth(j.due)}"
                        else -> "ще ${Money.formatShort(j.rest, j.cur)}"
                    }, color = sub,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                T(Money.formatShort(j.a.balance, j.cur), color = ink, size = 32.sp, weight = FontWeight.Bold)
                j.goal?.let { T("з ${Money.formatShort(it, j.cur)}", color = sub) }
            }
            if (j.goal != null) Box(Modifier.width(118.dp), contentAlignment = Alignment.CenterEnd) { T("${(j.part * 100).toInt().coerceAtMost(999)}%", color = ink, size = 26.sp, weight = FontWeight.Bold) }
            Box(Modifier.padding(start = 16.dp).size(40.dp).clip(CircleShape).tap("Змінити колір") { state.editingJar = j.a.id }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Palette, null, tint = if (j.part > 0.97f) ink else p.sub, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
fun JarColorDialog(state: AppState, a: Account) {
    val p = LocalPal.current
    val i = state.jars.indexOfFirst { it.id == a.id }
    val close = { state.editingJar = null }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 16.dp).width(460.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T("Колір банки", size = 20.sp, weight = FontWeight.Bold)
            JarGlass(Jars.title(a.name), a.goal?.takeIf { it > 0 }?.let { a.balance.toFloat() / it }, jarColor(a.skin, i), p.dark, TextStyle(fontFamily = if (p.cash) Onest else null, fontSize = 30.sp), Modifier.size(140.dp, 160.dp))
            T(Jars.title(a.name), weight = FontWeight.SemiBold)
            TintPicker(jarOwnColor(a.skin), jarTint(i), pickerInk(), Modifier.fillMaxWidth()) { state.setJarColor(a.id, it) }
            Btn("Готово", close, primary = true)
        }
    }
}
