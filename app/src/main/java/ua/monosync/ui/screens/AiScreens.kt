package ua.monosync.ui.screens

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ua.monosync.data.AI_MODELS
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
    onBack: () -> Unit,
    onKey: (String?) -> Unit,
    onModel: (String) -> Unit,
    onParse: (Boolean) -> Unit,
    onChat: () -> Unit,
) {
    var key by rememberSaveable { mutableStateOf("") }
    SubScreen("ШІ-помічник", onBack) {
        Hint("Claude відповідає на питання про твої фінанси й розпізнає сповіщення банків, з якими не впорались правила. Потрібен власний ключ Claude API: створи його на console.anthropic.com у розділі API Keys. Запити оплачуються з твого рахунку Anthropic.")
        if (connected) {
            Group {
                SettingRow(
                    Icons.Rounded.Forum, "Чат про фінанси", "Спитай про витрати, підписки чи куди йдуть гроші",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }, onClick = onChat,
                )
                GroupDivider()
                SettingRow(
                    Icons.Rounded.AutoAwesome, "Розпізнавати незнайомі сповіщення", "Текст сповіщення банку надсилається в Claude, якщо застосунок не зміг його прочитати",
                    trailing = { Switch(checked = settings.aiParse, onCheckedChange = onParse) },
                    onClick = { onParse(!settings.aiParse) },
                )
            }
            SectionLabel("Модель")
            Group {
                AI_MODELS.forEachIndexed { i, (id, label) ->
                    if (i > 0) GroupDivider()
                    SettingRow(
                        null, label,
                        when (i) { 0 -> "Найрозумніша"; 1 -> "Удвічі дешевша"; else -> "Найдешевша, для простих питань" },
                        trailing = { if (settings.aiModel == id) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { onModel(id) },
                    )
                }
            }
        }
        SectionLabel(if (connected) "Ключ підключено" else "Ключ Claude API")
        OutlinedTextField(
            value = key, onValueChange = { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("sk-ant-…") }, visualTransformation = PasswordVisualTransformation(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Button(onClick = { onKey(key); key = "" }, enabled = key.isNotBlank()) { Text(if (connected) "Замінити ключ" else "Підключити") }
            if (connected) androidx.compose.material3.OutlinedButton(onClick = { onKey(null) }) { Text("Відключити") }
        }
    }
}

private val suggestions = listOf(
    "Скільки я витратив цього місяця й на що?",
    "Порівняй цей місяць з минулим",
    "Які підписки можна прибрати?",
    "Де я можу зекономити?",
)

@Composable
fun ChatScreen(lines: List<MainViewModel.ChatLine>, busy: Boolean, onBack: () -> Unit, onSend: (String) -> Unit, onReset: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(lines.size, busy) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.size) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SubScreenBar("Чат про фінанси", onBack) }
            if (lines.isNotEmpty()) IconButton(onClick = onReset, enabled = !busy) { Icon(Icons.Rounded.Refresh, null) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lines.isEmpty()) item {
                Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Спитай що завгодно про свої гроші. ШІ бачить картки, операції, категорії й підписки в застосунку. Те, що він читає для відповіді, надсилається в Claude.", color = scheme.onSurfaceVariant)
                    suggestions.forEach { s ->
                        AssistChip(onClick = { onSend(ua.monosync.i18n.tr(s)) }, label = { Text(s) })
                    }
                }
            }
            items(lines) { l ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (l.mine) Arrangement.End else Arrangement.Start) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = when { l.error -> scheme.errorContainer; l.mine -> scheme.primaryContainer; else -> scheme.surfaceContainerHigh },
                        modifier = Modifier.widthIn(max = 320.dp),
                    ) {
                        SelectionContainer { androidx.compose.material3.Text(l.text.replace("**", ""), Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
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
