package ua.monosync.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

/** The middle of a photo, small enough to live in the database. */
fun squarePhoto(context: Context, uri: Uri, side: Int = 144): String? = runCatching {
    fun open() = context.contentResolver.openInputStream(uri)!!
    val box = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, box) }
    var k = 1
    while (minOf(box.outWidth, box.outHeight) / (k * 2) >= side) k *= 2
    val img = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) } ?: return null
    val turn = runCatching { open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.let { o -> when (o) { 3 -> 180; 6 -> 90; 8 -> 270; else -> 0 } } }.getOrDefault(0)
    val cut = minOf(img.width, img.height)
    val m = Matrix().apply { postScale(side.toFloat() / cut, side.toFloat() / cut); postRotate(turn.toFloat()) }
    val out = Bitmap.createBitmap(img, (img.width - cut) / 2, (img.height - cut) / 2, cut, cut, m, true)
    Base64.encodeToString(ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

fun decodeAndroid(bytes: ByteArray) = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
