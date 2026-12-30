package ua.monosync.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import ua.monosync.ai.ReceiptPhoto
import ua.monosync.ai.Voice
import ua.monosync.ai.rememberVoice
import ua.monosync.common.Arrive
import ua.monosync.common.ChatBar
import ua.monosync.common.ChatDesk
import ua.monosync.common.ChatList
import ua.monosync.common.ChatStart
import ua.monosync.common.FileChip
import ua.monosync.common.PlanCard
import ua.monosync.common.Thinking
import ua.monosync.common.doubtText
import ua.monosync.core.ai.AiFile
import ua.monosync.core.ai.ChatLine
import androidx.compose.foundation.clickable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import ua.monosync.common.Hands
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.ai.AppAction
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.available
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ua.monosync.common.AnswerLook
import ua.monosync.common.RichAnswer
import ua.monosync.common.YearAnswer
import ua.monosync.ui.LocalInsights
import ua.monosync.core.ai.AI_PROVIDERS
import ua.monosync.ui.theme.LocalMoneyColors
import ua.monosync.core.ai.CLAUDE_MODELS
import ua.monosync.core.ai.aiProvider
import ua.monosync.data.AppSettings
import ua.monosync.ui.MainViewModel
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text

@Composable
fun AiScreen(
    settings: AppSettings,
    connected: Boolean,
    hasKey: Boolean,
    models: MainViewModel.AiModels,
    phone: ua.monosync.ai.device.PhoneAi,
    onBack: () -> Unit,
    onProvider: (String) -> Unit,
    onKey: (String?) -> Unit,
    onUrl: (String) -> Unit,
    onModel: (String) -> Unit,
    onParse: (Boolean) -> Unit,
    onSort: (Boolean) -> Unit,
    onChat: () -> Unit,
) {
    val provider = aiProvider(settings.aiProvider)
    var picking by rememberSaveable { mutableStateOf(false) }
    val done = @Composable { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }
    val features = @Composable {
        if (connected) {
            Group {
                SettingRow(
                    Icons.Rounded.Forum, "Чат про фінанси", "Спитай про витрати, підписки чи куди йдуть гроші",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }, onClick = onChat,
                )
                GroupDivider()
                SettingRow(
                    Icons.Rounded.AutoAwesome, "Розпізнавати незнайомі сповіщення", if (provider.device) "Сповіщення банку, яке застосунок не зміг прочитати, розбирає ШІ на телефоні" else "Текст сповіщення банку й назви твоїх карток надсилаються вибраному ШІ, якщо застосунок не зміг його прочитати",
                    trailing = { Switch(checked = settings.aiParse, onCheckedChange = onParse) },
                    onClick = { onParse(!settings.aiParse) },
                )
                GroupDivider()
                SettingRow(
                    Icons.Rounded.Category, "Розкладати по моїх категоріях", if (provider.device) "ШІ на телефоні вивчає створені тобою категорії й пропонує їх для схожих магазинів" else "ШІ вивчає створені тобою категорії й пропонує їх для схожих магазинів. Надсилаються назви магазинів, їхні типи й товари з чеків, без сум і рахунків",
                    trailing = { Switch(checked = settings.aiSort, onCheckedChange = onSort) },
                    onClick = { onSort(!settings.aiSort) },
                )
            }
        }
    }
    SubScreen("ШІ-помічник", onBack) {
        Hint(
            if (provider.device) "ШІ відповідає на питання про твої фінанси, читає чеки й розпізнає сповіщення банків, з якими не впорались правила."
            else "ШІ відповідає на питання про твої фінанси й розпізнає сповіщення банків, з якими не впорались правила. Вибери сервіс і встав свій ключ API. Запити оплачуються за тарифами сервісу.",
        )
        if (!provider.device) features()
        SectionLabel("Сервіс")
        Group {
            // Servers on this device make no sense on a phone.
            (if (picking) AI_PROVIDERS.filter { !it.local } else listOf(provider)).forEachIndexed { i, p ->
                if (i > 0) GroupDivider()
                SettingRow(
                    null, p.title, if (p.device) PHONE_AI_PROMISE else if (!picking) "GPT, Gemini, Grok, DeepSeek та інші: натисни, щоб вибрати" else if (p.custom) "Будь-який сервіс, сумісний з OpenAI" else null,
                    trailing = { if (picking) { if (p.id == provider.id) done() } else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { if (picking && p.id != provider.id) onProvider(p.id); picking = !picking },
                )
            }
        }
        if (picking) return@SubScreen
        if (provider.device) { PhoneAiCard(phone); features(); return@SubScreen }
        key(provider.id) {
            if (provider.custom) {
                var url by rememberSaveable { mutableStateOf(settings.aiUrl) }
                SectionLabel("Адреса сервісу")
                Field(url, { url = it }, "https://…/v1")
                Button(onClick = { onUrl(url) }, enabled = url.isNotBlank() && url != settings.aiUrl) { Text("Зберегти") }
            }
            var secret by remember { mutableStateOf("") }
            SectionLabel(if (hasKey) "Ключ підключено" else "Ключ API")
            Field(secret, { secret = it }, if (hasKey) "••••••••" else "Встав ключ", hidden = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onKey(secret); secret = "" }, enabled = secret.isNotBlank()) { Text(if (hasKey) "Замінити ключ" else "Підключити") }
                if (hasKey) OutlinedButton(onClick = { onKey(null) }) { Text("Відключити") }
                else provider.keyUrl?.let { link ->
                    val uri = LocalUriHandler.current
                    OutlinedButton(onClick = { runCatching { uri.openUri(link) } }) { Text("Де взяти ключ") }
                }
            }
            if (hasKey || provider.custom && settings.aiUrl.isNotBlank()) {
                SectionLabel("Модель")
                if (provider.id == "claude") Group {
                    CLAUDE_MODELS.forEachIndexed { i, (id, label) ->
                        if (i > 0) GroupDivider()
                        SettingRow(
                            null, label,
                            when (i) { 0 -> "Найрозумніша"; 1 -> "Удвічі дешевша"; else -> "Найдешевша, для простих питань" },
                            trailing = { if (settings.aiModel == id) done() },
                            onClick = { onModel(id) },
                        )
                    }
                } else ModelPicker(settings.aiModel, models, onModel)
            }
        }
    }
}

@Composable
private fun Field(value: String, onValue: (String) -> Unit, hint: String, hidden: Boolean = false) = OutlinedTextField(
    value = value, onValueChange = onValue, singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    placeholder = { Text(hint) }, visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
)

@Composable
private fun ModelPicker(current: String, models: MainViewModel.AiModels, onModel: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    if (current.isNotBlank()) Group { SettingRow(null, current, "Вибрана модель", trailing = { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }) }
    Spacer(Modifier.height(8.dp))
    Field(query, { query = it }, "Знайти модель або вписати назву")
    when {
        models.loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        models.error != null -> Text(models.error, color = MaterialTheme.colorScheme.error)
    }
    val shown = models.list.filter { it != current && it.contains(q, ignoreCase = true) }
    val own = q.isNotEmpty() && q != current && q !in models.list
    if (shown.isNotEmpty() || own) Group {
        if (own) SettingRow(null, q, "Використати цю назву", onClick = { onModel(q); query = "" })
        shown.take(30).forEachIndexed { i, id ->
            if (i > 0 || own) GroupDivider()
            SettingRow(null, id, onClick = { onModel(id); query = "" })
        }
    }
    if (shown.size > 30) Text("Показано 30 з ${shown.size}, звузь пошук", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val photo: (ByteArray) -> androidx.compose.ui.graphics.ImageBitmap? = { b ->
    val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
    android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, o)?.asImageBitmap()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(provider: String, desk: ChatDesk, accounts: List<AccountEntity>, onAct: (AppAction) -> Unit, onBack: () -> Unit, onFiles: (List<Uri>) -> Unit, onSay: (String) -> Unit, onSetup: () -> Unit) {
    val list = remember(desk.id) { LazyListState(desk.lines.size) }
    val scheme = MaterialTheme.colorScheme
    val look = AnswerLook(
        scheme.onSurface, scheme.onSurfaceVariant, scheme.primary, scheme.surfaceContainerHigh, LocalMoneyColors.current.warning, MaterialTheme.typography.bodyLarge.fontFamily,
        ua.monosync.i18n.L10n.locale, ua.monosync.i18n.L10n::tr,
    )
    val act by rememberUpdatedState(onAct)
    val hands = remember(accounts) {
        Hands(
            card = { name -> AppAction.find(accounts.filter { !it.hidden }, name) { it.name }?.let { a -> { m -> MiniCard(a, accounts, m) { act(AppAction(AppAction.Verb.OPERATIONS, "", account = a.name)) } } } },
            label = { a -> if (a.verb == AppAction.Verb.BUDGET) "${ua.monosync.i18n.tr("Ліміт")} · ${ua.monosync.i18n.tr(a.category!!)}: ${Money.formatShort(a.amount!!, a.currency ?: Currency.UAH)}" else ua.monosync.i18n.tr(a.label) },
            run = { act(it) },
            year = { a -> LocalInsights.current?.data?.let { d -> YearAnswer(d.years, a.year, boardLook()) { act(a.copy(year = it)) } } },
        )
    }
    val known = remember(desk.id) { desk.lines.size }
    val focus = remember { FocusRequester() }
    val keys = LocalSoftwareKeyboardController.current
    var chats by rememberSaveable { mutableStateOf(false) }
    val (voice, listen) = rememberVoice(desk, onSay)
    LaunchedEffect(Unit) { desk.load() }
    LaunchedEffect(desk.id, desk.lines.size, desk.busy) { if (desk.lines.size > known || desk.busy) list.animateScrollToItem(desk.lines.size) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, ua.monosync.i18n.tr("Назад")) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("Чат", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                androidx.compose.material3.Text(provider, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(onClick = onSetup) { Icon(Icons.Rounded.Tune, ua.monosync.i18n.tr("Налаштування ШІ")) }
            if (desk.lines.isNotEmpty()) IconButton(onClick = { desk.fresh() }) { Icon(Icons.Rounded.Add, ua.monosync.i18n.tr("Новий чат")) }
            IconButton(onClick = { keys?.hide(); chats = true }) { Icon(Icons.Rounded.Forum, ua.monosync.i18n.tr("Список чатів")) }
        }
        LazyColumn(Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 14.dp), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (desk.lines.isEmpty()) item { ChatStart(desk, look.copy(box = scheme.surfaceContainerLow), provider, Modifier.padding(top = 14.dp)) }
            itemsIndexed(desk.lines, key = { i, _ -> "${desk.id}/$i" }) { i, l -> Arrive(i >= known) { Bubble(desk, i, l, look, hands) { focus.requestFocus(); keys?.show() } } }
            if (desk.busy) item("busy") { Thinking(look.copy(box = scheme.surfaceContainerLow)) }
            item("end") { Spacer(Modifier.height(4.dp)) }
        }
        AttachBar(desk, look, voice, listen, onFiles, onSay, Modifier.widthIn(max = 760.dp).padding(horizontal = 12.dp, vertical = 10.dp), Modifier.focusRequester(focus))
    }
    if (chats) ModalBottomSheet(onDismissRequest = { chats = false }) {
        ChatList(desk, look, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { chats = false }
    }
}

@Composable
private fun AttachBar(desk: ChatDesk, look: AnswerLook, voice: Voice, listen: () -> Unit, onFiles: (List<Uri>) -> Unit, onSay: (String) -> Unit, modifier: Modifier, field: Modifier) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) shot?.let { onFiles(listOf(Uri.parse(it))) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(AiFile.MAX_FILES)) { if (it.isNotEmpty()) onFiles(it) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) onFiles(it.take(AiFile.MAX_FILES)) }
    fun snap() {
        val uri = ReceiptPhoto.newFile(context)
        shot = uri.toString()
        runCatching { camera.launch(uri) }.onFailure { onSay("На телефоні немає застосунку камери") }
    }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) snap() else onSay("Дозволь доступ до камери, щоб зробити фото") }
    ChatBar(
        desk, look, "Напиши або скажи…", voice.state, voice.level, photo, onClip = { menu = true }, onMic = listen, modifier = modifier, field = field,
    ) {
        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(20.dp)) {
            DropdownMenuItem({ Text("Камера") }, {
                menu = false
                if (context.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) snap() else allow.launch(android.Manifest.permission.CAMERA)
            }, leadingIcon = { Icon(Icons.Rounded.PhotoCamera, null) })
            DropdownMenuItem({ Text("Галерея") }, { menu = false; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, null) })
            DropdownMenuItem({ Text("Файл") }, { menu = false; runCatching { files.launch(arrayOf("*/*")) } }, leadingIcon = { Icon(Icons.Rounded.Description, null) })
        }
    }
}

@Composable
private fun Bubble(desk: ChatDesk, i: Int, l: ChatLine, look: AnswerLook, hands: Hands, focus: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (l.mine || l.error) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), if (l.mine) Alignment.End else Alignment.Start) {
        l.files.forEachIndexed { n, f -> FileChip(f, l.photos.getOrNull(n).takeIf { l.files.size == l.photos.size }, look, photo) }
        if (l.text.isNotEmpty()) Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, if (l.mine) 6.dp else 20.dp, if (l.mine) 20.dp else 6.dp), modifier = Modifier.widthIn(max = 320.dp),
            color = if (l.error) scheme.errorContainer else scheme.primaryContainer,
        ) { SelectionContainer { androidx.compose.material3.Text(if (l.error) ua.monosync.i18n.tr(l.text) else l.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) } }
    } else Column(Modifier.widthIn(max = 620.dp), Arrangement.spacedBy(10.dp)) {
        if (l.text.isNotEmpty()) Surface(shape = RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp), color = scheme.surfaceContainerLow, modifier = if (l.text.length < 40) Modifier else Modifier.fillMaxWidth()) {
            SelectionContainer { RichAnswer(l.text, look, Modifier.padding(horizontal = 18.dp, vertical = 16.dp), hands) }
        }
        l.plan?.let { p ->
            PlanCard(
                p, look.copy(box = scheme.surfaceContainerLow), desk.fixing == i, desk.canUndo(i), { desk.confirm(i) }, { desk.decline(i) }, { desk.back(i) },
                { d -> desk.draft = ua.monosync.i18n.tr(doubtText(d)); focus() }, { desk.leaveIt() }, Modifier.widthIn(max = 520.dp),
            )
        }
    }
}

@Composable
private fun MiniCard(a: AccountEntity, all: List<AccountEntity>, modifier: Modifier, onClick: () -> Unit) =
    CardFace(a, all, RoundedCornerShape(16.dp), modifier.clickable(onClick = onClick)) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text(a.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Text((if (a.isJar) a.balance else a.available)?.let { Money.formatShort(it, a.cur) } ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
