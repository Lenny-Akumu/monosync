package ua.monosync.desktop

import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

object Demo {
    fun db(): Db {
        val accounts = listOf(
            Account("demo-black", "Чорна", 980, 248055, 1000000, "537541******4417", "black", order = 0),
            Account("demo-white", "Біла", 980, 315000, 0, "444111******0921", "white", order = 1),
            Account("demo-eur", "Євро", 978, 54020, 0, "537541******7710", "black", order = 2),
            Account("demo-plat", "Platinum", 980, 120000, 0, "537541******3302", "platinum", order = 3, hidden = true),
            Account("demo-jar1", "На відпустку", 980, 352300, isJar = true, goal = 1000000, order = 0),
            Account("demo-jar2", "Подушка", 980, 1840000, isJar = true, goal = 5000000, order = 1),
            Account("demo-jar3", "Подарунки", 978, 42000, isJar = true, goal = 60000, order = 2),
        )
        val r = Random(7)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val shops = listOf(
            Triple("Сільпо", 5411, 20000..90000), Triple("АТБ", 5411, 9000..40000), Triple("Uklon", 4121, 9000..26000),
            Triple("Aroma Kava", 5814, 6000..15000), Triple("Puzata Hata", 5812, 15000..42000), Triple("Rozetka", 5732, 40000..350000),
            Triple("WOG", 5541, 80000..160000), Triple("Аптека АНЦ", 5912, 12000..60000), Triple("Eva", 5977, 15000..50000),
        )
        val txs = ArrayList<Tx>()
        var n = 0
        fun at(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        for (back in 0 until 95) {
            val d = today.minusDays(back.toLong())
            repeat(r.nextInt(1, 4)) {
                val (name, mcc, range) = shops[r.nextInt(shops.size)]
                val acc = if (r.nextInt(4) == 0) "demo-white" else "demo-black"
                txs += Tx("demo-${n++}", acc, at(d, r.nextInt(8, 22), r.nextInt(60)), name, mcc, -r.nextInt(range.first, range.last).toLong() / 100 * 100)
            }
            if (d.dayOfMonth == 5) txs += Tx("demo-${n++}", "demo-black", at(d, 10, 0), "Зарплата", 0, 4500000)
            if (d.dayOfMonth == 12) txs += Tx("demo-${n++}", "demo-black", at(d, 9, 0), "Netflix", 4899, -29900)
            if (d.dayOfMonth == 19) txs += Tx("demo-${n++}", "demo-eur", at(d, 9, 30), "Spotify", 4899, -599, 978)
            if (d.dayOfMonth == 23) txs += Tx("demo-${n++}", "demo-white", at(d, 8, 0), "YouTube Premium", 4899, -16900)
            if (d.dayOfMonth == 9) txs += Tx("demo-${n++}", "demo-black", at(d, 7, 0), "iCloud+", 4899, -9900)
            if (d.dayOfMonth == 6) txs += Tx("demo-${n++}", "demo-black", at(d, 12, 0), "Поповнення «Подушка»", 4829, -300000, kind = "transfer", transferId = "demo-jar2")
            if (d.dayOfMonth == 7) txs += Tx("demo-${n++}", "demo-black", at(d, 12, 0), "Поповнення «На відпустку»", 4829, -120000, kind = "transfer", transferId = "demo-jar1")
            if (back == 1) {
                txs += Tx("demo-${n++}", "demo-black", at(d, 17, 33), "На картку Євро", 4829, -100000, kind = "transfer", transferId = "demo-eur")
                txs += Tx("demo-${n++}", "demo-eur", at(d, 17, 33), "З картки Чорна", 4829, 2050, 978, kind = "transfer", transferId = "demo-black")
            }
            if (d.dayOfMonth == 15) txs += Tx("demo-${n++}", "demo-black", at(d, 18, 5), "Переказ від Олега", 4829, 120000)
        }
        return Db(accounts, txs.sortedByDescending { it.time })
    }
}
