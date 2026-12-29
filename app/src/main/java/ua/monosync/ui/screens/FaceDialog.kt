package ua.monosync.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ua.monosync.common.LocalFaces
import ua.monosync.common.SubIconPicker
import ua.monosync.core.SubIcon
import ua.monosync.core.SubscriptionDetector
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.squarePhoto
import ua.monosync.ui.theme.pickerInk

/** A photo, logo or colour for everything with this name. */
@Composable
fun FaceDialog(name: String, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    val now = LocalFaces.current[SubscriptionDetector.key(name)]
    var icon by rememberSaveable { mutableStateOf(now) }
    val context = LocalContext.current
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) squarePhoto(context, uri)?.let { icon = SubIcon(picture = SubIcon.PHOTO + it).text() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Картинка") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Буде в усіх операціях «$name»", color = MaterialTheme.colorScheme.onSurfaceVariant)
                SubIconPicker(name, icon, pickerInk(), onPhoto = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { icon = it }
                if (now != null) TextButton(onClick = { onSave(null) }) { Text("Повернути звичайну") }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(icon) }) { Text("Зберегти") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}
