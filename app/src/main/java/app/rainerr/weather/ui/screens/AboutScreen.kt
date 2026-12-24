package app.rainerr.weather.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.rainerr.weather.BuildConfig
import app.rainerr.weather.core.R as CoreR
import app.rainerr.weather.ui.UpdateState
import app.rainerr.weather.ui.components.ChangeList
import app.rainerr.weather.ui.theme.NightField
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import app.rainerr.weather.update.Changelog

/** Version, what changed in each release, where the data comes from, and how the app treats your position. */
@Composable
fun AboutScreen(
    update: UpdateState,
    onBack: () -> Unit,
    onCheckUpdates: () -> Unit,
    onUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val changelog = remember { Changelog.load(context) }
    val uri = LocalUriHandler.current
    val repo = "https://github.com/${BuildConfig.UPDATE_REPO}"
    Column(Modifier.fillMaxSize().background(NightField).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("About", style = MaterialTheme.typography.titleLarge, color = Color.White)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Image(painterResource(CoreR.drawable.ic_w_partly_day), null, Modifier.size(64.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Rainerr", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = TextDim)
                }
            }
            Text(
                "Precise forecasts from ECMWF and Europe's best weather models. No ads, no tracking, no account.",
                style = MaterialTheme.typography.bodyMedium, color = TextDim, modifier = Modifier.padding(top = 16.dp),
            )

            if (!BuildConfig.PLAY) UpdateRow(update, onCheckUpdates, onUpdate)

            Heading("About me")
            Body("I'm Yuri Ihnatov, and I make Rainerr. It is a personal, non-commercial project: free, with no ads, no tracking and no account.")
            Link("My GitHub profile") { uri.openUri("https://github.com/${BuildConfig.UPDATE_REPO.substringBefore('/')}") }

            Heading("What's new")
            if (changelog.isEmpty()) {
                Body("The list of changes is on the releases page.")
            }
            changelog.forEachIndexed { i, entry ->
                Text(
                    if (i == 0) "Rainerr ${entry.version} (latest)" else "Rainerr ${entry.version}",
                    style = MaterialTheme.typography.titleSmall, color = Color.White,
                    modifier = Modifier.padding(top = if (i == 0) 4.dp else 16.dp, bottom = 4.dp),
                )
                ChangeList(entry.items)
            }
            Link("All releases on GitHub") { uri.openUri("$repo/releases") }

            Heading("Your privacy")
            Body(
                "Rainerr has no ads, no analytics and no account. Your position is rounded to about 100 m and only " +
                    "sent with the requests to the weather, radar and route services below. Places, settings and " +
                    "forecasts stay on this phone." +
                    if (BuildConfig.PLAY) "" else " Update checks and downloads go to GitHub."
            )

            Heading("Non-commercial use")
            Body(
                "Rainerr is free for personal and other non-commercial use, under the PolyForm Noncommercial License 1.0.0. " +
                    "The forecast and radar services it relies on are free on the same kind of terms."
            )
            Link("Read the license") { uri.openUri("$repo/blob/main/LICENSE.md") }

            Heading("Forecast data")
            Body(
                "Open-Meteo.com, with the models of ECMWF (IFS and AIFS), DWD (ICON), KNMI (HARMONIE), Météo-France (AROME), " +
                    "the UK Met Office and NOAA (GFS), and ERA5 for what is normal for the season. MET Norway for " +
                    "the model comparison and as a fallback. KNMI's radar nowcast for the next two hours of rain in the " +
                    "Netherlands and Belgium. All licensed under CC BY 4.0."
            )
            Body("Radar by RainViewer. Map tiles and route data © OpenStreetMap contributors. Ride routes by Valhalla (FOSSGIS), with OSRM as a fallback.")

            Heading("Icons")
            Body(
                "Weather icons are Rainerr's own. The motorcycle, swap and other interface icons come from Google " +
                    "Material Symbols (Apache License 2.0), the sunrise and sunset icons from Tabler Icons (MIT License)."
            )

            Link("Privacy policy") { uri.openUri("$repo/blob/main/docs/PRIVACY.md") }
            Link("Source code on GitHub") { uri.openUri(repo) }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun UpdateRow(update: UpdateState, onCheck: () -> Unit, onUpdate: () -> Unit) {
    val release = when (update) {
        is UpdateState.Available -> update.release
        is UpdateState.NeedsPermission -> update.release
        is UpdateState.Failed -> update.release
        else -> null
    }
    Column(Modifier.padding(top = 20.dp)) {
        if (release != null) {
            Text("Rainerr ${release.version} is available", style = MaterialTheme.typography.titleSmall, color = Color.White)
            val changes = remember(release.notes) { Changelog.releaseItems(release.notes) }
            if (changes.isNotEmpty()) ChangeList(changes, modifier = Modifier.padding(top = 6.dp))
            Button(
                onClick = onUpdate, modifier = Modifier.padding(top = 10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1C3D6E)),
            ) { Text("Install update") }
        } else {
            val status = when (update) {
                UpdateState.Checking -> "Checking…"
                UpdateState.UpToDate -> "You have the latest version."
                is UpdateState.Downloading -> "Downloading ${(update.progress * 100).toInt()}%"
                is UpdateState.Failed -> update.message
                else -> "Tap to check GitHub for a newer release."
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = update !is UpdateState.Checking && update !is UpdateState.Downloading, onClick = onCheck)
                    .padding(vertical = 8.dp)
            ) {
                Text("Check for updates", style = MaterialTheme.typography.bodyLarge, color = Color.White)
                Text(status, style = MaterialTheme.typography.bodySmall, color = TextFaint)
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 28.dp, bottom = 6.dp),
    )
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Link(text: String, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
    )
}
