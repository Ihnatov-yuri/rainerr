package app.rainerr.weather.ui.screens

import android.os.Build
import android.text.format.DateFormat
import app.rainerr.weather.data.CardStyle
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.rainerr.weather.R
import app.rainerr.weather.core.R as CoreR
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Sky
import app.rainerr.weather.ui.Page
import app.rainerr.weather.ui.UiState
import app.rainerr.weather.ui.UpdateState
import app.rainerr.weather.ui.components.Attribution
import app.rainerr.weather.ui.components.ConsensusCard
import app.rainerr.weather.ui.components.DailyCard
import app.rainerr.weather.ui.components.DetailsGrid
import app.rainerr.weather.ui.components.LocalLook
import app.rainerr.weather.ui.components.LocalSkyPause
import app.rainerr.weather.ui.components.LocalSkyCopy
import app.rainerr.weather.ui.components.rememberSkyCopy
import app.rainerr.weather.ui.components.Look
import app.rainerr.weather.data.TileSize
import app.rainerr.weather.data.ForecastCard
import app.rainerr.weather.data.ForecastCards
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import app.rainerr.weather.ui.components.Hero
import app.rainerr.weather.ui.components.HourlyCard
import app.rainerr.weather.ui.components.NowcastCard
import app.rainerr.weather.ui.components.RadarCard
import app.rainerr.weather.ui.components.SkyBackground
import app.rainerr.weather.ui.components.SunMoonCard
import app.rainerr.weather.ui.components.UpdateBanner
import app.rainerr.weather.ui.components.WhatsNewCard
import app.rainerr.weather.update.Changelog
import app.rainerr.weather.ui.components.hasConsensus
import app.rainerr.weather.ui.components.hourlySummary
import app.rainerr.weather.ui.components.showsBanner
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import app.rainerr.weather.ui.theme.skyColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Height of the floating top bar below the status bar; page content starts underneath it. */
private val TopBarHeight = 72.dp

/** Cards never grow wider than this, so tablets and landscape keep a readable column. */
private val MaxContentWidth = 640.dp

@Composable
fun HomeScreen(
    state: UiState,
    focusId: String?,
    onFocusConsumed: () -> Unit,
    onOpenLocations: () -> Unit,
    onSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: (String) -> Unit,
    onUseMyLocation: () -> Unit,
    update: UpdateState = UpdateState.Idle,
    onUpdate: () -> Unit = {},
    /** Opens the ride planner, starting from the location on screen. */
    onPlanRide: (app.rainerr.weather.data.SavedLocation) -> Unit = {},
    /** Shows or hides the feels-like curve in the hourly forecast. */
    onToggleFeelsLike: () -> Unit = {},
    /** Hides a detail tile, by its name in the settings, or brings it back. */
    onHideTile: (String, Boolean) -> Unit = { _, _ -> },
    /** What the installed version changed, shown once after an update. */
    whatsNew: Changelog.Entry? = null,
    onDismissWhatsNew: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    if (state.pages.isEmpty()) {
        Onboarding(locating = state.locating, onUseMyLocation = onUseMyLocation, onSearch = onSearch)
        return
    }
    val pager = rememberPagerState(pageCount = { state.pages.size })
    LaunchedEffect(focusId, state.pages.size) {
        val target = state.pages.indexOfFirst { it.location.id == focusId }
        if (target >= 0) {
            pager.scrollToPage(target)
            onFocusConsumed()
        }
    }
    val page = state.pages.getOrNull(pager.currentPage) ?: state.pages.first()
    val cur = page.forecast?.let { Live.current(it) }
    // The sky follows the current weather.
    val sky = cur?.let { Condition.sky(it.code) } ?: Sky.CLOUDY
    val strength = cur?.let { Condition.strength(it.code) } ?: 1f
    val raining = sky in setOf(Sky.DRIZZLE, Sky.RAIN, Sky.SLEET, Sky.THUNDER)
    val look = Look(
        veil = Color(state.settings.cardStyle.veil),
        raindrops = state.settings.raindropsOnCards && raining,
        largeTiles = state.settings.tileSize == TileSize.LARGE,
        wetness = (if (sky == Sky.DRIZZLE) 0.6f else 1f) * strength,
        animated = state.settings.animatedBackground,
    ).let { base ->
        val (skyTop, skyBottom) = skyColors(sky, cur?.isDay ?: true)
        base.copy(
            skyTop = skyTop, skyBottom = skyBottom,
            // Frost goes with drops that show the sky sharp (Android 13); a solid card would hide it.
            frost = base.raindrops && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                state.settings.cardStyle != CardStyle.SOLID,
        )
    }
    val isDay = cur?.isDay ?: true
    // The drops on the cards look through this copy of the sky.
    val skyCopy = rememberSkyCopy()
    val frosted = look.frost
    // Ticks once a minute, and when the app returns, so "updated x min ago" and the "now" hour stay correct.
    var minute by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); minute = System.currentTimeMillis() } }
    LifecycleResumeEffect(Unit) {
        minute = System.currentTimeMillis()
        onPauseOrDispose { }
    }
    // Which pages are scrolled away from the top: the top bar then gets a solid backdrop.
    val scrolled = remember { mutableStateMapOf<String, Boolean>() }
    // Top edge of the first card of the page in view: rain lands there instead of falling through the cards.
    val rainFloor = remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val skyPause = remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        SkyBackground(
            sky = sky, isDay = isDay, animate = state.settings.animatedBackground && !skyPause.value,
            strength = strength,
            // Behind frosted cards the rain may fall all the way down: the frost blurs it, and the drops
            // on the cards show it sharp. Without frost it stops at the first card, clear of the text.
            floor = { if (frosted) Float.MAX_VALUE else rainFloor.floatValue },
            copy = skyCopy,
        )
        val sides = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        HorizontalPager(
            pager, Modifier.fillMaxSize().then(sides), beyondViewportPageCount = 1,
            key = { state.pages.getOrNull(it)?.location?.id ?: it },
        ) { index ->
            val p = state.pages.getOrNull(index) ?: return@HorizontalPager
            // Water beads only move on the page in view; the neighbouring page keeps them still.
            val pageLook = if (index == pager.currentPage) look else look.copy(animated = false)
            CompositionLocalProvider(LocalLook provides pageLook, LocalSkyPause provides skyPause, LocalSkyCopy provides skyCopy) {
                PageContent(
                    p, state, minute, onRefresh, update, onUpdate, onToggleFeelsLike = onToggleFeelsLike, onHideTile = onHideTile,
                    whatsNew = whatsNew, onDismissWhatsNew = onDismissWhatsNew, onOpenAbout = onOpenAbout,
                    onFirstCardTop = { if (index == pager.currentPage) rainFloor.floatValue = it },
                    isCurrent = index == pager.currentPage,
                ) { scrolled[p.location.id] = it }
            }
        }
        TopBar(
            page, state.pages.size, pager.currentPage, minute,
            backdrop = skyColors(sky, isDay).first, solid = { scrolled[page.location.id] == true },
            onLocations = onOpenLocations, onSettings = onOpenSettings, onRide = { onPlanRide(page.location) },
        )
    }
}

@Composable
private fun TopBar(
    page: Page, count: Int, current: Int, now: Long, backdrop: Color, solid: () -> Boolean,
    onLocations: () -> Unit, onSettings: () -> Unit, onRide: () -> Unit,
) {
    // Transparent over the hero; opaque once cards scroll underneath, so text never overlaps text.
    // Read here, not by the caller, so crossing the threshold recomposes the bar alone.
    val fill by animateColorAsState(if (solid()) backdrop else Color.Transparent, label = "topBar")
    val sub = when {
        page.refreshing -> "Updating…"
        page.forecast != null && page.error != null -> "Update failed · last updated ${Format.age(page.forecast.fetchedAt, now)}"
        page.forecast != null -> Format.ago(page.forecast.fetchedAt, now)
        else -> page.location.region
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(fill)
            .background(Brush.verticalGradient(listOf(Color(0x33000000), Color.Transparent)))
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onLocations) { Icon(Icons.Filled.Menu, "Locations", tint = Color.White) }
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Choose location", role = Role.Button, onClick = onLocations)
                .padding(vertical = 2.dp)
                .clearAndSetSemantics {
                    contentDescription = listOf(page.location.name, sub, if (count > 1) "Location ${current + 1} of $count" else "")
                        .filter { it.isNotBlank() }.joinToString(", ")
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page.location.isDevice) {
                    Icon(Icons.Filled.LocationOn, null, tint = Color.White, modifier = Modifier.padding(end = 2.dp).size(16.dp))
                }
                Text(page.location.name, style = MaterialTheme.typography.titleLarge, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(sub, style = MaterialTheme.typography.labelMedium, color = TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (count > 1) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // A long list of places collapses to a counter; a row of 20 dots tells nothing.
                    if (count > 9) {
                        Text("${current + 1} / $count", style = MaterialTheme.typography.labelSmall, color = TextDim)
                    } else repeat(count) { i ->
                        Box(
                            Modifier.size(if (i == current) 7.dp else 6.dp).clip(CircleShape)
                                .background(if (i == current) Color.White else Color.White.copy(alpha = 0.4f))
                        )
                    }
                }
            }
        }
        // The ride planner is one tap away from every forecast page.
        IconButton(onClick = onRide) { Icon(painterResource(R.drawable.ic_motorcycle), "Plan a ride", tint = Color.White) }
        IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings", tint = Color.White) }
    }
}

/** Everything a forecast page shows that depends on "now", worked out in one go. */
private class PageView(
    val zone: java.time.ZoneId, val cur: app.rainerr.weather.data.Current, val days: List<app.rainerr.weather.data.Day>,
    val hours: List<app.rainerr.weather.data.Hour>, val todayEpochDay: Long, val nowcast: String?, val summary: String?,
    val sunEvents: List<Pair<Long, Boolean>>, val ridingHours: List<app.rainerr.weather.data.Hour>?,
    val compare: String?, val dry: Live.DryOutlook, val spread: Map<Long, ClosedFloatingPointRange<Double>>,
) {
    companion object {
        fun of(f: app.rainerr.weather.data.Forecast, nowSec: Long, fmt: Format, riding: Boolean): PageView {
            val zone = Live.zone(f)
            val days = Live.days(f, nowSec)
            val hours = Live.upcomingHours(f, nowSec).take(25)
            val todayEpochDay = Live.todayEpochDay(f, nowSec)
            val nowcast = Live.nowcastSummary(f, nowSec)
            val cur = Live.current(f, nowSec)
            val today = days.firstOrNull()
            // How today stands against yesterday and against the usual weather of the season.
            val compare = listOfNotNull(
                Live.yesterdayTemp(f, nowSec)?.let { fmt.vsYesterday(cur.temp, it) },
                today?.normalMax?.let { fmt.vsNormal(today.max, it) },
            ).joinToString("  ·  ").ifEmpty { null }
            return PageView(
                zone, cur, days, hours, todayEpochDay, nowcast, hourlySummary(hours, fmt, nowcast),
                days.take(3).flatMap { d -> listOfNotNull(d.sunrise?.let { it to true }, d.sunset?.let { it to false }) },
                // Riding window: the hours that are left of today in the location's own time zone.
                if (!riding) null else hours.filter {
                    java.time.Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate().toEpochDay() == todayEpochDay
                },
                compare, Live.dryOutlook(hours), Live.modelSpread(f, days),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PageContent(
    page: Page,
    state: UiState,
    now: Long,
    onRefresh: (String) -> Unit,
    update: UpdateState,
    onUpdate: () -> Unit,
    onFirstCardTop: (Float) -> Unit = {},
    isCurrent: Boolean = true,
    onToggleFeelsLike: () -> Unit = {},
    /** Hides a detail tile, by its name in the settings, or brings it back. */
    onHideTile: (String, Boolean) -> Unit = { _, _ -> },
    whatsNew: Changelog.Entry? = null,
    onDismissWhatsNew: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onScrolled: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val is24h = DateFormat.is24HourFormat(context)
    val fmt = remember(state.settings, is24h) { Format(state.settings, is24h) }
    val f = page.forecast
    if (f == null) {
        LaunchedEffect(Unit) { onScrolled(false) }
        LaunchedEffect(isCurrent) { onFirstCardTop(Float.MAX_VALUE) }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (page.error == null || page.refreshing) {
                CircularProgressIndicator(color = Color.White)
                Text("Loading the forecast…", style = MaterialTheme.typography.bodyMedium, color = TextDim,
                    modifier = Modifier.padding(top = 16.dp))
            } else {
                Text(page.error, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
                Button(
                    onClick = { onRefresh(page.location.id) }, modifier = Modifier.padding(top = 16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1C3D6E)),
                ) { Text("Try again") }
            }
        }
        return
    }

    // A page is only a handful of large cards. Keeping the ones near the viewport composed means a card
    // is built once, ahead of time, instead of in the middle of a scroll, where it costs dropped frames.
    val listState = rememberLazyListState(cacheWindow = remember { LazyLayoutCacheWindow(ahead = 2400.dp, behind = 2400.dp) })
    val isScrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 } }
    LaunchedEffect(listState) { snapshotFlow { isScrolled }.collect { onScrolled(it) } }
    // Items before the first card: the spacer under the top bar and the hero (an update banner or the
    // "what's new" card is a card). An available update comes first; what this version changed can wait.
    val notice = when {
        update.showsBanner() -> true
        whatsNew != null -> true
        else -> false
    }
    val firstCard = if (notice) 1 else 2
    LaunchedEffect(listState, firstCard, isCurrent) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index >= firstCard }?.offset?.toFloat() ?: Float.MAX_VALUE
        }.collect { onFirstCardTop(it) }
    }

    // The spinner belongs to a pull by the user; silent background refreshes only change the subtitle.
    var pulled by remember { mutableStateOf(false) }
    val refreshing by rememberUpdatedState(page.refreshing)
    LaunchedEffect(page.refreshing) { if (!page.refreshing) pulled = false }
    LaunchedEffect(pulled) {
        if (pulled) {
            delay(1_500)
            if (!refreshing) pulled = false
        }
    }
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = pulled,
        onRefresh = { pulled = true; onRefresh(page.location.id) },
        modifier = Modifier.fillMaxSize(),
        state = pull,
        indicator = {
            // Below the floating top bar, where it is visible.
            PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = pulled,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = TopBarHeight),
            )
        },
    ) {
        val nowSec = now / 1000
        // Derived once per forecast and minute. The same list objects then reach the cards on every
        // other recomposition, so the cards are skipped instead of rebuilt.
        val view = remember(f, nowSec / 60, fmt, state.settings.ridingTag) { PageView.of(f, nowSec, fmt, state.settings.ridingTag) }
        val zone = view.zone
        val cur = view.cur
        val days = view.days
        val today = days.firstOrNull()
        val hours = view.hours
        val todayEpochDay = view.todayEpochDay
        val nowcast = view.nowcast
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Side padding centres the column on wide screens while the whole width stays scrollable.
            val side = maxOf(16.dp, (maxWidth - MaxContentWidth) / 2)
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = side, end = side, top = 0.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Only cards with content become items, so the spacing between cards stays even.
                item { Spacer(Modifier.statusBarsPadding().height(TopBarHeight)) }
                if (update.showsBanner()) item { UpdateBanner(update, onUpdate) }
                else if (whatsNew != null) item(key = "whats-new") { WhatsNewCard(whatsNew, onDismissWhatsNew, onOpenAbout) }
                item { Hero(cur, today, fmt, nowcast, view.compare) }
                // While it rains, or is about to, the map earns a place near the top, right after the 14-day
                // card. On a dry day it is a look around: it sits where Settings puts it and takes less room.
                val dry = nowcast == null && (cur.precip ?: 0.0) < 0.1
                // Which cards show and in what order is the user's choice; a card with nothing to show is left out.
                val cards = ForecastCards.order(state.settings.forecastCards, wet = !dry) { card ->
                    when (card) {
                        ForecastCard.NOWCAST -> Live.upcomingNowcast(f, nowSec).take(12).any { it.precip >= 0.1 }
                        ForecastCard.HOURLY -> hours.isNotEmpty()
                        ForecastCard.DAILY -> days.isNotEmpty()
                        // Drawn from the Sun's position, so polar day and night have a card too.
                        ForecastCard.SUN -> today != null
                        ForecastCard.MODELS -> hasConsensus(f, zone, todayEpochDay)
                        ForecastCard.RADAR, ForecastCard.DETAILS -> true
                    }
                }
                for (card in cards) item(key = card.name) {
                    when (card) {
                        ForecastCard.NOWCAST -> NowcastCard(f, fmt, zone, nowSec)
                        ForecastCard.HOURLY -> HourlyCard(
                            hours, fmt, zone, view.summary, view.sunEvents, f.fetchedAt,
                            feelsLike = state.settings.feelsLikeCurve, onToggleFeelsLike = onToggleFeelsLike,
                        )
                        ForecastCard.DAILY -> DailyCard(days, fmt, zone, todayEpochDay, cur.temp, state.settings.ridingTag, f.hourly, view.spread, state.settings.feelsLikeCurve, state.settings.riding)
                        // Rounded so the small jitter of a new position fix does not reload the whole map.
                        ForecastCard.RADAR -> RadarCard(
                            (page.location.lat * 50).roundToInt() / 50.0, (page.location.lon * 50).roundToInt() / 50.0, fmt, zone,
                            active = isCurrent, dry = dry,
                        )
                        ForecastCard.DETAILS -> DetailsGrid(
                            f, cur, today, fmt, days.getOrNull(1), view.ridingHours, zone, view.dry, state.settings.riding,
                            hidden = state.settings.hiddenTiles, onHide = onHideTile,
                        )
                        ForecastCard.SUN -> SunMoonCard(f, today, page.location.lat, page.location.lon, fmt, zone, nowSec)
                        ForecastCard.MODELS -> ConsensusCard(f, fmt, zone, todayEpochDay)
                    }
                }
                item { Box(Modifier.navigationBarsPadding()) { Attribution(f, page.location, fmt) } }
            }
        }
    }
}

@Composable
private fun Onboarding(locating: Boolean, onUseMyLocation: () -> Unit, onSearch: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        SkyBackground(Sky.PARTLY, isDay = true, animate = true)
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(CoreR.drawable.ic_w_partly_day), null, Modifier.size(120.dp))
            Text("Rainerr", style = MaterialTheme.typography.displayMedium, color = Color.White, modifier = Modifier.padding(top = 12.dp))
            Text(
                "Precise forecasts from ECMWF and Europe's best weather models. No ads, no tracking.",
                style = MaterialTheme.typography.bodyLarge, color = TextDim, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp).padding(top = 12.dp, bottom = 36.dp),
            )
            Button(
                onClick = onUseMyLocation, enabled = !locating, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White, contentColor = Color(0xFF1C3D6E),
                    disabledContainerColor = Color.White.copy(alpha = 0.85f), disabledContentColor = Color(0xFF1C3D6E),
                ),
            ) {
                if (locating) {
                    CircularProgressIndicator(Modifier.padding(end = 10.dp).size(18.dp), color = Color(0xFF1C3D6E), strokeWidth = 2.dp)
                    Text("Finding your location…")
                } else {
                    Icon(Icons.Filled.LocationOn, null, modifier = Modifier.padding(end = 8.dp))
                    Text("Use my location")
                }
            }
            OutlinedButton(
                onClick = onSearch, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(top = 12.dp).height(52.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
            ) {
                Text("Search for a city", color = Color.White)
            }
            Text(
                "Your position is only used for the forecast request, rounded to about 100 m. Android lets you choose precise or approximate.",
                style = MaterialTheme.typography.bodySmall, color = TextFaint, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp).padding(top = 16.dp),
            )
        }
    }
}
