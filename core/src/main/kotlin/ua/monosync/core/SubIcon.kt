package ua.monosync.core

/** How a subscription looks in its circle: "[color]|[picture]". No picture means the service's own logo, or a letter when it is unknown. */
data class SubIcon(val color: String? = null, val picture: String? = null) {
    val brand get() = picture?.takeIf { it.startsWith(BRAND) }?.removePrefix(BRAND)
    val photo get() = picture?.takeIf { it.startsWith(PHOTO) }?.removePrefix(PHOTO)
    /** A square logo of a site. */
    val logo get() = picture?.takeIf { it.startsWith(LOGO) }?.removePrefix(LOGO)
    val letter get() = picture == LETTER

    fun text(): String? = if (color == null && picture == null) null else "${color.orEmpty()}|${picture.orEmpty()}"

    companion object {
        const val LETTER = "letter"
        const val BRAND = "brand:"
        const val PHOTO = "photo:"
        const val LOGO = "logo:"

        fun parse(v: String?): SubIcon = if (v.isNullOrBlank()) SubIcon() else SubIcon(v.substringBefore('|').ifEmpty { null }, v.substringAfter('|', "").ifEmpty { null })
    }
}
