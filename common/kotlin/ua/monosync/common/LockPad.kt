package ua.monosync.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.core.Pass

private class Ink(dark: Boolean) {
    val back = if (dark) Color(0xFF0B0C0E) else Color(0xFFF3F4F7)
    val key = if (dark) Color(0xFF1B1D21) else Color.White
    val side = if (dark) Color(0xFF131417) else Color(0xFFE6E8EE)
    val text = if (dark) Color(0xFFF4F5F7) else Color(0xFF15171B)
    val card = Brush.linearGradient(if (dark) listOf(Color(0xFF34373E), Color(0xFF17181B)) else listOf(Color(0xFF2A2C31), Color(0xFF0C0D0F)))
}

/** The locked app: a closed card and the keys. [check] is slow and runs off the main thread. */
@Composable
fun LockPad(pass: String, dark: Boolean, font: TextStyle, tr: (String) -> String, waitMs: () -> Long, check: (String) -> Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier, onFinger: (() -> Unit)? = null) {
    val ink = remember(dark) { Ink(dark) }
    val pin = Pass.isPin(pass)
    val size = Pass.size(pass)
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var left by remember { mutableLongStateOf(waitMs()) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(left > 0) { while (left > 0) { delay(250); left = waitMs() } }

    fun submit() {
        if (busy || typed.isEmpty() || left > 0) return
        busy = true
        scope.launch {
            if (withContext(Dispatchers.Default) { check(typed) }) onOpen()
            else {
                wrong = true; typed = ""; left = waitMs(); busy = false
                shake.animateTo(0f, keyframes { durationMillis = 380; 14f at 50; -12f at 120; 9f at 190; -6f at 260 })
            }
        }
    }
    fun press(c: Char) {
        if (busy || left > 0 || typed.length >= size) return
        wrong = false; typed += c
        if (typed.length == size) submit()
    }
    fun erase() { if (!busy) typed = typed.dropLast(1) }

    val note = when {
        left > 0 -> tr("Забагато спроб. Зачекай") + " ${(left + 999) / 60_000}:${((left + 999) / 1000 % 60).toString().padStart(2, '0')}"
        wrong -> tr(if (pin) "Неправильний PIN" else "Неправильний пароль")
        else -> tr(if (pin) "Введи PIN, щоб відкрити" else "Введи пароль, щоб відкрити")
    }
    val keys = if (!pin) Modifier else Modifier.focusRequester(focus).onKeyEvent { e ->
        val c = e.utf16CodePoint.toChar()
        when {
            e.type != KeyEventType.KeyDown -> false
            e.key == Key.Backspace -> { erase(); true }
            c in '0'..'9' -> { press(c); true }
            else -> false
        }
    }.focusable()
    BoxWithConstraints(modifier.fillMaxSize().background(ink.back).then(keys), contentAlignment = Alignment.Center) {
        val wide = maxWidth > maxHeight
        val key = (if (wide) (maxHeight - 60.dp) / 4 - 10.dp else (maxHeight * 0.55f) / 4 - 10.dp).coerceIn(44.dp, 78.dp)
        val padW = if (wide) minOf(330.dp, maxWidth * 0.42f) else minOf(maxWidth - 40.dp, 400.dp)
        val cardW = if (wide) minOf(420.dp, maxWidth * 0.44f) else padW
        val cardH = minOf(cardW * 0.625f, if (wide) maxHeight - 40.dp else maxHeight * 0.32f)
        val card = @Composable { Card(cardW, cardH, ink, font, note, wrong || left > 0, Modifier.offset(x = shake.value.dp)) {
            if (pin) Dots(typed.length, size)
            else Word(typed, font, focus, left <= 0 && !busy, { wrong = false; typed = it.take(Pass.MAX_WORD) }, ::submit, tr)
        } }
        val finger = @Composable { onFinger?.let { f -> Side(ink, tr("Відбиток або код телефона"), f) } ?: Unit }
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(minOf(64.dp, maxWidth * 0.05f)), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) { card(); if (!pin) finger() }
            if (pin) Pad(padW, key, ink, font, tr, onFinger, ::press, ::erase)
        } else Column(Modifier.fillMaxSize().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(if (pin) 0.6f else 1f))
            card()
            if (!pin) { Spacer(Modifier.height(16.dp)); finger() }
            Spacer(Modifier.weight(1f))
            if (pin) Pad(padW, key, ink, font, tr, onFinger, ::press, ::erase)
        }
    }
}

@Composable
private fun Card(w: Dp, h: Dp, ink: Ink, font: TextStyle, note: String, bad: Boolean, modifier: Modifier, inside: @Composable () -> Unit) {
    Column(
        modifier.size(w, h).shadow(18.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)).background(ink.card).padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText("monosync", style = font.copy(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            Icon(Icons.Rounded.Lock, null, Modifier.size(22.dp), tint = Color.White)
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            inside()
            BasicText(note, style = font.copy(color = animateColorAsState(if (bad) Color(0xFFFF8A80) else Color(0xFFA9ADB6), label = "note").value, fontSize = 14.sp), maxLines = 2)
        }
    }
}

@Composable
private fun Dots(n: Int, of: Int) = Row(Modifier.height(20.dp), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
    repeat(of) { i ->
        val s by animateDpAsState(if (i < n) 19.dp else 15.dp, label = "dot")
        Box(Modifier.size(19.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(s).clip(CircleShape).background(if (i < n) Color.White else Color.White.copy(alpha = 0.2f))) }
    }
}

@Composable
private fun Word(value: String, font: TextStyle, focus: FocusRequester, on: Boolean, onValue: (String) -> Unit, onDone: () -> Unit, tr: (String) -> String) {
    Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(Color.White.copy(alpha = 0.12f)).padding(start = 18.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value, onValue, Modifier.weight(1f).focusRequester(focus).onKeyEvent { e -> if (e.key == Key.Enter && e.type == KeyEventType.KeyDown) { onDone(); true } else false }, singleLine = true,
            textStyle = font.copy(color = Color.White, fontSize = 18.sp), cursorBrush = SolidColor(Color.White), visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
        )
        Box(Modifier.size(36.dp).clip(CircleShape).background(if (on && value.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.2f)).clickable(onClick = onDone), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, tr("Розблокувати"), Modifier.size(20.dp), tint = Color(0xFF15171B))
        }
    }
}

@Composable
private fun Pad(w: Dp, h: Dp, ink: Ink, font: TextStyle, tr: (String) -> String, onFinger: (() -> Unit)?, press: (Char) -> Unit, erase: () -> Unit) {
    Column(Modifier.width(w), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("123", "456", "789", "f0b").forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { c ->
                    val m = Modifier.weight(1f).height(h).clip(RoundedCornerShape(24.dp))
                    when (c) {
                        'f' -> if (onFinger == null) Spacer(m) else IconKey(m, ink, Icons.Rounded.Fingerprint, tr("Відбиток або код телефона"), onFinger)
                        'b' -> IconKey(m, ink, Icons.AutoMirrored.Rounded.Backspace, tr("Стерти"), erase)
                        else -> Box(m.background(ink.key).clickable { press(c) }, contentAlignment = Alignment.Center) { BasicText("$c", style = font.copy(color = ink.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconKey(m: Modifier, ink: Ink, icon: ImageVector, about: String, onClick: () -> Unit) =
    Box(m.background(ink.side).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, about, Modifier.size(26.dp), tint = ink.text) }

@Composable
private fun Side(ink: Ink, about: String, onClick: () -> Unit) = IconKey(Modifier.size(64.dp).clip(CircleShape), ink, Icons.Rounded.Fingerprint, about, onClick)
