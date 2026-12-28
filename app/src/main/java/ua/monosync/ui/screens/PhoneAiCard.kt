package ua.monosync.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.ai.device.PhoneAi
import ua.monosync.core.ai.PhoneModelFile
import ua.monosync.i18n.tr
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text

internal const val PHONE_AI_PROMISE = "Локальна обробка на вашому пристрої, без сторонніх сервісів та збору даних"

/** Downloading, checking and removing the model that works inside the phone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhoneAiCard(ai: PhoneAi) {
    val s by ai.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var pick by rememberSaveable { mutableStateOf(s.file?.id) }
    var paid by rememberSaveable { mutableStateOf(false) }
    var drop by rememberSaveable { mutableStateOf(false) }
    val m = ai.offers.firstOrNull { it.id == pick } ?: s.file?.takeIf { f -> ai.offers.any { it.id == f.id } } ?: ai.offers.firstOrNull()
    val busy = s.phase == PhoneAi.Phase.WAITING || s.phase == PhoneAi.Phase.LOADING || s.phase == PhoneAi.Phase.CHECKING
    val ready = s.phase == PhoneAi.Phase.READY
    val shown = if (busy) s.file else m
    fun start() {
        val net = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (net.isActiveNetworkMetered) paid = true else m?.let { ai.download(it, false) }
    }

    Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(scheme.primary), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Memory, null, tint = scheme.onPrimary, modifier = Modifier.size(26.dp)) }
                Column(Modifier.weight(1f)) {
                    Text("ШІ на телефоні", style = type.titleLarge)
                    androidx.compose.material3.Text("Gemma 4", style = type.bodyMedium, color = scheme.onSurfaceVariant)
                }
                if (ready && !s.testing && s.error == null) Icon(Icons.Rounded.CheckCircle, tr("Готово"), tint = scheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Lock, null, tint = scheme.primary, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                Text(PHONE_AI_PROMISE, style = type.bodyMedium)
            }
            when {
                m == null -> Text("Цьому телефону не вистачає пам'яті або його процесор не підходить для локального ШІ. Вибери один із сервісів нижче", style = type.bodyMedium, color = scheme.onSurfaceVariant)
                busy && shown != null -> {
                    val part = s.done.toFloat() / shown.size
                    val bar = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)
                    if (s.phase == PhoneAi.Phase.LOADING) LinearProgressIndicator({ part }, bar, drawStopIndicator = {}) else LinearProgressIndicator(bar)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (s.phase) { PhoneAi.Phase.WAITING -> "Чекаю на мережу"; PhoneAi.Phase.CHECKING -> "Перевіряю файл"; else -> "${PhoneAi.gb(s.done)} з ${PhoneAi.gb(shown.size)}" },
                            style = type.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        if (s.phase != PhoneAi.Phase.CHECKING) TextButton(onClick = ai::pause) { Text("Призупинити") }
                    }
                }
                ready -> {
                    if (s.testing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Запускаю вперше, це може зайняти хвилину", style = type.bodyMedium, color = scheme.onSurfaceVariant)
                    } else s.unit?.let { u -> Text("Працює на: ${tr(u.title)}", style = type.bodyMedium, color = scheme.onSurfaceVariant) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { ai.test() }, enabled = !s.testing) { Text("Перевірити") }
                        TextButton(onClick = { drop = true }, enabled = !s.testing) { Text("Видалити", color = scheme.error) }
                    }
                }
                else -> {
                    Button(onClick = ::start, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(if (s.done > 0 && s.file?.id == m.id) "Продовжити, лишилось ${PhoneAi.gb(m.size - s.done)}" else "Завантажити, ${PhoneAi.gb(m.size)}")
                    }
                    Text("Модель завантажується один раз, далі ШІ працює навіть без інтернету. Відповідає простіше, ніж великі сервіси", style = type.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            s.error?.let { Text(it, style = type.bodyMedium, color = scheme.error) }
        }
    }
    if (ai.offers.size > 1 && !busy) {
        SectionLabel("Модель")
        Group {
            ai.offers.forEachIndexed { i, o ->
                if (i > 0) GroupDivider()
                SettingRow(
                    null, title(o), about(o),
                    trailing = { if (o.id == (if (ready) s.file?.id else m?.id)) Icon(Icons.Rounded.CheckCircle, null, tint = scheme.primary) },
                    onClick = { pick = o.id },
                )
            }
        }
        if (ready && m != null && m.id != s.file?.id) Button(onClick = ::start, modifier = Modifier.padding(top = 8.dp)) { Text("Замінити на цю, ${PhoneAi.gb(m.size)}") }
    }
    var legal by remember { mutableStateOf(false) }
    if (legal) Licenses { legal = false }
    TextButton(onClick = { legal = true }) { Text("Ліцензії відкритого коду") }
    if (paid) AlertDialog(
        onDismissRequest = { paid = false },
        title = { Text("Завантажити через мобільний інтернет?") },
        text = { Text("Модель займає ${PhoneAi.gb((m?.size ?: 0) - if (s.file?.id == m?.id) s.done else 0)}. Можна зачекати на Wi-Fi: завантаження почнеться саме") },
        confirmButton = { TextButton(onClick = { paid = false; m?.let { ai.download(it, true) } }) { Text("Завантажити зараз") } },
        dismissButton = { TextButton(onClick = { paid = false; m?.let { ai.download(it, false) } }) { Text("Через Wi-Fi") } },
    )
    if (drop) AlertDialog(
        onDismissRequest = { drop = false },
        title = { Text("Видалити модель?") },
        text = { Text("Звільниться ${PhoneAi.gb(s.file?.size ?: 0)}. Чати залишаться, а модель можна завантажити знову") },
        confirmButton = { TextButton(onClick = { drop = false; ai.delete() }) { Text("Видалити", color = scheme.error) } },
        dismissButton = { TextButton(onClick = { drop = false }) { Text("Скасувати") } },
    )
}

@Composable
private fun Licenses(onClose: () -> Unit) {
    val context = LocalContext.current
    var file by remember { mutableStateOf<String?>(null) }
    val files = remember { context.assets.list("licenses").orEmpty().toList() }
    val lines by produceState(emptyList<String>(), file) {
        value = file?.let { withContext(Dispatchers.IO) { context.assets.open("licenses/$it").bufferedReader().readLines() } }.orEmpty()
    }
    AlertDialog(
        onDismissRequest = { if (file != null) file = null else onClose() },
        title = { Text("Ліцензії відкритого коду") },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                if (file == null) items(files) { f -> TextButton(onClick = { file = f }) { Text(f.removeSuffix(".txt")) } }
                else items(lines) { androidx.compose.material3.Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = { if (file != null) file = null else onClose() }) { Text(if (file != null) "Назад" else "Закрити") } },
    )
}

private fun title(m: PhoneModelFile) = when { !m.npu -> "Звичайна"; m.trial -> "Для нейропроцесора, експериментальна"; else -> "Для нейропроцесора" }

private fun about(m: PhoneModelFile): String = when {
    !m.npu -> "Працює на відеоядрі, ${PhoneAi.gb(m.size)}"
    m.photos -> "Швидша й менше гріє телефон, ${PhoneAi.gb(m.size)}"
    else -> "Швидша, але не читає чеки з фото, ${PhoneAi.gb(m.size)}"
}
