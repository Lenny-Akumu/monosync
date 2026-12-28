package ua.monosync.ui.screens

import android.accounts.AccountManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ua.monosync.core.sync.DriveKey
import ua.monosync.data.GoogleDoor
import ua.monosync.data.PcStatus
import ua.monosync.ui.MainViewModel.DriveDoor
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

internal fun whenSynced(at: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))

@Composable
fun DriveScreen(
    drive: DriveKey?, status: PcStatus, door: DriveDoor, paired: Boolean, onBack: () -> Unit,
    onAccount: (String) -> Unit, onAsked: () -> Unit, onAnswer: (android.content.Intent?) -> Unit,
    onSync: () -> Unit, onLeave: () -> Unit, onFromPc: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let(onAccount)
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { onAnswer(it.data) }
    LaunchedEffect(door.ask) { door.ask?.let { onAsked(); consent.launch(IntentSenderRequest.Builder(it.intentSender).build()) } }
    fun enter() = choose.launch(GoogleDoor.chooser())
    val busy = door.busy || status.busy
    val error = door.error ?: status.error.takeIf { drive != null }

    SubScreen("Google Drive", onBack) {
        Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(72.dp).background(if (error != null) scheme.errorContainer else scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(
                        if (error != null) Icons.Rounded.CloudOff else if (drive != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload, null, Modifier.size(36.dp),
                        tint = if (error != null) scheme.onErrorContainer else scheme.onPrimaryContainer,
                    )
                }
                Text(
                    if (drive == null) "Копія даних у Google Drive" else drive.who.ifBlank { "Під'єднано" },
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    when {
                        busy -> if (drive == null) "Входжу в Google…" else "Синхронізую…"
                        error != null -> error
                        drive == null -> "Вибери акаунт Google, а далі все працює саме"
                        status.at > 0 -> "Остання копія: ${whenSynced(status.at)}"
                        else -> "Ще не синхронізовано"
                    },
                    style = MaterialTheme.typography.bodyMedium, color = if (error != null && !busy) scheme.error else scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                if (drive == null || (error != null && !busy)) Button(onClick = ::enter, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp)) {
                    Text(if (drive == null) "Увійти через Google" else "Увійти знову")
                } else Button(onClick = onSync, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp)) { Text("Зберегти копію зараз") }
            }
        }
        if (door.error != null) Setup()
        SectionLabel("Як це працює")
        Group {
            SettingRow(Icons.Rounded.Sync, "Зберігається саме", "Зміни йдуть у Drive одразу, а нові з інших пристроїв приходять, поки застосунок відкритий, і приблизно раз на 15 хвилин у фоні")
            GroupDivider()
            SettingRow(Icons.Rounded.Restore, "Новий телефон", "Увійди в той самий акаунт, і операції, картки, категорії, бюджети й підписки повернуться")
            GroupDivider()
            SettingRow(Icons.Rounded.Computer, "Разом із ПК", "Увійди в той самий акаунт на комп'ютері, і дані стануть спільними навіть у різних мережах")
            GroupDivider()
            SettingRow(Icons.Rounded.Lock, "Лише папка monosync", "Застосунок не бачить інших файлів на твоєму Drive. Токени банку, Notion та ШІ туди не потрапляють")
        }
        if (drive != null) {
            SectionLabel("Акаунт")
            Group {
                SettingRow(Icons.Rounded.SwitchAccount, "Змінити акаунт", onClick = if (busy) null else ::enter)
                GroupDivider()
                SettingRow(Icons.AutoMirrored.Rounded.Logout, "Від'єднати Google Drive", "Лише на цьому телефоні, дані залишаться", onClick = onLeave)
            }
        } else if (paired) TextButton(onClick = onFromPc, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Взяти вхід з ПК") }
    }
}

/** What the owner of the Google Cloud project has to enter there once. */
@Composable
private fun Setup() {
    val context = LocalContext.current
    val clip = LocalClipboardManager.current
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) { Text("Google не пускає? Як виправити") }
    if (!open) return
    Hint("У Google Cloud, у тому ж проєкті, що й для ПК, створи клієнт типу Android і встав туди ці два рядки. Натисни на рядок, щоб скопіювати. Робиться один раз.")
    Group(Modifier.padding(top = 8.dp)) {
        listOf("Package name" to context.packageName, "SHA-1" to fingerprint(context)).forEachIndexed { i, (name, value) ->
            if (i > 0) GroupDivider()
            SettingRow(Icons.Rounded.ContentCopy, name, value, onClick = { clip.setText(AnnotatedString(value)) })
        }
    }
}

@Suppress("DEPRECATION")
private fun fingerprint(context: Context): String = runCatching {
    val pm = context.packageManager
    val cert = if (Build.VERSION.SDK_INT >= 28) pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!.apkContentsSigners[0]
    else pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures!![0]
    MessageDigest.getInstance("SHA-1").digest(cert.toByteArray()).joinToString(":") { "%02X".format(it) }
}.getOrDefault("—")
