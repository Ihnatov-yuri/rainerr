package app.rainerr.weather.domain

import app.rainerr.weather.data.LatLon
import app.rainerr.weather.data.RideHour
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.data.Route
import app.rainerr.weather.data.Routing
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Weather for a ride from A to B. The route is cut into points about every 15 to 40 km; for a given
 * departure each point is checked at the moment the rider passes it, not at the moment of leaving.
 * Trying every half hour of the next two days then shows when to go.
 *
 * Thresholds follow [Riding], so "good" means the same here as on the forecast pages.
 */
object RidePlanner {
    /** A point where the weather is checked: [km] from the start, reached [offsetS] after leaving. */
    @Serializable
    data class Waypoint(val pos: LatLon, val km: Double, val offsetS: Long)

    /** The weather at one point at the moment it is passed. */
    data class Check(
        val wp: Waypoint, val time: Long, val temp: Double, val precip: Double, val precipProb: Int?,
        val code: Int, val wind: Double, val gusts: Double?, val isDay: Boolean,
        val level: Riding.Level, val reasons: List<String>, val penalty: Double,
    ) {
        /** Where this point sits on the five-step colour scale. */
        // Without the chance of rain: it ranks departures, and must not turn "a little cool" into Fair.
        val step: Step get() = step(level, penalty - (precipProb ?: 0) * PROB_WEIGHT)
    }

    /** A stretch of the route with the same problem, for "Rain from km 40 to 75 around 14:20". */
    data class Issue(val reason: String, val level: Riding.Level, val fromKm: Double, val toKm: Double, val time: Long)

    data class Outlook(val departure: Long, val arrival: Long, val level: Riding.Level, val score: Double, val checks: List<Check>) {
        /** The worst point's step, as [level] is the worst point's level. */
        val step: Step get() = checks.maxOf { it.step }

        val minTemp: Double get() = checks.minOf { it.temp }
        val maxTemp: Double get() = checks.maxOf { it.temp }

        /** Rain ridden through: each point stands for its share of the riding time. */
        val rainMm: Double get() {
            val share = (arrival - departure) / 3600.0 / checks.size
            return checks.sumOf { it.precip * share }
        }

        val issues: List<Issue> get() {
            val out = ArrayList<Issue>()
            val reasons = checks.flatMap { it.reasons }.distinct()
            for (r in reasons) {
                var start: Check? = null
                var last: Check? = null
                var worst = Riding.Level.GOOD
                for (c in checks + listOf(null)) {
                    if (c != null && r in c.reasons) {
                        if (start == null) start = c
                        last = c
                        if (c.level > worst) worst = c.level
                    } else if (start != null && last != null) {
                        out += Issue(r, worst, start.wp.km, last.wp.km, start.time)
                        start = null; worst = Riding.Level.GOOD
                    }
                }
            }
            return out.sortedWith(compareBy({ it.fromKm }, { -it.level.ordinal }))
        }
    }

    /**
     * The colour scale of the ride views, from green to red. Good and Poor are the levels as they are; Fair
     * is split by the penalty, so a point that is only a little cool reads as nearly good, darkness or a
     * strong gust as fair, and light rain or darkness with cold as rough. Only [Step.GOOD] is green.
     */
    enum class Step(val label: String) {
        GOOD("Good"), NEARLY("Nearly good"), FAIR("Fair"), ROUGH("Rough"), POOR("Poor"),
    }

    /**
     * A Fair point with a penalty below this is nearly good: up to 4 °C below the rider's coolest in
     * daylight, or up to 4 °C above the warmest (9 to 12 °C or 26 to 30 °C with the default limits).
     */
    const val NEARLY_BELOW = 1.5
    /** From this penalty on a Fair point is rough: light rain on the road, or the dark at 4 °C or more below the coolest. */
    const val ROUGH_FROM = 4.0

    /** What each percent of rain chance adds to the penalty, to rank otherwise equal departures. */
    private const val PROB_WEIGHT = 0.01

    private val DEFAULT = RidingLimits()

    fun step(level: Riding.Level, penalty: Double): Step = when (level) {
        Riding.Level.GOOD -> Step.GOOD
        Riding.Level.POOR -> Step.POOR
        Riding.Level.FAIR -> when {
            penalty < NEARLY_BELOW -> Step.NEARLY
            penalty < ROUGH_FROM -> Step.FAIR
            else -> Step.ROUGH
        }
    }

    /** A stretch of departure times that are all about as good as it gets. */
    data class Window(val from: Long, val to: Long, val best: Outlook)

    // ---- Route -----------------------------------------------------------------------------------

    fun sample(route: Route, maxPoints: Int = 16, minStepKm: Double = 15.0): List<Waypoint> {
        val pts = route.points
        if (pts.size < 2) return pts.map { Waypoint(it, 0.0, 0) }
        val cum = DoubleArray(pts.size)
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + Routing.distanceM(pts[i - 1], pts[i])
        val total = cum.last()
        if (total <= 0) return listOf(Waypoint(pts.first(), 0.0, 0), Waypoint(pts.last(), 0.0, route.durationS.toLong()))
        val totalKm = total / 1000
        val step = maxOf(minStepKm, totalKm / (maxPoints - 1))
        // The division can come out a hair over a whole number, which ceil would turn into one point too many.
        val n = ceil(totalKm / step).toInt().coerceIn(1, maxPoints - 1)
        // Even spacing between the two ends, so the last stretch is not a short leftover.
        val targets = (0..n).map { it * total / n }
        var seg = 1
        return targets.map { d ->
            while (seg < pts.size - 1 && cum[seg] < d) seg++
            val a = pts[seg - 1]
            val b = pts[seg]
            val len = cum[seg] - cum[seg - 1]
            val k = if (len <= 0) 0.0 else ((d - cum[seg - 1]) / len).coerceIn(0.0, 1.0)
            val pos = LatLon(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k)
            Waypoint(pos, d / 1000, (route.durationS * d / total).toLong())
        }
    }

    // ---- One departure ---------------------------------------------------------------------------

    /** The weather at [t] from a point's hours, or null outside the forecast. */
    fun check(wp: Waypoint, hours: List<RideHour>, t: Long, limits: RidingLimits): Check? {
        val after = hours.indexOfFirst { it.time > t }
        if (after <= 0) return null
        val prev = hours[after - 1]
        // The amount, chance and weather of an hour belong to the hour that ends at its time stamp.
        val slot = hours[after]
        val k = (t - prev.time).toDouble() / (slot.time - prev.time).coerceAtLeast(1)
        val temp = prev.temp + (slot.temp - prev.temp) * k
        val near = if (k < 0.5) prev else slot
        val (level, reasons, penalty) = judge(temp, slot.precip, slot.precipProb, slot.code, near.wind, slot.gusts, near.isDay, near.visibility, limits)
        return Check(wp, t, temp, slot.precip, slot.precipProb, slot.code, near.wind, slot.gusts, near.isDay, level, reasons, penalty)
    }

    /**
     * Level, reasons and a penalty that ranks departures: higher is worse. The penalties count from the
     * rider's [limits], so the steps between "nearly good" and "rough" move with them.
     */
    fun judge(
        temp: Double, precip: Double, prob: Int?, code: Int, wind: Double, gusts: Double?, isDay: Boolean, visibility: Double?,
        limits: RidingLimits,
    ): Triple<Riding.Level, List<String>, Double> {
        val poor = ArrayList<String>()
        val fair = ArrayList<String>()
        var p = 0.0
        when (Condition.sky(code)) {
            Sky.SNOW -> { poor += "snow"; p += 12 }
            Sky.SLEET -> { poor += "sleet"; p += 12 }
            Sky.THUNDER -> { poor += "thunderstorms"; p += 12 }
            Sky.FOG -> { poor += "fog"; p += 8 }
            else -> Unit
        }
        val named = poor.any { it != "fog" }
        when {
            named -> Unit
            precip >= limits.rainPoorMm -> { poor += "rain"; p += 8 + precip * 3 }
            // Counted from the rider's limit: just over it weighs as much as just over the default 0.2 mm.
            precip > limits.rainMm -> { fair += "light rain"; p += 3 + precip * 3 - (limits.rainMm - DEFAULT.rainMm) * 3 }
            (prob ?: 0) >= 60 && precip > 0 -> { fair += "showers about"; p += 1.5 }
        }
        p += (prob ?: 0) * PROB_WEIGHT
        when {
            temp < 3 -> { poor += "risk of ice"; p += 10 }
            temp < limits.coolestC -> { fair += "cool"; p += 0.5 + (limits.coolestC - temp) * 0.25 }
            temp > limits.warmestC + 4 -> { fair += "hot"; p += 1 + (temp - limits.warmestC) * 0.2 }
            temp > limits.warmestC -> { fair += "warm"; p += 0.5 }
        }
        val g = gusts ?: wind
        when {
            wind >= limits.stormyKmh || g >= limits.gustPoorKmh -> { poor += "strong wind"; p += 10 }
            wind >= limits.windyKmh || g >= limits.gustyKmh -> { fair += "gusty"; p += 2 }
        }
        if (!isDay && limits.darkCounts) { fair += "dark"; p += 2.5 }
        if (visibility != null && "fog" !in poor) {
            when {
                visibility < 1_000 -> { poor += "fog"; p += 8 }
                visibility < 4_000 -> { fair += "poor visibility"; p += 2 }
            }
        }
        val level = when {
            poor.isNotEmpty() -> Riding.Level.POOR
            fair.isNotEmpty() -> Riding.Level.FAIR
            else -> Riding.Level.GOOD
        }
        return Triple(level, poor + fair, p)
    }

    fun evaluate(waypoints: List<Waypoint>, series: List<List<RideHour>>, departure: Long, limits: RidingLimits): Outlook? {
        if (waypoints.isEmpty() || series.size != waypoints.size) return null
        val checks = waypoints.mapIndexed { i, wp -> check(wp, series[i], departure + wp.offsetS, limits) ?: return null }
        return Outlook(
            departure, departure + waypoints.last().offsetS,
            checks.maxOf { it.level }, checks.sumOf { it.penalty } / checks.size, checks,
        )
    }

    // ---- When to go --------------------------------------------------------------------------------

    const val STEP_S = 30 * 60L

    /** Every full and half hour from the next one on, as far as the forecast covers the whole ride. */
    fun scan(waypoints: List<Waypoint>, series: List<List<RideHour>>, now: Long, limits: RidingLimits, hours: Int = 48): List<Outlook> {
        val first = (now + STEP_S - 1) / STEP_S * STEP_S
        return (0 until hours * 3600 / STEP_S.toInt()).mapNotNull { evaluate(waypoints, series, first + it * STEP_S, limits) }
    }

    /**
     * Up to [max] stretches of departure times at the best level on offer, the best first. Within the
     * level, a stretch counts by its best departure, so a dry morning beats a dry but dark evening.
     */
    fun bestWindows(outlooks: List<Outlook>, max: Int = 3): List<Window> {
        if (outlooks.isEmpty()) return emptyList()
        val level = outlooks.minOf { it.level }
        val runs = ArrayList<List<Outlook>>()
        var run = ArrayList<Outlook>()
        for (o in outlooks) {
            val joins = o.level == level && (run.isEmpty() || o.departure - run.last().departure <= STEP_S)
            if (joins) run += o else {
                if (run.isNotEmpty()) runs += run
                run = if (o.level == level) arrayListOf(o) else ArrayList()
            }
        }
        if (run.isNotEmpty()) runs += run
        // Close to the best score only: a long stretch that is mostly worse should not hide a short great one.
        return runs.map { r ->
            val best = r.minBy { it.score }
            // The unbroken stretch around the best departure: a worse half hour in between ends it.
            val at = r.indexOf(best)
            var from = at
            var to = at
            while (from > 0 && r[from - 1].score <= best.score + 1.0) from--
            while (to < r.lastIndex && r[to + 1].score <= best.score + 1.0) to++
            Window(r[from].departure, r[to].departure, best)
        }.sortedBy { it.best.score }.take(max)
    }

    /** Nearest outlook to a departure time, for a picked time between the half hours. */
    fun nearest(outlooks: List<Outlook>, t: Long): Outlook? = outlooks.minByOrNull { abs(it.departure - t) }
}
