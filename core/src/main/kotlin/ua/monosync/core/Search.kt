package ua.monosync.core

import kotlin.math.abs

enum class SearchKind(val title: String) {
    PAGE("Сторінки"), TOOL("Функції й налаштування"), CARD("Картки й готівка"), JAR("Банки"), LOAN("Кредити"), SUB("Підписки"),
    CATEGORY("Категорії"), BANK("Мої банки"), CHAT("Чати з ШІ"),
}

/** Something the search can open. [go] says where, [spot] names the row to show there. */
data class SearchItem(
    val kind: SearchKind, val title: String, val hint: String = "", val words: String = "", val go: String = "", val spot: String? = null,
    val id: String = "", val sum: String? = null,
)

/** Finds by every word of the query: beginnings of words, other endings, small typos and the wrong keyboard layout. */
class SearchBook(private val items: List<SearchItem>, tr: (String) -> String = { it }) {
    private class Line(val item: SearchItem, val title: List<String>, val full: Set<String>, val more: List<String>)

    private val lines = items.map { i ->
        val names = setOf(i.title, tr(i.title))
        Line(i, names.flatMap(::split), names.mapTo(HashSet()) { split(it).joinToString(" ") }, (listOf(i.hint, tr(i.hint)) + i.words).flatMap(::split))
    }

    fun find(query: String): List<SearchItem> {
        val said = split(query)
        if (said.isEmpty()) return emptyList()
        return look(said).ifEmpty { look(split(otherKeys(query))) }
    }

    private fun look(said: List<String>): List<SearchItem> {
        val words = said.filter { it !in EMPTY }.ifEmpty { said }
        if (words.isEmpty()) return emptyList()
        val whole = said.joinToString(" ")
        return lines.mapNotNull { l ->
            var score = 0
            for (w in words) score += maxOf(l.title.maxOfOrNull { fit(w, it) * 3 } ?: 0, l.more.maxOfOrNull { fit(w, it) } ?: 0).also { if (it == 0) return@mapNotNull null }
            l.item to score * 10 / words.size + if (whole in l.full) 100 else 0
        }.sortedByDescending { it.second }.let { all -> all.filter { it.second * 4 >= all.first().second } }.map { it.first }
    }

    companion object {
        private val token = Regex("[\\p{L}\\p{N}]+")
        private val EMPTY = "де як в у на з із і й та або до для мій моя моє мої мене покажи показати знайди знайти відкрий відкрити зміни змінити поміняти налаштувати увімкнути вимкнути where how the a my to in on of show find open change set".split(' ').flatMapTo(HashSet()) { split(it) }
        private const val UK = "йцукенгшщзхїфівапролджєячсмитьбю"
        private const val EN = "qwertyuiop[]asdfghjkl;'zxcvbnm,."

        internal fun split(s: String): List<String> =
            token.findAll(Words.fold(s).replace("'", "").replace('ґ', 'г').replace('ё', 'е').replace('и', 'і').replace('ы', 'і').replace('э', 'е').replace('є', 'е')).map { it.value }.toList()

        /** "rhtlbn" typed instead of "кредит", and the other way round. */
        internal fun otherKeys(s: String): String {
            val latin = s.any { it.lowercaseChar() in 'a'..'z' }
            val (from, to) = if (latin) EN to UK else UK to EN
            return s.lowercase().map { c -> from.indexOf(c).let { if (it < 0) c else to[it] } }.joinToString("")
        }

        private fun fit(w: String, of: String): Int = when {
            of == w -> 10
            of.startsWith(w) -> 8
            w.any(Char::isDigit) -> 0
            w.length >= 4 && of.startsWith(stem(w)) && of.length - w.length <= 3 -> 6
            w.length >= 4 && w in of -> 4
            w.length >= 5 && close(w, of) -> 3
            else -> 0
        }

        private fun stem(w: String) = w.dropLast(if (w.length >= 7) 2 else 1)

        /** One wrong letter, two in a long word; the word may still be unfinished. */
        private fun close(w: String, of: String): Boolean {
            val most = if (w.length >= 8) 2 else 1
            return (-1..1).any { d -> (w.length + d).let { n -> n in 1..of.length && far(w, of.take(n), most) <= most } }
        }

        private fun far(a: String, b: String, most: Int): Int {
            if (a[0] != b[0] || abs(a.length - b.length) > most) return most + 1
            var row = IntArray(b.length + 1) { it }
            var before = row
            for (i in 1..a.length) {
                val next = IntArray(b.length + 1)
                next[0] = i
                for (j in 1..b.length) {
                    next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) next[j] = minOf(next[j], before[j - 2] + 1)
                }
                before = row; row = next
            }
            return row[b.length]
        }
    }
}
