package app.rainerr.weather.domain

import app.rainerr.weather.data.Current
import app.rainerr.weather.data.Day
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.Hour
import java.time.Instant
import java.time.ZoneId

/**
 * Views of a cached forecast relative to "now", so a forecast fetched hours ago still shows the
 * right current hour, the right "today" and an hourly list that starts at the current hour.
 */
object Live {
    fun zone(f: Forecast): ZoneId = runCatching { ZoneId.of(f.timezone) }.getOrDefault(ZoneId.systemDefault())

    fun nowSec(): Long = System.currentTimeMillis() / 1000

    fun upcomingHours(f: Forecast, now: Long = nowSec()): List<Hour> = f.hourly.filter { it.time + 3600 > now }

    /** Current conditions, or the matching hourly slot when the fetched "current" is over 45 minutes old. */
    fun current(f: Forecast, now: Long = nowSec()): Current {
        if (now - f.current.time < 45 * 60) return f.current
        val h = f.hourly.lastOrNull { it.time <= now } ?: return f.current
        if (now - h.time > 3600) return f.current
        return f.current.copy(
            time = h.time, temp = h.temp, feelsLike = h.feelsLike, code = h.code, isDay = h.isDay,
            precip = h.precip, windSpeed = h.windSpeed ?: f.current.windSpeed, windDir = h.windDir ?: f.current.windDir,
            uv = h.uv, humidity = h.humidity ?: f.current.humidity,
            // The hour's own sunshine, not that of the older reading.
            radiation = h.radiation,
        )
    }

    /**
     * The next moment at which a view of [f] drawn at [now] goes out of date, even without new data: the
     * next full hour in the forecast's time zone (a new current hour, the next hours, "today" at midnight),
     * the moment [current] stops trusting the fetched reading, and, while a rain countdown is shown, its
     * next 5-minute step. A widget is drawn once and then kept as it is, so it has to be drawn again then.
     */
    fun nextChange(f: Forecast, now: Long = nowSec()): Long {
        val nextHour = Instant.ofEpochSecond(now).atZone(zone(f)).truncatedTo(java.time.temporal.ChronoUnit.HOURS)
            .plusHours(1).toEpochSecond()
        val readingExpires = (f.current.time + 45 * 60).takeIf { it > now }
        val countdown = if (nowcastSummary(f, now) != null) now + 5 * 60 else null
        return listOfNotNull(nextHour, readingExpires, countdown).min()
    }

    fun todayEpochDay(f: Forecast, now: Long = nowSec()): Long =
        Instant.ofEpochSecond(now).atZone(zone(f)).toLocalDate().toEpochDay()

    fun days(f: Forecast, now: Long = nowSec()): List<Day> {
        val zone = zone(f)
        val today = todayEpochDay(f, now)
        return f.daily.filter { Instant.ofEpochSecond(it.date).atZone(zone).toLocalDate().toEpochDay() >= today }
    }

    fun today(f: Forecast, now: Long = nowSec()): Day? = days(f, now).firstOrNull()

    /** Length of one nowcast step. A point at time t holds the precipitation of [t - STEP, t). */
    const val NOWCAST_STEP = 15 * 60L

    /** Nowcast intervals that have not ended yet; the first one contains "now". */
    fun upcomingNowcast(f: Forecast, now: Long = nowSec()) = f.nowcast.filter { it.time > now }

    /** Precipitation expected over the upcoming nowcast intervals (about 3 hours), in mm. */
    fun nowcastTotal(f: Forecast, now: Long = nowSec()): Double = upcomingNowcast(f, now).take(12).sumOf { it.precip }

    /** Short precipitation outlook for the next 3 hours from the 15-minute data, or null when dry. */
    fun nowcastSummary(f: Forecast, now: Long = nowSec()): String? {
        val pts = upcomingNowcast(f, now)
        if (pts.size < 2) return null
        val wet = 0.1
        val kind = precipKind(f, now)
        return if (pts.first().precip >= wet) {
            val stopIdx = pts.indices.firstOrNull { i -> i > 0 && pts[i].precip < wet && i + 1 < pts.size && pts[i + 1].precip < wet }
            if (stopIdx == null) "$kind for at least ${span(pts.last().time - now)}"
            else "$kind stopping in about ${minutesUntil(pts[stopIdx].time - NOWCAST_STEP, now)} min"
        } else {
            val startIdx = pts.indexOfFirst { it.precip >= wet }
            // "Light rain" above a pill that says "Rain starting" reads as a contradiction: it is a pause.
            val cur = current(f, now)
            // The sky above the pill already says it rains when the code is wet, even with a dry quarter hour.
            val wetNow = Condition.sky(cur.code) in setOf(Sky.DRIZZLE, Sky.RAIN, Sky.SLEET, Sky.SNOW, Sky.THUNDER)
            val verb = if (wetNow) "picking up again" else "starting"
            if (startIdx < 0) null else "$kind $verb in about ${minutesUntil(pts[startIdx].time - NOWCAST_STEP, now)} min"
        }
    }

    private fun minutesUntil(t: Long, now: Long): Long = (((t - now) / 60).coerceAtLeast(5) + 4) / 5 * 5

    private fun span(seconds: Long): String {
        val min = seconds / 60
        if (min < 90) return "the next ${(min / 5 * 5).coerceAtLeast(5)} min"
        val hours = (min + 15) / 60
        return "the next $hours hour" + if (hours == 1L) "" else "s"
    }

    fun precipKind(f: Forecast, now: Long = nowSec()): String {
        val code = f.hourly.firstOrNull { it.time + 3600 > now && it.precip?.let { p -> p > 0 } == true }?.code
            ?: f.current.code
        return when (Condition.sky(code)) {
            Sky.SNOW -> "Snow"
            Sky.SLEET -> "Sleet"
            Sky.DRIZZLE -> "Drizzle"
            else -> "Rain"
        }
    }

    // ---- Yesterday, normals, dry spells, model spread ---------------------------------------------

    /** The temperature 24 hours ago, between the two nearest hours, or null without yesterday's data. */
    fun yesterdayTemp(f: Forecast, now: Long = nowSec()): Double? {
        val t = now - 86_400
        val before = f.hourly.lastOrNull { it.time <= t } ?: return null
        val after = f.hourly.firstOrNull { it.time > t } ?: return null
        if (after.time - before.time > 2 * 3600) return null
        val k = (t - before.time).toDouble() / (after.time - before.time)
        return before.temp + (after.temp - before.temp) * k
    }

    /**
     * The next dry stretch of the coming 24 hours. [start] equals the first hour when it is dry now.
     * [end] is when the rain returns; when it stays dry to the end of the 24 hours, [end] is that end
     * and [open] is true, since it may stay dry for longer.
     */
    data class DryWindow(val start: Long, val end: Long, val dryNow: Boolean, val open: Boolean = false)

    sealed interface DryOutlook {
        /** No rain in the next 24 hours: nothing to look for. */
        data object AllDry : DryOutlook
        /** Rain all the way, without a break of [MIN_DRY_HOURS]. */
        data object NoBreak : DryOutlook
        data class Window(val w: DryWindow) : DryOutlook
    }

    const val MIN_DRY_HOURS = 2

    /** Wet enough to stay in: a measurable amount, or a good chance of it. */
    fun wetHour(h: Hour): Boolean = (h.precip ?: 0.0) >= 0.1 || (h.precipProb ?: 0) >= 60

    fun dryOutlook(hours: List<Hour>): DryOutlook {
        val next = hours.take(24)
        if (next.isEmpty() || next.none(::wetHour)) return DryOutlook.AllDry
        var i = 0
        while (i < next.size) {
            if (wetHour(next[i])) { i++; continue }
            var j = i
            while (j < next.size && !wetHour(next[j])) j++
            // A dry stretch that runs to the end of the list may continue beyond it, so it counts.
            if (j - i >= MIN_DRY_HOURS || (j == next.size && i > 0)) {
                val wetAgain = next.getOrNull(j)?.time
                return DryOutlook.Window(DryWindow(next[i].time, wetAgain ?: (next.last().time + 3600), dryNow = i == 0, open = wetAgain == null))
            }
            i = j
        }
        return DryOutlook.NoBreak
    }

    /**
     * How far the independent models are apart for each day: the lowest low and the highest high any of
     * them gives, keyed by the day's date. Days with fewer than two models are left out.
     */
    fun modelSpread(f: Forecast, days: List<Day>): Map<Long, ClosedFloatingPointRange<Double>> {
        val c = f.consensus ?: return emptyMap()
        val zone = zone(f)
        val byDay = c.dates.withIndex().associate { (i, t) -> Instant.ofEpochSecond(t).atZone(zone).toLocalDate().toEpochDay() to i }
        return days.mapNotNull { d ->
            val i = byDay[Instant.ofEpochSecond(d.date).atZone(zone).toLocalDate().toEpochDay()] ?: return@mapNotNull null
            val highs = c.models.mapNotNull { it.highs.getOrNull(i) }
            val lows = c.models.mapNotNull { it.lows.getOrNull(i) }
            if (highs.size < 2 || lows.size < 2) return@mapNotNull null
            // The day's own forecast always lies inside the range.
            d.date to minOf(lows.min(), d.min)..maxOf(highs.max(), d.max)
        }.toMap()
    }

    /**
     * What a live countdown shows: rain [starting] within the hour or, while it rains, the moment it
     * stops within the 3-hour nowcast. [slots] are the 15-minute amounts from now on.
     */
    data class Countdown(
        val starting: Boolean, val target: Long, val kind: String, val total: Double, val slots: List<Double>,
        /** When the first slot began, up to 15 minutes before now; [slots] are measured from here. 0 if unknown. */
        val from: Long = 0,
    )

    fun countdown(f: Forecast, now: Long = nowSec()): Countdown? {
        val pts = upcomingNowcast(f, now).take(12)
        if (pts.size < 2) return null
        val wet = 0.1
        val slots = pts.map { it.precip }
        val kind = precipKind(f, now)
        return if (pts.first().precip < wet) {
            val start = pts.firstOrNull { it.precip >= wet } ?: return null
            val at = start.time - NOWCAST_STEP
            if (at - now > 60 * 60) return null
            Countdown(true, at, kind, pts.sumOf { it.precip }, slots, pts[0].time - NOWCAST_STEP)
        } else {
            // The same rule as the summary: dry for two steps in a row, so a short gap is not "stopping".
            val stopIdx = pts.indices.firstOrNull { i -> i > 0 && pts[i].precip < wet && i + 1 < pts.size && pts[i + 1].precip < wet }
                ?: return null
            Countdown(false, pts[stopIdx].time - NOWCAST_STEP, kind, pts.take(stopIdx).sumOf { it.precip }, slots, pts[0].time - NOWCAST_STEP)
        }
    }
}
