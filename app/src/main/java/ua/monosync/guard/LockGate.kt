package ua.monosync.guard

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ua.monosync.ui.components.Text
import ua.monosync.ui.screens.brandStyle

/** Asks for the owner of the phone, then calls [onOk]. */
@Composable
fun rememberOwnerCheck(onOk: () -> Unit): () -> Unit {
    val activity = LocalContext.current as? Activity
    val code = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) onOk() }
    return { if (activity != null && !Guard.ask(activity, onOk)) Guard.codeIntent(activity)?.let { runCatching { code.launch(it) } } }
}

/** Closed: nothing of the app is drawn, and its place is kept for later. */
@Composable
fun LockGate(content: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    if (!Guard.lock || Guard.open) holder.SaveableStateProvider("app", content) else LockScreen()
}

@Composable
private fun LockScreen() {
    val scheme = MaterialTheme.colorScheme
    val ask = rememberOwnerCheck { Guard.unlock() }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        var asked = false
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) { if (!asked) { asked = true; ask() } }
    }
    Column(
        Modifier.fillMaxSize().background(scheme.background).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(44.dp), tint = scheme.primary)
        Text("monosync", style = brandStyle.copy(fontSize = 34.sp, color = scheme.onBackground))
        Button(onClick = ask, modifier = Modifier.padding(top = 10.dp)) { Text("Розблокувати") }
    }
}
