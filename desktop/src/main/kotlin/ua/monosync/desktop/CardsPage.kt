package ua.monosync.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.DragColumn
import ua.monosync.common.Skins
import ua.monosync.common.glare
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural

/** Sums of each currency on their own, never converted into one. */
fun byCurrency(state: AppState, list: List<Account>, sum: (Account) -> Long): List<Pair<Currency, Long>> =
    list.groupBy { state.cur(it) }.map { (c, l) -> c to l.sumOf(sum) }.sortedBy { it.first.ordinal }

fun sums(list: List<Pair<Currency, Long>>): String = list.joinToString(" · ") { (c, v) -> Money.formatShort(v, c) }

@Composable
fun CardsScreen(state: AppState) {
    val p = LocalPal.current
    val cards = state.cards
    val shown = cards.filter { !it.hidden }
    Column(Modifier.fillMaxSize()) {
        Header("Картки", if (cards.isEmpty()) null else Plural.uk(cards.size, "картка", "картки", "карток")) {
            Btn("Додати готівку", { state.askCash = "" }, icon = Icons.Rounded.Payments)
            Btn("Додати банк", { state.open(Screen.BANKS) }, icon = Icons.Rounded.Add, primary = true)
        }
        if (cards.isEmpty()) { Empty(state); return }
        val now = state.account(state.cardOn)?.takeIf { !it.isJar } ?: cards.first()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 880.dp
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Panel(Modifier.weight(1f).fillMaxHeight(), padding = 14.dp) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        DragColumn(cards, { it.id }, { a, to -> state.moveCardTo(a.id, to) }, gap = 4.dp) { i, a, lifted, handle ->
                            CardMenu(state, a) { CardRow(state, a, i, wide && a.id == now.id, lifted, a.id == shown.firstOrNull()?.id, handle) { if (wide) state.cardOn = a.id else state.editing = a } }
                        }
                    }
                    Totals(byCurrency(state, shown) { it.available() }, shown.any { it.creditLimit > 0 })
                }
                if (wide) Panel(Modifier.weight(1.45f).fillMaxHeight(), padding = 26.dp) { key(now.id) { Editor(state, now, cards.indexOf(now)) } }
            }
        }
    }
}

@Composable
private fun CardRow(state: AppState, a: Account, i: Int, on: Boolean, lifted: Boolean, main: Boolean, handle: Modifier, open: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().height(84.dp).shadow(if (lifted) 14.dp else 0.dp, shape).clip(shape).background(animateColorAsState(if (lifted || on) p.panel2 else p.panel2.copy(alpha = 0f)).value)
            .tap(onClick = open).padding(end = 18.dp).alpha(if (a.hidden) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(handle.fillMaxHeight().width(48.dp).pointerHoverIcon(PointerIcon.Hand), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.DragIndicator, tr("Перетягнути"), tint = p.sub) }
        CardThumb(a, i, Modifier.size(84.dp, 54.dp).clip(RoundedCornerShape(12.dp)), live = true)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                T(a.name, size = 16.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                if (main) Icon(Icons.Rounded.Star, tr("Основна"), tint = Color(0xFFF2B632), modifier = Modifier.size(17.dp))
                if (a.hidden) Icon(Icons.Rounded.VisibilityOff, tr("Схована"), tint = p.sub, modifier = Modifier.size(16.dp))
            }
            T(if (a.isCash) "готівка" else a.maskedPan?.let { "•• " + it.takeLast(4) } ?: state.cur(a).title, color = p.sub, size = 13.sp)
        }
        T(Money.formatShort(a.available(), state.cur(a)), size = 18.sp, weight = FontWeight.Bold)
    }
}

/** One tile for each currency. */
@Composable
private fun Totals(sums: List<Pair<Currency, Long>>, credit: Boolean) {
    val p = LocalPal.current
    if (sums.isEmpty()) return
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sums.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (c, v) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(p.panel2).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        T(c.title, color = p.sub, size = 12.sp)
                        T(Money.formatShort(rolled(v), c), size = 21.sp, weight = FontWeight.Bold)
                    }
                }
            }
        }
        if (credit) T("Разом із кредитним лімітом", color = p.sub, size = 12.sp, modifier = Modifier.padding(start = 4.dp))
    }
}

private enum class Tab(val title: String) { LIVE("Живі"), NOTE("Купюра"), COLORS("Кольори"), OWN("Своє фото або GIF") }

@Composable
private fun ColumnScope.Editor(state: AppState, a: Account, index: Int) {
    val p = LocalPal.current
    var name by remember { mutableStateOf(a.name) }
    var look by remember(a.color) { mutableStateOf(a.color) }
    var skin by remember(a.skin) { mutableStateOf(a.skin) }
    var tab by remember { mutableStateOf(if (Skins.isFile(a.skin)) Tab.OWN else if (Skins.note(a.skin) != null) Tab.NOTE else if (a.skin == null || a.skin.startsWith("preset:")) Tab.COLORS else Tab.LIVE) }
    val notes = remember(a.id, a.currency) { Skins.notes(state.cur(a)?.code) }
    val changed = (name.isNotBlank() && name.trim() != a.name) || look != a.color || skin != a.skin
    val main = state.homeCards.firstOrNull()?.id == a.id
    val ink = Skins.ink(skin) ?: Color.White
    val lean = rememberMouseLean()
    BoxWithConstraints(Modifier.fillMaxWidth().then(lean.watch)) {
        val w = (maxWidth * 0.54f).coerceAtMost(400.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            val shape = RoundedCornerShape(26.dp)
            CardThumb(a.copy(color = look, skin = skin), index, Modifier.size(w, w * 0.6f).then(lean.target).leaning(lean).shadow(16.dp, shape).clip(shape), live = true) {
                Canvas(Modifier.fillMaxSize()) { glare(lean.value) }
                Column(Modifier.fillMaxSize().padding(24.dp)) {
                    Row {
                        T(name.ifBlank { a.name }, color = ink, size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        a.maskedPan?.let { T("•• " + it.takeLast(4), color = ink.copy(alpha = 0.75f), size = 16.sp) }
                    }
                    Spacer(Modifier.weight(1f))
                    T("Баланс", color = ink.copy(alpha = 0.8f), size = 13.sp)
                    T(Money.formatShort(a.available(), state.cur(a)), color = ink, size = 32.sp, weight = FontWeight.Bold)
                    creditSplit(state, a)?.let { T(it, color = ink.copy(alpha = 0.85f), size = 11.sp) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                T("Назва", color = p.sub, size = 13.sp)
                Input(name, { name = it.take(32) }, "Назва", Modifier.fillMaxWidth())
                Switcher("Основна", main, !main && !a.hidden) { state.makePrimary(a.id) }
                Switcher("Сховати з головної", a.hidden) { state.toggleHidden(a.id) }
                if (a.isCash) Btn("Уточнити залишок", { state.askCash = a.id }, icon = Icons.Rounded.Payments)
            }
        }
    }
    Row(Modifier.padding(top = 22.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tab.entries.filter { it != Tab.NOTE || notes.isNotEmpty() || tab == it }.forEach { t -> Chip(t.title, tab == t) { tab = t } } }
    LazyVerticalGrid(GridCells.Adaptive(128.dp), Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (tab) {
            Tab.LIVE -> items(Skins.flows, key = { it.id }) { f -> "anim:${f.id}".let { id -> Look(f.title, skin == id, { skin = id }) { CardSkin(id) } } }
            Tab.NOTE -> items(notes, key = { it.id }) { n -> Look(n.title, skin == n.skin, { skin = n.skin }) { CardSkin(n.skin) } }
            Tab.COLORS -> {
                item { Look("Без скіна", skin == null && look !in cardLooks.indices, { skin = null; look = -1 }) { Icon(Icons.Rounded.Block, null, Modifier.align(Alignment.Center), tint = p.ink) } }
                items(Skins.presets, key = { it.id }) { s -> "preset:${s.id}".let { id -> Look(s.title, skin == id, { skin = id }) { CardSkin(id) } } }
                items(cardLooks.indices.toList(), key = { "look$it" }) { i -> Look(cardLooks[i].first, skin == null && look == i, { skin = null; look = i }) { Box(Modifier.fillMaxSize().background(Brush.linearGradient(cardLooks[i].second))) } }
            }
            Tab.OWN -> {
                item { Look("Вибрати файл", false, { ownPicture(state) { skin = it } }) { Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.align(Alignment.Center), tint = p.ink) } }
                items(state.prefs.ownSkins, key = { it }) { f -> Look(ownTitle(f), skin == f, { skin = f }) { CardSkin(f); if (f != skin) Forget(state, f) } }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (a.isCash) Btn("Прибрати рахунок", { state.cardOn = null; state.removeCash(a.id) })
        Spacer(Modifier.weight(1f))
        if (changed) Btn("Скасувати", { name = a.name; look = a.color; skin = a.skin })
        else Btn("Операції картки", { state.drill(OpsFilter(), a.id) })
        Btn("Зберегти", { if (changed) { state.editCard(a.id, name.ifBlank { a.name }, look, skin); state.message = "Збережено" } }, Modifier.alpha(if (changed) 1f else 0.45f), icon = Icons.Rounded.Check, primary = true)
    }
}

@Composable
private fun Look(title: String, on: Boolean, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.tap(tr(title), onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.5f).border(2.5.dp, if (on) p.ink else Color.Transparent, RoundedCornerShape(21.dp)).padding(5.dp).clip(shape).background(p.panel2), content = content)
        T(title, color = if (on) p.ink else p.sub, size = 12.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun Switcher(title: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).tap(enabled = enabled, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        T(title, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Toggle(on)
    }
}

@Composable
internal fun Toggle(on: Boolean) {
    val p = LocalPal.current
    val at by animatedDp(if (on) 18.dp else 0.dp)
    Box(Modifier.size(42.dp, 24.dp).clip(CircleShape).background(animateColorAsState(if (on) p.accent else off(p)).value).padding(3.dp)) {
        Box(Modifier.offset(x = at).size(18.dp).clip(CircleShape).background(if (on) p.onAccent else p.ink))
    }
}

@Composable
private fun animatedDp(v: androidx.compose.ui.unit.Dp) = androidx.compose.animation.core.animateDpAsState(v)

private fun off(p: Pal): Color = androidx.compose.ui.graphics.lerp(p.panel.copy(alpha = 1f), p.ink.copy(alpha = 1f), 0.25f)
