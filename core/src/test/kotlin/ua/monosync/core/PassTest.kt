package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassTest {
    @Test fun lengths() {
        assertFalse(Pass.fits("123", true)); assertTrue(Pass.fits("1234", true)); assertTrue(Pass.fits("12345678", true))
        assertFalse(Pass.fits("123456789", true)); assertFalse(Pass.fits("12a4", true)); assertFalse(Pass.fits("١٢٣٤", true))
        assertFalse(Pass.fits("abc", false)); assertFalse(Pass.fits("    ", false)); assertTrue(Pass.fits("мій пароль", false))
    }

    @Test fun onlyTheRightOne() {
        val pin = Pass.make("0427", true)
        assertTrue(Pass.isPin(pin)); assertEquals(4, Pass.size(pin))
        assertTrue(Pass.check(pin, "0427")); assertFalse(Pass.check(pin, "427")); assertFalse(Pass.check(pin, "04270")); assertFalse(Pass.check(pin, ""))
        assertNotEquals(pin, Pass.make("0427", true))
        val word = Pass.make("Їжак і 🦔", false)
        assertFalse(Pass.isPin(word)); assertEquals(64, Pass.size(word)); assertTrue(Pass.check(word, "Їжак і 🦔")); assertFalse(Pass.check(word, "їжак і 🦔"))
        assertFalse(Pass.check("зіпсовано", "0427")); assertFalse(Pass.check("pin4:x:y:z", "0427"))
    }

    @Test fun missesCostTime() {
        assertEquals(0, Pass.pause(4)); assertEquals(30_000, Pass.pause(5)); assertEquals(60_000, Pass.pause(6)); assertEquals(900_000, Pass.pause(50))
    }
}
