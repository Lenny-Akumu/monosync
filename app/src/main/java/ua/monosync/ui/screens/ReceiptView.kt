package ua.monosync.ui.screens

import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch
import ua.monosync.ai.ReceiptPhoto
import ua.monosync.common.ReceiptScan
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Receipt
import ua.monosync.data.db.CategoryEntity
import ua.monosync.i18n.tr
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.Uk

class PhotoSource(val busy: Boolean, val error: String?, val camera: () -> Unit, val gallery: () -> Unit)

/** The camera and the gallery; [read] answers with an error or null. */
@Composable
fun rememberPhotoSource(scan: Boolean, pick: Boolean, read: (Uri, (String?) -> Unit) -> Unit): PhotoSource {
    val context = LocalContext.current
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val act by rememberUpdatedState(read)

    fun start(uri: Uri) { busy = true; error = null; act(uri) { busy = false; error = it } }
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
    fun choose() = gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(scan, pick) {
        if (opened) return@LaunchedEffect
        if (scan) { opened = true; photograph() } else if (pick) { opened = true; choose() }
    }
    return PhotoSource(busy, error, ::photograph, ::choose)
}

private val paper = Color(0xFFFDFDFB)
private val print = Color(0xFF1B1E1D)
private val faint = Color(0xFF7B827F)

/** The small receipt beside the sum: opens the big one, or offers to take a photo. */
@Composable
fun ReceiptThumb(receipt: Receipt?, photo: File?, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = tr(if (receipt != null || photo != null) "Відкрити чек" else "Додати чек")
    val box = modifier.size(74.dp, 98.dp).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = label, enabled = !busy, onClick = onClick)
    when {
        busy -> ReceiptScan(boardLook(), modifier.size(74.dp, 98.dp))
        receipt != null -> Canvas(box.background(paper)) {
            val bar = 4.dp.toPx(); val r = CornerRadius(bar / 2); val x = 12.dp.toPx(); val w = size.width - x * 2
            drawRoundRect(print, Offset(x + w * 0.2f, 13.dp.toPx()), Size(w * 0.6f, bar * 1.2f), r)
            val rows = receipt.items.size.coerceIn(2, 6)
            for (i in 0 until rows) {
                val y = (28 + i * 9).dp.toPx()
                drawRoundRect(Color(0xFFC9CECB), Offset(x, y), Size(w * (0.58f - i % 3 * 0.1f), bar), r)
                drawRoundRect(Color(0xFF8F9693), Offset(x + w * 0.76f, y), Size(w * 0.24f, bar), r)
            }
            drawRoundRect(print, Offset(x + w * 0.45f, size.height - 14.dp.toPx()), Size(w * 0.55f, bar * 1.3f), r)
        }
        photo != null -> AsyncImage(photo, label, box, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        else -> Box(box, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val s = 1.5.dp.toPx()
                drawRoundRect(scheme.outline, Offset(s, s), Size(size.width - s * 2, size.height - s * 2), CornerRadius(15.dp.toPx()), androidx.compose.ui.graphics.drawscope.Stroke(s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.PhotoCamera, label, tint = scheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                Text("Чек", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** The receipt grows out of [from] (a part of the screen), the next page is its photo. */
@Composable
fun ReceiptViewer(
    receipt: Receipt?,
    photo: File?,
    kept: Boolean,
    from: Offset,
    spent: Long,
    currency: Currency,
    categories: List<CategoryEntity>,
    mainCategory: String?,
    onChange: (Receipt?) -> Unit,
    onKeep: (Boolean) -> Unit,
    onAddPhoto: () -> Unit,
    onClose: () -> Unit,
) {
    val grow = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(0.82f, Spring.StiffnessMediumLow)) }
    fun close() { scope.launch { grow.animateTo(0f, tween(170)); onClose() } }

    Dialog(::close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0.45f)
            if (Build.VERSION.SDK_INT >= 31) window?.apply { addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND); attributes = attributes.apply { blurBehindRadius = 28 } }
        }
        val pages = listOfNotNull("receipt".takeIf { receipt != null }, "photo".takeIf { photo != null })
        val pager = rememberPagerState { pages.size }
        Column(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = tr("Закрити"), onClick = ::close).systemBarsPadding().graphicsLayer {
                val g = grow.value
                val s = 0.16f + 0.84f * g
                scaleX = s; scaleY = s; alpha = (g * 2.5f).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(from.x, from.y)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 16.dp) { n ->
                Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                    if (pages.getOrNull(n) == "photo") photo?.let { PhotoPage(it) }
                    else receipt?.let { PaperPage(it, spent, currency, categories, mainCategory) { i -> editing = i } }
                }
            }
            if (pages.size > 1) Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(pages.size) { Box(Modifier.size(if (it == pager.currentPage) 20.dp else 7.dp, 7.dp).clip(CircleShape).background(Color.White.copy(alpha = if (it == pager.currentPage) 1f else 0.45f))) }
            }
            Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (photo == null) Pill(Icons.Rounded.AddPhotoAlternate, "Додати фото", onAddPhoto)
                else if (kept) Pill(Icons.Rounded.BookmarkRemove, "Видалити фото") { onKeep(false); if (receipt == null) close() }
                else Pill(Icons.Rounded.BookmarkAdd, "Зберегти фото") { onKeep(true) }
                if (receipt != null) Pill(Icons.Rounded.Close, "Прибрати чек") { onChange(null); close() }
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

@Composable
private fun Pill(icon: ImageVector, label: String, onClick: () -> Unit) = Row(
    Modifier.height(46.dp).clip(CircleShape).background(Color(0xE6242827)).clickable(onClick = onClick).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
    Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

/** Torn off at the bottom. */
private val torn = GenericShape { size, _ ->
    val n = 24; val step = size.width / n; val h = step * 0.6f; val r = step * 1.4f
    moveTo(0f, r); quadraticTo(0f, 0f, r, 0f); lineTo(size.width - r, 0f); quadraticTo(size.width, 0f, size.width, r)
    lineTo(size.width, size.height - h)
    for (i in 0 until n) { lineTo(size.width - step * (i + 0.5f), size.height); lineTo(size.width - step * (i + 1), size.height - h) }
    close()
}

@Composable
private fun PaperPage(receipt: Receipt, spent: Long, currency: Currency, categories: List<CategoryEntity>, mainCategory: String?, onItem: (Int) -> Unit) {
    val cur = receipt.currency ?: currency
    val type = MaterialTheme.typography
    Column(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(torn).background(paper).clickable(remember { MutableInteractionSource() }, null) {}
            .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 30.dp),
    ) {
        receipt.store?.let { androidx.compose.material3.Text(it, style = type.titleLarge, color = print, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        receipt.bought(java.time.LocalDateTime.now())?.let {
            Text(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Uk).format(it), style = type.bodySmall, color = faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        Cut()
        receipt.items.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = tr("Змінити категорію")) { onItem(i) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    androidx.compose.material3.Text(item.name, style = type.bodyMedium, color = print, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val id = item.category ?: mainCategory
                    Text(categories.firstOrNull { it.id == id }?.name ?: "Без категорії", style = type.labelMedium, color = Color(0xFF14784E))
                }
                Text(Money.format(item.amount, cur), style = type.bodyMedium, color = print)
            }
        }
        Cut()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Разом", style = type.titleMedium, color = print, modifier = Modifier.weight(1f))
            Text(Money.format(receipt.total, cur), style = bigNumber(24, print))
        }
        if (spent > 0 && cur == currency && abs(receipt.total - spent) > spent / 100)
            Text("Сума чека ${Money.format(receipt.total, currency)} не збігається з операцією", style = type.bodySmall, color = Color(0xFFB3261E), modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Cut() {
    Spacer(Modifier.height(12.dp))
    Canvas(Modifier.fillMaxWidth().height(1.dp)) { drawLine(Color(0xFFB9BFBC), Offset.Zero, Offset(size.width, 0f), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))) }
    Spacer(Modifier.height(12.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoPage(file: File) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { z, pan, _ ->
        zoom = (zoom * z).coerceIn(1f, 6f)
        move = if (zoom == 1f) Offset.Zero else move + pan * zoom
    }
    AsyncImage(
        file, tr("Фото чека"), contentScale = ContentScale.Fit,
        modifier = Modifier.clip(RoundedCornerShape(18.dp))
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (zoom > 1f) { zoom = 1f; move = Offset.Zero } else zoom = 2.5f }) }
            .transformable(state, canPan = { zoom > 1f })
            .graphicsLayer {
                scaleX = zoom; scaleY = zoom
                val x = size.width * (zoom - 1) / 2; val y = size.height * (zoom - 1) / 2
                translationX = move.x.coerceIn(-x, x); translationY = move.y.coerceIn(-y, y)
            },
    )
}
