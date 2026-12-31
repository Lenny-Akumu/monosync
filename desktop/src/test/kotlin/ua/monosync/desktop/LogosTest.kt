package ua.monosync.desktop

import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.monosync.common.brandOf
import ua.monosync.common.shopLogos
import ua.monosync.core.SubIcon
import ua.monosync.core.ai.SortBook

class LogosTest {
    private fun png(side: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()

    @Test fun `shops get logos once`() {
        ua.monosync.common.decodePicture = { b -> org.jetbrains.skia.Image.makeFromEncoded(b).toComposeImageBitmap() }
        val asked = ArrayList<String>()
        val names = listOf("Сільпо", "Render", "АТБ", "Rozetka", "Іван П.", "Netflix")
        val got = shopLogos(names, SortBook()) { s -> asked += s; when (s) { "silpo.ua" -> png(64); "atbmarket.com" -> png(16); else -> null } }
        assertEquals(listOf("silpo.ua", "atbmarket.com", "rozetka.com.ua"), asked)
        val book = SortBook().with(got)
        assertEquals(1, book.faces.size)
        assertTrue(SubIcon.parse(book.faces.values.single()).logo != null)
        assertEquals(emptyMap<String, String>(), shopLogos(names, book) { error("asked again") })
    }

    @Test fun `no connection leaves shops for later`() =
        assertEquals(emptyMap<String, String>(), shopLogos(listOf("Сільпо"), SortBook()) { throw IOException() })

    @Test fun `plain words are a service only as the whole name`() {
        for (n in listOf("Render", "RENDER.COM", "render.com", "Railway", "NETLIFY.COM", "Netlify Inc")) assertTrue(n, brandOf(n)?.path != null)
        for (n in listOf("Render Farm Studio", "Box of coffee", "Target Львів", "Іван Shell", "The Signal bar")) assertNull(n, brandOf(n))
    }
}
