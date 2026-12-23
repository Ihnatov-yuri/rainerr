package app.rainerr.weather.screenshots

import android.appwidget.AppWidgetManager
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.ui.components.ConsensusCard
import app.rainerr.weather.ui.components.DailyCard
import app.rainerr.weather.domain.DetailTile
import app.rainerr.weather.ui.components.DetailsGrid
import app.rainerr.weather.ui.components.LocalLook
import app.rainerr.weather.ui.components.Look
import androidx.compose.runtime.CompositionLocalProvider
import app.rainerr.weather.ui.components.SunMoonCard
import app.rainerr.weather.ui.components.RadarCanvas
import app.rainerr.weather.ui.components.radarTilesAround
import app.rainerr.weather.data.Radar
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import app.rainerr.weather.Fixtures
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.data.WidgetStyle
import app.rainerr.weather.ui.Page
import app.rainerr.weather.ui.UiState
import app.rainerr.weather.ui.screens.HomeScreen
import app.rainerr.weather.ui.screens.SettingsScreen
import app.rainerr.weather.ui.theme.RainerrTheme
import app.rainerr.weather.widget.Widgets
import org.junit.Rule
import org.junit.Test

class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6,
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 1.0,
    )

    /** The clouds are normally worked out in the background; here they have to be there for the first frame. */
    @org.junit.Before
    fun prepareClouds() = app.rainerr.weather.ui.components.CloudTexture.prepare()

    private val paris = SavedLocation("paris", "Paris", "Île-de-France, France", 48.8534, 2.3488, isDevice = true)

    private fun state(settings: AppSettings = AppSettings(animatedBackground = false)) = UiState(
        loaded = true, settings = settings,
        pages = listOf(Page(paris, Fixtures.forecast(), refreshing = false, error = null)),
    )

    @Test
    fun home() = paparazzi.snapshot {
        RainerrTheme {
            HomeScreen(state(), null, {}, {}, {}, {}, {}, {})
        }
    }

    @Test
    fun lowerCards() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val zone = Live.zone(f)
        val cur = Live.current(f)
        val today = Live.today(f)
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF2F4764), ComposeColor(0xFF627893))))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CompositionLocalProvider(LocalLook provides Look(animated = false)) { DetailsGrid(f, cur, today, fmt, Live.days(f).getOrNull(1)) }
                    SunMoonCard(f, today, paris.lat, paris.lon, fmt, zone)
                    ConsensusCard(f, fmt, zone, Live.todayEpochDay(f))
                }
            }
        }
    }

    @Test
    fun radarMap() {
        val (cx, cy) = Radar.worldPx(paris.lat, paris.lon)
        val tiles = radarTilesAround(cx, cy)
        val (base, radar) = kotlinx.coroutines.runBlocking {
            val frame = Radar.frames().last()
            tiles.mapNotNull { t -> Radar.baseTile(paparazzi.context, t.first, t.second)?.let { t to it } }.toMap() to
                tiles.mapNotNull { t -> Radar.radarTile(frame, t.first, t.second)?.let { t to it } }.toMap()
        }
        paparazzi.snapshot {
            Box(Modifier.fillMaxSize().background(ComposeColor(0xFF1E2228))) {
                RadarCanvas(cx, cy, tiles, base, { x, y -> radar[x to y] }, Modifier.fillMaxSize())
            }
        }
    }

    @Test
    fun dailyCard() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1C64CF), ComposeColor(0xFF58AEEB))))) {
                Column(Modifier.padding(16.dp)) {
                    DailyCard(Live.days(f), fmt, Live.zone(f), Live.todayEpochDay(f), Live.current(f).temp)
                }
            }
        }
    }

    @Test
    fun dayDetails() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val zone = Live.zone(f)
        val day = Live.days(f)[1]
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1C64CF), ComposeColor(0xFF58AEEB))))) {
                Column(Modifier.padding(32.dp)) {
                    app.rainerr.weather.ui.components.DayDetails(
                        day, fmt, zone, hours = f.hourly.filter { it.time >= day.date && it.time < day.date + 86_400 },
                    )
                }
            }
        }
    }

    /** An opened day in Feels like, with a finger on the chart just before noon. */
    @Test
    fun dayChartSlider() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val zone = Live.zone(f)
        val day = Live.days(f)[1]
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1C64CF), ComposeColor(0xFF58AEEB))))) {
                Column(Modifier.padding(32.dp)) {
                    app.rainerr.weather.ui.components.DayDetails(
                        day, fmt, zone, hours = f.hourly.filter { it.time >= day.date && it.time < day.date + 86_400 },
                        feelsLike = true, previewTouch = 0.47f,
                    )
                }
            }
        }
    }

    /**
     * Rain in the last two blocks of the day with the phone's text set large: the two amounts must not print
     * over each other.
     */
    @Test
    fun dayChartLateRain() {
        paparazzi.unsafeUpdateConfig(DeviceConfig.PIXEL_6.copy(fontScale = 1.3f))
        paparazzi.snapshot { lateRainDay() }
    }

    @androidx.compose.runtime.Composable
    private fun lateRainDay() {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val zone = Live.zone(f)
        val day = Live.days(f)[1]
        val hours = f.hourly.filter { it.time >= day.date && it.time < day.date + 86_400 }.map { h ->
            val hour = java.time.Instant.ofEpochSecond(h.time).atZone(zone).hour
            h.copy(precip = when (hour) { 19, 20 -> 0.1; 21 -> 0.4; 22 -> 0.9; 23 -> 1.1; else -> 0.0 }, precipProb = if (hour >= 19) 60 else 5)
        }
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1C64CF), ComposeColor(0xFF58AEEB))))) {
                Column(Modifier.padding(32.dp)) {
                    app.rainerr.weather.ui.components.DayDetails(day, fmt, zone, hours = hours)
                }
            }
        }
    }

    /** The same with the largest common font size, so nothing in the facts gets cut off. */
    @Test
    fun dayDetailsLargeText() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = false)
        val zone = Live.zone(f)
        val day = Live.days(f)[1]
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fontScale = 1.3f)
        ) {
            RainerrTheme {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1C64CF), ComposeColor(0xFF58AEEB))))) {
                    Column(Modifier.padding(32.dp)) {
                        app.rainerr.weather.ui.components.DayDetails(
                            day, fmt, zone, hours = f.hourly.filter { it.time >= day.date && it.time < day.date + 86_400 },
                        )
                    }
                }
            }
        }
    }

    /** The hourly card with the feels-like curve on, and the sun and moon card. */
    @Test
    fun feelsLikeAndMoon() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val zone = Live.zone(f)
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1C64CF), ComposeColor(0xFF58AEEB))))) {
                Column(Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    app.rainerr.weather.ui.components.HourlyCard(
                        Live.upcomingHours(f).take(25), fmt, zone, null, feelsLike = true, onToggleFeelsLike = {},
                    )
                    SunMoonCard(f, Live.today(f), paris.lat, paris.lon, fmt, zone)
                }
            }
        }
    }

    @Test
    fun onboarding() = paparazzi.snapshot {
        RainerrTheme { HomeScreen(UiState(loaded = true), null, {}, {}, {}, {}, {}, {}) }
    }

    @Test
    fun locations() = paparazzi.snapshot {
        val oslo = SavedLocation("oslo", "Oslo", "Oslo, Norway", 59.91, 10.75)
        val pages = state().pages + Page(oslo, null, refreshing = false, error = "No internet connection")
        RainerrTheme {
            app.rainerr.weather.ui.screens.LocationsScreen(
                state().copy(pages = pages), app.rainerr.weather.ui.SearchState.Idle, false, {}, {}, {}, {}, {}, {}, {},
            )
        }
    }

    @Test
    fun homeScrolledDays() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val hours = Live.upcomingHours(f).take(25)
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF4F6788), ComposeColor(0xFF7088A6))))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    app.rainerr.weather.ui.components.NowcastCard(f, fmt, Live.zone(f))
                    app.rainerr.weather.ui.components.HourlyCard(
                        hours, fmt, Live.zone(f), app.rainerr.weather.ui.components.hourlySummary(hours, fmt),
                    )
                    DailyCard(Live.days(f).take(4), fmt, Live.zone(f), Live.todayEpochDay(f), Live.current(f).temp)
                }
            }
        }
    }

    /** The large detail tiles at night, one of them with its explanation open and no stars between the words. */
    @Test
    fun detailTiles() = paparazzi.snapshot { TilesAtNight(DetailTile.RAIN) }

    /** An odd number ends in a row of three. A held tile offers to hide it, and to bring back the hidden one. */
    @Test
    fun detailTilesHeld() = paparazzi.snapshot { TilesAtNight(DetailTile.WIND, held = true, hidden = setOf("UV")) }

    @androidx.compose.runtime.Composable
    private fun TilesAtNight(open: DetailTile, held: Boolean = false, hidden: Set<String> = emptySet()) {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        val look = Look(largeTiles = true, animated = false)
        RainerrTheme {
            app.rainerr.weather.ui.components.SkyBackground(
                app.rainerr.weather.domain.Sky.CLEAR, isDay = false, animate = false, floor = { 400f }, startAt = 40f,
            )
            CompositionLocalProvider(LocalLook provides look) {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 150.dp)) {
                    DetailsGrid(
                        f, Live.current(f), Live.today(f), fmt, Live.days(f).getOrNull(1), Live.upcomingHours(f).take(8),
                        openTile = open, openHeld = held, hidden = hidden, onHide = { _, _ -> },
                    )
                }
            }
        }
    }

    /** Every sky by day (top) and by night, with the first card starting halfway down. */
    @Test
    fun skies() = paparazzi.snapshot {
        RainerrTheme {
            Column(Modifier.fillMaxSize()) {
                for (day in listOf(true, false)) for (row in app.rainerr.weather.domain.Sky.entries.chunked(5)) {
                    androidx.compose.foundation.layout.Row(Modifier.weight(1f)) {
                        for (sky in row) Box(Modifier.weight(1f)) {
                            app.rainerr.weather.ui.components.SkyBackground(sky, day, animate = false, floor = { 330f }, startAt = 40f)
                        }
                    }
                }
            }
        }
    }

    /** Models that agree on the temperature and differ about the rain, closed and with the table open. */
    @Test
    fun modelAgreement() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(ComposeColor(0xFF2F4764)).padding(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ConsensusCard(f, fmt, Live.zone(f), Live.todayEpochDay(f))
                    ConsensusCard(f, fmt, Live.zone(f), Live.todayEpochDay(f), startOpen = true)
                }
            }
        }
    }

    @Test
    fun ridingTag() = paparazzi.snapshot {
        val f = Fixtures.forecast()
        val fmt = Format(AppSettings(), is24h = true)
        // A mild spell: the recorded November data has no good riding day.
        val days = Live.days(f).take(5).mapIndexed { i, d ->
            if (i in 1..2) d.copy(code = 1, max = 19.0 + i, min = 9.0, precipSum = 0.1 * (i - 1), precipProb = 5, windMax = 12.0) else d
        }
        val hours = Live.upcomingHours(f).take(8).map { it.copy(temp = 17.0, code = 1, isDay = true, precip = 0.0, precipProb = 0) }
        RainerrTheme {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ComposeColor(0xFF1859BC), ComposeColor(0xFF3F8FD6))))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DailyCard(days, fmt, Live.zone(f), Live.todayEpochDay(f), Live.current(f).temp)
                    CompositionLocalProvider(LocalLook provides Look(animated = false)) { DetailsGrid(f, Live.current(f), days[1], fmt, days[2], hours) }
                }
            }
        }
    }

    @Test
    fun settings() = paparazzi.snapshot {
        RainerrTheme { SettingsScreen(AppSettings(), {}, {}, {}, {}, {}) }
    }

    /** The existing widgets on a wet day, large enough to judge the rain line. */
    @Test
    fun widgetsRain() = widgetSheet(1250) { context, column, add ->
        val f = Fixtures.forecast()
        val big = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200)
        }
        add(Widgets.previewClock(context, AppSettings(widgetStyle = WidgetStyle.DARK), paris, f, big).apply(context, column), 200)
        add(Widgets.previewForecast(context, AppSettings(widgetStyle = WidgetStyle.DARK), paris, f, big).apply(context, column), 170)
    }

    /** The small and the large widget. */
    @Test
    fun widgetsNew() = widgetSheet(1750) { context, column, add ->
        val f = Fixtures.forecast()
        val d = context.resources.displayMetrics.density
        val tall = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 400)
        }
        add(Widgets.previewLarge(context, AppSettings(widgetStyle = WidgetStyle.DARK), paris, f, tall).apply(context, column), 400)
        val square = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 170); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 170)
        }
        val pair = android.widget.LinearLayout(context)
        for (style in listOf(WidgetStyle.DARK, WidgetStyle.TRANSPARENT)) {
            pair.addView(
                Widgets.previewNow(context, AppSettings(widgetStyle = style), paris, f, square).apply(context, pair),
                android.widget.LinearLayout.LayoutParams((170 * d).toInt(), (170 * d).toInt()).apply { marginEnd = (12 * d).toInt() },
            )
        }
        add(pair, 170)
    }

    /** The widgets set to show how warm it feels. */
    @Test
    fun widgetsFeelsLike() = widgetSheet(2200) { context, column, add ->
        val f = Fixtures.forecast()
        val big = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200)
        }
        val s = AppSettings(widgetStyle = WidgetStyle.DARK, widgetFeelsLike = true)
        add(Widgets.previewClock(context, s, paris, f, big).apply(context, column), 200)
        add(Widgets.previewForecast(context, s, paris, f, big).apply(context, column), 170)
        val tall = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 260)
        }
        add(Widgets.previewLarge(context, s, paris, f, tall).apply(context, column), 260)
        val square = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 170); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 170)
        }
        val d = context.resources.displayMetrics.density
        val pair = android.widget.LinearLayout(context)
        for (style in listOf(WidgetStyle.DARK, WidgetStyle.TRANSPARENT)) {
            pair.addView(
                Widgets.previewNow(context, s.copy(widgetStyle = style), paris, f, square).apply(context, pair),
                android.widget.LinearLayout.LayoutParams((170 * d).toInt(), (170 * d).toInt()).apply { marginEnd = (12 * d).toInt() },
            )
        }
        add(pair, 170)
    }

    private fun widgetSheet(
        heightPx: Int, fill: (android.content.Context, android.widget.LinearLayout, (android.view.View, Int) -> Unit) -> Unit,
    ) {
        val context = paparazzi.context
        val root = FrameLayout(context).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(0x5B, 0x86, 0xC5), Color.rgb(0xE0, 0x9F, 0x7D)),
            )
        }
        val column = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.VERTICAL }
        root.addView(column)
        val d = context.resources.displayMetrics.density
        fill(context, column) { view, hDp ->
            column.addView(view, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (hDp * d).toInt()).apply {
                setMargins((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), 0)
            })
        }
        paparazzi.unsafeUpdateConfig(DeviceConfig.PIXEL_6.copy(screenHeight = heightPx))
        paparazzi.snapshot(root)
    }

    @Test
    fun widgets() {
        val context = paparazzi.context
        val root = FrameLayout(context).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(0x5B, 0x86, 0xC5), Color.rgb(0xE0, 0x9F, 0x7D)),
            )
        }
        val column = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.VERTICAL }
        root.addView(column)
        val f = Fixtures.forecast()
        val big = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200)
        }
        val small = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
        }
        val d = context.resources.displayMetrics.density
        fun add(view: android.view.View, hDp: Int) {
            column.addView(view, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (hDp * d).toInt()).apply {
                setMargins((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), 0)
            })
        }
        for (style in WidgetStyle.entries) {
            val s = AppSettings(widgetStyle = style)
            add(Widgets.previewClock(context, s, paris, f, big).apply(context, column), 200)
        }
        add(Widgets.previewClock(context, AppSettings(), paris, f, small).apply(context, column), 110)
        add(Widgets.previewForecast(context, AppSettings(widgetStyle = WidgetStyle.DARK), paris, f, big).apply(context, column), 170)
        paparazzi.unsafeUpdateConfig(DeviceConfig.PIXEL_6.copy(screenHeight = 3000))
        paparazzi.snapshot(root)
    }
}
