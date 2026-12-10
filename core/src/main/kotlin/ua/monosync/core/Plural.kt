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

    fun days(n: Int) = uk(n, "день", "дні", "днів")
    fun ops(n: Int) = uk(n, "операція", "операції", "операцій")
}
