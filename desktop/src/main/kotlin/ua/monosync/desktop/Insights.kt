package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import ua.monosync.common.DuesCard
import ua.monosync.common.ExportForm
import ua.monosync.common.FreeCard
import ua.monosync.common.OddCard
import ua.monosync.common.Pair2
import ua.monosync.common.SeasonRow
import ua.monosync.common.YearRow
import ua.monosync.common.WeekAi
import ua.monosync.common.WeekBoard
import ua.monosync.common.WRAPPED_WAIT
import ua.monosync.common.WrappedShow
import ua.monosync.common.WrappedWait
import ua.monosync.common.weekTitle
import ua.monosync.core.Currency
import ua.monosync.core.Forecast
import ua.monosync.core.OddKind
import ua.monosync.core.Oddities
import ua.monosync.core.Report
import ua.monosync.core.Week
import ua.monosync.core.Yearly
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Asks where to save; the ending is added when it was left out. */
fun saveFile(title: String, name: String): File? {
    val d = FileDialog(null as Frame?, tr(title), FileDialog.SAVE)
    d.file = name
    d.isVisible = true
    val f = File(d.directory ?: return null, d.file ?: return null)
    val end = "." + name.substringAfterLast('.')
    return if (f.name.endsWith(end, true)) f else File(f.path + end)
}

@Composable
internal fun rememberNow(): LocalDateTime {
    val now by produceState(LocalDateTime.now()) { while (true) { kotlinx.coroutines.delay(60_000); value = LocalDateTime.now() } }
    return now
}

/** The line about the week on a Sunday evening and about the year at its end. */
@Composable
fun SeasonRows(state: AppState) {
    val look = boardLook()
    val now = rememberNow()
    val today = now.toLocalDate()
    val year = Yearly.season(today)
    if (year != null && remember(state.db, year) { state.db.txs.any { state.day(it).year == year } })
        YearRow(year, look) { state.wrapped = year }
    if (Week.evening(now) && state.db.txs.isNotEmpty()) SeasonRow("Статистика за цей тиждень", Icons.Rounded.BarChart, look) { state.week = Week.start(today) }
}

@Composable
fun Oddly(state: AppState) {
    val today = LocalDate.now()
    val list = remember(state.db, state.prefs.categories, today) { Oddities.find(aiTxs(state), System.currentTimeMillis()) }.filter { it.key !in state.prefs.calm }
    list.take(2).forEach { o ->
        OddCard(o, boardLook(), onClick = {
            val t = state.db.txs.firstOrNull { it.id == o.tx }
            if (t != null) state.openTx(t) else if (o.kind == OddKind.PRICE) state.open(Screen.SUBS) else state.drill(OpsFilter.month(java.time.YearMonth.now(), category = o.category))
        }) { state.updatePrefs { it.copy(calm = (it.calm + o.key).toList().takeLast(200).toSet()) } }
    }
}

/** What is left to spend and what will be charged soon. */
@Composable
fun MoneyAhead(state: AppState, c: Currency) {
    val look = boardLook()
    val today = LocalDate.now()
    val loans = remember(state.db, today) { loanStates(state.db) }
    val subs = remember(state.db, today) { aiSubs(state) }
    val free = remember(state.db, state.prefs.categories, c, today) { Forecast.free(aiAccounts(state), aiTxs(state), subs, loans, c, today, salary = state.salary, pays = state.pays, book = ua.monosync.core.ai.SortBook(state.db.sorting)) }
    val dues = remember(subs, loans) { Forecast.dues(subs, loans, today, today.plusDays(7)).take(4) }
    if (free == null && dues.isEmpty()) return
    val left: @Composable () -> Unit = { free?.let { FreeCard(it, look, pad = 22.dp) } }
    val right: @Composable () -> Unit = { DuesCard(dues, look, pad = 20.dp) { d -> state.open(if (d.loan) Screen.LOANS else Screen.SUBS) } }
    if (free != null && dues.isNotEmpty()) Pair2(18.dp, first = left, second = right) else if (free != null) left() else right()
}

@Composable
fun HomeInsights(state: AppState, c: Currency, gap: Dp = 18.dp, rates: Boolean = true) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
    if (rates) Rates(state)
    SeasonRows(state)
    Oddly(state)
    MoneyAhead(state, c)
}

@Composable
private fun Sheet(title: String, sub: String?, width: Dp, onClose: () -> Unit, end: @Composable RowScope.() -> Unit = {}, body: @Composable () -> Unit) {
    val p = LocalPal.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null, onClick = onClose).padding(28.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = width).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(p.sheet).background(p.backdrop, alpha = if (p.glass) 0f else 1f).clickable(interactionSource = null, indication = null) {}.padding(26.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T(title, size = 26.sp, weight = FontWeight.Bold)
                    sub?.let { T(it, color = p.sub, size = 15.sp) }
                }
                end()
                IconBtn(Icons.Rounded.Close, "Закрити", onClose)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) { body() }
        }
    }
}

@Composable
fun WeekSheet(state: AppState, from: LocalDate) {
    val look = boardLook()
    val weeks = remember(state.db, state.prefs.categories, from) { Week.of(from, aiTxs(state), main = state.mainCur) }
    val last = Week.start(LocalDate.now()).let { if (LocalDate.now() > it.plusDays(6)) it.plusWeeks(1) else it }
    Sheet("Тиждень", weekTitle(from, look), 1080.dp, { state.week = null }, {
        IconBtn(Icons.Rounded.ChevronLeft, "Попередній тиждень", { state.week = from.minusWeeks(1) })
        IconBtn(Icons.Rounded.ChevronRight, "Наступний тиждень", { if (from < last) state.week = from.plusWeeks(1) }, tint = if (from < last) LocalPal.current.ink else LocalPal.current.sub)
    }) {
        val ready = state.aiConfig.ready
        WeekBoard(weeks, true, look, WeekAi(
            state.weekText(from), state.weekBusy,
            if (ready && weeks.isNotEmpty()) ({ state.askWeek(from) }) else null,
            { state.week = null; state.open(Screen.AI); state.desk.ask(tr("Розбери мій тиждень ${weekTitle(from, look)}: що виросло і де зекономити?")) },
        )) { w, cat ->
            state.week = null
            state.drill(OpsFilter(kind = "out", category = cat, currency = w.currency.iso, from = w.from, to = w.to))
        }
    }
}

@Composable
fun WrappedSheet(state: AppState, year: Int) {
    val data = remember(state.db, state.prefs.categories, year) { Yearly.all(year, aiTxs(state), aiAccounts(state), aiSubs(state), loanStates(state.db), LocalDate.now(), kinds = ua.monosync.core.ai.SortBook(state.db.sorting).kinds, main = state.mainCur) }
    if (data.isEmpty()) { SideEffect { state.wrapped = null }; return }
    var checked by remember { mutableStateOf(state.wrappedAt > 0) }
    LaunchedEffect(Unit) { if (!checked) { kotlinx.coroutines.withTimeoutOrNull(WRAPPED_WAIT) { state.awaitJudge(data.flatMap { it.doubts }.distinctBy { it.key }) }; checked = true } }
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) {}) {
        if (!checked) { WrappedWait(boardLook()) { checked = true }; return@Box }
        val sound = state.prefs.yearMusic
        WrappedMusic(sound && state.wrappedAt == 0)
        WrappedShow(data, boardLook(), state.wrappedAt, state.wrappedAt == 0, sound, { state.updatePrefs { it.copy(yearMusic = !sound) } }, { img, name -> state.savePicture(img, "$name.png") }, { img, _ -> state.copyPicture(img) }) { state.wrapped = null }
    }
}

@Composable
fun ExportSheet(state: AppState) = Sheet("Експорт операцій", "Усі картки, категорії та підсумки одним файлом", 620.dp, { state.exporting = false }) {
    val first = remember(state.db) { state.db.txs.lastOrNull()?.let(state::day) ?: LocalDate.now() }
    ExportForm(boardLook(), first, { a, b -> state.db.txs.count { state.day(it) in a..b } }, state.fileBusy) { from, to, pdf -> state.export(from, to, pdf) }
}

fun AppState.report(from: LocalDate, to: LocalDate) = Report(from, to, aiTxs(this), ZoneId.systemDefault(), ::tr, I18n.locale)

fun Report.bytes(pdf: Boolean): ByteArray {
    fun font(n: Int) = Report::class.java.getResourceAsStream("/font/onest_$n.ttf")!!.use { it.readBytes() }
    return if (pdf) pdf(font(400), font(700)) else xlsx()
}

fun pngOf(img: ImageBitmap): ByteArray = Image.makeFromBitmap(img.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes
