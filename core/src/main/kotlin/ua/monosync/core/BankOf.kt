package ua.monosync.core

/** Which bank an account belongs to, told by its id. */
object BankOf {
    const val MONO = "mono"
    const val EU = "eu"

    fun key(accountId: String): String = when {
        CashBox.isCash(accountId) -> CashBox.TYPE
        accountId.startsWith("eb:") -> EU
        accountId.startsWith("ua:") || accountId.startsWith("bank:") -> accountId.substringAfter(':').removePrefix("app:").substringBefore(':')
        else -> MONO
    }

    fun title(key: String, custom: Map<String, String> = emptyMap()): String = when (key) {
        MONO -> "Monobank"
        EU -> "Європейські банки"
        CashBox.TYPE -> "Готівка"
        else -> UaBanks.byKey(key)?.name ?: custom[key] ?: key
    }

    /** Banks of these accounts: Mono first, cash last. */
    fun list(ids: Collection<String>): List<String> =
        ids.mapTo(LinkedHashSet(), ::key).sortedBy { if (it == MONO) 0 else if (it == CashBox.TYPE) 2 else 1 }

    /** What to offer in the switch: nothing while there is only one bank. */
    fun choice(ids: Collection<String>): List<String> = list(ids).takeIf { l -> l.count { it != CashBox.TYPE } > 1 }.orEmpty()
}
