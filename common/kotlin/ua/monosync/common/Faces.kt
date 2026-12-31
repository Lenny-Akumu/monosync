package ua.monosync.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import ua.monosync.core.SubIcon
import ua.monosync.core.SubscriptionDetector

/** Pictures of people and shops by the key of their name. */
val LocalFaces = compositionLocalOf<Map<String, String>> { emptyMap() }

// Transfers: a person may be called like a service.
private val transfers = setOf(4829, 6010, 6011, 6012, 6051, 6536, 6537, 6538, 6540)
private val money = setOf("wise", "revolut", "paypal")

/** Whether money went to a person or a card and not to a shop. */
fun toPerson(mcc: Int?) = mcc in transfers

/** A site logo gives way to what the user picked for the subscription, everything else is stronger. */
fun allFaces(subs: Map<String, String>, book: ua.monosync.core.ai.SortBook): Map<String, String> {
    val (logos, own) = book.faces.entries.partition { SubIcon.parse(it.value).logo != null }
    return logos.associate { it.toPair() } + subs + own.associate { it.toPair() }
}

/** What to draw for [name] in a list: the user's or the bank's picture, or a service logo; null leaves the usual icon. */
@Composable
fun faceOf(name: String, spent: Boolean, mcc: Int?): String? {
    val all = LocalFaces.current
    return remember(name, spent, mcc, all) {
        all[SubscriptionDetector.key(name)]?.let { return@remember it }
        val b = if (spent) brandOf(name) else null
        if (b?.path != null && (mcc !in transfers || b.id in money)) SubIcon(picture = SubIcon.BRAND + b.id).text() else null
    }
}
