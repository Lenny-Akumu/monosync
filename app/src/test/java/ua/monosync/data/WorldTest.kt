package ua.monosync.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ua.monosync.data.db.AppDatabase
import ua.monosync.data.db.RawNotificationEntity
import java.io.File

class PlainWorldApp : WorldApp()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = PlainWorldApp::class)
class WorldTest {
    private val app: PlainWorldApp = ApplicationProvider.getApplicationContext()
    private val base get() = app.baseContext
    private fun prefs(name: String) = app.getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun raw(hash: String) = RawNotificationEntity(hash = hash, postedAt = 1, title = "t", text = "x", parsed = false, source = "mono")
    private fun count() = AppDatabase.create(app).run { openHelper.readableDatabase.query("SELECT COUNT(*) FROM raw_notifications").use { it.moveToFirst(); it.getInt(0) }.also { close() } }

    @Test fun nothingLeaksEitherWay() = runBlocking {
        prefs("guard").edit().putString("pass", "мій").commit()
        prefs("update").edit().putString("pass", "спільне").commit()
        File(app.filesDir, "chats.json").writeText("мої чати")
        AppDatabase.create(app).run { raw().insert(raw("справжнє")); close() }
        assertEquals(1, count())

        World.mark(base, true); World.start(base)
        assertTrue(World.demo)
        assertEquals(null, prefs("guard").getString("pass", null))
        assertEquals("спільне", prefs("update").getString("pass", null))
        assertFalse(File(app.filesDir, "chats.json").exists())
        assertEquals(0, count())
        assertNotEquals(base.noBackupFilesDir, app.noBackupFilesDir)
        prefs("guard").edit().putString("pass", "демо").commit()
        File(app.filesDir, "chats.json").writeText("демо")
        AppDatabase.create(app).run { raw().insert(raw("д1")); raw().insert(raw("д2")); close() }
        assertEquals(2, count())
        val push = World.Waiting("com.ftband.mono", "monobank", "k", 5, "Сільпо", null)
        World.keep(app, push); World.keep(app, push)
        assertEquals(0, World.collect(app) { })

        World.mark(base, false); World.start(base)
        assertFalse(World.demo)
        assertEquals("мій", prefs("guard").getString("pass", null))
        assertEquals("мої чати", File(app.filesDir, "chats.json").readText())
        assertEquals(1, count())
        assertFalse(World.dir(base).exists())
        assertEquals(null, base.getSharedPreferences("demo_guard", Context.MODE_PRIVATE).getString("pass", null))
        val got = ArrayList<World.Waiting>()
        assertEquals(1, World.collect(app) { got += it })
        assertEquals("Сільпо", got.single().title); assertEquals(null, got.single().text)
        assertEquals(0, World.collect(app) { })
        assertTrue(World.justMoved(base)); assertFalse(World.justMoved(base))

        World.mark(base, true); World.start(base)
        assertEquals(0, count())
        World.mark(base, false); World.start(base)
        assertEquals(1, count())
    }
}
