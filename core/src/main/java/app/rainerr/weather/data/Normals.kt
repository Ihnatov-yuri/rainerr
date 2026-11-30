package app.rainerr.weather.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The usual high and low for every date of the year at a place, and how often it is wet then: the ERA5
 * reanalysis for the last ten full years, 2015 to 2024. Open-Meteo counts every two weeks of data as one
 * call, so ten years cost about 260 calls where the 30-year WMO normal would cost almost 800; with the
 * two-week smoothing below, ten years give each date 150 days to average over, and they describe today's
 * climate better. A place is fetched once and kept: about 100 kB on the first visit, then a 12 kB file and
 * no further requests.
 */
@Serializable
data class Normals(
    /** 366 values, index 0 is 1 January, index 59 is 29 February. */
    val max: List<Double>,
    val min: List<Double>,
    /** Share of days with at least [WET_MM] of precipitation, 0 to 1, one value per date like [max]. */
    val wetChance: List<Double>? = null,
    /** Average precipitation on such a wet day, mm. */
    val wetAmount: List<Double>? = null,
    /** Files written before [VERSION] have no precipitation and are fetched again once. */
    val version: Int = 1,
) {
    fun forDate(date: LocalDate): Pair<Double, Double>? {
        val i = index(date)
        return max.getOrNull(i)?.let { hi -> min.getOrNull(i)?.let { lo -> hi to lo } }
    }

    /** The usual chance of a wet day and the usual amount on one, or null when there is no such data. */
    fun wetForDate(date: LocalDate): Pair<Double, Double>? {
        val i = index(date)
        return wetChance?.getOrNull(i)?.let { p -> wetAmount?.getOrNull(i)?.let { mm -> p to mm } }
    }

    companion object {
        /** Version of the file this code writes: 2 added precipitation. */
        const val VERSION = 2

        /** A day with at least this much precipitation counts as wet, as in most climate statistics. */
        const val WET_MM = 1.0

        /** Position of a date in a leap year, so 29 February has its own slot. */
        fun index(date: LocalDate): Int = LocalDate.of(2024, date.month, date.dayOfMonth).dayOfYear - 1

        /**
         * Averages each calendar date over the years, then over a window of two weeks around it, so one
         * odd year or a single date does not stand out. Without enough [precip] the wet days stay null.
         */
        fun fromDaily(
            dates: List<LocalDate>, highs: List<Double?>, lows: List<Double?>, precip: List<Double?> = emptyList(),
        ): Normals? {
            val sumHi = DoubleArray(366)
            val sumLo = DoubleArray(366)
            val count = DoubleArray(366)
            // Precipitation is counted on its own, so a gap there does not drop a day's temperatures.
            val days = DoubleArray(366)
            val wet = DoubleArray(366)
            val wetSum = DoubleArray(366)
            for (i in dates.indices) {
                val k = index(dates[i])
                precip.getOrNull(i)?.let { mm ->
                    days[k]++
                    if (mm >= WET_MM) { wet[k]++; wetSum[k] += mm }
                }
                val hi = highs.getOrNull(i) ?: continue
                val lo = lows.getOrNull(i) ?: continue
                sumHi[k] += hi; sumLo[k] += lo; count[k]++
            }
            if (count.count { it > 0 } < 300) return null
            // Each date sums over its own and the 7 days either side.
            fun window(a: DoubleArray, k: Int): Double = (-7..7).sumOf { d -> a[((k + d) % 366 + 366) % 366] }
            fun ratio(sum: DoubleArray, n: DoubleArray, scale: Int): List<Double> = (0 until 366).map { k ->
                val total = window(n, k)
                if (total == 0.0) 0.0 else (window(sum, k) / total * scale).roundToInt() / scale.toDouble()
            }
            val hasPrecip = days.count { it > 0 } >= 300
            return Normals(
                max = ratio(sumHi, count, 10),
                min = ratio(sumLo, count, 10),
                wetChance = if (hasPrecip) ratio(wet, days, 100) else null,
                wetAmount = if (hasPrecip) ratio(wetSum, wet, 10) else null,
                version = VERSION,
            )
        }
    }
}

class NormalsStore(context: Context) {
    private val dir = File(context.filesDir, "normals").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    /** Normals hardly change over 10 km, so nearby places share one file. */
    private fun file(lat: Double, lon: Double) =
        File(dir, String.format(Locale.US, "%.1f_%.1f.json", lat, lon))

    /**
     * The kept normals of a place, also when an older version wrote them: [isCurrent] says whether they
     * should be fetched again. A file that does not read counts as missing.
     */
    suspend fun cached(lat: Double, lon: Double): Normals? = withContext(Dispatchers.IO) {
        val f = file(lat, lon)
        if (!f.exists()) null else runCatching { json.decodeFromString<Normals>(f.readText()) }.getOrNull()
    }

    suspend fun fetch(lat: Double, lon: Double): Normals {
        val url = "https://archive-api.open-meteo.com/v1/archive?" +
            String.format(Locale.US, "latitude=%.2f&longitude=%.2f", lat, lon) +
            "&start_date=2015-01-01&end_date=2024-12-31" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=GMT"
        val normals = parse(Http.getJson(url)) ?: throw IOException("No climate data")
        withContext(Dispatchers.IO) {
            val f = file(lat, lon)
            val tmp = File(f.path + ".tmp")
            tmp.writeText(json.encodeToString(normals))
            tmp.renameTo(f)
        }
        return normals
    }

    /**
     * Kept normals when they are current, otherwise fetched ones when [mayFetch]. An older file still
     * serves its temperatures until a fetch succeeds, and a fetch that brings no precipitation is kept
     * as current, so a place is never fetched again and again.
     */
    suspend fun get(lat: Double, lon: Double, mayFetch: Boolean): Normals? {
        val kept = cached(lat, lon)
        if (kept != null && isCurrent(kept) || !mayFetch) return kept
        return runCatching { fetch(lat, lon) }.getOrNull() ?: kept
    }

    companion object {
        internal fun parse(root: JsonObject): Normals? {
            val d = root.obj("daily") ?: return null
            // Dates come as ISO strings ("1991-01-01") with the default time format.
            val dates = d.arr("time")?.map { LocalDate.parse((it as kotlinx.serialization.json.JsonPrimitive).content) } ?: return null
            return Normals.fromDaily(
                dates, d.arr("temperature_2m_max").doubles(), d.arr("temperature_2m_min").doubles(),
                d.arr("precipitation_sum").doubles(),
            )
        }

        /** Whether kept normals were written by this version, so they need no fetching again. */
        fun isCurrent(n: Normals): Boolean = n.version >= Normals.VERSION

        /** Fills in the usual high, low and wet days of each day, in the location's own calendar. */
        fun apply(days: List<Day>, normals: Normals?, zone: ZoneId): List<Day> {
            if (normals == null) return days
            return days.map { d ->
                val date = Instant.ofEpochSecond(d.date).atZone(zone).toLocalDate()
                val n = normals.forDate(date) ?: return@map d
                val wet = normals.wetForDate(date)
                d.copy(normalMax = n.first, normalMin = n.second, normalWetChance = wet?.first, normalWetAmount = wet?.second)
            }
        }
    }
}
