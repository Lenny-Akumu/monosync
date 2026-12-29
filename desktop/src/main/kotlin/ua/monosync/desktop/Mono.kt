package ua.monosync.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Serializable
data class MonoAccount(
    val id: String,
    val balance: Long = 0,
    val creditLimit: Long = 0,
    val type: String = "black",
    val currencyCode: Int = 980,
    val maskedPan: List<String> = emptyList(),
)

@Serializable
data class MonoJar(val id: String, val title: String = "", val currencyCode: Int = 980, val balance: Long = 0, val goal: Long? = null)

@Serializable
data class MonoClient(val name: String = "", val accounts: List<MonoAccount> = emptyList(), val jars: List<MonoJar> = emptyList())

@Serializable
data class MonoItem(
    val id: String,
    val time: Long,
    val description: String = "",
    val mcc: Int = 0,
    val amount: Long = 0,
    /** Currency of the operation, the account may have another one. */
    val currencyCode: Int = 980,
    val operationAmount: Long? = null,
    val balance: Long? = null,
    val comment: String? = null,
    val counterName: String? = null,
)

class MonoError(message: String, val code: Int) : Exception(message)

private val pages by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build() }

/** An open page, asked for without any keys. */
fun loadPage(url: String): String {
    val res = pages.send(HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(30)).GET().build(), HttpResponse.BodyHandlers.ofString())
    check(res.statusCode() == 200) { "HTTP ${res.statusCode()}" }
    return res.body()
}

class MonoApi(private val token: String) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()
    private val json = Json { ignoreUnknownKeys = true }

    private fun get(path: String): String {
        val req = HttpRequest.newBuilder(URI("https://api.monobank.ua$path"))
            .header("X-Token", token).timeout(Duration.ofSeconds(40)).GET().build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() != 200) {
            val msg = when (res.statusCode()) {
                401, 403 -> "Токен Monobank не підходить"
                429 -> "Monobank просить зачекати хвилину"
                else -> "Monobank відповів помилкою ${res.statusCode()}"
            }
            throw MonoError(msg, res.statusCode())
        }
        return res.body()
    }

    fun client(): MonoClient = json.decodeFromString(get("/personal/client-info"))

    fun statement(account: String, fromSec: Long, toSec: Long): List<MonoItem> =
        json.decodeFromString(get("/personal/statement/$account/$fromSec/$toSec"))
}

fun cardName(type: String, currency: Int): String = when {
    currency == 978 -> "Євро"
    currency == 840 -> "Долар"
    else -> when (type) {
        "black" -> "Чорна"
        "white" -> "Біла"
        "platinum" -> "Platinum"
        "iron" -> "Iron"
        "fop" -> "ФОП"
        "yellow" -> "Жовта"
        "eAid" -> "єПідтримка"
        else -> type.replaceFirstChar { it.uppercase() }
    }
}
