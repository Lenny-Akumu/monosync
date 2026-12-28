package ua.monosync.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiFile

private fun nameOf(context: Context, uri: Uri): Pair<String, Long> = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) (c.getString(0) ?: "") to c.getLong(1) else null
    }
}.getOrNull() ?: ((uri.lastPathSegment ?: "").substringAfterLast('/') to 0L)

/** A picture, a document or a table picked for the chat. */
fun aiFile(context: Context, uri: Uri): AiFile {
    val (name, size) = nameOf(context, uri)
    val type = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
    val ext = AiFile.ext(name)
    if (type.startsWith("image/") || ext in AiFile.PHOTO) return AiFile(name.ifEmpty { "Фото" }, listOf(ReceiptPhoto.load(context, uri)))
    if (size > AiFile.MAX_BYTES) throw AiException("Файл завеликий, до 20 МБ")
    if (type == "application/pdf" || ext == "pdf") return AiFile(name, pages(context, uri))
    val bytes = try {
        context.contentResolver.openInputStream(uri)!!.use { it.readNBytesUpTo(AiFile.MAX_BYTES + 1) }
    } catch (e: Exception) {
        throw AiException("Не вдалося прочитати файл")
    }
    if (bytes.size > AiFile.MAX_BYTES) throw AiException("Файл завеликий, до 20 МБ")
    val known = if (ext in AiFile.TEXT || ext == "xlsx" || !type.startsWith("text/")) name else "$name.txt"
    return AiFile.text(known, bytes) ?: throw AiException("Такий файл ШІ не прочитає. Підійдуть фото, PDF, Excel, CSV і текст")
}

private fun java.io.InputStream.readNBytesUpTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
    while (out.size() < max) { val n = read(buf); if (n < 0) break; out.write(buf, 0, n) }
    return out.toByteArray()
}

private fun pages(context: Context, uri: Uri): List<ByteArray> {
    // The renderer needs a file it can jump around in, and a cloud drive may give only a stream.
    val tmp = File.createTempFile("chat", ".pdf", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
        return android.os.ParcelFileDescriptor.open(tmp, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                (0 until minOf(r.pageCount, AiFile.MAX_PAGES)).map { i ->
                    r.openPage(i).use { p ->
                        val k = 1800f / maxOf(p.width, p.height)
                        val b = Bitmap.createBitmap((p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        b.eraseColor(Color.WHITE)
                        p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it); b.recycle() }.toByteArray()
                    }
                }
            }
        }
    } catch (e: Exception) {
        throw AiException("Не вдалося відкрити PDF. Можливо, він захищений паролем")
    } finally {
        tmp.delete()
    }
}
