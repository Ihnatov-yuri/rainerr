package app.rainerr.weather.domain

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Day
import app.rainerr.weather.data.DistanceUnit
import app.rainerr.weather.data.PrecipUnit
import app.rainerr.weather.data.PressureUnit
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.data.WindUnit
import java.time.Instant
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Converts stored metric values for display. One instance per settings snapshot. */
class Format(private val s: AppSettings, private val is24h: Boolean, private val locale: Locale = Locale.getDefault()) {

    fun tempValue(c: Double): Int = when (s.tempUnit) {
        TempUnit.CELSIUS -> c.roundToInt()
        TempUnit.FAHRENHEIT -> (c * 9 / 5 + 32).roundToInt()
    }

    /** "21°" */
    fun temp(c: Double): String = tempValue(c).let { if (it < 0) "\u2212${-it}°" else "$it°" }

    fun tempWithUnit(c: Double): String = temp(c) + if (s.tempUnit == TempUnit.CELSIUS) "C" else "F"

    fun wind(kmh: Double): String = when (s.windUnit) {
        WindUnit.KMH -> "${kmh.roundToInt()} km/h"
        WindUnit.MS -> "${(kmh / 3.6).roundToInt()} m/s"
        WindUnit.MPH -> "${(kmh / 1.609).roundToInt()} mph"
        WindUnit.KNOTS -> "${(kmh / 1.852).roundToInt()} kn"
    }

    fun pressure(hpa: Double): String = when (s.pressureUnit) {
        PressureUnit.HPA -> "${hpa.roundToInt()} hPa"
        PressureUnit.MMHG -> "${(hpa * 0.750062).roundToInt()} mmHg"
        PressureUnit.INHG -> String.format(locale, "%.2f inHg", hpa * 0.02953)
    }

    fun precip(mm: Double): String = when (s.precipUnit) {
        PrecipUnit.MM -> when {
            mm < 0.05 -> "0 mm"
            mm < 10 -> String.format(locale, "%.1f mm", mm)
            else -> "${mm.roundToInt()} mm"
        }
        PrecipUnit.INCH -> if (mm < 0.127) "0 in" else String.format(locale, "%.2f in", mm / 25.4)
    }

    fun distance(m: Double): String = when (s.distanceUnit) {
        DistanceUnit.KM -> if (m >= 10_000) "${(m / 1000).roundToInt()} km" else String.format(locale, "%.1f km", m / 1000)
        DistanceUnit.MILES -> String.format(locale, "%.1f mi", m / 1609.34)
    }

    /** Height above sea level: "38 m" or "125 ft". */
    fun elevation(m: Double): String =
        if (s.distanceUnit == DistanceUnit.MILES) "${(m * 3.28084).roundToInt()} ft" else "${m.roundToInt()} m"

    /** "36.73° N, 3.74° W" */
    fun coordinates(lat: Double, lon: Double): String =
        String.format(locale, "%.2f° %s, %.2f° %s", kotlin.math.abs(lat), if (lat >= 0) "N" else "S", kotlin.math.abs(lon), if (lon >= 0) "E" else "W")

    private val hourFmt = DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h a", locale)
    private val hourShortFmt = DateTimeFormatter.ofPattern(if (is24h) "HH" else "h a", locale)
    private val clockFmt = DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", locale)
    private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM", locale)

    fun hour(epochSec: Long, zone: ZoneId): String = hourShortFmt.format(Instant.ofEpochSecond(epochSec).atZone(zone))
    fun hourFull(epochSec: Long, zone: ZoneId): String = hourFmt.format(Instant.ofEpochSecond(epochSec).atZone(zone))
    fun clock(epochSec: Long, zone: ZoneId): String = clockFmt.format(Instant.ofEpochSecond(epochSec).atZone(zone))
    fun date(epochSec: Long, zone: ZoneId): String = dateFmt.format(Instant.ofEpochSecond(epochSec).atZone(zone))

    fun weekday(epochSec: Long, zone: ZoneId, todayEpochDay: Long): String {
        val date = Instant.ofEpochSecond(epochSec).atZone(zone).toLocalDate()
        return when (date.toEpochDay() - todayEpochDay) {
            0L -> "Today"
            1L -> "Tomorrow"
            else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        }
    }

    // Day and month in the order the locale writes them: "26 Nov" in most places, "Nov 26" in the US.
    private val dayMonthFmt = DateTimeFormatter.ofPattern(
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, locale)
            .let { if (it.indexOf('M') in 0 until it.indexOf('d')) "MMM d" else "d MMM" },
        locale,
    )

    /** "26 Nov" or "Nov 26", for the line under a weekday. */
    fun dayMonth(epochSec: Long, zone: ZoneId): String =
        dayMonthFmt.format(Instant.ofEpochSecond(epochSec).atZone(zone)).replace(".", "")

    /** "3° colder than yesterday", compared as the two figures are shown. */
    fun vsYesterday(now: Double, yesterday: Double): String {
        val d = tempValue(now) - tempValue(yesterday)
        return when {
            d == 0 -> "Same as yesterday"
            d > 0 -> "$d° warmer than yesterday"
            else -> "${-d}° colder than yesterday"
        }
    }

    /** "4° above normal" for a forecast high against the usual high of the date. */
    fun vsNormal(high: Double, normalHigh: Double): String {
        val d = tempValue(high) - tempValue(normalHigh)
        return when {
            d in -1..1 -> "Normal for the season"
            d > 0 -> "$d° above normal"
            else -> "${-d}° below normal"
        }
    }

    /**
     * A day's high, and its low when that stands out, against the usual for the date: "Warmer than usual
     * for early November: 21° against a normal 17°." About 2 °C (4 °F) either way counts as normal.
     * Null without normals.
     */
    fun dayVsNormal(d: Day, zone: ZoneId): String? {
        val nHi = d.normalMax ?: return null
        val nLo = d.normalMin ?: return null
        val season = seasonPart(d.date, zone)
        val step = if (s.tempUnit == TempUnit.FAHRENHEIT) 4 else 2
        val hi = tempValue(d.max) - tempValue(nHi)
        val lo = tempValue(d.min) - tempValue(nLo)
        val both = "${temp(d.max)} / ${temp(d.min)} against a normal ${temp(nHi)} / ${temp(nLo)}"
        val high = "${temp(d.max)} against a normal ${temp(nHi)}"
        val low = "${temp(d.min)} against a normal ${temp(nLo)}"
        return when {
            hi >= step -> "Warmer than usual for $season: ${if (lo >= step) both else high}."
            hi <= -step -> "Cooler than usual for $season: ${if (lo <= -step) both else high}."
            lo >= step -> "About normal for $season by day, with a milder night: $low."
            lo <= -step -> "About normal for $season by day, with a colder night: $low."
            else -> "About normal for $season (${temp(nHi)} / ${temp(nLo)})."
        }
    }

    /**
     * A day's rain against how often it is wet at that time of year: "Rain is usual now: about 1 day in 2
     * is wet." A day counts as wet with at least 1 mm at an even chance or better, and as dry below 1 mm
     * at under 40 %; in between the line only says what is usual. Null without normals.
     */
    fun rainVsNormal(d: Day, zone: ZoneId): String? {
        val p = d.normalWetChance ?: return null
        val season = seasonPart(d.date, zone)
        val often = wetDays(p)
        val amount = d.precipSum
        val prob = d.precipProb
        val known = amount != null || prob != null
        val wet = known && (amount ?: 0.0) >= 1.0 && (prob ?: 100) >= 50
        val dry = known && (amount ?: 0.0) < 1.0 && (prob ?: 0) < 40
        val usual = d.normalWetAmount
        val heavy = amount != null && usual != null && usual > 0 && amount >= maxOf(2 * usual, usual + 5)
        return when {
            wet && p < 0.25 ->
                "Wet for $season, when " + (if (often == null) "rain is rare" else "only about 1 day in ${(1 / p).roundToInt()} has rain") + "."
            wet && heavy -> "Heavier than usual for $season, when a wet day brings about ${precip(usual!!)}."
            wet -> {
                val what = when (Condition.sky(d.code)) {
                    Sky.SNOW, Sky.SLEET -> "Snow or rain"
                    else -> "Rain"
                }
                "$what is ${if (p >= 0.4) "usual" else "not unusual"} now: $often."
            }
            dry && p >= 0.4 -> "A dry day, at a time of year when $often."
            dry -> "Dry, as usual: " + (often?.let { "only $it now" } ?: "rain is rare in $season") + "."
            often == null -> "Rain is rare in $season."
            else -> "At this time of year $often."
        }
    }

    /** "about 1 day in 3 is wet", from the share of wet days; null when rain is rare, under 1 day in 15. */
    private fun wetDays(p: Double): String? = when {
        p >= 0.7 -> "most days are wet"
        p >= 0.55 -> "about 2 days in 3 are wet"
        p < 1 / 15.0 -> null
        else -> "about 1 day in ${(1 / p).roundToInt()} is wet"
    }

    /** "late November" */
    fun seasonPart(epochSec: Long, zone: ZoneId): String {
        val date = Instant.ofEpochSecond(epochSec).atZone(zone).toLocalDate()
        val part = when (date.dayOfMonth) {
            in 1..10 -> "early"
            in 11..20 -> "mid"
            else -> "late"
        }
        return "$part ${date.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)}"
    }

    fun weekdayShort(epochSec: Long, zone: ZoneId): String =
        Instant.ofEpochSecond(epochSec).atZone(zone).dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

    companion object {
        fun compass(deg: Int): String {
            val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
            return dirs[((deg % 360 + 360) % 360 + 22) / 45 % 8]
        }

        fun uvLevel(uv: Double): String = when {
            uv < 3 -> "Low"
            uv < 6 -> "Moderate"
            uv < 8 -> "High"
            uv < 11 -> "Very high"
            else -> "Extreme"
        }

        fun europeanAqiLevel(aqi: Int): String = when {
            aqi <= 20 -> "Good"
            aqi <= 40 -> "Fair"
            aqi <= 60 -> "Moderate"
            aqi <= 80 -> "Poor"
            aqi <= 100 -> "Very poor"
            else -> "Extremely poor"
        }

        /** "just now", "5 min ago", "2 h ago", "3 d ago" */
        fun age(fetchedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
            val min = ((nowMs - fetchedAtMs) / 60_000).coerceAtLeast(0)
            return when {
                min < 1 -> "just now"
                min < 60 -> "$min min ago"
                min < 60 * 24 -> "${min / 60} h ago"
                else -> "${min / 1440} d ago"
            }
        }

        fun ago(fetchedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String = "Updated ${age(fetchedAtMs, nowMs)}"

        fun visibilityLevel(m: Double): String = when {
            m < 1_000 -> "Fog or heavy precipitation limits the view"
            m < 4_000 -> "Hazy"
            m < 10_000 -> "Fairly clear"
            else -> "Clear view"
        }

        fun uvAdvice(uv: Double): String = when {
            uv < 3 -> "No protection needed"
            uv < 6 -> "Use sun protection around midday"
            uv < 8 -> "Use sun protection"
            else -> "Avoid the midday sun"
        }

        /** How heavy a precipitation rate in mm per hour is, in words. */
        fun intensity(mmPerHour: Double): String = when {
            mmPerHour < 0.1 -> "none"
            mmPerHour < 1.0 -> "very light"
            mmPerHour < 2.5 -> "light"
            mmPerHour < 7.5 -> "moderate"
            else -> "heavy"
        }
    }
}
