package app.rainerr.weather.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.util.Locale

/**
 * KNMI's radar nowcast: rain in 5-minute sums for the next two hours over the Netherlands and Belgium,
 * worked out from the radar images, so it knows where a shower is now and where it is heading. It is
 * read for one point through KNMI's map service, one request for the whole two hours.
 * Open data from KNMI, CC BY 4.0.
 *
 * With the user's own KNMI key the request counts against that key alone; without one it goes to the
 * anonymous endpoint, whose quota every anonymous user shares, and then only when the app is open, not
 * for background refreshes. Either way, when it fails the model's own 15-minute rain stays in use.
 */
object KnmiRadar {
    private const val ANONYMOUS = "https://anonymous.api.dataplatform.knmi.nl/wms/adaguc-server"
    private const val KEYED = "https://api.dataplatform.knmi.nl/wms/adaguc-server"
    private const val DATASET = "radar_forecast_2.0a"
    private const val LAYER = "precipitation_nowcast"
    private const val FIVE = 5 * 60L

    /** Where the Dutch radars see well enough for a nowcast: the Netherlands and Belgium. */
    fun covers(lat: Double, lon: Double) = lat in 49.4..53.8 && lon in 2.5..7.3

    /** Rain in [Live.NOWCAST_STEP]-long steps, from about now for two hours. */
    suspend fun nowcast(lat: Double, lon: Double, apiKey: String?, now: Long = System.currentTimeMillis() / 1000): List<NowcastPoint> {
        val start = Math.floorDiv(now, FIVE) * FIVE - 2 * FIVE
        val end = start + 26 * FIVE
        val d = 0.005
        val bbox = listOf(lat - d, lon - d, lat + d, lon + d).joinToString(",") { "%.4f".format(Locale.US, it) }
        val key = apiKey?.trim().orEmpty()
        val url = (if (key.isEmpty()) ANONYMOUS else KEYED) +
            "?DATASET=$DATASET&SERVICE=WMS&VERSION=1.3.0&REQUEST=GetFeatureInfo" +
            "&LAYERS=$LAYER&QUERY_LAYERS=$LAYER&CRS=EPSG:4326&BBOX=$bbox&WIDTH=3&HEIGHT=3&I=1&J=1" +
            "&INFO_FORMAT=application/json&TIME=${iso(start)}/${iso(end)}"
        val headers = if (key.isEmpty()) emptyMap() else mapOf("Authorization" to key)
        // Short timeouts: the radar is extra, and the forecast should not wait long for it.
        return steps(parse(Http.getElement(url, headers, connectMs = 7_000, readMs = 6_000)))
    }

    private fun iso(sec: Long) = Instant.ofEpochSecond(sec).toString()

    /**
     * The 5-minute values of an answer, by time. A forecast answer can hold several runs, each a map of
     * times to values; the newest run is used. Values that are missing, negative or not plausible as five
     * minutes of rain make the whole answer count as unusable.
     */
    fun parse(root: JsonElement): List<Pair<Long, Double>> {
        val layer = when (root) {
            is JsonArray -> root.firstOrNull { it is JsonObject && it.containsKey("data") } as? JsonObject
            is JsonObject -> root.takeIf { it.containsKey("data") }
            else -> null
        } ?: return emptyList()
        val series = latestSeries(layer["data"] ?: return emptyList()) ?: return emptyList()
        // The layer holds 5-minute amounts in mm; should it ever give a rate per hour, that is a twelfth.
        // Any other unit makes the answer unusable rather than misread.
        val units = (layer["units"] as? JsonPrimitive)?.content.orEmpty().lowercase(Locale.US).replace(" ", "")
        val perHour = when (units) {
            "", "mm", "kg/m2", "kgm-2", "kg/m^2", "kgm**-2" -> false
            "mm/h", "mmh-1", "mm/hr", "mm/hour", "kg/m2/h", "kgm-2h-1" -> true
            else -> return emptyList()
        }
        val out = series.mapNotNull { (time, value) ->
            val t = runCatching { Instant.parse(time).epochSecond }.getOrNull() ?: return@mapNotNull null
            val v = (value as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() } ?: return@mapNotNull null
            t to if (perHour) v / 12.0 else v
        }.sortedBy { it.first }
        if (out.any { !it.second.isFinite() || it.second < 0.0 || it.second > 50.0 }) return emptyList()
        return out
    }

    private fun latestSeries(data: JsonElement): Map<String, JsonElement>? {
        val obj = data as? JsonObject ?: return null
        if (obj.isEmpty()) return null
        if (obj.values.all { it is JsonPrimitive }) return obj
        // Nested by run: take the newest run (ISO times sort as text).
        val newest = obj.filterValues { it is JsonObject }.maxByOrNull { it.key } ?: return null
        return latestSeries(newest.value)
    }

    /**
     * Sums the 5-minute values into the app's 15-minute steps: a step at time t holds the rain of the
     * quarter hour before it, as the model's steps do. Only whole steps are kept.
     */
    fun steps(fiveMinutes: List<Pair<Long, Double>>, step: Long = 15 * 60L): List<NowcastPoint> {
        if (fiveMinutes.isEmpty()) return emptyList()
        val byTime = fiveMinutes.toMap()
        val first = Math.floorDiv(fiveMinutes.first().first, step) * step + step
        val last = fiveMinutes.last().first
        return buildList {
            var t = first
            while (t <= last) {
                val parts = (0 until (step / FIVE).toInt()).map { byTime[t - it * FIVE] }
                if (parts.all { it != null }) add(NowcastPoint(t, parts.sumOf { it!! }))
                t += step
            }
        }
    }

    /**
     * One step every quarter hour: the radar's over its own span, the model's before and after it. A
     * quarter the radar lacks inside its span takes the mean of the radar's steps on either side, so the
     * model never puts in a shower the radar does not see.
     */
    fun merge(model: List<NowcastPoint>, radar: List<NowcastPoint>, step: Long = 15 * 60L): List<NowcastPoint> {
        if (radar.isEmpty()) return model
        val first = radar.first().time
        val last = radar.last().time
        val byTime = radar.associateBy { it.time }
        val span = buildList {
            var t = first
            while (t <= last) {
                val own = byTime[t]
                if (own != null) add(own) else {
                    val before = radar.last { it.time < t }
                    val after = radar.first { it.time > t }
                    add(NowcastPoint(t, (before.precip + after.precip) / 2))
                }
                t += step
            }
        }
        return model.filter { it.time < first } + span + model.filter { it.time > last }
    }

    private class Cached(val lat: Double, val lon: Double, val key: String, val at: Long, val points: List<NowcastPoint>)
    @Volatile private var cached: Cached? = null

    /**
     * [nowcast], answered from memory when the same place asked less than four minutes ago: the radar
     * runs every five minutes, and a widget, an alert check and the open app often ask at once.
     */
    suspend fun nowcastCached(lat: Double, lon: Double, apiKey: String?, now: Long = System.currentTimeMillis() / 1000): List<NowcastPoint> {
        val key = apiKey?.trim().orEmpty()
        cached?.let { c ->
            if (c.key == key && now - c.at in 0 until 240 && kotlin.math.abs(c.lat - lat) < 0.005 && kotlin.math.abs(c.lon - lon) < 0.005) return c.points
        }
        val points = nowcast(lat, lon, apiKey, now)
        if (points.isNotEmpty()) cached = Cached(lat, lon, key, now, points)
        return points
    }
}
