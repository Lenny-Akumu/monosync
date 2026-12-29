package ua.monosync.ui.components

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.i18n.tr

/** Puts a picture into the gallery; before Android 10 the user picks the place. */
@Composable
fun rememberPictureSaver(): (name: String, bytes: suspend () -> ByteArray) -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val waiting = remember { mutableStateOf<(suspend () -> ByteArray)?>(null) }
    fun write(done: String, bytes: suspend () -> ByteArray, place: (Context) -> Uri) { scope.launch {
        val ok = runCatching {
            val data = bytes()
            withContext(Dispatchers.IO) { put(context, place(context), data) }
        }.onFailure { Log.e("monosync", "PICTURE NOT SAVED", it) }.isSuccess
        if (ok) Log.i("monosync", "PICTURE SAVED")
        Toast.makeText(context, tr(if (ok) done else "Не вдалося зберегти файл"), Toast.LENGTH_SHORT).show()
    } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { uri ->
        val bytes = waiting.value
        waiting.value = null
        if (uri != null && bytes != null) write("Збережено", bytes) { uri }
    }
    return { name, bytes ->
        if (Build.VERSION.SDK_INT >= 29) write("Збережено в галерею", bytes) { c ->
            checkNotNull(c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, if (name.endsWith(".png")) "image/png" else "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/monosync")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }))
        } else { waiting.value = bytes; runCatching { pick.launch(name) } }
    }
}

private fun put(context: Context, uri: Uri, data: ByteArray) {
    val files = context.contentResolver
    val media = Build.VERSION.SDK_INT >= 29 && uri.authority == MediaStore.AUTHORITY
    try {
        checkNotNull(files.openOutputStream(uri)).use { it.write(data) }
        if (media) files.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        if (media) runCatching { files.delete(uri, null, null) }
        throw e
    }
}
