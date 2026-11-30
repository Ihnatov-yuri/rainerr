package app.rainerr.weather.ui.screens

import androidx.compose.foundation.Image
import app.rainerr.weather.ui.theme.skyColors
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rainerr.weather.data.GeoResult
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.ui.Page
import app.rainerr.weather.ui.SearchState
import app.rainerr.weather.ui.UiState
import app.rainerr.weather.ui.theme.CardStroke
import app.rainerr.weather.ui.theme.LitEdge
import app.rainerr.weather.ui.theme.NightField
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint

@Composable
fun LocationsScreen(
    state: UiState,
    search: SearchState,
    autoFocusSearch: Boolean,
    onBack: () -> Unit,
    onQuery: (String) -> Unit,
    onAdd: (GeoResult) -> Unit,
    onRemove: (String) -> Unit,
    onMakePrimary: (String) -> Unit,
    onOpen: (String) -> Unit,
    onUseMyLocation: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocusSearch) { if (autoFocusSearch) runCatching { focus.requestFocus() } }
    val keyboard = LocalSoftwareKeyboardController.current
    var removing by remember { mutableStateOf<Page?>(null) }
    removing?.let { target ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${target.location.name}?") },
            text = {
                Text(
                    if (target.location.isDevice) "Rainerr stops following your position. You can turn it back on from this screen."
                    else "You can add it again with the search."
                )
            },
            confirmButton = { TextButton(onClick = { onRemove(target.location.id); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
    val context = LocalContext.current
    val fmt = remember(state.settings) { Format(state.settings, android.text.format.DateFormat.is24HourFormat(context)) }

    Column(
        Modifier.fillMaxSize().background(NightField).statusBarsPadding().imePadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("Locations", style = MaterialTheme.typography.titleLarge, color = Color.White)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; onQuery(it) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
            placeholder = { Text("Search for a city") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = ""; onQuery("") }) { Icon(Icons.Filled.Close, "Clear") }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedBorderColor = Color.White.copy(alpha = 0.6f), unfocusedBorderColor = CardStroke,
            ),
        )
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (query.trim().length >= 2) {
                when (search) {
                    SearchState.Idle, SearchState.Loading -> item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                    is SearchState.Failed -> item { Text(search.message, color = TextDim) }
                    is SearchState.Results -> {
                        if (search.items.isEmpty()) item {
                            Text("No places found for \"${query.trim()}\". Check the spelling or try a larger town nearby.", color = TextDim)
                        }
                        items(search.items) { r ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                                    onAdd(r); query = ""; onQuery("")
                                }.padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text(listOf(r.region, r.country).filter { it.isNotBlank() }.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall, color = TextFaint)
                                }
                                val saved = state.pages.any {
                                    !it.location.isDevice && kotlin.math.abs(it.location.lat - r.lat) < 0.01 &&
                                        kotlin.math.abs(it.location.lon - r.lon) < 0.01
                                }
                                Text(if (saved) "Open" else "Add", style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            } else {
                if (state.pages.none { it.location.isDevice }) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).border(1.dp, CardStroke, RoundedCornerShape(20.dp))
                                .clickable(enabled = !state.locating, onClick = onUseMyLocation).padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.locating) {
                                CircularProgressIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.LocationOn, null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Text(if (state.locating) "Finding your location…" else "Use my current location",
                                color = Color.White, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
                items(state.pages, key = { it.location.id }) { page ->
                    LocationRow(
                        page = page, isPrimary = page == state.pages.first(), fmt = fmt,
                        onOpen = { onOpen(page.location.id) },
                        onMakePrimary = { onMakePrimary(page.location.id) },
                        onRemove = { removing = page },
                    )
                }
                item {
                    Text(
                        if (state.pages.isEmpty()) "No locations yet. Search for a city above to see its forecast."
                        else "The first location is shown first and is used by the home screen widgets. Use the menu on a location to move it to the top or remove it.",
                        style = MaterialTheme.typography.bodySmall, color = TextFaint,
                        modifier = Modifier.padding(top = 8.dp).navigationBarsPadding(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationRow(page: Page, isPrimary: Boolean, fmt: Format, onOpen: () -> Unit, onMakePrimary: () -> Unit, onRemove: () -> Unit) {
    val f = page.forecast
    val cur = f?.let { Live.current(it) }
    val today = f?.let { Live.today(it) }
    // Each place wears its own sky, as on the forecast page; a neutral surface until its forecast is in.
    val background = cur?.let { c -> skyColors(Condition.sky(c.code), c.isDay).let { Brush.horizontalGradient(listOf(it.first, it.second)) } }
        ?: SolidColor(MaterialTheme.colorScheme.surfaceContainer)
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .border(1.dp, LitEdge, RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page.location.isDevice) {
                    Icon(Icons.Filled.LocationOn, null, tint = Color.White, modifier = Modifier.padding(end = 2.dp).size(16.dp))
                }
                Text(page.location.name, style = MaterialTheme.typography.titleMedium, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                when {
                    page.forecast == null && page.error != null -> page.error
                    isPrimary -> "Widget location"
                    else -> page.location.region.ifBlank { " " }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isPrimary && (page.forecast != null || page.error == null)) MaterialTheme.colorScheme.secondary else TextDim,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (cur != null) {
            Image(painterResource(Condition.icon(cur.code, cur.isDay)), null, Modifier.padding(start = 8.dp).size(34.dp))
            Column(Modifier.padding(start = 6.dp), horizontalAlignment = Alignment.End) {
                Text(fmt.temp(cur.temp), style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 1)
                if (today != null) {
                    Text("H ${fmt.temp(today.max)}  L ${fmt.temp(today.min)}", style = MaterialTheme.typography.labelSmall,
                        color = TextDim, maxLines = 1)
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Options for ${page.location.name}", tint = Color.White) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (!isPrimary) {
                    DropdownMenuItem(
                        text = { Text("Move to the top") }, onClick = { menu = false; onMakePrimary() },
                        leadingIcon = { Icon(Icons.Filled.Star, null) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Remove") }, onClick = { menu = false; onRemove() },
                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                )
            }
        }
    }
}
