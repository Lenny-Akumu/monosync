package ua.monosync.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import ua.monosync.core.Mcc

private val tints = mapOf(
    "groceries" to 0xFF009696, "cafe" to 0xFFF05A00, "taxi" to 0xFFC38700, "transport" to 0xFF0096FF, "fuel" to 0xFF5A4B1E, "health" to 0xFFF05A87,
    "clothes" to 0xFF963CB4, "fun" to 0xFFD22D3C, "digital" to 0xFF8778FF, "mobile" to 0xFF1E695A, "utilities" to 0xFF4B5A96, "travel" to 0xFF0078C3,
    "home" to 0xFFA5694B, "electronics" to 0xFF5A4BD2, "beauty" to 0xFFC32D87, "education" to 0xFF005A00, "pets" to 0xFF963C00, "gifts" to 0xFF964B69, "cash" to 0xFF00873C,
).mapValues { Color(it.value) }

private val spare = listOf(
    0xFFD269E1, 0xFF5AA500, 0xFF870078, 0xFF003CB4, 0xFF96003C, 0xFF1E4B69, 0xFFB48796, 0xFF786900, 0xFF693C5A, 0xFF5A2D96, 0xFF879669, 0xFFA569B4, 0xFF7896C3,
).map { Color(it) }

private val gray = Color(0xFF6B7280)
private fun plain(name: String) = name == "Інше" || name == "Без категорії"
private fun hash(name: String) = name.trim().lowercase().hashCode()

/** Colours of all categories together, so no two of them look the same. */
object CatTints {
    internal var known by mutableStateOf(emptyMap<String, Color>())
        private set

    fun learn(cats: List<Pair<String?, String>>) {
        val got = assign(cats)
        if (got != known) known = got
    }

    fun assign(cats: List<Pair<String?, String>>): Map<String, Color> {
        val out = HashMap<String, Color>()
        val titles = Mcc.groups.associate { it.key to it.title }
        val all = cats.distinctBy { it.second }.filter { !plain(it.second) }.sortedWith(compareBy({ titles[it.first] != it.second }, { it.second }))
        val taken = HashSet<Color>()
        all.forEach { (key, name) -> tints[key]?.let { if (taken.add(it)) out[name] = it } }
        val left = all.filter { it.second !in out }
        // Colours of groups that are absent are used after the spare ones.
        val free = spare + tints.values.filter { it !in taken }
        left.forEach { (_, name) ->
            val from = Math.floorMod(hash(name), spare.size)
            val c = (spare.indices.map { spare[(from + it) % spare.size] } + free.drop(spare.size)).firstOrNull { it !in taken } ?: spare[from]
            taken += c
            out[name] = c
        }
        return out
    }
}

/** The colour of a category; [key] is its MCC group. */
fun groupTint(key: String?, name: String): Color =
    if (plain(name)) gray else CatTints.known[name] ?: tints[key] ?: spare[Math.floorMod(hash(name), spare.size)]
