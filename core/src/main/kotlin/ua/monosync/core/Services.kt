package ua.monosync.core

/** Android apps of services people pay for every month. */
object Services {
    private val known = listOf(
        "netflix" to listOf("com.netflix.mediaclient"),
        "spotify" to listOf("com.spotify.music"),
        "youtube music" to listOf("com.google.android.apps.youtube.music"),
        "youtube" to listOf("com.google.android.youtube", "com.google.android.apps.youtube.music"),
        "megogo" to listOf("com.megogo.application"),
        "sweet.tv" to listOf("tv.sweet.player"), "sweet tv" to listOf("tv.sweet.player"),
        "київстар тб" to listOf("com.kyivstar.tv.mobile"), "kyivstar tv" to listOf("com.kyivstar.tv.mobile"),
        "disney" to listOf("com.disney.disneyplus"),
        "hbo" to listOf("com.wbd.stream", "com.hbo.hbonow"),
        "prime video" to listOf("com.amazon.avod.thirdpartyclient"),
        "deezer" to listOf("deezer.android.app"), "tidal" to listOf("com.aspiro.tidal"), "soundcloud" to listOf("com.soundcloud.android"),
        "apple music" to listOf("com.apple.android.music"),
        "duolingo" to listOf("com.duolingo"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
        "chatgpt" to listOf("com.openai.chatgpt"), "openai" to listOf("com.openai.chatgpt"),
        "claude" to listOf("com.anthropic.claude"), "anthropic" to listOf("com.anthropic.claude"),
        "notion" to listOf("notion.id"), "canva" to listOf("com.canva.editor"), "figma" to listOf("com.figma.mirror"),
        "dropbox" to listOf("com.dropbox.android"), "strava" to listOf("com.strava"), "headspace" to listOf("com.getsomeheadspace.android"),
        "tinder" to listOf("com.tinder"), "bumble" to listOf("com.bumble.app"), "badoo" to listOf("com.badoo.mobile"),
        "patreon" to listOf("com.patreon.android"), "twitch" to listOf("tv.twitch.android.app"), "discord" to listOf("com.discord"),
        "storytel" to listOf("grit.storytel.app"), "audible" to listOf("com.audible.application"), "yakaboo" to listOf("ua.yakaboo"),
        "nordvpn" to listOf("com.nordvpn.android"), "surfshark" to listOf("com.surfshark.vpnclient.android"),
        "bolt plus" to listOf("ee.mtakso.client"), "glovo" to listOf("com.glovo"), "uklon" to listOf("ua.com.uklontaxi"),
        "linkedin" to listOf("com.linkedin.android"), "adobe" to listOf("com.adobe.reader", "com.adobe.lrmobile", "com.adobe.psmobile"),
        "microsoft 365" to listOf("com.microsoft.office.officehubrow"), "google one" to listOf("com.google.android.apps.subscriptions.red"),
    )

    val packages: Set<String> = known.flatMapTo(sortedSetOf()) { it.second }

    /** Apps where the service called [name] is used; empty for an unknown one. */
    fun of(name: String): List<String> {
        val n = name.lowercase()
        return known.firstOrNull { (k, _) -> Regex("(?<![\\p{L}\\d])" + Regex.escape(k) + "(?![\\p{L}\\d])").containsMatchIn(n) }?.second.orEmpty()
    }

    const val DAYS = 30

    /** Whole days since the service was opened when that is long enough to think of cancelling; [last] is null for an app never opened in the period. */
    fun idle(last: Long?, installed: Long, now: Long): Int? {
        val from = maxOf(last ?: 0, installed)
        return ((now - from) / (24 * 3600_000L)).toInt().takeIf { from in 1..now && it >= DAYS }
    }
}
