package ua.monosync.desktop

import ua.monosync.common.spot
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Plural
import ua.monosync.core.UaBanks

private fun sourceOf(name: String) = "own-" + sha256(name.trim().lowercase().toByteArray()).take(10)

@Composable
fun BanksScreen(state: AppState) {
    val p = LocalPal.current
    var own by remember { mutableStateOf("") }
    val counts = remember(state.db) { state.db.txs.groupingBy { it.accountId.split(':').getOrNull(1) }.eachCount() }
    val used = state.cards.filter { it.isBank }.groupBy { it.id.split(':')[1] }
    val known = UaBanks.all.map { it.key to it.name }
    val customs = used.keys.filter { k -> known.none { it.first == k } }.map { k -> k to used.getValue(k).first().name.substringBefore(" •") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("Мої банки", "Операції інших банків додаються з файлу виписки")
        Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
            T(
                "У застосунку або на сайті банку вивантаж виписку в Excel (XLSX) або CSV і вибери її тут. Комп'ютер не бачить сповіщень банків, тож нові операції з'являться після наступної виписки. Те, що вже додано, не задвоїться.",
                color = p.sub, size = 13.sp, maxLines = 5,
            )
        }
        BankRow("Monobank", if (state.prefs.token != null) "Підключено через API" else "Потрібен токен") { Btn("Налаштування", { state.open(Screen.SETTINGS); state.part = Part.LINKS }) }
        (known + customs).sortedByDescending { it.first in used }.forEach { (key, name) ->
            val accounts = used[key]
            val sub = accounts?.let { Plural.uk(it.size, "рахунок", "рахунки", "рахунків") + " · " + Plural.ops(counts[key] ?: 0) } ?: "XLSX або CSV"
            BankRow(name, sub) {
                if (accounts != null) {
                    var sure by remember(key) { mutableStateOf(false) }
                    Btn(if (sure) "Точно стерти з операціями?" else "Прибрати", { if (sure) state.removeBank(key) else sure = true })
                }
                ImportBtn(state, key, name, accounts == null)
            }
        }
        Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
            T("Інший банк", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Input(own, { own = it.take(32) }, "Назва банку", Modifier.weight(1f))
                if (own.isNotBlank()) ImportBtn(state, sourceOf(own), own.trim(), true)
            }
        }
    }
}

@Composable
private fun ImportBtn(state: AppState, key: String, name: String, primary: Boolean) =
    Btn(if (state.importing == key) "Читаю виписку…" else "Імпорт виписки", { pickFile("Виписка", "xlsx", "csv", "txt")?.let { state.importStatement(key, name, it) } }, icon = Icons.Rounded.UploadFile, primary = primary)

@Composable
private fun BankRow(name: String, sub: String, actions: @Composable RowScope.() -> Unit) {
    Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(Modifier.spot(name), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                T(name, weight = FontWeight.SemiBold, size = 15.sp)
                T(sub, color = LocalPal.current.sub, size = 13.sp)
            }
            actions()
        }
    }
}
