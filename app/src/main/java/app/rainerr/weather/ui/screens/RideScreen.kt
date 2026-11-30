package app.rainerr.weather.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rainerr.weather.R
import app.rainerr.weather.data.GeoResult
import app.rainerr.weather.data.LatLon
import app.rainerr.weather.data.Radar
import app.rainerr.weather.data.Route
import app.rainerr.weather.data.Routing
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.RidePlanner
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.ui.Page
import app.rainerr.weather.ui.RideEnd
import app.rainerr.weather.ui.RidePlan
import app.rainerr.weather.ui.RideStatus
import app.rainerr.weather.ui.RideUi
import app.rainerr.weather.ui.SearchState
import app.rainerr.weather.ui.components.GlassCard
import app.rainerr.weather.ui.components.rideStepColor
import app.rainerr.weather.ui.theme.CardStroke
import app.rainerr.weather.ui.theme.LitEdge
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Weather along a motorcycle ride from A to B: where on the route it rains, gets cold or windy at the
 * moment you get there, and the best times to leave over the next two days.
 */
@Composable
fun RideScreen(
    ride: RideUi,
    pages: List<Page>,
    fmt: Format,
    onBack: () -> Unit,
    onEdit: (RideEnd?) -> Unit,
    onQuery: (String) -> Unit,
    onPick: (GeoResult) -> Unit,
    onPickSaved: (SavedLocation) -> Unit,
    onSwap: () -> Unit,
    onAvoidMotorways: (Boolean) -> Unit,
    onSelect: (Long) -> Unit,
    /** Checks the route and its weather; nothing is fetched before this is tapped. */
    onCheck: () -> Unit,
) {
    BackHandler(enabled = ride.editing != null) { onEdit(null) }
    val zone = ZoneId.systemDefault()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = { if (ride.editing != null) onEdit(null) else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text(
                when (ride.editing) {
                    RideEnd.FROM -> "Where do you start?"
                    RideEnd.TO -> "Where are you going?"
                    null -> "Plan a ride"
                },
                style = MaterialTheme.typography.titleLarge, color = Color.White,
            )
        }
        if (ride.editing != null) {
            PlaceSearch(ride, pages, onQuery, onPick, onPickSaved)
            return@Column
        }
        val plan = (ride.status as? RideStatus.Ready)?.plan
        val selected = plan?.let { p -> ride.departure?.let { RidePlanner.nearest(p.outlooks, it) } ?: p.outlooks.first() }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = maxOf(16.dp, (maxWidth - 640.dp) / 2)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { RouteCard(ride, plan, fmt, onEdit, onSwap, onAvoidMotorways, onCheck) }
                when (val s = ride.status) {
                    RideStatus.Idle -> item {
                        Text(
                            "Pick where you start and where you are going, then tap Check the ride. Rainerr checks the weather " +
                                "at each stretch of the route for the moment you get there, and finds the best time to leave.",
                            style = MaterialTheme.typography.bodyMedium, color = TextDim, modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    is RideStatus.Loading -> item {
                        Text(s.step, color = TextDim, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp))
                    }
                    is RideStatus.Failed -> item {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(s.message, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    is RideStatus.Ready -> {
                        item { RouteMap(s.plan.route, selected?.checks, Modifier.fillMaxWidth()) }
                        item { WhenCard(s.plan, selected!!, fmt, zone, onSelect) }
                        item { AlongCard(selected!!, s.plan, ride, fmt, zone) }
                        item {
                            Text(
                                "Route: ${s.plan.route.source}, © OpenStreetMap contributors. Forecast: Open-Meteo. " +
                                    "Times assume the routed riding time without breaks; only the two end points are sent to the route service.",
                                style = MaterialTheme.typography.labelSmall, color = TextFaint,
                                modifier = Modifier.padding(horizontal = 4.dp).navigationBarsPadding(),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---- Choosing the ends -------------------------------------------------------------------------------

@Composable
private fun RouteCard(
    ride: RideUi, plan: RidePlan?, fmt: Format, onEdit: (RideEnd?) -> Unit, onSwap: () -> Unit, onAvoid: (Boolean) -> Unit,
    onCheck: () -> Unit,
) {
    GlassCard(null) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // A small line from start to end on the left, as on a ticket.
                Canvas(Modifier.width(14.dp).height(76.dp)) {
                    val x = size.width / 2
                    drawLine(Color.White.copy(alpha = 0.35f), Offset(x, 16.dp.toPx()), Offset(x, size.height - 16.dp.toPx()), 2.dp.toPx())
                    drawCircle(Color(0xFF7BE0A1), 5.dp.toPx(), Offset(x, 14.dp.toPx()))
                    drawCircle(Color.White, 5.dp.toPx(), Offset(x, size.height - 14.dp.toPx()))
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    EndRow("From", ride.from?.name, "Choose a start") { onEdit(RideEnd.FROM) }
                    EndRow("To", ride.to?.name, "Choose a destination") { onEdit(RideEnd.TO) }
                }
                IconButton(onClick = onSwap, enabled = ride.from != null || ride.to != null) {
                    Icon(painterResource(R.drawable.ic_swap_vert), "Swap start and destination", tint = Color.White)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Switch) { onAvoid(!ride.avoidMotorways) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Avoid motorways", style = MaterialTheme.typography.bodyLarge, color = Color.White)
                    Text(
                        plan?.let { "${fmt.distance(it.route.distanceM)} · ${duration(it.route.durationS.toLong())} riding" }
                            ?: "Prefers country roads",
                        style = MaterialTheme.typography.bodySmall, color = TextFaint,
                    )
                }
                Switch(checked = ride.avoidMotorways, onCheckedChange = onAvoid)
            }
            CheckButton(ride, plan, onCheck)
        }
    }
}

/**
 * "Check the ride" until there is a result; then when it was checked and "Check again", so an old
 * result is never mistaken for a fresh one.
 */
@Composable
private fun CheckButton(ride: RideUi, plan: RidePlan?, onCheck: () -> Unit) {
    val ready = ride.from != null && ride.to != null
    val loading = ride.status is RideStatus.Loading
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (plan != null && !loading) {
            Text(
                "Checked ${Format.age(plan.checkedAt)}", style = MaterialTheme.typography.bodySmall, color = TextFaint,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.OutlinedButton(
                onClick = onCheck, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
            ) { Text("Check again", color = Color.White) }
        } else {
            Button(
                onClick = onCheck, enabled = ready && !loading, modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White, contentColor = Color(0xFF1C3D6E),
                    disabledContainerColor = Color.White.copy(alpha = 0.25f), disabledContentColor = Color.White.copy(alpha = 0.7f),
                ),
            ) {
                if (loading) {
                    CircularProgressIndicator(Modifier.padding(end = 10.dp).size(18.dp), color = Color(0xFF1C3D6E), strokeWidth = 2.dp)
                    Text("Checking…")
                } else {
                    Icon(painterResource(R.drawable.ic_motorcycle), null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                    Text(if (ride.status is RideStatus.Failed) "Try again" else "Check the ride")
                }
            }
        }
    }
}

@Composable
private fun EndRow(label: String, name: String?, empty: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Change", onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextFaint)
        Text(name ?: empty, style = MaterialTheme.typography.titleMedium, color = if (name != null) Color.White else TextDim,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaceSearch(
    ride: RideUi, pages: List<Page>, onQuery: (String) -> Unit, onPick: (GeoResult) -> Unit, onPickSaved: (SavedLocation) -> Unit,
) {
    var query by rememberSaveable(ride.editing) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(ride.editing) { runCatching { focus.requestFocus() } }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it; onQuery(it) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
        placeholder = { Text("Search for a town or city") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = ""; onQuery("") }) { Icon(Icons.Filled.Close, "Clear") } },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedBorderColor = Color.White.copy(alpha = 0.6f), unfocusedBorderColor = CardStroke,
        ),
    )
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (query.trim().length >= 2) {
            when (val s = ride.search) {
                SearchState.Idle, SearchState.Loading -> item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
                }
                is SearchState.Failed -> item { Text(s.message, color = TextDim) }
                is SearchState.Results -> {
                    if (s.items.isEmpty()) item { Text("No places found for \"${query.trim()}\".", color = TextDim) }
                    items(s.items) { r ->
                        PlaceRow(r.name, listOf(r.region, r.country).filter { it.isNotBlank() }.joinToString(", "), false) { onPick(r) }
                    }
                }
            }
        } else {
            val saved = pages.map { it.location }.filter { !(it.lat == 0.0 && it.lon == 0.0) }
            if (saved.isNotEmpty()) {
                item { Text("Your places", style = MaterialTheme.typography.labelMedium, color = TextFaint, modifier = Modifier.padding(bottom = 4.dp)) }
                items(saved, key = { it.id }) { loc -> PlaceRow(loc.name, loc.region, loc.isDevice) { onPickSaved(loc) } }
            }
        }
    }
}

@Composable
private fun PlaceRow(name: String, region: String, isDevice: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isDevice) Icon(Icons.Filled.LocationOn, null, tint = Color.White, modifier = Modifier.padding(end = 6.dp).size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = Color.White)
            if (region.isNotBlank()) Text(region, style = MaterialTheme.typography.bodySmall, color = TextFaint)
        }
    }
}

// ---- When to go --------------------------------------------------------------------------------------

@Composable
private fun WhenCard(plan: RidePlan, selected: RidePlanner.Outlook, fmt: Format, zone: ZoneId, onSelect: (Long) -> Unit) {
    val windows = plan.windows
    val bestLevel = windows.firstOrNull()?.best?.level
    GlassCard("When to go", trailing = "Next 2 days") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                when (bestLevel) {
                    Riding.Level.GOOD -> "Good times to leave:"
                    Riding.Level.FAIR -> "No perfect time in the next two days. The best on offer:"
                    else -> "Poor riding all the way through the next two days. The least bad:"
                },
                style = MaterialTheme.typography.bodyMedium, color = TextDim,
            )
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                windows.sortedBy { it.from }.forEach { w ->
                    val chosen = selected.departure in w.from..w.to
                    val color = rideStepColor(w.best.step)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(if (chosen) color.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                            .then(if (chosen) Modifier.border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                                else Modifier.border(1.dp, LitEdge, RoundedCornerShape(16.dp)))
                            .clickable { onSelect(w.best.departure) }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            val span = if (w.to > w.from) "${when_(w.from, fmt, zone)} to ${fmt.clock(w.to, zone)}" else when_(w.from, fmt, zone)
                            Text("Leave $span", style = MaterialTheme.typography.titleSmall, color = Color.White)
                            Text(short(w.best, fmt), style = MaterialTheme.typography.bodySmall, color = TextDim, maxLines = 2)
                        }
                        if (w == windows.first()) {
                            Text("Best", style = MaterialTheme.typography.labelMedium, color = color,
                                modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
            Text("Or pick any departure:", style = MaterialTheme.typography.labelMedium, color = TextFaint,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
        }
        DepartureStrip(plan.outlooks, selected.departure, fmt, zone, onSelect)
    }
}

/**
 * Every half hour of the next two days as a bar, coloured from green to red by the worst point of the
 * ride (see [RidePlanner.Step]) and taller the better. The day and every third hour are marked above.
 * Tap a bar to see that departure.
 */
@Composable
private fun DepartureStrip(outlooks: List<RidePlanner.Outlook>, selected: Long, fmt: Format, zone: ZoneId, onSelect: (Long) -> Unit) {
    val measurer = rememberTextMeasurer()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val cell = 13.dp
    val cellPx = with(density) { cell.toPx() }
    val idx = outlooks.indexOfFirst { it.departure == selected }.coerceAtLeast(0)
    LaunchedEffect(idx, scroll.maxValue) {
        scroll.animateScrollTo((idx * cellPx - 120 * density.density).roundToInt().coerceIn(0, scroll.maxValue))
    }
    // Bar heights are relative to this scan: even when every departure is poor, the least bad stand out.
    val lo = outlooks.minOf { it.score }
    val hi = outlooks.maxOf { it.score }
    val dayStyle = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val hourStyle = TextStyle(color = TextFaint, fontSize = 10.sp)
    Box(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp)) {
        Canvas(
            Modifier.width(cell * outlooks.size).height(74.dp)
                .pointerInput(outlooks) {
                    detectTapGestures { o -> outlooks.getOrNull((o.x / cellPx).toInt())?.let { onSelect(it.departure) } }
                }
                .clearAndSetSemantics { contentDescription = "Departure times for the next two days. Use the suggestions above to choose." }
        ) {
            val barTop = 30.dp.toPx()
            val barMax = size.height - barTop
            val gap = 2.dp.toPx()
            outlooks.forEachIndexed { i, o ->
                val x = i * cellPx
                val t = Instant.ofEpochSecond(o.departure).atZone(zone)
                if (i == 0 || (t.hour == 0 && t.minute == 0)) {
                    val label = measurer.measure(if (i == 0) "Now" else fmt.weekdayShort(o.departure, zone), dayStyle)
                    drawText(label, topLeft = Offset(x, 0f))
                }
                if (t.minute == 0 && t.hour % 3 == 0 && i > 1) {
                    drawLine(Color.White.copy(alpha = 0.18f), Offset(x, 16.dp.toPx()), Offset(x, barTop - 2.dp.toPx()), 1.dp.toPx())
                    drawText(measurer.measure(fmt.hour(o.departure, zone), hourStyle), topLeft = Offset(x + 3.dp.toPx(), 15.dp.toPx()))
                }
                val rel = if (hi - lo < 0.01) 0.0 else (o.score - lo) / (hi - lo)
                val h = barMax * (1f - rel.toFloat() * 0.75f)
                val color = rideStepColor(o.step)
                drawRoundRect(color.copy(alpha = if (o.departure == selected) 1f else 0.75f),
                    Offset(x + gap / 2, size.height - h), Size(cellPx - gap, h), CornerRadius(3.dp.toPx()))
                if (o.departure == selected) {
                    drawRoundRect(Color.White, Offset(x - 1.dp.toPx(), barTop - 3.dp.toPx()),
                        Size(cellPx + 2.dp.toPx(), barMax + 3.dp.toPx()), CornerRadius(4.dp.toPx()), style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

// ---- Along the way -----------------------------------------------------------------------------------

@Composable
private fun AlongCard(o: RidePlanner.Outlook, plan: RidePlan, ride: RideUi, fmt: Format, zone: ZoneId) {
    val color = rideStepColor(o.step)
    GlassCard("Along the way") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Leave ${when_(o.departure, fmt, zone)} · arrive ${fmt.clock(o.arrival, zone)}",
                style = MaterialTheme.typography.titleMedium, color = Color.White)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_motorcycle), null, tint = color, modifier = Modifier.size(18.dp))
                Text(verdict(o, plan, fmt, zone), style = MaterialTheme.typography.bodyMedium, color = TextDim,
                    modifier = Modifier.padding(start = 8.dp))
            }
            // The ride in three figures.
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Temperature", if (fmt.tempValue(o.minTemp) == fmt.tempValue(o.maxTemp)) fmt.temp(o.minTemp) else "${fmt.temp(o.minTemp)} – ${fmt.temp(o.maxTemp)}")
                val snowy = o.checks.any { app.rainerr.weather.domain.Condition.sky(it.code) in setOf(app.rainerr.weather.domain.Sky.SNOW, app.rainerr.weather.domain.Sky.SLEET) }
                Stat(if (snowy) "Snow on the way" else "Rain on the way", if (o.rainMm < 0.05) "Dry" else fmt.precip(o.rainMm))
                Stat("Strongest gusts", o.checks.mapNotNull { it.gusts }.maxOrNull()?.let { fmt.wind(it) } ?: fmt.wind(o.checks.maxOf { it.wind }))
            }
            o.checks.forEachIndexed { i, c ->
                val name = when (i) {
                    0 -> ride.from?.name ?: "Start"
                    o.checks.lastIndex -> ride.to?.name ?: "Destination"
                    else -> "after ${dist(c.wp.km, fmt)}"
                }
                TimelineRow(c, name, first = i == 0, last = i == o.checks.lastIndex, fmt = fmt, zone = zone)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(label: String, value: String) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun TimelineRow(c: RidePlanner.Check, name: String, first: Boolean, last: Boolean, fmt: Format, zone: ZoneId) {
    val color = rideStepColor(c.step)
    Row(
        Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .clearAndSetSemantics {
                contentDescription = "${fmt.clock(c.time, zone)}, $name: ${Condition.label(c.code)}, ${fmt.temp(c.temp)}" +
                    (if (c.precip >= 0.1) ", ${fmt.precip(c.precip)} per hour" else "") +
                    (if (c.reasons.isNotEmpty()) ", ${c.reasons.joinToString(", ")}" else "")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(fmt.clock(c.time, zone), style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1,
            modifier = Modifier.width(if (fmt.clock(0, zone).length > 5) 74.dp else 52.dp))
        // The route as a line with a dot per point, coloured by how good the riding is there.
        Canvas(Modifier.width(18.dp).fillMaxHeight()) {
            val x = size.width / 2
            val line = Color.White.copy(alpha = 0.2f)
            if (!first) drawLine(line, Offset(x, 0f), Offset(x, size.height / 2), 2.dp.toPx())
            if (!last) drawLine(line, Offset(x, size.height / 2), Offset(x, size.height), 2.dp.toPx())
            drawCircle(color, (if (first || last) 6.dp else 4.5.dp).toPx(), Offset(x, size.height / 2))
        }
        Column(Modifier.weight(1f).padding(start = 8.dp, top = 7.dp, bottom = 7.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.reasons.isNotEmpty()) {
                Text(c.reasons.joinToString(", ").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall,
                    color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Image(painterResource(Condition.icon(c.code, c.isDay)), null, Modifier.size(26.dp))
        Column(Modifier.widthIn(min = 52.dp).padding(start = 6.dp), horizontalAlignment = Alignment.End) {
            Text(fmt.temp(c.temp), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            Text(
                if (c.precip >= 0.1) fmt.precip(c.precip) else fmt.wind(c.wind),
                style = MaterialTheme.typography.labelSmall, color = if (c.precip >= 0.1) Color(0xFF8AB4FF) else TextFaint, maxLines = 1,
            )
        }
    }
}

// ---- Map ---------------------------------------------------------------------------------------------

/** The map view that fits a route: OSM zoom level, screen pixels per world pixel and centre. */
private class MapFit(val z: Int, val scale: Double, val cx: Double, val cy: Double, val w: Float, val h: Float) {
    fun x(p: LatLon) = (w / 2 + (Radar.worldPx(p.lat, p.lon, z).first - cx) * scale).toFloat()
    fun y(p: LatLon) = (h / 2 + (Radar.worldPx(p.lat, p.lon, z).second - cy) * scale).toFloat()
    val tiles: List<Pair<Int, Int>> get() {
        val x0 = floor((cx - w / 2 / scale) / 256).toInt()
        val x1 = floor((cx + w / 2 / scale) / 256).toInt()
        val y0 = floor((cy - h / 2 / scale) / 256).toInt()
        val y1 = floor((cy + h / 2 / scale) / 256).toInt()
        return (x0..x1).flatMap { x -> (y0..y1).map { y -> x to y } }
    }

    companion object {
        fun of(points: List<LatLon>, w: Float, h: Float, density: Float): MapFit {
            val world = points.map { Radar.worldPx(it.lat, it.lon, 0) }
            val minX = world.minOf { it.first }; val maxX = world.maxOf { it.first }
            val minY = world.minOf { it.second }; val maxY = world.maxOf { it.second }
            val spanX = (maxX - minX).coerceAtLeast(1e-4)
            val spanY = (maxY - minY).coerceAtLeast(1e-4)
            val pad = 0.8
            // A tile shows at 150 to 300 dp: sharp enough to read, few enough to load fast.
            val base = density * 150.0 / 256
            val fit = minOf(w * pad / spanX, h * pad / spanY)
            val z = floor(ln(fit / base) / ln(2.0)).toInt().coerceIn(3, 14)
            val f = 2.0.pow(z)
            val scale = (fit / f).coerceIn(base, base * 2)
            return MapFit(z, scale, (minX + maxX) / 2 * f, (minY + maxY) / 2 * f, w, h)
        }
    }
}

@Composable
private fun RouteMap(route: Route, checks: List<RidePlanner.Check>?, modifier: Modifier) {
    val context = LocalContext.current
    BoxWithConstraints(modifier.height(230.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1B2531)).border(1.dp, LitEdge, RoundedCornerShape(24.dp))) {
        val density = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val fit = remember(route, w, h) { MapFit.of(route.points, w, h, density) }
        val tiles = remember(fit) { mutableStateMapOf<Pair<Int, Int>, ImageBitmap>() }
        LaunchedEffect(fit) {
            val wanted = fit.tiles
            for (t in wanted) Radar.cachedBaseTile(t.first, t.second, fit.z)?.let { tiles[t] = it }
            val gate = Semaphore(4)
            kotlinx.coroutines.coroutineScope {
                wanted.filter { it !in tiles }.forEach { t ->
                    launch { gate.withPermit { Radar.baseTile(context, t.first, t.second, fit.z)?.let { tiles[t] = it } } }
                }
            }
        }
        // Where each route point lies along the way, to colour it by the nearest checked point.
        val kms = remember(route) {
            val out = DoubleArray(route.points.size)
            for (i in 1 until route.points.size) out[i] = out[i - 1] + Routing.distanceM(route.points[i - 1], route.points[i]) / 1000
            out
        }
        val projected = remember(fit) {
            // Points closer than two pixels add nothing on screen.
            val out = ArrayList<Triple<Float, Float, Double>>()
            route.points.forEachIndexed { i, p ->
                val x = fit.x(p); val y = fit.y(p)
                val last = out.lastOrNull()
                if (last == null || i == route.points.lastIndex || kotlin.math.abs(last.first - x) + kotlin.math.abs(last.second - y) > 2 * density) {
                    out += Triple(x, y, kms[i])
                }
            }
            out
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val tilePx = (256 * fit.scale).toFloat()
            for ((xy, bmp) in tiles) {
                val dx = (w / 2 + (xy.first * 256 - fit.cx) * fit.scale).toFloat()
                val dy = (h / 2 + (xy.second * 256 - fit.cy) * fit.scale).toFloat()
                drawImage(bmp, dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()), dstSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1))
            }
            if (projected.size < 2) return@Canvas
            fun colorAt(km: Double): Color =
                checks?.minByOrNull { kotlin.math.abs(it.wp.km - km) }?.let { rideStepColor(it.step) } ?: Color.White
            // A dark casing under the line keeps it readable over any part of the map.
            val all = Path().apply { moveTo(projected[0].first, projected[0].second); projected.drop(1).forEach { lineTo(it.first, it.second) } }
            drawPath(all, Color.Black.copy(alpha = 0.55f), style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            var start = 0
            while (start < projected.size - 1) {
                val c = colorAt(projected[start].third)
                var end = start + 1
                while (end < projected.size - 1 && colorAt(projected[end].third) == c) end++
                val seg = Path().apply {
                    moveTo(projected[start].first, projected[start].second)
                    for (k in start + 1..end) lineTo(projected[k].first, projected[k].second)
                }
                drawPath(seg, c, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                start = end
            }
            checks?.drop(1)?.dropLast(1)?.forEach { ch ->
                val p = Offset(fit.x(ch.wp.pos), fit.y(ch.wp.pos))
                drawCircle(Color.Black.copy(alpha = 0.6f), 4.5.dp.toPx(), p)
                drawCircle(rideStepColor(ch.step), 3.dp.toPx(), p)
            }
            val a = Offset(projected.first().first, projected.first().second)
            val b = Offset(projected.last().first, projected.last().second)
            drawCircle(Color.White, 8.dp.toPx(), a); drawCircle(Color(0xFF2E9E5B), 5.5.dp.toPx(), a)
            drawCircle(Color.White, 8.dp.toPx(), b); drawCircle(Color(0xFF1B2531), 5.5.dp.toPx(), b)
        }
        Text("© OpenStreetMap", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}

// ---- Words -------------------------------------------------------------------------------------------

/** "10:30" today, "Thu 10:30" on another day. */
private fun when_(t: Long, fmt: Format, zone: ZoneId): String {
    val today = Instant.now().atZone(zone).toLocalDate()
    val d = Instant.ofEpochSecond(t).atZone(zone).toLocalDate()
    return when (d.toEpochDay() - today.toEpochDay()) {
        0L -> fmt.clock(t, zone)
        1L -> "tomorrow ${fmt.clock(t, zone)}"
        else -> "${fmt.weekdayShort(t, zone)} ${fmt.clock(t, zone)}"
    }
}

private fun duration(s: Long): String {
    val m = (s + 30) / 60
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
}

/** "Dry, 14 to 18°" or "Light rain, cool" for a suggestion. */
private fun short(o: RidePlanner.Outlook, fmt: Format): String {
    val temps = if (fmt.tempValue(o.minTemp) == fmt.tempValue(o.maxTemp)) fmt.temp(o.minTemp) else "${fmt.temp(o.minTemp)} to ${fmt.temp(o.maxTemp)}"
    val reasons = o.checks.flatMap { it.reasons }.distinct()
    return if (reasons.isEmpty()) "Dry all the way, $temps" else (reasons.take(3).joinToString(", ") + ", $temps").replaceFirstChar { it.uppercase() }
}

/** The ride in a sentence: what goes wrong, where and when. */
private fun verdict(o: RidePlanner.Outlook, plan: RidePlan, fmt: Format, zone: ZoneId): String {
    if (o.level == Riding.Level.GOOD) return "Good riding the whole way: dry, calm and between ${fmt.temp(o.minTemp)} and ${fmt.temp(o.maxTemp)}."
    val totalKm = plan.waypoints.last().km
    val issues = o.issues.sortedByDescending { it.level }
    // Whatever lasts the whole way is said once: "Snow and risk of ice the whole way".
    val whole = issues.filter { it.fromKm <= 0.5 && it.toKm >= totalKm - 0.5 }
    val parts = buildList {
        if (whole.isNotEmpty()) add(andList(whole.map { it.reason }).replaceFirstChar { it.uppercase() } + " the whole way")
        (issues - whole.toSet()).take(3 - size).forEach { i ->
            val what = i.reason.replaceFirstChar { it.uppercase() }
            val at = fmt.clock(i.time, zone)
            add(
                when {
                    i.fromKm == i.toKm -> "$what ${dist(i.fromKm, fmt)} in, around $at"
                    i.fromKm <= 0.5 -> "$what from the start to ${dist(i.toKm, fmt)}"
                    i.toKm >= totalKm - 0.5 -> "$what from ${dist(i.fromKm, fmt)} to the end, from $at"
                    else -> "$what from ${dist(i.fromKm, fmt)} to ${dist(i.toKm, fmt)}, from $at"
                }
            )
        }
    }
    return "${o.level.label} for riding. " + parts.joinToString(". ") + "."
}

/** "snow, sleet and fog" */
private fun andList(items: List<String>): String =
    if (items.size < 2) items.joinToString() else items.dropLast(1).joinToString(", ") + " and " + items.last()

/** Whole kilometres or miles: "after 26 km" reads better than "after 25.8 km". */
private fun dist(km: Double, fmt: Format): String =
    if (fmt.distance(1609.34).endsWith("mi")) "${(km / 1.60934).roundToInt()} mi" else "${km.roundToInt()} km"
