package ua.monosync.guard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.core.Pass
import ua.monosync.ui.components.Text

@Composable
private fun Secret(value: String, onValue: (String) -> Unit, label: String, pin: Boolean, onDone: () -> Unit, error: Boolean = false, modifier: Modifier = Modifier) = OutlinedTextField(
    value, { v -> onValue(if (pin) v.filter { it in '0'..'9' }.take(Pass.MAX_PIN) else v.take(Pass.MAX_WORD)) }, modifier,
    label = { Text(label) }, singleLine = true, isError = error, visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = if (pin) KeyboardType.NumberPassword else KeyboardType.Password, imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { onDone() }),
)

/** Sets, changes or removes the user's own code; setting it turns the lock on. */
@Composable
internal fun NewPassDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf(Guard.pass?.let(Pass::isPin) ?: true) }
    var one by remember { mutableStateOf("") }
    var two by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ready = Pass.fits(one, pin) && one == two && !busy
    fun save() {
        if (!ready) return
        busy = true
        scope.launch {
            Guard.keepPass(withContext(Dispatchers.Default) { Pass.make(one, pin) })
            Guard.set(true)
            onClose()
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Свій PIN або пароль") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true to "PIN", false to "Пароль").forEach { (id, t) -> FilterChip(pin == id, { if (pin != id) { pin = id; one = ""; two = "" } }, { Text(t) }) }
                }
                Secret(one, { one = it }, if (pin) "PIN, 4–8 цифр" else "Пароль, від 4 символів", pin, {})
                Secret(two, { two = it }, "Ще раз", pin, ::save, error = two.isNotEmpty() && !one.startsWith(two))
                if (Guard.pass != null) Text("Прибереш код, і замок вимкнеться разом із відбитком", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (Guard.possible(context)) "Забудеш код, зайдеш відбитком або кодом телефона й поставиш новий" else "На телефоні немає блокування екрана, тож без цього коду не зайти. Запам'ятай його",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(::save, enabled = ready) { Text("Зберегти") } },
        dismissButton = {
            Row {
                if (Guard.pass != null) TextButton({ Guard.keepPass(null); Guard.set(false); onClose() }) { Text("Прибрати код") }
                TextButton(onClose) { Text("Скасувати") }
            }
        },
    )
}

@Composable
internal fun AskPassDialog(owner: () -> Unit, onOk: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pin = Guard.pass?.let(Pass::isPin) ?: true
    val focus = remember { FocusRequester() }
    var typed by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(Guard.waitMs()) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(left > 0) { while (left > 0) { delay(250); left = Guard.waitMs() } }
    fun submit() {
        if (busy || typed.isEmpty() || left > 0) return
        busy = true
        scope.launch {
            if (withContext(Dispatchers.Default) { Guard.matches(typed) }) onOk() else { wrong = true; typed = ""; left = Guard.waitMs(); busy = false }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (pin) "Введи свій PIN" else "Введи свій пароль") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Secret(typed, { typed = it; wrong = false }, if (pin) "PIN" else "Пароль", pin, ::submit, wrong, Modifier.focusRequester(focus))
                if (left > 0) Text("Забагато спроб. Зачекай ${(left + 999) / 1000} с", color = MaterialTheme.colorScheme.error)
                else if (wrong) Text(if (pin) "Неправильний PIN" else "Неправильний пароль", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(::submit, enabled = typed.isNotEmpty() && !busy && left <= 0) { Text("Далі") } },
        dismissButton = { Row { if (Guard.possible(context)) TextButton(owner) { Text("Відбиток або код телефона") }; TextButton(onClose) { Text("Скасувати") } } },
    )
}
