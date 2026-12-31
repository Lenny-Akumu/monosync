package ua.monosync.desktop

import ua.monosync.common.veiled
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import ua.monosync.common.Hands
import ua.monosync.core.ai.AppAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Charge
import ua.monosync.core.Currency
import ua.monosync.core.DetectedSubscription
import ua.monosync.core.Period
import ua.monosync.core.Money
import ua.monosync.core.ai.readReceipt
import ua.monosync.core.SubscriptionDetector
import ua.monosync.core.ai.AI_PROVIDERS
import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiConfig
import ua.monosync.core.ai.AiSub
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.CLAUDE_MODELS
import ua.monosync.core.ai.FinanceChat
import ua.monosync.core.ai.AiBudget
import ua.monosync.core.Budgets
import ua.monosync.common.AnswerLook
import ua.monosync.common.RichAnswer
import ua.monosync.core.ai.FinanceData
import ua.monosync.core.ai.ChatLine
import ua.monosync.common.Arrive
import ua.monosync.common.ChatBar
import ua.monosync.common.ChatList
import ua.monosync.common.ChatStart
import ua.monosync.common.FileChip
import ua.monosync.common.PlanCard
import ua.monosync.common.Thinking
import ua.monosync.common.doubtText
import ua.monosync.common.send
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import ua.monosync.core.ai.aiProvider

class LocalFinance(private val state: AppState) : FinanceData {
    override suspend fun accounts() = aiAccounts(state)
    override suspend fun transactions(from: Long, to: Long) = aiTxs(state) { it.time in from until to }
    override suspend fun subscriptions() = aiSubs(state)

    override suspend fun categories() = state.categories.associateWith { it }
    override suspend fun options() = state.options()
    override suspend fun budgetCurrency() = state.budgetCurrencies.first()

    override suspend fun loans() = loanStates(state.db)

    override suspend fun salary() = state.salary
    override suspend fun salaries(txs: List<AiTx>) = state.pays

    override suspend fun status() = state.prefs.let { p ->
        fun time(ms: Long) = if (ms <= 0) "never" else java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().take(16)
        mapOf(
            "version" to (Updater.versionName ?: "dev"), "device" to "PC", "interface_language" to I18n.lang, "design" to state.style.title, "theme" to p.mode, "demo_data" to p.demo.toString(),
            "monobank" to if (p.token == null) "not connected" else "connected, last sync ${time(p.lastSync)}",
            "phone" to if (p.linkKey == null) "not connected" else "${p.phoneName}, last sync ${time(p.phoneSeen)}",
            "google_drive" to if (p.drive == null) "not connected" else "connected",
            "ai_service" to aiProvider(p.aiProvider).title, "offer_receipt_photo" to p.askReceipt.toString(),
            "categories" to state.categories.joinToString(),
        )
    }

    override suspend fun budgets(): List<AiBudget> {
        val from = state.monthStart(java.time.YearMonth.now())
        val spent = state.db.txs.filter { it.isOut && it.time >= from }.groupBy { state.cur(it) }.mapValues { (_, l) -> l.flatMap { state.parts(it).entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() } }
        return Budgets.currencies(state.prefs.budgets, state.prefs.moreBudgets).flatMap { c -> state.budgets(c).map { (n, v) -> AiBudget(n, v, spent[c]?.get(n) ?: 0, c) } }
    }
}

fun aiAccounts(state: AppState): List<AiAccount> = state.homeCards.firstOrNull()?.id.let { main ->
    state.db.accounts.filter { !it.hidden }.map { AiAccount(it.name, if (it.isJar) "jar" else if (it.isCash) "cash" else "card", it.balance, it.creditLimit, state.cur(it), it.id, it.id == main, it.maskedPan?.takeLast(4)) }
}

fun aiSubs(state: AppState): List<AiSub> = subscriptions(state.db)
    .map { AiSub(it.name, it.amountMinor, Currency.byIso(it.currencyIso) ?: Currency.UAH, it.period.name.lowercase(), it.nextCharge) }

fun aiTxs(state: AppState, only: (Tx) -> Boolean = { true }): List<AiTx> {
    val names = state.db.accounts.associate { it.id to it.name }
    return state.db.txs.filter(only).map {
        AiTx(it.time, it.amount, state.cur(it), it.description, state.category(it), names[it.accountId], it.note ?: it.comment, transfer = it.isTransfer, mcc = it.mcc,
            parts = state.parts(it).mapKeys { e -> e.key }, items = state.bill(it)?.let { b -> b.items.map { i -> "${i.name}: ${Money.format(i.amount, b.currency)}" } }.orEmpty(), id = it.id, tags = it.tags,
            accountId = it.accountId, otherId = it.transferId, extra = it.more)
    }
}

/** A subscription as shown and as it was found in the operations. */
data class SubRow(val shown: DetectedSubscription, val found: DetectedSubscription, val hidden: Boolean = false)

fun subscriptions(db: Db): List<DetectedSubscription> = subRows(db).filter { !it.hidden }.map { it.shown }

fun subRows(db: Db): List<SubRow> {
    val loans = db.loans.values.flatMapTo(HashSet()) { it.match }
    val list = foundSubs(db).filter { SubscriptionDetector.key(it.name) !in loans }
    val info = SubscriptionDetector.match(db.subInfo, list) { Triple(it.key, it.currencyIso, it.amountMinor) }.entries.associate { (k, s) -> s to db.subInfo.getValue(k) }
    return list.map { s ->
        val e = info[s] ?: return@map SubRow(s, s)
        val period = Period.byName(e.period)
        SubRow(
            s.copy(
                name = e.name, period = period, amountMinor = if (e.amount == e.was) s.amountMinor else e.amount,
                nextCharge = if (period == s.period) s.nextCharge else SubscriptionDetector.nextFrom(s.lastCharge, period, System.currentTimeMillis()),
            ), s, e.hidden,
        )
    }
}

private fun foundSubs(db: Db): List<DetectedSubscription> { val found = SubscriptionDetector.detect(
    db.txs.filter { it.isOut }.map { Charge(it.description, it.time, -it.amount, it.currency, it.accountId, it.mcc == 4899) },
    System.currentTimeMillis(),
)
    val own = db.subs.filter { k -> found.none { it.key == k } }.mapNotNull { k ->
        val l = db.txs.filter { it.isOut && SubscriptionDetector.key(it.description) == k }
        val t = l.maxByOrNull { it.time } ?: return@mapNotNull null
        var next = t.time
        while (next <= System.currentTimeMillis()) next = Period.MONTHLY.next(next, java.time.ZoneId.systemDefault())
        DetectedSubscription(k, t.description, Period.MONTHLY, -t.amount, t.currency, t.accountId, t.time, next, l.size)
    }
    return found + own
}

/** Talks to a fake server from the packaged app: a missing Java module shows up only there. */
fun aiCheck(url: String): Nothing {
    System.setProperty("monosync.dir", java.nio.file.Files.createTempDirectory("ms").toString())
    val state = AppState().apply { loadDemo() }
    val ok = listOf("claude", "openai", "gemini").all { p ->
        val res = runCatching { kotlinx.coroutines.runBlocking { FinanceChat(AiConfig(p, "k", "m", url).open(), LocalFinance(state)).ask("test") } }
        println("$p: ${res.getOrElse { it.stackTraceToString() }}")
        "SMOKE-OK" in res.getOrNull().orEmpty()
    }
    val receipt = runCatching {
        val png = org.jetbrains.skia.Surface.makeRasterN32Premul(900, 2600).makeImageSnapshot().encodeToData()!!.bytes
        AiConfig("claude", "k", "m", url).open().readReceipt(listOf(photoJpeg(png), photoJpeg(png)), emptyMap()).items.size
    }
    println("receipt: ${receipt.getOrElse { it.stackTraceToString() }}")
    val pdf = runCatching {
        val out = java.io.ByteArrayOutputStream()
        org.apache.pdfbox.pdmodel.PDDocument().use { it.addPage(org.apache.pdfbox.pdmodel.PDPage()); it.save(out) }
        aiFile("a.pdf", out.toByteArray()).photos.size
    }
    println("pdf: ${pdf.getOrElse { it.stackTraceToString() }}")
    val all = ok && receipt.getOrNull() == 3 && pdf.getOrNull() == 1
    println(if (all) "AI CHECK PASSED" else "AI CHECK FAILED")
    kotlin.system.exitProcess(if (all) 0 else 1)
}

@Composable
internal fun answerLook(): AnswerLook {
    val p = LocalPal.current
    return AnswerLook(p.ink, p.sub, p.accent, p.panel2, p.bad, if (p.cash) Onest else null, I18n.locale, ::tr)
}

@Composable
fun AiScreen(state: AppState) {
    val ready = state.aiConfig.ready
    LaunchedEffect(Unit) { state.aiSetup = !ready; state.loadAiModels(); state.desk.load() }
    val setup = state.aiSetup
    val list = setup || CHATS !in state.prefs.closed
    val p = LocalPal.current
    Column(Modifier.fillMaxSize()) {
        Header("ШІ-помічник", aiProvider(state.prefs.aiProvider).title + state.aiConfig.model.let { if (it.isEmpty()) "" else " · $it" }) {
            IconBtn(Icons.Rounded.Add, "Новий чат", { state.desk.fresh() })
            IconBtn(Icons.Rounded.Forum, if (list && !setup) "Сховати список чатів" else "Список чатів", { if (setup) { state.aiSetup = false; if (CHATS in state.prefs.closed) state.toggleSection(CHATS) } else state.toggleSection(CHATS) }, tint = if (list && !setup) p.accent else p.ink)
            IconBtn(Icons.Rounded.Tune, "Налаштування ШІ", { state.aiSetup = !setup }, tint = if (setup) p.accent else p.ink)
        }
        Row(Modifier.weight(1f)) {
            Chat(state, Modifier.weight(1f).fillMaxHeight())
            AnimatedVisibility(list, enter = expandHorizontally(tween(260)) + fadeIn(tween(260)), exit = shrinkHorizontally(tween(220)) + fadeOut(tween(160))) {
                AnimatedContent(setup, Modifier.padding(start = 20.dp).fillMaxHeight(), transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }) { s ->
                    if (s) AiSetup(state, Modifier.width(360.dp).fillMaxHeight())
                    else Panel(Modifier.width(290.dp).fillMaxHeight(), padding = 14.dp) { ChatList(state.desk, answerLook(), Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

private const val CHATS = "ai-chats"
private val photo: (ByteArray) -> androidx.compose.ui.graphics.ImageBitmap? = { b -> runCatching { org.jetbrains.skia.Image.makeFromEncoded(b).toComposeImageBitmap() }.getOrNull() }

@Composable
private fun Chat(state: AppState, modifier: Modifier) {
    val p = LocalPal.current
    val desk = state.desk
    val look = answerLook()
    val focus = remember { FocusRequester() }
    val list = remember(desk.id) { LazyListState(desk.lines.size) }
    val ready = state.aiConfig.ready
    LaunchedEffect(ready, desk.busy, desk.lines.size, desk.fixing, state.mic, state.draft == null) { if (ready && state.draft == null) runCatching { focus.requestFocus() } }
    val hands = remember(state) {
        Hands(
            card = { name -> AppAction.find(state.cards + state.jars, name) { it.name }?.let { a -> { m -> MiniCard(state, a, m) } } },
            label = { a -> if (a.verb == AppAction.Verb.BUDGET) "${tr("Ліміт")} · ${tr(a.category!!)}: ${Money.formatShort(a.amount!!, a.currency ?: Currency.UAH)}" else tr(a.label) }, run = state::act,
            year = { a ->
                val years = remember(state.db.txs) { state.db.txs.filter { it.isOut }.mapTo(HashSet()) { java.time.Instant.ofEpochMilli(it.time).atZone(java.time.ZoneId.systemDefault()).year } }
                ua.monosync.common.YearAnswer(years, a.year, boardLook()) { state.wrapped = it }
            },
        )
    }
    val known = remember(desk.id) { desk.lines.size }
    LaunchedEffect(desk.id, desk.lines.size, desk.busy) { if (desk.lines.size > known || desk.busy) list.animateScrollToItem(desk.lines.size) }
    Column(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        LazyColumn(Modifier.weight(1f).widthIn(max = 860.dp).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (desk.lines.isEmpty()) item { ChatStart(desk, look.copy(box = p.panel), aiProvider(state.prefs.aiProvider).title, Modifier.widthIn(max = 620.dp).padding(top = 24.dp)) }
            itemsIndexed(desk.lines, key = { i, _ -> "${desk.id}/$i" }) { i, l -> Arrive(i >= known) { Bubble(state, i, l, look, hands) { focus.requestFocus() } } }
            if (desk.busy) item("busy") { Thinking(look.copy(box = p.panel)) }
            item("end") { Spacer(Modifier.height(2.dp)) }
        }
        ChatBar(
            desk, look.copy(box = p.panel), "Напиши або скажи, що зробити…", state.mic, state.micLevel, photo,
            onClip = { pickFiles().takeIf { it.isNotEmpty() }?.let { f -> state.attach { f.map(::aiFile) } } }, onMic = state::talk,
            modifier = Modifier.widthIn(max = 860.dp).fillMaxWidth(),
            field = Modifier.focusRequester(focus).onPreviewKeyEvent { e ->
                when {
                    (e.key == Key.Enter || e.key == Key.NumPadEnter) && !e.isShiftPressed -> { if (e.type == KeyEventType.KeyDown) desk.send(); true }
                    e.key == Key.V && (e.isCtrlPressed || e.isMetaPressed) && e.type == KeyEventType.KeyDown -> pasted()?.let { state.attach(it); true } ?: false
                    else -> false
                }
            },
        )
    }
}

@Composable
private fun Bubble(state: AppState, i: Int, l: ChatLine, look: AnswerLook, hands: Hands, focus: () -> Unit) {
    val p = LocalPal.current
    val desk = state.desk
    if (l.mine || l.error) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), if (l.mine) Alignment.End else Alignment.Start) {
        l.files.forEachIndexed { n, f -> FileChip(f, l.photos.getOrNull(n).takeIf { l.files.size == l.photos.size }, look, photo) }
        if (l.text.isNotEmpty()) Box(Modifier.widthIn(max = 620.dp).clip(RoundedCornerShape(20.dp, 20.dp, if (l.mine) 6.dp else 20.dp, if (l.mine) 20.dp else 6.dp)).background(if (l.mine) p.accent else Color(0xFFB3261E)).padding(horizontal = 16.dp, vertical = 11.dp)) {
            SelectionContainer { Text((if (l.error) tr(l.text) else l.text).veiled(), color = if (l.mine) p.onAccent else Color.White, fontSize = 15.sp, lineHeight = 22.sp, fontFamily = if (p.cash) Onest else null) }
        }
    } else Column(Modifier.widthIn(max = 720.dp), Arrangement.spacedBy(10.dp)) {
        if (l.text.isNotEmpty()) Box(Modifier.then(if (l.text.length < 60) Modifier else Modifier.fillMaxWidth()).clip(RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp)).background(p.panel).padding(horizontal = 20.dp, vertical = 16.dp)) {
            SelectionContainer { RichAnswer(l.text, look, hands = hands) }
        }
        l.plan?.let { plan ->
            PlanCard(plan, look.copy(box = p.panel), desk.fixing == i, desk.canUndo(i), { desk.confirm(i) }, { desk.decline(i) }, { desk.back(i) }, { d -> desk.draft = tr(doubtText(d)); focus() }, { desk.leaveIt() }, Modifier.widthIn(max = 520.dp))
        }
    }
}

@Composable
private fun MiniCard(state: AppState, a: Account, modifier: Modifier) =
    CardThumb(a, (if (a.isJar) state.jars else state.cards).indexOfFirst { it.id == a.id }.coerceAtLeast(0), modifier.clickable { state.act(AppAction(AppAction.Verb.OPERATIONS, "", account = a.name)) }, live = true) {
        val ink = ua.monosync.common.Skins.ink(a.skin) ?: Color.White
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            T(a.name, color = ink, size = 13.sp, weight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            T(Money.formatShort(if (a.isJar) a.balance else a.available(), state.cur(a)), color = ink, size = 18.sp, weight = FontWeight.Bold)
        }
    }

@Composable
internal fun AiSetup(state: AppState, modifier: Modifier, open: Boolean = false) {
    val p = LocalPal.current
    val provider = aiProvider(state.prefs.aiProvider)
    val hasKey = provider.id in state.prefs.aiKeys
    var picking by remember { mutableStateOf(open) }
    Panel(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Сервіс", weight = FontWeight.SemiBold)
            Pick(provider.title, on = true, icon = if (picking) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) { picking = !picking }
            if (!picking) T("GPT, Gemini, Grok, DeepSeek та інші: натисни, щоб вибрати", color = p.sub, size = 12.sp, maxLines = 2)
            if (picking) {
                AI_PROVIDERS.filter { it.id != provider.id && !it.device }.forEach { Pick(it.title, on = false) { picking = false; state.setAiProvider(it.id) } }
                return@Column
            }
            key(provider.id) {
                if (provider.custom) {
                    var url by remember { mutableStateOf(state.prefs.aiUrl) }
                    T("Адреса сервісу", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Input(url, { url = it }, "https://…/v1", Modifier.fillMaxWidth())
                    Btn("Зберегти", { state.setAiUrl(url) })
                }
                if (!provider.local) {
                    var secret by remember { mutableStateOf("") }
                    val uri = LocalUriHandler.current
                    T(if (hasKey) "Ключ підключено" else "Ключ API", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Input(secret, { secret = it }, if (hasKey) "••••••••" else "Встав ключ", Modifier.fillMaxWidth(), hidden = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn(if (hasKey) "Замінити ключ" else "Підключити", { if (secret.isNotBlank()) { state.setAiKey(secret); secret = "" } }, primary = true)
                        if (hasKey) Btn("Відключити", { state.setAiKey("") }) else provider.keyUrl?.let { Btn("Де взяти ключ", { runCatching { uri.openUri(it) } }) }
                    }
                    T("Ключ зберігається тільки на цьому комп'ютері. Запити оплачуються за тарифами сервісу.", color = p.sub, size = 12.sp, maxLines = 3)
                } else T("Безкоштовно й без інтернету: запусти програму та завантаж у ній модель, що вміє викликати інструменти.", color = p.sub, size = 13.sp, maxLines = 4)
                T("Модель", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                val current = state.aiConfig.model
                if (provider.id == "claude") CLAUDE_MODELS.forEach { (id, label) -> Pick(label, id == current) { state.setAiModel(id) } } else Models(state, current)
            }
            if (hasKey || provider.local) {
                Switcher("Розкладати по моїх категоріях", state.prefs.aiSort) { state.updatePrefs { it.copy(aiSort = !it.aiSort) } }
                T("ШІ вивчає створені тобою категорії й пропонує їх для схожих магазинів. Для цього сервісу надсилаються назви магазинів, їхні типи й товари з чеків, без сум і рахунків.", color = p.sub, size = 12.sp, maxLines = 5)
            }
        }
    }
}

@Composable
private fun Models(state: AppState, current: String) {
    val p = LocalPal.current
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    if (current.isNotEmpty()) Pick(current, true) {}
    Input(query, { query = it }, "Знайти модель або вписати назву", Modifier.fillMaxWidth())
    state.aiModelsStatus?.let { T(it, color = p.sub, size = 13.sp, maxLines = 4) }
    val shown = state.aiModels.filter { it != current && it.contains(q, ignoreCase = true) }
    if (q.isNotEmpty() && q != current && q !in state.aiModels) Btn("Використати цю назву", { state.setAiModel(q); query = "" })
    shown.take(30).forEach { Pick(it, false) { state.setAiModel(it); query = "" } }
    if (shown.size > 30) T("Показано 30 з ${shown.size}, звузь пошук", color = p.sub, size = 12.sp)
}

@Composable
private fun Pick(text: String, on: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.panel2).then(if (on) Modifier.border(2.dp, p.accent, shape) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(text, Modifier.weight(1f), weight = if (on) FontWeight.SemiBold else FontWeight.Normal)
        icon?.let { Icon(it, null, tint = p.sub, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
internal fun Input(value: String, onValue: (String) -> Unit, hint: String, modifier: Modifier, hidden: Boolean = false, lines: Int = 1, focus: FocusRequester? = null) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.clip(shape).background(p.panel).border(1.dp, p.line, shape).padding(12.dp)) {
        if (value.isEmpty()) T(hint, color = p.sub)
        BasicTextField(
            value, onValue, singleLine = lines == 1, maxLines = lines, modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
            textStyle = TextStyle(color = p.ink, fontSize = 14.sp, fontFamily = if (p.cash) Onest else null), cursorBrush = SolidColor(p.accent),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        )
    }
}
