package ua.monosync.core

/** Reminders some days before a payment, each of the chosen days once. */
object Remind {
    val choices = listOf(0, 1, 2, 3, 5, 7)

    /** The chosen day that [left] days before the payment belong to; a missed one is told later. */
    fun step(days: Set<Int>, left: Int): Int? = if (left < 0) null else days.filter { it >= left }.minOrNull()

    /** [told] keeps the date of the payment and, in its last digit, the step already told. */
    fun isNew(told: Long, due: Long, step: Int) = told - due !in 0..step.toLong()
    fun mark(due: Long, step: Int) = due + step

    fun save(days: Set<Int>) = days.sorted().joinToString(",")
    fun load(s: String?): Set<Int>? = s?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet()?.takeIf { it.isNotEmpty() }
}
