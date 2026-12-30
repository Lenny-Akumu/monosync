package ua.monosync.ui

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import ua.monosync.R
import ua.monosync.i18n.tr

private fun page(context: Context, what: String) = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
    .putExtra("open", what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

/** Actions under a long press on the icon. */
object Shortcuts {
    fun update(context: Context) = runCatching {
        ShortcutManagerCompat.setDynamicShortcuts(
            context,
            listOf(
                Triple("add", "Додати операцію", R.drawable.ic_shortcut_add), Triple("receipt", "Сканувати чек", R.drawable.ic_shortcut_receipt),
                Triple("chat", "Спитати ШІ", R.drawable.ic_shortcut_ai),
            ).mapIndexed { i, (id, title, icon) ->
                ShortcutInfoCompat.Builder(context, id).setShortLabel(tr(title)).setIcon(IconCompat.createWithResource(context, icon)).setRank(i).setIntent(page(context, id)).build()
            },
        )
    }
}

/** Buttons for the notification shade. */
abstract class OpenTile(private val what: String, private val title: String) : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; label = tr(title); updateTile() }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() = unlockAndRun {
        val go = page(this, what)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, what.hashCode(), go, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else startActivityAndCollapse(go)
    }
}

class AddTile : OpenTile("add", "Додати операцію")
class ReceiptTile : OpenTile("receipt", "Сканувати чек")
class ChatTile : OpenTile("chat", "Спитати ШІ")
