package ua.monosync.ui.screens

import ua.monosync.data.db.cost
import ua.monosync.data.db.more
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ua.monosync.common.SearchBoard
import ua.monosync.common.SearchDoor
import ua.monosync.core.LoanState
import ua.monosync.core.Money
import ua.monosync.core.SearchItem
import ua.monosync.core.SearchKind
import ua.monosync.core.SearchMap
import ua.monosync.core.UaBanks
import ua.monosync.core.ai.Chat
import ua.monosync.core.ai.Seek
import ua.monosync.core.ai.SeekOps
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.bill
import ua.monosync.data.db.cur
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.data.db.parts
import ua.monosync.data.db.tagIds
import ua.monosync.ui.components.TxRow
import ua.monosync.ui.components.dayOf

/** Opens the search from the home page. */
val LocalSearch = staticCompositionLocalOf<() -> Unit> { {} }

private fun searchItems(
    accounts: List<AccountEntity>, categories: List<CategoryEntity>, subs: List<SubscriptionEntity>, loans: List<LoanState>, chats: List<Chat>, custom: Map<String, String>, marks: Set<String>,
): List<SearchItem> = buildList {
    addAll(SearchMap.phone)
    accounts.filter { it.confirmed && !it.hidden }.forEach { a ->
        val sum = a.balance?.let { Money.formatShort(it, a.cur) }
        if (a.isJar) add(SearchItem(SearchKind.JAR, a.name, a.cur.code, "банка накопичення jar", id = "jar:${a.id}", sum = sum))
        else add(SearchItem(SearchKind.CARD, a.name, listOfNotNull(a.cur.code, a.maskedPan?.takeLast(4)).joinToString(" · "), if (a.isCash) "готівка cash" else "картка card", id = "card:${a.id}", sum = sum))
    }
    loans.forEach { l ->
        add(SearchItem(SearchKind.LOAN, l.loan.name, if (l.done) "Сплачено" else "Лишилось сплатити", if (l.loan.parts) "кредит оплата частинами" else "кредит", "loans", l.loan.name, "loan:${l.loan.id}", Money.formatShort(l.left, l.cur)))
    }
    subs.filter { !it.dismissed }.forEach { s -> add(SearchItem(SearchKind.SUB, s.name, "", "підписка subscription", "subscriptions", s.name, "sub:${s.id}", Money.formatShort(s.amount, ua.monosync.core.Currency.byIso(s.currency)))) }
    marks.forEach { m -> add(SearchItem(SearchKind.CATEGORY, m, "Мітка", "мітка label tag", "marks", id = "mark:$m")) }
    categories.forEach { c -> add(SearchItem(SearchKind.CATEGORY, c.name, "Операції категорії", id = "cat:${c.id}")) }
    add(SearchItem(SearchKind.BANK, "Monobank", "Сповіщення, API і виписка", "банк bank токен", "mono", id = "bank:mono"))
    UaBanks.all.forEach { b -> add(SearchItem(SearchKind.BANK, b.name, "Операції й виписка", "банк bank", "banks", b.name, "bank:${b.key}")) }
    custom.forEach { (pkg, name) -> add(SearchItem(SearchKind.BANK, name, "Операції й виписка", "банк bank", "banks", name, "bank:app:$pkg")) }
    bankPresets.filter { it.aspsp != null }.forEach { b -> add(SearchItem(SearchKind.BANK, b.name, "Європейські банки", "банк bank європа", "eb/${b.key}", id = "eb:${b.key}")) }
    chats.forEach { c -> add(SearchItem(SearchKind.CHAT, c.title, "", "чат chat", "chat", id = "chat:${c.id}")) }
}

@Composable
fun SearchScreen(
    query: String, onQuery: (String) -> Unit, accounts: List<AccountEntity>, categories: List<CategoryEntity>, transactions: List<TransactionEntity>, subs: List<SubscriptionEntity>,
    loans: List<LoanState>, chats: List<Chat>, custom: Map<String, String>, marks: Set<String>, seek: (suspend (String, List<SearchItem>) -> Seek?)?,
    onOpen: (SearchItem) -> Unit, onOpenTx: (TransactionEntity) -> Unit, onAll: (SeekOps) -> Unit, onChat: (String) -> Unit, onClose: () -> Unit,
) {
    val items = remember(accounts, categories, subs, loans, chats, custom, marks) { searchItems(accounts, categories, subs, loans, chats, custom, marks) }
    val accById = remember(accounts) { accounts.associateBy { it.id } }
    val catById = remember(categories) { categories.associateBy { it.id } }
    val door = SearchDoor(
        items,
        { f ->
            transactions.filter { tx ->
                val cats = (tx.parts.keys + tx.tagIds).map { catById[it]?.name }
                val names = listOf(accById[tx.accountId]?.name, accById[tx.transferAccountId]?.name)
                f.fits(tx.amount, tx.kind == Kind.TRANSFER, cats, names, sequence {
                    yield(tx.description); yield(tx.comment); yield(names[0]); yieldAll(cats)
                    yieldAll(tx.more.marks); yieldAll(tx.more.shares.map { it.name })
                    tx.bill?.items?.forEach { yield(it.name) }
                }, dayOf(tx.time))
            }
        },
        { if (it.kind == Kind.EXPENSE) it.cur to it.cost else null }, seek?.let { s -> { q -> s(q, items) } }, onOpen, onOpenTx, onAll, onChat,
    )
    SearchBoard(
        query, onQuery, door, boardLook(), onClose,
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(top = 8.dp).navigationBarsPadding().imePadding(), side = 16.dp,
    ) { tx, open -> TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], false, tx.tagIds.mapNotNull { catById[it]?.name }, open) }
}
