package ua.monosync.core.sync

/** Pictures the user has put on cards, newest first: a card can go back to any of them. */
object OwnShelf {
    const val LIMIT = 10

    /** Adds [fresh] in front. Beyond the limit the oldest one leaves, but never one that is on a card now. */
    fun put(shelf: List<String>, fresh: List<String>, used: Set<String>, id: (String) -> String?): List<String> {
        val new = fresh.filter { it !in shelf }.distinct()
        if (new.isEmpty() && shelf.size <= LIMIT) return shelf
        val known = shelf.mapNotNullTo(HashSet(), id)
        val list = (new.filter { val k = id(it); k != null && known.add(k) } + shelf).toMutableList()
        while (list.size > LIMIT) list.removeAt(list.indexOfLast { it !in used }.takeIf { it >= 0 } ?: break)
        return list
    }

    /** The same picture taken twice stays one. */
    fun same(shelf: List<String>, path: String, id: (String) -> String?): String? = id(path)?.let { k -> shelf.firstOrNull { it != path && id(it) == k } }
}
