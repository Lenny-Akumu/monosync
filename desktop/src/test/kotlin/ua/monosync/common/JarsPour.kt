package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*

fun main(a: Array<String>) {
    val g = listOf(0f to 9.8f, -3f to 9f, 6f to 6f, -9.8f to 0.5f, 2f to -9f)
    val scene = ImageComposeScene(1240, 640, Density(2f)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF1E2120)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (set in listOf(listOf(0.01f, null), listOf(0.3f, 0.75f))) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for ((x, y) in g) for (p in set) {
                    if (p == set[1] && x == 2f) continue
                    val s = Slosh().apply { pull(x, y); repeat(if (x == 6f) 14 else 600) { step(1 / 60f) } }
                    CompositionLocalProvider(LocalSlosh provides s) { JarGlass("€", p, if (p == null) Color(0xFFD926FF) else Color(0xFF1F6FFF), true, TextStyle(fontSize = 18.sp), Modifier.size(54.dp, 69.dp)) }
                }
            }
        }
    }
    for (t in 0..40) scene.render(t * 100_000_000L)
    java.io.File(a[0]).writeBytes(scene.render(4_200_000_000L).encodeToData()!!.bytes)
}
