package ua.monosync.desktop

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.common.SearchBoard
import ua.monosync.common.SearchDoor
import ua.monosync.common.Spot
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.SearchItem
import ua.monosync.core.SearchKind
import ua.monosync.core.SearchMap
import ua.monosync.core.UaBanks
import ua.monosync.core.ai.AppAction
import ua.monosync.core.ai.Seek
import ua.monosync.core.ai.SeekOps
import ua.monosync.core.ai.seek

fun searchItems(state: AppState): List<SearchItem> = buildList {
    addAll(SearchMap.pc)
    state.cards.filter { !it.hidden }.forEach { a ->
        val c = state.cur(a)
        add(SearchItem(SearchKind.CARD, a.name, listOfNotNull(c.code, a.maskedPan?.takeLast(4)).joinToString(" · "), if (a.isCash) "готівка cash" else "картка card", "card", id = "card:${a.id}", sum = Money.formatShort(a.available(), c)))
    }
    state.jars.filter { !it.hidden }.forEach { a -> add(SearchItem(SearchKind.JAR, a.name, state.cur(a).code, "банка накопичення jar", "jars", id = "jar:${a.id}", sum = Money.formatShort(a.balance, state.cur(a)))) }
    loanStates(state.db).forEach { l ->
        add(SearchItem(SearchKind.LOAN, l.loan.name, if (l.done) "Сплачено" else "Лишилось сплатити", if (l.loan.parts) "кредит оплата частинами" else "кредит", "loans", l.loan.name, "loan:${l.loan.id}", Money.formatShort(l.left, l.cur)))
    }
    subRows(state.db).filter { !it.hidden }.forEach { r -> add(SearchItem(SearchKind.SUB, r.shown.name, "", "підписка subscription", "subscriptions", r.shown.name, "sub:${r.found.key}:${r.found.amountMinor}", Money.formatShort(r.shown.amountMinor, r.cur))) }
    state.markNames.forEach { m -> add(SearchItem(SearchKind.CATEGORY, m, "Мітка", "мітка label tag", "marks", id = "mark:$m")) }
    state.categories.forEach { c -> add(SearchItem(SearchKind.CATEGORY, c, "Операції категорії", "", "category", id = "cat:$c")) }
    (listOf("Monobank") + UaBanks.all.map { it.name }).forEach { b -> add(SearchItem(SearchKind.BANK, b, "Операції й виписка", "банк bank", "banks", b, "bank:$b")) }
    state.desk.chats.forEach { c -> add(SearchItem(SearchKind.CHAT, c.title, "", "чат chat", "chat", id = "chat:${c.id}")) }
}

fun AppState.opsOf(f: SeekOps): List<Tx> {
    val names = db.accounts.associate { it.id to it.name }
    return db.txs.filter { t ->
        f.fits(
            t.amount, t.isTransfer, listOf(category(t)) + parts(t).keys + t.tags, listOf(names[t.accountId], names[t.transferId]),
            sequence { yield(t.description); yield(category(t)); yieldAll(t.tags); yieldAll(t.more.marks); yieldAll(t.more.shares.map { it.name }); yield(t.note); yield(t.comment); yieldAll(parts(t).keys); bill(t)?.items?.forEach { yield(it.name) } }, day(t),
        )
    }
}

fun AppState.openFound(i: SearchItem) {
    searching = false
    Spot.set(i.spot)
    val id = i.id.substringAfter(':')
    fun open(page: String) = act(AppAction(AppAction.Verb.OPEN, "", page = page))
    when {
        i.kind == SearchKind.CARD -> drill(OpsFilter(), id)
        i.go == "marks" && i.id.startsWith("mark:") -> { debtsOpen = false; markOpen = id; open(Screen.MARKS) }
        i.kind == SearchKind.LOAN -> { open(Screen.LOANS); loanOpen = id }
        i.kind == SearchKind.CATEGORY -> drill(OpsFilter(category = id))
        i.kind == SearchKind.CHAT -> { desk.chats.firstOrNull { it.id == id }?.let(desk::open); open(Screen.AI) }
        i.go == "chat" -> open(Screen.AI)
        i.go == "app" -> { open(Screen.SETTINGS); part = Part.APP }
        i.go.startsWith("add:") -> act(AppAction(AppAction.Verb.ADD, "", kind = i.go.substringAfter(':')))
        i.go == "scan" -> act(AppAction(AppAction.Verb.SCAN, ""))
        i.go == "cash" -> askCash = ""
        i.go == "loan" -> { open(Screen.LOANS); newLoan() }
        i.go == "sync" -> sync()
        i.go == "ai" -> { open(Screen.AI); aiSetup = true }
        else -> open(i.go)
    }
}

suspend fun AppState.seekWords(query: String, places: List<SearchItem>): Seek? {
    val names = db.accounts.filter { !it.hidden }.map { it.name }
    return withContext(Dispatchers.IO) { aiConfig.open().run { try { seek(query, LocalDate.now(), places, categories, names) } finally { close() } } }
}

@Composable
fun SearchDialog(state: AppState) = Window(680.dp, { state.searching = false }) {
    LaunchedEffect(Unit) { state.desk.load() }
    val items = remember(state.db, state.categories, state.desk.chats) { searchItems(state) }
    var query by rememberSaveable { mutableStateOf(state.searchFor) }
    val door = SearchDoor(
        items, state::opsOf, { t -> if (t.isOut) (Currency.byIso(t.currency) ?: Currency.UAH) to -t.amount else null },
        if (state.aiConfig.ready) { q -> state.seekWords(q, items) } else null, state::openFound,
        { t -> state.searching = false; state.openTx(t) },
        { f ->
            state.searching = false
            val kind = when (f.kind) { "expense" -> "out"; "income" -> "in"; "transfer" -> "transfer"; else -> "all" }
            state.drill(OpsFilter(kind, f.category, f.from, f.to, f.query), state.db.accounts.firstOrNull { it.name == f.account }?.id)
        },
    ) { q -> state.searching = false; state.open(Screen.AI); state.desk.ask(q) }
    SearchBoard(query, { query = it }, door, boardLook(), { state.searching = false }, Modifier.height(620.dp), keys = true) { t, open -> TxRow(state, t, onClick = open) }
}
