package app.rainerr.weather.domain

import androidx.annotation.DrawableRes
import app.rainerr.weather.core.R

/** Visual family of a WMO weather code; drives icons, backgrounds and particle effects. */
enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SLEET, SNOW, THUNDER }

object Condition {
    fun sky(code: Int): Sky = when (code) {
        0, 1 -> Sky.CLEAR
        2 -> Sky.PARTLY
        3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        51, 53, 55 -> Sky.DRIZZLE
        56, 57, 66, 67 -> Sky.SLEET
        61, 63, 65, 80, 81, 82 -> Sky.RAIN
        71, 73, 75, 77, 85, 86 -> Sky.SNOW
        95, 96, 99 -> Sky.THUNDER
        else -> Sky.CLOUDY
    }

    /**
     * The condition that describes a day best. [apiCode] is the most severe code of the day; it is kept
     * for thunder at any hour. Otherwise the daylight [hours] decide, rain included: a few tenths
     * of a millimetre or one overcast hour do not make a sunny day "Rain" or "Cloudy".
     */
    fun dayCode(
        apiCode: Int, precipSum: Double?, hours: List<app.rainerr.weather.data.Hour>,
        /** False for the daylight-only weather of the riding outlook: then thunder at night does not count. */
        nightCounts: Boolean = true,
    ): Int {
        val light = hours.filter { it.isDay }
        // Too few hours to judge (polar night, or beyond the hourly data): trust the API.
        if (light.size < 6) return apiCode
        if (light.any { sky(it.code) == Sky.THUNDER }) return light.first { sky(it.code) == Sky.THUNDER }.code
        // Thunder in the night still marks the day: the bright hours after it would read "Clear".
        if (nightCounts && sky(apiCode) == Sky.THUNDER) return apiCode
        val wet = light.filter { (it.precip ?: 0.0) >= 0.1 && sky(it.code) in WET }
        if (wet.size >= 3 || (wet.isNotEmpty() && (precipSum ?: 0.0) >= 2.0)) {
            // The kind of precipitation most of the wet hours have.
            return wet.groupingBy { it.code }.eachCount().maxBy { it.value }.key
        }
        if (light.count { sky(it.code) == Sky.FOG } * 2 >= light.size) return 45
        // Average cloudiness of the daylight hours: clear 0, mostly clear 0.5, partly 1, overcast 2.
        val cloud = light.map {
            when (it.code) { 0 -> 0.0; 1 -> 0.5; 2 -> 1.0; else -> 2.0 }
        }.average()
        return when {
            cloud < 0.3 -> 0
            cloud < 0.75 -> 1
            cloud < 1.5 -> 2
            else -> 3
        }
    }

    private val WET = setOf(Sky.DRIZZLE, Sky.RAIN, Sky.SLEET, Sky.SNOW, Sky.THUNDER)

    /** How heavy the precipitation of a code is, for the sky animation (1 = moderate). */
    fun strength(code: Int): Float = when (code) {
        51, 56, 61, 66, 71, 80, 85 -> 0.6f
        55, 57, 65, 67, 75, 82, 86, 96, 99 -> 1.4f
        else -> 1f
    }

    fun label(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45 -> "Fog"
        48 -> "Freezing fog"
        51 -> "Light drizzle"
        53 -> "Drizzle"
        55 -> "Heavy drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66 -> "Light sleet"
        67 -> "Sleet"
        71 -> "Light snow"
        73 -> "Snow"
        75 -> "Heavy snow"
        77 -> "Snow grains"
        80 -> "Light showers"
        81 -> "Showers"
        82 -> "Heavy showers"
        85 -> "Snow showers"
        86 -> "Heavy snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm, hail"
        else -> "Cloudy"
    }

    @DrawableRes
    fun icon(code: Int, isDay: Boolean): Int = when (sky(code)) {
        Sky.CLEAR -> if (code == 1) {
            if (isDay) R.drawable.ic_w_mostly_clear_day else R.drawable.ic_w_mostly_clear_night
        } else {
            if (isDay) R.drawable.ic_w_clear_day else R.drawable.ic_w_clear_night
        }
        Sky.PARTLY -> if (isDay) R.drawable.ic_w_partly_day else R.drawable.ic_w_partly_night
        Sky.CLOUDY -> R.drawable.ic_w_cloudy
        Sky.FOG -> R.drawable.ic_w_fog
        Sky.DRIZZLE -> R.drawable.ic_w_drizzle
        Sky.RAIN -> if (code in 80..82) {
            if (isDay) R.drawable.ic_w_showers_day else R.drawable.ic_w_showers_night
        } else {
            R.drawable.ic_w_rain
        }
        Sky.SLEET -> R.drawable.ic_w_sleet
        Sky.SNOW -> R.drawable.ic_w_snow
        Sky.THUNDER -> R.drawable.ic_w_thunder
    }
}
