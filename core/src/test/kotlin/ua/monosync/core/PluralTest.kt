package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PluralTest {
    @Test
    fun forms() {
        assertEquals("1 день", Plural.days(1))
        assertEquals("2 дні", Plural.days(2))
        assertEquals("5 днів", Plural.days(5))
        assertEquals("11 днів", Plural.days(11))
        assertEquals("14 днів", Plural.days(14))
        assertEquals("21 день", Plural.days(21))
        assertEquals("22 дні", Plural.days(22))
        assertEquals("112 днів", Plural.days(112))
        assertEquals("0 операцій", Plural.ops(0))
        assertEquals("101 операція", Plural.ops(101))
    }
}
