package ua.monosync.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ua.monosync.BuildConfig
import ua.monosync.core.BugReport
import ua.monosync.guard.Crash
import ua.monosync.ui.components.Text

/** Shows the whole report before it leaves the phone; the user sends it on GitHub. */
@Composable
fun ReportDialog(errors: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var what by rememberSaveable { mutableStateOf("") }
    val crash = remember { Crash.last(context) }
    val body = remember(what, errors) {
        BugReport.body(what, BuildConfig.VERSION_NAME, "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", errors, crash)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Повідомити про помилку") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(what, { what = it.take(1500) }, label = { Text("Що сталося?") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Text(
                    "Звіт побачать усі на GitHub. Суми, номери карток, пошту й ключі з журналу прибрано, але перевір текст перед відправкою. Потрібен акаунт GitHub",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                )
                androidx.compose.material3.Text(
                    body, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHighest).heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = what.isNotBlank(), onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BugReport.url(what, body)))) }.onSuccess { Crash.clear(context); onDismiss() }
            }) { Text("Відкрити GitHub") }
        },
        dismissButton = {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("monosync", body)); onDismiss()
            }) { Text("Скопіювати") }
        },
    )
}
