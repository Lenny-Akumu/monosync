package ua.monosync.core

/** A Ukrainian bank app (or SMS sender) whose notifications monosync can read. */
data class UaBank(val key: String, val name: String, val packages: Set<String>)

object UaBanks {
    val all = listOf(
        UaBank("privat", "ПриватБанк", setOf("ua.privatbank.ap24")),
        UaBank("pumb", "ПУМБ", setOf("com.fuib.android.spot.online")),
        UaBank("oschad", "Ощадбанк", setOf("ua.oschadbank.online", "ua.com.oschadbank.online", "com.oschadbank.online")),
        UaBank("abank", "А-Банк", setOf("ua.com.abank")),
        UaBank("sense", "Sense Bank", setOf("ua.alfabank.mobile.android", "ru.alfabank.mobile.ua.android")),
        UaBank("raif", "Райффайзен Банк", setOf("ua.aval.dbo.client.android")),
        UaBank("izi", "izibank", setOf("ua.izibank.app")),
        UaBank("ukrsib", "УКРСИББАНК", setOf("com.ukrsibbank.client.android")),
        UaBank("otp", "ОТП Банк", setOf("ua.otpbank.android", "com.otpbank.ua")),
        UaBank("ukrgas", "Укргазбанк", setOf("ua.ukrgasbank.mobile", "com.ukrgasbank.online")),
        UaBank("tascom", "ТАСкомбанк", setOf("online.kapowai.tas2u")),
        UaBank("credagri", "Креді Агріколь", setOf("ua.creditagricole.mobile.app")),
        UaBank("ukrexim", "Укрексімбанк", setOf("com.eximb.enter")),
        UaBank("sport", "Sportbank", setOf("com.dyvotech.sportbank")),
        UaBank("amo", "amoBank", setOf("ua.bank.amo.app")),
        UaBank("forward", "Forward Bank", setOf("com.unitybars.bone.personal.forward")),
        UaBank("vostok", "Банк Восток", setOf("com.vostok.bv", "com.bank.vr")),
    )

    fun byPackage(pkg: String?): UaBank? = all.firstOrNull { pkg in it.packages }
    fun byKey(key: String?): UaBank? = all.firstOrNull { it.key == key }
}

/** Generic reader for card pushes and SMS of Ukrainian banks other than Mono. */
object BankPush {
    private const val NUM = "(\\d{1,3}(?:,\\d{3})+\\.\\d{1,2}|\\d{1,3}(?:\\.\\d{3})+,\\d{1,2}|\\d{1,3}(?:[ \\u00A0\\u202F\\u2009'`’]\\d{3})+(?:[.,]\\d{1,2})?|\\d{1,7}(?:[.,]\\d{1,2})?)"
    private const val CUR = "(₴|грн\\.?|гривень|гривні|UAH|€|EUR|\\$|USD|£|GBP|zł|PLN|CHF|NOK|SEK|DKK|CZK|HUF|CNY|TRY|RUB|RUR)"
    private val strange = setOf("CZK", "HUF", "CNY", "TRY", "RUB", "RUR")
    private const val L = "(?<![\\p{L}\\p{N}])"
    private val I = RegexOption.IGNORE_CASE

    private val money = Regex(
        "(?<![\\d\\p{L}*/,.\\-])(?<!\\d:)([+\\-−–]?)\\s?(?:$NUM\\s?$CUR|$CUR\\s?([+\\-−–]?)\\s?$NUM)(?![\\p{L}\\d/])",
        I,
    )
    private val keyed = Regex("$L(?:на\\s+суму|сума|сумма|na\\s+sumu|summa|suma|sum)\\s*[:=]?\\s*([+\\-−–]?)\\s?$NUM(?![\\d*])", I)

    private val balanceWords = Regex(
        "$L(?:бал\\.?|баланс\\p{L}*|bal\\.?|balans\\p{L}*|balance|залишок\\p{L}*|zalyshok|ost\\.?|ост\\.?|остаток|доступн\\p{L}*(?:\\s+сума)?|dostupn\\p{L}*|available|vash\\s+balans|власні\\s+кошти)\\s*[:=]?\\s*$",
        I,
    )
    private val limitWords = Regex("$L(?:кред\\.?\\s*ліміт|кредитний\\s+ліміт|kred\\.?\\s*limit|ліміт|limit|кредитні\\s+кошти|kredytni\\s+koshty|overdraft|овердрафт\\p{L}*|vykorystano(?:\\s+overdraft)?|over|курс|kurs|blokovan\\p{L}*|заблокован\\p{L}*|zablokovana\\s+suma)\\s*[:=]?\\s*$", I)
    private val feeWords = Regex("$L(?:комісія|комиссия|komisiia|komissia|komisiya|fee|commission)\\s*[:=]?\\s*$", I)
    private val cashbackWords = Regex("$L(?:кешбек|кэшбэк|cashback|keshbek)\\s*[:=]?\\s*$", I)

    private const val LW = "(?<!\\p{L})"
    private val inWords = Regex(
        "$LW(?:зарахування|зараховано|зарахован\\p{L}*|zarahuv\\p{L}*|zarahovano|zarakhov\\p{L}*|зачислен\\p{L}*|zachislen\\p{L}*|поповнення|popovnen\\p{L}*|пополнение|popolnenie|" +
            "надійшл\\p{L}*|nadijshl\\p{L}*|надходження|credit|отримано|otrymano|повернення|povernen\\p{L}*|salary|заробітн\\p{L}*|возврат|refund|" +
            "зарплата|zarplata|zarobitn\\p{L}*|пенсія|pensiia|nadhodzhenn\\p{L}*|nadkhodzhenn\\p{L}*|zarakhuv\\p{L}*|zarahuvan\\p{L}*|postuplen\\p{L}*|поступлен\\p{L}*|" +
            "нарахування|narakhuvan\\p{L}*|received|popovnennj\\p{L}*|vidmin\\p{L}*|відмін\\p{L}*|скасуван\\p{L}*|отмен\\p{L}*|vozvrat|" +
            "vyplat\\p{L}*|виплат\\p{L}*|protsent\\p{L}*|процент\\p{L}*|відсотк\\p{L}*|vnesen\\p{L}*|vneceni|внесен\\p{L}*|na\\s+kartk\\p{L}*|" +
            "відправник|vidpravnyk|отправитель|відправник|" +
            "переказ\\s+на\\s+(?:вашу\\s+)?карт\\p{L}*|perekaz\\s+na\\s+kart\\p{L}*|na\\s+vash\\p{L}*\\s+(?:rahunok|schet|kartu))",
        I,
    )
    private val outWords = Regex(
        "$LW(?:оплата|oplata|списання|списано|spysann\\p{L}*|spisanie|покупка|pokupka|зняття|znyattya|zniattia|снятие|debit|сплата|splata|" +
            "payment|purchase|withdraw\\p{L}*|переказ\\s+з|perekaz\\s+z|перевод\\s+с|оплачено|платіж|platizh|bankomat|банкомат)",
        I,
    )
    private val refund = Regex("$LW(?:vidmin\\p{L}*|відмін\\p{L}*|скасуван\\p{L}*|отмен\\p{L}*|povernen\\p{L}*|повернен\\p{L}*|возврат|vozvrat|refund)", I)
    private val skip = Regex(
        "$L(?:відмов\\p{L}*|отказ\\p{L}*|vidmov\\p{L}*|declined|недостатньо\\s+коштів|недостаточно|код\\s+підтвердження|код\\s+подтверждения|kod|пароль|parol|" +
            "підтвердіть|pidtverdit|otp\\s+code|одноразов\\p{L}*)",
        I,
    )
    private val cardMask = Regex("(?<!\\d)(?:\\d{4,6}[*xX•]{1,8}|\\d[*]|[*•]{1,8}|\\d{4}-)(\\d{2,4})(?!\\d)")
    private val time = Regex("(?<!\\d)\\d{1,2}:\\d{2}(?::\\d{2})?(?!\\d)")
    private val date = Regex("(?<!\\d)\\d{1,2}[./]\\d{1,2}(?:[./]\\d{2,4})?(?!\\d)")
    private val leadWords = Regex(
        "^(?:[\\s,.:;–-]|оплата|покупка|списання|зарахування|поповнення|переказ|сплата|oplata|pokupka|spysannya|zarahuvannya|popovnennya|" +
            "в|у|v|u|in|at|на|na|від|vid|від\\s+|магазин|merchant|торговець|опис|деталі|pos)+",
        I,
    )

    private data class Hit(val start: Int, val end: Int, val sign: String, val raw: String, val cur: Currency?, val role: String, val foreign: Boolean = false)

    fun isNoise(text: String) = skip.containsMatchIn(text)

    private val latinI = Regex("(?<=[\\u0400-\\u04FF])[iI]|[iI](?=[\\u0400-\\u04FF])")

    /** Banks often type Latin "i" inside Ukrainian words ("Комiсiя"). */
    private fun cyrI(s: String) = s.replace(latinI) { if (it.value == "i") "і" else "І" }

    private val strongIn = Regex("$LW(?:відправник|vidpravnyk|отправитель|perekaz\\s+vid|переказ\\s+від|перевод\\s+от|зі\\s+своєї|zi\\s+svoiei|perevod\\s+na\\s+kart\\p{L}*|перевод\\s+на\\s+карт\\p{L}*|popolnen\\p{L}*|пополнен\\p{L}*)", I)
    private val strongOut = Regex("$LW(?:одержувач|oderzhuvach|получатель|popovnenn?ia\\s+mobiln\\p{L}*|поповнення\\s+мобільн\\p{L}*|пополнение\\s+мобильн\\p{L}*)", I)

    fun parse(title: String?, text: String?): ParsedNotification? {
        val all = cyrI(listOfNotNull(title, text).joinToString("\n").replace('║', '\n').replace('\u00A0', ' '))
        if (all.isBlank() || isNoise(all)) return null
        val hits = mutableListOf<Hit>()
        for (m in money.findAll(all)) {
            val sign = m.groupValues[1].ifEmpty { m.groupValues[5] }
            val raw = m.groupValues[2].ifEmpty { m.groupValues[6] }
            val sym = m.groupValues[3].ifEmpty { m.groupValues[4] }
            val cur = Currency.bySymbol(sym)
            hits += Hit(m.range.first, m.range.last + 1, sign, raw, cur, role(all, m.range.first), sym.uppercase() in strange)
        }
        val firstAmount = hits.firstOrNull { it.role == "amount" }
        keyed.find(all)?.let { m ->
            if (firstAmount == null || m.range.first < firstAmount.start && hits.none { it.start in m.range }) {
                hits += Hit(m.range.first, m.range.last + 1, m.groupValues[1], m.groupValues[2], null, "amount")
            }
        }
        hits.sortBy { it.start }
        var main = hits.firstOrNull { it.role == "amount" && it.sign.isNotEmpty() } ?: hits.firstOrNull { it.role == "amount" } ?: return null
        // "-6€(303.03₴)": the bracketed figure is in the card's currency.
        val bracket = hits.firstOrNull { it.start > main.end && all.substring(main.end, it.start).trim() == "(" }
        val op = if (bracket != null) main else null
        if (bracket != null) main = bracket.copy(sign = main.sign)
        // A sum in koruny or lira must not be written down as hryvnias: another figure or nothing.
        if (main.foreign) main = hits.firstOrNull { it.role == "amount" && !it.foreign && it.cur != null }?.copy(sign = main.sign) ?: return null
        val amount = Money.parseMinor(main.raw)?.let { kotlin.math.abs(it) }?.takeIf { it > 0 } ?: return null

        val balanceHit = hits.firstOrNull { it.role == "balance" }
        val keyedBalance = balanceHit ?: Regex("$L(?:бал\\.?|баланс|bal\\.?|balans|balance|залишок|zalyshok|доступно|dostupno)\\s*[:=]?\\s*([+\\-−–]?)\\s?$NUM", I)
            .find(all, main.end)?.let { Hit(it.range.first, it.range.last + 1, it.groupValues[1], it.groupValues[2], null, "balance") }
        val balance = keyedBalance?.let { b -> Money.parseMinor(b.raw)?.let { if (b.sign.isNotEmpty() && b.sign != "+") -it else it } }

        val direction = when {
            refund.containsMatchIn(all) -> Direction.IN
            main.sign == "+" -> Direction.IN
            main.sign.isEmpty() && strongOut.containsMatchIn(all) -> Direction.OUT
            main.sign.isEmpty() && strongIn.containsMatchIn(all) -> Direction.IN
            main.sign.isNotEmpty() -> Direction.OUT
            else -> {
                val window = all.substring(maxOf(0, main.start - 90), minOf(all.length, main.end + 90))
                val i = inWords.find(window)
                val o = outWords.find(window)
                when {
                    i != null && o == null -> Direction.IN
                    i != null && o != null -> if (kotlin.math.abs(i.range.first - (main.start - maxOf(0, main.start - 90))) <
                        kotlin.math.abs(o.range.first - (main.start - maxOf(0, main.start - 90)))) Direction.IN else Direction.OUT
                    else -> Direction.OUT
                }
            }
        }

        val card = cardMask.find(all)?.groupValues?.get(1)
        val currency = main.cur ?: hits.firstOrNull { it.cur != null }?.cur
        return ParsedNotification(
            amountMinor = amount,
            currency = currency,
            direction = direction,
            description = payee(all, main, op, hits),
            cardPhrase = card?.let { "*$it" },
            cardKey = card,
            jarName = null,
            jarFlow = null,
            jarBalanceMinor = null,
            counterpartPhrase = null,
            balanceMinor = balance,
            rate = if (op != null && op.cur != null && op.cur != main.cur) {
                val a = Money.parseMinor(op.raw)?.toDouble() ?: 0.0
                if (a > 0) amount / a else null
            } else null,
            notes = emptyList(),
        )
    }

    private fun role(s: String, at: Int): String {
        val before = s.substring(maxOf(0, at - 28), at)
        return when {
            balanceWords.containsMatchIn(before) -> "balance"
            limitWords.containsMatchIn(before) -> "limit"
            feeWords.containsMatchIn(before) -> "fee"
            cashbackWords.containsMatchIn(before) -> "cashback"
            else -> "amount"
        }
    }

    private fun payee(s: String, main: Hit, op: Hit?, hits: List<Hit>): String? {
        val from = maxOf(main.end, op?.end ?: 0).let { e -> if (op != null) s.indexOf(')', e - 1).takeIf { it >= 0 }?.plus(1) ?: e else e }
        var seg = s.substring(minOf(from, s.length))
        val stops = listOfNotNull(
            hits.firstOrNull { it.start >= from }?.let { it.start - from },
            cardMask.find(seg)?.range?.first, time.find(seg)?.range?.first, date.find(seg)?.range?.first,
            Regex("$L(?:бал|bal|баланс|balans|balance|залишок|zalyshok|доступн|dostupn|комісія|komis|кешбек|кред|ost\\b|ост\\b)", I).find(seg)?.range?.first,
            seg.indexOf('\n').takeIf { it >= 0 }, Regex("\\.\\s").find(seg)?.range?.first,
        )
        seg = seg.substring(0, stops.minOrNull() ?: seg.length)
        seg = seg.replace(leadWords, "").trim().trim(',', '.', ':', ';', '-', '–', '(', ')').trim()
        if (seg.length >= 2 && seg.any { it.isLetter() }) return seg.take(80)
        // Merchant before the amount: "Сільпо: 120 грн".
        val head = s.substring(0, main.start).substringAfterLast('\n').replace(cardMask, "").replace(time, "").replace(date, "")
            .replace(leadWords, "").trim().trim(',', '.', ':', ';', '-', '–').trim()
        return head.takeIf { it.length in 2..60 && it.any { c -> c.isLetter() } && !inWords.matches(it) && !outWords.matches(it) }
    }
}
