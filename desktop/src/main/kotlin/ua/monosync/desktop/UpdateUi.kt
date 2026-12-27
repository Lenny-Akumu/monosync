package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun busyText(u: UpdateState.Busy) = if (u.progress < 1f) "Завантажую оновлення: ${(u.progress * 100).toInt()}%" else "Встановлюю, застосунок перезапуститься сам"

/** Offers a new version over any screen; hidden until the next start on "later". */
@Composable
fun UpdateBar(state: AppState, modifier: Modifier) {
    val u = state.update
    if (state.updateHidden || state.screen == Screen.SETTINGS) return
    val title = when {
        u is UpdateState.Available -> "Доступна версія ${u.release.name}"
        u is UpdateState.Busy -> busyText(u)
        u is UpdateState.Failed && u.release != null -> u.message
        else -> return
    }
    val p = LocalPal.current
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.width(360.dp).shadow(16.dp, shape).clip(shape).background(p.sheet).border(1.dp, p.line, shape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T(title, weight = FontWeight.SemiBold, maxLines = 6)
        if (u is UpdateState.Busy) Progress(u.progress) else Actions(state, u) { state.updateHidden = true }
    }
}

@Composable
private fun Progress(v: Float) {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.panel2)) {
        Box(Modifier.fillMaxWidth(v).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(p.accent))
    }
}

@Composable
private fun Actions(state: AppState, u: UpdateState, later: (() -> Unit)?) {
    val uri = LocalUriHandler.current
    val r = (u as? UpdateState.Available)?.release ?: (u as? UpdateState.Failed)?.release
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (r != null) Btn(if (u is UpdateState.Failed) "Спробувати ще раз" else "Оновити", { state.installUpdate(r) }, primary = true)
        if (u is UpdateState.Failed && r != null) Btn("Сторінка релізу", { runCatching { uri.openUri(r.page) } })
        else later?.let { Btn("Пізніше", it) }
    }
}

@Composable
fun UpdatePanel(state: AppState) {
    val p = LocalPal.current
    val u = state.update
    Panel(Modifier.fillMaxWidth()) {
        T("Оновлення", weight = FontWeight.SemiBold)
        val text = when (u) {
            is UpdateState.Available -> "Доступна версія ${u.release.name}"
            is UpdateState.Busy -> busyText(u)
            is UpdateState.Failed -> u.message
            UpdateState.Checking -> "Перевіряю…"
            UpdateState.Latest -> "Встановлено найновішу версію"
            UpdateState.Idle -> "Нові версії перевіряються самі, поки застосунок відкритий"
        }
        T("Версія ${Updater.versionName ?: "0"}", color = p.sub, size = 13.sp, modifier = Modifier.padding(top = 8.dp))
        T(text, color = if (u is UpdateState.Failed) p.bad else p.sub, size = 13.sp, maxLines = 5, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
        when {
            u is UpdateState.Busy -> Progress(u.progress)
            u is UpdateState.Available || (u is UpdateState.Failed && u.release != null) -> Actions(state, u, null)
            else -> Btn("Перевірити оновлення", { state.checkUpdate() })
        }
    }
}
