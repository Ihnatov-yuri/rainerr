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

    fun day(d: Day, limits: RidingLimits): Verdict {
        val poor = ArrayList<String>()
        val fair = ArrayList<String>()
        val amount = d.precipSum ?: 0.0
        when (Condition.sky(d.code)) {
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
    fun goodHour(h: Hour, limits: RidingLimits): Boolean =
        (h.isDay || !limits.darkCounts) && (h.precip ?: 0.0) <= limits.rainMm &&
            h.temp >= limits.coolestC && h.temp <= limits.warmestC &&
            (h.windSpeed ?: 0.0) < limits.windyKmh &&
            Condition.sky(h.code) !in setOf(Sky.FOG, Sky.SNOW, Sky.SLEET, Sky.THUNDER)

    /** Longest run of good hours as (start, end) epoch seconds, or null when no hour qualifies. */
    fun bestWindow(hours: List<Hour>, limits: RidingLimits): Pair<Long, Long>? {
        var best: Pair<Long, Long>? = null
        var start: Long? = null
        var prev = 0L
        for (h in hours + listOf(null)) {
            val ok = h != null && goodHour(h, limits) && (start == null || h.time - prev <= 3600)
            if (ok) {
                if (start == null) start = h!!.time
                prev = h!!.time
            } else {
                start?.let { s ->
                    val run = s to prev + 3600
                    if (best == null || run.second - run.first > best!!.second - best!!.first) best = run
                }
                start = if (h != null && goodHour(h, limits)) h.time.also { prev = it } else null
            }
        }
        return best
    }

    /** What good means with these limits, in the rider's units: "12° to 26°C, at most 0.2 mm of rain, no fog and wind under 30 km/h". */
    fun goodMeans(limits: RidingLimits, fmt: Format): String {
        val rain = if (limits.rainMm <= 0.0) "no rain" else "at most ${fmt.precip(limits.rainMm)} of rain"
        return "${fmt.temp(limits.coolestC)} to ${fmt.tempWithUnit(limits.warmestC)}, $rain, no fog and wind under ${fmt.wind(limits.windyKmh)}"
    }
}
