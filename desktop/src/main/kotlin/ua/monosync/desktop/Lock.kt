package ua.monosync.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import ua.monosync.common.LockPad
import ua.monosync.core.Pass

@Serializable
data class PassFile(val pass: String? = null, val misses: Int = 0, val until: Long = 0)

/** The PIN or password that opens the window. */
object Lock {
    const val AWAY_MS = 5 * 60_000L
    private var file by mutableStateOf(PassFile())
    var closed by mutableStateOf(false)
        private set
    val pass: String? get() = file.pass

    fun load() { file = Store.loadPass(); closed = file.pass != null }

    fun set(hash: String?) { keep(PassFile(hash)); closed = false }

    fun close() { if (pass != null) closed = true }
    fun open() { closed = false }

    fun waitMs(): Long = Pass.pause(file.misses).let { max -> if (max == 0L) 0 else (file.until - System.currentTimeMillis()).coerceIn(0, max) }

    /** Slow on purpose: call it off the main thread. */
    fun matches(secret: String): Boolean {
        val p = pass ?: return false
        if (waitMs() > 0) return false
        val ok = Pass.check(p, secret)
        val n = if (ok) 0 else file.misses + 1
        if (n != file.misses) keep(PassFile(p, n, if (n == 0) 0 else System.currentTimeMillis() + Pass.pause(n)))
        return ok
    }

    private fun keep(f: PassFile) { file = f; Store.save(f) }
}

@Composable
fun LockPage() = Lock.pass?.let { LockPad(it, LocalPal.current.dark, TextStyle(fontFamily = Onest), ::tr, Lock::waitMs, Lock::matches, Lock::open) } ?: Unit

@Composable
private fun Secret(value: String, onValue: (String) -> Unit, hint: String, pin: Boolean, onDone: () -> Unit, focus: FocusRequester? = null) = Input(
    value, { v -> onValue(if (pin) v.filter { it in '0'..'9' }.take(Pass.MAX_PIN) else v.take(Pass.MAX_WORD)) }, hint,
    Modifier.fillMaxWidth().onPreviewKeyEvent { if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) { onDone(); true } else false }, hidden = true, focus = focus,
)

/** Asks for the current code first, then for a new one. */
@Composable
fun PassDialog(state: AppState) = Window(440.dp, { state.passOpen = false }) {
    val p = LocalPal.current
    val scope = rememberCoroutineScope()
    val had = Lock.pass
    var known by remember { mutableStateOf(had == null) }
    var pin by remember { mutableStateOf(had?.let(Pass::isPin) ?: true) }
    var now by remember { mutableStateOf("") }
    var one by remember { mutableStateOf("") }
    var two by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(Lock.waitMs()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(known) { runCatching { focus.requestFocus() } }
    LaunchedEffect(left > 0) { while (left > 0) { delay(250); left = Lock.waitMs() } }
    fun check() {
        if (busy || now.isEmpty() || left > 0) return
        busy = true
        scope.launch {
            if (withContext(Dispatchers.Default) { Lock.matches(now) }) known = true else { wrong = true; now = ""; left = Lock.waitMs() }
            busy = false
        }
    }
    val ready = Pass.fits(one, pin) && one == two
    fun save() {
        if (busy || !ready) return
        busy = true
        scope.launch { Lock.set(withContext(Dispatchers.Default) { Pass.make(one, pin) }); state.passOpen = false; state.message = "Замок увімкнено" }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T("PIN або пароль", size = 22.sp, weight = FontWeight.Bold)
        if (!known) {
            Secret(now, { now = it; wrong = false }, if (pin) "Введи свій PIN" else "Введи свій пароль", pin, ::check, focus)
            if (left > 0) T("Забагато спроб. Зачекай ${(left + 999) / 1000} с", color = p.bad) else if (wrong) T(if (pin) "Неправильний PIN" else "Неправильний пароль", color = p.bad)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Далі", ::check, primary = true, spin = busy); Btn("Скасувати", { state.passOpen = false }) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(true to "PIN", false to "Пароль").forEach { (id, t) -> Chip(t, pin == id) { if (pin != id) { pin = id; one = ""; two = "" } } }
            }
            Secret(one, { one = it }, if (pin) "PIN, 4–8 цифр" else "Пароль, від 4 символів", pin, {}, focus)
            Secret(two, { two = it }, "Ще раз", pin, ::save)
            if (two.isNotEmpty() && !one.startsWith(two)) T("Не збігається", color = p.bad)
            T("Скинути забутий код із самого застосунку не можна, тож запам'ятай його. Файли на диску замок не шифрує", color = p.sub, size = 13.sp, maxLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("Зберегти", ::save, primary = ready, spin = busy)
                Btn("Скасувати", { state.passOpen = false })
                if (had != null) Btn("Прибрати код", { Lock.set(null); state.passOpen = false })
            }
        }
    }
}

@Composable
fun DemoDialog(state: AppState) = Window(460.dp, { state.demoAsked = false }) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T("Увімкнути демо-режим?", size = 22.sp, weight = FontWeight.Bold)
        T("Застосунок перезапуститься порожнім, з вітальними екранами. Твої операції, картки й підключення нікуди не дінуться: вимкнеш демо, і все буде як зараз.", color = LocalPal.current.sub, maxLines = 6)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Увімкнути", { state.moveDemo(true) }, primary = true); Btn("Скасувати", { state.demoAsked = false }) }
    }
}
