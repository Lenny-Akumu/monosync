package ua.monosync.core.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class OwnShelfTest {
    private val id = { p: String -> p.takeIf { it != "gone" }?.substringBefore('#') }
    private val ten = (10 downTo 1).map { "p$it" }

    @Test fun `new ones go first and repeats are skipped`() {
        assertEquals(listOf("b", "a"), OwnShelf.put(listOf("a"), listOf("b", "a", "a#2", "gone"), emptySet(), id))
        assertEquals("a", OwnShelf.same(listOf("b", "a"), "a#2", id))
        assertEquals(null, OwnShelf.same(listOf("b", "a"), "a", id))
    }

    @Test fun `the oldest unused one leaves`() {
        assertEquals(listOf("new") + ten.dropLast(1), OwnShelf.put(ten, listOf("new"), emptySet(), id))
        assertEquals(listOf("new") + ten - "p2", OwnShelf.put(ten, listOf("new"), setOf("p1"), id))
    }

    @Test fun `nothing moves while the cards stay the same`() {
        val many = (1..12).map { "c$it" }
        val one = OwnShelf.put(emptyList(), many, many.toSet(), id)
        assertEquals(one, OwnShelf.put(one, many, many.toSet(), id))
    }
}
