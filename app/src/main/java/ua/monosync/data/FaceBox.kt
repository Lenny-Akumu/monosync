package ua.monosync.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import ua.monosync.core.SubIcon
import ua.monosync.core.SubscriptionDetector

/** Keeps the pictures the bank puts into its notifications. */
class FaceBox(context: Context, private val sorter: Sorter) {
    private val prefs = context.getSharedPreferences("faces", Context.MODE_PRIVATE)

    @Synchronized fun seen(name: String, picture: Drawable) {
        val key = SubscriptionDetector.key(name).ifEmpty { return }
        val img = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        Canvas(img).let { c -> c.drawColor(Color.WHITE); picture.setBounds(0, 0, SIDE, SIDE); picture.draw(c) }
        val hash = sha(ByteBuffer.allocate(img.byteCount).also(img::copyPixelsToBuffer).array())
        if (prefs.getBoolean("x|$hash", false)) return
        val owner = prefs.getString("p|$hash", null)
        if (owner != null && owner != key) {
            // The same picture for different names is the bank's own icon.
            prefs.edit().putBoolean("x|$hash", true).apply()
            if (own(owner)) { sorter.update { it.face(owner, null) }; prefs.edit().putBoolean("g|$owner", true).apply() }
            return
        }
        // What the user picked stays.
        val now = sorter.book.value.faces[key]
        if (now != null && SubIcon.parse(now).logo == null && !own(key)) return
        val icon = SubIcon(picture = SubIcon.PHOTO + Base64.encodeToString(ByteArrayOutputStream().also { img.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray(), Base64.NO_WRAP)).text()!!
        prefs.edit().putString("p|$hash", key).putString("a|$key", sha(icon.toByteArray())).apply()
        sorter.update { it.face(key, icon) }
    }

    /** Whether the picture was taken away because it was the bank's own. */
    fun free(key: String) = prefs.getBoolean("g|$key", false) && sorter.book.value.faces[key] == null

    /** Whether the picture there now came from a notification. */
    private fun own(key: String) = sorter.book.value.faces[key]?.let { sha(it.toByteArray()) == prefs.getString("a|$key", null) } == true

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).take(12).joinToString("") { "%02x".format(it) }

    private companion object { const val SIDE = 144 }
}
