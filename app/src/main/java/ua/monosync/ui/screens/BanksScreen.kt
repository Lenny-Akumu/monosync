package ua.monosync.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import ua.monosync.core.UaBanks
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ua.monosync.data.AppSettings
import ua.monosync.data.DEFAULT_EB_REDIRECT
import ua.monosync.data.remote.EbAspsp
import ua.monosync.ui.Busy
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.dateTimeOf

/** Regional-indicator emoji flag for an ISO country code ("NO" -> 🇳🇴). */
fun flag(country: String): String =
    country.uppercase().filter { it in 'A'..'Z' }.take(2)
        .map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

data class Country(val code: String, val name: String)

val ebCountries = listOf(
    Country("NO", "Норвегія"), Country("SE", "Швеція"), Country("DK", "Данія"), Country("FI", "Фінляндія"),
    Country("DE", "Німеччина"), Country("PL", "Польща"), Country("CZ", "Чехія"), Country("SK", "Словаччина"),
    Country("LT", "Литва"), Country("LV", "Латвія"), Country("EE", "Естонія"), Country("NL", "Нідерланди"),
    Country("BE", "Бельгія"), Country("AT", "Австрія"), Country("FR", "Франція"), Country("ES", "Іспанія"),
    Country("PT", "Португалія"), Country("IT", "Італія"), Country("IE", "Ірландія"), Country("IS", "Ісландія"),
)

/** Banks offered in the picker; Enable Banking ones carry the exact ASPSP name the API expects. */
data class BankPreset(val key: String, val name: String, val country: String, val aspsp: String?, val note: String)

val bankPresets = listOf(
    BankPreset("mono", "Monobank", "UA", null, "Сповіщення та Monobank API"),
    BankPreset("skue", "Skue Sparebank", "NO", "Skue Sparebank", "Через Enable Banking і BankID"),
)

@Composable
fun BanksScreen(
    settings: AppSettings,
    monoConnected: Boolean,
    ebConnected: Boolean,
    onBack: () -> Unit,
    onMonoEnabled: (Boolean) -> Unit,
    onOpenMono: () -> Unit,
    onOpenEb: (BankPreset?) -> Unit,
    onOpenUa: (String) -> Unit,
    onUaBank: (String, Boolean) -> Unit,
    onAddApp: () -> Unit,
) {
    var europe by rememberSaveable { mutableStateOf(ebConnected) }
    SubScreen("Мої банки", onBack) {
        Hint("Увімкни банки, якими користуєшся. Операції записуються зі сповіщень їхніх застосунків, а історію можна підтягнути з файлу виписки.")
        SectionLabel("Україна")
        Group {
            SettingRow(
                null, "${flag("UA")}  Monobank",
                when {
                    !settings.monoEnabled -> "Вимкнено"
                    monoConnected -> "Сповіщення й API підключено"
                    else -> "Сповіщення. API можна додати"
                },
                trailing = { Switch(checked = settings.monoEnabled, onCheckedChange = onMonoEnabled) },
                onClick = { if (settings.monoEnabled) onOpenMono() else onMonoEnabled(true) },
            )
            UaBanks.all.forEach { b ->
                GroupDivider()
                val on = b.key in settings.uaBanks
                SettingRow(
                    null, "${flag("UA")}  ${b.name}",
                    if (on) "Сповіщення й імпорт виписки" else "Вимкнено",
                    trailing = { Switch(checked = on, onCheckedChange = { onUaBank(b.key, it) }) },
                    onClick = { if (on) onOpenUa(b.key) else onUaBank(b.key, true) },
                )
            }
            settings.customBanks.forEach { (pkg, name) ->
                GroupDivider()
                SettingRow(
                    Icons.Rounded.Apps, name, "Сповіщення застосунку",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { onOpenUa("app:$pkg") },
                )
            }
            GroupDivider()
            SettingRow(
                Icons.Rounded.Add, "Інший банк", "Вибери застосунок, який надсилає сповіщення про операції",
                trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                onClick = onAddApp,
            )
        }
        Spacer(Modifier.height(16.dp))
        Group {
            SettingRow(
                Icons.Rounded.Public, "Європейські банки",
                if (ebConnected) "${settings.eb.aspspName} підключено" else "Через Enable Banking і BankID",
                trailing = { Icon(if (europe) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null) },
                onClick = { europe = !europe },
            )
            if (europe) {
                val connectedName = settings.eb.aspspName.takeIf { ebConnected }
                bankPresets.filter { it.aspsp != null }.forEach { b ->
                    GroupDivider()
                    SettingRow(
                        null, "${flag(b.country)}  ${b.name}",
                        if (connectedName == b.aspsp) "Підключено" else b.note,
                        trailing = {
                            if (connectedName == b.aspsp) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                        },
                        onClick = { onOpenEb(b) },
                    )
                }
                GroupDivider()
                val other = connectedName != null && bankPresets.none { it.aspsp == connectedName }
                SettingRow(
                    null, if (other) "${flag(settings.eb.aspspCountry)}  $connectedName" else "Інший банк Європи",
                    if (other) "Підключено" else "Будь-який банк з каталогу Enable Banking",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { onOpenEb(null) },
                )
            }
        }
    }
}

/** One Ukrainian bank: how it works, statement import, recent pushes to check what got recognised. */
@Composable
fun UaBankScreen(
    source: String,
    name: String,
    pushes: List<ua.monosync.data.db.RawNotificationEntity>,
    listenerEnabled: Boolean,
    busy: Busy,
    onBack: () -> Unit,
    onGrantListener: () -> Unit,
    onImport: (Uri) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(onImport) }
    SubScreen(name, onBack, busy) {
        Hint("Покупки й поповнення записуються, щойно застосунок банку покаже сповіщення. Стару історію додай файлом: у застосунку банку вивантаж виписку в Excel (XLSX) або CSV і вибери її тут. Те, що вже прийшло сповіщеннями, не задвоїться.")
        if (!listenerEnabled) {
            Group { SettingRow(Icons.Rounded.Key, "Дозволити доступ до сповіщень", "Без нього операції не записуються", onClick = onGrantListener) }
            Spacer(Modifier.height(16.dp))
        }
        Group {
            SettingRow(
                Icons.Rounded.UploadFile, "Імпорт виписки", "XLSX або CSV з застосунку чи сайту банку",
                trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                onClick = { picker.launch(arrayOf("text/*", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/octet-stream")) },
            )
        }
        SectionLabel("Останні сповіщення")
        if (pushes.isEmpty()) {
            Hint("Тут з'являться сповіщення застосунку банку. Якщо якесь не розпізналось, натисни на нього, щоб скопіювати текст.")
        } else {
            Group {
                pushes.take(20).forEachIndexed { i, r ->
                    if (i > 0) GroupDivider()
                    val text = listOfNotNull(r.title, r.text).joinToString(" · ")
                    SettingRow(
                        if (r.transactionId != null) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.HelpOutline,
                        text.take(140),
                        (if (r.transactionId != null) "Записано" else "Не розпізнано, натисни, щоб скопіювати") + " · " + dateTimeOf(r.postedAt),
                        onClick = {
                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("monosync", text))
                        },
                    )
                }
            }
        }
        onRemove?.let {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("Прибрати банк") }
        }
    }
}

/** Apps that recently showed money amounts in notifications; one tap adds it as a bank. */
@Composable
fun AddBankAppDialog(apps: List<Pair<String, String>>, onPick: (String, String) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Інший банк") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (apps.isEmpty()) Text("Поки жоден застосунок не надсилав сповіщень із сумами. Зроби покупку чи переказ у своєму банку й відкрий цей список знову.")
                else {
                    Text("Застосунки, що нещодавно показували суми в сповіщеннях:", style = MaterialTheme.typography.bodySmall)
                    apps.forEach { (pkg, label) ->
                        TextButton(onClick = { onPick(pkg, label) }, modifier = Modifier.fillMaxWidth()) {
                            Text(label, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрити") } },
    )
}

@Composable
fun EbScreen(
    settings: AppSettings,
    preset: BankPreset?,
    hasKey: Boolean,
    connected: Boolean,
    running: Boolean,
    busy: Busy,
    aspsps: List<EbAspsp>,
    authUrl: String?,
    onBack: () -> Unit,
    onAppId: (String) -> Unit,
    onRedirect: (String) -> Unit,
    onImportKey: (String) -> Unit,
    onLoadAspsps: (String) -> Unit,
    onBank: (String, String) -> Unit,
    onLogin: (String, String) -> Unit,
    onAuthResult: (String) -> Unit,
    onCloseAuth: () -> Unit,
    onSync: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val eb = settings.eb
    var appId by rememberSaveable { mutableStateOf(eb.appId) }
    var redirect by rememberSaveable { mutableStateOf(eb.redirectUrl.ifBlank { DEFAULT_EB_REDIRECT }) }
    var manual by rememberSaveable { mutableStateOf("") }
    var pickCountry by rememberSaveable { mutableStateOf(false) }
    var pickBank by rememberSaveable { mutableStateOf(false) }
    var country by rememberSaveable { mutableStateOf(preset?.country ?: eb.aspspCountry.ifBlank { "NO" }) }

    val pickKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        if (text != null) onImportKey(text)
    }

    val bankName = preset?.aspsp ?: eb.aspspName
    val title = preset?.name ?: "Банк Європи"

    SubScreen(title, onBack, busy) {
        if (connected && eb.aspspName.isNotBlank()) {
            Group {
                SettingRow(
                    null, "${flag(eb.aspspCountry)}  ${eb.aspspName}",
                    when {
                        eb.lastError != null -> "Помилка: ${eb.lastError}"
                        eb.lastSync > 0 -> "Синхронізовано ${dateTimeOf(eb.lastSync)}"
                        else -> "Підключено, перша синхронізація триває"
                    },
                )
                GroupDivider()
                SettingRow(
                    Icons.Rounded.Sync, "Синхронізувати зараз",
                    if (eb.validUntil > 0) "Доступ діє до ${dateTimeOf(eb.validUntil)}" else "Баланси й нові операції",
                    trailing = { if (running) CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.5.dp) },
                    onClick = onSync,
                )
                GroupDivider()
                SettingRow(
                    Icons.Rounded.Link, "Увійти ще раз", "Якщо доступ закінчився або хочеш додати рахунки",
                    onClick = { onLogin(eb.aspspName, eb.aspspCountry) },
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) { Text("Відключити банк") }
            Spacer(Modifier.height(8.dp))
        } else {
            Hint(
                "Банк підключається через Enable Banking: це ліцензований сервіс open banking. " +
                    "Потрібен власний безкоштовний акаунт на enablebanking.com з застосунком і прив'язаними рахунками. Покрокову інструкцію дасть той, хто поділився з тобою monosync."
            )
        }

        SectionLabel("1. Ключ Enable Banking")
        Group {
            SettingRow(
                Icons.AutoMirrored.Rounded.OpenInNew, "Відкрити Control Panel", "enablebanking.com → API applications",
                onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://enablebanking.com/cp/applications"))) } },
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = appId,
            onValueChange = { appId = it; onAppId(it) },
            label = { Text("Application ID") },
            placeholder = { Text("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Group {
            SettingRow(
                Icons.Rounded.Key, if (hasKey) "Ключ .pem завантажено" else "Вибрати файл ключа .pem",
                if (hasKey) "Зберігається зашифрованим лише на цьому телефоні" else "Файл, що завантажився при створенні застосунку",
                trailing = { if (hasKey) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { pickKey.launch(arrayOf("*/*")) },
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = redirect,
            onValueChange = { redirect = it; onRedirect(it) },
            label = { Text("Redirect URL (як у Control Panel)") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        SectionLabel("2. Банк")
        Group {
            if (preset != null) {
                SettingRow(null, "${flag(preset.country)}  ${preset.name}", "Країна: ${ebCountries.firstOrNull { it.code == preset.country }?.name ?: preset.country}")
            } else {
                SettingRow(
                    null, "${flag(country)}  ${ebCountries.firstOrNull { it.code == country }?.name ?: country}", "Країна",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { pickCountry = true },
                )
                GroupDivider()
                SettingRow(
                    null, eb.aspspName.takeIf { eb.aspspCountry == country && it.isNotBlank() } ?: "Вибрати банк",
                    if (hasKey && appId.isNotBlank()) "Список банків з Enable Banking" else "Спершу встав Application ID і ключ",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = {
                        if (hasKey && appId.isNotBlank()) {
                            onLoadAspsps(country)
                            pickBank = true
                        }
                    },
                )
            }
        }

        SectionLabel("3. Вхід через BankID")
        Button(
            onClick = {
                if (preset?.aspsp != null) onLogin(preset.aspsp, preset.country) else onLogin(eb.aspspName, eb.aspspCountry.ifBlank { country })
            },
            enabled = hasKey && appId.isNotBlank() && bankName.isNotBlank() && busy is Busy.Idle,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (connected) "Увійти в банк ще раз" else "Увійти в банк") }
        Text(
            "Відкриється сторінка банку. Після входу через BankID ти повернешся в monosync автоматично.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text("Якщо після входу відкрилась сторінка з помилкою 404, скопіюй її адресу й встав сюди:", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = manual,
            onValueChange = { manual = it },
            label = { Text("Адреса сторінки після входу") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                TextButton(onClick = { onAuthResult(manual); manual = "" }, enabled = manual.contains("code=")) { Text("OK") }
            },
        )
    }

    if (pickCountry) {
        SelectDialog(
            "Країна", ebCountries, ebCountries.firstOrNull { it.code == country }, { "${flag(it.code)}  ${it.name}" },
            { country = it.code }, { pickCountry = false },
        )
    }
    if (pickBank) {
        SelectDialog(
            "Банк", aspsps, aspsps.firstOrNull { it.name == eb.aspspName }, { it.name },
            { onBank(it.name, it.country) }, { pickBank = false },
        )
    }
    authUrl?.let { url -> BankLoginDialog(url, redirect, onResult = onAuthResult, onClose = onCloseAuth) }
}

/** Bank login inside the app: the redirect back to us is caught here, so the redirect page never has to exist. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BankLoginDialog(url: String, redirect: String, onResult: (String) -> Unit, onClose: () -> Unit) {
    var loading by remember { mutableStateOf(true) }
    val target = redirect.trimEnd('/')
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрити") }
                    Text("Вхід у банк", style = TextStyle(fontSize = 18.sp), modifier = Modifier.weight(1f))
                    if (loading) CircularProgressIndicator(Modifier.padding(end = 12.dp).height(20.dp), strokeWidth = 2.dp)
                }
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            var handled = false
                            val deliver: (String) -> Unit = { link -> if (!handled) { handled = true; onResult(link) } }
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                webViewClient = object : WebViewClient() {
                                    private fun handle(view: WebView, link: String): Boolean {
                                        val u = Uri.parse(link)
                                        val t = Uri.parse(target)
                                        val sameTarget = target.isNotBlank() && u.scheme == t.scheme && u.host == t.host &&
                                            (u.path ?: "").trimEnd('/') == (t.path ?: "").trimEnd('/')
                                        if (sameTarget && (link.contains("code=") || link.contains("error="))) {
                                            deliver(link)
                                            return true
                                        }
                                        val scheme = Uri.parse(link).scheme?.lowercase()
                                        if (scheme != "http" && scheme != "https") {
                                            runCatching {
                                                val intent = if (scheme == "intent") Intent.parseUri(link, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(link))
                                                intent.addCategory(Intent.CATEGORY_BROWSABLE)
                                                intent.component = null
                                                intent.selector = null
                                                view.context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                            return true
                                        }
                                        return false
                                    }

                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                        handle(view, request.url.toString())

                                    override fun onPageStarted(view: WebView, link: String, favicon: Bitmap?) {
                                        loading = true
                                        if (link.trimEnd('/').startsWith(target) && link.contains("code=")) {
                                            view.stopLoading()
                                            deliver(link)
                                        }
                                    }

                                    override fun onPageFinished(view: WebView, link: String) {
                                        loading = false
                                    }
                                }
                                loadUrl(url)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Suppress("unused")
private val arrangement = Arrangement.spacedBy(0.dp)
