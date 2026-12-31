package ua.monosync.desktop

import ua.monosync.core.ai.Chat
import ua.monosync.core.ai.ChatLine
import ua.monosync.core.ai.Plan
import ua.monosync.core.ai.Step
import ua.monosync.core.Currency
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.monosync.common.Skins
import ua.monosync.common.flowArt
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/** Renders every style and screen with demo data, for checks without a display. */
object Shots {
    private const val RAIL_Y = 400f
    /** Red, green, blue. */
    private const val GIF = "R0lGODlhCAAFAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAACAAFAAAIDQABCBxIsKDBgwgJBgQAIfkEAQoAAQAsAAAAAAgABQCBAP8AAAAAAAAAAAAACA0AAQgcSLCgwYMICQYEACH5BAEKAAEALAAAAAAIAAUAgQAA/wAAAAAAAAAAAAgNAAEIHEiwoMGDCAkGBAA7"

    fun run(dir: String) {
        val out = File(dir).apply { mkdirs() }
        System.setProperty("monosync.dir", File(out, "data").absolutePath)
        val state = AppState()
        state.setLang("uk")
        state.loadDemo(); state.message = null
        state.updatePrefs { it.copy(snow = false, mode = Mode.STYLE.id) }
        if (System.getProperty("shots.only") == "logos") { logos(out); periods(state, out); return }
        if (System.getProperty("shots.only") == "wrapped") {
            state.open(Screen.AI); state.wrappedAt = 99; state.wrapped = java.time.LocalDate.now().year
            for (w in listOf(320, 400)) shot(state, File(out, "wrapped-$w.png"), w, 800)
            state.wrapped = null; return
        }
        if (System.getProperty("shots.only") == "hush") { hush(state, out); return }
        if (System.getProperty("shots.only") == "doubles") return doubles(state, out)
        if (System.getProperty("shots.only") == "loans") return loansCheck(state, out)
        if (System.getProperty("shots.only") == "jars") {
            state.open(Screen.JARS); shot(state, File(out, "road.png"), 1300, 850); state.updatePrefs { it.copy(jarGlass = true) }
            for (s in Style.entries) { state.setStyle(s); shot(state, File(out, "jars-${s.id}.png"), 1300, 850) }
            state.setMode(Mode.DARK); shot(state, File(out, "jars-dark.png"), 1300, 850); return
        }
        if (System.getProperty("shots.only") == "lock") { lock(state, out); return }
        if (System.getProperty("shots.only") == "banks") { banks(state, out); return }
        if (System.getProperty("shots.only") == "scale") {
            state.open(Screen.SETTINGS); state.part = Part.LOOK
            for (n in listOf(80, 150)) { state.setScale(n); shot(state, File(out, "scale-$n.png"), 1890, 1050); shot(state, File(out, "scale-$n-small.png"), 1100, 700) }
            state.setScale(125); state.openTx(state.db.txs.first { it.isOut }); shot(state, File(out, "scale-op.png"), 1890, 1050); state.setScale(100); return
        }
        if (System.getProperty("shots.only") == "intro") { intro(state, out); return }
        if (System.getProperty("shots.only") == "op") { opWindow(state, out); return }
        if (System.getProperty("shots.only") == "marks") { marks(state, out); return }
        if (System.getProperty("shots.only") == "menu") { menu(state, out); return }
        if (System.getProperty("shots.only") == "year") { yearChat(state, out); return }
        if (System.getProperty("shots.only") == "slip") { slip(state, out); return }
        if (System.getProperty("shots.only") == "search") { search(state, out); return }
        if (System.getProperty("shots.only") == "hints") { hints(state, out); return }
        if (System.getProperty("shots.only") == "guides") { guides(state, out); return }
        if (System.getProperty("shots.only") == "designs") { designs(state, out); return }
        if (System.getProperty("shots.only") == "titles") { titles(out); return }
        if (System.getProperty("shots.only") == "rates") { rates(state, out); return }
        if (System.getProperty("shots.only") == "insights") { insights(state, out); return }
        if (System.getProperty("shots.only") == "notes") { notes(state, out); return }
        if (System.getProperty("shots.only") == "receipt") {
            val t = state.db.txs.first { it.isOut }
            state.setReceipt(t.id, ua.monosync.core.Receipt(listOf(ua.monosync.core.ReceiptItem("Хліб", 4500, "Продукти"), ua.monosync.core.ReceiptItem("Шампунь", 12900, "Краса")), -t.amount, null))
            sortCheck(state, out, t); receiptCheck(state, out); return
        }
        homeCurrency(state, out)
        if (System.getProperty("shots.only") == "home") return
        settings(state, out)
        if (System.getProperty("shots.only") == "settings") return
        val plan = Style.entries.flatMap { s -> listOf(Screen.HOME, Screen.OPS, Screen.CARDS, Screen.ANALYTICS, Screen.SETTINGS).map { s to it } }
        for ((style, screen) in plan) {
            state.setStyle(style); state.screen = screen; state.editing = null
            shot(state, File(out, "${style.id}-${screen.name.lowercase()}.png"))
        }
        state.screen = Screen.AI
        for (style in Style.entries) { state.setStyle(style); shot(state, File(out, "${style.id}-ai.png")) }
        state.desk.lines = listOf(ChatLine(true, "Скільки я витратив цього місяця?"), ChatLine(false, "Цього місяця 14 230 ₴. Найбільше пішло на продукти: 5 120 ₴."), ChatLine(true, "Де я можу зекономити?"), ChatLine(false, SAMPLE), ChatLine(false, "Немає зв'язку з ШІ", error = true))
        state.setStyle(Style.CLASSIC)
        shot(state, File(out, "ai-chat.png"))
        state.desk.lines = listOf(ChatLine(true, "Як додати витрату на мою єврову картку?"), ChatLine(false, HELP), ChatLine(true, "Запиши каву 85 грн з чорної і постав ліміт на кафе 2000"), ChatLine(false, NOTE))
        state.setStyle(Style.PREMIUM); shot(state, File(out, "ai-help.png")); state.setMode(Mode.DARK); shot(state, File(out, "ai-help-dark.png")); state.setMode(Mode.STYLE); state.setStyle(Style.CLASSIC)
        plans(state, out)
        chatCheck(state)
        ImageComposeScene(400, 1300, Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(state.style)) { AiSetup(state, androidx.compose.ui.Modifier, open = true) }
        }.use { File(out, "ai-services.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        state.setStyle(Style.PANES); state.screen = Screen.CARDS; state.editing = state.cards.first()
        shot(state, File(out, "editor.png"))
        state.editing = null
        notes(state, out)
        skins(state, out)
        dragCheck(state, File(out, "drag.png"))
        for (style in Style.entries) for (mode in listOf(Mode.LIGHT, Mode.DARK)) {
            state.setStyle(style); state.setMode(mode)
            for (screen in listOf(if (style == Style.PANES) Screen.OPS else Screen.HOME, Screen.ANALYTICS)) { state.open(screen); shot(state, File(out, "${style.id}-${mode.id}-${screen.name.lowercase()}.png")) }
        }
        state.setMode(Mode.STYLE); state.setStyle(Style.PREMIUM)
        state.setBudget("Продукти", 1500000); state.setBudget("Одяг", 2500000)
        for (look in listOf(ua.monosync.common.Cash.TILES, ua.monosync.common.Cash.CARD)) {
            state.updatePrefs { it.copy(cash = look) }
            for (screen in listOf(Screen.HOME, Screen.OPS, Screen.SETTINGS)) { state.open(screen); shot(state, File(out, "cash-$look-${screen.name.lowercase()}.png")) }
        }
        state.setMode(Mode.LIGHT); state.open(Screen.HOME); shot(state, File(out, "cash-card-light.png"))
        state.setMode(Mode.STYLE); shot(state, File(out, "cash-card-small.png"), 1100, 700)
        railCheck(state, out)
        state.setBudget("Одяг", null); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.TILES) }
        state.setMode(Mode.LIGHT); state.setStyle(Style.PANES)
        state.askPeriod = true; shot(state, File(out, "period.png")); state.askPeriod = false
        state.setBudget("Продукти", 600000); state.setBudget("Транспорт", 100000)
        state.open(Screen.ANALYTICS)
        for (i in 1..4) { state.analyticsTab = i; shot(state, File(out, "tab-$i.png")) }
        state.analyticsTab = 0
        state.pairing = ua.monosync.core.sync.Pairing(listOf("192.168.0.10"), 47123, ua.monosync.core.sync.Pairing.newKey(), "PC"); shot(state, File(out, "pair.png")); state.pairing = null
        state.updatePrefs { it.copy(linkKey = "demo", phoneSeen = System.currentTimeMillis(), phoneName = "Pixel 8") }
        state.askCash = ""; shot(state, File(out, "cash-add.png")); state.askCash = null
        state.open(Screen.SUBS); shot(state, File(out, "subs.png"))
        state.editingSub = subRows(state.db).first(); shot(state, File(out, "sub-edit.png")); state.editingSub = null
        state.updatePrefs { it.copy(linkKey = null, phoneSeen = 0, phoneName = "") }
        guides(state, out)
        val t = state.db.txs.first { it.isOut }
        state.setReceipt(t.id, ua.monosync.core.Receipt(listOf(ua.monosync.core.ReceiptItem("Хліб", 4500, "Продукти"), ua.monosync.core.ReceiptItem("Шампунь", 12900, "Краса")), -t.amount, null, "Сільпо", null))
        state.openTx(t); shot(state, File(out, "receipt.png"))
        opsCheck(state, out, t)
        sortCheck(state, out, t)
        budgetCheck(state, out)
        pagesCheck(state, out)
        leanCheck(state, out)
        moneyCheck(state, out)
        loansCheck(state, out)
        doubles(state, out)
        receiptCheck(state, out)
        looksCheck(state, out)
        insights(state, out)
        state.draft = t; shot(state, File(out, "form.png"))
        state.drill(OpsFilter.month(java.time.YearMonth.now(), "out", "Продукти")); state.toggleSection("accounts"); shot(state, File(out, "drill.png"))
        state.toggleSide(false); state.updatePrefs { it.copy(snow = true) }; state.setMode(Mode.DARK)
        state.update = UpdateState.Available(Release(99, "1.0.99", "", "", 0, null, "")); shot(state, File(out, "slim-snow-update.png"))
        for ((name, look) in listOf("cash" to Style.PREMIUM, "bento" to Style.BENTO, "glass" to Style.GLASS)) {
            state.setStyle(look); state.update = UpdateState.Busy(Release(99, "1.0.99", "", "", 0, null, ""), 0.46f); shot(state, File(out, "update-$name.png"))
        }
        state.update = UpdateState.Idle; state.setMode(Mode.STYLE); state.updatePrefs { it.copy(snow = false, slim = null) }
        state.setLang("en"); state.setStyle(Style.CLASSIC); state.screen = Screen.HOME
        shot(state, File(out, "en-classic-home.png"))
        state.setLang("uk")
        println("shots: ${out.listFiles { f -> f.extension == "png" }?.size}")
    }

    private fun receiptCheck(state: AppState, out: File) {
        val was = state.style
        fun r(n: String, a: Long, c: String?) = ua.monosync.core.ReceiptItem(n, a, c)
        val c = state.categories
        val bill = ua.monosync.core.Receipt(listOf(r("Сир Гауда 45%", 18_950, c[0]), r("Молоко 2,5% 900 мл", 5_490, c[0]), r("Порошок для прання", 24_900, c.getOrNull(3)), r("Пакет", 300, null)), 49_640, ua.monosync.core.Currency.UAH, "Сільпо", java.time.LocalDate.now().minusDays(1).toString(), "18:42", false, null)
        state.updatePrefs { it.copy(askReceipt = true) }
        state.open(Screen.OPS); state.newTx(); shot(state, File(out, "receipt-ask-off.png"))
        state.updatePrefs { it.copy(aiProvider = "claude", aiKeys = mapOf("claude" to "k")) }
        for (s in Style.entries) { state.setStyle(s); shot(state, File(out, "receipt-ask-${s.id}.png")) }
        state.asksReceipt = false; state.scanned = bill; shot(state, File(out, "receipt-form.png"))
        state.scanned = bill.copy(total = 60_000); shot(state, File(out, "receipt-form-uneven.png"))
        ImageComposeScene(1160, 560, Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(state.style)) {
                listOf(1, 3, 5).forEachIndexed { i, n ->
                    ua.monosync.common.ReceiptShots(
                        boardLook(), n, 5, androidx.compose.ui.Modifier.offset((10 + i * 385).dp, 10.dp).size(360.dp, 540.dp),
                        photo = { k, m -> androidx.compose.foundation.layout.Box(m.background(androidx.compose.ui.graphics.Color(0xFFB9C2CC - k * 0x111111))) }, {}, {}, {}, {},
                    )
                }
            }
        }.use { File(out, "receipt-shots.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        state.draft = null
        state.syncStatus = "Ліміт Monobank: ще 24 с"; state.syncPart = 0.6f
        shot(state, File(out, "sync-line.png")); state.syncStatus = null; state.syncPart = null
        state.updatePrefs { it.copy(aiKeys = emptyMap()) }
        state.setStyle(was)
        println("RECEIPT ASK OK")
    }

    private fun loansCheck(state: AppState, out: File) {
        val was = state.style; val day = java.time.LocalDate.now().minusMonths(3).plusDays(9).toEpochDay()
        fun loan(id: String, name: String, sum: Long, payment: Long, count: Int, before: Int, parts: Boolean, at: Long = day) = ua.monosync.core.Loan(id, name, 980, sum, payment, count, at, parts, before)
        state.open(Screen.LOANS); shot(state, File(out, "loans-empty.png"))
        listOf(loan("l1", "Ноутбук", 4_200_000, 420_000, 10, 4, true), loan("l2", "Ремонт", 12_000_000, 667_200, 24, 3, false, day - 15), loan("l3", "Навушники", 600_000, 200_000, 3, 3, true)).forEach(state::saveLoan)
        for (s in Style.entries) { state.setStyle(s); shot(state, File(out, "loans-${s.id}.png")) }
        state.setMode(Mode.DARK); shot(state, File(out, "loans-dark.png"), 1100, 700); state.setMode(Mode.LIGHT)
        state.editingLoan = state.db.loans.getValue("l2"); shot(state, File(out, "loan-form.png")); state.editingLoan = null
        for ((id, s, d) in listOf(Triple("l1", Style.PREMIUM, true), Triple("l2", Style.CLASSIC, false), Triple("l1", Style.GLASS, false), Triple("l3", Style.BENTO, true))) {
            state.setStyle(s); state.setMode(if (d) Mode.DARK else Mode.LIGHT); state.loanOpen = id; shot(state, File(out, "loan-page-$id-${s.id}.png"), 1300, 850)
        }
        state.setStyle(Style.PREMIUM); shot(state, File(out, "loan-page-small.png"), 700, 1100); state.setMode(Mode.LIGHT)
        state.loanOpen = "l1"; tapped(state, out, "loan-open-wide", 1300, 850, 420f, 300f); tapped(state, out, "loan-open-small", 700, 1100, 340f, 300f)
        state.setMode(Mode.LIGHT); state.open(Screen.LOANS)
        state.setStyle(was)
        println("LOANS OK")
    }

    /** Jars in transfers, their colours, a top-up with cash and Google Drive. */
    private fun moneyCheck(state: AppState, out: File) {
        val was = state.style
        val card = state.cards.first { !it.isCash }
        val now = System.currentTimeMillis()
        state.saveTx(Tx("own:jar", card.id, now - 3_600_000, "Поповнення банки", amount = -150_000, currency = card.currency, kind = "transfer", transferId = state.jars.first().id, edited = true))
        val t = state.db.txs.first { it.id == "own:jar" }
        for (s in listOf(Style.CLASSIC, Style.PREMIUM, Style.PANES)) { state.setStyle(s); state.open(Screen.OPS); state.openTx(t); shot(state, File(out, "jar-move-${s.id}.png")) }
        state.setMode(Mode.DARK); shot(state, File(out, "jar-move-dark.png")); shot(state, File(out, "jar-move-small.png"), 1100, 700); state.setMode(Mode.LIGHT)
        state.setJarColor(state.jars.first().id, androidx.compose.ui.graphics.Color(0xFF00B3A4))
        state.open(Screen.JARS); shot(state, File(out, "jars-tint.png"))
        state.editingJar = state.jars.first().id; shot(state, File(out, "jar-color.png")); state.editingJar = null
        state.setJarColor(state.jars.first().id, null); state.removeTx("own:jar")
        val boxes = listOf(state.setCash(ua.monosync.core.Currency.UAH, 500_000), state.setCash(ua.monosync.core.Currency.USD, 40_000))
        state.saveTx(Tx("own:mg", card.id, now + 5_000, "MoneyGram", amount = 200_000, currency = card.currency))
        state.cashAsked = state.db.txs.first { it.id == "own:mg" }
        state.open(Screen.HOME); shot(state, File(out, "cash-in.png")); state.cashAsked = null
        state.removeTx("own:mg"); boxes.forEach(state::removeCash)
        ImageComposeScene(900, 520, Density(1f)) { androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(state.style)) { DrivePanel(state) } }.use { File(out, "drive.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        state.setStyle(was)
        println("MONEY OK")
    }

    /** Phone skins on every kind of card, and a GIF that has to move. */
    /** Every banknote on a card, and the cards of the app with them. */
    private fun notes(state: AppState, out: File) {
        val was = state.cards
        val db = state.db
        val all = listOf("UAH", "USD", "EUR", "PLN", "GBP", "CHF", "CZK").flatMap { Skins.notes(it) }
        check(all.size == 14 && all.all { it.picture != null }) { "a banknote has no picture" }
        val codes = listOf("PLN", "GBP", "CHF", "CZK")
        val ids = was.take(4).map { it.id }
        for (part in listOf("", "-dark")) {
            state.updateDb { d -> d.copy(accounts = d.accounts.map { a -> ids.indexOf(a.id).let { i -> if (i < 0) a else a.copy(currency = ua.monosync.core.Currency.byCode(codes[i])!!.iso, skin = "note:" + codes[i].lowercase() + part) } }) }
            for (style in Style.entries) { state.setStyle(style); state.open(Screen.HOME); shot(state, File(out, "notes-${style.id}$part.png")) }
            state.setStyle(Style.CLASSIC); state.open(Screen.CARDS); state.cardOn = ids[1]; shot(state, File(out, "notes-cards$part.png"))
            state.editing = state.cards.first { it.id == ids[2] }; shot(state, File(out, "notes-editor$part.png")); state.editing = null
        }
        state.updateDb { db }
        println("NOTES OK")
    }

    private fun skins(state: AppState, out: File) {
        val gif = File(out, "skin.gif").apply { writeBytes(java.util.Base64.getDecoder().decode(GIF)) }
        val own = Pictures.add(gif); gif.delete()
        val film = Pictures.film(own) ?: error("GIF is not animated")
        fun dot(i: Int) = org.jetbrains.skia.Bitmap.makeFromImage(film.frame(i)).getColor(0, 0)
        check((0..2).map(::dot) == listOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt())) { "GIF frames are wrong" }
        val was = state.cards
        listOf(own, "anim:ukraine", "preset:white", "anim:aurora").forEachIndexed { i, s -> was.getOrNull(i)?.let { state.editCard(it.id, it.name, it.color, s) } }
        check(File(own).exists()) { "own skin was cleaned" }
        state.setAiProvider("claude"); state.setAiKey("demo")
        for (style in Style.entries) { state.setStyle(style); state.open(Screen.HOME); shot(state, File(out, "skins-${style.id}.png")) }
        state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD) }; state.setStyle(Style.PREMIUM); shot(state, File(out, "skins-cash-card.png"))
        state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.TILES) }
        state.setStyle(Style.PANES); state.open(Screen.CARDS); shot(state, File(out, "skins-cards.png"))
        state.editing = state.cards.first(); shot(state, File(out, "skins-editor-small.png"), 1100, 700); state.editing = null
        File(own).setLastModified(0)
        was.forEach { state.editCard(it.id, it.name, it.color, it.skin) }
        check(File(own).exists() && own in state.prefs.ownSkins) { "own skin left the shelf" }
        state.forgetSkin(own)
        check(!File(own).exists()) { "a dropped skin was left on disk" }
        state.setAiKey("")
        for ((n, at) in listOf("a" to 0.6f, "b" to 2.4f)) ImageComposeScene(1290, 1040, Density(1f)) {
            Skins.flows.forEachIndexed { i, f ->
                androidx.compose.foundation.Canvas(Modifier.offset((10 + i % 5 * 256).dp, (10 + i / 5 * 206).dp).size(246.dp, 156.dp).clip(RoundedCornerShape(18.dp))) { flowArt(f, at) }
                T(f.title, Modifier.offset((24 + i % 5 * 256).dp, (20 + i / 5 * 206).dp), color = f.ink, weight = FontWeight.Bold)
            }
        }.use { File(out, "live-skins-$n.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        println("SKINS OK")
    }

    /** What the AI is going to save, in every state and design. */
    private fun settings(state: AppState, out: File) {
        state.open(Screen.SETTINGS)
        for (style in listOf(Style.PREMIUM, Style.CLASSIC)) { state.setStyle(style); for (part in Part.entries) { state.part = part; shot(state, File(out, "set-${style.id}-${part.name.lowercase()}.png")) } }
        for (style in listOf(Style.GLASS, Style.BENTO, Style.PANES)) { state.setStyle(style); shot(state, File(out, "set-${style.id}.png")) }
        state.setStyle(Style.PREMIUM); state.open(Screen.LOANS); state.newLoan()
        shot(state, File(out, "loan-new.png"), 1300, 1000)
        val d0 = java.time.LocalDate.now().minusMonths(5)
        state.loanShot = ua.monosync.core.LoanShot("Фен Philips SenseIQ", true, Currency.UAH, 1_299_900, 92_850, 14, 13, first = d0.minusMonths(7), pays = (0..5).map { ua.monosync.core.LoanShotPay(d0.plusMonths(it.toLong()).plusDays(it % 3L), 92_850, true) })
        state.updatePrefs { it.copy(aiProvider = "claude", aiKeys = mapOf("claude" to "k")) }
        shot(state, File(out, "loan-shot.png"), 1300, 1300); state.closeLoan()
        state.editingLoan = ua.monosync.core.Loan("l9", "Фен Philips SenseIQ", 980, 1_299_900, 92_850, 14, d0.minusMonths(7).toEpochDay(), before = 12); shot(state, File(out, "loan-old.png"), 1300, 1100)
        state.closeLoan(); state.updatePrefs { it.copy(aiKeys = emptyMap()) }; state.open(Screen.SETTINGS)
        state.part = Part.LINKS; shot(state, File(out, "set-small.png"), 1000, 700)
        val token = state.prefs.token; state.updatePrefs { it.copy(token = "x") }; shot(state, File(out, "set-mono.png")); state.updatePrefs { it.copy(token = token) }
        state.setMode(Mode.DARK); shot(state, File(out, "set-dark.png")); state.setMode(Mode.STYLE)
        state.setStyle(Style.CLASSIC)
    }

    /** The page counts in the currency of the chosen card; icons follow the names. */
    private fun homeCurrency(state: AppState, out: File) {
        val card = state.homeCards.first { it.currency != 980 }
        for (style in Style.entries) { state.setStyle(style); state.open(Screen.HOME); state.accountFilter = card.id; shot(state, File(out, "home-cur-${style.id}.png")) }
        state.setStyle(Style.PREMIUM)
        for (look in listOf(ua.monosync.common.Cash.CARD, ua.monosync.common.Cash.TILES)) { state.updatePrefs { it.copy(cash = look) }; state.accountFilter = card.id; shot(state, File(out, "home-cur-$look.png")) }
        state.accountFilter = null
        val order = state.cards.map { it.id }
        state.reorder(listOf(card.id) + (order - card.id))
        check(state.mainCur.iso == card.currency && state.homeCur == state.mainCur && state.statsCurrency == state.mainCur) { "main currency" }
        for (style in listOf(Style.CLASSIC, Style.PANES, Style.PREMIUM)) { state.setStyle(style); state.open(Screen.HOME); shot(state, File(out, "main-cur-${style.id}.png")) }
        for (s in listOf(Screen.OPS, Screen.ANALYTICS, Screen.SUBS)) { state.open(s); shot(state, File(out, "main-cur-${s.name.lowercase()}.png")) }
        for ((i, q) in listOf("листопад", "15.12.2026 і 20.12.2026").withIndex()) { state.drill(OpsFilter(query = q)); check(state.shown().isNotEmpty()) { q }; shot(state, File(out, "find-day$i.png")) }
        state.statsCurrency = Currency.UAH; state.homeCur = Currency.UAH
        check(state.statsCurrency == Currency.UAH && state.homeCur == Currency.UAH) { "switch" }
        state.reorder(order)
        state.editingIcon = "Продукти"; shot(state, File(out, "icons.png")); state.editingIcon = null
        state.setStyle(Style.CLASSIC)
    }

    private fun periods(state: AppState, out: File) {
        state.setStyle(Style.PREMIUM); state.open(Screen.OPS)
        val today = java.time.LocalDate.now()
        val name = state.db.txs.first { it.isIn }.description
        state.updateDb { d -> d.copy(txs = d.txs.mapIndexed { i, t -> if (i % 9 == 2 && t.isOut) t.copy(description = "Discord") else t }) }
        state.pickDays = true; shot(state, File(out, "days.png"))
        state.ops = OpsFilter(from = today.withDayOfMonth(12), to = today.withDayOfMonth(15)); shot(state, File(out, "days-range.png"))
        state.ops = OpsFilter.month(java.time.YearMonth.from(today).minusMonths(1), "all"); shot(state, File(out, "days-month.png"))
        state.ops = OpsFilter(from = today.withDayOfYear(1), to = today.withMonth(12).withDayOfMonth(31)); shot(state, File(out, "days-year.png"))
        state.pickDays = false; shot(state, File(out, "days-ops.png"))
        val pay = ua.monosync.core.PayPart(2_000_000, 2_500_000, setOf(today.minusDays(1).dayOfMonth))
        state.ops = OpsFilter()
        val gift = state.db.txs.first { it.isIn }.copy(id = "gift", time = System.currentTimeMillis() - 90_000_000, description = "Олена Коваль", amount = 1_500_000)
        state.saveTx(gift); state.setSalary(ua.monosync.core.Salary(980, pay))
        val (m, alike) = state.missedPay() ?: error("no question about the salary")
        shot(state, File(out, "pay-ask.png")); check(alike.isNotEmpty())
        state.payAdd(m, ua.monosync.common.PayPlace(ua.monosync.core.CashBox.id(ua.monosync.core.Currency.UAH), "Готівка", ua.monosync.core.Currency.UAH), 2_200_000)
        check(state.missedPay() == null && state.db.txs.first { it.description == "Зарплата" }.id in state.pays) { "the salary in cash is lost" }
        state.setSalary(null); state.updateDb { d -> d.copy(txs = d.txs - gift) }
        state.ops = OpsFilter(); state.facing = "Discord"; shot(state, File(out, "face.png")); state.facing = null
        state.setFace(name, "#0B8043|letter"); state.open(Screen.HOME); shot(state, File(out, "face-home.png")); state.setFace(name, null)
        state.setStyle(Style.CLASSIC); state.open(Screen.OPS); shot(state, File(out, "face-classic.png"))
    }

    /** Every service logo: the bare shapes and the circles as they are shown. */
    private fun logos(out: File) {
        val known = ua.monosync.common.brands.filter { it.path != null }
        val white = androidx.compose.ui.graphics.Color.White
        ImageComposeScene(960, 960, Density(1f)) {
            androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.size(960.dp)) {
                known.forEachIndexed { i, b ->
                    val p = androidx.compose.ui.graphics.vector.PathParser().parsePathString(ua.monosync.common.plainArcs(b.path!!)).toPath()
                    drawContext.canvas.save()
                    drawContext.transform.translate(i % 10 * 96f, i / 10 * 96f)
                    drawContext.transform.scale(4f, 4f, Offset.Zero)
                    drawPath(p, white)
                    drawContext.canvas.restore()
                }
            }
        }.use { File(out, "logos.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        ImageComposeScene(1200, 1000, Density(1f)) {
            ua.monosync.common.brands.forEachIndexed { i, b ->
                ua.monosync.common.SubCircle(b.title, null, 84.dp, androidx.compose.ui.Modifier.offset((i % 12 * 98 + 8).dp, (i / 12 * 98 + 8).dp))
            }
        }.use { File(out, "logo-circles.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    }

    /** The week, the year, export and the copy, with a credit and a double charge in the data. */
    private fun menu(state: AppState, out: File) {
        for (st in listOf(Style.PREMIUM, Style.CLASSIC)) for ((dark, slim, page) in listOf(Triple(true, false, Screen.HOME), Triple(false, false, Screen.JARS), Triple(true, true, Screen.OPS))) {
            state.updatePrefs { it.copy(style = st.id, mode = (if (dark) Mode.DARK else Mode.LIGHT).id) }
            state.toggleSide(!slim); state.open(page); shot(state, File(out, "menu-$st-$page.png"))
        }
        state.toggleSide(true)
    }

    private fun yearChat(state: AppState, out: File) {
        val y = java.time.LocalDate.now().year
        fun say(year: Int) = "Ось твій рік у грошах:\n\n```app\n{\"buttons\":[{\"do\":\"open\",\"page\":\"year\",\"year\":$year},{\"do\":\"ask\",\"label\":\"Які були мої витрати за рік?\"}]}\n```"
        state.setAiKey("test")
        state.desk.lines = listOf(ChatLine(true, "покажи мені мій врепт за $y рік"), ChatLine(false, say(y)), ChatLine(true, "а за 2019?"), ChatLine(false, say(2019)))
        for ((st, dark) in listOf(Style.PREMIUM to true, Style.CLASSIC to false)) {
            state.updatePrefs { it.copy(style = st.id, mode = (if (dark) Mode.DARK else Mode.LIGHT).id) }
            state.open(Screen.AI); shot(state, File(out, "year-$st.png")); shot(state, File(out, "year-$st-small.png"), 980, 900)
        }
    }

    private fun slip(state: AppState, out: File) {
        val now = System.currentTimeMillis(); val card = state.cards.first(); val uah = ua.monosync.core.Currency.UAH
        val box = state.setCash(uah, 500_000)
        state.saveTx(Tx("own:mg", card.id, now + 5_000, "Поповнення за реквізитами", amount = 200_000, currency = card.currency))
        val t = state.db.txs.first { it.id == "own:mg" }
        for ((st, dark) in listOf(Style.PREMIUM to false, Style.PREMIUM to true, Style.CLASSIC to false)) {
            state.updatePrefs { it.copy(style = st.id, mode = (if (dark) Mode.DARK else Mode.LIGHT).id) }
            state.cashAsked = t; shot(state, File(out, "slip-ask-$st-$dark.png")); state.cashAsked = null
            val op = ua.monosync.core.SlipOp(200_000, uah, time = now, card = "4417", own = true, cards = mapOf("0921" to state.cards[1].id))
            val s = ua.monosync.core.CashSlip(195_000, 3_500, 198_500, uah, java.time.LocalDate.now().minusDays(2), java.time.LocalTime.of(9, 5), "0921")
            state.slipFound = SlipFound(t.id, s, op, s.check(op)); shot(state, File(out, "slip-fix-$st-$dark.png")); state.slipFound = null
        }
        val op = ua.monosync.core.SlipOp(200_000, uah, time = now, card = "4417")
        val s = ua.monosync.core.CashSlip(350_000, null, null, uah, java.time.LocalDate.now().minusDays(20), null, "1111")
        state.slipFound = SlipFound(t.id, s, op, s.check(op)); shot(state, File(out, "slip-notes.png")); state.slipFound = null
        state.fromCash(t, state.account(box)!!, 200_000, 0)
        state.setStyle(Style.PREMIUM); state.open(Screen.OPS); state.openTx(state.db.txs.first { it.id == "own:mg" }); shot(state, File(out, "slip-op.png"))
    }

    private fun search(state: AppState, out: File) {
        val day = java.time.LocalDate.now().toEpochDay()
        state.saveLoan(ua.monosync.core.Loan("l1", "iPhone 16", 980, 4200000, 350000, 12, day - 40))
        state.setStyle(Style.PREMIUM); state.open(Screen.HOME); shot(state, File(out, "search-home.png"))
        for ((n, q) in listOf("", "кред", "сільпо", "колір", "netfilx").withIndex()) {
            state.search(q); slow(File(out, "search-$n.png"), 1440, 900) { App(state) }; state.searching = false
        }
        val food = state.categories.first { it == "Продукти" }
        val ops = ua.monosync.core.ai.SeekOps("", "expense", food, null, java.time.LocalDate.now().minusDays(60), java.time.LocalDate.now())
        for ((name, wait) in listOf("ai" to false, "ai-busy" to true)) slow(File(out, "search-$name.png"), 412, 860) {
            androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(Style.PREMIUM, wait)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(LocalPal.current.bg)) {
                    val door = ua.monosync.common.SearchDoor<Tx>(ua.monosync.core.SearchMap.phone, { f -> if (f.category == null) emptyList() else state.opsOf(f) }, { t -> state.cur(t) to -t.amount },
                        { if (wait) kotlinx.coroutines.awaitCancellation(); ua.monosync.core.ai.Seek(ua.monosync.core.SearchMap.phone.filter { it.go == "analytics" }, ops) }, {}, {}, {}, {})
                    ua.monosync.common.SearchBoard("скільки я проїв за осінь", {}, door, boardLook(), {}, side = androidx.compose.ui.unit.Dp(16f)) { t, open -> TxRow(state, t, onClick = open) }
                }
            }
        }
    }

    /** For pages that count something in the background. */
    private fun slow(f: File, w: Int, h: Int, body: @androidx.compose.runtime.Composable () -> Unit) = ImageComposeScene(w, h, Density(1f)) { body() }.use { scene ->
        for (i in 0..24) { scene.render(i * 100_000_000L); Thread.sleep(25) }
        for (i in 25..40) { scene.render(i * 100_000_000L); Thread.sleep(80) }
        f.writeBytes(scene.render(4_200_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun rates(state: AppState, out: File) {
        val now = System.currentTimeMillis(); val day = java.time.LocalDate.now().toEpochDay()
        fun pair(a: String, x: Double, y: Double = x) = ua.monosync.core.RatePair(a, "UAH", x, y)
        val tables = listOf(
            ua.monosync.core.RateTable(ua.monosync.core.RateFrom.MONO, now, listOf(pair("USD", 41.2, 41.75), pair("EUR", 48.1, 48.95), pair("PLN", 11.42), pair("GBP", 55.6), pair("CZK", 1.98))),
            ua.monosync.core.RateTable(ua.monosync.core.RateFrom.NBU, now, listOf(pair("USD", 41.44), pair("EUR", 48.52), pair("PLN", 11.38), pair("GBP", 55.31), pair("CHF", 51.9), pair("XDR", 58.1)), day),
            ua.monosync.core.RateTable(ua.monosync.core.RateFrom.WORLD, now, listOf("UAH" to 41.4, "EUR" to 0.853, "PLN" to 3.64, "JPY" to 156.2, "GEL" to 2.7, "BRL" to 5.4).map { (c, v) -> ua.monosync.core.RatePair("USD", c, v) }, day),
        )
        for ((st, cash, dark) in listOf(Triple(Style.PREMIUM, ua.monosync.common.Cash.TILES, false), Triple(Style.PREMIUM, ua.monosync.common.Cash.CARD, true), Triple(Style.CLASSIC, ua.monosync.common.Cash.TILES, false), Triple(Style.BENTO, ua.monosync.common.Cash.TILES, true), Triple(Style.GLASS, ua.monosync.common.Cash.TILES, false))) {
            state.updatePrefs { it.copy(style = st.id, cash = cash, mode = (if (dark) Mode.DARK else Mode.LIGHT).id) }
            state.rateBook = ua.monosync.core.RateBook(); if (st == Style.CLASSIC) shot(state, File(out, "rates-none.png"))
            state.rateBook = ua.monosync.core.RateBook(tables)
            state.open(Screen.HOME); shot(state, File(out, "rates-home-$st-$cash.png"))
            state.ratesOpen = true; shot(state, File(out, "rates-$st-$cash.png")); state.ratesOpen = false
        }
        state.rateBook = ua.monosync.core.RateBook(tables, "UAH", "JPY", ua.monosync.core.RateFrom.WORLD)
        state.ratesOpen = true; shot(state, File(out, "rates-world.png")); state.ratesOpen = false
        state.rateBook = ua.monosync.core.RateBook()
        state.ratesOpen = true; shot(state, File(out, "rates-empty.png")); state.ratesOpen = false
    }

    private fun insights(state: AppState, out: File) {
        val was = state.db
        val today = java.time.LocalDate.now()
        val t = was.txs.first { it.isOut && it.description == "Rozetka" }
        fun at(d: java.time.LocalDate, h: Int) = d.atTime(h, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val loan = ua.monosync.core.Loan("l1", "iPhone частинами", 980, 3600000, 300000, 12, today.minusMonths(4).plusDays(3).toEpochDay(), before = 4)
        val year = (0..300 step 3).map { i -> t.copy(id = "y$i", time = at(today.minusDays(65L + i), 8 + i % 13), description = listOf("Сільпо", "Aroma Kava", "WOG", "Нова пошта")[i / 3 % 4], amount = -(9000L + i * 97 % 60000), mcc = listOf(5411, 5814, 5541, 4215)[i / 3 % 4]) }
        state.updateDb { it.copy(loans = mapOf(loan.id to loan), txs = (it.txs + year + listOf(t.copy(id = "d1", time = at(today.minusDays(1), 12)), t.copy(id = "d2", time = at(today.minusDays(1), 12) + 90_000))).sortedByDescending { x -> x.time }) }
        for (style in Style.entries) { state.setStyle(style); state.open(Screen.HOME); shot(state, File(out, "ins-home-${style.id}.png"), 1440, 1400) }
        state.setStyle(Style.PREMIUM); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD) }; shot(state, File(out, "ins-home-card.png"), 1440, 1400)
        state.week = ua.monosync.core.Week.start(today); shot(state, File(out, "week-card.png")); state.setStyle(Style.CLASSIC)
        state.setAiKey("test"); shot(state, File(out, "week.png"), 1440, 1200); state.week = null
        state.exporting = true; shot(state, File(out, "export.png")); state.exporting = false
        state.open(Screen.SETTINGS); state.part = Part.APP; shot(state, File(out, "backup.png"), 1440, 1100)
        state.open(Screen.OPS); state.ops = OpsFilter(query = "сільпо >300"); shot(state, File(out, "found.png")); state.ops = OpsFilter()
        state.open(Screen.ANALYTICS); shot(state, File(out, "ins-analytics.png"))
        state.analyticsTab = 3; shot(state, File(out, "ins-compare.png")); state.analyticsTab = 0
        state.open(Screen.HOME); state.editingIcon = "Продукти"; shot(state, File(out, "ins-icons.png")); state.editingIcon = null
        for (wide in listOf(390, 328, 288)) androidx.compose.ui.ImageComposeScene(wide * 2, 380, androidx.compose.ui.unit.Density(2f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(Style.CLASSIC, true, null)) { ua.monosync.common.WrappedBanner(today.year, boardLook()) {} }
        }.use { s -> File(out, "banner$wide.png").writeBytes(s.render(2_000_000_000).encodeToData()!!.bytes) }
        state.setSalary(null); state.salaryOpen = true; shot(state, File(out, "salary-new.png"))
        state.incomes().filter { it.currency == Currency.UAH }.maxByOrNull { it.amount }?.let { t ->
            val d = t.day(java.time.ZoneId.systemDefault()).dayOfMonth
            state.setSalary(ua.monosync.core.Salary(t.amount * 9 / 10, t.amount * 11 / 10, Currency.UAH, setOf(d, d % 28 + 1, (d + 13) % 28 + 1)))
            check(state.pays.isNotEmpty()) { "no salary" }
            state.salaryOpen = false; shot(state, File(out, "salary-look.png")); state.salaryOpen = true; shot(state, File(out, "salary-look.png")); state.salaryOpen = false
            state.open(Screen.OPS); state.openTx(state.db.txs.first { it.id in state.pays }); shot(state, File(out, "salary-op.png")); state.open(Screen.HOME); shot(state, File(out, "salary-home.png"))
        }
        val pay = ua.monosync.core.PayPart(2_500_000, 3_000_000, setOf(28, 29, 30))
        state.setSalary(ua.monosync.core.Salary(980, pay, ua.monosync.core.PayPart(1_000_000, 1_200_000, setOf(4, 5)))); state.salaryOpen = true; shot(state, File(out, "salary-advance.png")); state.salaryOpen = false; shot(state, File(out, "salary-advance-home.png"))
        state.setSalary(ua.monosync.core.Salary(980, pay.copy(days = emptySet()), rate = ua.monosync.core.Rate(15_000, true, 6.0, 10.0, paid = ua.monosync.core.PaidBy.SHIFT))); state.salaryOpen = true; shot(state, File(out, "salary-rate.png")); state.salaryOpen = false; shot(state, File(out, "salary-rate-home.png"))
        state.setSalary(null)
        for (dark in listOf(true, false)) androidx.compose.ui.ImageComposeScene(780, 300, androidx.compose.ui.unit.Density(2f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(Style.CLASSIC, dark, null)) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.background(LocalPal.current.bg).fillMaxSize().padding(16.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    ua.monosync.common.YearRow(today.year, boardLook()) {}
                    ua.monosync.common.SeasonRow("Статистика за цей тиждень", androidx.compose.material.icons.Icons.Rounded.BarChart, boardLook()) {}
                }
            }
        }.use { s -> s.render(0); File(out, "year-row-$dark.png").writeBytes(s.render(2_000_000_000).encodeToData()!!.bytes) }
        for (i in 1..12) { state.wrappedAt = i - 1; state.wrapped = today.year; if (i == 1) state.wrappedAt = -1; shot(state, File(out, "wrap-$i.png"), 620, 900) }
        val cards = state.cards.map { it.id }
        state.reorder(cards.sortedBy { state.account(it)?.currency != 978 })
        for (i in listOf(-1, 1, 2, 99)) { state.wrapped = null; shot(state, File(out, "wrap-eur$i.png"), 620, 900); state.wrappedAt = i; state.wrapped = today.year; shot(state, File(out, "wrap-eur$i.png"), 620, 900) }
        state.wrapped = null; state.reorder(cards); state.wrapped = today.year
        state.wrappedAt = 99; shot(state, File(out, "wrap-wide.png")); state.wrapped = null; state.wrappedAt = 0
        File(out, "r.xlsx").writeBytes(state.report(today.minusMonths(2), today).bytes(false))
        val copy = File(out, "c.monosync"); state.writeCopy(copy)
        val n = state.db.txs.size
        state.updateDb { Db() }; state.updatePrefs { it.copy(demo = false) }; state.readCopy(copy)
        println("COPY ${copy.length()} bytes: $n -> ${state.db.txs.size}, loans ${state.db.loans.size}")
        state.setAiKey(""); state.updateDb { was }; state.updatePrefs { it.copy(demo = true) }
        state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.TILES) }; state.setStyle(Style.CLASSIC)
    }

    private fun plans(state: AppState, out: File) {
        val coffee = Step(Step.Verb.ADD, "expense", 10_000, name = "Starbucks", category = "Кафе", rows = listOf(Step.Row("Назва", "Starbucks", own = true), Step.Row("Рахунок", "Чорна", own = true), Step.Row("Категорія", "Кафе"), Step.Row("Дата", "1767000000000", time = true)))
        val limit = Step(Step.Verb.BUDGET, amount = 300_000, category = "Кафе", rows = listOf(Step.Row("Категорія", "Кафе")))
        fun talk(p: Plan) = listOf(ChatLine(true, "додай платіж на 100 грн, купив каву у Starbucks"), ChatLine(false, "Перевір, чи все правильно", plan = p))
        for (style in Style.entries) {
            state.setStyle(style)
            state.desk.lines = talk(Plan(listOf(coffee))); shot(state, File(out, "${style.id}-plan.png"))
        }
        state.desk.lines = talk(Plan(listOf(coffee, limit), Plan.State.DONE)) + talk(Plan(listOf(coffee), Plan.State.NO)) + talk(Plan(listOf(Step(Step.Verb.DELETE, amount = 10_000, name = "Starbucks"))))
        state.setStyle(Style.CLASSIC); shot(state, File(out, "plan-states.png"))
        val now = System.currentTimeMillis()
        state.setAiKey("test")
        state.desk.chats = listOf("Кава у Starbucks" to 0L, "Де я можу зекономити?" to 1L, "Постав ліміт на кафе" to 1L, "Чек із Сільпо" to 4L, "Скільки пішло на таксі" to 20L).mapIndexed { i, (t, d) -> Chat("shot-$i", t, now - d * 86_400_000L, emptyList()) }
        for (style in Style.entries) { state.setStyle(style); shot(state, File(out, "${style.id}-chats.png")) }
        state.desk.chats = emptyList(); state.setAiKey(""); state.setStyle(Style.CLASSIC)
        state.desk.lines = emptyList()
    }

    /** The wheel over the cards scrolls them, the arrow and a click choose. */
    /** The page is ready for typing at once and Enter sends; a button fills in the form. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun chatCheck(state: AppState) {
        state.setAiKey("test"); state.desk.draft = "перевірка"
        state.desk.lines = emptyList(); state.open(Screen.AI)
        ImageComposeScene(1360, 860, Density(1f)) { App(state) }.use { scene ->
            repeat(20) { scene.render(it * 50_000_000L) }
            scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Enter, androidx.compose.ui.input.key.KeyEventType.KeyDown))
        }
        check(state.desk.lines.firstOrNull()?.text == "перевірка" && state.desk.draft.isEmpty()) { "enter did not send" }
        state.desk.fresh(); state.setAiKey("")
        ua.monosync.core.ai.Answer.parse(NOTE).filterIsInstance<ua.monosync.core.ai.Part.Buttons>().single().items.forEach(state::act)
        val d = state.draft
        check(d != null && d.accountId == "demo-black" && d.amount == -8500L && d.description == "Кава") { "form got $d" }
        check(state.budgets(ua.monosync.core.Currency.UAH).values.contains(200_000L)) { "no limit" }
        state.draft = null; state.message = null
        println("CHAT OK")
    }

    /** The pointer rests on small buttons, each one has to say what it does. */
    private fun hints(state: AppState, out: File) {
        for ((style, dark) in listOf(Style.PREMIUM to false, Style.GLASS to true)) {
            state.setStyle(style); state.open(Screen.ANALYTICS); state.toggleSide(false)
            ImageComposeScene(1360, 860, Density(1f)) { App(state) }.use { scene ->
                var t = 0L
                fun frames(n: Int) = repeat(n) { t += 50_000_000L; scene.render(t); Thread.sleep(8) }
                fun save(n: String) = File(out, "hint-$style-$n.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
                frames(30)
                System.getProperty("shots.at").orEmpty().split(";").filter { it.isNotEmpty() }.forEachIndexed { i, xy ->
                    val at = xy.split(",").map { it.toFloat() }.let { Offset(it[0], it[1]) }
                    scene.sendPointerEvent(PointerEventType.Move, at, timeMillis = t / 1_000_000)
                    frames(4); Thread.sleep(450); frames(12); save("$i")
                }
                scene.sendPointerEvent(PointerEventType.Move, Offset(700f, 850f), timeMillis = t / 1_000_000); frames(6); save("off")
            }
        }
    }

    /** The title of the phone app while something loads: half way, almost done, blinking. */
    private fun guides(state: AppState, out: File) {
        state.open(Screen.BANKS); shot(state, File(out, "banks.png"))
        for ((k, n) in listOf("raif" to "Райффайзен Банк", "pumb" to "ПУМБ")) { state.bankGuide = k to n; shot(state, File(out, "bank-guide-$k.png")) }
        state.bankGuide = null
    }

    /** Pictures for the README. */
    private fun designs(state: AppState, out: File) {
        state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD) }
        for (style in Style.entries) for (mode in listOf(Mode.DARK, Mode.LIGHT)) {
            state.setStyle(style); state.setMode(mode)
            val theme = mode.name.lowercase()
            state.open(Screen.HOME); shot(state, File(out, "look-${style.id}-$theme.png"))
            state.open(Screen.ANALYTICS); shot(state, File(out, "look-${style.id}-$theme-analytics.png"))
        }
    }

    private fun titles(out: File) {
        for ((n, good) in listOf("good" to true, "bad" to false)) for (dark in listOf(true, false)) ImageComposeScene(300, 60, Density(1f)) {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(if (dark) Color(0xFF0E1211) else Color.White).padding(8.dp)) {
                ua.monosync.common.LoadTitle(androidx.compose.ui.text.TextStyle(fontSize = 34.sp, fontFamily = MonoRounded, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, color = if (dark) Color.White else Color.Black), Color(if (dark) 0xFF00D64F else 0xFF1F6FFF))
            }
        }.use { scene ->
            var t = 0L
            fun frames(k: Int) = repeat(k) { t += 40_000_000L; scene.render(t); Thread.sleep(28) }
            fun save(s: String) = File(out, "title-$n-$dark-$s.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            frames(5); save("0")
            val run = ua.monosync.common.Loads.start(pc = good, exact = true)
            run.part(0.5f); frames(50); save("1"); frames(12); save("2")
            run.end(good); frames(if (good) 13 else 2)
            for (i in 3..8) { frames(4); save("$i") }
            frames(40); save("9")
        }
    }

    private fun railCheck(state: AppState, out: File) {
        listOf(ua.monosync.core.Currency.UAH, ua.monosync.core.Currency.USD, ua.monosync.core.Currency.PLN).forEach { state.setCash(it, 12_300) }
        ImageComposeScene(1100, 700, Density(1f)) { App(state) }.use { scene ->
            var t = 0L
            fun frames(n: Int) = repeat(n) { t += 50_000_000L; scene.render(t) }
            fun save(n: String) = File(out, n).writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            frames(30); save("rail-start.png")
            val at = Offset(600f, RAIL_Y)
            scene.sendPointerEvent(PointerEventType.Move, at, timeMillis = t / 1_000_000)
            repeat(5) { scene.sendPointerEvent(PointerEventType.Scroll, at, scrollDelta = Offset(0f, 1f), timeMillis = t / 1_000_000); frames(12) }
            save("rail-end.png")
            val end = Offset(740f, RAIL_Y)
            scene.sendPointerEvent(PointerEventType.Press, end, timeMillis = t / 1_000_000, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); frames(1)
            scene.sendPointerEvent(PointerEventType.Release, end, timeMillis = t / 1_000_000, button = PointerButton.Primary); frames(20)
            save("rail-pick.png")
        }
        check(state.accountFilter == "cash:USD") { "rail picked ${state.accountFilter}" }
        println("RAIL OK")
        state.accountFilter = null
        state.cards.filter { it.isCash }.forEach { state.removeCash(it.id) }
    }

    /** The page with and without a receipt in every design; a click on a day, a card and a category filters the list. */
    private fun sortCheck(state: AppState, out: File, t: Tx) {
        val was = state.db
        val list = state.prefs.categories
        state.addCategory("Вейпи")
        val shop = Tx("own:vape", t.accountId, t.time + 1, "VapeCity", 5993, -42_000, t.currency)
        state.updateDb { it.copy(txs = listOf(shop) + it.txs, sorting = it.sorting + ("c|вейпи" to "vape*,картридж*")) }
        state.open(Screen.OPS); state.openTx(t); shot(state, File(out, "sort-ask.png"))
        state.openTx(state.db.txs.first { it.id == shop.id }); shot(state, File(out, "sort-details.png"))
        state.accept(state.db.txs.first { it.id == shop.id }, "Вейпи"); shot(state, File(out, "sort-two.png"))
        check("Вейпи" in state.db.txs.first { it.id == shop.id }.let { it.tags + it.category })
        val photo = org.jetbrains.skia.Surface.makeRasterN32Premul(600, 1400).apply { canvas.clear(-0x111112) }.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 80)!!.bytes
        state.setPhoto(t.id, Pictures.box.keep(photo)); state.openTx(state.db.txs.first { it.id == t.id }); shot(state, File(out, "receipt-kept.png"))
        state.db.txs.first { it.id == t.id }.let { x -> state.bill(x)?.let { File(out, "receipt-file.png").writeBytes(state.receiptPng(x, it, palFor(state.style))) } }
        state.photoOpen = state.db.txs.first { it.id == t.id }.photo; shot(state, File(out, "receipt-photo.png")); state.photoOpen = null
        val second = org.jetbrains.skia.Surface.makeRasterN32Premul(600, 1000).apply { canvas.clear(-0x221100) }.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 80)!!.bytes
        state.setPhoto(t.id, ua.monosync.core.sync.Photos.join(listOf(photo, second, photo + 0).mapNotNull(Pictures.box::keep)))
        state.photoOpen = state.db.txs.first { it.id == t.id }.photo; shot(state, File(out, "receipt-photos.png")); state.photoOpen = null
        state.openTx(state.db.txs.first { it.id == t.id }); shot(state, File(out, "receipt-kept-several.png"))
        state.setPhoto(t.id, null)
        state.updateDb { was }; state.updatePrefs { it.copy(categories = list) }
    }

    private fun opsCheck(state: AppState, out: File, bill: Tx) {
        val cash = state.prefs.cash
        state.setStyle(Style.PREMIUM); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD) }
        val plain = state.db.txs.first { it.isOut && it.id != bill.id }
        shot(state, File(out, "ops-receipt.png"), 1890, 1018); shot(state, File(out, "ops-receipt-small.png"), 1100, 700)
        state.selectedTx = plain.id
        shot(state, File(out, "ops-open.png"), 1890, 1018); shot(state, File(out, "ops-open-small.png"), 1100, 700)
        state.selectedTx = bill.id
        for (s in listOf(Style.CLASSIC, Style.BENTO, Style.GLASS, Style.PANES)) { state.setStyle(s); shot(state, File(out, "ops-${s.id}.png")) }
        state.setStyle(Style.PREMIUM); state.open(Screen.OPS)
        ImageComposeScene(1890, 1018, Density(1f)) { App(state) }.use { scene ->
            var t = 0L
            fun frames(n: Int) = repeat(n) { t += 50_000_000L; scene.render(t) }
            fun click(x: Float, y: Float) {
                scene.sendPointerEvent(PointerEventType.Move, Offset(x, y), timeMillis = t / 1_000_000); frames(1)
                scene.sendPointerEvent(PointerEventType.Press, Offset(x, y), timeMillis = t / 1_000_000, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); frames(1)
                scene.sendPointerEvent(PointerEventType.Release, Offset(x, y), timeMillis = t / 1_000_000, button = PointerButton.Primary); frames(20)
            }
            frames(30)
            click(1650f, 135f)
            check(state.accountFilter == state.cards.first().id) { "card not picked: ${state.accountFilter}" }
            click(1650f, 135f)
            check(state.accountFilter == null) { "card not released" }
            click(500f, 440f); if (state.selectedTx == null) click(500f, 440f + 60f)
            check(state.selectedTx != null) { "operation not opened" }
            File(out, "ops-click.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        state.updatePrefs { it.copy(cash = cash) }; state.accountFilter = null; state.setStyle(Style.CLASSIC); state.openTx(bill)
        println("OPS OK")
    }

    /** Setting limits in two currencies: the empty page, the slider, the switch. */
    private fun budgetCheck(state: AppState, out: File) {
        val keep = state.prefs
        state.setStyle(Style.PREMIUM); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD, budgets = emptyMap(), moreBudgets = emptyMap(), linkKey = "x", phoneName = "Pixel 8", phoneSeen = System.currentTimeMillis()) }
        state.open(Screen.ANALYTICS); state.analyticsTab = 1
        shot(state, File(out, "budget-empty.png"), 1890, 1018)
        suggestBudgets(state, Currency.UAH); suggestBudgets(state, Currency.EUR); state.message = null
        shot(state, File(out, "budget-tab.png"), 1890, 1018)
        state.budgetSetup = Currency.UAH
        shot(state, File(out, "budget-uah.png"), 1890, 1018); shot(state, File(out, "budget-small.png"), 1100, 700)
        val first = state.budgets(Currency.UAH).maxBy { it.value }
        ImageComposeScene(1890, 1018, Density(1f)) { App(state) }.use { scene ->
            var t = 0L
            fun frames(n: Int) = repeat(n) { t += 50_000_000L; scene.render(t) }
            fun mouse(type: PointerEventType, x: Float, y: Float) { scene.sendPointerEvent(type, Offset(x, y), timeMillis = t / 1_000_000, buttons = PointerButtons(isPrimaryPressed = type != PointerEventType.Release), button = PointerButton.Primary.takeIf { type != PointerEventType.Move }); frames(1) }
            frames(30)
            mouse(PointerEventType.Press, 700f, 196f); mouse(PointerEventType.Move, 640f, 196f); mouse(PointerEventType.Move, 600f, 196f); mouse(PointerEventType.Release, 600f, 196f); frames(20)
            File(out, "budget-drag.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        val now = state.budgets(Currency.UAH)[first.key] ?: 0
        check(now in 1 until first.value) { "slider did not move: ${first.value} -> $now" }
        state.budgetSetup = Currency.EUR
        shot(state, File(out, "budget-eur.png"), 1890, 1018)
        for (s in listOf(Style.CLASSIC, Style.BENTO, Style.GLASS)) { state.setStyle(s); shot(state, File(out, "budget-${s.id}.png")) }
        state.budgetSetup = null; state.analyticsTab = 0; state.updatePrefs { keep }
        println("BUDGET OK")
    }

    /** Cards, jars and subscriptions in every design, and a move between own cards opened in the list. */
    private fun pagesCheck(state: AppState, out: File) {
        val keep = state.prefs
        val move = state.db.txs.first { it.transferId == "demo-eur" }
        check(state.otherSide(move) == 2050L) { "other side is ${state.otherSide(move)}" }
        fun all(n: String, w: Int = 1440, h: Int = 900) {
            state.open(Screen.CARDS); shot(state, File(out, "p-cards-$n.png"), w, h)
            state.open(Screen.JARS); shot(state, File(out, "p-jars-$n.png"), w, h)
            state.updatePrefs { it.copy(jarGlass = true) }; shot(state, File(out, "p-glass-$n.png"), w, h); state.updatePrefs { it.copy(jarGlass = false) }
            state.open(Screen.SUBS); shot(state, File(out, "p-subs-$n.png"), w, h)
            state.openTx(move); shot(state, File(out, "p-move-$n.png"), w, h)
        }
        for (s in Style.entries) { state.setStyle(s); all(s.id) }
        state.setStyle(Style.PREMIUM); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD) }
        all("wide", 1890, 1018); all("small", 1000, 680)
        state.openTx(state.db.txs.first { it.transferId == "demo-jar2" }); shot(state, File(out, "p-move-jar.png"), 1890, 1018)
        state.open(Screen.SUBS); state.addSub = true; shot(state, File(out, "p-subs-add.png")); state.addSub = false
        state.updatePrefs { keep }; state.open(Screen.OPS); state.open(Screen.HOME)
        println("PAGES OK")
    }

    /** Accent colours in every design and the right-click menu. */
    private fun looksCheck(state: AppState, out: File) {
        val keep = state.prefs
        for ((s, c) in listOf(Style.CLASSIC to "#7C4DFF", Style.BENTO to "#FF7A00", Style.PREMIUM to "#1F6FFF", Style.GLASS to "#E5383B", Style.PANES to "#0A9396")) for (m in listOf(Mode.LIGHT, Mode.DARK)) {
            state.setStyle(s); state.setMode(m); state.updatePrefs { it.copy(accent = c, snow = false, cash = ua.monosync.common.Cash.CARD) }
            state.open(if (s == Style.PANES) Screen.OPS else Screen.HOME); shot(state, File(out, "accent-${s.id}-${m.id}.png"))
        }
        state.setStyle(Style.PREMIUM); state.setMode(Mode.DARK); state.open(Screen.SETTINGS); shot(state, File(out, "accent-pick.png"))
        state.updatePrefs { it.copy(accent = "style") }
        state.open(Screen.SUBS)
        ImageComposeScene(1890, 1018, Density(1f)) { App(state) }.use { scene ->
            var t = 0L
            fun frames(n: Int): org.jetbrains.skia.Image { repeat(n) { t += 50_000_000L; scene.render(t) }; return scene.render(t) }
            val before = frames(30).encodeToData(EncodedImageFormat.PNG)!!.bytes
            val at = Offset(1600f, 440f); val right = androidx.compose.ui.input.pointer.PointerButton.Secondary
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(PointerEventType.Press, at, button = right, buttons = androidx.compose.ui.input.pointer.PointerButtons(isSecondaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, button = right)
            val after = frames(20).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(out, "menu.png").writeBytes(after)
            check(!before.contentEquals(after)) { "no menu on right click" }
        }
        state.updatePrefs { keep }
        println("LOOKS OK")
    }

    /** Two clicks on the balance hide the sums and two more bring them back. */
    private fun intro(state: AppState, out: File) {
        val pics = listOf(0xFFAA3355.toInt(), 0xFF3355AA.toInt()).mapIndexed { i, c ->
            val s = org.jetbrains.skia.Surface.makeRasterN32Premul(400, 250); s.canvas.clear(c)
            File(out, "p$i.png").also { it.writeBytes(s.makeImageSnapshot().encodeToData()!!.bytes) }
        }
        val card = state.db.accounts.first()
        val (one, two) = pics.map { state.shelve(Pictures.add(it))!! }
        check(state.shelve(Pictures.add(pics[0])) == one) { "a double" }
        state.editCard(card.id, card.name, card.color, one); state.editCard(card.id, card.name, card.color, null)
        check(state.prefs.ownSkins == listOf(two, one) && File(one).isFile) { "the picture is gone ${state.prefs.ownSkins}" }
        state.editCard(card.id, card.name, card.color, two); state.editing = state.db.accounts.first { it.id == card.id }
        shot(state, File(out, "shelf.png")); state.editing = null
        state.open(Screen.CARDS); state.cardOn = card.id; shot(state, File(out, "shelf-page.png")); state.cardOn = null
        state.leaveDemo(); state.intro = true
        state.introCode = ua.monosync.core.sync.Pairing(listOf("192.168.0.10"), 47123, ua.monosync.core.sync.Pairing.newKey(), "PC"); state.updatePrefs { it.copy(linkKey = "demo") }
        for (i in 0..3) { state.introPage = i; shot(state, File(out, "intro-$i.png")) }
        state.introPage = 1; shot(state, File(out, "intro-small.png"), 1100, 700)
        for (st in Style.entries) { state.setStyle(st); shot(state, File(out, "intro-${st.id}.png")) }
        state.updatePrefs { it.copy(phoneSeen = 1, phoneName = "Pixel") }; shot(state, File(out, "intro-linked.png"))
        state.updatePrefs { it.copy(phoneSeen = 0) }; state.endIntro()
        check(state.prefs.linkKey == null && state.prefs.met && !AppState().intro) { "the welcome stays" }
        println("INTRO OK")
    }

    /** The open operation: one-time, repeating, a loan, income and a transfer. */
    private fun opWindow(state: AppState, out: File) {
        val now = System.currentTimeMillis(); val day = 86_400_000L; val card = state.cards.first { !it.isJar && it.currency == 980 }.id
        fun t(id: String, ago: Long, sum: Long, name: String, mcc: Int) = Tx(id, card, now - ago, name, mcc, sum, balance = 1_248_055)
        state.updateDb { d -> d.copy(txs = (d.txs + (0..5).map { t("r$it", it * 30 * day + 60_000, listOf(-80_300L, -80_300, -75_000, -41_000, -29_000, -29_000)[it], "Render", 5734).copy(opAmount = -2007, opCurrency = 840) } +
            listOf(t("s1", 120_000, -41_230, "Сільпо", 5411), t("n1", 180_000, 45_000, "Іван П.", 4829), t("k1", 240_000, -420_000, "Comfy", 5732), t("g1", 300_000, -9_900, "NETLIFY.COM", 5734), t("b1", 330_000, -9_900, "Railway", 5734))).sortedByDescending { it.time }) }
        state.saveLoan(ua.monosync.core.Loan("loan:1", "Ноутбук", 980, 4_200_000, 420_000, 10, java.time.LocalDate.now().toEpochDay(), true, match = setOf("comfy")))
        state.markSub(state.db.txs.first { it.id == "r0" })
        check(repeats(state.db, state.db.txs.first { it.id == "r0" })?.sub != null && repeats(state.db, state.db.txs.first { it.id == "k1" })?.loan != null && repeats(state.db, state.db.txs.first { it.id == "s1" }) == null) { "what repeats is wrong: " + listOf("r0", "k1", "s1").map { i -> repeats(state.db, state.db.txs.first { it.id == i })?.let { it.sub to it.loan?.loan } } + subRows(state.db).map { it.found.key } }
        fun open(id: String, name: String, w: Int = 1440) { state.openTx(state.db.txs.first { it.id == id }); shot(state, File(out, "op-$name.png"), w) }
        state.setStyle(Style.PREMIUM); state.setMode(Mode.DARK)
        open("s1", "once"); open("r0", "sub"); open("k1", "loan"); open("n1", "income"); state.aboutOp = "sub"; open("r0", "about-sub"); state.aboutOp = "loan"; open("k1", "about-loan"); open("s1", "about-none"); state.aboutOp = ""; open("s1", "once-slim", 1000); open("r0", "sub-slim", 1000)
        state.db.txs.firstOrNull { it.isTransfer }?.let { open(it.id, "transfer") }
        for (st in Style.entries) { state.setStyle(st); state.setMode(Mode.LIGHT); open("s1", "once-${st.id}"); open("r0", "sub-${st.id}") }
        state.setStyle(Style.PREMIUM); state.draft = state.db.txs.first { it.id == "s1" }; state.facing = "Сільпо"; shot(state, File(out, "op-face.png")); state.draft = null; state.facing = null
        val r = state.db.txs.first { it.id == "r0" }; val k = state.db.txs.first { it.id == "k1" }
        state.saySub(r, false); check(repeats(state.db, r)?.sub == null) { "still a subscription" }
        state.saySub(r, true); check(repeats(state.db, r)?.sub != null) { "not a subscription again" }
        state.sayLoan(k, false); check(repeats(state.db, k)?.loan == null) { "still a credit" }
        state.sayLoan(k, true); check(repeats(state.db, k)?.loan != null && state.editingLoan == null) { "the credit did not come back" }
        state.saySub(k, true); check(repeats(state.db, k).let { it?.loan == null && it?.sub != null }) { "a credit did not become a subscription" }
        state.sayLoan(k, true); check(repeats(state.db, k).let { it?.loan != null && it.sub == null }) { "a subscription did not become a credit" }
        println("OP OK")
    }

    private fun marks(state: AppState, out: File) {
        state.setStyle(Style.PREMIUM); state.debtsOpen = false; state.open(Screen.MARKS); shot(state, File(out, "marks-empty.png"))
        val now = System.currentTimeMillis(); val h = 3_600_000L; val card = state.cards.first { !it.isJar && it.currency == 980 }.id
        val was = state.spentIn(java.time.YearMonth.now(), everywhere = true); val got = state.earnedIn(java.time.YearMonth.now())
        fun t(id: String, ago: Int, sum: Long, name: String, mcc: Int) = Tx(id, card, now - ago * 60_000L, name, mcc, sum)
        state.updateDb { d -> d.copy(txs = (d.txs + listOf(t("m1", 50, -90_000, "Пузата хата", 5812), t("m2", 45, -120_000, "ОККО", 5541), t("m3", 40, -240_000, "Rozetka", 5732), t("m4", 20, 60_000, "Rozetka", 5732))).sortedByDescending { it.time }) }
        state.setMarkDays("Карпати", ua.monosync.core.MarkDays(java.time.LocalDate.now().minusDays(2), java.time.LocalDate.now().plusDays(4))); state.addMark("Ремонт")
        state.setExtra("m1") { it.copy(shares = ua.monosync.core.Extra.evenly(-90_000, listOf("Іван", "Оля"))) }
        state.updateDb { d -> d.copy(txs = (d.txs + t("m5", 10, 30_000, "Іван П.", 4829)).sortedByDescending { it.time }) }
        val m1 = state.db.txs.first { it.id == "m1" }
        check(m1.cost == 30_000L && m1.more.shares.map { it.left } == listOf(0L, 30_000L) && "Карпати" in m1.more.marks) { "the bill is wrong: ${m1.extra}" }
        check(state.db.txs.first { it.id == "m3" }.cost == 180_000L) { "the refund is lost" }
        val month = java.time.YearMonth.now()
        if (state.db.txs.filter { it.id.matches(Regex("m\\d")) }.all { java.time.YearMonth.from(state.day(it)) == month }) {
            check(state.spentIn(month, everywhere = true) - was == 330_000L && state.earnedIn(month) == got) { "the month is wrong" }
            check(statsOf(state, month, Currency.UAH).let { s -> s.cats.sumOf { it.spent } == s.spent && s.days.sum() == s.spent }) { "the analytics do not add up" }
        }
        for (st in Style.entries) { state.setStyle(st); state.open(Screen.MARKS); shot(state, File(out, "marks-${st.id}.png")) }
        state.setStyle(Style.PREMIUM); state.markOpen = "Карпати"; shot(state, File(out, "marks-one.png")); state.setMode(Mode.DARK); shot(state, File(out, "marks-dark.png")); state.setMode(Mode.LIGHT)
        state.markDays = "Карпати"; shot(state, File(out, "marks-days.png")); state.markDays = null
        state.owe(null, ua.monosync.core.Owed("Максим", 200_000, 980, now - 40 * 24 * h, "Позичив на ремонт"))
        state.updateDb { d -> d.copy(txs = (d.txs + t("m6", 5, 50_000, "Максим Т.", 4829)).sortedByDescending { it.time }) }
        val id = state.db.debts.keys.single()
        check(ua.monosync.core.Owed.of(state.db.debts[id])!!.got == 50_000L && state.db.txs.first { it.id == "m6" }.gain == 0L) { "the written debt is not paid back" }
        state.debtsOpen = true; state.markOpen = null; shot(state, File(out, "debts.png"))
        state.openTx(state.db.txs.first { it.id == "m1" }); shot(state, File(out, "marks-op.png"))
        state.drill(OpsFilter(mark = "Карпати")); check(state.shown().isNotEmpty() && state.shown().all { "Карпати" in it.more.marks }); shot(state, File(out, "marks-ops.png"))
        state.renameMark("Карпати", "Гори"); check(state.db.txs.first { it.id == "m2" }.more.marks == listOf("Гори") && "Карпати" !in state.db.marks)
        state.removeMark("Гори"); check(state.db.txs.none { "Гори" in it.more.marks })
        println("MARKS OK")
    }

    private fun banks(state: AppState, out: File) {
        val card = Account("bank:privat:7788:UAH", "ПриватБанк •7788", 980, 412050, maskedPan = "516875******7788", type = "bank", order = 4)
        val now = System.currentTimeMillis()
        state.updateDb { d -> d.copy(accounts = d.accounts + card, txs = (d.txs + (1..6).map { Tx("p$it", card.id, now - it * 5_400_000L, listOf("Сільпо", "ОККО", "Аптека")[it % 3], amount = -12_000L * it, currency = 980) }).sortedByDescending { it.time }) }
        val all = state.spentIn(java.time.YearMonth.now())
        state.bank = "privat"
        val one = state.spentIn(java.time.YearMonth.now())
        state.bank = "mono"
        check(one > 0 && state.spentIn(java.time.YearMonth.now()) + one == all) { "the banks do not add up" }
        state.accountFilter = card.id
        check(state.bank == null) { "a card of another bank must leave the bank" }
        state.accountFilter = null; state.bank = "privat"
        for (st in Style.entries) { state.setStyle(st); state.open(Screen.HOME); shot(state, File(out, "bank-${st.id}.png")) }
        for (s in listOf(Screen.ANALYTICS, Screen.OPS)) { state.open(s); shot(state, File(out, "bank-${s.name.lowercase()}.png")) }
        println("BANKS OK")
    }

    private fun hush(state: AppState, out: File) {
        for (st in listOf(Style.PREMIUM to Offset(420f, 128f), Style.GLASS to Offset(390f, 211f), Style.CLASSIC to Offset(370f, 192f))) {
            state.setStyle(st.first); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD) }; state.open(Screen.HOME)
            ImageComposeScene(1440, 900, Density(1f)) { App(state) }.use { scene ->
                var t = 0L
                fun frames(n: Int) = repeat(n) { t += 20_000_000L; scene.render(t) }
                fun twice(at: Offset) {
                    scene.sendPointerEvent(PointerEventType.Move, at, timeMillis = t / 1_000_000)
                    repeat(2) {
                        scene.sendPointerEvent(PointerEventType.Press, at, timeMillis = t / 1_000_000); frames(2)
                        scene.sendPointerEvent(PointerEventType.Release, at, timeMillis = t / 1_000_000); frames(4)
                    }
                    frames(40)
                }
                frames(60)
                File(out, "hush-${st.first.id}-before.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
                twice(st.second)
                File(out, "hush-${st.first.id}.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
                check(ua.monosync.common.Hush.on && state.screen == Screen.HOME) { "two clicks did not hide the sums" }
                println("HUSH ${st.first.id} ${ua.monosync.common.Hush.on} ${state.screen}")
                ua.monosync.common.Hush.set(false)
            }
        }
        ua.monosync.common.Hush.set(true)
        for (s in listOf(Screen.ANALYTICS, Screen.SETTINGS)) { state.part = Part.APP; state.open(s); shot(state, File(out, "hush-${s.name.lowercase()}.png")) }
        ua.monosync.common.Hush.set(false)
        state.reporting = true; shot(state, File(out, "report.png")); state.reporting = false
    }

    /** The big card turns after the mouse. */
    private fun leanCheck(state: AppState, out: File) {
        val keep = state.prefs
        state.setStyle(Style.PREMIUM); state.updatePrefs { it.copy(cash = ua.monosync.common.Cash.CARD, snow = false) }; state.open(Screen.HOME)
        val seen = listOf("left" to Offset(850f, 150f), "right" to Offset(1330f, 330f)).map { (n, at) ->
            ImageComposeScene(1890, 1018, Density(1f)) { App(state) }.use { scene ->
                var t = 0L
                fun frames(n: Int) = repeat(n) { t += 50_000_000L; scene.render(t) }
                frames(30); scene.sendPointerEvent(PointerEventType.Move, at, timeMillis = t / 1_000_000); frames(40)
                scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes.also { File(out, "lean-$n.png").writeBytes(it) }
            }
        }
        check(!seen[0].contentEquals(seen[1])) { "card does not follow the mouse" }
        state.updatePrefs { keep }
        println("LEAN OK")
    }

    /** Pulls the first card by its handle below the second one. */
    private fun dragCheck(state: AppState, f: File) {
        state.setStyle(Style.CLASSIC); state.updatePrefs { it.copy(slim = null) }
        val before = state.cards.map { it.id }
        ImageComposeScene(1440, 900, Density(1f)) { App(state) }.use { scene ->
            var t = 0L
            fun frames(n: Int) = repeat(n) { t += 50_000_000L; scene.render(t) }
            fun mouse(type: PointerEventType, y: Float) { scene.sendPointerEvent(type, Offset(310f, y), timeMillis = t / 1_000_000, buttons = PointerButtons(isPrimaryPressed = type != PointerEventType.Release), button = PointerButton.Primary.takeIf { type != PointerEventType.Move }); frames(1) }
            frames(20)
            mouse(PointerEventType.Press, 161f)
            for (y in 171..251 step 10) mouse(PointerEventType.Move, y.toFloat())
            frames(12)
            f.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            mouse(PointerEventType.Release, 251f)
            frames(40)
        }
        val after = state.cards.map { it.id }
        check(after == listOf(before[1], before[0]) + before.drop(2)) { "drag did not reorder: $before -> $after" }
        state.moveCardTo(before[0], 0)
        println("DRAG OK")
    }

    private fun lock(state: AppState, out: File) {
        state.open(Screen.SETTINGS); state.part = Part.APP; shot(state, File(out, "lock-settings.png"))
        state.demoAsked = true; shot(state, File(out, "lock-demo.png")); state.demoAsked = false
        state.passOpen = true; shot(state, File(out, "lock-new.png"), 1100, 700); state.passOpen = false
        for ((id, secret, pin) in listOf(Triple("pin", "042715", true), Triple("word", "секрет", false))) {
            Lock.set(ua.monosync.core.Pass.make(secret, pin)); Lock.close()
            for (m in listOf(Mode.LIGHT, Mode.DARK)) { state.setMode(m); shot(state, File(out, "lock-$id-${m.id}.png")) }
            shot(state, File(out, "lock-$id-small.png"), 700, 420)
        }
        check(!Lock.matches("чуже") && Lock.closed) { "wrong password opened" }
        check(Lock.matches("секрет")) { "right password refused" }
        Lock.set(null); state.setMode(Mode.STYLE)
    }

    private fun doubles(state: AppState, out: File) {
        val t = state.db.txs.first { it.isOut }
        state.updateDb { d -> d.copy(txs = (d.txs + listOf(t.copy(id = "own:x1", time = t.time - 60_000), t.copy(id = "own:x2", time = t.time - 120_000))).sortedByDescending { it.time }) }
        check(state.doubles.keys == setOf("own:x1", "own:x2")) { "DOUBLES ${state.doubles.keys}" }
        val was = state.style
        for ((s, m) in listOf(Style.PREMIUM to Mode.LIGHT, Style.CLASSIC to Mode.DARK, Style.GLASS to Mode.LIGHT)) {
            state.setStyle(s); state.setMode(m)
            state.open(Screen.HOME); shot(state, File(out, "double-home-${s.id}.png"))
            state.openTx(state.db.txs.first { it.id == "own:x1" }); shot(state, File(out, "double-open-${s.id}.png"))
        }
        state.answerDouble("own:x1", true); state.answerDouble("own:x2", false)
        check(state.doubles.isEmpty() && state.db.txs.none { it.id == "own:x1" } && state.db.txs.any { it.id == "own:x2" }) { "DOUBLES LEFT" }
        state.removeTx("own:x2"); state.setMode(Mode.LIGHT); state.setStyle(was); state.open(Screen.HOME)
        println("DOUBLES OK")
    }

    /** A click and what moves after it. */
    private fun tapped(state: AppState, out: File, name: String, w: Int, h: Int, x: Float, y: Float) = ImageComposeScene(w, h, Density(1f)) { App(state) }.use { scene ->
        for (i in 0..24) scene.render(i * 100_000_000L)
        fun press(y: Float) = listOf(androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.input.pointer.PointerEventType.Press, androidx.compose.ui.input.pointer.PointerEventType.Release).forEach { type ->
            scene.sendPointerEvent(type, androidx.compose.ui.geometry.Offset(x, y), button = androidx.compose.ui.input.pointer.PointerButton.Primary.takeIf { type != androidx.compose.ui.input.pointer.PointerEventType.Move })
        }
        press(y)
        for (ms in 0..2800 step 20) {
            val img = scene.render(2_500_000_000 + ms * 1_000_000L)
            if (ms in listOf(320, 1400, 2800)) File(out, "$name-$ms.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            if (ms == 1400) press(216f)
        }
    }

    private fun shot(state: AppState, f: File, w: Int = 1440, h: Int = 900) {
        ImageComposeScene(w, h, Density(1f)) { App(state) }.use { scene ->
            for (i in 0..24) scene.render(i * 100_000_000L)
            val img = scene.render(2_500_000_000)
            f.writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }
}

private val SAMPLE = """
Найпростіше зекономити на **підписках і розвагах**: разом це близько **1 100 ₴** на місяць.

```chart
{"type":"stats","items":[{"label":"Витрачено за грудень","value":"6 413 ₴","note":"+7% до листопада"},{"label":"Можна зберегти","value":"~1 100 ₴"}]}
```

## Куди пішли гроші

```chart
{"type":"donut","unit":"₴","items":[{"label":"Продукти","value":2740},{"label":"Розваги","value":847.24},{"label":"Послуги","value":650},{"label":"Підписки","value":252.06},{"label":"Інше","value":1923}]}
```

## Що зробити

1. **Steam**: 847 ₴ за місяць, постав ліміт 400 ₴
2. **Підписки**: переглянь ті, якими не користуєшся

| Підписка | На місяць |
|---|---|
| ChatGPT | 21,96 € |
| Spotify | 149 ₴ |

> Почни з ліміту на розваги: це дасть найбільше
""".trim()

private val HELP = """
Це робиться за хвилину:

1. Натисни **Додати** біля картки або на сторінці **Операції**
2. Впиши суму й назву, перевір категорію
3. Натисни **Додати** ще раз

> Є паперовий чек? Вибери його фото, і я сам заповню суму, магазин і категорії

```app
{"card":"Євро","buttons":[{"do":"add","label":"Додати операцію"},{"do":"scan","label":"Заповнити з чека"},{"do":"operations","label":"Операції картки"}]}
```
""".trim()

private val NOTE = """
Усе підготував, лишилось перевірити й зберегти:

```app
{"card":"Чорна","buttons":[{"do":"add","label":"Записати каву, 85 ₴","amount":85,"name":"Кава","category":"Кафе та ресторани"},{"do":"budget","category":"Кафе та ресторани","amount":2000,"currency":"UAH"}]}
```
""".trim()
