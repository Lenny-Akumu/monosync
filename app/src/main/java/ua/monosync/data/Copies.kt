package ua.monosync.data

import ua.monosync.core.DoubleRow
import ua.monosync.core.Doubles
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.isLimit
import ua.monosync.data.db.more

object Copies {
    fun find(all: List<TransactionEntity>, cards: List<AccountEntity>): Map<Long, TransactionEntity> {
        val rows = all.filter { !it.isLimit }
        val used = rows.filter { it.monoId != null }.mapTo(HashSet()) { it.accountId }
        val empty = cards.filter { it.id !in used && (it.balance ?: 0L) == 0L }.mapTo(HashSet()) { it.id }
        val byId = rows.associateBy { "${it.id}" }
        return Doubles.find(rows.map {
            DoubleRow("${it.id}", it.accountId, it.time, it.amount, it.currency, it.description, it.kind, it.balanceAfter, it.monoId != null, it.accountId in empty, it.userEdited, it.more.real)
        }).entries.associate { (a, b) -> a.toLong() to byId.getValue(b) }
    }
}
