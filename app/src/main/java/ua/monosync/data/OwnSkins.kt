package ua.monosync.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ua.monosync.common.Skins
import ua.monosync.core.sync.OwnShelf
import ua.monosync.core.sync.SkinBox
import java.io.File

/** Own card pictures the user can return to. */
class OwnSkins(context: Context, private val box: SkinBox) {
    private val prefs = context.getSharedPreferences("own_skins", Context.MODE_PRIVATE)
    private val list = MutableStateFlow(prefs.getString("list", null)?.lines().orEmpty().filter { File(it).isFile })
    val shelf = list.asStateFlow()

    /** [cards] are the skins of all cards, [fresh] was just picked. */
    @Synchronized
    fun keep(cards: List<String?>, fresh: String? = null) {
        val used = cards.filterNotNull().filter { Skins.isFile(it) }
        val was = list.value
        save(OwnShelf.put(was, listOfNotNull(fresh) + used, used.toSet() + listOfNotNull(fresh), box::id))
        (was - list.value.toSet() - used.toSet()).forEach { File(it).delete() }
    }

    fun same(path: String) = OwnShelf.same(list.value, path, box::id)

    @Synchronized
    fun forget(path: String) { save(list.value - path); File(path).delete() }

    private fun save(l: List<String>) { list.value = l; prefs.edit().putString("list", l.joinToString("\n")).apply() }
}
