package ua.monosync.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.common.BoardLook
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
import ua.monosync.core.Plural
import ua.monosync.core.Week
import ua.monosync.core.Yearly
import ua.monosync.core.sync.Backup
import ua.monosync.i18n.L10n
import ua.monosync.i18n.tr
import ua.monosync.ui.Insights
import ua.monosync.ui.LocalInsights
import ua.monosync.ui.components.AskAi
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.isWide
import ua.monosync.ui.theme.LocalLook
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Cards of the home page have the colour of its other cards. */
@Composable
private fun homeLook(): BoardLook = boardLook().run {
    val c = MaterialTheme.colorScheme
    BoardLook(text, number, ink, sub, if (LocalLook.current.glass) c.surfaceContainer else c.surfaceContainerLow, soft, accent, onAccent, bad, good, 26.dp, locale, tr)
}

/** The line under the cards: the year at its end, the week on a Sunday evening, otherwise the way to the AI chat. */
@Composable
fun HomeRows(modifier: Modifier = Modifier, onAskAi: (() -> Unit)?, rates: Boolean = true) {
    val door = LocalInsights.current
    val look = homeLook()
    val now by produceState(LocalDateTime.now()) { while (true) { delay(60_000); value = LocalDateTime.now() } }
    val year = Yearly.season(now.toLocalDate())?.takeIf { door?.data?.years?.contains(it) == true }
    val week = door?.data?.txs?.isNotEmpty() == true && Week.evening(now)
    if (year == null && !week && onAskAi == null && !rates) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (year != null) YearRow(year, look) { door?.open?.invoke("year") }
        if (week) SeasonRow("Статистика за цей тиждень", Icons.Rounded.BarChart, look) { door?.open?.invoke("week") }
        else onAskAi?.let { AskAi(onClick = it) }
        if (rates) ua.monosync.common.RateRow(look)
    }
}

/** What is free to spend, what will be charged soon and what looks odd. */
@Composable
fun HomeAhead(currency: Currency, modifier: Modifier = Modifier) {
    val door = LocalInsights.current ?: return
    val data = door.data ?: return
    val look = homeLook()
    val odds = data.odds.filter { it.key !in door.calm }.take(2)
    val free = data.free[currency]
    if (odds.isEmpty() && free == null && data.dues.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        odds.forEach { o -> OddCard(o, look, onClick = { door.openOdd(o) }) { door.hide(o.key) } }
        free?.let { FreeCard(it, look) }
        if (data.dues.isNotEmpty()) DuesCard(data.dues, look) { door.open(if (it.loan) "loans" else "subscriptions") }
    }
}

@Composable
fun WeekScreen(data: Insights?, notes: Map<String, String>, busy: Boolean, aiReady: Boolean, onAsk: (LocalDate) -> Unit, onChat: (String) -> Unit, onSetup: () -> Unit, onCategory: (Week, String?) -> Unit, onBack: () -> Unit) {
    val look = boardLook()
    val today = LocalDate.now()
    val last = Week.start(today).let { if (today > it.plusDays(6)) it.plusWeeks(1) else it }
    var day by rememberSaveable { mutableLongStateOf(Week.start(today).toEpochDay()) }
    val from = LocalDate.ofEpochDay(day)
    SubScreen("Тиждень", onBack) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { day -= 7 }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Попередній тиждень")) }
            androidx.compose.material3.Text(
                weekTitle(from, look), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = { day += 7 }, enabled = from < last) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Наступний тиждень")) }
        }
        if (data == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            val weeks = remember(data, day) { Week.of(from, data.txs, main = data.accounts.firstOrNull { it.main }?.currency) }
            WeekBoard(weeks, isWide(), look, WeekAi(
                notes["$from ${L10n.lang}"], busy, if (aiReady && weeks.isNotEmpty()) ({ onAsk(from) }) else null,
                { if (aiReady) onChat(tr("Розбери мій тиждень ${weekTitle(from, look)}: що виросло і де зекономити?")) else onSetup() },
            ), onCategory = onCategory)
        }
    }
}

@Composable
fun YearScreen(data: Insights?, asked: Int?, kinds: Map<String, String>, judge: suspend (List<ua.monosync.core.ai.AiTx>) -> Unit, music: Boolean, onMusic: (Boolean) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val counted by produceState<Pair<Boolean, List<Yearly>>>(false to emptyList(), data, kinds) {
        val d = data ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val year = asked ?: Yearly.season(today)?.takeIf { it in d.years } ?: today.year.takeIf { it in d.years } ?: d.years.maxOrNull()
            true to year?.let { Yearly.all(it, d.txs, d.accounts, d.subs, d.loans, today, zone, kinds, d.accounts.firstOrNull { a -> a.main }?.currency) }.orEmpty()
        }
    }
    val years = counted.second
    val y = years.firstOrNull()
    var checked by remember { mutableStateOf(false) }
    LaunchedEffect(y != null) { if (y != null) { kotlinx.coroutines.withTimeoutOrNull(WRAPPED_WAIT) { judge(years.flatMap { it.doubts }.distinctBy { it.key }) }; checked = true } }
    if (y == null) SubScreen("Рік у грошах", onBack) {
        if (counted.first) Text("Операцій за рік ще немає", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp)) else LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (!checked) WrappedWait(boardLook()) { checked = true }
    else {
        // Someone else's music is not interrupted until the user asks for ours.
        var quiet by remember { mutableStateOf(context.getSystemService(android.media.AudioManager::class.java).isMusicActive) }
        val sound = music && !quiet
        val save = ua.monosync.ui.components.rememberPictureSaver()
        ua.monosync.ui.components.WrappedMusic(sound) { quiet = true }
        WrappedShow(years, boardLook(), sound = sound, onSound = { quiet = false; onMusic(!sound) }, onSave = { img, name -> save("$name.png") { withContext(Dispatchers.Default) { png(img) } } }, onShare = { img, name -> scope.launch { share(context, img, "$name.png") } }, onClose = onBack)
    }
}

private fun png(img: ImageBitmap): ByteArray {
    val soft = img.asAndroidBitmap().let { b -> if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b }
    return java.io.ByteArrayOutputStream().also { soft.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

private suspend fun share(context: Context, img: ImageBitmap, name: String) {
    val uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, name)
        f.writeBytes(png(img))
        FileProvider.getUriForFile(context, context.packageName + ".files", f)
    }
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(null, uri)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

@Composable
fun ExportScreen(data: Insights?, busy: Boolean, onSave: (android.net.Uri, LocalDate, LocalDate, Boolean) -> Unit, onBack: () -> Unit) {
    val zone = ZoneId.systemDefault()
    var from by rememberSaveable { mutableLongStateOf(0L) }
    var to by rememberSaveable { mutableLongStateOf(0L) }
    fun save(uri: android.net.Uri?, pdf: Boolean) { if (uri != null) onSave(uri, LocalDate.ofEpochDay(from), LocalDate.ofEpochDay(to), pdf) }
    val excel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { save(it, false) }
    val paper = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { save(it, true) }
    SubScreen("Експорт операцій", onBack) {
        Text("Усі картки, категорії та підсумки одним файлом", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
        val days = remember(data) { data?.txs?.map { it.day(zone) }.orEmpty() }
        val first = remember(days) { days.minOrNull() ?: LocalDate.now() }
        if (data == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else ExportForm(boardLook(), first, { a, b -> days.count { it in a..b } }, busy) { a, b, pdf ->
            from = a.toEpochDay(); to = b.toEpochDay()
            runCatching { if (pdf) paper.launch("monosync $a – $b.pdf") else excel.launch("monosync $a – $b.xlsx") }
        }
    }
}

@Composable
fun BackupScreen(busy: Boolean, copy: Backup.Opened?, onSave: (android.net.Uri) -> Unit, onOpen: (android.net.Uri) -> Unit, onRestore: () -> Unit, onLeave: () -> Unit, onBack: () -> Unit) {
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { it?.let(onSave) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onOpen) }
    val scheme = MaterialTheme.colorScheme
    SubScreen("Резервна копія", onBack) {
        Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Усі дані одним файлом", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Операції, картки, категорії, бюджети, кредити й картинки одним файлом. Паролів і ключів у ньому немає. Відновлення додає лише те, чого бракує",
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                Button(onClick = { runCatching { create.launch(Backup.name()) } }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(52.dp)) {
                    Icon(Icons.Rounded.Save, null); Text("Зберегти копію", modifier = Modifier.padding(start = 10.dp))
                }
                OutlinedButton(onClick = { runCatching { pick.launch(arrayOf("*/*")) } }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.Rounded.SettingsBackupRestore, null); Text("Відновити з файлу", modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
        Text(
            "Копію з телефона можна відкрити на ПК, а копію з ПК на телефоні. У ній твої операції, тож зберігай її там, куди маєш доступ лише ти",
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
    copy?.let { c ->
        val cards = c.data.accounts.size
        AlertDialog(
            onDismissRequest = onLeave,
            title = { Text("Відновити з файлу") },
            text = { Text(tr("У копії") + ": " + tr(Plural.ops(c.data.txs.size)) + ", " + tr(Plural.uk(cards, "рахунок", "рахунки", "рахунків")) + ". " + tr("Те, що вже є на телефоні, лишиться")) },
            confirmButton = { TextButton(onClick = onRestore) { Text("Відновити") } },
            dismissButton = { TextButton(onClick = onLeave) { Text("Скасувати") } },
        )
    }
}

/** The year at the top of analytics while its season lasts. */
@Composable
fun YearBanner() {
    val door = LocalInsights.current ?: return
    val year = Yearly.season(LocalDate.now())?.takeIf { door.data?.years?.contains(it) == true } ?: return
    ua.monosync.common.WrappedBanner(year, homeLook()) { door.open("year") }
}

/** Ways from analytics to the pages about a week, a year and to a file. */
@Composable
fun MoreInsights() {
    val door = LocalInsights.current ?: return
    Group {
        SettingRow(Icons.Rounded.BarChart, "Статистика за тиждень", onClick = { door.open("week") })
        GroupDivider()
        SettingRow(Icons.Rounded.Celebration, "Finance Wrapped", "Твій рік у грошах", onClick = { door.open("year") })
        GroupDivider()
        SettingRow(Icons.Rounded.FileDownload, "Експорт операцій", "Excel або PDF за будь-який період", onClick = { door.open("export") })
    }
}
