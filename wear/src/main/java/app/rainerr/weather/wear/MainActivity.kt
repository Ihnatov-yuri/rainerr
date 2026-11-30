package app.rainerr.weather.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Feels
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Riding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Dim = Color(0xFFB4C0CE)
private val RainBlue = Color(0xFF6CB4FF)
private val RideGreen = Color(0xFF7BD88F)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { AppScaffold { WeatherScreen() } } }
    }

    /** Opening the app checks for a newer copy from the phone and, failing that, fetches one. */
    fun refresh() {
        lifecycleScope.launch {
            WatchData.pullFromPhone(this@MainActivity)
            WatchData.refreshIfStale(this@MainActivity)
        }
    }
}

@Composable
private fun WeatherScreen() {
    val context = LocalContext.current
    val payload by WatchData.payload.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { WatchData.current(context) }
    // Kept moving: the activity can stay alive for hours without a new forecast from the phone.
    var now by remember { mutableLongStateOf(WatchData.nowSec()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        now = WatchData.nowSec()
        (context as? MainActivity)?.refresh()
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = WatchData.nowSec()
        }
    }

    val listState = rememberTransformingLazyColumnState()
    // Items shrink and fade as they reach the round edge, instead of running out of the screen.
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { padding ->
        TransformingLazyColumn(state = listState, contentPadding = padding) {
            val p = payload
            if (p == null) {
                item {
                    Text(
                        "Open Rainerr on your phone to choose a place. The watch shows the first one.",
                        textAlign = TextAlign.Center, modifier = Modifier.edge(this, spec).fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
                return@TransformingLazyColumn
            }
            val f = p.forecast
            val fmt = context.format(p.settings)
            val zone = Live.zone(f)

            item { ListHeader(Modifier.edge(this, spec)) { Text(p.location.name) } }
            item { Now(p, fmt, now, Modifier.edge(this, spec)) }
            item {
                val wet = WatchText.rain(f, fmt, now).wet
                Text(
                    WatchText.rainSentence(f, fmt, now), color = if (wet) RainBlue else Dim, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.edge(this, spec).fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
            item { ListHeader(Modifier.edge(this, spec)) { Text("Next hours") } }
            items(Live.upcomingHours(f, now).take(12).size) { i ->
                val h = Live.upcomingHours(f, now)[i]
                Line(
                    Modifier.edge(this, spec),
                    label = if (i == 0) "Now" else fmt.hourFull(h.time, zone),
                    icon = Condition.icon(h.code, h.isDay),
                    value = fmt.temp(h.temp),
                    extra = h.precipProb?.takeIf { it >= 20 }?.let { "$it%" },
                )
            }
            item { ListHeader(Modifier.edge(this, spec)) { Text("Days") } }
            val days = Live.days(f, now)
            items(days.size) { i ->
                val d = days[i]
                // Short weekdays: "Tomorrow" does not fit beside the icon and both temperatures.
                DayLine(
                    Modifier.edge(this, spec),
                    label = if (i == 0) "Today" else fmt.weekdayShort(d.date, zone),
                    icon = Condition.icon(d.code, true),
                    high = fmt.temp(d.max),
                    low = fmt.temp(d.min),
                    ride = p.settings.ridingTag && Riding.day(d, p.settings.riding).level == Riding.Level.GOOD,
                )
            }
            item {
                Text(
                    Format.ago(f.fetchedAt), color = Dim, style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center, modifier = Modifier.edge(this, spec).fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Now(p: WatchPayload, fmt: Format, now: Long, modifier: Modifier) {
    val f = p.forecast
    val cur = Live.current(f, now)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(Condition.icon(cur.code, cur.isDay)), null, Modifier.size(52.dp))
            Spacer(Modifier.width(8.dp))
            Text(fmt.temp(cur.temp), fontSize = 44.sp, fontWeight = FontWeight.Medium)
        }
        Text(Condition.label(cur.code), textAlign = TextAlign.Center)
        val details = listOfNotNull(
            WatchText.highLow(f, fmt, now),
            Feels.now(cur).takeIf { fmt.tempValue(it) != fmt.tempValue(cur.temp) }?.let { "feels ${fmt.temp(it)}" },
        ).joinToString(" · ")
        if (details.isNotEmpty()) Text(details, color = Dim, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Line(modifier: Modifier, label: String, icon: Int, value: String, extra: String?) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f), maxLines = 1)
        if (extra != null) Text(extra, color = RainBlue, style = MaterialTheme.typography.bodySmall)
        Image(painterResource(icon), null, Modifier.size(24.dp))
        Text(value, maxLines = 1)
    }
}

/** The list's edge treatment for one item: its height and look follow its place on the round screen. */
private fun Modifier.edge(item: TransformingLazyColumnItemScope, spec: TransformationSpec): Modifier =
    transformedHeight(item, spec).graphicsLayer {
        val progress = with(item) { scrollProgress }
        with(spec) {
            applyContainerTransformation(progress)
            applyContentTransformation(progress)
        }
    }

@Composable
private fun DayLine(modifier: Modifier, label: String, icon: Int, high: String, low: String, ride: Boolean) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f), maxLines = 1)
        if (ride) {
            Image(
                painterResource(R.drawable.ic_motorcycle), "Good for a ride", Modifier.size(18.dp),
                colorFilter = ColorFilter.tint(RideGreen),
            )
        }
        Image(painterResource(icon), null, Modifier.size(24.dp))
        Text(high, maxLines = 1)
        Text(low, color = Dim, maxLines = 1)
    }
}
