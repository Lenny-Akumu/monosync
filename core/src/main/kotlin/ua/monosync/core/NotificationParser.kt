package ua.monosync.core

enum class Direction { OUT, IN }

data class ParsedNotification(
    val amountMinor: Long,
    val currency: Currency?,
    val direction: Direction,
    val description: String?,
    val cardPhrase: String?,
    val cardKey: String?,
    val jarName: String?,
    val jarFlow: Direction?,
    val jarBalanceMinor: Long?,
    val counterpartPhrase: String?,
    val balanceMinor: Long?,
    val rate: Double?,
    val notes: List<String>,
) {
    val jarKey: String? get() = jarName?.let { CardKeys.jarKey(it) }

    /** Someone else put money into the jar, no own card involved. */
    val externalJarTopUp: Boolean get() = jarName != null && cardPhrase == null && counterpartPhrase != null && jarFlow == Direction.IN

    /** Amount in the card's own currency, or null when the push doesn't carry enough to convert it. */
    fun accountAmountMinor(accountCurrency: Currency?): Long? {
        if (accountCurrency == null || currency == null || currency == accountCurrency) return amountMinor
        if (rate == null || rate <= 0.0) return null
        return when {
            accountCurrency == Currency.UAH -> Money.multiply(amountMinor, rate)
            currency == Currency.UAH -> Money.convert(amountMinor, rate)
            else -> null
        }
    }
}

object NotificationParser {
    private const val NUM = "(?<![\\d\\p{L}/.,])(\\d{1,3}(?:[ \\u00A0\\u202F\\u2009]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)"
    private const val CUR = "(₴|грн\\.?|UAH|€|EUR|\\$|USD|£|GBP|zł|PLN|CHF|NOK|SEK|DKK)"
    private const val SP = "[\\s\\u00A0\\u202F\\u2009]?"

    private val amountSuffix = Regex("([+\\-−–]?)$NUM$SP$CUR", RegexOption.IGNORE_CASE)
    private val amountPrefix = Regex("([+\\-−–]?)$CUR$SP$NUM", RegexOption.IGNORE_CASE)
    private val bracketed = Regex("\\(\\s*[+\\-−–]?$NUM$SP$CUR\\s*\\)", RegexOption.IGNORE_CASE)
    private val balance = Regex("(?:Баланс|Залишок|Доступно)\\s*:?\\s*([+\\-−–]?)\\s?$NUM\\s?$CUR?", RegexOption.IGNORE_CASE)
    private val rateRx = Regex(
        "Курс\\s*:?\\s*(?:(\\d+(?:[.,]\\d+)?)\\s*$CUR?\\s*=\\s*)?(\\d+(?:[.,]\\d+)?)\\s*$CUR?",
        RegexOption.IGNORE_CASE,
    )
    private val mobileRx = Regex("(мобільн|київстар|kyivstar|vodafone|lifecell|телефон)", RegexOption.IGNORE_CASE)
    private val jarWords = Regex("(поповнення|зняття|переказ)", RegexOption.IGNORE_CASE)
    private val cardRx = Regex(
        "^(?:(?:зараховано|переказ|поповнення|повернення)\\s+)?(з|із|зі|на|до)\\s+(.+?)\\s+(картк[аиуі]|рахунк[уа]|рахунок)(?:[\\s.,!].*)?$",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val jarRx = Regex("^(з|із|зі|на|до|у|в)\\s+банк[иуа]\\s*[«\"“]?(.+?)[»\"”]?\\s*$", RegexOption.IGNORE_CASE)
    private val jarQuoted = Regex(
        "(?:(з|із|зі|на|до|у|в)\\s+)?банк(?:а|и|у|і|ою)\\s*[«\"“„]([^»\"”“„]+)[»\"”“]",
        RegexOption.IGNORE_CASE,
    )
    private val jarBalanceRx = Regex(
        "(?:(?:у|в)\\s+банці(?:\\s*[«\"“][^»\"”]+[»\"”])?|накопичено|баланс банки)\\s*:?\\s*(?:вже\\s*)?([+\\-−–]?)\\s?$NUM\\s?$CUR?",
        RegexOption.IGNORE_CASE,
    )
    private val jarInWords = Regex("(поповнен|поклали|відклад|переказ на банку)", RegexOption.IGNORE_CASE)
    private val jarOutWords = Regex("(знят|вивели|переказ з банки)", RegexOption.IGNORE_CASE)
    private val fromRx = Regex("^(від|from)(?:\\s*:\\s*|\\s+)(.+)$", RegexOption.IGNORE_CASE)
    private val toRx = Regex("^(кому|отримувач|to(?=\\s*:))(?:\\s*:\\s*|\\s+)(.+)$", RegexOption.IGNORE_CASE)
    private val noteRx = Regex("^(кредитний ліміт|кешбек|cashback|комісія|ліміт|бонус)", RegexOption.IGNORE_CASE)
    private val incomeWords = Regex(
        "(поповнення|надходження|зарахування|повернення|відшкодування|зараховано|отримано|переказ від|від:|заробітна|зарплата)",
        RegexOption.IGNORE_CASE,
    )
    private val junk = Regex("[\\p{So}\\p{Sk}\\p{Cs}\\p{Co}\\p{Cn}\\x{1F000}-\\x{1FFFF}\\x{2600}-\\x{27BF}\\uFE0F\\u200D\\u20E3]")

    fun parse(title: String?, text: String?): ParsedNotification? {
        val lines = listOfNotNull(title, text)
            .flatMap { it.split('\n') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (lines.isEmpty()) return null

        val otherAmount = lines.any { !noteRx.containsMatchIn(it) && (amountSuffix.containsMatchIn(it.replace(balance, "")) || amountPrefix.containsMatchIn(it.replace(balance, ""))) }
        var amount: Long? = null
        var currency: Currency? = null
        var sign: String? = null
        var rate: Double? = null
        var balanceMinor: Long? = null
        var cardPhrase: String? = null
        var cardPreposition: String? = null
        var jar: String? = null
        var jarPreposition: String? = null
        var jarBalance: Long? = null
        var jarIn = false
        var jarOut = false
        var counterpart: String? = null
        var amountLineRest: String? = null
        var incomeHint = false
        val descCandidates = mutableListOf<String>()
        val notes = mutableListOf<String>()

        for (raw in lines) {
            if (incomeWords.containsMatchIn(raw) && !mobileRx.containsMatchIn(raw)) incomeHint = true
            var line = raw

            jarBalanceRx.find(line)?.let { b ->
                jarBalance = Money.parseMinor(b.groupValues[1] + b.groupValues[2])
                line = line.replace(b.value, " ")
            }
            jarQuoted.find(line)?.let { j ->
                jar = clean(j.groupValues[2])
                if (j.groupValues[1].isNotEmpty()) jarPreposition = j.groupValues[1].lowercase()
                if (jarInWords.containsMatchIn(line)) jarIn = true
                if (jarOutWords.containsMatchIn(line)) jarOut = true
                line = line.replace(j.value, " ")
                    .replace(jarWords, " ")
            }
            if (clean(line).isEmpty()) continue

            balance.find(line)?.let { b ->
                balanceMinor = Money.parseMinor(b.groupValues[1] + b.groupValues[2])
                line = clean(line.replace(b.value, " "))
            }
            if (line.isBlank()) continue

            if (noteRx.containsMatchIn(line) && (amount != null || otherAmount)) {
                notes += clean(line)
                continue
            }

            val jm = jarRx.find(line)
            if (jm != null) {
                jar = clean(jm.groupValues[2])
                jarPreposition = jm.groupValues[1].lowercase()
                continue
            }

            val cm = cardRx.find(line)
            if (cm != null) {
                cardPhrase = clean(cm.groupValues[2])
                cardPreposition = cm.groupValues[1].lowercase()
                continue
            }

            val fm = fromRx.find(line)
            if (fm != null) {
                counterpart = clean(fm.groupValues[2])
                incomeHint = true
                continue
            }
            val tm = toRx.find(line)
            if (tm != null) {
                counterpart = clean(tm.groupValues[2])
                continue
            }

            val rm = rateRx.find(line)
            if (rm != null) {
                val per = rm.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
                val r = rm.groupValues[3].replace(',', '.').toDoubleOrNull()?.div(per)
                rate = r?.takeIf { it >= 1.5 }
                line = line.replace(rm.value, " ")
                if (clean(line).isEmpty()) continue
            }

            var uahEquivalent: Long? = null
            bracketed.find(line)?.let { b ->
                if (Currency.bySymbol(b.groupValues[2]) == Currency.UAH) uahEquivalent = Money.parseMinor(b.groupValues[1])
                line = line.replace(b.value, " ")
            }

            if (amount == null) {
                val m = amountSuffix.find(line)
                val p = if (m == null) amountPrefix.find(line) else null
                if (m != null) {
                    sign = m.groupValues[1]
                    amount = Money.parseMinor(m.groupValues[2])
                    currency = Currency.bySymbol(m.groupValues[3])
                    amountLineRest = clean(line.replaceFirst(m.value, " "))
                    equivalentRate(amount, currency, uahEquivalent)?.let { if (rate == null) rate = it }
                    continue
                }
                if (p != null) {
                    sign = p.groupValues[1]
                    currency = Currency.bySymbol(p.groupValues[2])
                    amount = Money.parseMinor(p.groupValues[3])
                    amountLineRest = clean(line.replaceFirst(p.value, " "))
                    equivalentRate(amount, currency, uahEquivalent)?.let { if (rate == null) rate = it }
                    continue
                }
            }

            val c = clean(line)
            if (c.isNotEmpty()) descCandidates += c
        }

        val amt = amount ?: return null
        if (amt == 0L) return null

        val jarFlow = jar?.let {
            when {
                jarOut || jarPreposition in setOf("з", "із", "зі") -> Direction.OUT
                jarIn || jarPreposition != null -> Direction.IN
                else -> Direction.IN
            }
        }

        val direction = when {
            jar != null && cardPreposition == null && counterpart == null -> if (jarFlow == Direction.IN) Direction.OUT else Direction.IN
            sign == "+" -> Direction.IN
            sign == "-" || sign == "−" || sign == "–" -> Direction.OUT
            cardPreposition == "на" || cardPreposition == "до" -> Direction.IN
            cardPreposition != null -> Direction.OUT
            jarPreposition == "з" || jarPreposition == "із" || jarPreposition == "зі" -> Direction.IN
            jarPreposition != null -> Direction.OUT
            incomeHint -> Direction.IN
            else -> Direction.OUT
        }

        val description = amountLineRest?.takeIf { it.length > 1 }
            ?: descCandidates.firstOrNull { it.length > 1 }
            ?: counterpart
            ?: jar?.let { if (jarFlow == Direction.IN) "Поповнення банки «$it»" else "З банки «$it»" }

        return ParsedNotification(
            amountMinor = amt,
            currency = currency,
            direction = direction,
            description = description,
            cardPhrase = cardPhrase,
            cardKey = cardPhrase?.let { CardKeys.normalize(it) },
            jarName = jar,
            jarFlow = jarFlow,
            jarBalanceMinor = jarBalance,
            counterpartPhrase = counterpart,
            balanceMinor = balanceMinor,
            rate = rate,
            notes = notes,
        )
    }

    private fun equivalentRate(amount: Long?, currency: Currency?, uah: Long?): Double? {
        if (amount == null || amount == 0L || uah == null || currency == null || currency == Currency.UAH) return null
        return uah.toDouble() / amount
    }

    fun clean(s: String): String =
        s.replace(junk, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(':', '-', '–', '—', '·', ',', '.', '|', '•')
            .trim()
}
