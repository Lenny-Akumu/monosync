package ua.monosync.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.ai.AiFile
import ua.monosync.core.ai.Chat
import ua.monosync.core.ai.Plan
import ua.monosync.core.ai.Step

val aiGlow = listOf(Color(0xFFE0459B), Color(0xFF8A5CFF), Color(0xFF2F9BFF))
private val warm = Color(0xFFE09A1A)

@Composable
private fun Glyph(icon: ImageVector, tint: Color, size: Dp = 20.dp, say: String? = null) =
    Image(rememberVectorPainter(icon), say, Modifier.size(size), colorFilter = ColorFilter.tint(tint))

@Composable
private fun AnswerLook.Say(s: String, size: Int = 14, color: Color = ink, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, lines: Int = 1, strike: Boolean = false, align: TextAlign = TextAlign.Unspecified) =
    BasicText(s, modifier, text(size, color, weight).copy(textDecoration = if (strike) TextDecoration.LineThrough else null, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
private fun AnswerLook.Pill(label: String, main: Boolean, tint: Color = accent, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val c = if (main) Accent.ink(tint) else ink
    Row(
        modifier.clip(CircleShape).background(if (main) tint else sub.copy(alpha = 0.16f)).clickable(onClick = onClick).defaultMinSize(minHeight = 44.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it, c, 18.dp) }
        Say(label, 14, c, FontWeight.SemiBold)
    }
}

/** A likely answer of the user, outlined. */
@Composable
fun AskChip(label: String, look: AnswerLook, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.clip(CircleShape).border(1.dp, look.sub.copy(alpha = 0.45f), CircleShape).clickable(onClick = onClick).defaultMinSize(minHeight = 38.dp).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.Center) {
        look.Say(label, 13, weight = FontWeight.Medium, lines = 2)
    }

private fun moment(ms: String, look: AnswerLook): String {
    val t = Instant.ofEpochMilli(ms.toLongOrNull() ?: return ms).atZone(ZoneId.systemDefault())
    val clock = DateTimeFormatter.ofPattern("HH:mm").format(t)
    return when (t.toLocalDate()) {
        LocalDate.now() -> look.tr("Сьогодні") + ", " + clock
        LocalDate.now().minusDays(1) -> look.tr("Вчора") + ", " + clock
        else -> DateTimeFormatter.ofPattern(if (t.year == LocalDate.now().year) "d MMMM" else "d MMM yyyy", look.locale).format(t) + ", " + clock
    }
}

private fun Step.Row.shown(v: String, look: AnswerLook) = if (time) moment(v, look) else if (own) v else look.tr(v)

private fun face(s: Step): Pair<ImageVector, Color> = when (s.verb) {
    Step.Verb.ADD -> when (s.kind) { "income" -> Icons.Rounded.Payments to Color(0xFF17A05D); "transfer" -> Icons.Rounded.SwapHoriz to Color(0xFF2F6BFF); else -> Icons.Rounded.ShoppingBag to Color(0xFFC2570C) }
    Step.Verb.EDIT -> Icons.Rounded.Edit to Color(0xFF2F6BFF)
    Step.Verb.DELETE -> Icons.Rounded.DeleteOutline to Color(0xFFC62F3F)
    Step.Verb.BUDGET -> Icons.Rounded.Savings to Color(0xFF9C3FC4)
    Step.Verb.CASH -> Icons.Rounded.Payments to Color(0xFF17A05D)
    Step.Verb.ACCOUNT -> Icons.Rounded.CreditCard to Color(0xFF2F6BFF)
    Step.Verb.CATEGORY -> Icons.Rounded.Category to Color(0xFF0E9F8F)
    Step.Verb.SUB, Step.Verb.UNSUB -> Icons.Rounded.EventRepeat to Color(0xFF9C3FC4)
    Step.Verb.SETTING -> Icons.Rounded.Tune to Color(0xFF6B7F8F)
}

/** The summary of what the AI is going to change: nothing is saved without "yes". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanCard(plan: Plan, look: AnswerLook, asking: Boolean, canUndo: Boolean, onYes: () -> Unit, onNo: () -> Unit, onUndo: () -> Unit, onDoubt: (String) -> Unit, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    val open = plan.state == Plan.State.WAIT
    val shape = RoundedCornerShape(24.dp)
    val alpha by animateFloatAsState(if (open || plan.state == Plan.State.DONE || asking) 1f else 0.6f)
    val drop = plan.steps.any { it.verb == Step.Verb.DELETE }
    Column(
        modifier.fillMaxWidth().clip(shape).background(look.box)
            .then(if (open) Modifier.border(1.5.dp, if (drop) SolidColor(look.bad) else Brush.linearGradient(aiGlow), shape) else Modifier)
            .padding(16.dp).graphicsLayer { this.alpha = alpha },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (open) look.Say(look.tr(if (plan.steps.size > 1) "Перевір, чи все правильно" else "Перевір, чи правильно") + if (plan.steps.size > 1) " · ${plan.steps.size}" else "", 12, look.sub, FontWeight.Medium)
        val short = plan.steps.size > 2
        plan.steps.forEachIndexed { i, s ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(look.sub.copy(alpha = 0.18f)))
            StepView(s, look, short)
        }
        when {
            open -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                look.Pill(look.tr(if (drop) "Так, видалити" else "Так, все ок"), true, if (drop) look.bad else look.accent, Modifier.weight(1.5f), Icons.Rounded.Check, onYes)
                look.Pill(look.tr("Ні"), false, modifier = Modifier.weight(1f), onClick = onNo)
            }
            plan.state == Plan.State.DONE -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF17A05D)), Alignment.Center) { Glyph(Icons.Rounded.Check, Color.White, 16.dp) }
                Spacer(Modifier.width(10.dp))
                look.Say(look.tr("Готово"), 14, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (canUndo) look.Pill(look.tr("Відмінити"), false, onClick = onUndo)
            }
            asking -> {
                look.Say(look.tr("Що не так?"), 14, weight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    plan.doubts.forEach { d -> AskChip(look.tr(d), look) { onDoubt(d) } }
                    AskChip(look.tr("Інше"), look) { onDoubt("") }
                    AskChip(look.tr("Нічого не треба"), look, onClick = onLeave)
                }
            }
            else -> look.Say(look.tr(when (plan.state) { Plan.State.OLD -> "Є новіший варіант нижче"; Plan.State.STALE -> "Дані вже змінились, тому нічого не збережено. Попроси ще раз"; Plan.State.UNDONE -> "Скасовано, все як було"; else -> "Не збережено" }), 13, look.sub)
        }
    }
}

@Composable
private fun StepView(s: Step, look: AnswerLook, short: Boolean) {
    val (icon, tint) = face(s)
    val cur = Currency.byIso(s.currency) ?: Currency.UAH
    val name = s.rows.firstOrNull { it.label == "Назва" }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(tint), Alignment.Center) { Glyph(icon, Color.White, 20.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                look.Say(if (short && name != null) name.value else look.tr(s.title), 15, weight = FontWeight.SemiBold, lines = 2)
                if (short && name != null) look.Say((if (name.was != null) look.tr("Було") + " " + name.was + " · " else "") + look.tr(s.title), 12, look.sub, FontWeight.Medium, lines = 2)
                if (short) look.Say(s.rows.filter { it.label != "Назва" }.joinToString(" · ") { (if (s.verb == Step.Verb.ADD) "" else look.tr(it.label) + ": ") + (if (it.was != null && !it.time) it.shown(it.was!!, look) + " → " else "") + it.shown(it.value, look) }, 12, look.sub, lines = 8)
                else if (name != null && s.sum != null) look.Say(name.value, 13, look.sub)
            }
            s.sum?.let { v ->
                Spacer(Modifier.width(8.dp))
                val signed = s.verb == Step.Verb.ADD && s.kind != "transfer"
                look.Say(Money.format(if (s.kind == "transfer") kotlin.math.abs(v) else v, cur, signed = signed), if (short) 16 else 20, if (v > 0 && signed) Color(0xFF17A05D) else look.ink, FontWeight.Bold, strike = s.verb == Step.Verb.DELETE)
            }
        }
        if (!short) s.rows.filter { it !== name || s.sum == null }.forEach { r ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                look.Say(look.tr(r.label), 13, look.sub, modifier = Modifier.widthIn(max = 130.dp))
                Row(Modifier.weight(1f), Arrangement.End, Alignment.CenterVertically) {
                    if (r.was != null) {
                        look.Say(r.shown(r.was!!, look), 13, look.sub, modifier = Modifier.weight(1f, fill = false), lines = 2, strike = true)
                        look.Say("  →  ", 13, look.sub)
                    }
                    look.Say(r.shown(r.value, look), 13, weight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false), lines = 3, align = TextAlign.End)
                }
            }
        }
        s.twin?.let { t ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(warm.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Glyph(Icons.Rounded.WarningAmber, warm, 18.dp)
                look.Say(look.tr("Схоже, така вже є") + ": ${t.label}, ${moment(t.value, look)}", 12, lines = 3, modifier = Modifier.weight(1f))
            }
        }
    }
}

enum class MicState { OFF, LISTEN, WORK }

/** The box to write in: files on the left, voice and sending on the right. [menu] is drawn at the paperclip. */
@Composable
fun ChatBar(
    desk: ChatDesk, look: AnswerLook, hint: String, mic: MicState, level: Float, picture: (ByteArray) -> ImageBitmap?,
    onClip: () -> Unit, onMic: () -> Unit, modifier: Modifier = Modifier, field: Modifier = Modifier, menu: @Composable () -> Unit = {},
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedVisibility(desk.files.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                desk.files.forEach { f -> FileChip(f.name, f.photos.firstOrNull(), look, picture) { desk.files = desk.files - f } }
            }
        }
        val shape = RoundedCornerShape(30.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(look.box).border(1.5.dp, Brush.horizontalGradient(aiGlow), shape).padding(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box { Round(Icons.Rounded.AttachFile, look.tr("Додати фото або файл"), Color.Transparent, look.ink, onClick = onClip); menu() }
            Box(Modifier.weight(1f).defaultMinSize(minHeight = 44.dp).padding(horizontal = 6.dp, vertical = 11.dp), Alignment.CenterStart) {
                if (mic == MicState.LISTEN && desk.draft.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Wave(level); look.Say(look.tr("Слухаю…"), 15, look.sub) }
                else if (desk.draft.isEmpty()) look.Say(look.tr(if (mic == MicState.WORK) "Розбираю голос…" else hint), 15, look.sub)
                BasicTextField(
                    desk.draft, { desk.draft = it.take(4000) }, field.fillMaxWidth(), maxLines = 6,
                    textStyle = look.text(15), cursorBrush = SolidColor(if (mic == MicState.LISTEN) Color.Transparent else look.accent),
                )
            }
            Round(
                if (mic == MicState.LISTEN) Icons.Rounded.Stop else Icons.Rounded.Mic, look.tr(if (mic == MicState.LISTEN) "Зупинити запис" else "Сказати голосом"),
                if (mic == MicState.LISTEN) Color(0xFFE0459B) else Color.Transparent, if (mic == MicState.LISTEN) Color.White else look.ink, grow = if (mic == MicState.LISTEN) 1f + level * 0.18f else 1f, onClick = onMic,
            )
            Spacer(Modifier.width(4.dp))
            val can = desk.busy || desk.draft.isNotBlank() || desk.files.isNotEmpty()
            Round(
                if (desk.busy) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward, look.tr(if (desk.busy) "Зупинити" else "Надіслати"),
                if (can) look.accent else look.sub.copy(alpha = 0.2f), if (can) Accent.ink(look.accent) else look.sub,
            ) { if (desk.busy) desk.stop() else if (can) desk.send() }
        }
    }
}

fun ChatDesk.send() {
    if (busy || saving || draft.isBlank() && files.isEmpty()) return
    val q = draft
    draft = ""
    ask(q)
}

@Composable
private fun Round(icon: ImageVector, say: String, back: Color, tint: Color, grow: Float = 1f, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).hint(say).scale(grow).clip(CircleShape).background(back).clickable(onClick = onClick), Alignment.Center) { Glyph(icon, tint, 22.dp, say) }

@Composable
private fun Wave(level: Float) {
    val move = rememberInfiniteTransition()
    val t by move.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)))
    Canvas(Modifier.size(34.dp, 20.dp)) {
        val w = 3.dp.toPx(); val step = (size.width - w) / 5
        for (i in 0..5) {
            val h = size.height * (0.2f + (0.25f + level * 0.55f) * (1 + kotlin.math.sin((t + i / 6f) * 6.283f)) / 2)
            drawRoundRect(aiGlow[i / 2], Offset(i * step, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Three dots while the AI thinks. */
@Composable
fun Thinking(look: AnswerLook, modifier: Modifier = Modifier) {
    val move = rememberInfiniteTransition()
    Row(modifier.clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(look.box).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(6.dp)) {
        aiGlow.forEachIndexed { i, c ->
            val y by move.animateFloat(0f, 1f, infiniteRepeatable(tween(420, delayMillis = i * 130, easing = FastOutSlowInEasing), RepeatMode.Reverse))
            Box(Modifier.size(8.dp).graphicsLayer { translationY = -5.dp.toPx() * y; alpha = 0.5f + y / 2 }.clip(CircleShape).background(c))
        }
    }
}

@Composable
fun FileChip(name: String, photo: ByteArray?, look: AnswerLook, picture: (ByteArray) -> ImageBitmap?, onDrop: (() -> Unit)? = null) {
    val img = remember(photo) { photo?.let(picture) }
    Row(Modifier.clip(RoundedCornerShape(16.dp)).background(look.sub.copy(alpha = 0.16f)).padding(6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (img != null) Image(img, null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        else Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(look.accent.copy(alpha = 0.2f)), Alignment.Center) { Glyph(Icons.Rounded.Description, look.ink) }
        look.Say(name, 12, modifier = Modifier.widthIn(max = 130.dp).padding(end = if (onDrop == null) 6.dp else 0.dp))
        if (onDrop != null) Box(Modifier.size(32.dp).hint(look.tr("Прибрати")).clip(CircleShape).clickable(onClick = onDrop), Alignment.Center) { Glyph(Icons.Rounded.Close, look.sub, 16.dp, look.tr("Прибрати")) }
    }
}

/** Slides a new message in. */
@Composable
fun Arrive(on: Boolean, content: @Composable () -> Unit) {
    val a = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 18.dp.toPx() }) { content() }
}

/** Older chats by days, with the current one marked. */
@Composable
fun ChatList(desk: ChatDesk, look: AnswerLook, modifier: Modifier = Modifier, onPick: () -> Unit = {}) {
    var ask by remember { mutableStateOf<String?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        look.Pill(look.tr("Новий чат"), true, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Add) { desk.fresh(); onPick() }
        if (desk.chats.isEmpty()) look.Say(look.tr("Тут будуть твої розмови з ШІ. Вони зберігаються тільки на цьому пристрої."), 13, look.sub, lines = 4, modifier = Modifier.padding(6.dp))
        val today = LocalDate.now()
        val groups = remember(desk.chats, today) {
            desk.chats.groupBy {
                val d = Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate()
                when { d >= today -> "Сьогодні"; d == today.minusDays(1) -> "Вчора"; d > today.minusDays(7) -> "Цього тижня"; else -> "Раніше" }
            }
        }
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            groups.forEach { (day, list) ->
                item(day) { look.Say(look.tr(day), 12, look.sub, modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 4.dp)) }
                items(list, key = { it.id }) { c -> ChatRow(c, c.id == desk.id, ask == c.id, look, { ask = null; desk.open(c); onPick() }, { if (ask == c.id) { ask = null; desk.delete(c) } else ask = c.id }) }
            }
        }
    }
}

@Composable
private fun ChatRow(c: Chat, on: Boolean, ask: Boolean, look: AnswerLook, onOpen: () -> Unit, onDelete: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) look.sub.copy(alpha = 0.18f) else Color.Transparent).clickable(onClick = onOpen).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        look.Say(c.title.ifEmpty { "…" }, 14, weight = if (on) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
        Box(Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 44.dp).hint(look.tr("Видалити чат")).clip(CircleShape).clickable(onClick = onDelete).padding(horizontal = if (ask) 12.dp else 0.dp), Alignment.Center) {
            if (ask) look.Say(look.tr("Видалити?"), 13, look.bad, FontWeight.SemiBold) else Glyph(Icons.Rounded.DeleteOutline, look.sub.copy(alpha = 0.7f), 18.dp, look.tr("Видалити чат"))
        }
    }

private val starts = listOf(
    Triple(Icons.Rounded.ShoppingBag, "Запиши", "Додай платіж на 100 грн, кава у Starbucks"),
    Triple(Icons.Rounded.Savings, "Порахуй", "Скільки я витратив цього місяця й на що?"),
    Triple(Icons.Rounded.Tune, "Зміни", "Постав ліміт 3000 грн на кафе"),
    Triple(Icons.Rounded.BarChart, "Підсумуй", "Зроби підсумок за попередній тиждень"),
)

/** The first screen of a new chat. */
@Composable
fun ChatStart(desk: ChatDesk, look: AnswerLook, provider: String, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    look.Say(look.tr("Що зробимо?"), 28, weight = FontWeight.Bold)
    look.Say(look.tr("Питай, диктуй або кидай чек. Перед кожною зміною я покажу, що саме збережу."), 14, look.sub, lines = 4)
    Spacer(Modifier.height(4.dp))
    starts.forEach { (icon, title, q) ->
        val text = look.tr(q)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(look.box).clickable { desk.ask(text) }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(look.accent.copy(alpha = 0.2f)), Alignment.Center) { Glyph(icon, look.ink) }
            Column(Modifier.weight(1f)) { look.Say(look.tr(title), 14, weight = FontWeight.SemiBold); look.Say(text, 13, look.sub, lines = 2) }
        }
    }
    look.Say(look.tr("Те, що ШІ читає для відповіді, надсилається в сервіс $provider."), 12, look.sub, lines = 3)
}

/** What is written into the box after "what is wrong". */
fun doubtText(d: String): String = when (d) {
    "Сума" -> "Сума має бути "
    "Рахунок" -> "Рахунок має бути "
    "Категорія" -> "Категорія має бути "
    "Дата" -> "Дата має бути "
    "Назва" -> "Назва має бути "
    else -> ""
}
