package ua.monosync.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import ua.monosync.core.ai.AiException

object ReceiptPhoto {
    private const val MAX_SIDE = 2000

    private fun dir(context: Context) = File(context.cacheDir, "receipts")

    /** Place for the camera app to write to; [more] keeps the photos taken before. */
    fun newFile(context: Context, more: Boolean = false): Uri {
        if (!more) clear(context)
        val f = File(dir(context).apply { mkdirs() }, "${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, context.packageName + ".files", f)
    }

    fun clear(context: Context) { dir(context).listFiles()?.forEach { it.delete() } }

    /** Upright JPEG, small enough to send and still readable. */
    fun load(context: Context, uri: Uri): ByteArray = try {
        val open = { context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("no photo") }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, size) }
        val side = maxOf(size.outWidth, size.outHeight)
        val options = BitmapFactory.Options().apply { inSampleSize = generateSequence(1) { it * 2 }.first { side / (it * 2) < MAX_SIDE * 3 / 4 } }
        val raw = open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw java.io.IOException("not a picture")
        val turn = when (open().use { ExifInterface(it) }.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = (MAX_SIDE.toFloat() / maxOf(raw.width, raw.height)).coerceAtMost(1f)
        val bitmap = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(scale, scale); postRotate(turn) }, true)
        if (bitmap !== raw) raw.recycle()
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray().also { bitmap.recycle() }
    } catch (e: Exception) {
        throw AiException("Не вдалося відкрити фото")
    }
}
