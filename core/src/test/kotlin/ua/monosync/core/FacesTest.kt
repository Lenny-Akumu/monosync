package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.monosync.core.ai.SortBook

class FacesTest {
    @Test fun keepsPicturesByName() {
        val b = SortBook(mapOf("y|сільпо" to "їжа")).face("Іван  Петренко", "|photo:x")
        assertEquals("|photo:x", b.faces[SubscriptionDetector.key("ІВАН ПЕТРЕНКО")])
        assertEquals("їжа", b.map["y|сільпо"])
        assertTrue(b.face("Іван Петренко", null).faces.isEmpty())
        assertEquals(b.map, b.face("***", "|letter").map)
    }
}
