package app.rainerr.weather.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import app.rainerr.weather.ui.UpdateState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rainerr.weather.BuildConfig
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.CardStyle
import app.rainerr.weather.data.CardSetting
import app.rainerr.weather.data.ForecastCards
import app.rainerr.weather.data.TileSize
import app.rainerr.weather.data.DistanceUnit
import app.rainerr.weather.data.ForecastModel
import app.rainerr.weather.data.PrecipUnit
import app.rainerr.weather.data.PressureUnit
import app.rainerr.weather.data.RefreshInterval
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.data.WidgetStyle
import app.rainerr.weather.data.WindUnit
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.ui.theme.NightField
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.platform.LocalContext
import app.rainerr.weather.data.RainIntensity
import app.rainerr.weather.data.RainLead
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onBackgroundLocation: (Boolean) -> Unit,
    onRainAlerts: (Boolean) -> Unit,
    onOpenAppSettings: () -> Unit,
    update: UpdateState = UpdateState.Idle,
    onCheckUpdates: () -> Unit = {},
    onUpdate: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    /** Whether precise location is granted, and a request to change it. */
    preciseLocation: Boolean = false,
    onPreciseLocation: (Boolean) -> Unit = {},
    /** Switching the daily summary on asks for the notification permission first. */
    onDailySummary: (Boolean) -> Unit = {},
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(Modifier.fillMaxSize().background(NightField).nestedScroll(scroll.nestedScrollConnection)) {
        LargeTopAppBar(
            title = { Text("Settings") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent, scrolledContainerColor = Color(0xFF0E1A2D),
                titleContentColor = Color.White, navigationIconContentColor = Color.White,
            ),
            scrollBehavior = scroll,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Group("Forecast") {
                Choice("Forecast model", settings.model, ForecastModel.entries, { it.label }, { it.description }) { v ->
                    onChange { it.copy(model = v) }
                }
                KnmiKeyRow(settings.knmiKey) { v -> onChange { it.copy(knmiKey = v) } }
                Choice("Background updates", settings.refreshInterval, RefreshInterval.entries, { it.label }) { v ->
                    onChange { it.copy(refreshInterval = v) }
                }
                Toggle(
                    "Feels like temperature",
                    "The hourly chart and an opened day show what the temperature feels like with the wind, the humidity " +
                        "and the sun. The shading reaches to the measured temperature: blue where it feels colder, orange " +
                        "where it feels warmer. The Actual and Feels like switch on the hourly card does the same.",
                    settings.feelsLikeCurve,
                ) { v -> onChange { it.copy(feelsLikeCurve = v) } }
            }

            Group("Notifications") {
                Toggle(
                    "Rain alerts",
                    "A live countdown to rain or snow starting at your first location, and while it rains, to the moment it stops. On Android 16 it also shows in the status bar.",
                    settings.rainAlerts, onRainAlerts,
                )
                if (settings.rainAlerts) RainAlertRows(settings, onChange)
                Toggle(
                    "Daily summary",
                    "Today's forecast for your first location once a day: the high and low, the sky and rain, and with the riding outlook on, the best riding hours.",
                    settings.dailySummary, onDailySummary,
                )
                if (settings.dailySummary) {
                    TimeRow("Summary time", settings.dailySummaryAt, prefix = "Every day at ") { m -> onChange { it.copy(dailySummaryAt = m) } }
                }
            }

            Group("Riding") {
                Toggle(
                    "Motorcycle riding outlook",
                    "Tags days with ${Riding.goodMeans(settings.riding, Format(settings, true))} as good for riding, and shows today's best riding hours.",
                    settings.ridingTag,
                ) { v -> onChange { it.copy(ridingTag = v) } }
                if (settings.ridingTag) RidingRows(settings) { t -> onChange { it.copy(riding = t(it.riding)) } }
            }

            Group("Location") {
                Toggle(
                    "Precise location",
                    "Forecast for your exact spot instead of Android's approximate position, which can be 2 to 3 km off. " +
                        "On a coast or in hills that is often a few degrees. Rounded to about 100 m before use.",
                    preciseLocation, onPreciseLocation,
                )
                if (!BuildConfig.PLAY) {
                    Toggle(
                        "Update location in background",
                        "The widgets, alerts and watch follow you when you travel. Needs location access \"all the time\".",
                        settings.backgroundLocation, onBackgroundLocation,
                    )
                }
            }

            Group("Units") {
                Choice("Temperature", settings.tempUnit, TempUnit.entries, { if (it == TempUnit.CELSIUS) "Celsius (°C)" else "Fahrenheit (°F)" }) { v ->
                    onChange { it.copy(tempUnit = v) }
                }
                Choice("Wind speed", settings.windUnit, WindUnit.entries, {
                    when (it) { WindUnit.KMH -> "km/h"; WindUnit.MS -> "m/s"; WindUnit.MPH -> "mph"; WindUnit.KNOTS -> "knots" }
                }) { v -> onChange { it.copy(windUnit = v) } }
                Choice("Pressure", settings.pressureUnit, PressureUnit.entries, {
                    when (it) { PressureUnit.HPA -> "hPa"; PressureUnit.MMHG -> "mmHg"; PressureUnit.INHG -> "inHg" }
                }) { v -> onChange { it.copy(pressureUnit = v) } }
                Choice("Precipitation", settings.precipUnit, PrecipUnit.entries, { if (it == PrecipUnit.MM) "Millimetres" else "Inches" }) { v ->
                    onChange { it.copy(precipUnit = v) }
                }
                Choice("Distance", settings.distanceUnit, DistanceUnit.entries, { if (it == DistanceUnit.KM) "Kilometres" else "Miles" }) { v ->
                    onChange { it.copy(distanceUnit = v) }
                }
            }

            Group("Appearance") {
                ForecastCardsRow(settings.forecastCards) { edit -> onChange { it.copy(forecastCards = edit(it.forecastCards)) } }
                Toggle("Animated sky", "Clouds, rain, snow, stars and sunbeams behind the forecast. Off while the system's \"Remove animations\" is on.", settings.animatedBackground) { v ->
                    onChange { it.copy(animatedBackground = v) }
                }
                Toggle("Raindrops on cards", "Rain lands on the cards as drops of water that bend the sky behind them, run down and dry off again.", settings.raindropsOnCards) { v ->
                    onChange { it.copy(raindropsOnCards = v) }
                }
                Choice("Card background", settings.cardStyle, CardStyle.entries, {
                    when (it) { CardStyle.GLASS -> "Glass"; CardStyle.FROSTED -> "Frosted"; CardStyle.SOLID -> "Solid" }
                }, {
                    when (it) {
                        CardStyle.GLASS -> "Light veil, the sky shows through"
                        CardStyle.FROSTED -> "Slate veil, easier to read"
                        CardStyle.SOLID -> "Nearly opaque, the most contrast"
                    }
                }) { v -> onChange { it.copy(cardStyle = v) } }
                Choice("Detail tiles", settings.tileSize, TileSize.entries, {
                    if (it == TileSize.LARGE) "Large" else "Compact"
                }, {
                    if (it == TileSize.LARGE) "Two per row with big figures, tap one for the explanation"
                    else "Three per row, tap one for the explanation"
                }) { v -> onChange { it.copy(tileSize = v) } }
                val hidden = app.rainerr.weather.domain.DetailTile.of(settings.hiddenTiles)
                Link(
                    "Hidden detail tiles",
                    if (hidden.isEmpty()) "None. Hold a tile on the forecast to hide it."
                    else hidden.joinToString(", ") { it.label } + ". Tap to show them again.",
                    onClick = { onChange { it.copy(hiddenTiles = emptySet()) } }, enabled = hidden.isNotEmpty(),
                )
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    Toggle("Wallpaper colours", "Lists, settings and dialogs use the Material You colours of your wallpaper.", settings.dynamicColor) { v ->
                        onChange { it.copy(dynamicColor = v) }
                    }
                }
            }

            Group("Widgets") {
                Choice("Widget style", settings.widgetStyle, WidgetStyle.entries, {
                    when (it) {
                        WidgetStyle.TRANSPARENT -> "Transparent (text on wallpaper)"
                        WidgetStyle.DARK -> "Dark background"
                        WidgetStyle.LIGHT -> "Light background"
                    }
                }) { v -> onChange { it.copy(widgetStyle = v) } }
                Toggle(
                    "Feels like on widgets",
                    "The widgets, and the watch's tile and temperature complication, show what the temperature feels like, " +
                        "now and for the coming hours, as the app's Feels like figures do. The highs and lows of the days stay measured.",
                    settings.widgetFeelsLike,
                ) { v -> onChange { it.copy(widgetFeelsLike = v) } }
                BatteryRow(onOpenAppSettings)
            }

            if (!BuildConfig.PLAY) {
                Group("Updates") {
                    UpdatesRows(update, onCheckUpdates, onUpdate)
                }
            }

            Group("About") {
                Link("About Rainerr", "Version ${BuildConfig.VERSION_NAME}, what changed, data sources and privacy.", onOpenAbout)
            }
        }
    }
}

/**
 * Whether the system may pause Rainerr in the background. Only offered while it may: once battery use
 * is unrestricted the row says so instead of asking again. Checked again when the screen comes back.
 */
@Composable
private fun BatteryRow(onOpenAppSettings: () -> Unit) {
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        unrestricted = runCatching {
            context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
        onPauseOrDispose { }
    }
    if (unrestricted) {
        Info("Reliable widget updates", "Battery use is unrestricted, so background updates run on time.")
    } else {
        Link(
            "Reliable widget updates",
            "Your phone may pause Rainerr in the background, which leaves widgets and alerts late. Tap to open App info, then Battery, and choose Unrestricted.",
            onOpenAppSettings,
        )
    }
}

/** A row that opens something. */
@Composable
private fun Link(title: String, subtitle: String, onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(RowPadding),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) Color.White else TextFaint)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextFaint)
    }
}

/**
 * The user's own KNMI key for the radar rain forecast in the Netherlands and Belgium. The key is typed
 * here and kept in the app's settings; the field hides it.
 */
@Composable
private fun KnmiKeyRow(key: String, onSet: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Link(
        "KNMI key for the rain radar",
        if (key.isBlank()) "Not set. In the Netherlands and Belgium the next two hours of rain come from KNMI's radar " +
            "while the app is open, through access that everyone shares. A free key of your own gives it its own quota " +
            "and lets the rain alerts and widgets use the radar too."
        else "Set. The radar also feeds the rain alerts and widgets.",
        onClick = { open = true },
    )
    if (open) {
        var text by remember { mutableStateOf(key) }
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { onSet(text.trim()); open = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
            title = { Text("KNMI key") },
            text = {
                Column {
                    Text(
                        "Sign up for free at developer.dataplatform.knmi.nl, then ask for a key for the WMS service in " +
                            "the API catalogue. Paste it here. Leave it empty to use the shared access.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        text, { text = it }, singleLine = true, label = { Text("Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            },
        )
    }
}

/** A row that only says something. */
@Composable
private fun Info(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(RowPadding), verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = Color.White)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextFaint)
    }
}

private val RowPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp)

/**
 * A titled group of settings on one rounded surface: the grouped list of
 * current Android settings screens, so related choices read as one block.
 */
@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(
        title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp, start = 16.dp).semantics { heading() },
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.06f)),
    ) { content() }
}

@Composable
private fun UpdatesRows(
    update: UpdateState,
    onCheck: () -> Unit,
    onUpdate: () -> Unit,
) {
    val status = when (update) {
        UpdateState.Idle -> "Installed: ${BuildConfig.VERSION_NAME}. Tap to check GitHub for a newer release."
        UpdateState.Checking -> "Checking…"
        UpdateState.UpToDate -> "Rainerr ${BuildConfig.VERSION_NAME} is the latest version."
        is UpdateState.Available -> "Rainerr ${update.release.version} is available. Tap to download and install."
        is UpdateState.Downloading -> "Downloading ${(update.progress * 100).toInt()}%"
        is UpdateState.NeedsPermission -> "Allow Rainerr to install apps, then come back. The install continues by itself."
        is UpdateState.Failed -> update.message
    }
    val canUpdate = update is UpdateState.Available || update is UpdateState.NeedsPermission ||
        (update is UpdateState.Failed && update.release != null)
    Link(
        if (canUpdate) "Install update" else "Check for updates", status,
        onClick = { if (canUpdate) onUpdate() else onCheck() },
        enabled = update !is UpdateState.Checking && update !is UpdateState.Downloading,
    )
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Color.White)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextFaint)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** "Forecast cards": which cards the forecast page shows, and in what order. */
@Composable
private fun ForecastCardsRow(cards: List<CardSetting>, onEdit: ((List<CardSetting>) -> List<CardSetting>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = ForecastCards.normalize(cards)
    val shown = all.count { it.visible }
    Link(
        "Forecast cards",
        if (shown == all.size) "All shown. Tap to hide cards or change their order." else "$shown of ${all.size} shown. Tap to change.",
        onClick = { open = true },
    )
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Forecast cards") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "While it rains, the precipitation map moves up below the 14-day forecast.",
                    style = MaterialTheme.typography.bodySmall, color = TextFaint, modifier = Modifier.padding(bottom = 8.dp),
                )
                all.forEachIndexed { i, s ->
                    val card = s.id
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Up and down stacked, so the label keeps most of a narrow dialog.
                        Column {
                            IconButton(onClick = { onEdit { ForecastCards.move(it, card, -1) } }, enabled = i > 0, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.KeyboardArrowUp, "Move ${card.label} up")
                            }
                            IconButton(onClick = { onEdit { ForecastCards.move(it, card, 1) } }, enabled = i < all.lastIndex, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.KeyboardArrowDown, "Move ${card.label} down")
                            }
                        }
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .toggleable(value = s.visible, role = Role.Switch) { v -> onEdit { ForecastCards.setVisible(it, card, v) } }
                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(card.label, style = MaterialTheme.typography.bodyLarge)
                                Text(card.description, style = MaterialTheme.typography.bodySmall, color = TextFaint)
                            }
                            Switch(checked = s.visible, onCheckedChange = null)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { onEdit { ForecastCards.DEFAULT } }) { Text("Reset to default") } },
    )
}

@Composable
private fun <T> Choice(
    title: String,
    value: T,
    options: List<T>,
    label: (T) -> String,
    description: ((T) -> String)? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Link(title, label(value), onClick = { open = true })
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            // Picking an option applies it and closes the dialog, so the only button is a way out.
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                .selectable(selected = option == value, role = Role.RadioButton) { onSelect(option); open = false }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == value, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(label(option), style = MaterialTheme.typography.bodyLarge)
                                description?.invoke(option)?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = TextFaint)
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

/** Rain alert options, shown under the rain alerts switch while it is on. */
@Composable
private fun RainAlertRows(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    Column {
        Choice("How far ahead", settings.rainAlertLead, RainLead.entries, { it.label }) { v ->
            onChange { it.copy(rainAlertLead = v) }
        }
        Choice("Lightest rain worth an alert", settings.rainAlertMinimum, RainIntensity.entries, { it.label }, { it.description }) { v ->
            onChange { it.copy(rainAlertMinimum = v) }
        }
        Toggle("When rain stops", "While it rains, a silent countdown to the moment it stops.", settings.rainAlertStopping) { v ->
            onChange { it.copy(rainAlertStopping = v) }
        }
        Toggle(
            "Quiet hours",
            "No new alert between these times. A countdown that is already showing still updates, without sound.",
            settings.rainQuietHours,
        ) { v -> onChange { it.copy(rainQuietHours = v) } }
        if (settings.rainQuietHours) {
            TimeRow("Quiet from", settings.rainQuietFrom) { v -> onChange { it.copy(rainQuietFrom = v) } }
            TimeRow("Quiet until", settings.rainQuietTo) { v -> onChange { it.copy(rainQuietTo = v) } }
        }
    }
}

/** A time of day in minutes after midnight, picked in a dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeRow(title: String, minutes: Int, prefix: String = "", onSelect: (Int) -> Unit) {
    val is24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val m = minutes.mod(24 * 60)
    var open by remember { mutableStateOf(false) }
    Link(title, prefix + DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a").format(LocalTime.of(m / 60, m % 60)), onClick = { open = true })
    if (open) {
        val state = rememberTimePickerState(initialHour = m / 60, initialMinute = m % 60, is24Hour = is24h)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { onSelect(state.hour * 60 + state.minute); open = false }) { Text("Set") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
            title = { Text(title) },
            text = { TimePicker(state) },
        )
    }
}

/**
 * The rider's own limits for the riding outlook, the ride planner, the widgets and the watch. Stored in °C,
 * mm and km/h and shown in the chosen units.
 */
@Composable
private fun RidingRows(settings: AppSettings, onChange: ((RidingLimits) -> RidingLimits) -> Unit) {
    val r = settings.riding
    val fmt = remember(settings) { Format(settings, true) }
    Choice("Coolest comfortable", r.coolestC, RidingLimits.COOLEST_C, { fmt.tempWithUnit(it) }) { v ->
        onChange { it.copy(coolestC = v) }
    }
    Choice("Warmest comfortable", r.warmestC, RidingLimits.WARMEST_C, { fmt.tempWithUnit(it) }) { v ->
        onChange { it.copy(warmestC = v) }
    }
    Choice("Most rain you accept", r.rainMm, RidingLimits.RAIN_MM, { if (it <= 0.0) "None" else fmt.precip(it) }, {
        when {
            it <= 0.0 -> "A dry road only"
            it <= 0.2 -> "A trace that barely wets the road"
            it <= 0.5 -> "Light drizzle"
            it <= 1.0 -> "Drizzle or a short light shower"
            else -> "Light rain"
        }
    }) { v -> onChange { it.copy(rainMm = v) } }
    Choice("Too windy from", r.windyKmh, RidingLimits.WINDY_KMH, { fmt.wind(it) }) { v ->
        onChange { it.copy(windyKmh = v) }
    }
    Choice("Too gusty from", r.gustyKmh, RidingLimits.GUSTY_KMH, { fmt.wind(it) }) { v ->
        onChange { it.copy(gustyKmh = v) }
    }
    Toggle(
        "I ride only in daylight",
        "Best riding hours end at sunset, the ride planner marks times in the dark as less good, and rain or thunder at night does not spoil a riding day.",
        r.darkCounts,
    ) { v -> onChange { it.copy(darkCounts = v) } }
    if (r.darkCounts) {
        Toggle(
            "Include twilight",
            "Best riding hours can start an hour before sunrise and run until two hours after sunset.",
            r.twilight,
        ) { v -> onChange { it.copy(twilight = v) } }
    }
    val defaults = RidingLimits()
    Link(
        "Reset riding limits", "The defaults: good means ${Riding.goodMeans(defaults, fmt)}, in daylight.",
        onClick = { onChange { defaults } }, enabled = r != defaults,
    )
}
