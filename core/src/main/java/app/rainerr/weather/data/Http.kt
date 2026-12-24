package app.rainerr.weather.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Minimal HTTP client on the platform stack: no extra libraries, transparent gzip, short timeouts. */
class HttpStatusException(val code: Int, body: String) : IOException("HTTP $code: $body")

object Http {
    /** Names the app and where to reach its maker, as MET Norway and OpenStreetMap require. */
    const val USER_AGENT = "RainerrWeather/1.0 (Android; +https://github.com/Ihnatov-yuri/rainerr)"

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonObject =
        getElement(url, headers) as? JsonObject ?: throw IOException("Unexpected response")

    /** For answers that can be a list, such as an Open-Meteo request for several places at once. */
    suspend fun getElement(
        url: String, headers: Map<String, String> = emptyMap(), connectMs: Int = 10_000, readMs: Int = 15_000,
    ): JsonElement = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = connectMs
            conn.readTimeout = readMs
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw HttpStatusException(code, err.take(200))
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            runCatching { Json.parseToJsonElement(body) }
                .getOrElse { throw IOException("Unexpected response", it) }
        } finally {
            conn.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
fun JsonObject.double(key: String): Double? = this[key].asDouble()
fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
fun JsonObject.int(key: String): Int? = this[key].asDouble()?.let { Math.round(it).toInt() }
fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

fun JsonElement?.asDouble(): Double? =
    if (this == null || this is JsonNull) null else (this as? JsonPrimitive)?.doubleOrNull

fun JsonArray?.doubles(): List<Double?> = this?.map { it.asDouble() } ?: emptyList()
fun JsonArray?.longs(): List<Long?> = this?.map { (it as? JsonPrimitive)?.longOrNull } ?: emptyList()
