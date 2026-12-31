package ua.monosync.ui.components

import ua.monosync.data.db.aside
import ua.monosync.data.db.cost
import ua.monosync.data.db.more
import ua.monosync.common.spot
import ua.monosync.ui.theme.LocalLook
import ua.monosync.common.avatarTint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalAtm
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalGroceryStore
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Redeem
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ua.monosync.common.CatIcons
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isLimit
import ua.monosync.data.db.isJar
import ua.monosync.ui.theme.LocalMoneyColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val Uk: Locale get() = ua.monosync.i18n.L10n.locale

fun CategoryEntity.art() = CatIcons.of(icon, groupKey, name)
fun CategoryEntity.image(): ImageVector = art()?.image ?: Icons.Rounded.Category

fun iconFor(tx: TransactionEntity, category: CategoryEntity?): ImageVector = when (tx.kind) {
    Kind.INCOME -> Icons.Rounded.Payments
    Kind.TRANSFER -> if (tx.isLimit) Icons.Rounded.CreditCard else Icons.Rounded.SwapHoriz
    else -> if (category != null) category.image() else Icons.Rounded.AttachMoney
}

@Composable
fun amountColor(tx: TransactionEntity): Color = when (tx.kind) {
    Kind.INCOME -> LocalMoneyColors.current.income
    Kind.TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.onSurface
}

@Composable
fun IconBadge(icon: ImageVector, container: Color, content: Color, size: Dp = 44.dp, corner: Dp = 14.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner)).background(container),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = content, modifier = Modifier.size(size * 0.5f)) }
}

@Composable
fun SyncGlyph(state: String, modifier: Modifier = Modifier) {
    val (icon, tint) = when (state) {
        SyncState.SYNCED -> Icons.Rounded.CloudDone to MaterialTheme.colorScheme.primary
        SyncState.PENDING -> Icons.Rounded.CloudUpload to MaterialTheme.colorScheme.onSurfaceVariant
        SyncState.ERROR -> Icons.Rounded.ErrorOutline to MaterialTheme.colorScheme.error
        else -> Icons.Rounded.CloudOff to MaterialTheme.colorScheme.outlineVariant
    }
    val label = when (state) {
        SyncState.SYNCED -> "Відправлено в Notion"
        SyncState.PENDING -> "У черзі в Notion"
        SyncState.ERROR -> "Помилка відправлення в Notion"
        else -> "Не відправляється в Notion"
    }
    Icon(icon, label, tint = tint, modifier = modifier.size(14.dp))
}

@Composable
fun TxRow(
    tx: TransactionEntity,
    account: AccountEntity?,
    category: CategoryEntity?,
    transferTo: AccountEntity?,
    showSync: Boolean,
    more: List<String> = emptyList(),
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    fun name(a: AccountEntity?) = ua.monosync.i18n.tr(a?.name ?: "?")
    val doubles = ua.monosync.ui.LocalDoubles.current
    val subtitle = buildString {
        if (tx.id in doubles) append(ua.monosync.i18n.tr("Дублікат?")).append(" · ")
        when (tx.kind) {
            Kind.TRANSFER -> if (tx.transferAccountId == null) append(name(account)) else if (tx.amount < 0) append("${name(account)} → ${name(transferTo)}") else append("${name(transferTo)} → ${name(account)}")
            Kind.INCOME -> append(if (tx.more.back != null) "Повернення" else if (ua.monosync.ui.LocalInsights.current?.data?.pays?.contains("${tx.id}") == true) "Зарплата" else "Надходження")
            else -> (listOf(category?.name ?: "Без категорії") + more).joinTo(this) { ua.monosync.i18n.tr(it) }
        }
        append(" · ")
        append(timeOf(tx.time))
        if (tx.kind != Kind.TRANSFER && account != null) append(" · ").append(name(account))
        if (tx.extra != null) {
            if (tx.kind == Kind.EXPENSE && tx.aside > 0) append(" · ").append(ua.monosync.i18n.tr(if (tx.more.shares.isEmpty()) "Повернуто ${Money.formatShort(tx.aside, tx.cur)}" else "Твоє ${Money.formatShort(tx.cost, tx.cur)}"))
            if (tx.more.marks.isNotEmpty()) append(" · ").append(tx.more.marks.joinToString(", "))
        }
    }
    val doubted = tx.id in doubles
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = if (doubted) ua.monosync.common.DoubleTint.copy(alpha = 0.18f).compositeOver(scheme.surfaceContainerLow) else scheme.surfaceContainerLow),
        leadingContent = { ua.monosync.common.Doubted(doubted) {
            val face = if (tx.kind == Kind.TRANSFER) null else ua.monosync.common.faceOf(tx.description, tx.kind == Kind.EXPENSE, tx.mcc)
            if (face != null) ua.monosync.common.SubCircle(tx.description, face, if (LocalLook.current.premium) 46.dp else 44.dp, font = MaterialTheme.typography.bodyMedium.fontFamily)
            else if (LocalLook.current.premium) CashAvatar(tx, category, transferTo?.isJar == true || account?.isJar == true)
            else IconBadge(
                if (tx.kind == Kind.TRANSFER && (transferTo?.isJar == true || account?.isJar == true)) Icons.Rounded.Savings else iconFor(tx, category),
                if (tx.kind == Kind.INCOME) scheme.tertiaryContainer else scheme.secondaryContainer,
                if (tx.kind == Kind.INCOME) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
            )
        } },
        headlineContent = { Text(tx.description, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (LocalLook.current.premium && tx.kind == Kind.EXPENSE) Money.format(-tx.amount, tx.cur) else Money.format(tx.amount, tx.cur, signed = true),
                    style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")),
                    color = amountColor(tx),
                    fontWeight = FontWeight.SemiBold,
                )
                if (tx.operationAmount != null && tx.operationCurrency != null) {
                    Text(
                        Money.format(tx.operationAmount, Currency.byIso(tx.operationCurrency)),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else if (showSync) {
                    SyncGlyph(tx.syncState)
                }
            }
        },
    )
}

private fun shop(tx: TransactionEntity) = tx.kind == Kind.EXPENSE && !ua.monosync.common.toPerson(tx.mcc)

@Composable
private fun CashAvatar(tx: TransactionEntity, category: CategoryEntity?, jar: Boolean) = Box(
    Modifier.size(46.dp).clip(CircleShape).background(if (shop(tx)) ua.monosync.common.groupTint(category?.groupKey, category?.name ?: "Без категорії") else avatarTint(tx.description)),
    contentAlignment = Alignment.Center,
) {
    if (tx.kind == Kind.TRANSFER) Icon(if (jar) Icons.Rounded.Savings else iconFor(tx, null), null, tint = Color.White, modifier = Modifier.size(22.dp))
    else if (shop(tx)) Icon(iconFor(tx, category), null, tint = Color.White, modifier = Modifier.size(22.dp))
    else Text(tx.description.trim().take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
}

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dateTimeFmt get() = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Uk)

fun timeOf(time: Long): String = timeFmt.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Сьогодні"
        today.minusDays(1) -> "Вчора"
        else -> {
            val pattern = if (day.year == today.year) "d MMMM, EEEE" else "d MMMM yyyy"
            DateTimeFormatter.ofPattern(pattern, Uk).format(day)
        }
    }
}

fun dateTimeOf(time: Long): String = dateTimeFmt.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.spot(text).padding(start = 8.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** Rounded group of rows, like Pixel settings. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) { Column { content() } }
}

@Composable
fun GroupDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.surface, thickness = 2.dp)

@Composable
fun SettingRow(
    icon: ImageVector?,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    tint: Color? = null,
) {
    ListItem(
        modifier = Modifier.spot(title.substringAfter("  ")).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = icon?.let { ic -> @Composable {
            if (tint == null) Icon(ic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint), contentAlignment = Alignment.Center) { Icon(ic, null, Modifier.size(21.dp), tint = Color.White) }
        } },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { sub -> @Composable { Text(sub, style = MaterialTheme.typography.bodySmall) } },
        trailingContent = trailing,
    )
}

@Composable
fun <T> SelectDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    noneLabel: String? = null,
    onNone: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (noneLabel != null && onNone != null) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .selectable(selected = selected == null, role = Role.RadioButton) { onNone(); onDismiss() }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected == null, onClick = null)
                            Text(noneLabel)
                        }
                    }
                }
                items(options) { o ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .selectable(selected = o == selected, role = Role.RadioButton) { onSelect(o); onDismiss() }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = o == selected, onClick = null)
                        Text(label(o))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрити") } },
    )
}

data class Slice(val label: String, val value: Long, val color: Color)

@Composable
fun Donut(slices: List<Slice>, modifier: Modifier = Modifier, thickness: Dp = 22.dp, track: Color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    Canvas(modifier) {
        val stroke = thickness.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
        var start = -90f
        val gap = if (slices.size > 1) 2.5f else 0f
        slices.forEach { s ->
            val sweep = 360f * s.value / total
            if (sweep > gap) {
                drawArc(s.color, start + gap / 2, sweep - gap, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
            }
            start += sweep
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape).background(color))
    }
}

@Composable
fun Dot(color: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(color))

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))
