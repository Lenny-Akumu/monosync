package ua.monosync.core

/** Keyword matching on whole words, tolerant to Latin/Cyrillic look-alike letters. */
internal object Words {
    private val latinToCyr = mapOf(
        'a' to 'а', 'b' to 'в', 'c' to 'с', 'e' to 'е', 'h' to 'н', 'i' to 'і', 'k' to 'к',
        'm' to 'м', 'o' to 'о', 'p' to 'р', 't' to 'т', 'x' to 'х', 'y' to 'у',
    )
    private val cyrToLatin = latinToCyr.entries.associate { (l, c) -> c to l }
    private val token = Regex("\\p{L}+")

    /** Lowercases and rewrites words that mix scripts ("Сiльпо", "ATБ") into a single script. */
    fun fold(s: String): String =
        token.replace(s.lowercase().replace('’', '\'').replace('ʼ', '\'')) { m ->
            val w = m.value
            val cyr = w.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.CYRILLIC }
            val lat = w.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }
            if (cyr == 0 || lat == 0) return@replace w
            val toCyr = when {
                w.any { it in 'а'..'ї' && it !in cyrToLatin } -> true
                w.any { it in 'a'..'z' && it !in latinToCyr } -> false
                else -> cyr >= lat
            }
            val map = if (toCyr) latinToCyr else cyrToLatin
            w.map { map[it] ?: it }.joinToString("")
        }

    /** A keyword ending with `*` matches as a word prefix, otherwise as a whole word. */
    fun regex(keyword: String): Regex {
        val prefix = keyword.endsWith("*")
        val body = Regex.escape(fold(keyword.removeSuffix("*")))
        return Regex("(?<![\\p{L}\\p{N}])$body" + if (prefix) "" else "(?![\\p{L}\\p{N}])")
    }

    fun matcher(keywords: List<String>): (String) -> Boolean {
        val rx = keywords.map { regex(it) }
        return { text -> fold(text).let { t -> rx.any { it.containsMatchIn(t) } } }
    }
}
