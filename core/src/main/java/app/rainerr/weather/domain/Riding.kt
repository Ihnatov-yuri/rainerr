package app.rainerr.weather.domain

import app.rainerr.weather.data.Day
import app.rainerr.weather.data.Hour
import app.rainerr.weather.data.RidingLimits

/**
 * Motorcycle riding outlook. Good means within the rider's [RidingLimits]: by default 12 to 26 °C, at
 * most 0.2 mm of precipitation, no fog and no strong wind. Fog, snow, sleet, thunderstorms, real rain,
 * ice risk and storm make a day poor; everything in between is fair. All inputs are metric.
 */
object Riding {
    enum class Level(val label: String) { GOOD("Good"), FAIR("Fair"), POOR("Poor") }

    data class Verdict(val level: Level, val reasons: List<String>)

    /** Below this high a day risks ice, whatever the rider accepts. */
    const val COLD_C = 5.0

    /** Riding starts this long before sunrise... */
    const val BEFORE_SUNRISE_S = 3600L

    /** ...and goes on this long after sunset, for the ride home. */
    const val AFTER_SUNSET_S = 2 * 3600L

    /**
     * [d] with the rain and weather of its riding hours, for [day]: from an hour before sunrise to two
     * hours after sunset, taken from the day's own [hours], all of them. A day without a full set (beyond
     * the hourly data) is returned as it is and judged whole, and so is one with too little daylight to
     * judge (the polar night). Without the sunrise and sunset, the daylight hours of the data stand in.
     */
    fun withRidingHours(d: Day, hours: List<Hour>): Day {
        if (hours.size < 20) return d
        val light = hours.filter { it.isDay }
        if (light.size < 6) return d
        val rise = d.sunrise?.takeIf { r -> d.sunset?.let { it > r } == true } ?: light.first().time
        val set = d.sunset?.takeIf { d.sunrise != null && it > d.sunrise } ?: (light.last().time + 3600)
        val from = rise - BEFORE_SUNRISE_S
        val to = set + AFTER_SUNSET_S
        // Each hour that overlaps the riding time counts whole: its amount is not split within the hour.
        val riding = hours.filter { it.time < to && it.time + 3600 > from }
        val rain = riding.sumOf { it.precip ?: 0.0 }
        // The weather of those hours alone, as if all were daylight: thunder at 21:00 after a 19:00 sunset counts.
        val code = Condition.dayCode(d.code, rain, riding.map { it.copy(isDay = true) }, nightCounts = false)
        return d.copy(rideRain = rain, rideCode = code)
    }

    fun day(d: Day, limits: RidingLimits): Verdict {
        val poor = ArrayList<String>()
        val fair = ArrayList<String>()
        // A rider who rides only in daylight is not bothered by rain or thunder deep in the night.
        val daylight = limits.darkCounts
        val amount = (if (daylight) d.rideRain else null) ?: d.precipSum ?: 0.0
        val code = (if (daylight) d.rideCode else null) ?: d.code
        when (Condition.sky(code)) {
            Sky.SNOW -> poor += "snow"
            Sky.SLEET -> poor += "sleet"
            Sky.THUNDER -> poor += "thunderstorms"
            Sky.FOG -> poor += "fog"
            else -> Unit
        }
        val named = poor.any { it != "fog" } // Snow, sleet or thunderstorms already say what falls.
        when {
            amount <= limits.rainMm || named -> Unit
            amount >= limits.rainPoorMm -> poor += "rain"
            else -> fair += "light rain"
        }
        when {
            d.max < COLD_C -> poor += "cold, risk of ice"
            d.max < limits.coolestC -> fair += "cool"
            d.max > limits.warmestC -> fair += "hot"
        }
        d.windMax?.let {
            when {
                it >= limits.stormyKmh -> poor += "strong wind"
                it >= limits.windyKmh -> fair += "windy"
            }
        }
        return when {
            poor.isNotEmpty() -> Verdict(Level.POOR, poor + fair)
            fair.isNotEmpty() -> Verdict(Level.FAIR, fair)
            else -> Verdict(Level.GOOD, emptyList())
        }
    }

    /**
     * A single hour that is good to ride in: within the rider's temperatures, practically dry, calm, no
     * fog, and in daylight unless the rider does not mind the dark.
     */
    fun goodHour(h: Hour, limits: RidingLimits, light: Boolean = h.isDay): Boolean =
        (light || !limits.darkCounts) && (h.precip ?: 0.0) <= limits.rainMm &&
            h.temp >= limits.coolestC && h.temp <= limits.warmestC &&
            (h.windSpeed ?: 0.0) < limits.windyKmh &&
            Condition.sky(h.code) !in setOf(Sky.FOG, Sky.SNOW, Sky.SLEET, Sky.THUNDER)

    /** Longest run of good hours as (start, end) epoch seconds, or null when no hour qualifies. */
    fun bestWindow(hours: List<Hour>, limits: RidingLimits): Pair<Long, Long>? {
        val light = lightHours(hours, limits)
        fun good(h: Hour) = goodHour(h, limits, h.time in light)
        var best: Pair<Long, Long>? = null
        var start: Long? = null
        var prev = 0L
        for (h in hours + listOf(null)) {
            val ok = h != null && good(h) && (start == null || h.time - prev <= 3600)
            if (ok) {
                if (start == null) start = h!!.time
                prev = h!!.time
            } else {
                start?.let { s ->
                    val run = s to prev + 3600
                    if (best == null || run.second - run.first > best!!.second - best!!.first) best = run
                }
                start = if (h != null && good(h)) h.time.also { prev = it } else null
            }
        }
        return best
    }

    /**
     * The start times of the hours light enough to ride in: the daylight hours, and with [RidingLimits.twilight]
     * also the hour before the first and the two after the last daylight hour of each stretch, which is an
     * hour before sunrise to about two hours after sunset.
     */
    internal fun lightHours(hours: List<Hour>, limits: RidingLimits): Set<Long> {
        val day = hours.filter { it.isDay }.map { it.time }
        if (!limits.twilight) return day.toSet()
        return hours.map { it.time }.filter { t -> day.any { d -> t >= d - BEFORE_SUNRISE_S && t <= d + AFTER_SUNSET_S } }.toSet()
    }

    /** What good means with these limits, in the rider's units: "12° to 26°C, at most 0.2 mm of rain, no fog and wind under 30 km/h". */
    fun goodMeans(limits: RidingLimits, fmt: Format): String {
        val rain = if (limits.rainMm <= 0.0) "no rain" else "at most ${fmt.precip(limits.rainMm)} of rain"
        return "${fmt.temp(limits.coolestC)} to ${fmt.tempWithUnit(limits.warmestC)}, $rain, no fog and wind under ${fmt.wind(limits.windyKmh)}"
    }
}
