package ua.monosync.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ua.monosync.core.sync.DriveKey
import ua.monosync.core.sync.Pairing
import ua.monosync.data.PcStatus
import ua.monosync.i18n.tr
import ua.monosync.ui.Busy
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text
import java.text.DateFormat
import java.util.Date

@Composable
fun PcScreen(
    pairing: Pairing?, status: PcStatus, onBack: () -> Unit, onPair: (Pairing) -> Unit, onSync: () -> Unit, onUnpair: () -> Unit,
    drive: DriveKey? = null, driveStatus: PcStatus = PcStatus(), onDrive: () -> Unit = {}, onDriveOff: () -> Unit = {},
) {
    var typing by rememberSaveable { mutableStateOf(false) }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.let { text -> Pairing.parse(text).let { p -> wrong = p == null; if (p != null) onPair(p) } }
    }
    fun open() {
        wrong = false
        scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false).setOrientationLocked(false).setPrompt(tr("Наведи на код у monosync на ПК")))
    }
    SubScreen("Синхронізація з ПК", onBack, if (status.busy) Busy.Working("") else Busy.Idle) {
        if (pairing == null) {
            Hint("Операції, готівка, картки, категорії, бюджети й підписки стануть спільними з monosync на комп'ютері. Дані йдуть напряму через твій Wi-Fi і шифруються, жодних сторонніх серверів.")
            SectionLabel("Як під'єднати")
            Group {
                SettingRow(Icons.Rounded.Computer, "1. Відкрий monosync на ПК", "Налаштування → Телефон → Під'єднати телефон")
                GroupDivider()
                SettingRow(Icons.Rounded.QrCodeScanner, "2. Відскануй код", "Телефон і комп'ютер мають бути в одній мережі Wi-Fi")
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = ::open, modifier = Modifier.weight(1f)) { Text("Сканувати код") }
                OutlinedButton(onClick = { wrong = false; typing = true }, modifier = Modifier.weight(1f)) { Text("Вставити код") }
            }
            if (wrong) Text("Це не код monosync", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
        } else {
            Group {
                SettingRow(
                    Icons.Rounded.Computer, pairing.name.ifBlank { "ПК" },
                    when {
                        status.busy -> "Синхронізую…"
                        status.error != null -> status.error
                        status.at > 0 -> "Синхронізовано " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(status.at))
                        else -> "Ще не синхронізовано"
                    },
                    trailing = {
                        if (status.error != null) Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error)
                        else if (status.at > 0) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    },
                )
                GroupDivider()
                SettingRow(Icons.Rounded.Sync, "Синхронізувати зараз", "Сама синхронізація йде, поки застосунок відкритий і ПК увімкнений", onClick = onSync)
                GroupDivider()
                SettingRow(Icons.Rounded.LinkOff, "Від'єднати ПК", "Дані залишаться на обох пристроях", onClick = onUnpair)
            }
            Hint("Якщо ту саму операцію змінено на обох пристроях, залишиться зміна з телефона.")
        }
        SectionLabel("Google Drive")
        Group {
            if (drive == null) SettingRow(
                Icons.Rounded.CloudQueue, "Не під'єднано",
                if (pairing == null) "Під'єднай Google Drive у налаштуваннях на ПК, а тоді відскануй код: доступ перейде сам" else "Під'єднай Google Drive у налаштуваннях на ПК і натисни тут",
                onClick = if (pairing == null) null else onDrive,
            ) else {
                SettingRow(
                    Icons.Rounded.CloudDone, drive.who.ifBlank { "Під'єднано" },
                    when {
                        driveStatus.busy -> "Синхронізую…"
                        driveStatus.error != null -> driveStatus.error
                        driveStatus.at > 0 -> "Синхронізовано ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(driveStatus.at))}"
                        else -> "Ще не синхронізовано"
                    },
                    trailing = { if (driveStatus.error != null) Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error) },
                )
                GroupDivider()
                SettingRow(Icons.Rounded.Sync, "Синхронізувати зараз", "Зміни йдуть у Drive одразу, а нові з інших пристроїв приходять, поки застосунок відкритий, і приблизно раз на 15 хвилин у фоні", onClick = onDrive)
                GroupDivider()
                SettingRow(Icons.Rounded.LinkOff, "Від'єднати Google Drive", "Лише на цьому телефоні, дані залишаться", onClick = onDriveOff)
            }
        }
    }
    if (typing) {
        var text by rememberSaveable { mutableStateOf("") }
        val parsed = Pairing.parse(text)
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text("Код з ПК") },
            text = { OutlinedTextField(text, { text = it }, placeholder = { Text("monosync:1?…") }, isError = text.isNotBlank() && parsed == null, maxLines = 4, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { parsed?.let(onPair); typing = false }, enabled = parsed != null) { Text("Під'єднати") } },
            dismissButton = { TextButton(onClick = { typing = false }) { Text("Скасувати") } },
        )
    }
}
