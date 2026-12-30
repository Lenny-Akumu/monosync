package ua.monosync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class SubscriptionDetectorTest {
    private val zone = ZoneOffset.UTC
    private fun at(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun c(name: String, t: Long, amount: Long, hint: Boolean = false, cur: Int = 980) = Charge(name, t, amount, cur, "acc", hint)
    private fun detect(list: List<Charge>, now: Long) = SubscriptionDetector.detect(list, now, zone)

    @Test
    fun monthlyGenericMerchantNeedsThreeCharges() {
        val two = listOf(c("Фітнес Клуб", at(2026, 8, 5), 90000), c("Фітнес Клуб", at(2026, 9, 5), 90000))
        assertTrue(SubscriptionDetector.detect(two, at(2026, 9, 10), zone).isEmpty())
        val three = two + c("Фітнес Клуб", at(2026, 10, 5), 90000)
        val s = SubscriptionDetector.detect(three, at(2026, 10, 10), zone).single()
        assertEquals(Period.MONTHLY, s.period)
        assertEquals(at(2026, 11, 5), s.nextCharge)
    }

    @Test
    fun knownServiceFromOneCharge() {
        val s = SubscriptionDetector.detect(listOf(c("NETFLIX.COM", at(2026, 10, 2), 29900)), at(2026, 10, 14), zone).single()
        assertEquals("netflix", s.key)
        assertEquals(at(2026, 11, 2), s.nextCharge)
    }

    @Test
    fun skippedMonthStillMonthly() {
        val list = listOf(
            c("Render", at(2026, 6, 7), 1636, hint = true),
            c("Render", at(2026, 8, 7), 1636, hint = true),
            c("Render", at(2026, 9, 7), 1636, hint = true),
        )
        assertEquals(Period.MONTHLY, SubscriptionDetector.detect(list, at(2026, 10, 1), zone).single().period)
    }

    @Test
    fun randomShopIsNotSubscription() {
        val list = listOf(
            c("АТБ-Маркет", at(2026, 9, 1), 41280),
            c("АТБ-Маркет", at(2026, 9, 3), 10500),
            c("АТБ-Маркет", at(2026, 9, 12), 76000),
            c("АТБ-Маркет", at(2026, 9, 20), 23000),
        )
        assertTrue(SubscriptionDetector.detect(list, at(2026, 9, 25), zone).isEmpty())
    }

    @Test
    fun weekly() {
        val list = (0 until 4).map { c("Дитячий гурток", at(2026, 9, 1 + it * 7), 40000) }
        assertEquals(Period.WEEKLY, SubscriptionDetector.detect(list, at(2026, 9, 25), zone).single().period)
    }

    @Test
    fun staleSubscriptionDropped() {
        val list = listOf(c("Spotify", at(2026, 1, 3), 19900), c("Spotify", at(2026, 2, 3), 19900))
        assertTrue(SubscriptionDetector.detect(list, at(2026, 10, 1), zone).isEmpty())
    }

    @Test
    fun endOfMonthKeepsBillingDay() {
        val list = listOf(
            c("Spotify", at(2026, 1, 31), 19900), c("Spotify", at(2026, 2, 28), 19900),
            c("Spotify", at(2026, 3, 31), 19900), c("Spotify", at(2026, 4, 30), 19900),
        )
        val s = detect(list, at(2026, 5, 2)).single()
        assertEquals(Period.MONTHLY, s.period)
        assertEquals(at(2026, 5, 31), s.nextCharge)
        assertEquals(at(2026, 2, 28), detect(list.take(1), at(2026, 2, 1)).single().nextCharge)
    }

    @Test
    fun thirtiethAfterFebruary() {
        val list = listOf(c("Фітнес Клуб", at(2026, 1, 30), 90000), c("Фітнес Клуб", at(2026, 2, 28), 90000), c("Фітнес Клуб", at(2026, 3, 30), 90000))
        assertEquals(at(2026, 4, 30), detect(list, at(2026, 4, 2)).single().nextCharge)
        val leap = listOf(c("Netflix", at(2028, 1, 29), 29900), c("Netflix", at(2028, 2, 29), 29900))
        assertEquals(at(2028, 3, 29), detect(leap, at(2028, 3, 1)).single().nextCharge)
    }

    @Test
    fun driftingChargesStayMonthly() {
        val list = listOf(
            c("Фітнес Клуб", at(2026, 6, 5), 90000), c("Фітнес Клуб", at(2026, 7, 7), 90000),
            c("Фітнес Клуб", at(2026, 8, 4), 90000), c("Фітнес Клуб", at(2026, 9, 6), 90000),
        )
        val s = detect(list, at(2026, 9, 10)).single()
        assertEquals(Period.MONTHLY, s.period)
        assertEquals(at(2026, 10, 5), s.nextCharge)
    }

    @Test
    fun priceRiseKeepsOneSubscriptionWithNewPrice() {
        val list = listOf(19900L, 19900, 19900, 24900, 24900).mapIndexed { i, a -> c("NETFLIX.COM", at(2026, 3 + i, 2), a) }
        val s = detect(list, at(2026, 7, 10)).single()
        assertEquals(24900L, s.amountMinor)
        assertEquals(5, s.charges)
        val gym = listOf(90000L, 90000, 90000, 110000).mapIndexed { i, a -> c("Фітнес Клуб", at(2026, 3 + i, 5), a) }
        assertEquals(110000L, detect(gym, at(2026, 6, 10)).single().amountMinor)
    }

    @Test
    fun yearly() {
        val list = listOf(c("Хостинг Укрнет", at(2025, 11, 20), 120000), c("Хостинг Укрнет", at(2026, 11, 21), 120000))
        val s = detect(list, at(2026, 12, 1)).single()
        assertEquals(Period.YEARLY, s.period)
        assertEquals(at(2027, 11, 20), s.nextCharge)
    }

    @Test
    fun weeklyWithDriftAndNextWeek() {
        val days = listOf(1, 8, 16, 22, 29)
        val list = days.map { c("Дитячий гурток", at(2026, 9, it), 40000) }
        val s = detect(list, at(2026, 10, 2)).single()
        assertEquals(Period.WEEKLY, s.period)
        assertEquals(at(2026, 10, 6), s.nextCharge)
        assertTrue(detect(list, at(2026, 10, 12)).isEmpty())
    }

    @Test
    fun severalSubscriptionsOfOneMerchant() {
        val list = (0 until 3).flatMap { i ->
            listOf(c("APPLE.COM/BILL", at(2026, 6 + i, 3), 9900), c("APPLE.COM/BILL", at(2026, 6 + i, 15), 34900))
        }
        val subs = detect(list, at(2026, 8, 20)).sortedBy { it.amountMinor }
        assertEquals(2, subs.size)
        assertEquals(listOf(9900L, 34900L), subs.map { it.amountMinor })
        assertEquals(at(2026, 9, 3), subs[0].nextCharge)
        assertEquals(at(2026, 9, 15), subs[1].nextCharge)
        assertEquals(2, subs.map { it.key }.toSet().size)
        assertEquals("apple bill", subs[0].key)
        assertEquals("apple bill 349", subs[1].key)

        val sameDay = (0 until 2).flatMap { i -> listOf(c("APPLE.COM/BILL", at(2026, 6 + i, 3), 9900), c("APPLE.COM/BILL", at(2026, 6 + i, 3) + 60_000, 34900)) }
        assertEquals(2, detect(sameDay, at(2026, 7, 10)).size)
    }

    @Test
    fun refundedChargeDoesNotCount() {
        val list = listOf(
            c("Фітнес Клуб", at(2026, 8, 5), 90000), c("Фітнес Клуб", at(2026, 9, 5), 90000),
            c("Фітнес Клуб", at(2026, 10, 5), 90000), c("Фітнес Клуб", at(2026, 10, 7), -90000),
        )
        assertTrue(detect(list, at(2026, 10, 10)).isEmpty())
        val refundedNetflix = listOf(c("Netflix", at(2026, 9, 2), 29900), c("Netflix", at(2026, 9, 3), -29900))
        assertTrue(detect(refundedNetflix, at(2026, 9, 10)).isEmpty())
    }

    @Test
    fun currencies() {
        val parallel = (0 until 3).flatMap { i ->
            listOf(c("Netflix", at(2026, 6 + i, 2), 29900), c("Netflix", at(2026, 6 + i, 20), 999, cur = 978))
        }
        assertEquals(setOf(980, 978), detect(parallel, at(2026, 8, 25)).map { it.currencyIso }.toSet())

        val switched = listOf(
            c("Netflix", at(2026, 5, 2), 29900), c("Netflix", at(2026, 6, 2), 29900),
            c("Netflix", at(2026, 7, 2), 699, cur = 978), c("Netflix", at(2026, 8, 2), 699, cur = 978),
        )
        val s = detect(switched, at(2026, 8, 5)).single()
        assertEquals(978, s.currencyIso)
        assertEquals(699L, s.amountMinor)
    }

    @Test
    fun cancelledAfterPeriodAndAHalf() {
        val list = (0 until 3).map { c("Фітнес Клуб", at(2026, 6 + it, 5), 90000) }
        assertEquals(at(2026, 9, 5), detect(list, at(2026, 9, 9)).single().nextCharge)
        assertEquals(at(2026, 10, 5), detect(list, at(2026, 9, 12)).single().nextCharge)
        assertTrue(detect(list, at(2026, 9, 21)).isEmpty())
    }

    @Test
    fun kyivTime() {
        val kyiv = ZoneId.of("Europe/Kyiv")
        fun k(m: Int, d: Int) = LocalDateTime.of(2026, m, d, 0, 30).atZone(kyiv).toInstant().toEpochMilli()
        val list = (8..10).map { Charge("Фітнес Клуб", k(it, 1), 90000, 980, "acc", false) }
        val s = SubscriptionDetector.detect(list, k(10, 3), kyiv).single()
        assertEquals(k(11, 1), s.nextCharge)
    }

    @Test
    fun lookAlikeLettersShareKey() {
        assertEquals(SubscriptionDetector.key("Сільпо"), SubscriptionDetector.key("Сiльпо"))
        assertEquals("netflix", SubscriptionDetector.key("NЕTFLIX.COM"))
        assertEquals("фітнес клуб", SubscriptionDetector.key("Фітнес Клуб"))
    }

    @Test
    fun knownServiceNeedsWholeWord() {
        assertTrue(SubscriptionDetector.isKnownService("PROTON AG"))
        assertTrue(SubscriptionDetector.isKnownService("Google One"))
        assertTrue(SubscriptionDetector.isKnownService("STEAMGAMES.COM 4259522985"))
        assertTrue(!SubscriptionDetector.isKnownService("Canvas Bar"))
        assertTrue(!SubscriptionDetector.isKnownService("Steamboat Pub"))
        assertTrue(!SubscriptionDetector.isKnownService("Rendering Studio"))
    }

    @Test
    fun retryWithOtherDescriptionIsSameSubscription() {
        val list = listOf(
            c("NETFLIX.COM", at(2026, 8, 2), 29900), c("NETFLIX.COM", at(2026, 9, 2), 29900),
            c("NETFLIX.COM", at(2026, 10, 2), 29900), c("Netflix.com Amsterdam", at(2026, 11, 7), 29900),
        )
        val s = detect(list, at(2026, 11, 10)).single()
        assertEquals(Period.MONTHLY, s.period)
        assertEquals(5, s.retryDays)
        assertEquals(at(2026, 12, 7), s.nextCharge)
    }

    @Test
    fun retryThatKeepsBillingDay() {
        val list = listOf(
            c("Spotify", at(2026, 5, 1), 19900), c("Spotify", at(2026, 6, 1), 19900),
            c("Spotify", at(2026, 7, 8), 19900), c("Spotify", at(2026, 8, 1), 19900),
            c("Spotify", at(2026, 9, 1), 19900), c("Spotify", at(2026, 10, 8), 19900),
        )
        val s = detect(list, at(2026, 10, 9)).single()
        assertEquals(Period.MONTHLY, s.period)
        assertEquals(7, s.retryDays)
        assertEquals(at(2026, 11, 1), s.nextCharge)
    }

    @Test
    fun rootJoinsTails() {
        assertEquals("netflix", SubscriptionDetector.root(SubscriptionDetector.key("Netflix.com Amsterdam")))
        assertEquals("apple bill", SubscriptionDetector.root("apple bill itunes"))
        assertEquals("liqpay megogo", SubscriptionDetector.root("liqpay megogo ua"))
    }

    @Test fun shortMonthKeepsTheDay() {
        val zone = java.time.ZoneId.of("Europe/Kyiv")
        fun day(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        org.junit.Assert.assertEquals(day(2026, 12, 31), SubscriptionDetector.nextFrom(day(2026, 10, 31), Period.MONTHLY, day(2026, 12, 30), zone))
        org.junit.Assert.assertEquals(day(2026, 3, 31), SubscriptionDetector.nextFrom(day(2026, 1, 31), Period.MONTHLY, day(2026, 3, 30), zone))
    }
}
