package ua.monosync.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.Closeable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Access to monosync's own hidden folder in the user's Google Drive. A newer [at] replaces an older key on the paired device. */
@Serializable
data class DriveKey(val client: String, val secret: String, val refresh: String, val who: String = "", val at: Long = 0) {
    /** The phone signs in by itself and keeps no secrets, such a key is of no use to other devices. */
    val own get() = refresh.isEmpty()
    override fun toString() = "DriveKey($at)"
}

class DriveSignedOut : IOException("signed out")
class DriveError(val code: Int, message: String) : IOException(message)

data class DriveFile(val id: String, val name: String, val tag: String)

/** The few things [CloudSync] needs from a cloud folder. */
interface CloudDisk {
    /** Oldest first, so that two devices starting at once agree on one file. */
    fun files(): List<DriveFile>
    fun read(id: String): ByteArray
    fun create(name: String, bytes: ByteArray): DriveFile
    fun update(id: String, bytes: ByteArray): DriveFile
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
private fun form(vararg p: Pair<String, String>) = p.joinToString("&") { (k, v) -> "$k=${enc(v)}" }.toByteArray()
private fun JsonObject.text(k: String) = this[k]?.jsonPrimitive?.contentOrNull

private fun call(url: String, method: String = "GET", token: String? = null, type: String? = null, body: ByteArray? = null): ByteArray {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        // HttpURLConnection has no PATCH, Google takes it as a header.
        c.requestMethod = if (method == "PATCH") "POST" else method
        if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", type)
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        if (code in 200..299) return c.inputStream.use { it.readBytes() }
        val text = c.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
        throw DriveError(code, reason(text) ?: "HTTP $code")
    } finally {
        c.disconnect()
    }
}

private fun reason(text: String): String? = runCatching {
    val o = Json.parseToJsonElement(text).jsonObject
    when (val e = o["error"]) {
        is JsonObject -> e.text("message")
        else -> o.text("error")
    }
}.getOrNull()

private fun json(b: ByteArray) = Json.parseToJsonElement(b.decodeToString()).jsonObject

/** Gives an access token; [stale] is the one Google has just refused. */
fun interface DriveTokens { fun token(stale: String?): String }

private class KeyTokens(private val key: DriveKey) : DriveTokens {
    private var token: String? = null
    private var until = 0L

    override fun token(stale: String?): String {
        token?.takeIf { it != stale && System.currentTimeMillis() < until }?.let { return it }
        val o = try {
            json(call(TOKEN, "POST", type = FORM, body = form("grant_type" to "refresh_token", "refresh_token" to key.refresh, "client_id" to key.client, "client_secret" to key.secret)))
        } catch (e: DriveError) {
            throw if (e.message == "invalid_grant") DriveSignedOut() else e
        }
        until = System.currentTimeMillis() + ((o["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600) - 120) * 1000
        return o.text("access_token")!!.also { token = it }
    }
}

class DriveStore(private val tokens: DriveTokens) : CloudDisk {
    constructor(key: DriveKey) : this(KeyTokens(key))

    private fun ask(url: String, method: String = "GET", type: String? = null, body: ByteArray? = null): ByteArray {
        val token = tokens.token(null)
        return try {
            call(url, method, token, type, body)
        } catch (e: DriveError) {
            if (e.code != 401) throw e
            call(url, method, tokens.token(token), type, body)
        }
    }

    override fun files(): List<DriveFile> {
        val out = ArrayList<DriveFile>()
        var page: String? = null
        do {
            val o = json(ask("$API/files?spaces=appDataFolder&orderBy=createdTime&pageSize=1000&fields=${enc("nextPageToken,files($FIELDS)")}" + page?.let { "&pageToken=${enc(it)}" }.orEmpty()))
            o["files"]?.jsonArray?.forEach { out += file(it.jsonObject) }
            page = o.text("nextPageToken")
        } while (page != null)
        return out
    }

    override fun read(id: String) = ask("$API/files/${enc(id)}?alt=media")

    override fun create(name: String, bytes: ByteArray): DriveFile {
        val line = "monosync" + ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val head = "--$line\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n{\"name\":\"$name\",\"parents\":[\"appDataFolder\"]}\r\n--$line\r\nContent-Type: $BYTES\r\n\r\n"
        return file(json(ask("$UPLOAD/files?uploadType=multipart&fields=${enc(FIELDS)}", "POST", "multipart/related; boundary=$line", head.toByteArray() + bytes + "\r\n--$line--".toByteArray())))
    }

    override fun update(id: String, bytes: ByteArray) = file(json(ask("$UPLOAD/files/${enc(id)}?uploadType=media&fields=${enc(FIELDS)}", "PATCH", BYTES, bytes)))

    fun who(): String = json(ask("$API/about?fields=${enc("user(emailAddress)")}"))["user"]?.jsonObject?.text("emailAddress").orEmpty()

    private fun file(o: JsonObject) = DriveFile(o.text("id")!!, o.text("name").orEmpty(), o.text("md5Checksum").orEmpty())

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        const val FIELDS = "id,name,md5Checksum"
        const val BYTES = "application/octet-stream"
    }
}

private const val TOKEN = "https://oauth2.googleapis.com/token"
private const val FORM = "application/x-www-form-urlencoded"

/** Sign-in through the system browser: Google sends the answer to a local port that only this app listens to. */
class DriveLogin(private val client: String, private val secret: String) : Closeable {
    private val door = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
    private val state = random(24)
    private val proof = random(48)
    private val back = "http://127.0.0.1:${door.localPort}"

    val url = "https://accounts.google.com/o/oauth2/v2/auth?" + form(
        "client_id" to client, "redirect_uri" to back, "response_type" to "code", "scope" to SCOPE, "state" to state,
        "code_challenge" to b64(MessageDigest.getInstance("SHA-256").digest(proof.toByteArray())), "code_challenge_method" to "S256",
        "access_type" to "offline", "prompt" to "consent",
    ).decodeToString()

    /** Waits for the browser; [page] is what it shows at the end. */
    fun await(page: (ok: Boolean) -> String): DriveKey {
        val code = code(page)
        val o = json(call(TOKEN, "POST", type = FORM, body = form("grant_type" to "authorization_code", "code" to code, "client_id" to client, "client_secret" to secret, "redirect_uri" to back, "code_verifier" to proof)))
        if (SCOPE !in o.text("scope").orEmpty()) throw DriveError(403, NO_SCOPE)
        val key = DriveKey(client, secret, o.text("refresh_token") ?: throw DriveError(400, "no refresh token"), at = System.currentTimeMillis())
        return key.copy(who = runCatching { DriveStore(key).who() }.getOrDefault(""))
    }

    internal fun code(page: (ok: Boolean) -> String): String {
        door.soTimeout = 5 * 60_000
        while (true) door.accept().use { s ->
            s.soTimeout = 5_000
            val line = runCatching { s.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty()
            val q = line.split(' ').getOrNull(1)?.substringAfter('?', "").orEmpty().split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            // Browsers ask for an icon too, and other pages can knock here.
            if (q["state"] != state) { runCatching { s.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()) }; return@use }
            val code = q["code"]
            val html = page(code != null).toByteArray()
            runCatching { s.getOutputStream().run { write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(html); flush() } }
            return code ?: throw DriveError(403, q["error"] ?: "access_denied")
        }
    }

    override fun close() = door.close()

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val NO_SCOPE = "no drive scope"
        const val NO_APP = "unknown app"
        const val NO_SERVICES = "no google services"
        private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
        private fun random(n: Int) = b64(ByteArray(n).also { SecureRandom().nextBytes(it) })
    }
}

/** A reason the user can act on. */
fun driveProblem(e: Throwable): String = when {
    e is DriveSignedOut -> "Google більше не приймає цей вхід. Увійди в Google Drive ще раз"
    e is CloudNeedsUpdate -> "Інший пристрій уже має новіший monosync. Онови застосунок"
    e is DriveError && e.message == DriveLogin.NO_SCOPE -> "Google не дав доступу до Drive. Увійди ще раз і постав галочку біля дозволу"
    e is DriveError && e.message == DriveLogin.NO_APP -> "Google ще не знає цього застосунку"
    e is DriveError && e.message == DriveLogin.NO_SERVICES -> "Онови або ввімкни сервіси Google Play на телефоні"
    e is DriveError && e.message == "access_denied" -> "Вхід у Google скасовано"
    e is DriveError && (e.message == "invalid_client" || e.message == "unauthorized_client") -> "Google не знає такого Client ID або секрету"
    e is DriveError && ("has not been used" in e.message.orEmpty() || "is disabled" in e.message.orEmpty()) -> "Увімкни Google Drive API у своєму проєкті Google Cloud"
    e is DriveError && "quota" in e.message.orEmpty() -> "На Google Drive закінчилось місце"
    e is DriveError -> "Google Drive відповів помилкою ${e.code}"
    e is IOException -> "Немає зв'язку з Google Drive"
    else -> "Не вдалося синхронізувати"
}
