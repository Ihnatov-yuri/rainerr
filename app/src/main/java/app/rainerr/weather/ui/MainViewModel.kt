package app.rainerr.weather.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.rainerr.weather.RainerrApp
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.BuildConfig
import app.rainerr.weather.data.GeoResult
import app.rainerr.weather.update.UpdatePrefs
import app.rainerr.weather.update.Updater
import java.io.File
import app.rainerr.weather.data.LocationUnknownException
import app.rainerr.weather.data.OpenMeteo
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.data.WeatherRepository
import app.rainerr.weather.widget.Widgets
import app.rainerr.weather.work.RainAlerts
import app.rainerr.weather.work.RefreshScheduler
import app.rainerr.weather.work.WatchSync
import app.rainerr.weather.update.Changelog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID

data class Page(
    val location: SavedLocation,
    val forecast: Forecast?,
    val refreshing: Boolean,
    val error: String?,
)

data class UiState(
    val loaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val pages: List<Page> = emptyList(),
    /** True while the device position is being determined. */
    val locating: Boolean = false,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Updater.Release) : UpdateState
    data class Downloading(val release: Updater.Release, val progress: Float) : UpdateState
    data class NeedsPermission(val release: Updater.Release, val file: File) : UpdateState
    /** [release] is set when a download failed, so the user can retry from the same place. */
    data class Failed(val message: String, val release: Updater.Release? = null) : UpdateState
}

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Results(val items: List<GeoResult>) : SearchState
    data class Failed(val message: String) : SearchState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RainerrApp
    private val repo = app.repository
    private val store = app.settings

    private val forecasts = MutableStateFlow<Map<String, Forecast>>(emptyMap())
    private val refreshing = MutableStateFlow<Set<String>>(emptySet())
    private val errors = MutableStateFlow<Map<String, String>>(emptyMap())
    private val loaded = MutableStateFlow(false)
    private val locating = MutableStateFlow(false)

    val state: StateFlow<UiState> = combine(
        store.settings, store.locations, forecasts, refreshing,
        combine(errors, loaded, locating) { e, l, loc -> Triple(e, l, loc) },
    ) { settings, locations, fc, busy, (errs, isLoaded, isLocating) ->
        UiState(
            loaded = isLoaded,
            settings = settings,
            pages = locations.map { Page(it, fc[it.id], it.id in busy || (it.isDevice && isLocating), errs[it.id]) },
            locating = isLocating,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState())

    private val updatePrefs = UpdatePrefs(application)
    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val update: StateFlow<UpdateState> = _update.asStateFlow()
    /** What this version changed, shown once after an update until it is dismissed. */
    private val _whatsNew = MutableStateFlow<Changelog.Entry?>(null)
    val whatsNew: StateFlow<Changelog.Entry?> = _whatsNew.asStateFlow()

    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val locations = store.currentLocations()
            // Cache first: show stored forecasts immediately, then refresh what is stale.
            val cached = locations.mapNotNull { loc -> repo.cached(loc.id)?.let { loc.id to it } }.toMap()
            forecasts.value = cached
            loaded.value = true
            refreshStale(force = justUpdated())
        }
        // A release found earlier (also by the background check) is offered right away.
        updatePrefs.knownRelease?.takeIf { !BuildConfig.PLAY && Updater.isNewer(it.version, BuildConfig.VERSION_NAME) }
            ?.let { _update.value = UpdateState.Available(it) }
        checkForUpdates(manual = false)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _whatsNew.value = pendingWhatsNew() }
    }

    private val appState get() = app.getSharedPreferences("app_state", android.content.Context.MODE_PRIVATE)

    /**
     * The changes of the installed version when the app was updated to it and the card hasn't been
     * dismissed. A fresh install has nothing to compare with, so it is marked as seen right away.
     */
    private fun pendingWhatsNew(): Changelog.Entry? {
        val version = BuildConfig.VERSION_NAME
        if (appState.getString("whats_new_seen", null) == version) return null
        val info = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull()
        val updated = info != null && info.lastUpdateTime > info.firstInstallTime
        val items = Changelog.forVersion(Changelog.load(app), version)
        if (!updated || items.isEmpty()) {
            appState.edit().putString("whats_new_seen", version).apply()
            return null
        }
        return Changelog.Entry(version.substringBefore('-'), items)
    }

    fun dismissWhatsNew() {
        _whatsNew.value = null
        appState.edit().putString("whats_new_seen", BuildConfig.VERSION_NAME).apply()
    }

    /**
     * True on the first start after the app was installed or updated. A forecast stored by the previous
     * version may lack figures the new one shows (such as the sunshine behind "in the sun"), so it is
     * fetched again at once instead of after the usual 15 minutes.
     */
    private fun justUpdated(): Boolean {
        val installed = runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        val prefs = app.getSharedPreferences("app_state", android.content.Context.MODE_PRIVATE)
        if (prefs.getLong("seen_install", 0L) == installed) return false
        prefs.edit().putLong("seen_install", installed).apply()
        return true
    }

    /** Called when the app returns to the foreground. */
    fun onResume() {
        if (loaded.value) viewModelScope.launch { refreshStale(force = false) }
        // Back from the "Install unknown apps" screen: continue the install if it is now allowed.
        (_update.value as? UpdateState.NeedsPermission)?.let { s ->
            if (Updater.canInstall(app)) {
                _update.value = UpdateState.Available(s.release)
                launchInstaller(s.release, s.file)
            }
        }
        // Switches follow permissions revoked in system settings, so they never claim more than works.
        viewModelScope.launch {
            val s = store.currentSettings()
            val alertsLost = s.rainAlerts && !RainAlerts.canPost(app)
            val backgroundLost = s.backgroundLocation && !app.deviceLocation.hasBackgroundPermission()
            val summaryLost = s.dailySummary && !RainAlerts.canPost(app)
            if (alertsLost || backgroundLost || summaryLost) {
                store.updateSettings {
                    it.copy(
                        rainAlerts = it.rainAlerts && !alertsLost,
                        dailySummary = it.dailySummary && !summaryLost,
                        backgroundLocation = it.backgroundLocation && !backgroundLost,
                    )
                }
            }
        }
    }

    private fun launchInstaller(release: Updater.Release, file: File) {
        try {
            Updater.install(app, file)
        } catch (e: Exception) {
            _update.value = UpdateState.Failed("Couldn't open the installer. Try again.", release)
        }
    }

    // ---- App updates -----------------------------------------------------------------------

    fun checkForUpdates(manual: Boolean) = viewModelScope.launch {
        if (BuildConfig.PLAY) return@launch
        val busy = _update.value is UpdateState.Downloading || _update.value is UpdateState.Checking
        if (busy) return@launch
        if (!manual && System.currentTimeMillis() - updatePrefs.lastCheck < 6 * 60 * 60 * 1000L) return@launch
        val before = _update.value
        if (manual) _update.value = UpdateState.Checking
        val shown = _update.value
        val result = try {
            val release = Updater.latest()
            updatePrefs.lastCheck = System.currentTimeMillis()
            updatePrefs.knownRelease = release
            when {
                Updater.isNewer(release.version, BuildConfig.VERSION_NAME) -> UpdateState.Available(release)
                manual -> UpdateState.UpToDate
                else -> UpdateState.Idle
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failed silent check keeps whatever was on screen (for example a known update).
            if (manual) UpdateState.Failed(updateMessage(e)) else before
        }
        // A download started while the check was on the network stays on screen.
        if (_update.value == shown) _update.value = result
    }

    fun downloadUpdate() = viewModelScope.launch {
        val release = when (val s = _update.value) {
            is UpdateState.Available -> s.release
            is UpdateState.NeedsPermission -> s.release
            is UpdateState.Failed -> s.release ?: return@launch
            else -> return@launch
        }
        _update.value = UpdateState.Downloading(release, 0f)
        try {
            var shown = 0f
            val file = Updater.download(app, release) { p ->
                if (p - shown >= 0.01f || p >= 1f) {
                    shown = p
                    _update.value = UpdateState.Downloading(release, p)
                }
            }
            if (Updater.canInstall(app)) {
                _update.value = UpdateState.Available(release)
                launchInstaller(release, file)
            } else {
                _update.value = UpdateState.NeedsPermission(release, file)
                runCatching { Updater.openInstallPermission(app) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when (e) {
                is UnknownHostException -> "No internet connection. The download didn't start."
                else -> "Download failed. Check your connection and try again."
            }
            _update.value = UpdateState.Failed(message, release)
        }
    }

    private fun updateMessage(e: Exception): String = when (e) {
        is Updater.NotFoundException -> "No release has been published yet."
        is UnknownHostException -> "No internet connection"
        else -> "Couldn't check for updates. Try again later."
    }

    private fun isStale(id: String, now: Long = System.currentTimeMillis()): Boolean =
        forecasts.value[id].let {
            // A background refresh renews the main forecast only; the model comparison and air quality
            // it carried over are renewed here once they are an hour old.
            it == null || now - it.fetchedAt > 15 * 60_000 || now - it.detailsAt > 60 * 60_000
        }

    /** Looks up the device position (can take several seconds) while the page shows "Updating". */
    private suspend fun locateDevice(create: Boolean = false): SavedLocation? {
        // One position fix at a time; a second caller continues with the stored coordinates.
        if (!app.deviceLocation.hasPermission() || locating.value) return null
        locating.value = true
        return try {
            runCatching { repo.updateDeviceLocation(createIfMissing = create) }.getOrNull()
        } finally {
            locating.value = false
        }
    }

    private suspend fun refreshStale(force: Boolean) {
        for (loc in store.currentLocations()) {
            if (!force && !isStale(loc.id)) continue
            if (loc.isDevice) {
                // The position fix must not hold back the other locations.
                viewModelScope.launch {
                    locateDevice()
                    store.currentLocations().firstOrNull { it.isDevice }?.let { refresh(it) }
                }
            } else {
                refresh(loc)
            }
        }
    }

    fun refresh(id: String) = viewModelScope.launch {
        if (id == WeatherRepository.DEVICE_ID) locateDevice()
        store.currentLocations().firstOrNull { it.id == id }?.let { refresh(it) }
    }

    /** Locations whose refresh was requested while another refresh for them was running. */
    private val pending = mutableSetOf<String>()

    private fun refresh(location: SavedLocation): Job = viewModelScope.launch {
        if (location.id in refreshing.value) {
            // Run again afterwards so a settings change made mid-refresh is not lost.
            pending += location.id
            return@launch
        }
        refreshing.update { it + location.id }
        try {
            do {
                pending -= location.id
                val current = store.currentLocations().firstOrNull { it.id == location.id } ?: location
                try {
                    val f = repo.refresh(current, store.currentSettings())
                    forecasts.update { it + (location.id to f) }
                    errors.update { it - location.id }
                    if (store.currentLocations().firstOrNull()?.id == location.id) {
                        Widgets.updateAll(app)
                        WatchSync.publishSoon(app)
                        // A fresh forecast in the app is as good as one from the background for the alert.
                        if (store.currentSettings().rainAlerts) RainAlerts.checkNow(app, current, f)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors.update { it + (location.id to friendly(e)) }
                }
            } while (location.id in pending)
        } finally {
            refreshing.update { it - location.id }
        }
    }

    private fun friendly(e: Exception): String = when (e) {
        is LocationUnknownException -> "Location unavailable. Turn on location, then try again."
        is UnknownHostException -> "No internet connection"
        is java.net.SocketTimeoutException -> "The weather service is slow to respond. Try again."
        is IOException -> "Couldn't reach the weather service"
        else -> "Something went wrong"
    }

    // ---- Locations -------------------------------------------------------------------------

    fun onLocationPermissionGranted() = viewModelScope.launch {
        if (locating.value) return@launch
        val loc = locateDevice(create = true)
        if (loc == null && locating.value) return@launch
        if (loc == null) {
            // Make sure the entry exists so the user sees an explanation instead of nothing.
            errors.update { it + (WeatherRepository.DEVICE_ID to "Couldn't get your location. Is location turned on?") }
            if (store.currentLocations().none { it.isDevice }) {
                store.updateLocations { listOf(SavedLocation(WeatherRepository.DEVICE_ID, "My location", "", 0.0, 0.0, true)) + it }
            }
            return@launch
        }
        errors.update { it - WeatherRepository.DEVICE_ID }
        refresh(loc)
    }

    /** Adds a place (or finds the entry that already covers it) and reports its id. */
    fun addLocation(result: GeoResult, onAdded: (String) -> Unit = {}) = viewModelScope.launch {
        val existing = store.currentLocations().firstOrNull {
            kotlin.math.abs(it.lat - result.lat) < 0.01 && kotlin.math.abs(it.lon - result.lon) < 0.01 && !it.isDevice
        }
        if (existing != null) {
            onAdded(existing.id)
            return@launch
        }
        val loc = SavedLocation(
            id = UUID.randomUUID().toString(),
            name = result.name,
            region = listOf(result.region, result.country).filter { it.isNotBlank() }.distinct().joinToString(", "),
            lat = result.lat, lon = result.lon,
        )
        store.updateLocations { it + loc }
        onAdded(loc.id)
        refresh(loc)
    }

    fun removeLocation(id: String) = viewModelScope.launch {
        repo.removeLocation(id)
        forecasts.update { it - id }
        errors.update { it - id }
        Widgets.updateAll(app)
        WatchSync.publishSoon(app)
    }

    /** Moves a location to the top: it becomes the first page and the widget location. */
    fun makePrimary(id: String) = viewModelScope.launch {
        store.updateLocations { list ->
            val item = list.firstOrNull { it.id == id } ?: return@updateLocations list
            listOf(item) + list.filterNot { it.id == id }
        }
        Widgets.updateAll(app)
        WatchSync.publishSoon(app)
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _search.value = SearchState.Idle
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _search.value = SearchState.Loading
            val result = try {
                SearchState.Results(OpenMeteo.search(query.trim(), Locale.getDefault().language))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchState.Failed(friendly(e))
            }
            // A newer query may have started while this request was in flight.
            if (isActive) _search.value = result
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _search.value = SearchState.Idle
    }

    // ---- Settings --------------------------------------------------------------------------

    private suspend fun checkRainAlert() {
        val first = store.currentLocations().firstOrNull() ?: return
        val f = forecasts.value[first.id] ?: repo.cached(first.id) ?: return
        RainAlerts.checkNow(app, first, f)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        val before = store.currentSettings()
        store.updateSettings(transform)
        val after = store.settings.first()
        if (after.refreshInterval != before.refreshInterval) RefreshScheduler.schedule(app, after.refreshInterval, replace = true)
        if (after.model != before.model) refreshStale(force = true)
        // An ongoing countdown cannot be swiped away, so switching alerts off takes it down at once.
        if (before.rainAlerts && !after.rainAlerts) RainAlerts.cancel(app)
        // New alert options apply now, not at the next background refresh.
        val alertRules = { s: AppSettings ->
            listOf(s.rainAlerts, s.rainAlertLead, s.rainAlertMinimum, s.rainAlertStopping, s.rainQuietHours, s.rainQuietFrom, s.rainQuietTo)
        }
        if (after.rainAlerts && alertRules(after) != alertRules(before)) checkRainAlert()
        Widgets.updateAll(app)
        WatchSync.publishSoon(app)
    }
}
