package ua.monosync.core

import kotlin.math.abs

/** A line on the photo number [part]; [again] means the model takes it for the same printed line as on another photo. */
class SeenLine(val item: ReceiptItem, val part: Int, val again: Boolean = false)

/** One long receipt taken in several photos that overlap. */
object ReceiptParts {
    const val MAX = 5
    private const val TRIES = 20_000

    /** Lines printed once are counted once, equal purchases stay; the printed [total] decides when it can. */
    fun join(lines: List<SeenLine>, total: Long?, marked: Boolean): List<ReceiptItem> {
        val own = lines.filter { !it.again }.map { it.item }
        if (marked && fits(own, total)) return own
        val parts = ArrayList<MutableList<ReceiptItem>>()
        lines.forEachIndexed { i, l -> if (i == 0 || lines[i - 1].part != l.part) parts += mutableListOf(l.item) else parts.last() += l.item }
        if (parts.size < 2) return own

        val longest = parts.drop(1).fold(parts[0].toList()) { all, p -> all + p.drop(seams(all, p).first()) }
        if (fits(longest, total)) return longest
        if (total != null) {
            var left = TRIES
            fun search(all: List<ReceiptItem>, n: Int): List<ReceiptItem>? {
                if (left-- <= 0) return null
                if (n == parts.size) return all.takeIf { fits(it, total) }
                return seams(all, parts[n]).firstNotNullOfOrNull { search(all + parts[n].drop(it), n + 1) }
            }
            search(parts[0], 1)?.let { return it }
        }
        val cut = lines.size - longest.size
        return if (marked && (own.size < lines.size || cut < 2)) own else longest
    }

    /** How many first lines of [next] can be the last lines of [all], the most first; 0 is always there. */
    private fun seams(all: List<ReceiptItem>, next: List<ReceiptItem>) =
        (minOf(all.size, next.size) downTo 0).filter { n -> (0 until n).all { same(all[all.size - n + it], next[it]) } }

    // Cash is rounded, so the total may differ from the lines by some kopecks.
    private fun fits(items: List<ReceiptItem>, total: Long?) = total != null && abs(items.sumOf { it.amount } - total) <= 25

    private fun same(a: ReceiptItem, b: ReceiptItem): Boolean {
        if (a.amount != b.amount) return false
        val x = pairs(a.name); val y = pairs(b.name)
        return x == y || 2 * x.intersect(y).size >= (x.size + y.size) / 2
    }

    private fun pairs(s: String) = s.lowercase().filter(Char::isLetterOrDigit).windowed(2, partialWindows = true).toSet()
}
