package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.BugReport
import java.io.File

/** The last crash, kept until the user sends it. */
object Crash {
    private val file get() = File(Store.root, "crash.txt")

    fun watch() {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file.writeText(e.stackTraceToString().take(12_000)) }
            next?.uncaughtException(t, e) ?: e.printStackTrace()
        }
    }

    fun last(): String? = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()
    fun clear() { file.delete() }
}

@Composable
fun ReportSheet(state: AppState) = Window(560.dp, { state.reporting = false }) {
    val p = LocalPal.current
    val clip = LocalClipboardManager.current
    var what by remember { mutableStateOf("") }
    val crash = remember { Crash.last() }
    val body = BugReport.body(what, Updater.versionName ?: "dev", "${System.getProperty("os.name")} ${System.getProperty("os.version")}", listOfNotNull(state.syncStatus), crash)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T("Повідомити про помилку", size = 22.sp, weight = androidx.compose.ui.text.font.FontWeight.Bold)
        Input(what, { what = it.take(1500) }, "Що сталося?", Modifier.fillMaxWidth(), lines = 6)
        T("Звіт побачать усі на GitHub. Суми, номери карток, пошту й ключі з журналу прибрано, але перевір текст перед відправкою. Потрібен акаунт GitHub", color = p.sub, size = 13.sp, maxLines = 5)
        T(body, size = 13.sp, maxLines = 200, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.panel2).heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Відкрити GitHub", { if (what.isNotBlank()) { openUrl(BugReport.url(what, body)); Crash.clear(); state.reporting = false } }, primary = what.isNotBlank())
            Btn("Скопіювати", { clip.setText(AnnotatedString(body)); state.reporting = false })
        }
    }
}
