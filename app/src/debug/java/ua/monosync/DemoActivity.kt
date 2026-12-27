package ua.monosync

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.Source
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.ui.MainActivity
import ua.monosync.ui.components.demoLean

/** Emulator check: fills the app with made-up data and opens it in the asked design. */
class DemoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("plain", false)) return plain()
        intent.getStringExtra("lean")?.split(",")?.map { it.toFloat() }?.let { demoLean = Offset(it[0], it[1]) }
        val repo = (application as MonoSyncApp).repo
        runBlocking(Dispatchers.IO) {
            intent.getStringExtra("style")?.let { repo.settings.setHomeStyle(it) }
            intent.getStringExtra("cash")?.let { repo.settings.setCashLook(it) }
            repo.settings.setSnow(false)
            if (intent.getBooleanExtra("token", false)) repo.secrets.setMonoToken("demo")
            repo.settings.setAiProvider("claude")
            repo.secrets.setAiKey("claude", "demo")
            val now = System.currentTimeMillis()
            repo.db.accounts().run {
                upsert(AccountEntity("a", "Чорна", "a", "black", maskedPan = "444111******4417", balance = 248_055, creditLimit = 1_000_000, confirmed = true))
                upsert(AccountEntity("b", "Біла", "b", "white", maskedPan = "444111******2048", balance = 312_400, confirmed = true, sortOrder = 1))
                upsert(AccountEntity("c", "Долар", "c", "black", currency = 840, balance = 84_210, confirmed = true, sortOrder = 2))
                upsert(AccountEntity("j", "Відпустка", "j", "jar", balance = 1_842_300, goal = 4_000_000, confirmed = true))
            }
            if (repo.db.transactions().byMonoId("d0") == null) listOf(
                Triple("Сільпо", -48_600L, 5411), Triple("Aroma Kava", -9_500L, 5814), Triple("Uklon", -17_300L, 4121),
                Triple("Зарплата", 4_250_000L, 0), Triple("Rozetka", -289_900L, 5732), Triple("Аптека 9-1-1", -36_250L, 5912), Triple("Netflix", -29_900L, 4899),
            ).forEachIndexed { i, (name, sum, mcc) ->
                repo.db.transactions().insert(
                    TransactionEntity(
                        monoId = "d$i", accountId = "a", time = now - i * 7 * 3600_000L, amount = sum, currency = 980, description = name, mcc = mcc,
                        kind = if (sum > 0) Kind.INCOME else Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED,
                    ),
                )
            }
            repo.db.subscriptions().insert(SubscriptionEntity(key = "netflix", name = "Netflix", amount = 29_900, currency = 980, accountId = "a", period = "MONTHLY", lastCharge = now, nextCharge = now + 20 * 86_400_000L, manual = true))
        }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** A stock view swinging in perspective, to compare the emulator with. */
    private fun plain() {
        val box = View(this).apply { setBackgroundColor(Color.rgb(0, 214, 79)); rotation = -6f }
        setContentView(FrameLayout(this).apply { addView(box, FrameLayout.LayoutParams(500, 320, Gravity.CENTER)) })
        for ((p, v) in listOf(View.ROTATION_Y to 17f, View.ROTATION_X to 11f)) ObjectAnimator.ofFloat(box, p, -v, v).apply {
            duration = if (v > 12f) 1500 else 1100
            repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE
        }.start()
    }
}
