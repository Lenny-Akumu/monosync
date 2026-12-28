package ua.monosync.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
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
    onBack: () -> Unit,
    onProvider: (String) -> Unit,
    onKey: (String?) -> Unit,
    onUrl: (String) -> Unit,
    onModel: (String) -> Unit,
    onParse: (Boolean) -> Unit,
    onChat: () -> Unit,
) {
    val provider = aiProvider(settings.aiProvider)
    var picking by rememberSaveable { mutableStateOf(false) }
    val done = @Composable { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }
    SubScreen("ШІ-помічник", onBack) {
        Hint("ШІ відповідає на питання про твої фінанси й розпізнає сповіщення банків, з якими не впорались правила. Вибери сервіс і встав свій ключ API. Запити оплачуються за тарифами сервісу.")
        if (connected) {
            Group {
                SettingRow(
                    Icons.Rounded.Forum, "Чат про фінанси", "Спитай про витрати, підписки чи куди йдуть гроші",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }, onClick = onChat,
                )
                GroupDivider()
                SettingRow(
                    Icons.Rounded.AutoAwesome, "Розпізнавати незнайомі сповіщення", "Текст сповіщення банку надсилається вибраному ШІ, якщо застосунок не зміг його прочитати",
                    trailing = { Switch(checked = settings.aiParse, onCheckedChange = onParse) },
                    onClick = { onParse(!settings.aiParse) },
                )
            }
        }
        SectionLabel("Сервіс")
        Group {
            // Servers on this device make no sense on a phone.
            (if (picking) AI_PROVIDERS.filter { !it.local } else listOf(provider)).forEachIndexed { i, p ->
                if (i > 0) GroupDivider()
                SettingRow(
                    null, p.title, if (!picking) "GPT, Gemini, Grok, DeepSeek та інші: натисни, щоб вибрати" else if (p.custom) "Будь-який сервіс, сумісний з OpenAI" else null,
                    trailing = { if (picking) { if (p.id == provider.id) done() } else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { if (picking && p.id != provider.id) onProvider(p.id); picking = !picking },
                )
            }
        }
        if (picking) return@SubScreen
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

private val suggestions = listOf(
    "Скільки я витратив цього місяця й на що?",
    "Порівняй цей місяць з минулим",
    "Які підписки можна прибрати?",
    "Де я можу зекономити?",
)

@Composable
fun ChatScreen(provider: String, lines: List<MainViewModel.ChatLine>, busy: Boolean, accounts: List<AccountEntity>, onAct: (AppAction) -> Unit, onBack: () -> Unit, onSend: (String) -> Unit, onReset: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val scheme = MaterialTheme.colorScheme
    val look = AnswerLook(scheme.onSurface, scheme.onSurfaceVariant, scheme.primary, scheme.surfaceContainerHigh, LocalMoneyColors.current.warning, MaterialTheme.typography.bodyLarge.fontFamily)
    val act by rememberUpdatedState(onAct)
    val hands = remember(accounts) {
        Hands(
            card = { name -> AppAction.find(accounts.filter { !it.hidden }, name) { it.name }?.let { a -> { m -> MiniCard(a, accounts, m) { act(AppAction(AppAction.Verb.OPERATIONS, "", account = a.name)) } } } },
            label = { a -> if (a.verb == AppAction.Verb.BUDGET) "${ua.monosync.i18n.tr("Ліміт")} · ${ua.monosync.i18n.tr(a.category!!)}: ${Money.formatShort(a.amount!!, a.currency ?: Currency.UAH)}" else ua.monosync.i18n.tr(a.label) },
            run = { act(it) },
        )
    }
    LaunchedEffect(lines.size, busy) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.size) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SubScreenBar("Чат про фінанси", onBack) }
            if (lines.isNotEmpty()) IconButton(onClick = onReset, enabled = !busy) { Icon(Icons.Rounded.Refresh, null) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lines.isEmpty()) item {
                Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Спитай що завгодно про свої гроші. ШІ бачить картки, операції, категорії й підписки в застосунку. Те, що він читає для відповіді, надсилається в сервіс $provider.", color = scheme.onSurfaceVariant)
                    suggestions.forEach { s ->
                        AssistChip(onClick = { onSend(ua.monosync.i18n.tr(s)) }, label = { Text(s) })
                    }
                }
            }
            items(lines) { l ->
                val rich = !l.mine && !l.error
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (l.mine) Arrangement.End else Arrangement.Start) {
                    Surface(
                        shape = RoundedCornerShape(if (rich) 26.dp else 20.dp),
                        color = when { l.error -> scheme.errorContainer; l.mine -> scheme.primaryContainer; else -> scheme.surfaceContainerLow },
                        modifier = if (rich) Modifier.widthIn(max = 620.dp).then(if (l.text.length < 40) Modifier else Modifier.fillMaxWidth()) else Modifier.widthIn(max = 320.dp),
                    ) {
                        SelectionContainer {
                            if (rich) RichAnswer(l.text, look, Modifier.padding(horizontal = 18.dp, vertical = 16.dp), hands)
                            else androidx.compose.material3.Text(l.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                    }
                }
            }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Думаю…", color = scheme.onSurfaceVariant)
                }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Питання…") }, maxLines = 4, shape = RoundedCornerShape(24.dp),
            )
            Spacer(Modifier.size(8.dp))
            FilledIconButton(onClick = { onSend(input); input = "" }, enabled = input.isNotBlank() && !busy) {
                Icon(Icons.AutoMirrored.Rounded.Send, null)
            }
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
