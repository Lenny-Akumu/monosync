package ua.monosync.core

import java.net.HttpURLConnection
import java.net.URL
import ua.monosync.core.ai.SortBook

/** Whose site has the logo of a shop. */
object ShopSites {
    private val known: Map<String, String> = """
        silpo.ua=сільпо,сильпо,silpo
        atbmarket.com=атб,атб маркет,atb,atb market
        novus.ua=novus,новус
        varus.ua=varus,варус
        auchan.ua=auchan,ашан
        metro.ua=metro cash,метро кеш,metro
        fozzyshop.ua=fozzy,фоззі
        fora.ua=фора,fora
        eko.com.ua=екомаркет,ekomarket
        blyzenko.ua=близенько,blyzenko
        rukavychka.ua=рукавичка,rukavychka
        zakaz.ua=zakaz
        maudau.com.ua=maudau
        rozetka.com.ua=rozetka,розетка
        prom.ua=prom
        olx.ua=olx,олх
        makeup.com.ua=makeup
        kasta.ua=kasta
        comfy.ua=comfy,комфі
        foxtrot.com.ua=foxtrot,фокстрот
        allo.ua=allo,алло
        moyo.ua=moyo
        citrus.ua=citrus,цитрус
        eldorado.ua=eldorado,ельдорадо
        brain.com.ua=brain
        telemart.ua=telemart
        ctrs.com.ua=ctrs
        epicentrk.ua=епіцентр,epicentr,epicentrk,епіцентр к
        jysk.ua=jysk
        novapost.com=нова пошта,nova poshta,novaposhta,nova post,нова пост
        ukrposhta.ua=укрпошта,ukrposhta
        meestposhta.com.ua=meest,міст
        eva.ua=eva,єва
        prostor.ua=prostor,простор
        watsons.ua=watsons
        apteka911.ua=аптека 9-1-1,apteka 911,apteka911
        anc.ua=аптека анц,анц
        podorozhnyk.ua=подорожник,podorozhnyk
        tabletki.ua=tabletki,таблетки
        okko.ua=окко,okko
        www.wog.ua=wog
        upg.ua=upg
        socar.ua=socar
        ukrnafta.com=укрнафта,ukrnafta
        uklon.com.ua=uklon,уклон
        bolt.eu=bolt,bolt food,болт
        booking.uz.gov.ua=укрзалізниця,ukrzaliznytsia
        kyivstar.ua=kyivstar,київстар
        lifecell.ua=lifecell,лайфсел
        megogo.net=megogo
        sweet.tv=sweet tv
        aromakava.ua=aroma kava,арома кава
        puzatahata.ua=пузата хата,puzata hata
        lvivcroissants.com=львівські круасани,lviv croissants
        dominos.ua=dominos,domino's,domino's pizza
        kfc-ukraine.com=kfc
        multiplex.ua=multiplex,мультиплекс
        planetakino.ua=планета кіно,planeta kino
        yakaboo.ua=yakaboo
        book-ye.com.ua=книгарня є
        colins.ua=colin's,colins
        sinsay.com=sinsay
        reserved.com=reserved
        hm.com=h&m
        decathlon.ua=decathlon
        intertop.ua=intertop
        md-fashion.com.ua=md fashion
        temu.com=temu
        shein.com=shein
        amazon.com=amazon
        microsoft.com=microsoft
        xbox.com=xbox
        openai.com=openai,chatgpt
        adobe.com=adobe
        canva.com=canva
        midjourney.com=midjourney
        oracle.com=oracle
        disneyplus.com=disney plus,disney+
        linkedin.com=linkedin
        slack.com=slack
        nintendo.com=nintendo
    """.trimIndent().lines().flatMap { l -> l.substringAfter('=').split(',').map { plain(it) to l.substringBefore('=') } }.toMap()

    private val address = Regex("(?<![\\p{L}\\p{N}@.-])((?:[a-z0-9](?:[a-z0-9-]{0,40}[a-z0-9])?\\.)+(?:com|net|org|io|ua|app|dev|ai|tv|co|me|eu|pl|de|uk|fr|it|es|cz|shop|store|online|gg|so|sh|xyz|cloud))(?![\\p{L}\\p{N}@-])")
    // A payment service in the name says nothing about the shop.
    private val between = setOf("liqpay.ua", "wayforpay.com", "portmone.com.ua", "fondy.eu", "fondy.io", "paypal.com", "easypay.ua", "ipay.ua", "gmail.com", "ukr.net")

    private val extra = "магазин супермаркет маркет market shop store аптека азс кафе cafe ресторан україна ukraine ua київ kyiv kiev львів lviv одеса odesa дніпро dnipro харків kharkiv тов тзов llc ltd inc".split(" ").toSet()

    private fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}&+]+"), " ").trim()

    /** The site of the shop called [name]; null when it is only a guess. */
    fun of(name: String): String? {
        val low = name.lowercase()
        address.findAll(low).map { it.value.removePrefix("www.") }.firstOrNull { it !in between }?.let { return it }
        known[plain(low)]?.let { return it }
        // "Сільпо №12" and "ATB 1093 Kyiv" are still the same shop, "Єва Іваненко" is not.
        return known[plain(low.replace(Regex("[№#]\\s*\\d+|\\b\\d{2,}\\b"), " ")).split(" ").filter { it !in extra }.joinToString(" ")]
    }

    private const val TRIED = "logo|"
    private const val SAID = "site|"
    private val site1 = Regex("[a-z0-9-]+(\\.[a-z0-9-]+)+")
    private const val AGAIN = 30L

    /** Shops still without a picture: their names and sites; [free] lets a dropped picture be looked up. */
    fun wanted(names: List<String>, book: SortBook, today: Long, limit: Int = 20, free: (String) -> Boolean = { false }): List<Pair<String, String>> {
        val seen = HashSet<String>()
        return names.asSequence().mapNotNull { n ->
            val k = SubscriptionDetector.key(n)
            if (k.isEmpty() || !seen.add(k)) return@mapNotNull null
            if (SortBook.FACE + k in book.map && !free(k)) return@mapNotNull null
            if (book.map[TRIED + k]?.toLongOrNull()?.let { today - it < AGAIN } == true) return@mapNotNull null
            (of(n) ?: book.map[SAID + k]?.takeIf { it != "-" })?.let { n to it }
        }.take(limit).toList()
    }

    /** Shops from [names] that nobody knows the site of yet. */
    fun unknown(names: List<String>, book: SortBook, limit: Int = 120): List<String> =
        names.asSequence().filter { n -> SubscriptionDetector.key(n).let { it.isNotEmpty() && SAID + it !in book.map && SortBook.FACE + it !in book.map } && of(n) == null }
            .distinctBy(SubscriptionDetector::key).take(limit).toList()

    /** Remembers the answer about the site, a useless one too. */
    fun said(name: String, site: String?): Pair<String, String> {
        val s = site.orEmpty().trim().lowercase().substringAfter("://").removePrefix("www.").substringBefore('/')
        return SAID + SubscriptionDetector.key(name) to if (site1.matches(s) && s.length <= 60 && s !in between) s else "-"
    }

    fun tried(name: String, today: Long) = TRIED + SubscriptionDetector.key(name) to today.toString()

    /** The logo of [site], or null when it has none; no connection throws. Only the address of the site is sent. */
    fun load(site: String): ByteArray? {
        val c = URL("https://www.google.com/s2/favicons?domain=$site&sz=128").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        try {
            if (c.responseCode == 404) return null
            if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readNBytes(MAX + 1) }.takeIf { it.size in 100..MAX }
        } finally { c.disconnect() }
    }

    private fun java.io.InputStream.readNBytes(n: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
        while (out.size() < n) { val r = read(b, 0, minOf(b.size, n - out.size())); if (r < 0) break; out.write(b, 0, r) }
        return out.toByteArray()
    }

    private const val MAX = 40_000
}
