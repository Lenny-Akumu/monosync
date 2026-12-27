package ua.monosync.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/** Renders every style and screen with demo data, for checks without a display. */
object Shots {
    fun run(dir: String) {
        val out = File(dir).apply { mkdirs() }
        System.setProperty("monosync.dir", File(out, "data").absolutePath)
        val state = AppState()
        state.setLang("uk")
        state.loadDemo(); state.message = null
        val plan = Style.entries.flatMap { s -> listOf(Screen.HOME, Screen.OPS, Screen.CARDS, Screen.ANALYTICS, Screen.SETTINGS).map { s to it } }
        for ((style, screen) in plan) {
            state.setStyle(style); state.screen = screen; state.editing = null
            shot(state, File(out, "${style.id}-${screen.name.lowercase()}.png"))
        }
        state.screen = Screen.AI
        for (style in Style.entries) { state.setStyle(style); shot(state, File(out, "${style.id}-ai.png")) }
        state.chatLines = listOf(ChatLine(true, "Скільки я витратив цього місяця?"), ChatLine(false, "Цього місяця 14 230 ₴. Найбільше пішло на продукти: 5 120 ₴."), ChatLine(false, "Немає зв'язку з ШІ", error = true))
        state.setStyle(Style.CLASSIC)
        shot(state, File(out, "ai-chat.png"))
        ImageComposeScene(400, 1300, Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalPal provides palFor(state.style)) { AiSetup(state, androidx.compose.ui.Modifier, open = true) }
        }.use { File(out, "ai-services.png").writeBytes(it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        state.setStyle(Style.PANES); state.screen = Screen.CARDS; state.editing = state.cards.first()
        shot(state, File(out, "editor.png"))
        state.editing = null
        state.setLang("en"); state.setStyle(Style.CLASSIC); state.screen = Screen.HOME
        shot(state, File(out, "en-classic-home.png"))
        state.setLang("uk")
        println("shots: ${out.listFiles { f -> f.extension == "png" }?.size}")
    }

    private fun shot(state: AppState, f: File) {
        ImageComposeScene(1440, 900, Density(1f)) { App(state) }.use { scene ->
            scene.render(0); scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            f.writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }
}
