package ua.monosync.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import ua.monosync.ai.ReceiptPhoto
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.core.Receipt
import ua.monosync.data.db.CategoryEntity
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.Text

@Composable
fun ReceiptBlock(
    receipt: Receipt?,
    spent: Long,
    currency: Currency,
    categories: List<CategoryEntity>,
    mainCategory: String?,
    read: (Uri, (Result<Receipt>) -> Unit) -> Unit,
    onChange: (Receipt?) -> Unit,
    scan: Boolean = false,
    pick: Boolean = false,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val change by rememberUpdatedState(onChange)

    fun start(uri: Uri) {
        busy = true; error = null
        read(uri) { res ->
            busy = false
            res.onSuccess { change(it) }.onFailure { error = it.message ?: it.javaClass.simpleName }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) shot?.let { start(Uri.parse(it)) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { start(it) } }

    fun snap() {
        val uri = ReceiptPhoto.newFile(context)
        shot = uri.toString()
        runCatching { camera.launch(uri) }.onFailure { error = "На телефоні немає застосунку камери" }
    }
    // The code scanner declares the camera permission, so the system camera needs it granted too.
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) snap() else error = "Дозволь доступ до камери, щоб сфотографувати чек" }
    fun photograph() {
        if (context.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) snap()
        else allow.launch(android.Manifest.permission.CAMERA)
    }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(scan, pick) {
        if (opened) return@LaunchedEffect
        if (scan) { opened = true; photograph() }
        else if (pick) { opened = true; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }

    Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ReceiptLong, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (receipt == null) "Чек" else "Чек · " + Plural.uk(receipt.items.size, "позиція", "позиції", "позицій"),
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
                )
                if (receipt != null && !busy) TextButton(onClick = { onChange(null) }) { Text("Прибрати") }
            }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Читаю чек…", color = scheme.onSurfaceVariant)
            } else if (receipt == null) {
                Text("ШІ прочитає позиції й розкладе суму по категоріях. Фото надсилається у вибраний сервіс ШІ й не зберігається в застосунку.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { photograph() }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Камера", maxLines = 1) }
                    OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Галерея", maxLines = 1)
                    }
                }
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.error) }
            receipt?.items?.forEachIndexed { i, item ->
                Row(Modifier.fillMaxWidth().clickable { editing = i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val id = item.category ?: mainCategory
                        Text(categories.firstOrNull { it.id == id }?.name ?: "Без категорії", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                    }
                    Text(Money.format(item.amount, receipt.currency ?: currency), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (receipt != null && spent > 0 && (receipt.currency ?: currency) == currency && abs(receipt.total - spent) > spent / 100) {
                Text("Сума чека ${Money.format(receipt.total, currency)} не збігається з операцією", style = MaterialTheme.typography.bodySmall, color = scheme.error)
            }
        }
    }

    editing?.let { i ->
        val item = receipt?.items?.getOrNull(i) ?: return@let
        SelectDialog("Категорія", categories, categories.firstOrNull { it.id == (item.category ?: mainCategory) }, { it.name }, { c ->
            onChange(receipt.copy(items = receipt.items.mapIndexed { n, x -> if (n == i) x.copy(category = c.id) else x }))
        }, { editing = null })
    }
}
