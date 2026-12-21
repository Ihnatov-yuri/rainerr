package app.rainerr.weather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import app.rainerr.weather.R
import app.rainerr.weather.core.R as CoreR
import app.rainerr.weather.app
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.data.WidgetStyle
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Feels
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.ui.MainActivity
import app.rainerr.weather.work.RefreshScheduler
import app.rainerr.weather.work.WatchSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZoneId

private const val ACTION_REFRESH = "app.rainerr.weather.action.REFRESH"
private const val STALE_MS = 3 * 60 * 60 * 1000L

/** Runs [block] off the main thread while keeping the broadcast alive. */
private fun BroadcastReceiver.launchAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** Shared behaviour of both widgets: plain RemoteViews, rendered from the on-disk cache. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        launchAsync {
            Widgets.updateAll(context)
            Widgets.refreshIfStale(context)
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        launchAsync { Widgets.updateAll(context) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            RefreshScheduler.refreshNow(context)
            return
        }
        super.onReceive(context, intent)
    }
}

class ClockWeatherWidget : BaseWidget()
class ForecastWidget : BaseWidget()

/** Small square with the place, the temperature and what the sky is doing. */
class NowWidget : BaseWidget()

/** Tall widget with the current weather, the next hours and the coming days. */
class LargeWidget : BaseWidget()

/** Sent by the alarm [Widgets] sets for the moment the widgets' figures go out of date. */
const val ACTION_REDRAW = "app.rainerr.weather.action.REDRAW_WIDGETS"

/** Re-renders widgets after clock, time zone, locale or app updates, and when their figures go out of date. */
class SystemChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        launchAsync {
            Widgets.updateAll(context)
            // The phone may have slept through the regular refresh: one is due when the data is too old.
            if (intent.action == ACTION_REDRAW) Widgets.refreshIfStale(context)
            if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                // A new version may send the watch more than the last one did.
                WatchSync.publishSoon(context)
                // Replaced, so that a change to the request in the new version reaches existing installs.
                RefreshScheduler.schedule(context, context.app.settings.currentSettings().refreshInterval, replace = true)
            }
        }
    }
}

object Widgets {
    // Lazy: they read the slot tables declared below.
    private val clockTextIds by lazy { intArrayOf(R.id.clock, R.id.date, R.id.temp, R.id.condition, R.id.location, R.id.hilo, R.id.updated) +
        IntArray(HOUR_SLOTS) { hourIds(it)[0] } + IntArray(HOUR_SLOTS) { hourIds(it)[2] } }
    private val forecastTextIds by lazy { intArrayOf(R.id.temp, R.id.location, R.id.condition) +
        (0 until DAY_SLOTS).flatMap { listOf(dayIds(it)[0], dayIds(it)[2], dayIds(it)[3]) } }

    private const val HOUR_SLOTS = 8
    private const val DAY_SLOTS = 7

    // Per slot: time, icon, temperature, the column that holds them, and the chance of rain.
    private val hourSlots = arrayOf(
        intArrayOf(R.id.h0_time, R.id.h0_icon, R.id.h0_temp, R.id.h0_col, R.id.h0_rain), intArrayOf(R.id.h1_time, R.id.h1_icon, R.id.h1_temp, R.id.h1_col, R.id.h1_rain),
        intArrayOf(R.id.h2_time, R.id.h2_icon, R.id.h2_temp, R.id.h2_col, R.id.h2_rain), intArrayOf(R.id.h3_time, R.id.h3_icon, R.id.h3_temp, R.id.h3_col, R.id.h3_rain),
        intArrayOf(R.id.h4_time, R.id.h4_icon, R.id.h4_temp, R.id.h4_col, R.id.h4_rain), intArrayOf(R.id.h5_time, R.id.h5_icon, R.id.h5_temp, R.id.h5_col, R.id.h5_rain),
        intArrayOf(R.id.h6_time, R.id.h6_icon, R.id.h6_temp, R.id.h6_col, R.id.h6_rain), intArrayOf(R.id.h7_time, R.id.h7_icon, R.id.h7_temp, R.id.h7_col, R.id.h7_rain),
    )

    // Per slot: name, icon, high, low, rain, and the column that holds them.
    private val daySlots = arrayOf(
        intArrayOf(R.id.d0_name, R.id.d0_icon, R.id.d0_max, R.id.d0_min, R.id.d0_rain, R.id.d0_col),
        intArrayOf(R.id.d1_name, R.id.d1_icon, R.id.d1_max, R.id.d1_min, R.id.d1_rain, R.id.d1_col),
        intArrayOf(R.id.d2_name, R.id.d2_icon, R.id.d2_max, R.id.d2_min, R.id.d2_rain, R.id.d2_col),
        intArrayOf(R.id.d3_name, R.id.d3_icon, R.id.d3_max, R.id.d3_min, R.id.d3_rain, R.id.d3_col),
        intArrayOf(R.id.d4_name, R.id.d4_icon, R.id.d4_max, R.id.d4_min, R.id.d4_rain, R.id.d4_col),
        intArrayOf(R.id.d5_name, R.id.d5_icon, R.id.d5_max, R.id.d5_min, R.id.d5_rain, R.id.d5_col),
        intArrayOf(R.id.d6_name, R.id.d6_icon, R.id.d6_max, R.id.d6_min, R.id.d6_rain, R.id.d6_col),
    )

    private const val DAY_ROWS = 6

    // Per row of the large widget: name, icon, chance of rain, low, high, and the row itself.
    private val rowSlots = arrayOf(
        intArrayOf(R.id.r0_name, R.id.r0_icon, R.id.r0_rain, R.id.r0_min, R.id.r0_max, R.id.r0_row),
        intArrayOf(R.id.r1_name, R.id.r1_icon, R.id.r1_rain, R.id.r1_min, R.id.r1_max, R.id.r1_row),
        intArrayOf(R.id.r2_name, R.id.r2_icon, R.id.r2_rain, R.id.r2_min, R.id.r2_max, R.id.r2_row),
        intArrayOf(R.id.r3_name, R.id.r3_icon, R.id.r3_rain, R.id.r3_min, R.id.r3_max, R.id.r3_row),
        intArrayOf(R.id.r4_name, R.id.r4_icon, R.id.r4_rain, R.id.r4_min, R.id.r4_max, R.id.r4_row),
        intArrayOf(R.id.r5_name, R.id.r5_icon, R.id.r5_rain, R.id.r5_min, R.id.r5_max, R.id.r5_row),
    )
    private val nowTextIds = intArrayOf(R.id.location, R.id.temp, R.id.condition, R.id.hilo)
    private val largeTextIds by lazy {
        nowTextIds + IntArray(HOUR_SLOTS) { hourIds(it)[0] } + IntArray(HOUR_SLOTS) { hourIds(it)[2] } +
            (0 until DAY_ROWS).flatMap { listOf(rowSlots[it][0], rowSlots[it][3], rowSlots[it][4]) }
    }

    private fun hourIds(i: Int): IntArray = hourSlots[i]
    private fun dayIds(i: Int): IntArray = daySlots[i]

    private class Data(val settings: AppSettings, val location: SavedLocation?, val forecast: Forecast?)

    private suspend fun load(context: Context): Data {
        val app = context.app
        val settings = app.settings.currentSettings()
        val location = app.settings.currentLocations().firstOrNull()
        val forecast = location?.let { app.cache.read(it.id) }
        return Data(settings, location, forecast)
    }

    suspend fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val clockIds = manager.getAppWidgetIds(ComponentName(context, ClockWeatherWidget::class.java))
        val forecastIds = manager.getAppWidgetIds(ComponentName(context, ForecastWidget::class.java))
        val nowIds = manager.getAppWidgetIds(ComponentName(context, NowWidget::class.java))
        val largeIds = manager.getAppWidgetIds(ComponentName(context, LargeWidget::class.java))
        if (clockIds.isEmpty() && forecastIds.isEmpty() && nowIds.isEmpty() && largeIds.isEmpty()) return
        val data = load(context)
        for (id in nowIds) manager.updateAppWidget(id, renderNow(context, data, manager.getAppWidgetOptions(id)))
        for (id in largeIds) manager.updateAppWidget(id, renderLarge(context, data, manager.getAppWidgetOptions(id)))
        for (id in clockIds) manager.updateAppWidget(id, renderClock(context, data, manager.getAppWidgetOptions(id)))
        for (id in forecastIds) manager.updateAppWidget(id, renderForecast(context, data, manager.getAppWidgetOptions(id)))
        data.forecast?.let { scheduleRedraw(context, Live.nextChange(it)) }
    }

    /**
     * Draws the widgets again at [atSec], when their figures go out of date: the hour row, the current
     * hour, "today" and a rain countdown are worked out when a widget is drawn, and a widget keeps what
     * it was drawn with. Without this, a widget drawn at 13:55 still started its hours at 14:00 at 16:30.
     *
     * The alarm does not wake the phone. Asleep, it goes off as soon as the phone wakes, so the widgets
     * are right when someone looks at them and cost nothing while nobody does. A newer alarm replaces it.
     */
    private fun scheduleRedraw(context: Context, atSec: Long) {
        val alarms = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        // A few seconds past the change, so the new hour has begun when the widgets are drawn. A plain set()
        // may be put off by several minutes; a one-minute window keeps it on time without waking the phone.
        runCatching {
            alarms.setWindow(android.app.AlarmManager.RTC, atSec * 1000 + 5_000, 60_000, redrawIntent(context))
        }
    }

    private fun redrawIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, SystemChangeReceiver::class.java).setAction(ACTION_REDRAW),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Android 15+: the widget picker shows the widgets with the user's own place and weather.
     * The system limits how often previews may change, so this runs at most once a day.
     */
    suspend fun publishPreviews(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("preview_at", 0) < 24 * 60 * 60 * 1000L) return
        val data = load(context)
        if (data.location == null || data.forecast == null) return
        val size = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200)
        }
        val manager = AppWidgetManager.getInstance(context)
        runCatching {
            val clock = manager.setWidgetPreview(
                ComponentName(context, ClockWeatherWidget::class.java), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                renderClock(context, data, size, interactive = false),
            )
            val forecast = manager.setWidgetPreview(
                ComponentName(context, ForecastWidget::class.java), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                renderForecast(context, data, size, interactive = false),
            )
            if (clock && forecast) prefs.edit().putLong("preview_at", System.currentTimeMillis()).apply()
        }
    }

    suspend fun refreshIfStale(context: Context) {
        val data = load(context)
        // Stale means the regular refresh is overdue, by the interval the user chose.
        val staleMs = (data.settings.refreshInterval.minutes + 15) * 60_000
        if (data.location != null && (data.forecast == null || System.currentTimeMillis() - data.forecast.fetchedAt > staleMs)) {
            RefreshScheduler.refreshNow(context)
        }
    }

    /** Renders without touching storage; used by screenshot tests. */
    fun previewClock(context: Context, settings: AppSettings, location: SavedLocation, forecast: Forecast, options: Bundle) =
        renderClock(context, Data(settings, location, forecast), options, interactive = false)

    fun previewForecast(context: Context, settings: AppSettings, location: SavedLocation, forecast: Forecast, options: Bundle) =
        renderForecast(context, Data(settings, location, forecast), options, interactive = false)

    fun previewNow(context: Context, settings: AppSettings, location: SavedLocation, forecast: Forecast, options: Bundle) =
        renderNow(context, Data(settings, location, forecast), options, interactive = false)

    fun previewLarge(context: Context, settings: AppSettings, location: SavedLocation, forecast: Forecast, options: Bundle) =
        renderLarge(context, Data(settings, location, forecast), options, interactive = false)

    // ---- Rain, the same way in every widget ------------------------------------------------

    // Readable on every widget style: brighter on dark and wallpaper, darker on the light card.
    private fun rainColor(style: WidgetStyle) = if (style == WidgetStyle.LIGHT) Color.rgb(0x1A, 0x5F, 0xB4) else Color.rgb(0x9C, 0xD0, 0xFF)
    private fun rideColor(style: WidgetStyle) = if (style == WidgetStyle.LIGHT) Color.rgb(0x1B, 0x7F, 0x45) else Color.rgb(0x8F, 0xEB, 0xB0)

    /**
     * The chance of rain for an hour, from 15% up: below that a number only adds noise. Without a
     * chance in the data, a measurable amount is shown instead.
     */
    private fun hourRain(h: app.rainerr.weather.data.Hour, fmt: Format): String {
        val prob = h.precipProb ?: return if ((h.precip ?: 0.0) >= 0.1) fmt.precip(h.precip ?: 0.0) else ""
        return if (prob >= 15) "$prob%" else ""
    }

    /** The chance of rain for a day, by the same rule as the app's 14-day list ([dayChance]). */
    private fun dayRain(d: app.rainerr.weather.data.Day, fmt: Format): String {
        if (d.precipProb == null) return if ((d.precipSum ?: 0.0) >= 0.1) fmt.precip(d.precipSum ?: 0.0) else ""
        return app.rainerr.weather.ui.components.dayChance(d)?.let { "$it%" } ?: ""
    }

    /**
     * What the sky is doing in a few words. Rain that is about to start or stop matters more than the
     * current condition, so the 15-minute outlook takes its place: "Rain in 25 min", "Rain ends in 10 min".
     */
    private fun headline(f: Forecast, now: Long, code: Int): String =
        Live.nowcastSummary(f, now)
            ?.replace(" starting in about ", " in ")?.replace(" picking up again in about ", " again in ")
            ?.replace(" stopping in about ", " ends in ")?.replace(" for at least the next ", " for ")
            ?.replace(" for at least ", " for ")
            ?: Condition.label(code)

    /**
     * The big figure: measured, or how warm it feels when the widgets are set to that, then marked with a
     * small "feels like" after it, so the line under it keeps its room for the high and the low.
     */
    private fun nowTemp(settings: AppSettings, cur: app.rainerr.weather.data.Current, fmt: Format): CharSequence {
        if (!settings.widgetFeelsLike) return fmt.temp(cur.temp)
        val figure = fmt.temp(Feels.now(cur))
        return android.text.SpannableString("$figure feels like").apply {
            setSpan(android.text.style.RelativeSizeSpan(0.32f), figure.length, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * Fills the row of hours: time, icon, chance of rain, temperature. The rain line only takes
     * space when one of the shown hours is wet, so a dry day keeps the row compact.
     */
    private fun fillHours(
        views: RemoteViews, f: Forecast, now: Long, fmt: Format, zone: ZoneId, count: Int, style: WidgetStyle, feelsLike: Boolean,
    ): Boolean {
        val hours = Live.upcomingHours(f, now).drop(1).take(count)
        val anyWet = hours.any { hourRain(it, fmt).isNotEmpty() }
        for (i in 0 until HOUR_SLOTS) {
            val ids = hourIds(i)
            val hour = hours.getOrNull(i)
            views.setViewVisibility(ids[3], if (i < count) View.VISIBLE else View.GONE)
            views.setViewVisibility(ids[4], if (anyWet) View.VISIBLE else View.GONE)
            if (hour == null) {
                views.setTextViewText(ids[0], ""); views.setTextViewText(ids[2], ""); views.setTextViewText(ids[4], "")
                views.setViewVisibility(ids[1], View.INVISIBLE)
                continue
            }
            views.setViewVisibility(ids[1], View.VISIBLE)
            views.setTextViewText(ids[0], fmt.hour(hour.time, zone))
            views.setImageViewResource(ids[1], Condition.icon(hour.code, hour.isDay))
            views.setTextViewText(ids[4], hourRain(hour, fmt))
            views.setTextColor(ids[4], rainColor(style))
            views.setTextViewText(ids[2], fmt.temp(if (feelsLike) Feels.forHour(hour) else hour.temp))
        }
        return anyWet
    }

    // ---- Colours and intents ---------------------------------------------------------------

    private fun primaryColor(style: WidgetStyle) = if (style == WidgetStyle.LIGHT) Color.rgb(0x1B, 0x1F, 0x24) else Color.WHITE

    private fun applyStyle(views: RemoteViews, style: WidgetStyle, textIds: IntArray, tintIds: IntArray) {
        when (style) {
            WidgetStyle.TRANSPARENT -> Unit
            WidgetStyle.DARK -> views.setInt(R.id.root, "setBackgroundResource", R.drawable.widget_bg_dark)
            WidgetStyle.LIGHT -> views.setInt(R.id.root, "setBackgroundResource", R.drawable.widget_bg_light)
        }
        val color = primaryColor(style)
        for (id in textIds) views.setTextColor(id, color)
        for (id in tintIds) views.setInt(id, "setColorFilter", color)
    }

    private fun layoutFor(style: WidgetStyle, shadow: Int, plain: Int) = if (style == WidgetStyle.TRANSPARENT) shadow else plain

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 1,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * A tap on the time opens the phone's own clock app on its main screen, as the system clock widgets
     * do. "Show alarms" alone opens whichever app claims alarms, often a third-party alarm app or a
     * chooser; the clock app is the one that claims it as the default, else the built-in one.
     */
    private fun openClock(context: Context): PendingIntent {
        val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        val target = clockPackage(context)?.let { context.packageManager.getLaunchIntentForPackage(it) }
            ?: alarms.takeIf { it.resolveActivity(context.packageManager) != null }
            ?: return openApp(context)
        target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 2, target, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** The clock app: the default for alarms when one is set, else the built-in app that handles alarms. */
    internal fun clockPackage(context: Context): String? {
        val pm = context.packageManager
        val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        // With no default set, this resolves to the system's chooser ("android"), which is no clock.
        pm.resolveActivity(alarms, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            ?.takeIf { it != "android" && pm.getLaunchIntentForPackage(it) != null }
            ?.let { return it }
        val all = pm.queryIntentActivities(alarms, 0).map { it.activityInfo }
        val builtIn = all.firstOrNull { (it.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 }
        return (builtIn ?: all.firstOrNull())?.packageName?.takeIf { pm.getLaunchIntentForPackage(it) != null }
    }

    private fun refreshIntent(context: Context, cls: Class<*>): PendingIntent = PendingIntent.getBroadcast(
        context, cls.name.hashCode(),
        Intent(context, cls).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Returns (width, height) in dp for the widget's current portrait size. */
    private fun size(options: Bundle): Pair<Int, Int> {
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
        return w to h
    }

    // ---- Clock + weather -------------------------------------------------------------------

    private fun renderClock(context: Context, data: Data, options: Bundle, interactive: Boolean = true): RemoteViews {
        val style = data.settings.widgetStyle
        val views = RemoteViews(
            context.packageName,
            layoutFor(style, R.layout.widget_clock_weather_shadow, R.layout.widget_clock_weather_plain),
        )
        applyStyle(views, style, clockTextIds, intArrayOf(R.id.refresh, R.id.loc_icon))
        views.setContentDescription(R.id.refresh, context.getString(R.string.widget_refresh))

        val (w, h) = size(options)
        views.setTextViewTextSize(R.id.clock, android.util.TypedValue.COMPLEX_UNIT_SP, if (w < 240) 44f else 54f)
        views.setViewVisibility(R.id.hourly, if (h >= 150) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.footer, if (h >= 230) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.hilo, if (h >= 130) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.condition, if (w >= 200) View.VISIBLE else View.GONE)

        if (interactive) {
            // The whole widget opens the weather, the footer and the gaps included; only the time opens
            // the clock and the refresh icon refreshes.
            views.setOnClickPendingIntent(R.id.root, openApp(context))
            views.setOnClickPendingIntent(R.id.clock_area, openClock(context))
            views.setOnClickPendingIntent(R.id.weather_area, openApp(context))
            views.setOnClickPendingIntent(R.id.hourly, openApp(context))
            views.setOnClickPendingIntent(R.id.refresh, refreshIntent(context, ClockWeatherWidget::class.java))
        }

        val f = data.forecast
        val loc = data.location
        if (f == null || loc == null) {
            views.setTextViewText(R.id.temp, "--°")
            views.setTextViewText(R.id.condition, context.getString(R.string.widget_tap_to_load))
            views.setTextViewText(R.id.location, loc?.name ?: "Rainerr")
            views.setTextViewText(R.id.hilo, "")
            views.setTextViewText(R.id.updated, "")
            views.setImageViewResource(R.id.icon, CoreR.drawable.ic_w_partly_day)
            views.setViewVisibility(R.id.hourly, View.GONE)
            return views
        }

        val fmt = Format(data.settings, DateFormat.is24HourFormat(context))
        val zone = Live.zone(f)
        val now = Live.nowSec()
        val cur = Live.current(f, now)
        val today = Live.today(f, now)

        views.setImageViewResource(R.id.icon, Condition.icon(cur.code, cur.isDay))
        views.setTextViewText(R.id.temp, nowTemp(data.settings, cur, fmt))
        views.setTextViewText(R.id.condition, headline(f, now, cur.code))
        views.setTextViewText(R.id.location, loc.name)
        views.setViewVisibility(R.id.loc_icon, if (loc.isDevice) View.VISIBLE else View.GONE)
        // High and low, then what matters for going out: a good riding day or the expected amount.
        val outlook = today?.let { d ->
            when {
                data.settings.ridingTag && Riding.day(d, data.settings.riding).level == Riding.Level.GOOD -> "  ·  Ride"
                (d.precipSum ?: 0.0) >= 0.1 -> "  ·  ${fmt.precip(d.precipSum ?: 0.0)}"
                else -> ""
            }
        }.orEmpty()
        views.setTextViewText(R.id.hilo, today?.let { "H ${fmt.temp(it.max)}  L ${fmt.temp(it.min)}$outlook" } ?: "")

        // As many hours as fit side by side without wide gaps: about 44 dp for each.
        val rainLine = fillHours(views, f, now, fmt, zone, ((w - 28) / 44).coerceIn(4, HOUR_SLOTS), style, data.settings.widgetFeelsLike)
        // The rain line needs about 14 dp. On a low widget it comes out of the margins and the big
        // figures, so the hours, their temperatures and the high and low all stay on.
        if (rainLine && h < 230) {
            val d = context.resources.displayMetrics.density
            views.setViewPadding(R.id.root, (14 * d).toInt(), (5 * d).toInt(), (14 * d).toInt(), (5 * d).toInt())
            views.setTextViewTextSize(R.id.clock, android.util.TypedValue.COMPLEX_UNIT_SP, 44f)
            views.setTextViewTextSize(R.id.temp, android.util.TypedValue.COMPLEX_UNIT_SP, 30f)
        }

        val stale = System.currentTimeMillis() - f.fetchedAt > STALE_MS
        val updated = fmt.clock(f.fetchedAt / 1000, ZoneId.systemDefault())
        views.setTextViewText(R.id.updated, (if (stale) "Not updated since " else "Updated ") + updated)
        return views
    }

    // ---- Forecast --------------------------------------------------------------------------

    private fun renderForecast(context: Context, data: Data, options: Bundle, interactive: Boolean = true): RemoteViews {
        val style = data.settings.widgetStyle
        val views = RemoteViews(
            context.packageName,
            layoutFor(style, R.layout.widget_forecast_shadow, R.layout.widget_forecast_plain),
        )
        applyStyle(views, style, forecastTextIds, intArrayOf(R.id.refresh))
        views.setContentDescription(R.id.refresh, context.getString(R.string.widget_refresh))
        if (interactive) {
            views.setOnClickPendingIntent(R.id.root, openApp(context))
            views.setOnClickPendingIntent(R.id.refresh, refreshIntent(context, ForecastWidget::class.java))
        }

        val (w, h) = size(options)
        views.setViewVisibility(R.id.days, if (h >= 100) View.VISIBLE else View.GONE)
        // As many days as fit side by side without wide gaps: about 50 dp for each.
        val dayCount = ((w - 28) / 50).coerceIn(4, DAY_SLOTS)

        val f = data.forecast
        val loc = data.location
        if (f == null || loc == null) {
            views.setTextViewText(R.id.temp, "--°")
            views.setTextViewText(R.id.location, loc?.name ?: "Rainerr")
            views.setTextViewText(R.id.condition, context.getString(R.string.widget_tap_to_load))
            views.setViewVisibility(R.id.days, View.GONE)
            return views
        }
        val fmt = Format(data.settings, DateFormat.is24HourFormat(context))
        val zone = Live.zone(f)
        val now = Live.nowSec()
        val cur = Live.current(f, now)
        val days = Live.days(f, now)
        val today = days.firstOrNull()

        views.setImageViewResource(R.id.icon, Condition.icon(cur.code, cur.isDay))
        views.setTextViewText(R.id.temp, nowTemp(data.settings, cur, fmt))
        views.setTextViewText(R.id.location, loc.name)
        views.setTextViewText(
            R.id.condition,
            headline(f, now, cur.code) + (today?.let { "  ·  H ${fmt.temp(it.max)}  L ${fmt.temp(it.min)}" } ?: ""),
        )
        for (i in 0 until DAY_SLOTS) {
            val ids = dayIds(i)
            val day = if (i < dayCount) days.getOrNull(i) else null
            views.setViewVisibility(ids[5], if (i < dayCount) View.VISIBLE else View.GONE)
            if (day == null) {
                for (id in listOf(ids[0], ids[2], ids[3], ids[4])) views.setTextViewText(id, "")
                views.setViewVisibility(ids[1], View.INVISIBLE)
                continue
            }
            views.setViewVisibility(ids[1], View.VISIBLE)
            views.setTextViewText(ids[0], if (i == 0) "Today" else fmt.weekdayShort(day.date, zone))
            views.setImageViewResource(ids[1], Condition.icon(day.code, true))
            views.setTextViewText(ids[2], fmt.temp(day.max))
            views.setTextViewText(ids[3], fmt.temp(day.min))
            // Under the icon: the chance of rain on a wet day, otherwise the riding mark on a good one.
            val rain = dayRain(day, fmt)
            val ride = rain.isEmpty() && data.settings.ridingTag && Riding.day(day, data.settings.riding).level == Riding.Level.GOOD
            views.setTextViewText(ids[4], if (ride) "Ride" else rain)
            views.setTextColor(ids[4], if (ride) rideColor(style) else rainColor(style))
        }
        return views
    }

    // ---- Now (small) -----------------------------------------------------------------------

    private fun renderNow(context: Context, data: Data, options: Bundle, interactive: Boolean = true): RemoteViews {
        val style = data.settings.widgetStyle
        val views = RemoteViews(context.packageName, layoutFor(style, R.layout.widget_now_shadow, R.layout.widget_now_plain))
        applyStyle(views, style, nowTextIds, intArrayOf(R.id.loc_icon))
        if (interactive) views.setOnClickPendingIntent(R.id.root, openApp(context))
        val (_, h) = size(options)
        views.setViewVisibility(R.id.hilo, if (h >= 120) View.VISIBLE else View.GONE)

        val f = data.forecast
        val loc = data.location
        if (f == null || loc == null) {
            views.setTextViewText(R.id.temp, "--°")
            views.setTextViewText(R.id.location, loc?.name ?: "Rainerr")
            views.setTextViewText(R.id.condition, context.getString(R.string.widget_tap_to_load))
            views.setTextViewText(R.id.hilo, "")
            views.setViewVisibility(R.id.loc_icon, View.GONE)
            return views
        }
        val fmt = Format(data.settings, DateFormat.is24HourFormat(context))
        val now = Live.nowSec()
        val cur = Live.current(f, now)
        val today = Live.today(f, now)
        views.setTextViewText(R.id.location, loc.name)
        views.setViewVisibility(R.id.loc_icon, if (loc.isDevice) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.temp, nowTemp(data.settings, cur, fmt))
        views.setImageViewResource(R.id.icon, Condition.icon(cur.code, cur.isDay))
        views.setTextViewText(R.id.condition, headline(f, now, cur.code))
        views.setTextViewText(R.id.hilo, today?.let { "H ${fmt.temp(it.max)}  L ${fmt.temp(it.min)}" } ?: "")
        return views
    }

    // ---- Large -----------------------------------------------------------------------------

    private fun renderLarge(context: Context, data: Data, options: Bundle, interactive: Boolean = true): RemoteViews {
        val style = data.settings.widgetStyle
        val views = RemoteViews(context.packageName, layoutFor(style, R.layout.widget_large_shadow, R.layout.widget_large_plain))
        applyStyle(views, style, largeTextIds, intArrayOf(R.id.loc_icon))
        if (interactive) views.setOnClickPendingIntent(R.id.root, openApp(context))
        val (w, h) = size(options)
        // Hours need about 190 dp of height together with the header; each day row about 30 dp more.
        views.setViewVisibility(R.id.hourly, if (h >= 170) View.VISIBLE else View.GONE)
        val rowCount = ((h - 200) / 30).coerceIn(0, DAY_ROWS)
        views.setViewVisibility(R.id.days, if (rowCount > 0) View.VISIBLE else View.GONE)

        val f = data.forecast
        val loc = data.location
        if (f == null || loc == null) {
            views.setTextViewText(R.id.temp, "--°")
            views.setTextViewText(R.id.location, loc?.name ?: "Rainerr")
            views.setTextViewText(R.id.condition, context.getString(R.string.widget_tap_to_load))
            views.setTextViewText(R.id.hilo, "")
            views.setViewVisibility(R.id.loc_icon, View.GONE)
            views.setViewVisibility(R.id.hourly, View.GONE)
            views.setViewVisibility(R.id.days, View.GONE)
            return views
        }
        val fmt = Format(data.settings, DateFormat.is24HourFormat(context))
        val zone = Live.zone(f)
        val now = Live.nowSec()
        val cur = Live.current(f, now)
        val days = Live.days(f, now)
        val today = days.firstOrNull()
        views.setTextViewText(R.id.location, loc.name)
        views.setViewVisibility(R.id.loc_icon, if (loc.isDevice) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.temp, nowTemp(data.settings, cur, fmt))
        views.setImageViewResource(R.id.icon, Condition.icon(cur.code, cur.isDay))
        views.setTextViewText(R.id.condition, headline(f, now, cur.code))
        views.setTextViewText(R.id.hilo, today?.let { "H ${fmt.temp(it.max)}  L ${fmt.temp(it.min)}" } ?: "")
        fillHours(views, f, now, fmt, zone, ((w - 32) / 44).coerceIn(4, HOUR_SLOTS), style, data.settings.widgetFeelsLike)
        for (i in 0 until DAY_ROWS) {
            val ids = rowSlots[i]
            val day = if (i < rowCount) days.getOrNull(i) else null
            views.setViewVisibility(ids[5], if (day != null) View.VISIBLE else View.GONE)
            if (day == null) continue
            views.setTextViewText(ids[0], if (i == 0) "Today" else fmt.weekdayShort(day.date, zone))
            views.setImageViewResource(ids[1], Condition.icon(day.code, true))
            views.setTextViewText(ids[2], dayRain(day, fmt))
            views.setTextColor(ids[2], rainColor(style))
            views.setTextViewText(ids[3], fmt.temp(day.min))
            views.setTextViewText(ids[4], fmt.temp(day.max))
        }
        return views
    }
}
