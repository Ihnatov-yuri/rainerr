package app.rainerr.weather.data

import app.rainerr.weather.domain.Live
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the phone sends to the watch through the Wearable Data Layer: the first location, its forecast
 * cut down to what a watch shows, and the settings for units and the riding outlook.
 *
 * The watch renders it as it is and asks Open-Meteo itself only when this copy gets old.
 */
@Serializable
data class WatchPayload(
    val version: Int = VERSION,
    val location: SavedLocation,
    val settings: AppSettings,
    val forecast: Forecast,
) {
    fun encode(): ByteArray = json.encodeToString(this).encodeToByteArray()

    companion object {
        /** Raised when the watch can no longer read what an older phone sends, or the other way round. */
        const val VERSION = 1

        /** Data Layer path of the single data item the phone keeps up to date. */
        const val PATH = "/rainerr/forecast"
        const val KEY = "payload"

        /** Hours the watch can show before the next sync, with room for a 3-hour refresh interval that runs late. */
        const val HOURS = 36
        const val DAYS = 7

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }

        fun decode(bytes: ByteArray): WatchPayload? =
            runCatching { json.decodeFromString<WatchPayload>(bytes.decodeToString()) }.getOrNull()

        /**
         * Keeps the hours from the current one on, the days from today on and the rain nowcast. The model
         * comparison is left out: the watch has no room for it, and it is most of the size.
         */
        fun of(location: SavedLocation, settings: AppSettings, forecast: Forecast, nowSec: Long): WatchPayload =
            WatchPayload(
                location = location,
                // The watch never needs the KNMI key.
                settings = settings.copy(knmiKey = ""),
                // The same cuts the phone's screens make, so both agree on which hour and day are "now".
                forecast = forecast.copy(
                    hourly = Live.upcomingHours(forecast, nowSec).take(HOURS),
                    daily = Live.days(forecast, nowSec).take(DAYS),
                    nowcast = Live.upcomingNowcast(forecast, nowSec),
                    consensus = null,
                ),
            )
    }
}
