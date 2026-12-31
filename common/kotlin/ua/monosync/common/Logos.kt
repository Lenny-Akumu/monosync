package ua.monosync.common

import java.io.IOException
import java.util.Base64
import ua.monosync.core.ShopSites
import ua.monosync.core.SubIcon
import ua.monosync.core.SubscriptionDetector
import ua.monosync.core.ai.SortBook

/** Logos for the shops in [names], as additions to the book; stops when there is no connection. */
fun shopLogos(names: List<String>, book: SortBook, free: (String) -> Boolean = { false }, load: (String) -> ByteArray? = ShopSites::load): Map<String, String> {
    val today = System.currentTimeMillis() / 86_400_000L
    val out = HashMap<String, String>()
    for ((name, site) in ShopSites.wanted(names.filter { brandOf(it)?.path == null }, book, today, free = free)) {
        val b = try { load(site) } catch (_: IOException) { break }
        val fine = b != null && runCatching { decodePicture(b) }.getOrNull()?.let { it.width >= 32 && it.height >= 32 } == true
        if (fine) out[SortBook.FACE + SubscriptionDetector.key(name)] = SubIcon(picture = SubIcon.LOGO + Base64.getEncoder().encodeToString(b)).text()!!
        else ShopSites.tried(name, today).let { (k, v) -> out[k] = v }
    }
    return out
}
