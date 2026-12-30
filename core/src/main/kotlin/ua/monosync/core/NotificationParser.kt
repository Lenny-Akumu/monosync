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
    /** The own card on the other side of a transfer, when the bank names that one and not the card the push is about. */
    val otherCard: String? = null,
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
    // Word edges that also work for Cyrillic (\\b is ASCII-only in Java).
    private const val L = "(?<![\\p{L}\\p{N}])"
    private const val R = "(?![\\p{L}\\p{N}])"
    private val I = RegexOption.IGNORE_CASE

    private val amountSuffix = Regex("([+\\-−–]?)$NUM$SP$CUR", RegexOption.IGNORE_CASE)
    private val amountPrefix = Regex("([+\\-−–]?)$CUR$SP$NUM", RegexOption.IGNORE_CASE)
    private val bracketed = Regex("\\(\\s*[+\\-−–]?$NUM$SP$CUR\\s*\\)", RegexOption.IGNORE_CASE)
    private val balance = Regex("$L(?:Баланс|Залишок|Остаток|Доступно|Balance|Available)\\s*:?\\s*([+\\-−–]?)\\s?$NUM\\s?$CUR?", RegexOption.IGNORE_CASE)
    private val rateRx = Regex(
        "Курс\\s*:?\\s*(?:(\\d+(?:[.,]\\d+)?)\\s*$CUR?\\s*=\\s*)?(\\d+(?:[.,]\\d+)?)\\s*$CUR?",
        RegexOption.IGNORE_CASE,
    )
    private val mobileRx = Regex(
        "$L(?:мобільн|мобильн|київстар|киевстар|kyivstar|vodafone|водафон|lifecell|лайфсел|телефон|mobile)|\\+?380\\d{9}",
        I,
    )
    private val jarWords = Regex("$L(?:поповнення|пополнение|зняття|снятие|переказ|перевод|top-?up|withdrawal)$R", I)
    private val cardRx = Regex(
        "^(?:(?:зараховано|переказ|поповнення|повернення|зачислено|перевод|пополнение|возврат)\\s+)?" +
            "(з|із|зі|на|до|с|from|to)\\s+(.+?)\\s+(картк[аиуі]|рахунк[уа]|рахунок|карт[аыуе]|сч[её]т[ау]?|card|account)(?:[\\s.,!].*)?$",
        I,
    )
    private val maskedCardRx = Regex(
        "$L(з|із|зі|на|до|с|from|to)\\s+(?:картк[иуі]|карт[уыи]|card)\\s*(?:\\d{4,6}\\s*)?[•*·хx]+\\s*(\\d{4})(?![\\d.,])",
        I,
    )
    private const val JAR = "(?:банк(?:а|и|у|і|е|ою)|jar)"
    private val jarRx = Regex("^(з|із|зі|на|до|у|в|с|from|to|into)\\s+$JAR\\s*[«\"“]?(.+?)[»\"”]?\\s*$", I)
    private val jarQuoted = Regex(
        "(?:$L(з|із|зі|на|до|у|в|с|from|to|into)\\s+)?$L$JAR\\s*[«\"“„]([^»\"”“„]+)[»\"”“]",
        I,
    )
    private val jarBalanceRx = Regex(
        "(?:$L(?:у|в)\\s+(?:банці|банке)(?:\\s*[«\"“][^»\"”]+[»\"”])?|${L}накопичено|${L}накоплено|${L}баланс банки)\\s*:?\\s*(?:вже\\s*|уже\\s*)?([+\\-−–]?)\\s?$NUM\\s?$CUR?",
        I,
    )
    private val jarInWords = Regex("$L(?:поповнен|пополнен|поклали|відклад|переказ на банку|top-?up)", I)
    private val jarOutWords = Regex("$L(?:знят|сняти|снят|вивели|переказ з банки|withdraw)", I)
    private val fromRx = Regex("^(від|от|from)(?:\\s*:\\s*|\\s+)(.+)$", I)
    private val toRx = Regex("^(кому|отримувач|получатель|to(?=\\s*:))(?:\\s*:\\s*|\\s+)(.+)$", I)
    private val noteRx = Regex(
        "^(?:кредитний ліміт|кредитный лимит|credit limit|ліміт|лимит|кешбек|кешбэк|кэшбэк|кеш-бек|cashback|cash back|комісія|комиссия|fee|без комісії|без комиссии|бонус)$R",
        I,
    )
    private val incomeWords = Regex(
        L + "(?:поповнення|надходження|зарахування|повернення(?!\\s+(?:кредит|борг|позик))|відшкодування|компенсац|" +
            "зараховано|надійшл|отримано|переказ від|від\\s*:|заробітн|зарплат|скасування|скасовано|" +
            "кешбек|кеш-бек|cashback|cash back|пополнение|зачислен|возврат(?!\\s+(?:кредит|долг))|получено|перевод от|от\\s*:|" +
            "отмена|кешбэк|кэшбэк|зарплата|refund|top-?up|received|transfer from|incoming|reversal)",
        I,
    )
    private val ruCard = listOf(
        "черн" to "Чорної", "бел" to "Білої", "железн" to "Залізної", "желт" to "Жовтої", "платин" to "Платинової",
        "евро" to "Єврової", "доллар" to "Доларової", "детск" to "Дитячої", "кредитн" to "Кредитної",
        "black" to "Чорної", "white" to "Білої", "iron" to "Залізної", "yellow" to "Жовтої", "platinum" to "Платинової",
        "euro" to "Єврової", "eur" to "Єврової", "dollar" to "Доларової", "usd" to "Доларової",
    )
    private val junk = Regex("[\\p{So}\\p{Sk}\\p{Cs}\\p{Co}\\p{Cn}\\x{1F000}-\\x{1FFFF}\\x{2600}-\\x{27BF}\\uFE0F\\u200D\\u20E3]")

    private val declinedRx = Regex(
        "$L(?:відмов|отказ|відхилен|отклон|недостатньо (?:коштів|грошей)|недостаточно средств|не вдалося списати|" +
            "не пройшл|не прошл|потрібно поповнити|поповніть картку|пополните карту|необходимо пополнить|" +
            "declined|insufficient funds|payment failed)",
        I,
    )

    private val arrowIn = Regex("👉\\s*💳")
    private val arrowOut = Regex("💳\\s*👉")

    /** A failed card payment: nothing was charged, so it isn't an operation. */
    fun isDeclined(text: String?): Boolean = text != null && declinedRx.containsMatchIn(text)

    private val signed = Regex("(?<![\\p{L}\\p{N}])[+\\-−–]\\s?\\d")

    private val anySum = Regex("(?<![\\p{L}\\p{N}.,])(\\d{1,3}(?:[ \\u00A0\\u202F]\\d{3})+|\\d+)(?:[.,](\\d{1,2}))?(?=\\s?(?:₴|€|\\$|zł|£|грн|uah|usd|eur|pln)|(?<=[₴€$£]\\s?[\\d., ]{1,12})(?!\\d))", RegexOption.IGNORE_CASE)

    /** Every sum with a currency next to it, in minor units. */
    fun sums(text: String): Set<Long> = anySum.findAll(text).mapNotNull { m ->
        m.groupValues[1].filter(Char::isDigit).toLongOrNull()?.takeIf { it < 1_000_000_000_000 }?.let { it * 100 + m.groupValues[2].padEnd(2, '0').toLong() }
    }.toSet()

    /** Only a card is named, with no arrow, sign or shop: it is not clear whether the money left this card or came from it. */
    fun unsure(title: String?, text: String?, p: ParsedNotification): Boolean {
        val all = listOfNotNull(title, text).joinToString("\n")
        return p.cardPhrase != null && p.otherCard == null && p.jarName == null && p.description == null && p.counterpartPhrase == null &&
            !signed.containsMatchIn(all.replace(balance, "")) && !arrowIn.containsMatchIn(all) && !arrowOut.containsMatchIn(all)
    }

    fun parse(title: String?, text: String?, allowDeclined: Boolean = false): ParsedNotification? {
        val given = listOfNotNull(title, text)
            .flatMap { it.split('\n') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (given.isEmpty() || (!allowDeclined && given.any { isDeclined(it) })) return null

        fun hasSum(l: List<String>) = l.any { !noteRx.containsMatchIn(clean(it)) && (amountSuffix.containsMatchIn(it.replace(balance, "")) || amountPrefix.containsMatchIn(it.replace(balance, ""))) }
        // The fee goes to the notes, unless the fee is the whole operation.
        val fees = given.map { Fees.split(it) }
        val bare = given.mapIndexed { i, l -> fees[i]?.name ?: l }.filter { it.isNotEmpty() }
        val apart = fees.any { it != null } && hasSum(bare)
        val lines = if (apart) bare else given
        val otherAmount = hasSum(lines)
        val toCard = given.any { arrowIn.containsMatchIn(it) }
        val fromCard = !toCard && given.any { arrowOut.containsMatchIn(it) }
        val otherLine = if (toCard || fromCard) lines.firstOrNull { Moves.phrase(clean(it), toCard) != null && !amountSuffix.containsMatchIn(it) } else null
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
        var maskedPreposition: String? = null
        var amountLineRest: String? = null
        var incomeHint = false
        val descCandidates = mutableListOf<String>()
        val notes = if (apart) fees.mapNotNull { it?.fee }.toMutableList() else mutableListOf()

        for (raw in lines) {
            var line = raw

            jarBalanceRx.find(line)?.let { b ->
                jarBalance = Money.parseMinor(b.groupValues[1] + b.groupValues[2])
                line = line.replace(b.value, " ")
            }
            jarQuoted.find(line)?.let { j ->
                jar = clean(j.groupValues[2])
                if (j.groupValues[1].isNotEmpty()) jarPreposition = preposition(j.groupValues[1])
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

            if (noteRx.containsMatchIn(clean(line)) && (amount != null || otherAmount)) {
                notes += clean(line)
                continue
            }
            if (incomeWords.containsMatchIn(raw) && !mobileRx.containsMatchIn(raw)) incomeHint = true

            val jm = jarRx.find(line)
            if (jm != null) {
                jar = clean(jm.groupValues[2])
                jarPreposition = preposition(jm.groupValues[1])
                continue
            }

            val mm = maskedCardRx.find(line)
            if (mm != null) {
                // Own cards are named by colour; a masked number is someone else's card.
                if (counterpart == null) counterpart = "•••• " + mm.groupValues[2]
                maskedPreposition = preposition(mm.groupValues[1])
                descCandidates += clean(line)
                continue
            }

            val cm = cardRx.find(line)
            if (cm != null) {
                val noun = cm.groupValues[3].lowercase()
                val phrase = clean(cm.groupValues[2])
                cardPhrase = if (noun.startsWith("картк") || noun.startsWith("рахун")) phrase
                    else ruCard.firstOrNull { phrase.lowercase().startsWith(it.first) }?.second ?: phrase
                cardPreposition = preposition(cm.groupValues[1])
                continue
            }

            val fm = fromRx.find(line)
            if (fm != null) {
                counterpart = clean(fm.groupValues[2])
                maskedPreposition = null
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

        // "👉💳 100 ₴, З Білої картки": the money came from the white card to another one, whose balance the push shows.
        val other = otherLine?.takeIf { !apart && jar == null && counterpart == null && sign.isNullOrEmpty() && amountLineRest.isNullOrEmpty() && descCandidates.none { it != clean(otherLine) } }
            ?.let { Moves.phrase(clean(it), toCard) }

        val direction = when {
            other != null -> if (toCard) Direction.IN else Direction.OUT
            jar != null && cardPreposition == null && counterpart == null -> if (jarFlow == Direction.IN) Direction.OUT else Direction.IN
            sign == "+" -> Direction.IN
            sign == "-" || sign == "−" || sign == "–" -> Direction.OUT
            cardPreposition == "на" || cardPreposition == "до" -> Direction.IN
            cardPreposition != null -> Direction.OUT
            maskedPreposition == "з" || maskedPreposition == "із" || maskedPreposition == "зі" -> Direction.IN
            maskedPreposition != null -> Direction.OUT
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
            description = if (other != null) clean(otherLine!!) else description,
            cardPhrase = cardPhrase.takeIf { other == null },
            cardKey = cardPhrase?.takeIf { other == null }?.let { CardKeys.normalize(it) },
            jarName = jar,
            jarFlow = jarFlow,
            jarBalanceMinor = jarBalance,
            counterpartPhrase = counterpart,
            balanceMinor = balanceMinor,
            rate = rate,
            notes = notes,
            otherCard = other,
        )
    }

    private fun preposition(p: String): String = when (val l = p.lowercase()) {
        "с", "from" -> "з"
        "to", "into" -> "на"
        else -> l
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
