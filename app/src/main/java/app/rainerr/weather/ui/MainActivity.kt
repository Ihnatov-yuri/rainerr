package app.rainerr.weather.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.rainerr.weather.R
import app.rainerr.weather.data.SavedLocation
import kotlinx.coroutines.CancellationException
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rainerr.weather.RainerrApp
import app.rainerr.weather.ui.screens.HomeScreen
import app.rainerr.weather.ui.screens.LocationsScreen
import app.rainerr.weather.ui.screens.SettingsScreen
import app.rainerr.weather.ui.screens.AboutScreen
import app.rainerr.weather.ui.screens.RideScreen
import app.rainerr.weather.ui.theme.RainerrTheme

private enum class Screen { HOME, LOCATIONS, SEARCH, SETTINGS, RIDE, ABOUT }

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val rideVm: RideViewModel by viewModels()

    /** Precise location granted, kept in sync on resume so the switch in Settings tells the truth. */
    private var precise by mutableStateOf(false)

    /** When the location dialog was last asked for, to tell a dismissed dialog from a blocked permission. */
    private var locationAskedAt = 0L

    // Asks for precise and approximate together: Android then lets the user choose either.
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        precise = rainerr.deviceLocation.hasPrecise()
        if (result.values.any { it }) {
            vm.onLocationPermissionGranted()
        } else if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) ||
            // A dialog that was on screen and got dismissed is no refusal. Only when Android answers at once,
            // without showing it, is the permission blocked.
            SystemClock.elapsedRealtime() - locationAskedAt > 500
        ) {
            Toast.makeText(this, "Without location access, search for a city instead.", Toast.LENGTH_LONG).show()
        } else {
            // Denied for good: Android no longer shows the dialog, so point at the place to change it.
            Toast.makeText(this, "Location is blocked for Rainerr. Allow it under Permissions.", Toast.LENGTH_LONG).show()
            openAppSettings()
        }
    }

    private val backgroundPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.updateSettings { it.copy(backgroundLocation = granted) }
        // Following the phone needs a "My location" entry; without one the switch would do nothing.
        if (granted && vm.state.value.pages.none { it.location.isDevice }) vm.onLocationPermissionGranted()
        if (!granted) {
            Toast.makeText(this, "Choose \"Allow all the time\" for location to enable this.", Toast.LENGTH_LONG).show()
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.updateSettings { it.copy(rainAlerts = granted) }
        if (!granted) Toast.makeText(this, "Allow notifications to get rain alerts.", Toast.LENGTH_LONG).show()
    }

    private val dailySummaryPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.updateSettings { it.copy(dailySummary = granted) }
        if (!granted) Toast.makeText(this, "Allow notifications to get the daily summary.", Toast.LENGTH_LONG).show()
    }

    // Asked together with approximate: from Android 12 a request for precise alone is ignored without it.
    private val preciseLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val granted = rainerr.deviceLocation.hasPrecise()
        precise = granted
        if (granted) vm.onLocationPermissionGranted()
        else Toast.makeText(this, "Rainerr keeps using your approximate location.", Toast.LENGTH_LONG).show()
    }

    private val foregroundThenBackground = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        precise = rainerr.deviceLocation.hasPrecise()
        if (result.values.any { it }) {
            vm.onLocationPermissionGranted()
            requestBackground()
        } else {
            Toast.makeText(this, "Location access is needed first.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) shortcutRequest = intent.getStringExtra(EXTRA_SHORTCUT)
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            RainerrTheme(dynamicColor = state.settings.dynamicColor) {
                val search by vm.search.collectAsStateWithLifecycle()
                val update by vm.update.collectAsStateWithLifecycle()
                val whatsNew by vm.whatsNew.collectAsStateWithLifecycle()
                val ride by rideVm.ui.collectAsStateWithLifecycle()
                var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
                var focusId by rememberSaveable { mutableStateOf<String?>(null) }
                // Predictive back (Android 14+): the screen shrinks with the swipe and previews the forecast behind it.
                var backProgress by remember { mutableFloatStateOf(0f) }
                PredictiveBackHandler(enabled = screen != Screen.HOME) { events ->
                    try {
                        events.collect { backProgress = it.progress }
                        // About opens from Settings, so it goes back there.
                        vm.clearSearch(); screen = if (screen == Screen.ABOUT) Screen.SETTINGS else Screen.HOME
                    } catch (_: CancellationException) {
                        // Gesture cancelled: stay on the current screen.
                    } finally {
                        backProgress = 0f
                    }
                }
                // Launcher shortcuts: "Search for a city" or a saved location.
                val request = shortcutRequest
                // Waits for the saved places: on a cold start they arrive a moment after the first frame.
                LaunchedEffect(request, state.loaded) {
                    if (!state.loaded) return@LaunchedEffect
                    when {
                        request == null -> Unit
                        request == SHORTCUT_SEARCH -> screen = Screen.SEARCH
                        request == SHORTCUT_RIDE -> { rideVm.open(state.pages.firstOrNull()?.location); screen = Screen.RIDE }
                        else -> { focusId = request; vm.clearSearch(); screen = Screen.HOME }
                    }
                    shortcutRequest = null
                }
                LaunchedEffect(state.pages.map { it.location.id to it.location.name }) {
                    if (state.loaded) publishShortcuts(state.pages.map { it.location })
                }
                if (!state.loaded) return@RainerrTheme
                // Keeps the selected page and scroll position of the forecast while another screen is open.
                val saved = rememberSaveableStateHolder()
                AnimatedContent(
                    screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen",
                    modifier = Modifier.graphicsLayer {
                        val p = backProgress
                        scaleX = 1f - 0.08f * p; scaleY = 1f - 0.08f * p; alpha = 1f - 0.25f * p
                        shape = RoundedCornerShape((28 * p).dp); clip = p > 0f
                    },
                ) { s ->
                    when (s) {
                        Screen.HOME -> saved.SaveableStateProvider("home") { HomeScreen(
                            state = state,
                            focusId = focusId,
                            onFocusConsumed = { focusId = null },
                            onOpenLocations = { screen = Screen.LOCATIONS },
                            onSearch = { screen = Screen.SEARCH },
                            onOpenSettings = { screen = Screen.SETTINGS },
                            onRefresh = vm::refresh,
                            onUseMyLocation = ::requestLocation,
                            update = update,
                            onUpdate = { vm.downloadUpdate() },
                            onPlanRide = { loc -> rideVm.open(loc); screen = Screen.RIDE },
                            onHideTile = { tile, hide ->
                                vm.updateSettings { it.copy(hiddenTiles = if (hide) it.hiddenTiles + tile else it.hiddenTiles - tile) }
                            },
                            onToggleFeelsLike = { vm.updateSettings { it.copy(feelsLikeCurve = !it.feelsLikeCurve) } },
                            whatsNew = whatsNew,
                            onDismissWhatsNew = vm::dismissWhatsNew,
                            onOpenAbout = { vm.dismissWhatsNew(); screen = Screen.ABOUT },
                        ) }
                        Screen.ABOUT -> AboutScreen(
                            update = update,
                            onBack = { screen = Screen.SETTINGS },
                            onCheckUpdates = { vm.checkForUpdates(manual = true) },
                            onUpdate = { vm.downloadUpdate() },
                        )
                        Screen.RIDE -> {
                            val is24h = android.text.format.DateFormat.is24HourFormat(this@MainActivity)
                            val fmt = remember(state.settings, is24h) { app.rainerr.weather.domain.Format(state.settings, is24h) }
                            RideScreen(
                                ride = ride, pages = state.pages, fmt = fmt,
                                onBack = { rideVm.edit(null); screen = Screen.HOME },
                                onEdit = rideVm::edit,
                                onQuery = rideVm::search,
                                onPick = { rideVm.pick(it) },
                                onPickSaved = { rideVm.pick(it) },
                                onSwap = rideVm::swap,
                                onAvoidMotorways = rideVm::setAvoidMotorways,
                                onSelect = rideVm::select,
                                onCheck = rideVm::plan,
                            )
                        }
                        Screen.LOCATIONS, Screen.SEARCH -> LocationsScreen(
                            state = state,
                            search = search,
                            autoFocusSearch = s == Screen.SEARCH,
                            onBack = { vm.clearSearch(); screen = Screen.HOME },
                            onQuery = vm::search,
                            // Straight to the forecast of the place that was just picked.
                            onAdd = { result ->
                                vm.clearSearch()
                                vm.addLocation(result) { id -> focusId = id; screen = Screen.HOME }
                            },
                            onRemove = vm::removeLocation,
                            onMakePrimary = vm::makePrimary,
                            onOpen = { focusId = it; screen = Screen.HOME },
                            onUseMyLocation = ::requestLocation,
                        )
                        Screen.SETTINGS -> SettingsScreen(
                            settings = state.settings,
                            onBack = { screen = Screen.HOME },
                            onChange = { vm.updateSettings(it) },
                            preciseLocation = precise,
                            onPreciseLocation = { enable ->
                                if (enable) preciseLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                else {
                                    // Apps cannot give a permission back themselves; it is one switch in App info.
                                    Toast.makeText(this@MainActivity, "Under Permissions, Location, switch off \"Use precise location\".", Toast.LENGTH_LONG).show()
                                    openAppSettings()
                                }
                            },
                            onBackgroundLocation = { enable ->
                                if (enable) enableBackgroundLocation() else vm.updateSettings { it.copy(backgroundLocation = false) }
                            },
                            onRainAlerts = { enable ->
                                val blocked = enable && !app.rainerr.weather.work.RainAlerts.canPost(this@MainActivity)
                                val runtimeMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                when {
                                    blocked && runtimeMissing -> notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    blocked -> {
                                        // Notifications are switched off for the app in system settings.
                                        Toast.makeText(this@MainActivity, "Turn on notifications for Rainerr first.", Toast.LENGTH_LONG).show()
                                        openAppSettings()
                                    }
                                    else -> vm.updateSettings { it.copy(rainAlerts = enable) }
                                }
                            },
                            onDailySummary = { enable ->
                                // The same steps as for rain alerts: the permission first, or the app's notification settings.
                                val blocked = enable && !app.rainerr.weather.work.RainAlerts.canPost(this@MainActivity)
                                val runtimeMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                when {
                                    blocked && runtimeMissing -> dailySummaryPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    blocked -> {
                                        Toast.makeText(this@MainActivity, "Turn on notifications for Rainerr first.", Toast.LENGTH_LONG).show()
                                        openAppSettings()
                                    }
                                    else -> vm.updateSettings { it.copy(dailySummary = enable) }
                                }
                            },
                            onOpenAppSettings = ::openAppSettings,
                            update = update,
                            onCheckUpdates = { vm.checkForUpdates(manual = true) },
                            onUpdate = { vm.downloadUpdate() },
                            onOpenAbout = { screen = Screen.ABOUT },
                        )
                    }
                }
            }
        }
    }

    /** Target of a tapped launcher shortcut: [SHORTCUT_SEARCH] or a location id. */
    private var shortcutRequest by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shortcutRequest = intent.getStringExtra(EXTRA_SHORTCUT)
    }

    /** Long-press shortcuts on the app icon: search plus the first saved locations. */
    private fun publishShortcuts(locations: List<SavedLocation>) {
        fun shortcut(id: String, label: String, icon: Int, target: String) = ShortcutInfoCompat.Builder(this, id)
            .setShortLabel(label.take(24).ifBlank { "Location" })
            .setIcon(IconCompat.createWithResource(this, icon))
            .setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA_SHORTCUT, target))
            .build()
        val items = listOf(
            shortcut("search", "Search for a city", R.drawable.ic_shortcut_search, SHORTCUT_SEARCH),
            shortcut("ride", "Plan a ride", R.drawable.ic_shortcut_ride, SHORTCUT_RIDE),
        ) + locations.take(2).map { shortcut("loc-${it.id}", it.name, R.drawable.ic_shortcut_place, it.id) }
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(this, items) }
    }

    override fun onResume() {
        super.onResume()
        precise = rainerr.deviceLocation.hasPrecise()
        vm.onResume()
    }

    private fun requestLocation() {
        if (rainerr.deviceLocation.hasPermission()) vm.onLocationPermissionGranted()
        else {
            locationAskedAt = SystemClock.elapsedRealtime()
            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    private val rainerr get() = application as RainerrApp

    private fun enableBackgroundLocation() {
        if (!rainerr.deviceLocation.hasPermission()) {
            foregroundThenBackground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else {
            requestBackground()
        }
    }

    private fun requestBackground() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || rainerr.deviceLocation.hasBackgroundPermission()) {
            vm.updateSettings { it.copy(backgroundLocation = true) }
            if (vm.state.value.pages.none { it.location.isDevice }) vm.onLocationPermissionGranted()
        } else {
            backgroundPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    private companion object {
        const val EXTRA_SHORTCUT = "app.rainerr.weather.extra.SHORTCUT"
        const val SHORTCUT_SEARCH = "search"
        const val SHORTCUT_RIDE = "ride"
    }

    private fun openAppSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }
}
