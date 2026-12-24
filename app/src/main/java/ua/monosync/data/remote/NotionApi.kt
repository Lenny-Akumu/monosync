package ua.monosync.data.remote

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

data class NotionProperty(
    val name: String,
    val type: String,
    val numberFormat: String? = null,
    val relationDataSourceId: String? = null,
    val relationDatabaseId: String? = null,
)

data class NotionDataSource(
    val id: String,
    val databaseId: String?,
    val title: String,
    val properties: List<NotionProperty>,
)

data class NotionPage(val id: String, val title: String)

data class NotionRow(val id: String, val title: String, val numbers: Map<String, Double?>)

class NotionApi(private val tokenProvider: () -> String?) {
    private val base = "https://api.notion.com/v1"

    private fun headers(): Map<String, String> {
        val token = tokenProvider() ?: throw ApiException(401, "Токен Notion не задано")
        return mapOf(
            "Authorization" to "Bearer $token",
            "Notion-Version" to "2025-09-03",
        )
    }

    /** Creates are not retried on 5xx or network errors: Notion may have applied them. */
    private suspend fun request(method: String, path: String, body: JsonElement? = null, idempotent: Boolean = true): JsonObject {
        var attempt = 0
        while (true) {
            throttle()
            val wait = try {
                val text = Http.call(method, base + path, headers(), body?.toString())
                return Http.json.parseToJsonElement(text).jsonObject
            } catch (e: ApiException) {
                val retryable = e.code == 429 || (idempotent && e.code in setOf(409, 500, 502, 503, 504))
                if (!retryable || attempt >= 3) throw e
                e.retryAfterSec?.let { it * 1000 } ?: (1500L * (attempt + 1))
            } catch (e: IOException) {
                if (!idempotent || attempt >= 3) throw e
                1500L * (attempt + 1)
            }
            delay(wait.coerceIn(500L, 60_000L))
            attempt++
        }
    }

    suspend fun me(): String {
        val o = request("GET", "/users/me")
        return o.str("name") ?: o["bot"]?.jsonObjectOrNull()?.get("workspace_name")?.jsonPrimitive?.contentOrNull ?: "Notion"
    }

    suspend fun searchDataSources(): List<NotionDataSource> {
        val result = mutableListOf<NotionDataSource>()
        var cursor: String? = null
        do {
            val body = buildJsonObject {
                putJsonObject("filter") { put("property", "object"); put("value", "data_source") }
                put("page_size", 100)
                cursor?.let { put("start_cursor", it) }
            }
            val o = request("POST", "/search", body)
            o["results"]?.jsonArray?.forEach { el ->
                if (!el.jsonObject.trashed()) parseDataSource(el.jsonObject)?.let(result::add)
            }
            cursor = if (o["has_more"]?.jsonPrimitive?.contentOrNull == "true") o.str("next_cursor") else null
        } while (cursor != null)
        return result
    }

    suspend fun searchPages(): List<NotionPage> {
        val result = mutableListOf<NotionPage>()
        var cursor: String? = null
        do {
            val body = buildJsonObject {
                putJsonObject("filter") { put("property", "object"); put("value", "page") }
                put("page_size", 100)
                cursor?.let { put("start_cursor", it) }
            }
            val o = request("POST", "/search", body)
            o["results"]?.jsonArray?.forEach { el ->
                val page = el.jsonObject
                val parentType = page["parent"]?.jsonObjectOrNull()?.str("type")
                if (parentType == "database_id" || parentType == "data_source_id") return@forEach
                if (page.trashed()) return@forEach
                val title = page["properties"]?.jsonObjectOrNull()?.values?.map { it.jsonObject }
                    ?.firstOrNull { it.str("type") == "title" }?.get("title").plainText()
                page.str("id")?.let { result += NotionPage(it, title.ifBlank { "Без назви" }) }
            }
            cursor = if (o["has_more"]?.jsonPrimitive?.contentOrNull == "true") o.str("next_cursor") else null
        } while (cursor != null)
        return result
    }

    suspend fun createChildPage(parentPageId: String, title: String, icon: JsonObject, children: JsonArray, cover: JsonObject? = null): String {
        val body = buildJsonObject {
            putJsonObject("parent") { put("type", "page_id"); put("page_id", parentPageId) }
            put("icon", icon)
            cover?.let { put("cover", it) }
            putJsonObject("properties") { put("title", title(title)) }
            put("children", children)
        }
        return request("POST", "/pages", body, idempotent = false).str("id") ?: throw ApiException(500, "Notion не повернув id сторінки")
    }

    /** Creates an inline database under a page and returns the id of its data source. */
    suspend fun createDatabase(parentPageId: String, name: String, icon: JsonObject, properties: JsonObject): String {
        val body = buildJsonObject {
            putJsonObject("parent") { put("type", "page_id"); put("page_id", parentPageId) }
            putJsonArray("title") { add(buildJsonObject { putJsonObject("text") { put("content", name) } }) }
            put("is_inline", true)
            put("icon", icon)
            putJsonObject("initial_data_source") { put("properties", properties) }
        }
        val o = request("POST", "/databases", body, idempotent = false)
        return o["data_sources"]?.jsonArray?.firstOrNull()?.jsonObject?.str("id")
            ?: throw ApiException(500, "Notion не повернув базу «$name»")
    }

    suspend fun updateDataSource(id: String, properties: JsonObject) {
        request("PATCH", "/data_sources/$id", buildJsonObject { put("properties", properties) })
    }

    suspend fun dataSource(id: String): NotionDataSource? = parseDataSource(request("GET", "/data_sources/$id"))

    private fun parseDataSource(o: JsonObject): NotionDataSource? {
        if (o.str("object") != "data_source") return null
        val id = o.str("id") ?: return null
        val title = o["title"].plainText().ifBlank { o["name"]?.jsonPrimitive?.contentOrNull ?: "Без назви" }
        val dbId = o["parent"]?.jsonObjectOrNull()?.str("database_id")
            ?: o["database_parent"]?.jsonObjectOrNull()?.str("database_id")
        val props = o["properties"]?.jsonObjectOrNull()?.map { (key, v) ->
            val p = v.jsonObject
            val type = p.str("type") ?: ""
            NotionProperty(
                name = p.str("name") ?: key,
                type = type,
                numberFormat = p["number"]?.jsonObjectOrNull()?.str("format"),
                relationDataSourceId = p["relation"]?.jsonObjectOrNull()?.str("data_source_id"),
                relationDatabaseId = p["relation"]?.jsonObjectOrNull()?.str("database_id"),
            )
        } ?: emptyList()
        return NotionDataSource(id, dbId, title, props)
    }

    suspend fun queryAll(dataSourceId: String, numberProps: List<String> = emptyList()): List<NotionRow> {
        val rows = mutableListOf<NotionRow>()
        var cursor: String? = null
        do {
            val body = buildJsonObject {
                put("page_size", 100)
                cursor?.let { put("start_cursor", it) }
            }
            val o = request("POST", "/data_sources/$dataSourceId/query", body)
            o["results"]?.jsonArray?.forEach { el ->
                val page = el.jsonObject
                if (page.trashed()) return@forEach
                val props = page["properties"]?.jsonObjectOrNull() ?: return@forEach
                val title = props.values.map { it.jsonObject }.firstOrNull { it.str("type") == "title" }
                    ?.get("title").plainText()
                val numbers = numberProps.associateWith { n ->
                    props[n]?.jsonObjectOrNull()?.get("number")?.let { (it as? JsonPrimitive)?.doubleOrNull }
                }
                rows += NotionRow(page.str("id") ?: return@forEach, title.ifBlank { "Без назви" }, numbers)
            }
            cursor = if (o["has_more"]?.jsonPrimitive?.contentOrNull == "true") o.str("next_cursor") else null
        } while (cursor != null)
        return rows
    }

    suspend fun createPage(dataSourceId: String, properties: JsonObject, children: JsonArray? = null): String {
        val body = buildJsonObject {
            putJsonObject("parent") { put("type", "data_source_id"); put("data_source_id", dataSourceId) }
            put("properties", properties)
            if (children != null) put("children", children)
        }
        return request("POST", "/pages", body, idempotent = false).str("id") ?: throw ApiException(500, "Notion не повернув id сторінки")
    }

    /** First live page whose rich_text [property] equals [value]. */
    suspend fun findPage(dataSourceId: String, property: String, value: String): String? {
        val body = buildJsonObject {
            putJsonObject("filter") { put("property", property); putJsonObject("rich_text") { put("equals", value) } }
            put("page_size", 10)
        }
        return request("POST", "/data_sources/$dataSourceId/query", body)["results"]?.jsonArray
            ?.map { it.jsonObject }?.firstOrNull { !it.trashed() }?.str("id")
    }

    suspend fun updatePage(pageId: String, properties: JsonObject) {
        request("PATCH", "/pages/$pageId", buildJsonObject { put("properties", properties) })
    }

    suspend fun trashPage(pageId: String) {
        try {
            request("PATCH", "/pages/$pageId", buildJsonObject { put("in_trash", true) })
        } catch (e: ApiException) {
            if (e.code == 404 || isArchived(e)) return
            if (e.code != 400) throw e
            request("PATCH", "/pages/$pageId", buildJsonObject { put("archived", true) })
        }
    }

    companion object {
        private val gate = Mutex()
        private var nextAt = 0L

        /** Notion allows about 3 requests per second per integration. */
        private suspend fun throttle() = gate.withLock {
            val now = System.currentTimeMillis()
            if (nextAt > now) delay(nextAt - now)
            nextAt = maxOf(now, nextAt) + 340
        }

        fun isArchived(e: ApiException) = e.code == 400 && (e.message ?: "").let { it.contains("archived", true) || it.contains("trash", true) }

        private fun chunks(text: String): List<String> {
            val out = mutableListOf<String>()
            var i = 0
            while (i < text.length && out.size < 100) {
                var end = minOf(i + 2000, text.length)
                if (end < text.length && Character.isHighSurrogate(text[end - 1])) end--
                out += text.substring(i, end)
                i = end
            }
            return out.ifEmpty { listOf("") }
        }

        private fun textItems(text: String, gray: Boolean = false) = buildJsonArray {
            chunks(text).forEach { part ->
                add(buildJsonObject {
                    put("type", "text")
                    putJsonObject("text") { put("content", part) }
                    if (gray) putJsonObject("annotations") { put("color", "gray") }
                })
            }
        }

        fun title(text: String) = buildJsonObject {
            putJsonArray("title") { add(buildJsonObject { putJsonObject("text") { put("content", chunks(text).first()) } }) }
        }

        fun richText(text: String) = buildJsonObject { put("rich_text", textItems(text)) }

        fun number(v: Double) = buildJsonObject { put("number", v) }

        fun select(name: String) = buildJsonObject { putJsonObject("select") { put("name", name) } }

        fun checkbox(v: Boolean) = buildJsonObject { put("checkbox", v) }

        fun heading(text: String) = buildJsonObject {
            put("object", "block")
            put("type", "heading_2")
            putJsonObject("heading_2") { put("rich_text", textItems(text)) }
        }

        fun emptyNumber() = buildJsonObject { put("number", JsonNull) }

        fun date(start: String) = buildJsonObject { putJsonObject("date") { put("start", start) } }

        fun relation(id: String?) = buildJsonObject {
            putJsonArray("relation") { if (id != null) add(buildJsonObject { put("id", id) }) }
        }

        fun paragraph(text: String) = buildJsonObject {
            put("object", "block")
            put("type", "paragraph")
            putJsonObject("paragraph") { put("rich_text", textItems(text, gray = true)) }
        }

        fun externalIcon(url: String) = buildJsonObject { put("type", "external"); putJsonObject("external") { put("url", url) } }

        fun callout(text: String, emoji: String) = buildJsonObject {
            put("object", "block")
            put("type", "callout")
            putJsonObject("callout") {
                put("rich_text", textItems(text))
                putJsonObject("icon") { put("type", "emoji"); put("emoji", emoji) }
                put("color", "gray_background")
            }
        }

        fun blocks(vararg items: JsonObject) = buildJsonArray { items.forEach { add(it) } }
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

private fun JsonObject.trashed() = str("in_trash") == "true" || str("archived") == "true"

private fun JsonElement.jsonObjectOrNull(): JsonObject? = this as? JsonObject

private fun JsonElement?.plainText(): String {
    val arr = this as? JsonArray ?: return ""
    return arr.joinToString("") { el ->
        val o = el as? JsonObject ?: return@joinToString ""
        o.str("plain_text") ?: o["text"]?.jsonObjectOrNull()?.str("content") ?: ""
    }.trim()
}
