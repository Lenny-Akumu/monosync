package ua.monosync.desktop

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.width(460.dp).shadow(22.dp, shape).clip(shape).background(p.accent.copy(alpha = 1f)).clickable(interactionSource = null, indication = null) {}.padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.SystemUpdateAlt, null, tint = p.onAccent, modifier = Modifier.size(22.dp))
            T(title, weight = FontWeight.Bold, size = 16.sp, color = p.onAccent, maxLines = 6)
        }
        // Inside the notice "accent" and its ink change places.
        CompositionLocalProvider(LocalPal provides p.copy(accent = p.onAccent, onAccent = p.accent.copy(alpha = 1f), ink = p.onAccent, panel2 = p.onAccent.copy(alpha = 0.18f))) {
            if (u is UpdateState.Busy) Progress(u.progress) else Actions(state, u) { state.updateHidden = true }
        }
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
    val idle = u !is UpdateState.Busy && u !is UpdateState.Available && !(u is UpdateState.Failed && u.release != null)
        val text = when (u) {
            is UpdateState.Available -> "Доступна версія ${u.release.name}"
            is UpdateState.Busy -> busyText(u)
            is UpdateState.Failed -> u.message
            UpdateState.Checking -> "Перевіряю…"
            UpdateState.Latest -> "Встановлено найновішу версію"
            UpdateState.Idle -> "Нові версії перевіряються самі, поки застосунок відкритий"
        }
    SetPanel(Icons.Rounded.SystemUpdateAlt, Tint.Cold, "Оновлення", "Версія ${Updater.versionName ?: "0"}", end = { if (idle) Btn("Перевірити", { state.checkUpdate() }) }) {
        T(text, color = if (u is UpdateState.Failed) p.bad else p.sub, size = 13.sp, maxLines = 5, modifier = Modifier.padding(top = 12.dp, bottom = if (idle) 0.dp else 12.dp))
        when {
            u is UpdateState.Busy -> Progress(u.progress)
            u is UpdateState.Available || (u is UpdateState.Failed && u.release != null) -> Actions(state, u, null)
        }
    }
}
