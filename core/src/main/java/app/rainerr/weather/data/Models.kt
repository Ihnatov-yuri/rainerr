package app.rainerr.weather.data

import kotlinx.serialization.Serializable

/** A place the user follows. [isDevice] marks the entry that tracks the phone's own location. */
@Serializable
data class SavedLocation(
    val id: String,
    val name: String,
    val region: String = "",
    val lat: Double,
    val lon: Double,
    val isDevice: Boolean = false,
)

/** All values are stored in metric units (°C, km/h, mm, hPa, m) and converted only for display. */
@Serializable
data class Forecast(
    val locationId: String,
    val timezone: String,
    val fetchedAt: Long,
    val model: String,
    val usedFallback: Boolean = false,
    val current: Current,
    val hourly: List<Hour>,
    val daily: List<Day>,
    val nowcast: List<NowcastPoint> = emptyList(),
    val consensus: Consensus? = null,
    val airQuality: AirQuality? = null,
    /** Height of the forecast point in metres; the temperature is corrected to it. */
    val elevation: Double? = null,
    /**
     * When the model comparison and air quality were last fetched. Background refreshes only renew the
     * main forecast and carry these over, so the app renews them itself when they are older than an hour.
     */
    val detailsAt: Long = 0,
    /**
     * The radar's part of [nowcast]: its steps up to [radarUntil] (epoch seconds) came from KNMI's radar
     * nowcast fetched at [radarAt] (epoch seconds); 0 when none did.
     */
    val radarUntil: Long = 0,
    val radarAt: Long = 0,
)

@Serializable
data class Current(
    val time: Long,
    val temp: Double,
    val feelsLike: Double? = null,
    val humidity: Int? = null,
    val code: Int,
    val isDay: Boolean,
    val precip: Double? = null,
    val cloudCover: Int? = null,
    val pressure: Double? = null,
    val windSpeed: Double? = null,
    val windDir: Int? = null,
    val windGusts: Double? = null,
    val dewPoint: Double? = null,
    val uv: Double? = null,
    val visibility: Double? = null,
    /** Sunshine on flat ground in W/m², for how warm it feels in the sun. */
    val radiation: Double? = null,
)

@Serializable
data class Hour(
    val time: Long,
    val temp: Double,
    val feelsLike: Double? = null,
    val code: Int,
    val isDay: Boolean,
    val precipProb: Int? = null,
    val precip: Double? = null,
    val windSpeed: Double? = null,
    val windDir: Int? = null,
    val uv: Double? = null,
    val humidity: Int? = null,
    /** Mean sunshine on flat ground over the hour, W/m². */
    val radiation: Double? = null,
)

@Serializable
data class Day(
    val date: Long,
    val code: Int,
    val max: Double,
    val min: Double,
    val precipSum: Double? = null,
    val precipProb: Int? = null,
    val sunrise: Long? = null,
    val sunset: Long? = null,
    val uvMax: Double? = null,
    val windMax: Double? = null,
    val windDir: Int? = null,
    /** Average high and low for this date over 2015 to 2024, for "4° above normal". */
    val normalMax: Double? = null,
    val normalMin: Double? = null,
    /** Share of such dates with at least 1 mm of precipitation, 0 to 1, over the same years. */
    val normalWetChance: Double? = null,
    /** Average precipitation on those wet dates, mm. */
    val normalWetAmount: Double? = null,
    /**
     * Precipitation in the riding hours only (an hour before sunrise to two hours after sunset), mm, for
     * the riding outlook: rain deep in the night, when nobody rides, does not spoil the day. Null without
     * the day's hours, then [precipSum] counts.
     */
    val rideRain: Double? = null,
    /** The weather of those riding hours, where thunder deep in the night does not count. Null without the hours. */
    val rideCode: Int? = null,
)

@Serializable
data class NowcastPoint(val time: Long, val precip: Double)

/** Daily highs/lows from several independent models, aligned to [dates] (epoch seconds, local midnight). */
@Serializable
data class Consensus(
    val dates: List<Long>,
    val models: List<ModelRun>,
)

@Serializable
data class ModelRun(
    val id: String,
    val label: String,
    val highs: List<Double?>,
    val lows: List<Double?>,
    val precip: List<Double?>,
)

@Serializable
data class AirQuality(
    val europeanAqi: Int? = null,
    val usAqi: Int? = null,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val no2: Double? = null,
    val ozone: Double? = null,
)

@Serializable
data class GeoResult(
    val name: String,
    val region: String,
    val country: String,
    val lat: Double,
    val lon: Double,
)

/** One hour at a point along a ride. Precipitation is the amount of the hour before [time]. */
@Serializable
data class RideHour(
    val time: Long,
    val temp: Double,
    val precip: Double,
    val precipProb: Int?,
    val code: Int,
    val isDay: Boolean,
    val wind: Double,
    val gusts: Double?,
    val visibility: Double?,
)
