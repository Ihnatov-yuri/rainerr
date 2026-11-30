package app.rainerr.weather.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.rainerr.weather.RainerrApp
import app.rainerr.weather.data.GeoResult
import app.rainerr.weather.data.LatLon
import app.rainerr.weather.data.OpenMeteo
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.data.Route
import app.rainerr.weather.data.Routing
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.RidePlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.UnknownHostException
import java.util.Locale

@Serializable
data class RidePlace(val name: String, val region: String = "", val lat: Double, val lon: Double) {
    val pos get() = LatLon(lat, lon)
}

data class RidePlan(
    val route: Route,
    val waypoints: List<RidePlanner.Waypoint>,
    /** One per half hour of the next two days. */
    val outlooks: List<RidePlanner.Outlook>,
    val windows: List<RidePlanner.Window>,
    val checkedAt: Long,
)

sealed interface RideStatus {
    /** Waiting for a start and an end. */
    data object Idle : RideStatus
    data class Loading(val step: String) : RideStatus
    data class Ready(val plan: RidePlan) : RideStatus
    data class Failed(val message: String) : RideStatus
}

enum class RideEnd { FROM, TO }

data class RideUi(
    val from: RidePlace? = null,
    val to: RidePlace? = null,
    val avoidMotorways: Boolean = false,
    val status: RideStatus = RideStatus.Idle,
    /** The departure being looked at; null means the first one, leaving now. */
    val departure: Long? = null,
    /** Which end is being searched for, if any. */
    val editing: RideEnd? = null,
    val search: SearchState = SearchState.Idle,
)

class RideViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RainerrApp
    private val prefs = application.getSharedPreferences("ride", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _ui = MutableStateFlow(
        RideUi(
            from = prefs.getString("from", null)?.let { runCatching { json.decodeFromString<RidePlace>(it) }.getOrNull() },
            to = prefs.getString("to", null)?.let { runCatching { json.decodeFromString<RidePlace>(it) }.getOrNull() },
            avoidMotorways = prefs.getBoolean("avoid_motorways", false),
        )
    )
    val ui: StateFlow<RideUi> = _ui.asStateFlow()

    private var planJob: Job? = null

    /**
     * The last check, kept on disk with the start, end and motorway choice it was made for. Reopening the
     * planner, even after Android closed the app, shows it again at once instead of asking the services.
     */
    @Serializable
    private data class SavedPlan(
        val from: RidePlace, val to: RidePlace, val avoid: Boolean, val route: Route,
        val waypoints: List<RidePlanner.Waypoint>, val series: List<List<app.rainerr.weather.data.RideHour>>, val checkedAt: Long,
    )

    private val planFile = java.io.File(application.filesDir, "ride_plan.json")
    private var saved: SavedPlan? = null

    /** The rider's own limits the departures are judged by. */
    private var limits = RidingLimits()

    init {
        viewModelScope.launch {
            limits = app.settings.currentSettings().riding
            saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { json.decodeFromString<SavedPlan>(planFile.readText()) }.getOrNull()
            }
            if (_ui.value.status !is RideStatus.Loading) restore()
            // New limits in Settings: the check on screen is judged again from the weather it already has.
            app.settings.settings.map { it.riding }.distinctUntilChanged().collect { l ->
                if (l == limits) return@collect
                limits = l
                if (_ui.value.status is RideStatus.Ready) restore()
            }
        }
    }

    /** Shows the saved check when it was made for what is set now; otherwise waits for "Check the ride". */
    private fun restore() {
        val s = _ui.value
        val p = saved?.takeIf { it.from == s.from && it.to == s.to && it.avoid == s.avoidMotorways }
        // The departures are worked out again from now on, from the weather fetched at the time.
        val outlooks = p?.let { RidePlanner.scan(it.waypoints, it.series, Live.nowSec(), limits) }.orEmpty()
        _ui.update {
            it.copy(status = if (p == null || outlooks.isEmpty()) RideStatus.Idle
            else RideStatus.Ready(RidePlan(p.route, p.waypoints, outlooks, RidePlanner.bestWindows(outlooks), p.checkedAt)))
        }
    }

    // Requests are kept small: a route is fetched once per start, end and motorway choice, and the weather
    // once per 5 km grid cell for 30 minutes. Toggling "avoid motorways" back, swapping the ends or coming
    // back to the planner then reuses what is known instead of asking the services again.
    private val routes = HashMap<Triple<LatLon, LatLon, Boolean>, Route>()
    private val points = HashMap<Long, Pair<Long, List<app.rainerr.weather.data.RideHour>>>()
    private var pointsModel: app.rainerr.weather.data.ForecastModel? = null

    /** Grid cell of about 5 km: weather models do not resolve finer than that anyway. */
    private fun cell(p: LatLon): Long = (Math.round(p.lat * 20) shl 32) xor (Math.round(p.lon * 20) and 0xffffffffL)

    private suspend fun routeFor(from: LatLon, to: LatLon, avoid: Boolean): Route {
        val key = Triple(from, to, avoid)
        routes[key]?.let { return it }
        val r = Routing.route(from, to, avoid)
        // A straight line means the routers were out of reach: ask them again next time.
        if (r.source != "Straight line") routes[key] = r
        return r
    }

    private suspend fun weatherFor(waypoints: List<RidePlanner.Waypoint>): List<List<app.rainerr.weather.data.RideHour>> {
        val model = app.settings.currentSettings().model
        if (model != pointsModel) { points.clear(); pointsModel = model }
        val now = System.currentTimeMillis()
        points.entries.removeAll { now - it.value.first > 30 * 60_000 }
        val missing = waypoints.distinctBy { cell(it.pos) }.filter { cell(it.pos) !in points }
        if (missing.isNotEmpty()) {
            OpenMeteo.along(missing.map { it.pos }, model).forEachIndexed { i, hours -> points[cell(missing[i].pos)] = now to hours }
        }
        return waypoints.map { points.getValue(cell(it.pos)).second }
    }
    private var searchJob: Job? = null

    /** Opening the planner: the start defaults to the place on screen. Nothing is fetched until asked. */
    fun open(current: SavedLocation?) {
        if (_ui.value.from == null && current != null && !(current.lat == 0.0 && current.lon == 0.0)) {
            setPlace(RideEnd.FROM, RidePlace(current.name, current.region, current.lat, current.lon))
        }
    }

    fun edit(end: RideEnd?) {
        searchJob?.cancel()
        _ui.update { it.copy(editing = end, search = SearchState.Idle) }
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _ui.update { it.copy(search = SearchState.Idle) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _ui.update { it.copy(search = SearchState.Loading) }
            val result = try {
                SearchState.Results(OpenMeteo.search(query.trim(), Locale.getDefault().language))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchState.Failed(friendly(e))
            }
            if (isActive) _ui.update { it.copy(search = result) }
        }
    }

    fun pick(result: GeoResult) {
        val end = _ui.value.editing ?: return
        setPlace(end, RidePlace(result.name, listOf(result.region, result.country).filter { it.isNotBlank() }.distinct().joinToString(", "), result.lat, result.lon))
    }

    /** One of the saved locations as an end of the ride. */
    fun pick(location: SavedLocation) {
        val end = _ui.value.editing ?: return
        setPlace(end, RidePlace(location.name, location.region, location.lat, location.lon))
    }

    private fun setPlace(end: RideEnd, place: RidePlace) {
        prefs.edit().putString(if (end == RideEnd.FROM) "from" else "to", json.encodeToString(place)).apply()
        _ui.update {
            val next = if (end == RideEnd.FROM) it.copy(from = place) else it.copy(to = place)
            next.copy(editing = null, search = SearchState.Idle, departure = null)
        }
        changed()
    }

    /** Start, end or motorway choice changed: the result shown so far no longer applies. */
    private fun changed() {
        planJob?.cancel()
        restore()
    }

    fun swap() {
        val s = _ui.value
        prefs.edit()
            .apply { s.to?.let { putString("from", json.encodeToString(it)) } ?: remove("from") }
            .apply { s.from?.let { putString("to", json.encodeToString(it)) } ?: remove("to") }
            .apply()
        _ui.update { it.copy(from = s.to, to = s.from, departure = null) }
        changed()
    }

    fun setAvoidMotorways(avoid: Boolean) {
        prefs.edit().putBoolean("avoid_motorways", avoid).apply()
        _ui.update { it.copy(avoidMotorways = avoid) }
        changed()
    }

    fun select(departure: Long) = _ui.update { it.copy(departure = departure) }

    fun plan() {
        val s = _ui.value
        val from = s.from ?: return
        val to = s.to ?: return
        planJob?.cancel()
        if (Routing.distanceM(from.pos, to.pos) < 2_000) {
            _ui.update { it.copy(status = RideStatus.Failed("Start and destination are the same place. Pick another destination.")) }
            return
        }
        planJob = viewModelScope.launch {
            _ui.update { it.copy(status = RideStatus.Loading("Finding the route…")) }
            val status = try {
                val route = routeFor(from.pos, to.pos, s.avoidMotorways)
                if (route.distanceM > 1_500_000) {
                    RideStatus.Failed("That is more than 1,500 km. Split the trip into days and plan each one.")
                } else {
                    _ui.update { it.copy(status = RideStatus.Loading("Checking the weather along the way…")) }
                    val waypoints = RidePlanner.sample(route)
                    val series = weatherFor(waypoints)
                    val outlooks = RidePlanner.scan(waypoints, series, Live.nowSec(), limits)
                    if (outlooks.isEmpty()) RideStatus.Failed("The forecast doesn't reach far enough for this ride. Try again later.")
                    else {
                        val checkedAt = System.currentTimeMillis()
                        save(SavedPlan(from, to, s.avoidMotorways, route, waypoints, series, checkedAt))
                        RideStatus.Ready(RidePlan(route, waypoints, outlooks, RidePlanner.bestWindows(outlooks), checkedAt))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RideStatus.Failed(friendly(e))
            }
            _ui.update { it.copy(status = status) }
        }
    }

    private suspend fun save(p: SavedPlan) {
        saved = p
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val tmp = java.io.File(planFile.path + ".tmp")
                tmp.writeText(json.encodeToString(p))
                tmp.renameTo(planFile)
            }
        }
    }

    private fun friendly(e: Exception): String = when (e) {
        is UnknownHostException -> "No internet connection"
        is java.net.SocketTimeoutException -> "The weather service is slow to respond. Try again."
        is IOException -> "Couldn't reach the weather service"
        else -> "Something went wrong"
    }
}
