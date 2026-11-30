package app.rainerr.weather.domain

import app.rainerr.weather.data.Current
import app.rainerr.weather.data.Hour
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * How warm it feels, the way most weather services give it: the wind chill when it is cold and windy, the
 * heat index when it is hot and humid, and the measured temperature in between.
 *
 * - Wind chill: the formula of Environment Canada and the US National Weather Service, for 10 °C and below
 *   with more wind than 4.8 km/h (at 10 m, as forecasts give it).
 * - Heat index: the National Weather Service regression (Rothfusz) with its two corrections, from 26.7 °C
 *   (80 °F). It never goes below the measured temperature, so dry heat feels as measured.
 *
 * The official rules switch on at a fixed temperature or wind, which would make the hourly curve jump. So each
 * is faded in over a short stretch: the wind chill from 15 °C down to 10 °C and from 4.8 up to 10 km/h of wind,
 * the heat index from 25 °C up to 26.7 °C. At 10 °C and below with 10 km/h or more, and from 26.7 °C, the
 * figures are the official ones.
 *
 * In the sun it feels warmer than any of these say. That is added separately by [sunBonus], calibrated on
 * published figures: the Australian Bureau of Meteorology says midday summer sun adds about 8 °C, and measured
 * sun-against-shade differences of the thermal comfort index UTCI run 3.5 to 7 °C. Counting 15% of the
 * sunshine on flat ground as absorbed gives about +8 °C at 900 W/m² with a light breeze and about +4 °C on a
 * clear November afternoon (470 W/m², 9 km/h), and the effect is capped at the Bureau's 8 °C.
 */
object Feels {
    /** Share of the sunshine on flat ground that counts as absorbed by a person standing in it. */
    private const val ABSORBED = 0.15

    /** The most the sun adds, after the Bureau of Meteorology's "about 8 °C" for midday summer sun. */
    const val MAX_SUN_C = 8.0

    /** The wind chill counts in full at this temperature and below. */
    const val WIND_CHILL_MAX_C = 10.0
    /** Above this temperature there is no wind chill; between the two it fades out. */
    private const val WIND_CHILL_FADE_C = 15.0
    /** The wind chill needs more wind than this... */
    const val WIND_CHILL_MIN_KMH = 4.8
    /** ...and counts in full from this much on. */
    private const val WIND_CHILL_FULL_KMH = 10.0

    /** The heat index counts in full from this temperature (80 °F)... */
    const val HEAT_INDEX_MIN_C = 26.7
    /** ...and fades in from this one. */
    private const val HEAT_INDEX_FADE_C = 25.0

    /**
     * How warm it feels out of the sun: the wind chill, the heat index or the measured temperature. Without
     * the humidity there is no heat index, and without the wind no wind chill.
     */
    fun feelsLike(tempC: Double, humidity: Int?, windKmh: Double?): Double {
        var feels = tempC
        if (windKmh != null && windKmh > WIND_CHILL_MIN_KMH && tempC < WIND_CHILL_FADE_C) {
            val chill = minOf(windChill(tempC, windKmh), tempC)
            val cold = ((WIND_CHILL_FADE_C - tempC) / (WIND_CHILL_FADE_C - WIND_CHILL_MAX_C)).coerceIn(0.0, 1.0)
            val windy = ((windKmh - WIND_CHILL_MIN_KMH) / (WIND_CHILL_FULL_KMH - WIND_CHILL_MIN_KMH)).coerceIn(0.0, 1.0)
            feels += (chill - tempC) * cold * windy
        }
        if (humidity != null && tempC > HEAT_INDEX_FADE_C) {
            val heat = maxOf(heatIndex(tempC, humidity), tempC)
            val hot = ((tempC - HEAT_INDEX_FADE_C) / (HEAT_INDEX_MIN_C - HEAT_INDEX_FADE_C)).coerceIn(0.0, 1.0)
            feels += (heat - tempC) * hot
        }
        return feels
    }

    /** Environment Canada and NWS wind chill, °C, with the wind in km/h at 10 m. */
    fun windChill(tempC: Double, windKmh: Double): Double {
        val v = windKmh.pow(0.16)
        return 13.12 + 0.6215 * tempC - 11.37 * v + 0.3965 * tempC * v
    }

    /** NWS heat index (Rothfusz regression with its low- and high-humidity corrections), °C. */
    fun heatIndex(tempC: Double, humidity: Int): Double {
        val t = tempC * 9 / 5 + 32
        val rh = humidity.toDouble()
        var hi = -42.379 + 2.04901523 * t + 10.14333127 * rh - 0.22475541 * t * rh - 0.00683783 * t * t -
            0.05481717 * rh * rh + 0.00122874 * t * t * rh + 0.00085282 * t * rh * rh - 0.00000199 * t * t * rh * rh
        if (rh < 13 && t in 80.0..112.0) hi -= (13 - rh) / 4 * sqrt((17 - abs(t - 95)) / 17)
        // No lower bound of 80 °F as in the NWS text: feelsLike fades the whole index in from 77 °F, and
        // switching this on at 80 would put a step of up to a degree in the curve on a humid night.
        if (rh > 85 && t <= 87.0) hi += (rh - 85) / 10 * ((87 - t) / 5)
        return (hi - 32) * 5 / 9
    }

    /** How many degrees the sun adds for a person in it: 0 with no sun, growing smoothly, at most 8. */
    fun sunBonus(windKmh: Double, sunWm2: Double): Double {
        if (sunWm2 <= 0) return 0.0
        val ws = windKmh / 3.6
        return (0.70 * sunWm2 * ABSORBED / (ws + 10)).coerceAtMost(MAX_SUN_C)
    }

    /**
     * How warm it feels in direct sun: the shade figure plus what the sun adds. Null without the sunshine
     * or wind to work it out.
     */
    fun inSun(shadeFeelsC: Double, windKmh: Double?, sunWm2: Double?): Double? {
        if (windKmh == null || sunWm2 == null) return null
        return shadeFeelsC + sunBonus(windKmh, sunWm2)
    }

    /** The "Feels like" figure for now, out of the sun, as the header, the details tile and the watch show it. */
    fun now(c: Current): Double = feelsLike(c.temp, c.humidity, c.windSpeed)

    /**
     * How warm an hour feels, as the hourly "Feels like" curve shows it: the shade figure, plus the sun's
     * share in daytime. With weak sun the addition is small, so there is no jump when clouds come over.
     */
    fun forHour(h: Hour): Double {
        val shade = feelsLike(h.temp, h.humidity, h.windSpeed)
        return if (h.isDay) inSun(shade, h.windSpeed, h.radiation) ?: shade else shade
    }
}
