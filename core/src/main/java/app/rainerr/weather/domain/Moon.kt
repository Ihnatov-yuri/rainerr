package app.rainerr.weather.domain

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where the Sun and the Moon are, worked out on the phone: no network request.
 *
 * The positions follow the low-precision series of Meeus (Astronomical Algorithms, ch. 25 and 47, main
 * terms only). That puts the Moon's phase within about an hour of the almanac and its rise and set within
 * a few minutes, which is as exact as a weather screen needs.
 */
object Astro {
    private const val RAD = Math.PI / 180

    /** Days since 2000-01-01 12:00 UTC (J2000). */
    private fun days(epochSec: Long): Double = epochSec / 86400.0 - 10957.5

    private fun norm(deg: Double): Double = ((deg % 360) + 360) % 360

    /** The Sun's ecliptic longitude, degrees. */
    private fun sunLongitude(d: Double): Double {
        val g = (357.529 + 0.98560028 * d) * RAD
        return norm(280.459 + 0.98564736 * d + 1.915 * sin(g) + 0.020 * sin(2 * g))
    }

    /** The Moon's ecliptic longitude and latitude, degrees. */
    private fun moonEcliptic(d: Double): Pair<Double, Double> {
        val t = d / 36525
        val lp = 218.3164477 + 481267.88123421 * t
        val dd = (297.8501921 + 445267.1114034 * t) * RAD
        val m = (357.5291092 + 35999.0502909 * t) * RAD
        val mp = (134.9633964 + 477198.8675055 * t) * RAD
        val f = (93.2720950 + 483202.0175233 * t) * RAD
        val lon = lp + 6.289 * sin(mp) + 1.274 * sin(2 * dd - mp) + 0.658 * sin(2 * dd) + 0.214 * sin(2 * mp) -
            0.186 * sin(m) - 0.114 * sin(2 * f) + 0.059 * sin(2 * dd - 2 * mp) + 0.057 * sin(2 * dd - m - mp) +
            0.053 * sin(2 * dd + mp) + 0.046 * sin(2 * dd - m) + 0.041 * sin(mp - m)
        val lat = 5.128 * sin(f) + 0.281 * sin(mp + f) + 0.278 * sin(mp - f) + 0.173 * sin(2 * dd - f)
        return norm(lon) to lat
    }

    /** Height above the horizon in degrees of a body at ecliptic [lon], [lat] seen from [latDeg], [lonDeg]. */
    private fun altitude(d: Double, lon: Double, lat: Double, latDeg: Double, lonDeg: Double): Double {
        val e = (23.439 - 0.00000036 * d) * RAD
        val l = lon * RAD
        val b = lat * RAD
        val ra = atan2(sin(l) * cos(e) - kotlin.math.tan(b) * sin(e), cos(l))
        val dec = asin(sin(b) * cos(e) + cos(b) * sin(e) * sin(l))
        val lst = (280.46061837 + 360.98564736629 * d + lonDeg) * RAD
        val h = lst - ra
        val phi = latDeg * RAD
        return asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(h)) / RAD
    }

    /** The Sun's height above the horizon in degrees at [epochSec]; negative below it. */
    fun sunAltitude(epochSec: Long, lat: Double, lon: Double): Double {
        val d = days(epochSec)
        return altitude(d, sunLongitude(d), 0.0, lat, lon)
    }

    /** The Moon's height above the horizon in degrees at [epochSec], seen from the centre of the Earth. */
    fun moonAltitude(epochSec: Long, lat: Double, lon: Double): Double {
        val d = days(epochSec)
        val (l, b) = moonEcliptic(d)
        return altitude(d, l, b, lat, lon)
    }

    /** The Moon's angle from the Sun along the ecliptic: 0 new, 90 first quarter, 180 full, 270 last quarter. */
    fun elongation(epochSec: Long): Double {
        val d = days(epochSec)
        return norm(moonEcliptic(d).first - sunLongitude(d))
    }

    /**
     * When the Sun rises and sets between [from] and [to] (epoch seconds), or null for either when it does
     * not, as in the polar night or the midnight sun. The -0.833° is the usual allowance for the Sun's
     * radius and the bending of light near the horizon.
     */
    fun sunRiseSet(from: Long, to: Long, lat: Double, lon: Double): Pair<Long?, Long?> {
        val step = 10 * 60L
        var rise: Long? = null
        var set: Long? = null
        var t = from
        var prev = sunAltitude(t, lat, lon) + 0.833
        while (t < to && (rise == null || set == null)) {
            val next = t + step
            val alt = sunAltitude(next, lat, lon) + 0.833
            if (prev < 0 && alt >= 0 && rise == null) rise = t + (step * -prev / (alt - prev)).toLong()
            if (prev >= 0 && alt < 0 && set == null) set = t + (step * prev / (prev - alt)).toLong()
            prev = alt
            t = next
        }
        return rise to set
    }

    /**
     * When the Moon rises and sets between [from] and [to] (epoch seconds), or null for either when it
     * does not. A rise counts when its upper edge clears the horizon; the 0.125° allows for the Moon's
     * parallax, its size and the bending of light near the ground.
     */
    fun moonRiseSet(from: Long, to: Long, lat: Double, lon: Double): Pair<Long?, Long?> {
        val step = 10 * 60L
        var rise: Long? = null
        var set: Long? = null
        var t = from
        var prev = moonAltitude(t, lat, lon) - 0.125
        while (t < to && (rise == null || set == null)) {
            val next = t + step
            val alt = moonAltitude(next, lat, lon) - 0.125
            if (prev < 0 && alt >= 0 && rise == null) rise = t + (step * -prev / (alt - prev)).toLong()
            if (prev >= 0 && alt < 0 && set == null) set = t + (step * prev / (prev - alt)).toLong()
            prev = alt
            t = next
        }
        return rise to set
    }
}

/** The Moon's phase, and when the next full and new moon come. */
object Moon {
    /**
     * [elongation] runs from 0° at new moon through 180° at full moon back to 360°. [illumination] is the
     * lit share of the disc in percent.
     */
    data class Phase(val name: String, val illumination: Int, val elongation: Double) {
        val waxing: Boolean get() = elongation < 180
    }

    fun phase(epochSec: Long): Phase {
        val e = Astro.elongation(epochSec)
        val illum = ((1 - cos(Math.toRadians(e))) / 2 * 100).roundToInt()
        // The named moments (new, quarters, full) take about a day either side, as calendars name them.
        val name = when {
            e < 12 || e >= 348 -> "New moon"
            e < 78 -> "Waxing crescent"
            e < 102 -> "First quarter"
            e < 168 -> "Waxing gibbous"
            e < 192 -> "Full moon"
            e < 258 -> "Waning gibbous"
            e < 282 -> "Last quarter"
            else -> "Waning crescent"
        }
        return Phase(name, illum, e)
    }

    /** The next moment after [epochSec] when the elongation reaches [target] degrees (0 new, 180 full). */
    fun next(epochSec: Long, target: Double): Long {
        fun ahead(t: Long) = ((Astro.elongation(t) - target) % 360 + 360) % 360
        // The elongation grows by about 12° a day. Step in 6-hour hops to the crossing, then halve.
        var a = epochSec
        var prev = ahead(a)
        while (true) {
            val b = a + 6 * 3600L
            val cur = ahead(b)
            if (cur < prev) {
                var lo = a
                var hi = b
                while (hi - lo > 60) {
                    val mid = (lo + hi) / 2
                    if (ahead(mid) < ahead(lo)) hi = mid else lo = mid
                }
                return hi
            }
            if (b - epochSec > 31 * 86400L) return b
            prev = cur
            a = b
        }
    }

    fun nextFull(epochSec: Long): Long = next(epochSec, 180.0)
    fun nextNew(epochSec: Long): Long = next(epochSec, 0.0)

    /** True within a day of the exact phase moment, so the card can say "Full moon tonight". */
    fun isNear(epochSec: Long, target: Double): Boolean {
        val diff = abs(((Astro.elongation(epochSec) - target + 540) % 360) - 180)
        return diff < 12
    }
}
