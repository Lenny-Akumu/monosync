package ua.monosync.core

import java.security.MessageDigest

/** Ids of statement rows from a file: the phone and the PC name them differently, so each one checks both. */
class ImportIds(private val source: String) {
    class Ids(val phone: String, val pc: String, private val earlier: List<String>) {
        val all get() = listOf(phone, pc) + earlier
    }

    private val repeats = HashMap<String, Int>()

    fun next(r: StatementRow): Ids {
        fun phone(time: Long) = "$source|${r.card}|$time|${r.amountMinor}|${r.description}"
        fun pc(time: Long) = "$source|${r.card}|${r.currency}|$time|${r.amountMinor}|${r.description}"
        fun count(print: String) = repeats.merge(print, 1, Int::plus)!!
        fun mark(print: String, n: Int) = if (n > 1) "$print|$n" else print
        val a = count("p" + phone(r.time)); val b = count("c" + pc(r.time))
        fun onPhone(time: Long) = "imp:" + hex("SHA-1", mark(phone(time), a))
        fun onPc(time: Long) = "imp:" + hex("SHA-256", mark(pc(time), b)).take(32)
        return Ids(onPhone(r.time), onPc(r.time), r.localTime?.let { listOf(onPhone(it), onPc(it)) }.orEmpty())
    }

    private fun hex(kind: String, s: String) = MessageDigest.getInstance(kind).digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
