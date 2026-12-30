package ua.monosync.core

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class BugReportTest {
    @Test fun removesPersonalData() {
        val s = BugReport.clean("someone@mail.com: 1 248,55 ₴ на 4441 1144 0000 4417, UA213223130000026007233566001, key uAbC12dEf34GhI56jKl78MnO, https://x.y/z?token=abc")
        listOf("someone", "1 248", "4417", "2132", "uAbC", "token").forEach { assertFalse("$it in $s", it in s) }
        assertTrue("https://x.y/z" in s)
        assertEquals("HTTP 429, IllegalStateException", BugReport.clean("HTTP 429, IllegalStateException").replace("#", "429"))
    }

    @Test fun keepsCodeLines() {
        val t = BugReport.trace("java.lang.IllegalStateException: card 444111223344\n\tat ua.monosync.ui.AppRoot.kt(AppRoot.kt:1028)")
        assertTrue("AppRoot.kt:1028" in t)
        assertFalse("4441" in t)
    }

    @Test fun linkFitsTheBrowser() {
        val body = BugReport.body("Не працює синхронізація", "1.0.1", "Pixel", List(8) { "Помилка номер $it ".repeat(20) }, "x\n" + "\tat a.b.c(D.kt:1)\n".repeat(400))
        val url = BugReport.url("Не працює", body)
        assertTrue("${url.length}", url.length < 7500)
        assertEquals(0, Regex("%60%60%60").findAll(url).count() % 2)
    }
}
