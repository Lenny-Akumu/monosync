package ua.monosync.data

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.core.sync.DriveError
import ua.monosync.core.sync.DriveLogin
import ua.monosync.core.sync.DriveSignedOut
import ua.monosync.core.sync.DriveTokens
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Sign-in with a Google account that is already on the phone. */
object GoogleDoor {
    private const val TYPE = "com.google"

    fun chooser(): Intent = AccountManager.newChooseAccountIntent(null, null, arrayOf(TYPE), null, null, null, null)

    private fun request(who: String) = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DriveLogin.SCOPE))).setAccount(Account(who, TYPE)).build()

    suspend fun ask(context: Context, who: String): AuthorizationResult = withContext(Dispatchers.IO) { authorize(context, who) }

    internal fun authorize(context: Context, who: String) = wait(Identity.getAuthorizationClient(context).authorize(request(who)))

    fun answer(context: Context, data: Intent?): AuthorizationResult = try {
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
    } catch (e: ApiException) {
        throw reason(e)
    }

    internal fun <T> wait(task: Task<T>): T = try {
        Tasks.await(task, 40, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        throw (e.cause as? ApiException)?.let(::reason) ?: IOException(e.cause)
    } catch (e: TimeoutException) {
        throw IOException(e)
    }

    private fun reason(e: ApiException): IOException {
        val text = e.message.orEmpty()
        return when {
            e.statusCode == CommonStatusCodes.DEVELOPER_ERROR || "UNREGISTERED" in text -> DriveError(e.statusCode, DriveLogin.NO_APP)
            e.statusCode == CommonStatusCodes.CANCELED -> DriveError(e.statusCode, "access_denied")
            e.statusCode == CommonStatusCodes.NETWORK_ERROR || e.statusCode == CommonStatusCodes.TIMEOUT -> IOException(e)
            e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED || e.statusCode == CommonStatusCodes.INVALID_ACCOUNT -> DriveSignedOut()
            e.statusCode in listOf(1, 2, 3, 9, CommonStatusCodes.API_NOT_CONNECTED) -> DriveError(e.statusCode, DriveLogin.NO_SERVICES)
            else -> DriveError(e.statusCode, text)
        }
    }
}

/** Google Play services renew the access without the user. */
class PhoneTokens(private val context: Context, private val who: String) : DriveTokens {
    private var token: String? = null
    private var at = 0L

    override fun token(stale: String?): String {
        token?.takeIf { it != stale && System.currentTimeMillis() - at < 5 * 60_000 }?.let { return it }
        if (stale != null) GoogleDoor.wait(Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(stale).build()))
        val r = GoogleDoor.authorize(context, who)
        if (r.hasResolution()) throw DriveSignedOut()
        at = System.currentTimeMillis()
        return (r.accessToken ?: throw DriveSignedOut()).also { token = it }
    }
}
