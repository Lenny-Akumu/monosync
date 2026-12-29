package ua.monosync.desktop

import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlin.math.sqrt
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiFile

private val kinds = (AiFile.PHOTO - "heic") + AiFile.TEXT + "xlsx" + "pdf"

fun pickFiles(): List<File> {
    val d = FileDialog(null as Frame?, tr("Фото або файл"), FileDialog.LOAD)
    d.isMultipleMode = true
    d.setFilenameFilter { _, n -> AiFile.ext(n) in kinds }
    if (System.getProperty("os.name").lowercase().contains("win")) d.file = kinds.joinToString(";") { "*.$it" }
    d.isVisible = true
    return d.files.toList()
}

fun aiFile(f: File): AiFile {
    if (f.length() > AiFile.MAX_BYTES) throw AiException("Файл завеликий, до 20 МБ")
    return aiFile(f.name, runCatching { f.readBytes() }.getOrElse { throw AiException("Не вдалося прочитати файл") })
}

fun aiFile(name: String, bytes: ByteArray): AiFile = when (AiFile.ext(name)) {
    in AiFile.PHOTO -> AiFile(name, listOf(photoJpeg(bytes)))
    "pdf" -> pdf(name, bytes)
    else -> AiFile.text(name, bytes) ?: throw AiException("Такий файл ШІ не прочитає. Підійдуть фото, PDF, Excel, CSV і текст")
}

/** Short documents go as pictures of the pages, long ones also as text. */
private fun pdf(name: String, bytes: ByteArray): AiFile = try {
    Loader.loadPDF(bytes).use { d ->
        val r = PDFRenderer(d)
        val pages = (0 until minOf(d.numberOfPages, AiFile.MAX_PAGES)).map { photoJpeg(r.renderImageWithDPI(it, 130f, ImageType.RGB).png()) }
        val text = if (d.numberOfPages > AiFile.MAX_PAGES) PDFTextStripper().getText(d).take(60_000).ifBlank { null } else null
        AiFile(name, pages, text)
    }
} catch (e: AiException) {
    throw e
} catch (e: Exception) {
    throw AiException("Не вдалося відкрити PDF. Можливо, він захищений паролем")
}

private fun BufferedImage.png() = ByteArrayOutputStream().also { ImageIO.write(this, "png", it) }.toByteArray()

/** Puts a picture into the clipboard. */
fun copyImage(png: ByteArray) {
    val a = ImageIO.read(png.inputStream())
    val b = BufferedImage(a.width, a.height, BufferedImage.TYPE_INT_RGB)
    b.createGraphics().run { drawImage(a, 0, 0, null); dispose() }
    val box = object : java.awt.datatransfer.Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.imageFlavor
        override fun getTransferData(f: DataFlavor): Any = if (isDataFlavorSupported(f)) b else throw java.awt.datatransfer.UnsupportedFlavorException(f)
    }
    Toolkit.getDefaultToolkit().systemClipboard.setContents(box, null)
}

/** Files or a picture from the clipboard; null when there is only text. */
fun pasted(): (() -> List<AiFile>)? = runCatching {
    val c = Toolkit.getDefaultToolkit().systemClipboard
    when {
        c.isDataFlavorAvailable(DataFlavor.javaFileListFlavor) -> (c.getData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>().let { l -> { l.map(::aiFile) } }
        c.isDataFlavorAvailable(DataFlavor.imageFlavor) && !c.isDataFlavorAvailable(DataFlavor.stringFlavor) -> (c.getData(DataFlavor.imageFlavor) as java.awt.Image).let { i ->
            {
                val b = BufferedImage(i.getWidth(null), i.getHeight(null), BufferedImage.TYPE_INT_RGB)
                b.createGraphics().run { drawImage(i, 0, 0, java.awt.Color.WHITE, null); dispose() }
                listOf(AiFile(tr("Зображення") + ".jpg", listOf(photoJpeg(b.png()))))
            }
        }
        else -> null
    }
}.getOrNull()

/** Records speech until [stop], a minute at most. */
class Recorder(private val onLevel: (Float) -> Unit) {
    @Volatile private var on = true
    @Volatile private var line: TargetDataLine? = null

    fun stop() { on = false; runCatching { line?.stop() } }

    fun record(): ByteArray {
        val format = AudioFormat(RATE.toFloat(), 16, 1, true, false)
        val l = try {
            (AudioSystem.getLine(DataLine.Info(TargetDataLine::class.java, format)) as TargetDataLine).apply { open(format); start() }
        } catch (e: Exception) {
            throw AiException("Немає доступу до мікрофона. Перевір, чи він підключений і дозволений у системі")
        }
        line = l
        val out = ByteArrayOutputStream()
        val buf = ByteArray(RATE / 10 * 2)
        try {
            while (on && out.size() < RATE * 2 * 60) {
                val n = l.read(buf, 0, buf.size)
                if (n <= 0) break
                out.write(buf, 0, n)
                onLevel(loudness(buf, n))
            }
        } finally {
            l.close()
        }
        if (out.size() < RATE / 2) throw AiException("Не почув жодного слова, спробуй ще раз")
        return wav(out.toByteArray())
    }

    companion object {
        const val RATE = 16_000

        fun loudness(b: ByteArray, n: Int): Float {
            var sum = 0.0
            for (i in 0 until n - 1 step 2) { val v = (b[i + 1].toInt() shl 8 or (b[i].toInt() and 0xFF)) / 32768.0; sum += v * v }
            return (sqrt(sum / (n / 2).coerceAtLeast(1)) * 6).toFloat().coerceIn(0f, 1f)
        }

        fun wav(pcm: ByteArray): ByteArray {
            val b = java.nio.ByteBuffer.allocate(44 + pcm.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                .putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size).put(pcm)
            return b.array()
        }
    }
}
