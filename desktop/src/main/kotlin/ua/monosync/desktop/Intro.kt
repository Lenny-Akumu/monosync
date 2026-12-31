package ua.monosync.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val PAGES = 4
private const val PHONE = 1
private const val BANK = 2

/** Shown once, on an empty app. */
@Composable
fun IntroSheet(state: AppState) {
    val p = LocalPal.current
    val linked = state.prefs.phoneSeen > 0
    val page = state.introPage
    fun step(d: Int) {
        val to = page + d
        // The cards come from the phone, so a token is not needed.
        state.introPage = if (to == BANK && linked) to + d else to
    }
    Box(Modifier.fillMaxSize().background(p.backdrop).clickable(interactionSource = null, indication = null) {}, contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 980.dp).fillMaxSize().padding(horizontal = 40.dp, vertical = 32.dp)) {
            Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(PAGES) { i ->
                    Box(Modifier.size(animateDpAsState(if (i == page) 30.dp else 8.dp).value, 8.dp).clip(CircleShape).background(animateColorAsState(if (i <= page) p.accent else p.panel2).value))
                }
                Spacer(Modifier.weight(1f))
                listOf("uk" to "УКР", "en" to "ENG").forEach { (id, t) -> Chip(t, I18n.lang == id) { state.setLang(id) } }
                if (Store.demo) Btn("Вийти з демо", { state.moveDemo(false) })
                Btn("Пропустити", { state.endIntro() })
            }
            AnimatedContent(
                page, Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { (fadeIn() + slideInHorizontally { if (targetState > initialState) it / 10 else -it / 10 }) togetherWith fadeOut() },
            ) { n ->
                Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.CenterStart) {
                    when (n) {
                        0 -> Hello()
                        PHONE -> Phone(state, linked)
                        BANK -> Bank(state)
                        else -> Look(state)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page > 0) Btn("Назад", { step(-1) }, icon = Icons.Rounded.ArrowBack)
                else Btn("Подивитись приклад", { state.endIntro(); state.loadDemo() }, icon = Icons.Rounded.Science)
                Spacer(Modifier.weight(1f))
                val last = page == PAGES - 1
                Btn(if (last) "Готово" else if (page == PHONE && !linked || page == BANK && state.prefs.token == null) "Пізніше" else "Далі", { if (last) state.endIntro() else step(1) }, primary = true)
            }
        }
    }
}

@Composable
private fun Head(icon: ImageVector, title: String, text: String) {
    val p = LocalPal.current
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(22.dp)).background(p.accent), contentAlignment = Alignment.Center) { Icon(icon, null, tint = p.onAccent, modifier = Modifier.size(32.dp)) }
    T(title, size = 32.sp, weight = FontWeight.Bold, maxLines = 2, style = LocalTextStyle.current.copy(lineHeight = 40.sp))
    T(text, color = p.sub, size = 15.sp, maxLines = 6)
}

@Composable
private fun Point(icon: ImageVector, title: String, text: String) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.panel).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(p.panel2), contentAlignment = Alignment.Center) { Icon(icon, null, tint = p.ink, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f)) { T(title, weight = FontWeight.SemiBold, maxLines = 2); T(text, color = p.sub, size = 13.sp, maxLines = 3) }
    }
}

/** What it is about on the left, what to do on the right. */
@Composable
private fun Halves(left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp), content = left)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, content = right)
    }

@Composable
private fun Hello() = Halves({ Head(Icons.Rounded.Savings, "Привіт! Це monosync", "Він сам веде облік твоїх грошей. Налаштування займе хвилину.") }) {
    Point(Icons.Rounded.PieChart, "Показує, куди йдуть гроші", "Категорії, бюджети, підписки, кредити й аналітика")
    Point(Icons.Rounded.PhoneAndroid, "Разом із телефоном", "Операції й налаштування однакові на обох пристроях")
    Point(Icons.Rounded.Lock, "Дані лишаються в тебе", "Усе зберігається на цьому комп'ютері, без реєстрації")
}

@Composable
private fun Phone(state: AppState, linked: Boolean) {
    val p = LocalPal.current
    val code = state.introCode
    LaunchedEffect(Unit) { while (state.introCode == null && state.prefs.phoneSeen == 0L) { state.introPair(); delay(3000) } }
    val web = LocalUriHandler.current
    Halves({
        Head(
            Icons.Rounded.PhoneAndroid, if (linked) "Телефон під'єднано" else "monosync уже є на телефоні?",
            if (linked) "Операції, картки й бюджети з телефона вже тут. Токен вводити не треба." else "Відскануй код, і все з телефона з'явиться тут: операції, картки, категорії, бюджети й підписки.",
        )
        if (!linked) {
            Point(Icons.Rounded.QrCodeScanner, "На телефоні", "Налаштування → Синхронізація з ПК → Сканувати код")
            Point(Icons.Rounded.Wifi, "Одна мережа Wi-Fi", "Якщо Windows запитає про доступ до мережі, дозволь")
            Btn("Ще немає застосунку на телефоні", { runCatching { web.openUri("https://github.com/Lenny-Akumu/monosync") } }, icon = Icons.Rounded.Download)
        }
    }) {
        when {
            linked -> Box(Modifier.size(200.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, tint = p.onAccent, modifier = Modifier.size(110.dp)) }
            code == null -> T("Немає підключення до домашньої мережі", color = p.sub, maxLines = 3)
            else -> {
                Box(Modifier.clip(RoundedCornerShape(28.dp)).background(Color.White).padding(14.dp)) { Qr(remember(code) { code.code() }, Modifier.size(300.dp)) }
                T("Нікому не показуй цей код: він відкриває доступ до твоїх операцій у цій мережі.", color = p.sub, size = 12.sp, maxLines = 3)
            }
        }
    }
}

@Composable
private fun Bank(state: AppState) {
    val web = LocalUriHandler.current
    var token by remember { mutableStateOf("") }
    val has = state.prefs.token != null
    Halves({ Head(Icons.Rounded.AccountBalance, if (has) "Monobank підключено" else "Підключи Monobank", "Особистий токен з api.monobank.ua. Зберігається тільки на цьому комп'ютері.") }) {
        if (has) Point(Icons.Rounded.CheckCircle, "Токен збережено", "Операції завантажуються, можна йти далі")
        else {
            Btn("Відкрити api.monobank.ua", { runCatching { web.openUri("https://api.monobank.ua") } }, icon = Icons.Rounded.OpenInNew)
            Input(token, { token = it.trim() }, "Встав токен", Modifier.fillMaxWidth(), hidden = true)
            Btn("Підключити", { if (token.isNotEmpty()) { state.saveToken(token); state.sync(); token = "" } }, primary = true)
        }
        Point(Icons.Rounded.Description, "Інший банк?", "Виписку файлом можна додати потім: Мої банки")
    }
}

@Composable
private fun Look(state: AppState) = Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    val system = isDark(state)
    Head(Icons.Rounded.Palette, "Обери дизайн", "Змінити його, тему й кольори можна будь-коли в налаштуваннях.")
    FlowRowCompat { Style.entries.forEach { s -> StyleTile(s, state.style == s, state.mode.dark(s, system, state.prefs.cash), state.accent) { state.setStyle(s) } } }
    FlowRowCompat { Mode.entries.forEach { m -> Chip(m.title, state.mode == m) { state.setMode(m) } } }
}
