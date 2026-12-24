package app.rainerr.weather.data

import kotlinx.serialization.Serializable

enum class TempUnit { CELSIUS, FAHRENHEIT }
enum class WindUnit { KMH, MS, MPH, KNOTS }
enum class PressureUnit { HPA, MMHG, INHG }
enum class PrecipUnit { MM, INCH }
enum class DistanceUnit { KM, MILES }
enum class WidgetStyle { TRANSPARENT, DARK, LIGHT }

/** How strongly the cards are set apart from the sky: more glass, or more contrast for the text. */
// Frosted and solid are a slate blue rather than black, so a card is a little lighter than a stormy sky.
enum class CardStyle(val veil: Long) { GLASS(0x3D000000), FROSTED(0x73202B3B), SOLID(0xC71B2532) }

/** Detail tiles: two per row with big figures, or three compact ones. */
enum class TileSize { LARGE, COMPACT }

/** Forecast model used for the main forecast. [apiId] is the Open-Meteo `models` value. */
enum class ForecastModel(val apiId: String, val label: String, val description: String) {
    AUTO("best_match", "Auto (best local model)", "Picks the sharpest regional model for your location, then ECMWF for later days"),
    ECMWF_IFS("ecmwf_ifs", "ECMWF IFS (9 km)", "European Centre flagship physics model"),
    ECMWF_AIFS("ecmwf_aifs025_single", "ECMWF AIFS (AI)", "European Centre machine-learning model"),
    ICON("icon_seamless", "DWD ICON", "German Weather Service, 2 km over Central Europe"),
    METEOFRANCE("meteofrance_seamless", "Météo-France", "AROME 1.3 km over France and neighbours"),
    UKMO("ukmo_seamless", "UK Met Office", "UKV 2 km over the British Isles"),
    GFS("gfs_seamless", "NOAA GFS", "US global model"),
}

enum class RefreshInterval(val minutes: Long, val label: String) {
    MIN_30(30, "Every 30 minutes"),
    HOUR_1(60, "Every hour"),
    HOUR_2(120, "Every 2 hours"),
    HOUR_3(180, "Every 3 hours"),
}

@Serializable
data class AppSettings(
    val tempUnit: TempUnit = TempUnit.CELSIUS,
    val windUnit: WindUnit = WindUnit.KMH,
    val pressureUnit: PressureUnit = PressureUnit.HPA,
    val precipUnit: PrecipUnit = PrecipUnit.MM,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val model: ForecastModel = ForecastModel.AUTO,
    val refreshInterval: RefreshInterval = RefreshInterval.HOUR_1,
    val widgetStyle: WidgetStyle = WidgetStyle.TRANSPARENT,
    val animatedBackground: Boolean = true,
    /** Drops of water on the cards while it rains. */
    val raindropsOnCards: Boolean = true,
    /** Shows the drops on the cards in any weather, to see how they look on a dry day. */
    val previewRain: Boolean = false,
    val cardStyle: CardStyle = CardStyle.FROSTED,
    val tileSize: TileSize = TileSize.LARGE,
    /** The detail tiles the user has hidden, by [app.rainerr.weather.domain.DetailTile] name. */
    val hiddenTiles: Set<String> = emptySet(),
    val backgroundLocation: Boolean = false,
    val rainAlerts: Boolean = false,
    // Rain alert options, used only while rain alerts are on. The defaults are how alerts worked before.
    val rainAlertLead: RainLead = RainLead.MIN_60,
    val rainAlertMinimum: RainIntensity = RainIntensity.ANY,
    /** While it rains, a silent countdown to the moment it stops. */
    val rainAlertStopping: Boolean = true,
    /** No new rain alert between [rainQuietFrom] and [rainQuietTo], in minutes after local midnight. */
    val rainQuietHours: Boolean = false,
    val rainQuietFrom: Int = 22 * 60,
    val rainQuietTo: Int = 7 * 60,
    /** Shows the motorcycle riding outlook on days and in the details. */
    val ridingTag: Boolean = true,
    /** The rider's own limits for the riding outlook, the ride planner, the widgets and the watch. */
    val riding: RidingLimits = RidingLimits(),
    /** Draws how warm each hour feels as a second curve over the measured temperature. */
    val feelsLikeCurve: Boolean = false,
    /** The widgets show how warm it feels, now and for the coming hours, instead of the measured temperature. */
    val widgetFeelsLike: Boolean = false,
    /** Android 12+: menus, lists and dialogs take their colours from the wallpaper (Material You). */
    val dynamicColor: Boolean = true,
    /** Which cards the forecast page shows, and in what order. */
    @Serializable(with = ForecastCardsSerializer::class)
    val forecastCards: List<CardSetting> = ForecastCards.DEFAULT,
    /** Once a day, a notification with today's forecast for the first location. */
    val dailySummary: Boolean = false,
    /** When the daily summary comes, in minutes after local midnight: 420 is 07:00. */
    val dailySummaryAt: Int = 7 * 60,
)

/** First-run units for the device region; everything stays editable in Settings. */
fun defaultSettings(locale: java.util.Locale = java.util.Locale.getDefault()): AppSettings {
    val country = locale.country.uppercase(java.util.Locale.ROOT)
    val imperial = country in setOf("US", "LR", "MM", "PR", "GU", "VI", "BS", "BZ", "KY", "PW", "FM", "MH")
    return when {
        imperial -> AppSettings(
            tempUnit = TempUnit.FAHRENHEIT, windUnit = WindUnit.MPH, pressureUnit = PressureUnit.INHG,
            precipUnit = PrecipUnit.INCH, distanceUnit = DistanceUnit.MILES,
        )
        country == "GB" -> AppSettings(windUnit = WindUnit.MPH, distanceUnit = DistanceUnit.MILES)
        else -> AppSettings()
    }
}
