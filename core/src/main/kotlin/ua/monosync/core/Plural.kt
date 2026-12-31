package ua.monosync.core

object Plural {
    fun form(n: Long, one: String, few: String, many: String): String {
        val a = kotlin.math.abs(n)
        val d = a % 10
        val dd = a % 100
        return when {
            dd in 11..14 -> many
            d == 1L -> one
            d in 2..4 -> few
            else -> many
        }
    }

    fun uk(n: Long, one: String, few: String, many: String) = "$n ${form(n, one, few, many)}"
    fun uk(n: Int, one: String, few: String, many: String) = uk(n.toLong(), one, few, many)

    private val single = Regex("(\\d1) (day|transaction|card|jar|account|purchase|time|item|envelope|category)\\b")
    /** "31 день" has the form of "1 день", in English it is "31 days". */
    fun english(s: String) = if ("1 " !in s) s else single.replace(s) { m -> m.groupValues[1] + " " + m.groupValues[2].let { if (it.endsWith("y") && it != "day") it.dropLast(1) + "ies" else it + "s" } }

    fun days(n: Int) = uk(n, "день", "дні", "днів")
    fun ops(n: Int) = uk(n, "операція", "операції", "операцій")
}
