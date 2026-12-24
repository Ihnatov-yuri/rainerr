package app.rainerr.weather.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import app.rainerr.weather.domain.Condition
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max

/** Open-Meteo forecast, multi-model consensus, air quality and geocoding. Data licence: CC BY 4.0. */
object OpenMeteo {
    private const val FORECAST = "https://api.open-meteo.com/v1/forecast"
    private const val AIR = "https://air-quality-api.open-meteo.com/v1/air-quality"
    private const val GEO = "https://geocoding-api.open-meteo.com/v1/search"

    /** Independent models compared in the "model agreement" card. */
    val CONSENSUS_MODELS = listOf(
        "ecmwf_ifs" to "ECMWF IFS",
        "ecmwf_aifs025_single" to "ECMWF AI",
        "icon_seamless" to "DWD ICON",
        "meteofrance_seamless" to "Météo-France",
        "ukmo_seamless" to "UK Met Office",
        "gfs_seamless" to "NOAA GFS",
    )

    data class Primary(
        val timezone: String,
        val current: Current,
        val hourly: List<Hour>,
        val daily: List<Day>,
        val nowcast: List<NowcastPoint>,
        val elevation: Double? = null,
        /** The model the forecast came from, as the app names it. */
        val modelLabel: String = "",
    )

    private fun coords(lat: Double, lon: Double) =
        "latitude=${"%.4f".format(Locale.US, lat)}&longitude=${"%.4f".format(Locale.US, lon)}"

    suspend fun forecast(lat: Double, lon: Double, model: ForecastModel): Primary {
        val choice = model.choiceFor(lat, lon)
        if (choice.fillFrom == null) return parsePrimary(Http.getJson(forecastUrl(lat, lon, choice.apiId))).copy(modelLabel = choice.label)
        // A regional model, with the best match in the same answer to fill what it lacks: the days past its
        // range, the chance of rain and anything else it leaves empty.
        val both = Http.getJson(forecastUrl(lat, lon, "${choice.apiId},${choice.fillFrom}"))
        return parsePrimary(mergeModels(both, choice.apiId, choice.fillFrom, nowcastFirst = choice.nowcastFrom))
            .copy(modelLabel = choice.label)
    }

    /**
     * An answer for two models has every value twice, its name ending in each model's id. This makes one
     * answer of them: [first]'s value wherever it has one, else [second]'s; for the 15-minute steps
     * [nowcastFirst] goes first. Values that are not per model, such as the times, stay as they are.
     */
    fun mergeModels(root: JsonObject, first: String, second: String, nowcastFirst: String = first): JsonObject {
        fun merge(section: JsonObject, a: String, b: String): JsonObject {
            val out = LinkedHashMap<String, JsonElement>()
            for ((key, value) in section) {
                val base = when {
                    key.endsWith("_$a") -> key.removeSuffix("_$a")
                    key.endsWith("_$b") -> key.removeSuffix("_$b")
                    else -> { out.putIfAbsent(key, value); continue }
                }
                if (out.containsKey(base)) continue
                val va = section["${base}_$a"]
                val vb = section["${base}_$b"]
                out[base] = when {
                    va is JsonArray && vb is JsonArray ->
                        JsonArray(List(max(va.size, vb.size)) { i -> va.getOrNull(i).orNull() ?: vb.getOrNull(i) ?: JsonNull })
                    else -> va.orNull() ?: vb ?: JsonNull
                }
            }
            return JsonObject(out)
        }
        val second2 = if (nowcastFirst == first) second else first
        return JsonObject(root.mapValues { (key, value) ->
            when {
                value !is JsonObject -> value
                key == "minutely_15" || key == "minutely_15_units" -> merge(value, nowcastFirst, second2)
                else -> merge(value, first, second)
            }
        })
    }

    private fun JsonElement?.orNull(): JsonElement? = if (this == null || this is JsonNull) null else this

    private fun forecastUrl(lat: Double, lon: Double, models: String): String {
        val url = "$FORECAST?${coords(lat, lon)}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code," +
            "cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,dew_point_2m,uv_index,visibility," +
            "shortwave_radiation" +
            "&hourly=temperature_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,is_day," +
            "wind_speed_10m,wind_direction_10m,uv_index,relative_humidity_2m,shortwave_radiation" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max," +
            "sunrise,sunset,uv_index_max,wind_speed_10m_max,wind_direction_10m_dominant" +
            // A step holds the 15 minutes before its time stamp, so the first one has mostly gone by when it
            // arrives: 13 steps cover the full 3 hours ahead.
            "&minutely_15=precipitation&forecast_minutely_15=13&past_minutely_15=0" +
            // Yesterday's hours come along for "3° colder than yesterday"; the views skip past hours and days.
            "&past_days=1&forecast_days=14&timezone=auto&timeformat=unixtime" +
            "&models=$models"
        return url
    }

    /**
     * The daily time stamps are the local date at the single UTC offset of the moment of the request, also
     * for days on the far side of a clock change, where they land at 23:00 or 01:00. This puts each one at
     * the real local midnight of its date.
     */
    private fun localMidnights(root: JsonObject): (Long) -> Long {
        val zone = zoneOf(root.str("timezone"))
        val offset = root.long("utc_offset_seconds") ?: 0L
        return { stamp -> LocalDate.ofEpochDay(Math.floorDiv(stamp + offset, 86_400L)).atStartOfDay(zone).toEpochSecond() }
    }

    private fun zoneOf(id: String?): ZoneId = runCatching { ZoneId.of(id ?: "UTC") }.getOrDefault(ZoneId.of("UTC"))

    fun parsePrimary(root: JsonObject): Primary {
        val timezone = root.str("timezone") ?: "UTC"
        val midnight = localMidnights(root)
        val c = root.obj("current") ?: throw IOException("No current conditions")
        val current = Current(
            time = c.long("time") ?: (System.currentTimeMillis() / 1000),
            temp = c.double("temperature_2m") ?: throw IOException("No temperature"),
            feelsLike = c.double("apparent_temperature"),
            humidity = c.int("relative_humidity_2m"),
            code = c.int("weather_code") ?: 0,
            isDay = (c.int("is_day") ?: 1) == 1,
            precip = c.double("precipitation"),
            cloudCover = c.int("cloud_cover"),
            pressure = c.double("pressure_msl"),
            windSpeed = c.double("wind_speed_10m"),
            windDir = c.int("wind_direction_10m"),
            windGusts = c.double("wind_gusts_10m"),
            dewPoint = c.double("dew_point_2m"),
            uv = c.double("uv_index"),
            visibility = c.double("visibility"),
            radiation = c.double("shortwave_radiation"),
        )

        val h = root.obj("hourly")
        val hourly = buildList {
            if (h != null) {
                val t = h.arr("time").longs()
                val temp = h.arr("temperature_2m").doubles()
                val feels = h.arr("apparent_temperature").doubles()
                val prob = h.arr("precipitation_probability").doubles()
                val pr = h.arr("precipitation").doubles()
                val code = h.arr("weather_code").doubles()
                val day = h.arr("is_day").doubles()
                val ws = h.arr("wind_speed_10m").doubles()
                val wd = h.arr("wind_direction_10m").doubles()
                val uv = h.arr("uv_index").doubles()
                val rh = h.arr("relative_humidity_2m").doubles()
                val sw = h.arr("shortwave_radiation").doubles()
                for (i in t.indices) {
                    val time = t[i] ?: continue
                    val tv = temp.getOrNull(i) ?: continue
                    add(
                        Hour(
                            time = time, temp = tv, feelsLike = feels.getOrNull(i),
                            code = code.getOrNull(i)?.toInt() ?: 0,
                            isDay = (day.getOrNull(i) ?: 1.0) >= 0.5,
                            // Open-Meteo gives the amount and chance of the hour BEFORE each time stamp. An
                            // hour here runs from its time on, so both come from the next stamp.
                            precipProb = prob.getOrNull(i + 1)?.toInt(),
                            precip = pr.getOrNull(i + 1),
                            windSpeed = ws.getOrNull(i), windDir = wd.getOrNull(i)?.toInt(),
                            uv = uv.getOrNull(i), humidity = rh.getOrNull(i)?.toInt(), radiation = sw.getOrNull(i),
                        )
                    )
                }
            }
        }

        val d = root.obj("daily")
        val daily = buildList {
            if (d != null) {
                val t = d.arr("time").longs()
                val code = d.arr("weather_code").doubles()
                val max = d.arr("temperature_2m_max").doubles()
                val min = d.arr("temperature_2m_min").doubles()
                val ps = d.arr("precipitation_sum").doubles()
                val pp = d.arr("precipitation_probability_max").doubles()
                val rise = d.arr("sunrise").longs()
                val set = d.arr("sunset").longs()
                val uv = d.arr("uv_index_max").doubles()
                val wm = d.arr("wind_speed_10m_max").doubles()
                val wd = d.arr("wind_direction_10m_dominant").doubles()
                for (i in t.indices) {
                    val date = midnight(t[i] ?: continue)
                    val hi = max.getOrNull(i) ?: continue
                    val lo = min.getOrNull(i) ?: continue
                    add(
                        Day(
                            date = date, code = code.getOrNull(i)?.toInt() ?: 0, max = hi, min = lo,
                            precipSum = ps.getOrNull(i), precipProb = pp.getOrNull(i)?.toInt(),
                            sunrise = rise.getOrNull(i), sunset = set.getOrNull(i),
                            uvMax = uv.getOrNull(i), windMax = wm.getOrNull(i), windDir = wd.getOrNull(i)?.toInt(),
                        )
                    )
                }
            }
        }

        val nowcast = parseNowcast(root)
        if (hourly.isEmpty() || daily.isEmpty()) throw IOException("Incomplete forecast")
        // The API's daily code is the most severe weather of the whole day, night included, so a mostly
        // sunny day with an overcast hour reads "Cloudy". The hours say what the day is really like.
        val zone = zoneOf(timezone)
        val described = daily.map { d ->
            // A day is 23 or 25 hours long when the clocks change.
            val end = Instant.ofEpochSecond(d.date).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toEpochSecond()
            val hours = hourly.filter { it.time >= d.date && it.time < end }
            app.rainerr.weather.domain.Riding.withRidingHours(d.copy(code = Condition.dayCode(d.code, d.precipSum, hours)), hours)
        }
        return Primary(timezone, current, hourly, described, nowcast, root.double("elevation"))
    }

    /** The 15-minute precipitation steps of an answer, empty when it has none. */
    fun parseNowcast(root: JsonObject): List<NowcastPoint> = buildList {
        val m = root.obj("minutely_15") ?: return@buildList
        val t = m.arr("time").longs()
        val p = m.arr("precipitation").doubles()
        for (i in t.indices) {
            val time = t[i] ?: continue
            val v = p.getOrNull(i) ?: continue
            add(NowcastPoint(time, v))
        }
    }

    suspend fun consensus(lat: Double, lon: Double): Consensus {
        val ids = CONSENSUS_MODELS.joinToString(",") { it.first }
        val url = "$FORECAST?${coords(lat, lon)}" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_sum" +
            // Two weeks: beyond a week the spread between the models draws the fuzzy edges of the daily bars.
            "&forecast_days=14&timezone=auto&timeformat=unixtime&models=$ids"
        return parseConsensus(Http.getJson(url))
    }

    fun parseConsensus(root: JsonObject): Consensus {
        val d = root.obj("daily") ?: throw IOException("No daily data")
        val dates = d.arr("time").longs().filterNotNull().map(localMidnights(root))
        val runs = CONSENSUS_MODELS.mapNotNull { (id, label) ->
            val highs = d.arr("temperature_2m_max_$id").doubles()
            if (highs.all { it == null }) return@mapNotNull null
            ModelRun(
                id = id, label = label, highs = highs,
                lows = d.arr("temperature_2m_min_$id").doubles(),
                precip = d.arr("precipitation_sum_$id").doubles(),
            )
        }
        return Consensus(dates, runs)
    }

    /**
     * The next three days, hour by hour, at every point along a ride, in one request. Each list in the
     * answer belongs to the point at the same position.
     */
    suspend fun along(points: List<LatLon>, model: ForecastModel): List<List<RideHour>> {
        val lats = points.joinToString(",") { "%.4f".format(Locale.US, it.lat) }
        val lons = points.joinToString(",") { "%.4f".format(Locale.US, it.lon) }
        val url = "$FORECAST?latitude=$lats&longitude=$lons" +
            "&hourly=temperature_2m,precipitation,precipitation_probability,weather_code,is_day," +
            "wind_speed_10m,wind_gusts_10m,visibility" +
            "&forecast_days=3&timezone=GMT&timeformat=unixtime&models=${model.apiId}"
        val root = Http.getElement(url)
        val list = (root as? kotlinx.serialization.json.JsonArray)?.map { it as JsonObject } ?: listOf(root as JsonObject)
        if (list.size != points.size) throw IOException("Incomplete forecast")
        return list.map(::parseRideHours)
    }

    internal fun parseRideHours(root: JsonObject): List<RideHour> {
        val h = root.obj("hourly") ?: return emptyList()
        val t = h.arr("time").longs()
        val temp = h.arr("temperature_2m").doubles()
        val pr = h.arr("precipitation").doubles()
        val prob = h.arr("precipitation_probability").doubles()
        val code = h.arr("weather_code").doubles()
        val day = h.arr("is_day").doubles()
        val ws = h.arr("wind_speed_10m").doubles()
        val wg = h.arr("wind_gusts_10m").doubles()
        val vis = h.arr("visibility").doubles()
        return t.indices.mapNotNull { i ->
            RideHour(
                time = t[i] ?: return@mapNotNull null,
                temp = temp.getOrNull(i) ?: return@mapNotNull null,
                precip = pr.getOrNull(i) ?: 0.0,
                precipProb = prob.getOrNull(i)?.toInt(),
                code = code.getOrNull(i)?.toInt() ?: 0,
                isDay = (day.getOrNull(i) ?: 1.0) >= 0.5,
                wind = ws.getOrNull(i) ?: 0.0,
                gusts = wg.getOrNull(i),
                visibility = vis.getOrNull(i),
            )
        }
    }

    suspend fun airQuality(lat: Double, lon: Double): AirQuality {
        val url = "$AIR?${coords(lat, lon)}" +
            "&current=european_aqi,us_aqi,pm2_5,pm10,nitrogen_dioxide,ozone&timezone=auto"
        val c = Http.getJson(url).obj("current") ?: throw IOException("No air quality")
        return AirQuality(
            europeanAqi = c.int("european_aqi"), usAqi = c.int("us_aqi"),
            pm25 = c.double("pm2_5"), pm10 = c.double("pm10"),
            no2 = c.double("nitrogen_dioxide"), ozone = c.double("ozone"),
        )
    }

    suspend fun search(query: String, language: String): List<GeoResult> {
        val url = "$GEO?name=${Http.enc(query)}&count=12&language=${Http.enc(language)}&format=json"
        val results = Http.getJson(url).arr("results") ?: return emptyList()
        return results.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            GeoResult(
                name = o.str("name") ?: return@mapNotNull null,
                region = o.str("admin1").orEmpty(),
                country = o.str("country").orEmpty(),
                lat = o.double("latitude") ?: return@mapNotNull null,
                lon = o.double("longitude") ?: return@mapNotNull null,
            )
        }
    }
}
