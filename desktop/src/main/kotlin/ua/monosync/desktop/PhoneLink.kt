package ua.monosync.desktop

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import ua.monosync.core.CardKeys
import ua.monosync.core.CashBox
import ua.monosync.core.Currency
import ua.monosync.core.sync.*
import kotlin.math.floor

private fun joined(t: Tx): String? {
    val a = t.comment?.takeIf { it.isNotBlank() }; val b = t.note?.takeIf { it.isNotBlank() }
    return when { a == null -> b; b == null || a in b -> b ?: a; else -> "$a\n$b" }
}

private fun Account.syncKey() = when {
    isJar -> CardKeys.jarKey(name)
    isBank || isCash -> id
    else -> CardKeys.keyForApi(type, Currency.byIso(currency))
}

private fun bankId(id: String) = id.takeUnless { it.startsWith("own:") || it.startsWith("demo") }

fun snapshotOf(db: Db, prefs: Prefs): Snapshot {
    val credit = db.accounts.associate { it.id to it.creditLimit }
    return Snapshot(
        db = db.id,
        accounts = db.accounts.map { a ->
            SAccount(
                a.id, a.name, a.currency, a.syncKey(), a.type.takeUnless { a.isJar }, a.isJar, live = !a.isBank && !a.isCash && !a.ext,
                balance = a.balance.takeUnless { a.isCash }, at = if (a.isCash) 0 else a.balanceAt, credit = a.creditLimit, pan = a.maskedPan, goal = a.goal, hidden = a.hidden,
                skin = a.skin?.let { if (!ua.monosync.common.Skins.isFile(it)) it else Pictures.box.id(it) ?: OWN_SKIN },
            )
        },
        txs = db.txs.map { t ->
            STx(
                t.id, bankId(t.id), t.accountId, t.time, t.amount, t.currency, t.kindNow, t.description, t.transferId, t.opAmount, t.opCurrency, t.mcc.takeIf { it > 0 },
                t.category, joined(t), t.receipt, t.balance?.let { it - (credit[t.accountId] ?: 0) }, t.edited, tags = t.tags, photo = t.photo, extra = t.extra,
            )
        },
        removed = db.removed, categories = prefs.categories.toSet(), budgets = prefs.budgets, moreBudgets = prefs.moreBudgets, subs = db.subs, subInfo = db.subInfo, subIcons = db.subIcons, loans = db.loans, sorting = db.sorting, catIcons = db.catIcons, marks = db.marks, debts = db.debts,
    )
}

private fun localSkin(skin: String?, now: String?) = if (skin == OWN_SKIN) now else if (SkinBox.own(skin)) Pictures.box.path(skin!!) ?: now else skin

fun Db.with(p: Patch): Db {
    val changed = p.accounts.associateBy { it.id }
    val known = accounts.mapTo(HashSet()) { it.id }
    val last = (accounts.maxOfOrNull { it.order } ?: 0) + 1
    val list = accounts.map { a ->
        val s = changed[a.id] ?: return@map a
        a.copy(
            name = s.name, renamed = a.renamed || s.name != a.name, hidden = s.hidden, skin = localSkin(s.skin, a.skin),
            balance = s.balance ?: a.balance, balanceAt = if (s.balance != null) s.at else a.balanceAt, creditLimit = if (s.balance != null) s.credit else a.creditLimit,
        )
    } + p.accounts.filter { it.id !in known }.mapIndexed { i, s ->
        Account(
            s.id, s.name, s.currency, s.balance ?: 0, s.credit, s.pan, if (CashBox.isCash(s.id)) CashBox.TYPE else s.type ?: CardKeys.guessType(s.key) ?: "card", s.jar, s.goal, hidden = s.hidden, order = last + i,
            renamed = true, skin = localSkin(s.skin, null), balanceAt = s.at, ext = !s.id.startsWith("bank:") && !CashBox.isCash(s.id),
        )
    }
    val credit = list.associate { it.id to it.creditLimit }
    val old = LinkedHashMap<String, Tx>()
    txs.forEach { t -> (p.renamed[t.id] ?: t.id).let { old[it] = t.copy(id = it) } }
    p.removed.forEach(old::remove)
    p.txs.forEach { s ->
        val t = old[s.id]
        val same = t != null && joined(t) == s.comment
        old[s.id] = Tx(
            s.id, s.account, s.time, s.title, s.mcc ?: 0, s.amount, s.currency, t?.balance ?: s.balance?.let { it + (credit[s.account] ?: 0) },
            comment = if (same) t?.comment else null, note = if (same) t?.note else s.comment, category = s.category, receipt = s.receipt,
            kind = s.kind.takeIf { it == TRANSFER || it != (if (s.amount > 0) INCOME else EXPENSE) }, transferId = s.other, opAmount = s.opAmount, opCurrency = s.opCurrency,
            edited = s.edited || t?.edited == true || (t != null && !same), tags = s.tags, photo = s.photo, extra = s.extra,
        )
    }
    return copy(accounts = list, txs = old.values.sortedByDescending { it.time }, removed = removed + p.removed - p.txs.mapTo(HashSet()) { it.id }, subs = subs + p.subs - p.unsubs, subInfo = subInfo + p.subInfo, subIcons = (subIcons + p.subIcons).filterValues { it.isNotEmpty() }, loans = loans + p.loans, sorting = sorting + p.sorting, catIcons = (catIcons + p.catIcons).filterValues { it.isNotEmpty() }, marks = (marks + p.marks).filterValues { it.isNotEmpty() }, debts = (debts + p.debts).filterValues { it.isNotEmpty() })
}

fun Prefs.with(p: Patch): Prefs {
    val own = (ua.monosync.core.Mcc.groups.map { it.title } + "Інше" + categories).mapTo(HashSet()) { it.lowercase() }
    return copy(
        categories = categories.filter { it !in p.dropped } + p.categories.filter { it.lowercase() !in own },
        budgets = (budgets + p.budgets).filterValues { it > 0 },
        moreBudgets = (moreBudgets + p.moreBudgets).filterValues { it > 0 },
    )
}

/** Cards that came from the phone's notifications give way to the same card from the bank. */
internal fun adopt(list: List<Account>, fresh: List<Account>): Map<String, String> = list.filter { it.ext && fresh.none { f -> f.id == it.id } }.mapNotNull { a ->
    fresh.filter { it.isJar == a.isJar && it.currency == a.currency && it.syncKey() == a.syncKey() }.singleOrNull()?.let { a.id to it.id }
}.toMap()

@Composable
fun PhonePanel(state: AppState) {
    val p = LocalPal.current
    val on = state.prefs.linkKey != null
    SetPanel(
        Icons.Rounded.PhoneAndroid, Tint.Sync, state.prefs.phoneName.ifBlank { "Телефон" },
        when {
            !on -> "Операції, картки, категорії й бюджети стануть спільними з застосунком на Android. Дані йдуть напряму через домашню мережу й шифруються."
            state.prefs.phoneSeen > 0 -> "Телефон під'єднано. Остання синхронізація: ${timeOf(state.prefs.phoneSeen)}"
            else -> "Чекаю на телефон. Відскануй код у застосунку: Налаштування → Синхронізація з ПК"
        },
    ) {
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn(if (on) "Показати код" else "Під'єднати телефон", { state.pair() }, primary = !on, icon = Icons.Rounded.PhoneAndroid)
            if (on) Btn("Від'єднати", { state.unpair() })
        }
    }
}

@Composable
fun PairDialog(state: AppState, pairing: Pairing) {
    val p = LocalPal.current
    val clip = LocalClipboardManager.current
    val code = remember(pairing) { pairing.code() }
    var copied by remember { mutableStateOf(false) }
    val seen = remember { state.prefs.phoneSeen }
    val done = state.prefs.phoneSeen != seen
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.pairing = null }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(460.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T(if (done) "Телефон під'єднано" else "Відскануй телефоном", size = 20.sp, weight = FontWeight.Bold)
            Qr(code, Modifier.size(280.dp).clip(RoundedCornerShape(18.dp)))
            T("На телефоні: Налаштування → Синхронізація з ПК → Сканувати код. Обидва пристрої мають бути в одній мережі Wi-Fi. Якщо Windows запитає про доступ до мережі, дозволь.", color = p.sub, size = 13.sp, maxLines = 6)
            T("Нікому не показуй цей код: він відкриває доступ до твоїх операцій у цій мережі.", color = p.sub, size = 13.sp, maxLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (copied) "Скопійовано" else "Копіювати код", { clip.setText(AnnotatedString(code)); copied = true }, icon = Icons.Rounded.ContentCopy)
                Btn("Готово", { state.pairing = null }, primary = true)
            }
        }
    }
}

@Composable
internal fun Qr(text: String, modifier: Modifier) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0) }
    Canvas(modifier.background(Color.White)) {
        val cell = floor(size.width / m.width)
        val pad = (size.width - cell * m.width) / 2
        for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) drawRect(Color.Black, Offset(pad + x * cell, pad + y * cell), Size(cell, cell))
    }
}
