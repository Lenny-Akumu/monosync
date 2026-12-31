package ua.monosync.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.CreditScore
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import ua.monosync.ui.components.screenHeight
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import coil.compose.AsyncImage
import kotlin.math.abs
import ua.monosync.common.groupTint
import ua.monosync.core.CashBox
import ua.monosync.core.CashIn
import ua.monosync.core.CashSlip
import ua.monosync.core.SlipCheck
import ua.monosync.core.SlipOp
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Payer
import ua.monosync.core.Receipt
import ua.monosync.core.ai.SortBook
import ua.monosync.core.sync.Photos
import ua.monosync.data.Sorter
import ua.monosync.data.db.isLimit
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.Source
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.Tags
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.data.db.tagIds
import ua.monosync.i18n.tr
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.Uk
import ua.monosync.ui.components.dayOf
import ua.monosync.ui.components.art
import ua.monosync.ui.components.image
import ua.monosync.ui.components.isWide
import ua.monosync.ui.components.timeOf

private val GREEN = Color(0xFF17A673)
private val BLUE = Color(0xFF2F7DE1)
private val RED = Color(0xFFD8475B)
private val VIOLET = Color(0xFF8E5CF7)
private val GREY = Color(0xFF6B7370)

private enum class Panel { SUM, CATEGORIES, ACCOUNT, OTHER, DATE, KIND, COMMENT, RECEIPT, MORE, MARKS, SPLIT, BACK }

/** What the user can do with the photo of a receipt. */
class ReceiptTools(
    val read: (List<Uri>, (Result<Receipt>, String?) -> Unit) -> Unit = { _, _ -> },
    val add: (List<Uri>, (String?) -> Unit) -> Unit = { _, _ -> },
    val file: (String) -> File? = { null },
    val drop: (String) -> Unit = {},
    val slip: (String, (Result<CashSlip>) -> Unit) -> Unit = { _, _ -> },
    val feeOf: suspend (TransactionEntity) -> Long = { 0 },
    val setFee: (TransactionEntity, TransactionEntity, Long) -> Unit = { _, _, _ -> },
)

/** The user's own categories and what the AI has learned about them. */
class SortTools(
    val book: SortBook = SortBook(emptyMap()),
    val accept: (TransactionEntity, CategoryEntity) -> Unit = { _, _ -> },
    val refuse: (TransactionEntity, CategoryEntity) -> Unit = { _, _ -> },
    /** Whether the operation is the salary; null when it cannot be. */
    val pay: Boolean? = null,
    val paySay: (TransactionEntity, Boolean) -> Unit = { _, _ -> },
    /** Keeps a picture for everything with this name. */
    val face: (String, String?) -> Unit = { _, _ -> },
)

/** What marks, shared bills and refunds are chosen from. */
class ExtraTools(val marks: List<String> = emptyList(), val people: List<String> = emptyList(), val find: (TransactionEntity, String) -> List<ua.monosync.core.Back> = { _, _ -> emptyList() })

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionSheet(
    initial: TransactionEntity,
    isNew: Boolean,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    notionEnabled: Boolean,
    onSave: (TransactionEntity, categoryChanged: Boolean) -> Unit,
    onDelete: (TransactionEntity) -> Unit,
    onResend: (TransactionEntity) -> Unit,
    onDismiss: () -> Unit,
    budgetCurrency: Currency = Currency.UAH,
    notionCategories: Boolean = false,
    onCreateCategory: (String, Long?, String?, String?, (String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onMarkSubscription: ((TransactionEntity) -> Unit)? = null,
    receipts: ReceiptTools = ReceiptTools(),
    sorting: SortTools = SortTools(),
    extras: ExtraTools = ExtraTools(),
    scan: Boolean = false,
    pick: Boolean = false,
    twin: suspend (Receipt) -> TransactionEntity? = { null },
    onTwin: (TransactionEntity, Receipt, String?) -> Unit = { _, _, _ -> },
    onLoan: ((TransactionEntity) -> Unit)? = null,
    onAddCash: (Map<Currency, Long>, (String) -> Unit) -> Unit = { _, _ -> },
    otherAmount: Long? = null,
    onOwnCash: ((TransactionEntity) -> Unit)? = null,
    twinOf: TransactionEntity? = null,
    onDouble: (Boolean) -> Unit = {},
) {
    var panel by rememberSaveable { mutableStateOf(if (isNew && !scan && !pick && initial.amount == 0L) Panel.SUM else null) }
    var addCash by rememberSaveable { mutableStateOf(false) }
    var newCategory by rememberSaveable { mutableStateOf(false) }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable { mutableStateOf(false) }
    var same by remember { mutableStateOf<TransactionEntity?>(null) }

    var receiptJson by rememberSaveable { mutableStateOf(initial.receipt) }
    // The kept photo, and the one that has just been read.
    var photo by rememberSaveable { mutableStateOf(initial.photo) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    var askPhoto by rememberSaveable { mutableStateOf(false) }
    // What the AI has found in the receipt of a cash top-up.
    var checking by remember { mutableStateOf(false) }
    var slipSays by rememberSaveable { mutableStateOf<String?>(null) }
    var slip by remember { mutableStateOf<Triple<CashSlip, SlipOp, SlipCheck>?>(null) }
    var newFee by rememberSaveable { mutableStateOf<Long?>(null) }
    var gave by rememberSaveable { mutableStateOf<Long?>(null) }
    var description by rememberSaveable { mutableStateOf(initial.description) }
    var amountText by rememberSaveable { mutableStateOf(if (initial.amount == 0L) "" else Money.toDecimal(abs(initial.amount)).toPlainString()) }
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var accountId by rememberSaveable { mutableStateOf(initial.accountId) }
    var transferId by rememberSaveable { mutableStateOf(initial.transferAccountId) }
    var incoming by rememberSaveable { mutableStateOf(initial.amount > 0) }
    var categoryId by rememberSaveable { mutableStateOf(initial.categoryId) }
    var tags by rememberSaveable(saver = listSaver<MutableState<List<String>>, String>({ it.value }, { mutableStateOf(it) })) { mutableStateOf(initial.tagIds) }
    var extraJson by rememberSaveable { mutableStateOf(initial.extra) }
    val extra = remember(extraJson) { ua.monosync.core.Extra.of(extraJson) }
    fun extra(e: ua.monosync.core.Extra) { extraJson = e.toJson() }
    var comment by rememberSaveable { mutableStateOf(initial.comment ?: "") }
    var time by rememberSaveable { mutableStateOf(initial.time) }

    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val usable = accounts.filter { !it.hidden }
    val account = accounts.firstOrNull { it.id == accountId }
    val other = accounts.firstOrNull { it.id == transferId }
    val currency = account?.cur ?: initial.cur
    val amount = Money.parseMinor(amountText)
    val receipt = remember(receiptJson) { Receipt.fromJson(receiptJson) }
    val expense = kind == Kind.EXPENSE
    val cashIn = kind == Kind.TRANSFER && if (incoming) CashIn.moved(transferId, accountId) else CashIn.moved(accountId, transferId)
    val bill = receipt.takeIf { expense }
    val byId = categories.associateBy { it.id }
    val chosen = listOfNotNull(byId[categoryId]) + tags.mapNotNull(byId::get)
    val vague = byId[categoryId]?.name?.trim().equals("Інше", true)

    fun tap(c: String) = SortBook.tap(categoryId, tags, c, vague).let { categoryId = it.first; tags = it.second }
    fun lead(c: String) = SortBook.lead(categoryId, tags, c).let { categoryId = it.first; tags = it.second }

    fun build(): TransactionEntity? {
        val a = amount?.takeIf { it > 0 } ?: return null
        return initial.copy(
            description = description.trim().ifBlank { when (kind) { Kind.INCOME -> "Поповнення"; Kind.TRANSFER -> "Переказ"; else -> "Витрата" } },
            genericDescription = initial.genericDescription && description == initial.description,
            amount = when (kind) { Kind.INCOME -> a; Kind.TRANSFER -> if (incoming) a else -a; else -> -a },
            currency = currency.iso,
            kind = kind,
            accountId = accountId,
            transferAccountId = if (kind == Kind.TRANSFER) transferId else null,
            categoryId = if (expense) categoryId else null,
            tags = if (expense) Tags.join(tags - setOfNotNull(categoryId)) else null,
            comment = comment.trim().ifBlank { null },
            time = time,
            receipt = if (expense) receiptJson else null,
            photo = if (expense || cashIn) photo else null,
            extra = when (kind) { Kind.EXPENSE -> extra.copy(back = null, alone = false).toJson(); Kind.INCOME -> ua.monosync.core.Extra(back = extra.back, alone = extra.alone).toJson(); else -> null },
            operationAmount = gave.takeIf { cashIn } ?: initial.operationAmount,
        )
    }
    fun close(saved: String?) {
        val kept = Photos.ids(saved) + Photos.ids(initial.photo)
        Photos.join(Photos.ids(shot) - kept.toSet())?.let(receipts.drop)
        onDismiss()
    }

    fun take(r: Receipt) {
        // A new operation is filled from the receipt, an existing one keeps what the bank said.
        if (isNew) {
            if (amountText.isBlank()) amountText = Money.toDecimal(r.total).toPlainString()
            if (description.isBlank()) description = r.store.orEmpty()
            r.bought(java.time.LocalDateTime.now())?.let { time = it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
            r.payer(usable.filter { !it.isJar }.map { Payer(it.id, it.currency, it.maskedPan?.takeLast(4), it.isCash) }, accountId)?.let { accountId = it }
        }
        if (categoryId == null) categoryId = r.split(r.total, null, currency).maxByOrNull { it.value }?.key
        receiptJson = r.toJson()
        panel = null
    }
    val source = rememberPhotoSource(scan, pick, several = true) { uris, done ->
        receipts.read(uris) { res, id ->
            if (id != null) shot = id
            res.onSuccess { take(it); if (id != null) { photo = id; askPhoto = true }; done(null) }.onFailure { panel = Panel.RECEIPT; done(it.message ?: it.javaClass.simpleName) }
        }
    }
    val scope = rememberCoroutineScope()
    fun checkSlip(id: String) {
        checking = true; slipSays = null
        receipts.slip(id) { res ->
            res.onFailure { checking = false; slipSays = it.message ?: it.javaClass.simpleName }
            res.onSuccess { s -> scope.launch {
                val card = if (incoming) account else other
                val box = if (incoming) other else account
                val op = SlipOp(
                    amount ?: 0, currency, box?.cur ?: currency, gave ?: abs(initial.operationAmount ?: 0), newFee ?: if (isNew) 0 else receipts.feeOf(initial), time,
                    card?.maskedPan?.takeLast(4), initial.source == Source.MANUAL, usable.filter { !it.isCash && !it.isJar && it.maskedPan != null }.associate { it.maskedPan!!.takeLast(4) to it.id },
                )
                val c = s.check(op)
                checking = false
                if (c.fine) slipSays = "Чек збігається з операцією" else slip = Triple(s, op, c)
            } }
        }
    }
    val album = rememberPhotoSource(false, false, several = true, keep = true) { uris, done -> receipts.add(uris) { id -> if (id != null) { shot = id; photo = id; if (cashIn) { panel = null; checkSlip(id) } }; done(if (id == null) "Не вдалося відкрити фото" else null) } }
    val pictures = remember(photo ?: shot) { Photos.ids(photo ?: shot).mapNotNull(receipts.file) }
    val picture = pictures.firstOrNull()

    var facing by rememberSaveable { mutableStateOf(false) }
    if (facing) FaceDialog(description, { facing = false }) { sorting.face(description, it); facing = false }
    var refused by rememberSaveable { mutableStateOf(false) }
    val proposal = remember(description, receiptJson, categoryId, tags, categories, sorting.book, refused, kind) {
        if (!expense || refused) null
        else Sorter.suggest(initial.copy(description = description, genericDescription = initial.genericDescription && description == initial.description, kind = kind, categoryId = categoryId, tags = Tags.join(tags), receipt = receiptJson), categories, sorting.book)
    }
    fun accept(c: CategoryEntity) {
        if (!isNew) sorting.accept(initial, c)
        Sorter.place(categoryId, tags, c.id, categories).let { categoryId = it.first; tags = it.second }
    }
    fun refuse(c: CategoryEntity) { refused = true; sorting.refuse(initial.copy(description = description, receipt = receiptJson), c) }

    LaunchedEffect(receiptJson) { same = if (isNew) receipt?.let { twin(it) } else null }

    val blur by animateDpAsState(if (viewing) 10.dp else 0.dp, tween(220), label = "blur")
    val dim by animateFloatAsState(if (panel == null || panel == Panel.SUM) 1f else 0.42f, label = "dim")
    val view = LocalView.current
    var from by remember { mutableStateOf(Offset(0.85f, 0.4f)) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val wide = isWide()

    val head: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().alpha(dim), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(onClickLabel = tr("Змінити суму й назву")) { panel = Panel.SUM }.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!isNew && kind != Kind.TRANSFER && description.isNotBlank()) {
                            val face = ua.monosync.common.faceOf(description, expense, initial.mcc)
                            Box(Modifier.padding(end = 4.dp).clip(CircleShape).clickable(onClickLabel = tr("Змінити картинку")) { facing = true }) { ua.monosync.common.SubCircle(description, face, 38.dp, font = type.bodyMedium.fontFamily) }
                        }
                        if (description.isBlank()) Text("Назва", style = type.titleMedium, color = scheme.onSurfaceVariant)
                        else androidx.compose.material3.Text(description, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Icon(Icons.Rounded.EditNote, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    Sum(amount, currency, if (wide) 40 else 52)
                }
                if (expense || cashIn) ReceiptThumb(
                    bill, picture, source.busy || album.busy || checking, currency, categories, categoryId,
                    onClick = { if (bill != null || picture != null) viewing = true else panel = if (panel == Panel.RECEIPT) null else Panel.RECEIPT },
                    modifier = Modifier.onGloballyPositioned { c -> c.boundsInWindow().center.let { from = Offset((it.x / view.rootView.width).coerceIn(0f, 1f), (it.y / view.rootView.height).coerceIn(0f, 1f)) } },
                )
            }
            if (source.busy || checking) Text("ШІ читає чек…", style = type.titleSmall, color = scheme.primary)
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Fact(kindIcon(kind), kindName(kind), kindTint(kind)) { panel = Panel.KIND }
                if (kind != Kind.TRANSFER) Fact(null, account?.name ?: "Не вибрано", GREEN) { panel = Panel.ACCOUNT }
                Fact(null, timeOf(time), null) { panel = Panel.DATE }
            }
            if (cashIn && !checking) {
                newFee?.let { Text("Комісія ${Money.format(it, (if (incoming) other else account)?.cur)} запишеться разом зі збереженням", style = type.bodyMedium, color = scheme.primary) }
                slipSays?.let { Text(it, style = type.bodyMedium, color = scheme.onSurfaceVariant) }
                photo?.takeIf { newFee == null }?.let { id -> TextButton({ checkSlip(id) }) { Text("Звірити з чеком") } }
            }
            if (kind == Kind.TRANSFER && account != null && other != null) {
                val mine = amount?.let { if (incoming) it else -it }
                val far = when {
                    mine == initial.amount && other.id == initial.transferAccountId && account.id == initial.accountId -> otherAmount
                    other.currency == account.currency -> mine?.unaryMinus()
                    else -> null
                }
                if (incoming) TransferCards(accounts, other, account, far, mine, { panel = Panel.OTHER }, { panel = Panel.ACCOUNT })
                else TransferCards(accounts, account, other, mine, far, { panel = Panel.ACCOUNT }, { panel = Panel.OTHER })
            }
        }
    }

    val tiles: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            twinOf?.let { t ->
                val like = listOfNotNull(tr(t.description), Money.format(t.amount, t.cur), accounts.firstOrNull { it.id == t.accountId }?.name?.let(::tr), timeOf(t.time)).joinToString(" · ")
                ua.monosync.common.DoubleAsk(like, boardLook()) { copy ->
                    onDouble(copy)
                    if (copy) close(initial.photo) else extra(extra.copy(real = true))
                }
            }
            same?.let { t ->
                Surface(shape = RoundedCornerShape(24.dp), color = scheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ця покупка вже є в операціях: ${t.description}, ${Money.format(-t.amount, t.cur)}. Додай чек до неї, щоб не було двох однакових.", style = type.bodyMedium)
                        Button(onClick = { receipt?.let { onTwin(t, it, photo) }; close(photo) }, modifier = Modifier.fillMaxWidth()) { Text("Додати чек до неї") }
                    }
                }
            }
            if (expense) Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(scheme.surfaceContainerHigh).clickable { panel = Panel.CATEGORIES }.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Категорії", style = type.labelLarge, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (chosen.isEmpty()) CategoryChip("Без категорії", null, scheme.surfaceContainerHighest, scheme.onSurface)
                    chosen.forEach { c ->
                        if (c.id == categoryId) CategoryChip(c.name, Icons.Rounded.Star, scheme.primary, scheme.onPrimary)
                        else CategoryChip(c.name, null, scheme.primary.copy(alpha = 0.2f), scheme.onSurface)
                    }
                    proposal?.let { CategoryChip("${tr(it.name)}?", Icons.Rounded.AutoAwesome, Color.Transparent, scheme.onSurface, Modifier.border(1.5.dp, aiInk, CircleShape)) }
                }
            }
            val from = if (kind == Kind.TRANSFER) (if (incoming) "На рахунок" else "З рахунку") else "Рахунок"
            val when_ = shortDay(dayOf(time)) + ", " + timeOf(time)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoTile(accountIcon(account), from, account?.name ?: "Не вибрано", GREEN) { panel = Panel.ACCOUNT }
                if (kind == Kind.TRANSFER) InfoTile(accountIcon(other), if (incoming) "З рахунку" else "На рахунок", other?.name ?: "Не вибрано", VIOLET) { panel = Panel.OTHER }
                else InfoTile(Icons.Rounded.CalendarMonth, "Дата", when_, BLUE) { panel = Panel.DATE }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoTile(kindIcon(kind), "Тип", kindName(kind), kindTint(kind)) { panel = Panel.KIND }
                if (kind == Kind.TRANSFER) InfoTile(Icons.Rounded.CalendarMonth, "Дата", when_, BLUE) { panel = Panel.DATE }
                else InfoTile(Icons.Rounded.ChatBubble, "Коментар", comment.ifBlank { "Додати" }, GREY) { panel = Panel.COMMENT }
            }
            if (expense) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val owed = extra.shares.sumOf { it.left }
                InfoTile(ua.monosync.common.MenuIcons.Marks.fill, "Мітки", extra.marks.joinToString(", ").ifEmpty { "Додати" }, VIOLET) { panel = Panel.MARKS }
                InfoTile(Icons.Rounded.Payments, "Розділити", if (extra.shares.isEmpty()) "Хтось винен?" else if (owed > 0) "Винні ${Money.formatShort(owed, currency)}" else "Усе повернуто", GREEN) { panel = Panel.SPLIT }
            }
            if (expense && extra.refund > 0) Text("Повернено магазином ${Money.format(extra.refund, currency)}", style = type.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
            if (kind == Kind.INCOME) Row { InfoTile(Icons.Rounded.Autorenew, "Повернення", extra.back?.let { b -> b.who?.let { "$it · ${b.title}" } ?: b.title } ?: "Ні, окреме надходження", VIOLET) { panel = Panel.BACK } }
            if (kind == Kind.INCOME && !isNew) sorting.pay?.let { on -> Row { InfoTile(Icons.Rounded.Payments, "Зарплата", if (on) "Так, це вона" else "Ні", GREEN) { sorting.paySay(initial, !on) } } }
            if (kind == Kind.TRANSFER) Row { InfoTile(Icons.Rounded.ChatBubble, "Коментар", comment.ifBlank { "Додати" }, GREY) { panel = Panel.COMMENT } }
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isNew) Round(Icons.Rounded.MoreHoriz, "Ще") { panel = Panel.MORE }
                Wide(
                    if (isNew) "Додати" else "Зберегти", Icons.Rounded.Check, Modifier.weight(1f),
                    enabled = (amount ?: 0) > 0 && account != null && !source.busy && (kind != Kind.TRANSFER || transferId != null || (!isNew && (account.isCash || initial.isLimit) && initial.transferAccountId == null)),
                ) { build()?.let { onSave(it, it.categoryId != initial.categoryId && it.receipt == initial.receipt); newFee?.takeIf { cashIn }?.let { f -> receipts.setFee(initial, it, f) }; close(it.photo) } }
            }
        }
    }

    val open: @Composable (Panel) -> Unit = { p ->
        val done = { panel = null }
        when (p) {
            Panel.SUM -> PanelBox("Сума й назва", done) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus() } }
                OutlinedTextField(
                    amountText, { v -> amountText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                    label = { Text("Сума") }, suffix = { Text(currency.symbol) }, singleLine = true, shape = RoundedCornerShape(18.dp),
                    textStyle = type.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                OutlinedTextField(
                    description, { description = it }, label = { Text("Назва") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { done() }, modifier = Modifier.fillMaxWidth(),
                )
            }
            Panel.CATEGORIES -> CategoryPanel(categories, categoryId, tags, proposal, ::tap, ::lead, ::accept, ::refuse, { newCategory = true }, done)
            Panel.ACCOUNT, Panel.OTHER -> {
                val mine = p == Panel.ACCOUNT
                val title = if (kind != Kind.TRANSFER) "Рахунок" else if (mine == incoming) "На рахунок" else "З рахунку"
                PanelBox(title, done, button = false) {
                    val list = usable.filter { if (mine) kind == Kind.TRANSFER || !isNew || !it.isJar else it.id != accountId }.sortedWith(compareBy({ it.isJar }, { it.sortOrder }))
                    val all = homeCards(accounts, null)
                    list.forEach { a ->
                        Choice(a.id == (if (mine) accountId else transferId), {
                            if (a.isJar) Box(Modifier.size(54.dp, 36.dp).clip(RoundedCornerShape(10.dp)).background(VIOLET), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Savings, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                            else CardFace(a, all, RoundedCornerShape(10.dp), Modifier.size(54.dp, 36.dp)) {}
                        }, a.name, a.balance?.let { Money.format(it, a.cur) } ?: a.cur.code) { if (mine) { if (a.id == transferId) transferId = accountId; accountId = a.id } else transferId = a.id; done() }
                    }
                    if (mine && usable.none { it.isCash }) Choice(false, { Badge(Icons.Rounded.Add, GREEN) }, "Готівка", "Додати гаманець") { addCash = true }
                }
            }
            Panel.KIND -> PanelBox("Тип операції", done, button = kind == Kind.TRANSFER) {
                listOf(Kind.EXPENSE, Kind.INCOME, Kind.TRANSFER).forEach { k ->
                    Choice(kind == k, { Badge(kindIcon(k), kindTint(k)) }, kindName(k), null) {
                        kind = k
                        if (k == Kind.INCOME) incoming = true
                        if (k == Kind.EXPENSE) incoming = false
                        if (k != Kind.TRANSFER) done()
                    }
                }
                if (kind == Kind.TRANSFER) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (incoming) "Гроші прийшли на цей рахунок" else "Гроші пішли з цього рахунку", style = type.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton({ incoming = !incoming }) { Text("Змінити") }
                }
            }
            Panel.DATE -> DatePanel(time, { time = it }, { pickDay = true }, done)
            Panel.COMMENT -> PanelBox("Коментар", done) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus() } }
                OutlinedTextField(comment, { comment = it }, shape = RoundedCornerShape(18.dp), minLines = 2, maxLines = 5, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth().focusRequester(focus))
            }
            Panel.RECEIPT -> PanelBox("Чек", done, button = false) {
                val from = if (cashIn) album else source
                Text(if (cashIn) "Касовий чек або бланк А4. Фото збережеться в операції, а вибраний сервіс ШІ звірить його з нею." else "ШІ прочитає позиції й розкладе суму по категоріях.", style = type.bodyMedium, color = scheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InfoTile(Icons.Rounded.PhotoCamera, "Сфотографувати", "Камера", VIOLET, from.camera)
                    InfoTile(Icons.Rounded.PhotoLibrary, "Вибрати фото", "Галерея", BLUE, from.gallery)
                }
                from.error?.let {
                    Text(it, style = type.bodySmall, color = scheme.error)
                    if (shot != null && !cashIn) TextButton({ photo = shot; done() }) { Text("Зберегти лише фото") }
                }
            }
            Panel.MARKS -> PanelBox("Мітки", done) { ua.monosync.common.MarksEdit(extras.marks, extra.marks, boardLook()) { extra(extra.marked(it)) } }
            Panel.SPLIT -> PanelBox("Розділити рахунок", done) { ua.monosync.common.SplitEdit((amount ?: 0) - extra.refund, currency, extra.shares, extras.people, boardLook()) { extra(extra.copy(shares = it)) } }
            Panel.BACK -> PanelBox("Повернення", done) {
                val asked = remember(amount, description, accountId, time) { initial.copy(amount = amount ?: 0, description = description, currency = currency.iso, time = time) }
                ua.monosync.common.BackEdit(extra.back, currency, boardLook(), find = { q -> extras.find(asked, q) }) { extra(extra.copy(back = it, alone = it == null)) }
            }
            Panel.MORE -> PanelBox("Ще", done, button = false) {
                Surface(shape = RoundedCornerShape(22.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        InfoLine("Джерело", when (initial.source) {
                            Source.NOTIFICATION -> when {
                                initial.monoId?.startsWith("imp:") == true -> "Сповіщення, звірено з випискою"
                                initial.monoId != null -> "Сповіщення, звірено з API"
                                else -> "Сповіщення"
                            }
                            Source.API -> "Monobank API"
                            Source.IMPORT -> "Виписка з файлу"
                            else -> "Вручну"
                        })
                        initial.mcc?.let { InfoLine("MCC", it.toString()) }
                        if (initial.operationAmount != null && initial.operationCurrency != null) InfoLine("Сума операції", Money.format(initial.operationAmount, Currency.byIso(initial.operationCurrency), signed = true))
                        initial.balanceAfter?.let { InfoLine("Баланс після", Money.format(it, initial.cur)) }
                        if (notionEnabled) InfoLine("Notion", when (initial.syncState) {
                            SyncState.SYNCED -> "Відправлено"
                            SyncState.PENDING -> "У черзі"
                            SyncState.ERROR -> "Помилка: ${initial.syncError ?: "невідома"}"
                            else -> "Не відправляється"
                        })
                    }
                }
                val leave = { close(initial.photo) }
                if (notionEnabled && initial.syncState != SyncState.SYNCED && account?.confirmed == true) Choice(false, { Badge(Icons.Rounded.CloudUpload, BLUE) }, "Надіслати в Notion", null) { onResend(initial); leave() }
                if (onOwnCash != null && initial.kind == Kind.INCOME && account?.isCash != true) Choice(false, { Badge(Icons.Rounded.Payments, GREEN) }, "Це моя готівка", null) { onOwnCash(initial); leave() }
                if (onMarkSubscription != null && initial.kind == Kind.EXPENSE) Choice(false, { Badge(Icons.Rounded.Autorenew, VIOLET) }, "Це підписка", null) { onMarkSubscription(initial); leave() }
                if (onLoan != null && initial.kind == Kind.EXPENSE) Choice(false, { Badge(Icons.Rounded.CreditScore, BLUE) }, "Це кредит або частини", null) { onLoan(initial); leave() }
                Choice(false, { Badge(Icons.Rounded.Delete, RED) }, "Видалити", null) { confirmDelete = true }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { close(initial.photo) }, sheetState = sheet, containerColor = scheme.surfaceContainerLow,
        sheetMaxWidth = if (wide) 900.dp else 640.dp, properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        // The sheet reads its own back setting only once, when it opens.
        BackHandler { if (panel != null) panel = null else scope.launch { sheet.hide() }.invokeOnCompletion { close(initial.photo) } }
        val body: @Composable () -> Unit = {
            AnimatedContent(panel, transitionSpec = { (slideInVertically(tween(260)) { it / 5 } + fadeIn(tween(200))) togetherWith fadeOut(tween(90)) }, label = "panel") { p -> if (p == null) tiles() else open(p) }
        }
        val pad = Modifier.fillMaxWidth().blur(blur).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 14.dp)
        if (wide) Row(pad, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(0.8f).verticalScroll(rememberScrollState())) { head() }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { body() }
        } else Column(pad.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.padding(horizontal = 4.dp)) { head() }
            body()
        }
    }

    if (viewing && (bill != null || picture != null)) ReceiptViewer(
        bill, pictures, photo != null, from, amount ?: 0, currency, categories, categoryId,
        onChange = { r -> receiptJson = r?.toJson(); if (r == null && photo == null) shot = null },
        onKeep = { on -> if (on) photo = shot else { photo = null; if (receipt == null) shot = null } },
        onDrop = { n -> photo = Photos.join(Photos.ids(photo).filterNot { receipts.file(it) == pictures.getOrNull(n) }) },
        onAddPhoto = album.gallery,
        onClose = { viewing = false },
    ) else if (viewing) LaunchedEffect(Unit) { viewing = false }

    slip?.let { (s, op, c) ->
        SlipDialog(s, op, c, { id -> accounts.firstOrNull { it.id == id }?.name.orEmpty() }, { slip = null }) { x ->
            x.sum?.let { amountText = Money.toDecimal(it).toPlainString() }
            x.time?.let { time = it }
            x.card?.let { if (incoming) accountId = it else transferId = it }
            x.given?.let { gave = it }
            // The fee found by its time has to move along.
            (x.fee ?: op.fee.takeIf { x.time != null && it > 0 })?.let { newFee = it }
            slip = null
        }
    }
    if (askPhoto) AlertDialog(
        onDismissRequest = { askPhoto = false },
        title = { Text("Зберегти фото разом із чеком?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (pictures.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pictures.forEach { AsyncImage(it, null, Modifier.heightIn(max = 200.dp).clip(RoundedCornerShape(16.dp))) }
                }
                receipt?.takeIf { it.uneven }?.let { r ->
                    val c = r.currency ?: currency
                    Text("Рядки дають ${Money.format(r.items.sumOf { it.amount }, c)}, а в чеку ${Money.format(r.total, c)}. Перевір, чи весь чек потрапив на фото", color = scheme.error)
                }
                Text("Фото буде поруч із чеком, його можна відкрити й завантажити.")
            }
        },
        confirmButton = { TextButton(onClick = { askPhoto = false }) { Text("Зберегти") } },
        dismissButton = { TextButton(onClick = { askPhoto = false; photo = initial.photo }) { Text("Не зберігати") } },
    )
    if (addCash) CashDialog(null, accounts, { sums -> onAddCash(sums) { accountId = it; panel = null } }, { addCash = false })
    if (newCategory) CategoryDialog(
        initial = null, currency = budgetCurrency, toNotion = notionCategories,
        onSave = { name, budget, group, icon -> onCreateCategory(name, budget, group, icon) { id -> if (id != categoryId && id !in tags) tap(id) } },
        onDelete = null, onDismiss = { newCategory = false },
    )
    if (pickDay) {
        val zone = ZoneId.systemDefault()
        val local = Instant.ofEpochMilli(time).atZone(zone)
        val state = rememberDatePickerState(initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDay = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { time = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().atTime(local.toLocalTime()).atZone(zone).toInstant().toEpochMilli() }
                    pickDay = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDay = false }) { Text("Скасувати") } },
        ) { DatePicker(state = state) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Видалити операцію?") },
        text = { Text(if (initial.notionPageId != null) "Рядок у Notion теж буде видалено." else "Це не вплине на Monobank.") },
        confirmButton = { TextButton(onClick = { onDelete(initial); confirmDelete = false; close(initial.photo) }) { Text("Видалити") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Скасувати") } },
    )
}

internal val aiInk = Brush.horizontalGradient(listOf(Color(0xFFE0559B), Color(0xFF8E7BFF), Color(0xFF3E9BFF)))

private fun kindIcon(k: String) = when (k) { Kind.INCOME -> Icons.Rounded.ArrowDownward; Kind.TRANSFER -> Icons.Rounded.SwapHoriz; else -> Icons.Rounded.ArrowUpward }
private fun kindName(k: String) = when (k) { Kind.INCOME -> "Надходження"; Kind.TRANSFER -> "Переказ"; else -> "Витрата" }
private fun kindTint(k: String) = when (k) { Kind.INCOME -> GREEN; Kind.TRANSFER -> BLUE; else -> RED }
private fun accountIcon(a: AccountEntity?) = when { a?.isJar == true -> Icons.Rounded.Savings; a?.isCash == true -> Icons.Rounded.Payments; else -> Icons.Rounded.CreditCard }

private fun shortDay(d: LocalDate): String = LocalDate.now().let { now ->
    when (d) { now -> tr("Сьогодні"); now.minusDays(1) -> tr("Вчора"); else -> DateTimeFormatter.ofPattern(if (d.year == now.year) "d MMM" else "d MMM yyyy", Uk).format(d) }
}

/** The kopecks stay in the shade. */
@Composable
private fun Sum(amount: Long?, currency: Currency, size: Int) {
    val scheme = MaterialTheme.colorScheme
    val s = Money.format(amount ?: 0, currency)
    val cents = Regex("[.,]\\d{2}(?!\\d)").findAll(s).lastOrNull()?.range
    val line = buildAnnotatedString {
        s.forEachIndexed { i, c -> if (cents != null && i in cents) withStyle(SpanStyle(color = scheme.onSurfaceVariant.copy(alpha = 0.55f))) { append(c) } else append(c) }
    }
    var fit by remember(s.length, size) { mutableStateOf(1f) }
    Text(
        line, style = bigNumber(size, if ((amount ?: 0) == 0L) scheme.onSurfaceVariant else scheme.onSurface).let { it.copy(fontSize = it.fontSize * fit) },
        maxLines = 1, softWrap = false, onTextLayout = { if (it.hasVisualOverflow && fit > 0.4f) fit *= 0.92f },
    )
}

@Composable
private fun Fact(icon: ImageVector?, text: String, tint: Color?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.height(34.dp).clip(CircleShape).background(tint?.copy(alpha = 0.2f) ?: scheme.surfaceContainerHighest).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        icon?.let { Icon(it, null, tint = tint ?: scheme.onSurface, modifier = Modifier.size(16.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CategoryChip(name: String, icon: ImageVector?, back: Color, ink: Color, modifier: Modifier = Modifier) = Row(
    modifier.height(36.dp).clip(CircleShape).background(back).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    icon?.let { Icon(it, null, tint = ink, modifier = Modifier.size(17.dp)) }
    Text(name, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Badge(icon: ImageVector, tint: Color, size: Int = 34) = Box(Modifier.size(size.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size((size * 0.56f).dp))
}

@Composable
private fun RowScope.InfoTile(icon: ImageVector, label: String, value: String, tint: Color, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(scheme.surfaceContainerHigh).clickable(onClick = onClick).padding(14.dp), verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Badge(icon, tint, 30)
            Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, onClick: () -> Unit) = Box(
    Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onClick), contentAlignment = Alignment.Center,
) { Icon(icon, tr(label), modifier = Modifier.size(26.dp)) }

@Composable
private fun Wide(text: String, icon: ImageVector?, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(onClick, modifier.height(56.dp), enabled = enabled, shape = CircleShape) {
    icon?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
    Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
}

@Composable
private fun PanelBox(title: String, onDone: () -> Unit, button: Boolean = true, label: String = "Готово", extra: @Composable RowScope.() -> Unit = {}, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            extra()
        }
        Column(Modifier.heightIn(max = (screenHeight() * if (isWide()) 0.6f else 0.5f).dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        if (button) Wide(label, null, Modifier.fillMaxWidth(), onClick = onDone)
        else TextButton(onDone, Modifier.align(Alignment.CenterHorizontally)) { Text("Назад") }
    }
}

@Composable
private fun Choice(on: Boolean, lead: @Composable () -> Unit, title: String, note: String?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(shape).background(if (on) scheme.primary.copy(alpha = 0.18f) else scheme.surfaceContainerHigh)
            .then(if (on) Modifier.border(2.dp, scheme.primary, shape) else Modifier).clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        lead()
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        note?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1) }
        if (on) Icon(Icons.Rounded.Check, null, tint = scheme.primary)
    }
}

/** Asks about a category of the user's own that the AI has recognised. */
@Composable
internal fun SortCard(title: String, note: String?, onNo: () -> Unit, onYes: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(scheme.surfaceContainerHigh).border(1.5.dp, aiInk, shape).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.AutoAwesome, null, tint = VIOLET, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        for ((label, main, act) in listOf(Triple("Ні", false, onNo), Triple("Так", true, onYes))) Box(
            Modifier.height(42.dp).clip(CircleShape).background(if (main) scheme.primary else scheme.surfaceContainerHighest).clickable(onClick = act).padding(horizontal = 16.dp), contentAlignment = Alignment.Center,
        ) { Text(label, color = if (main) scheme.onPrimary else scheme.onSurface, style = MaterialTheme.typography.labelLarge) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryPanel(
    all: List<CategoryEntity>, main: String?, tags: List<String>, proposal: CategoryEntity?, onTap: (String) -> Unit, onLead: (String) -> Unit,
    onYes: (CategoryEntity) -> Unit, onNo: (CategoryEntity) -> Unit, onNew: () -> Unit, onDone: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    val n = tags.size + if (main != null) 1 else 0
    PanelBox("Категорії", onDone, label = if (n > 0) "Готово · $n" else "Готово", extra = {
        Box(Modifier.size(44.dp).clip(CircleShape).background(scheme.surfaceContainerHighest).clickable { search = if (search == null) "" else null }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Search, tr("Пошук"), modifier = Modifier.size(21.dp)) }
    }) {
        proposal?.let { c -> SortCard(if (n == 0) "Це «${tr(c.name)}»?" else "Додати ще «${tr(c.name)}»?", null, { onNo(c) }, { onYes(c) }) }
        search?.let { OutlinedTextField(it, { v -> search = v }, placeholder = { Text("Назва категорії") }, singleLine = true, shape = CircleShape, modifier = Modifier.fillMaxWidth()) }
        val shown = all.filter { c -> search.isNullOrBlank() || c.name.contains(search!!.trim(), true) || tr(c.name).contains(search!!.trim(), true) }
        val columns = 4
        (shown + null).chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                row.forEach { c ->
                    val state = when { c == null -> 0; c.id == main -> 1; c.id in tags -> 2; else -> 0 }
                    val shape = RoundedCornerShape(20.dp)
                    Column(
                        Modifier.weight(1f).clip(shape).combinedClickable(
                            onClickLabel = c?.name?.let(::tr), onLongClickLabel = tr("Зробити головною"), onLongClick = { if (c != null) onLead(c.id) }, onClick = { if (c == null) onNew() else onTap(c.id) },
                        ).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box {
                            Box(
                                Modifier.then(if (state > 0) Modifier.border(2.5.dp, scheme.primary, RoundedCornerShape(23.dp)) else Modifier).padding(4.dp).size(54.dp).clip(RoundedCornerShape(19.dp))
                                    .background(if (c == null) scheme.surfaceContainerHighest else groupTint(c.groupKey, c.name)),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    c == null -> Icon(Icons.Rounded.Add, null, modifier = Modifier.size(25.dp))
                                    c.art() == null -> Text(c.name.trim().take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleLarge)
                                    else -> Icon(c.image(), null, tint = Color.White, modifier = Modifier.size(25.dp))
                                }
                            }
                            if (state > 0) Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-3).dp).size(24.dp).clip(CircleShape).background(scheme.surfaceContainerLow).padding(2.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                                Icon(if (state == 1) Icons.Rounded.Star else Icons.Rounded.Check, if (state == 1) tr("Головна категорія") else null, tint = scheme.onPrimary, modifier = Modifier.size(14.dp))
                            }
                        }
                        Text(c?.name ?: "Нова", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = if (state > 0) FontWeight.Bold else null, modifier = Modifier.padding(horizontal = 2.dp))
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("★ Головна рахується в аналітиці й лімітах. Щоб змінити її, утримуй іншу.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePanel(time: Long, onTime: (Long) -> Unit, onCalendar: () -> Unit, onDone: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val now = Instant.ofEpochMilli(time).atZone(zone)
    fun set(d: LocalDate, t: LocalTime) = onTime(d.atTime(t).atZone(zone).toInstant().toEpochMilli())
    val today = LocalDate.now()
    PanelBox("Дата", onDone) {
        listOf(today to "Сьогодні", today.minusDays(1) to "Вчора").forEach { (d, name) -> Choice(now.toLocalDate() == d, { Badge(Icons.Rounded.CalendarMonth, BLUE) }, name, null) { set(d, now.toLocalTime()) } }
        val far = now.toLocalDate().let { it != today && it != today.minusDays(1) }
        Choice(far, { Badge(Icons.Rounded.CalendarMonth, VIOLET) }, "Інша дата", if (far) shortDay(now.toLocalDate()) else null, onCalendar)
        var clock by rememberSaveable { mutableStateOf(false) }
        Choice(false, { Badge(Icons.Rounded.Schedule, GREEN) }, "Час", timeOf(time)) { clock = !clock }
        if (clock) {
            val state = rememberTimePickerState(now.hour, now.minute, true)
            LaunchedEffect(state.hour, state.minute) { if (state.hour != now.hour || state.minute != now.minute) set(now.toLocalDate(), LocalTime.of(state.hour, state.minute)) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimeInput(state) }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
    }
}
