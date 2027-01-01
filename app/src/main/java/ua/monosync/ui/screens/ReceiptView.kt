package ua.monosync.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.layout.positionOnScreen
import android.app.Activity
import android.content.ContextWrapper
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.core.view.WindowInsetsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.ai.ReceiptPhoto
import ua.monosync.common.ReceiptScan
import ua.monosync.common.ReceiptShots
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Receipt
import ua.monosync.core.ReceiptParts
import ua.monosync.core.fileName
import ua.monosync.data.db.CategoryEntity
import ua.monosync.i18n.tr
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.Uk
import ua.monosync.ui.components.rememberPictureSaver

class PhotoSource(val busy: Boolean, val error: String?, val camera: () -> Unit, val gallery: () -> Unit)

/** The camera and the gallery; [read] answers with an error or null. With [several] one receipt can take a few photos, with [keep] nobody reads them. */
@Composable
fun rememberPhotoSource(scan: Boolean, pick: Boolean, several: Boolean = false, keep: Boolean = false, read: (List<Uri>, (String?) -> Unit) -> Unit): PhotoSource {
    val context = LocalContext.current
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    var shots by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val act by rememberUpdatedState(read)

    fun start(uris: List<Uri>) { busy = true; error = null; act(uris) { busy = false; error = it } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) shot?.let { if (several) shots = shots + it else start(listOf(Uri.parse(it))) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { start(listOf(it)) } }
    val album = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ReceiptParts.MAX)) { l -> if (l.isNotEmpty()) start(l.take(ReceiptParts.MAX)) }
    fun snap() {
        val uri = ReceiptPhoto.newFile(context, shots.isNotEmpty())
        shot = uri.toString()
        runCatching { camera.launch(uri) }.onFailure { error = "На телефоні немає застосунку камери" }
    }
    // The code scanner declares the camera permission, so the system camera needs it granted too.
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) snap() else error = "Дозволь доступ до камери, щоб сфотографувати чек" }
    fun photograph() {
        if (context.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) snap()
        else allow.launch(android.Manifest.permission.CAMERA)
    }
    fun choose() = (if (several) album else gallery).launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(scan, pick) {
        if (opened) return@LaunchedEffect
        if (scan) { opened = true; photograph() } else if (pick) { opened = true; choose() }
    }
    if (shots.isNotEmpty()) Dialog({ shots = emptyList() }, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.padding(16.dp).widthIn(max = 460.dp)) {
            ReceiptShots(
                boardLook(), shots.size, ReceiptParts.MAX, Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                photo = { i, m -> AsyncImage(Uri.parse(shots[i]), tr("Фото чека"), m, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) },
                onDrop = { i -> shots = shots.filterIndexed { n, _ -> n != i } },
                onMore = ::photograph,
                onRead = { val all = shots.map(Uri::parse); shots = emptyList(); start(all) },
                onClose = { shots = emptyList() },
                keep = keep,
            )
        }
    }
    return PhotoSource(busy, error, ::photograph, ::choose)
}

private val paper = Color(0xFFFDFDFB)
private val print = Color(0xFF1B1E1D)
private val faint = Color(0xFF7B827F)

/** The small receipt beside the sum: opens the big one, or offers to take a photo. */
@Composable
fun ReceiptThumb(receipt: Receipt?, photo: File?, busy: Boolean, currency: Currency, categories: List<CategoryEntity>, mainCategory: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = tr(if (receipt != null || photo != null) "Відкрити чек" else "Додати чек")
    val box = modifier.size(74.dp, 98.dp).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = label, enabled = !busy, onClick = onClick)
    when {
        busy -> ReceiptScan(boardLook(), modifier.size(74.dp, 98.dp))
        receipt != null -> CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
            Box(modifier.clip(torn).background(paper).clickable(onClickLabel = label, onClick = onClick).clearAndSetSemantics { contentDescription = label; onClick(label) { onClick(); true } }.shrink(230.dp, 92.dp, 124.dp)) {
                PaperText(receipt, 0, currency, categories, mainCategory, null)
            }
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

/** Laid out [from] wide, drawn [to] wide and at most [max] high. */
private fun Modifier.shrink(from: Dp, to: Dp, max: Dp) = layout { m, _ ->
    val p = m.measure(Constraints.fixedWidth(from.roundToPx()))
    val k = to / from
    layout(to.roundToPx(), (p.height * k).toInt().coerceAtMost(max.roundToPx())) {
        p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }
    }
}

/** The receipt grows out of [from] (a part of the screen), the next pages are its photos. */
@Composable
fun ReceiptViewer(
    receipt: Receipt?,
    photos: List<File>,
    kept: Boolean,
    from: Offset,
    spent: Long,
    currency: Currency,
    categories: List<CategoryEntity>,
    mainCategory: String?,
    onChange: (Receipt?) -> Unit,
    onKeep: (Boolean) -> Unit,
    onDrop: (Int) -> Unit,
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
        val pages = listOfNotNull(photos.size.takeIf { receipt != null }) + photos.indices
        val pager = rememberPagerState { pages.size }
        val picture = rememberGraphicsLayer()
        val saver = rememberPictureSaver()
        Box(Modifier.fillMaxSize().onScreen().clickable(remember { MutableInteractionSource() }, null, onClickLabel = tr("Закрити"), onClick = ::close).graphicsLayer {
            val g = grow.value
            val s = 0.16f + 0.84f * g
            scaleX = s; scaleY = s; alpha = (g * 2.5f).coerceIn(0f, 1f)
            transformOrigin = TransformOrigin(from.x, from.y)
        }) {
            HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 16.dp) { n ->
                val photo = pages.getOrNull(n)?.let(photos::getOrNull)
                val shot = photo != null
                Sheet(
                    buttons = {
                        Pill(Icons.Rounded.Download, if (shot) "Завантажити фото" else "Завантажити чек") {
                            if (shot) photo?.let { f -> saver("${fileName(receipt)} ${tr("фото")}${if (photos.size > 1) " ${photos.indexOf(f) + 1}" else ""}.jpg") { withContext(Dispatchers.IO) { f.readBytes() } } }
                            else saver("${fileName(receipt)}.png") { png(picture.toImageBitmap()) }
                        }
                        if (photos.isEmpty()) Pill(Icons.Rounded.AddPhotoAlternate, "Додати фото", onAddPhoto)
                        else if (kept && shot && photos.size > 1) Pill(Icons.Rounded.BookmarkRemove, "Видалити фото") { onDrop(photos.indexOf(photo)) }
                        else if (kept) Pill(Icons.Rounded.BookmarkRemove, if (photos.size > 1) "Видалити всі фото" else "Видалити фото") { onKeep(false); if (receipt == null) close() }
                        else Pill(Icons.Rounded.BookmarkAdd, "Зберегти фото") { onKeep(true) }
                        if (receipt != null && !shot) Pill(Icons.Rounded.Close, "Прибрати чек") { onChange(null); close() }
                    },
                    dots = {
                        if (pages.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            repeat(pages.size) { Box(Modifier.size(if (it == pager.currentPage) 20.dp else 7.dp, 7.dp).clip(CircleShape).background(Color.White.copy(alpha = if (it == pager.currentPage) 1f else 0.45f))) }
                        }
                    },
                ) {
                    if (shot) photo?.let { PhotoPage(it) }
                    else receipt?.let { PaperPage(it, spent, currency, categories, mainCategory, picture) { i -> editing = i } }
                }
            }
        }
    }
    editing?.let { i ->
        val item = receipt?.items?.getOrNull(i) ?: return@let
        SelectDialog("Категорія", categories, categories.firstOrNull { it.id == (item.category ?: mainCategory) }, { it.name }, { c ->
            onChange(receipt.copy(items = receipt.items.mapIndexed { n, x -> if (n == i) x.copy(category = c.id) else x }))
        }, { editing = null }, icon = { ua.monosync.ui.components.CategoryTile(it) })
    }
}

/** The dialog can be taller than the screen, so the free space is counted from the real one. */
@Composable
internal fun Modifier.onScreen(): Modifier {
    val screen = generateSequence(LocalContext.current) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }?.window?.decorView ?: return this
    val density = LocalDensity.current
    var pad by remember { mutableStateOf(IntRect.Zero) }
    val inner = with(density) { Modifier.padding(pad.left.toDp(), pad.top.toDp(), pad.right.toDp(), pad.bottom.toDp()) }
    return onGloballyPositioned { c ->
        val at = IntArray(2).also(screen::getLocationOnScreen)
        val p = c.positionOnScreen()
        val x = p.x.toInt() - at[0]; val y = p.y.toInt() - at[1]
        val bars = ViewCompat.getRootWindowInsets(screen)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()) ?: Insets.NONE
        pad = IntRect(
            (bars.left - x).coerceAtLeast(0), (bars.top - y).coerceAtLeast(0),
            (x + c.size.width - screen.width + bars.right).coerceAtLeast(0), (y + c.size.height - screen.height + bars.bottom).coerceAtLeast(0),
        )
    }.then(inner)
}

/** Buttons stand right under the page, or beside it when the screen is low. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sheet(buttons: @Composable () -> Unit, dots: @Composable () -> Unit, page: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val side = maxWidth > maxHeight && maxHeight < 560.dp
    val gap = if (maxWidth < 360.dp) 12.dp else 22.dp
    if (side) Row(Modifier.padding(horizontal = gap, vertical = 10.dp), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) { page() }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) { buttons(); dots() }
    } else Column(Modifier.padding(horizontal = gap, vertical = 14.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) { page() }
        dots()
        FlowRow(Modifier.widthIn(max = 520.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { buttons() }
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
private fun PaperPage(receipt: Receipt, spent: Long, currency: Currency, categories: List<CategoryEntity>, mainCategory: String?, picture: GraphicsLayer, onItem: (Int) -> Unit) = Box(
    Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(torn).background(paper).clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()),
) {
    // The whole receipt goes into the picture, not only what fits the screen.
    Box(Modifier.drawWithContent {
        picture.record {
            clipPath(Path().apply { addOutline(torn.createOutline(size, layoutDirection, this@drawWithContent)) }) { drawRect(paper); this@drawWithContent.drawContent() }
        }
        drawContent()
    }) { PaperText(receipt, spent, currency, categories, mainCategory, onItem) }
}

private fun fileName(r: Receipt?) = r.fileName(tr("Чек"), r?.bought(java.time.LocalDateTime.now())?.toLocalDate() ?: java.time.LocalDate.now())

private suspend fun png(img: ImageBitmap) = withContext(Dispatchers.Default) {
    val b = img.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

@Composable
private fun PaperText(receipt: Receipt, spent: Long, currency: Currency, categories: List<CategoryEntity>, mainCategory: String?, onItem: ((Int) -> Unit)?) {
    val cur = receipt.currency ?: currency
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 30.dp)) {
        receipt.store?.let { androidx.compose.material3.Text(it, style = type.titleLarge, color = print, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        receipt.bought(java.time.LocalDateTime.now())?.let {
            Text(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Uk).format(it), style = type.bodySmall, color = faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        Cut()
        receipt.items.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).then(if (onItem == null) Modifier else Modifier.clickable(onClickLabel = tr("Змінити категорію")) { onItem(i) }).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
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
        if (receipt.uneven)
            Text("Рядки дають ${Money.format(receipt.items.sumOf { it.amount }, cur)}. Перевір, чи весь чек потрапив на фото", style = type.bodySmall, color = Color(0xFFB3261E), modifier = Modifier.padding(top = 8.dp))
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
