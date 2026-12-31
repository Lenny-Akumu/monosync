package ua.monosync.data

import android.content.Context
import android.net.Uri
import ua.monosync.R
import ua.monosync.app
import ua.monosync.ai.RoomFinance
import ua.monosync.core.Report
import ua.monosync.core.sync.Backup
import ua.monosync.i18n.L10n
import ua.monosync.sync.SyncScheduler
import ua.monosync.sync.afterNewCharges
import ua.monosync.widget.BalanceWidget
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

/** Files the user saves and opens: a copy of all data and reports. */
class Files(private val context: Context) {
    private val repo get() = context.app.repo
    private val box get() = context.app.pc.skins

    /** Built in the cache first, so a failure never leaves half a copy in the user's folder. */
    suspend fun save(to: Uri) {
        val s = repo.settings.current()
        val look = Backup.look(mapOf("style" to s.homeStyle, "mode" to s.shownTheme, "accent" to s.accent, "lang" to L10n.choice, "snow" to "${s.snow}", "cards" to s.cardStyle, "system" to "${s.dynamicColor}"))
        val tmp = File.createTempFile("copy", null, context.cacheDir)
        try {
            tmp.outputStream().use { Backup.write(it, context.app.drive.side, box, look) }
            write(to) { out -> tmp.inputStream().use { it.copyTo(out) } }
        } finally { tmp.delete() }
    }

    fun open(from: Uri): Backup.Opened = (context.contentResolver.openInputStream(from) ?: throw IOException()).buffered().use(Backup::open)

    /** On a new phone the look comes back too. */
    suspend fun restore(copy: Backup.Opened): Int {
        val fresh = repo.db.accounts().all().none { it.confirmed } && repo.db.transactions().range(0, Long.MAX_VALUE).isEmpty()
        val n = copy.restore(context.app.drive.side, box)
        if (fresh) copy.looks.let { l ->
            val set = repo.settings
            l["style"]?.takeIf { it in setOf(HomeStyle.CLASSIC, HomeStyle.BENTO, HomeStyle.PREMIUM, HomeStyle.GLASS) }?.let { set.setHomeStyle(it) }
            l["mode"]?.takeIf { v -> Theme.all.any { it.first == v } }?.let { set.setTheme(it) }
            l["accent"]?.let { set.setAccent(it) }
            l["cards"]?.let { set.setCardStyle(it) }
            l["system"]?.toBooleanStrictOrNull()?.let { set.setDynamicColor(it) }
            l["snow"]?.toBooleanStrictOrNull()?.let { set.setSnow(it) }
        }
        afterNewCharges(context)
        BalanceWidget.refresh(context)
        SyncScheduler.notionNow(context, 2)
        return n
    }

    suspend fun export(to: Uri, from: LocalDate, till: LocalDate, pdf: Boolean) {
        val r = Report(from, till, RoomFinance(repo).transactions(0, Long.MAX_VALUE), ZoneId.systemDefault(), L10n::tr, L10n.locale)
        fun font(id: Int) = context.resources.openRawResource(id).use { it.readBytes() }
        val bytes = if (pdf) r.pdf(font(R.font.onest_400), font(R.font.onest_700)) else r.xlsx()
        write(to) { it.write(bytes) }
    }

    private fun write(to: Uri, body: (java.io.OutputStream) -> Unit) =
        (runCatching { context.contentResolver.openOutputStream(to, "wt") }.getOrNull() ?: context.contentResolver.openOutputStream(to) ?: throw IOException()).use(body)
}
