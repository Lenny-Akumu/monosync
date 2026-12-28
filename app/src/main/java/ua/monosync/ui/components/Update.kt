package ua.monosync.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.monosync.BuildConfig
import ua.monosync.update.Release
import ua.monosync.update.UpdateState
import ua.monosync.update.Updater

private class UpdateActions(val check: () -> Unit, val download: (Release) -> Unit, val install: (Release) -> Unit, val page: (Release) -> Unit)

@Composable
private fun rememberCanInstall(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var can by remember { mutableStateOf(Updater.canInstall(context)) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) can = Updater.canInstall(context) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return can
}

@Composable
private fun rememberUpdateActions(): UpdateActions {
    val context = LocalContext.current
    return UpdateActions(
        check = { Updater.launchCheck() },
        download = { r -> Updater.launchDownload(context, r) },
        install = { r ->
            if (Updater.canInstall(context)) Updater.launchInstall(context, r)
            else runCatching { context.startActivity(Updater.permissionIntent(context)) }
        },
        page = { r -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.page))) } },
    )
}

@Composable
fun UpdateRow(tint: androidx.compose.ui.graphics.Color? = null) {
    val state by Updater.state.collectAsStateWithLifecycle()
    val a = rememberUpdateActions()
    val canInstall = rememberCanInstall()
    val (subtitle, click) = when (val s = state) {
        UpdateState.Idle -> "Версія ${BuildConfig.VERSION_NAME}. Натисни, щоб перевірити" to a.check
        UpdateState.Checking -> "Перевіряю…" to null
        UpdateState.UpToDate -> "У тебе остання версія ${BuildConfig.VERSION_NAME}" to a.check
        is UpdateState.Available -> "Доступна ${s.release.name}. Натисни, щоб завантажити" to { a.download(s.release) }
        is UpdateState.Downloading -> "Завантажую ${s.release.name}: ${(s.progress * 100).toInt()}%" to null
        is UpdateState.Ready ->
            (if (canInstall) "Версія ${s.release.name} готова. Натисни, щоб встановити"
            else "Дозволь MonoSync встановлювати застосунки, потім натисни ще раз") to { a.install(s.release) }
        is UpdateState.Failed -> s.message to (s.release?.let { r -> { a.download(r) } } ?: a.check)
    }
    val busy: (@Composable () -> Unit)? = if (state is UpdateState.Checking || state is UpdateState.Downloading) {
        { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
    } else null
    SettingRow(Icons.Rounded.SystemUpdate, "Оновлення", subtitle, trailing = busy, onClick = click, tint = tint)
}

@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val state by Updater.state.collectAsStateWithLifecycle()
    val a = rememberUpdateActions()
    val canInstall = rememberCanInstall()
    val release = when (val s = state) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Ready -> s.release
        is UpdateState.Failed -> s.release
        else -> null
    } ?: return
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.SystemUpdate, null)
                Text("Нова версія ${release.name}", style = MaterialTheme.typography.titleMedium)
            }
            when (val s = state) {
                is UpdateState.Downloading -> {
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                    Text("Завантажую… ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                }
                is UpdateState.Ready -> {
                    if (!canInstall) Text(
                        "Спершу дозволь MonoSync встановлювати застосунки, потім повернись і натисни «Встановити»",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FilledTonalButton(onClick = { a.install(s.release) }) { Text("Встановити") }
                }
                is UpdateState.Failed -> {
                    Text(s.message, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { a.download(release) }) { Text("Ще раз") }
                        TextButton(onClick = { a.page(release) }) { Text("Сторінка релізу") }
                    }
                }
                else -> {
                    Text("Дані збережуться, оновлення стане поверх", style = MaterialTheme.typography.bodySmall)
                    FilledTonalButton(onClick = { a.download(release) }) { Text("Оновити") }
                }
            }
        }
    }
}

@Composable
fun UpdatePrompt() {
    val state by Updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var dismissed by rememberSaveable { mutableIntStateOf(0) }
    val r = (state as? UpdateState.Available)?.release ?: return
    if (r.code == dismissed) return
    AlertDialog(
        onDismissRequest = { dismissed = r.code },
        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
        title = { Text("Доступна версія ${r.name}") },
        text = { Text("Завантажу й встановлю поверх поточної, усі дані збережуться.") },
        confirmButton = {
            TextButton(onClick = {
                dismissed = r.code
                Updater.launchUpdate(context) { Updater.canInstall(context) }
            }) { Text("Оновити") }
        },
        dismissButton = { TextButton(onClick = { dismissed = r.code }) { Text("Пізніше") } },
    )
}
