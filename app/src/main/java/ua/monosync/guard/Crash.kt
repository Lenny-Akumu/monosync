package ua.monosync.guard

import android.content.Context
import ua.monosync.data.World
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** The last crash, kept on the phone until the user sends or clears it. */
object Crash {
    private fun file(context: Context) = File(World.home(context).filesDir, "crash.txt")

    fun watch(context: Context) {
        val app = context.applicationContext
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file(app).writeText("${LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)}\n${e.stackTraceToString().take(12_000)}") }
            next?.uncaughtException(t, e)
        }
    }

    fun last(context: Context): String? = runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()
    fun clear(context: Context) { file(context).delete() }
}
