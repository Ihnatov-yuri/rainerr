package app.rainerr.weather.data

import kotlinx.serialization.json.JsonObject
import app.rainerr.weather.domain.Astro
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * MET Norway Locationforecast 2.0 (ECMWF-based globally, MEPS 2.5 km in the Nordics).
 * Used as an independent second opinion and as a full fallback when Open-Meteo is unreachable.
 * Data licence: CC BY 4.0 (MET Norway).
 */
object MetNo {
    private const val URL = "https://api.met.no/weatherapi/locationforecast/2.0/complete"
    const val MODEL_ID = "metno"
    const val LABEL = "MET Norway"

    class Point(
        val time: Long,
        val temp: Double,
        val humidity: Double?,
        val pressure: Double?,
        val windMs: Double?,
        val windDir: Double?,
        val dewPoint: Double?,
        val cloud: Double?,
        val uv: Double?,
        val symbol1h: String?,
        val precip1h: Double?,
        val symbol6h: String?,
        val precip6h: Double?,
        /** Highest and lowest temperature of the 6 hours from this point on. */
        val max6h: Double? = null,
        val min6h: Double? = null,
    )

    suspend fun fetch(lat: Double, lon: Double): List<Point> {
        // MET Norway asks for at most 4 decimals in coordinates.
        val url = "$URL?lat=${"%.4f".format(Locale.US, lat)}&lon=${"%.4f".format(Locale.US, lon)}"
        return parse(Http.getJson(url))
    }

    fun parse(root: JsonObject): List<Point> {
        val ts = root.obj("properties")?.arr("timeseries") ?: throw IOException("No timeseries")
        return ts.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val time = o.str("time")?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() }
                ?: return@mapNotNull null
            val data = o.obj("data") ?: return@mapNotNull null
            val d = data.obj("instant")?.obj("details") ?: return@mapNotNull null
            val n1 = data.obj("next_1_hours")
            val n6 = data.obj("next_6_hours")
            Point(
                time = time,
                temp = d.double("air_temperature") ?: return@mapNotNull null,
                humidity = d.double("relative_humidity"),
                pressure = d.double("air_pressure_at_sea_level"),
                windMs = d.double("wind_speed"),
                windDir = d.double("wind_from_direction"),
                dewPoint = d.double("dew_point_temperature"),
                cloud = d.double("cloud_area_fraction"),
                uv = d.double("ultraviolet_index_clear_sky"),
                symbol1h = n1?.obj("summary")?.str("symbol_code"),
                precip1h = n1?.obj("details")?.double("precipitation_amount"),
                symbol6h = n6?.obj("summary")?.str("symbol_code"),
                precip6h = n6?.obj("details")?.double("precipitation_amount"),
                max6h = n6?.obj("details")?.double("air_temperature_max"),
                min6h = n6?.obj("details")?.double("air_temperature_min"),
            )
        }.ifEmpty { throw IOException("Empty timeseries") }
    }

    /**
     * Precipitation per point without double counting: 1-hour amounts while the series is hourly,
     * the 6-hour amount once points are 6 hours apart (scaled for any gap in between).
     */
    internal fun intervalPrecip(points: List<Point>): List<Double> = points.mapIndexed { i, p ->
        // The last point has no successor: assume it continues the spacing before it.
        val gap = points.getOrNull(i + 1)?.let { it.time - p.time }
            ?: points.getOrNull(i - 1)?.let { p.time - it.time } ?: 3600L
        when {
            gap <= 3600 -> p.precip1h ?: 0.0
            gap >= 6 * 3600 -> p.precip6h ?: p.precip1h ?: 0.0
            else -> p.precip6h?.let { it * gap / (6 * 3600.0) } ?: p.precip1h ?: 0.0
        }
    }

    /**
     * Highest and lowest temperature each point stands for. Hourly points are their own reading. Once the
     * series is 6-hourly, four readings a day miss the afternoon peak and the coldest hour before dawn,
     * so the range of the 6 hours after the point comes in.
     */
    internal fun extremes(points: List<Point>): List<Pair<Double, Double>> = points.mapIndexed { i, p ->
        val gap = points.getOrNull(i + 1)?.let { it.time - p.time }
            ?: points.getOrNull(i - 1)?.let { p.time - it.time } ?: 3600L
        if (gap < 6 * 3600) p.temp to p.temp
        else maxOf(p.temp, p.max6h ?: p.temp) to minOf(p.temp, p.min6h ?: p.temp)
    }

    /** Daily high, low and precipitation per local date. */
    fun dailyRun(points: List<Point>, zone: ZoneId, dates: List<Long>): ModelRun {
        val amounts = intervalPrecip(points)
        val range = extremes(points)
        val byDate = points.indices.groupBy { Instant.ofEpochSecond(points[it].time).atZone(zone).toLocalDate() }
        // The series starts at the current hour. Unless that is just after midnight, the first date has
        // lost its earlier hours, and a high and low from the rest of the day would not compare.
        val start = points.firstOrNull()?.let { Instant.ofEpochSecond(it.time).atZone(zone) }
        val partial = start?.takeIf { it.hour >= 2 }?.toLocalDate()
        val highs = ArrayList<Double?>()
        val lows = ArrayList<Double?>()
        val precip = ArrayList<Double?>()
        for (date in dates) {
            val local = Instant.ofEpochSecond(date).atZone(zone).toLocalDate()
            val idx = byDate[local]
            // Skip days that only have a partial set of points (first/last day of the series).
            if (idx == null || idx.size < 4 || local == partial) {
                highs += null; lows += null; precip += null; continue
            }
            highs += idx.maxOf { range[it].first }
            lows += idx.minOf { range[it].second }
            precip += idx.sumOf { amounts[it] }
        }
        return ModelRun(MODEL_ID, LABEL, highs, lows, precip)
    }

    /**
     * Builds a complete forecast from MET Norway alone (used only when Open-Meteo fails). With [lat] and
     * [lon] each day also gets its sunrise and sunset, which MET Norway does not send.
     */
    fun toForecast(
        locationId: String, points: List<Point>, zone: ZoneId, now: Long = System.currentTimeMillis() / 1000,
        lat: Double? = null, lon: Double? = null,
    ): Forecast {
        val upcoming = points.filter { it.time >= now - 3600 }.ifEmpty { points }
        val first = upcoming.first()
        val firstSymbol = first.symbol1h ?: first.symbol6h
        val current = Current(
            time = first.time, temp = first.temp, feelsLike = null,
            humidity = first.humidity?.toInt(), code = symbolToWmo(firstSymbol),
            isDay = isDay(firstSymbol, first.time, zone), precip = first.precip1h, cloudCover = first.cloud?.toInt(),
            pressure = first.pressure, windSpeed = first.windMs?.times(3.6), windDir = first.windDir?.toInt(),
            dewPoint = first.dewPoint, uv = first.uv,
        )
        // Every hourly step: MET Norway is hourly for about two and a half days, and each of those days
        // needs its own hours for its chart. Later steps are 6 hours apart and have no 1-hour symbol.
        val hourly = upcoming.filter { it.symbol1h != null }.map {
            Hour(
                time = it.time, temp = it.temp, code = symbolToWmo(it.symbol1h), isDay = isDay(it.symbol1h, it.time, zone),
                precip = it.precip1h, windSpeed = it.windMs?.times(3.6), windDir = it.windDir?.toInt(),
                uv = it.uv, humidity = it.humidity?.toInt(),
            )
        }
        val amounts = intervalPrecip(points)
        val precipAt = points.indices.associate { points[it].time to amounts[it] }
        val rangeAt = extremes(points).let { r -> points.indices.associate { points[it].time to r[it] } }
        val byDate = points.groupBy { Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate() }
        val daily = byDate.entries.sortedBy { it.key }.filter { it.value.size >= 2 }.map { (date, pts) ->
            val midday = pts.minBy { kotlin.math.abs(Instant.ofEpochSecond(it.time).atZone(zone).hour - 12) }
            val from = date.atStartOfDay(zone).toEpochSecond()
            val sun = if (lat != null && lon != null) {
                Astro.sunRiseSet(from, date.plusDays(1).atStartOfDay(zone).toEpochSecond(), lat, lon)
            } else null
            Day(
                date = from,
                code = symbolToWmo(midday.symbol6h ?: midday.symbol1h),
                max = pts.maxOf { rangeAt[it.time]?.first ?: it.temp }, min = pts.minOf { rangeAt[it.time]?.second ?: it.temp },
                precipSum = pts.sumOf { precipAt[it.time] ?: 0.0 },
                windMax = pts.mapNotNull { it.windMs }.maxOrNull()?.times(3.6),
                windDir = dominantDirection(pts),
                sunrise = sun?.first, sunset = sun?.second,
            ).let { d ->
                val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
                app.rainerr.weather.domain.Riding.withRidingHours(d, hourly.filter { it.time >= from && it.time < end })
            }
        }
        return Forecast(
            locationId = locationId, timezone = zone.id, fetchedAt = System.currentTimeMillis(),
            model = LABEL, usedFallback = true, current = current,
            hourly = hourly.ifEmpty { throw IOException("No hourly data") }, daily = daily,
        )
    }

    /**
     * Where the wind mostly comes from over [pts], in degrees: the directions averaged as vectors and
     * weighted by speed, so a strong westerly is not cancelled by a calm easterly. Null without any wind.
     */
    internal fun dominantDirection(pts: List<Point>): Int? {
        var x = 0.0
        var y = 0.0
        for (p in pts) {
            val dir = p.windDir ?: continue
            val v = p.windMs ?: continue
            x += v * kotlin.math.sin(Math.toRadians(dir))
            y += v * kotlin.math.cos(Math.toRadians(dir))
        }
        if (x == 0.0 && y == 0.0) return null
        return ((Math.toDegrees(kotlin.math.atan2(x, y)) + 360) % 360).roundToInt() % 360
    }

    /** Symbols like "cloudy" or "rain" carry no day/night suffix; fall back to local daytime hours. */
    private fun isDay(symbol: String?, time: Long, zone: ZoneId): Boolean = when {
        symbol == null -> Instant.ofEpochSecond(time).atZone(zone).hour in 7..18
        symbol.endsWith("_night") -> false
        symbol.endsWith("_day") || symbol.endsWith("_polartwilight") -> true
        else -> Instant.ofEpochSecond(time).atZone(zone).hour in 7..18
    }

    /** Maps MET Norway symbol codes onto WMO weather codes so the whole app speaks one vocabulary. */
    fun symbolToWmo(symbol: String?): Int {
        val s = symbol?.substringBefore('_') ?: return 3
        return when {
            "thunder" in s -> 95
            s == "clearsky" -> 0
            s == "fair" -> 1
            s == "partlycloudy" -> 2
            s == "cloudy" -> 3
            s == "fog" -> 45
            s == "heavyrainshowers" -> 82
            s == "rainshowers" -> 81
            s == "lightrainshowers" -> 80
            s == "heavyrain" -> 65
            s == "rain" -> 63
            s == "lightrain" -> 61
            s.startsWith("light") && "sleet" in s -> 66
            "sleet" in s -> 67
            s == "heavysnowshowers" -> 86
            "snowshowers" in s -> 85
            s == "heavysnow" -> 75
            s == "snow" -> 73
            s == "lightsnow" -> 71
            else -> 3
        }
    }
}
