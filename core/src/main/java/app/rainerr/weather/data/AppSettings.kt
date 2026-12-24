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
    AUTO(
        "best_match", "Auto (best local model)",
        "KNMI for the Netherlands and Belgium, Météo-France for France, the UK Met Office for Britain and Ireland, elsewhere Open-Meteo's best match",
    ),
    ECMWF_IFS("ecmwf_ifs", "ECMWF IFS (9 km)", "European Centre flagship physics model"),
    ECMWF_AIFS("ecmwf_aifs025_single", "ECMWF AIFS (AI)", "European Centre machine-learning model"),
    ICON("icon_seamless", "DWD ICON", "German Weather Service, 2 km over Central Europe"),
    METEOFRANCE("meteofrance_seamless", "Météo-France", "AROME 1.3 km over France and neighbours"),
    UKMO("ukmo_seamless", "UK Met Office", "UKV 2 km over the British Isles"),
    GFS("gfs_seamless", "NOAA GFS", "US global model"),
}

/**
 * The model a place's forecast is fetched with and how the app names it. With [fillFrom], a second
 * model comes in the same answer and fills whatever the first leaves empty: the days past its range,
 * the chance of rain and so on. [nowcastFrom] goes first for the rain of the next three hours in
 * 15-minute steps, where the main model has only hourly values.
 */
data class ModelChoice(val apiId: String, val label: String, val fillFrom: String? = null, val nowcastFrom: String = apiId)

/**
 * Where a regional model is known to be the sharpest, Auto asks for it by name; Open-Meteo's own
 * best match, for example, leaves KNMI out over the Netherlands. The areas are rough boxes around the
 * named countries, checked in order and inside each model's own domain, so a town just across a
 * border still gets a sharp model.
 */
fun ForecastModel.choiceFor(lat: Double, lon: Double): ModelChoice {
    if (this != ForecastModel.AUTO) return ModelChoice(apiId, label)
    return when {
        // KNMI HARMONIE, 2 km over the Netherlands and Belgium and updated every hour, then ECMWF. It has
        // hourly steps only; the best match has real 15-minute ones there (DWD ICON-D2).
        lat in 49.4..53.8 && lon in 2.5..7.3 ->
            ModelChoice("knmi_seamless", "KNMI HARMONIE, then ECMWF", fillFrom = BEST, nowcastFrom = BEST)
        // UK Met Office: UKV, 2 km over the British Isles, then its global model.
        // Hourly steps too, so the next three hours come from the best match. The French coast east of
        // Dieppe stays out of the box.
        lat in 49.8..61.0 && lon in -11.0..1.8 && !(lon > 0.9 && lat < 50.8) ->
            ModelChoice("ukmo_seamless", "UK Met Office", fillFrom = BEST, nowcastFrom = BEST)
        // Météo-France: AROME, 1.3 km over France with real 15-minute steps, then ARPEGE. Corsica too.
        (lat in 42.3..51.1 && lon in -5.2..8.3) || (lat in 41.3..43.1 && lon in 8.5..9.6) ->
            ModelChoice("meteofrance_seamless", "Météo-France AROME, then ARPEGE", fillFrom = BEST)
        else -> ModelChoice(BEST, "Open-Meteo best match")
    }
}

private const val BEST = "best_match"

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
    /**
     * The user's own key for KNMI's open data, for the radar rain forecast in the Netherlands and Belgium.
     * Kept in the app's settings and left out of what goes to the watch; without it the radar is read
     * through KNMI's shared anonymous access, and only while the app is open.
     */
    val knmiKey: String = "",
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
