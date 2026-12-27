package ua.monosync.common

import androidx.compose.ui.graphics.Color

private val tints = mapOf(
    "groceries" to 0xFF0E8F83, "cafe" to 0xFFC2570C, "taxi" to 0xFF9A7200, "transport" to 0xFF2F6BFF, "fuel" to 0xFF7B4A2D, "health" to 0xFFD0365F,
    "clothes" to 0xFF9C3FC4, "fun" to 0xFFD0111B, "digital" to 0xFF7C4DFF, "mobile" to 0xFF0A7F8C, "utilities" to 0xFF5B6B7A, "travel" to 0xFF1F7FC4,
    "home" to 0xFF8A6A3B, "electronics" to 0xFF3F51B5, "beauty" to 0xFFC2257C, "education" to 0xFF2E7D32, "pets" to 0xFFA0522D, "gifts" to 0xFFB8325A, "cash" to 0xFF2B8A4B,
).mapValues { Color(it.value) }

/** The colour of a category by its MCC group, or by its name for the user's own ones. */
fun groupTint(key: String?, name: String): Color = tints[key] ?: if (name == "Інше" || name == "Без категорії") Color(0xFF6B7280) else avatarTint(name)
