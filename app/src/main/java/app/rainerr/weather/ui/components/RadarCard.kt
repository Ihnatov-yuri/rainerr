package app.rainerr.weather.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.rainerr.weather.data.Radar
import app.rainerr.weather.domain.Format
import app.rainerr.weather.ui.theme.RainBlue
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.roundToInt

private const val TILE_DP = 150f

/** How far the map is zoomed in when it opens: close enough to read the place names around the location. */
private const val HOME_ZOOM = 1.3f

/** Set while the full-screen map covers the forecast, so the sky behind it stops animating. */
val LocalSkyPause = staticCompositionLocalOf { mutableStateOf(false) }

/**
 * Draws base map tiles, one radar frame and the location marker. The view is centred on world pixel
 * ([cx], [cy]); the marker sits at ([markerX], [markerY]), by default the centre. [zoom] scales the tiles.
 */
@Composable
fun RadarCanvas(
    cx: Double,
    cy: Double,
    tiles: List<Pair<Int, Int>>,
    base: Map<Pair<Int, Int>, ImageBitmap>,
    radarTile: (Int, Int) -> ImageBitmap?,
    modifier: Modifier,
    zoom: Float = 1f,
    markerX: Double = cx,
    markerY: Double = cy,
) = RadarCanvas({ cx }, { cy }, { zoom }, { tiles }, base, radarTile, modifier, markerX, markerY)

/**
 * The view is passed as lambdas that are only read while drawing, so dragging and zooming redraw
 * the canvas without recomposing anything.
 */
@Composable
private fun RadarCanvas(
    cx: () -> Double,
    cy: () -> Double,
    zoom: () -> Float,
    tiles: () -> List<Pair<Int, Int>>,
    base: Map<Pair<Int, Int>, ImageBitmap>,
    radarTile: (Int, Int) -> ImageBitmap?,
    modifier: Modifier,
    markerX: Double,
    markerY: Double,
) {
    Canvas(modifier) {
        val scale = TILE_DP.dp.toPx() * zoom() / 256f
        val originX = size.width / 2 - (cx() * scale).toFloat()
        val originY = size.height / 2 - (cy() * scale).toFloat()
        val tilePx = (256 * scale).roundToInt() + 1
        for ((x, y) in tiles()) {
            val dst = IntOffset((originX + x * 256 * scale).roundToInt(), (originY + y * 256 * scale).roundToInt())
            base[x to y]?.let { drawImage(it, dstOffset = dst, dstSize = IntSize(tilePx, tilePx)) }
            radarTile(x, y)?.let { drawImage(it, dstOffset = dst, dstSize = IntSize(tilePx, tilePx), alpha = 0.9f) }
        }
        val c = Offset(originX + (markerX * scale).toFloat(), originY + (markerY * scale).toFloat())
        drawCircle(RainBlue.copy(alpha = 0.25f), 16.dp.toPx(), c)
        drawCircle(Color.White, 7.dp.toPx(), c)
        drawCircle(Color(0xFF2F80ED), 5.dp.toPx(), c)
        drawCircle(Color.White, 7.dp.toPx(), c, style = Stroke(1.dp.toPx()))
    }
}

/** Only the tiles that intersect a view of [widthDp] x [heightDp] centred on world pixel ([cx], [cy]). */
fun radarTilesAround(cx: Double, cy: Double, widthDp: Float = 400f, heightDp: Float = 360f): List<Pair<Int, Int>> {
    val halfW = widthDp / 2 / TILE_DP * 256
    val halfH = heightDp / 2 / TILE_DP * 256
    val x0 = floor((cx - halfW) / 256).toInt()
    val x1 = floor((cx + halfW) / 256).toInt()
    val y0 = floor((cy - halfH) / 256).toInt()
    val y1 = floor((cy + halfH) / 256).toInt()
    return (x0..x1).flatMap { x -> (y0..y1).map { y -> x to y } }
}

/**
 * Precipitation radar for the last two hours. In the card it is a still map that plays once;
 * [interactive] adds dragging and pinch zoom and loops the animation (full-screen view).
 */
@Composable
private fun RadarMap(
    lat: Double, lon: Double, fmt: Format, zone: ZoneId, interactive: Boolean, modifier: Modifier,
    onTap: (() -> Unit)? = null, onTime: (String?) -> Unit = {},
    /** Off for a page that is not in view: it shows the latest frame and leaves the history for later. */
    history: Boolean = true,
) {
    val context = LocalContext.current
    // All state is keyed on the location so a moved "my location" starts from a clean slate.
    // A recent frame list is reused, so a card that scrolls back into view shows its map straight away.
    var frames by remember(lat, lon) { mutableStateOf(Radar.cachedFrames().orEmpty()) }
    var failed by remember(lat, lon) { mutableStateOf(false) }
    val base = remember(lat, lon) { mutableStateMapOf<Pair<Int, Int>, ImageBitmap>() }
    val radar = remember(lat, lon) { mutableStateMapOf<Triple<Long, Int, Int>, ImageBitmap>() }
    var frameIdx by remember(lat, lon) { mutableIntStateOf((frames.size - 1).coerceAtLeast(0)) }
    var playing by remember(lat, lon) { mutableStateOf(false) }
    // The card plays its loop once per location, not every time it scrolls back into view.
    var autoPlayed by rememberSaveable(lat, lon) { mutableStateOf(false) }
    var latestReady by remember(lat, lon) { mutableStateOf(false) }
    var attempt by remember(lat, lon) { mutableIntStateOf(0) }

    val (homeX, homeY) = remember(lat, lon) { Radar.worldPx(lat, lon) }
    var cx by remember(lat, lon) { mutableDoubleStateOf(homeX) }
    var cy by remember(lat, lon) { mutableDoubleStateOf(homeY) }
    var zoom by remember(lat, lon) { mutableFloatStateOf(HOME_ZOOM) }
    val world = 256.0 * (1 shl Radar.ZOOM)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lat, lon, attempt, lifecycle) {
        failed = false
        // Asked again when the app comes back and every few minutes in view: the card stays composed, and
        // a map that is hours old under a fresh forecast looks current.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val list = runCatching { Radar.frames() }.getOrNull()
                failed = list.isNullOrEmpty()
                if (!list.isNullOrEmpty() && list != frames) { frames = list; frameIdx = list.lastIndex }
                delay(5 * 60_000L)
            }
        }
    }
    LaunchedEffect(frames, frameIdx) { onTime(frames.getOrNull(frameIdx)?.let { fmt.clock(it.time, zone) }) }

    BoxWithConstraints(modifier.background(Color(0xFF1E2228))) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value
        val pxPerWorld = with(LocalDensity.current) { TILE_DP.dp.toPx() } / 256f
        // Changes only when the view crosses a tile edge, so a drag does not recompose on every move.
        val tiles by remember(lat, lon, widthDp, heightDp) {
            derivedStateOf(structuralEqualityPolicy()) { radarTilesAround(cx, cy, widthDp / zoom, heightDp / zoom) }
        }

        // Loads what the current view needs; panning or zooming restarts it for the new tiles only.
        LaunchedEffect(frames, tiles, history) {
            if (frames.isEmpty()) return@LaunchedEffect
            // Tiles that are already decoded are shown immediately, with no coroutine per tile.
            for (t in tiles) if (t !in base) Radar.cachedBaseTile(t.first, t.second)?.let { base[t] = it }
            frames.lastOrNull()?.let { f ->
                for ((x, y) in tiles) {
                    val key = Triple(f.time, x, y)
                    if (key !in radar) Radar.cachedRadarTile(f, x, y)?.let { radar[key] = it }
                }
            }
            if (interactive) delay(150) // Let a drag settle before fetching.
            val visible = tiles.toSet()
            radar.keys.filter { (it.second to it.third) !in visible }.forEach { radar.remove(it) }
            base.keys.filter { it !in visible }.forEach { base.remove(it) }
            // A large view keeps fewer history frames in memory.
            val wanted = if (!history) frames.takeLast(1) else if (tiles.size > 24) frames.takeLast(7) else frames
            val gate = Semaphore(6)
            coroutineScope {
                tiles.filter { it !in base }.map { (x, y) ->
                    async { gate.withPermit { Radar.baseTile(context, x, y)?.let { base[x to y] = it } } }
                }.awaitAll()
                // Newest frame first so the map is useful immediately, then the history for the animation.
                for (frame in wanted.reversed()) {
                    for ((x, y) in tiles) {
                        val key = Triple(frame.time, x, y)
                        if (key !in radar) Radar.cachedRadarTile(frame, x, y)?.let { radar[key] = it }
                    }
                    tiles.filter { Triple(frame.time, it.first, it.second) !in radar }.map { (x, y) ->
                        async { gate.withPermit { Radar.radarTile(frame, x, y)?.let { radar[Triple(frame.time, x, y)] = it } } }
                    }.awaitAll()
                    if (frame == frames.last()) latestReady = true
                }
            }
            // The card plays the loop once when everything is there.
            if (!interactive && history && !autoPlayed && frameIdx == frames.lastIndex) { autoPlayed = true; playing = true }
        }

        // Card: one pass, oldest to newest. Full screen: loops with a pause on the latest frame.
        LaunchedEffect(playing, frames) {
            if (!playing || frames.isEmpty()) return@LaunchedEffect
            do {
                for (i in frames.indices) {
                    frameIdx = i
                    delay(if (i == frames.lastIndex) (if (interactive) 1400L else 0L) else 450L)
                }
            } while (interactive)
            playing = false
        }

        var gestures = Modifier.fillMaxSize()
        // The card's map is kept as one texture: the animated sky behind it and scrolling then cost
        // a single copy per frame instead of redrawing every tile.
        if (!interactive) gestures = gestures.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        if (interactive) {
            gestures = gestures.pointerInput(lat, lon) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(0.75f, 3f)
                    cx -= pan.x / (pxPerWorld * zoom)
                    cy = (cy - pan.y / (pxPerWorld * zoom)).coerceIn(0.0, world)
                }
            }
        } else if (onTap != null) {
            gestures = gestures.clickable(
                enabled = failed || frames.isNotEmpty(), onClickLabel = if (failed) "Try again" else "Open the map",
            ) { if (failed) attempt++ else onTap() }
        }
        RadarCanvas(
            { cx }, { cy }, { zoom }, { tiles }, base,
            { x, y -> frames.getOrNull(frameIdx)?.let { f -> radar[Triple(f.time, x, y)] } },
            gestures, homeX, homeY,
        )

        if (failed) {
            Text(
                "Radar unavailable. Tap to try again.", color = TextDim,
                modifier = Modifier.align(Alignment.Center).clickable { attempt++ }.padding(12.dp),
            )
        } else if (!latestReady) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = Color.White.copy(alpha = 0.8f), strokeWidth = 2.dp)
        }

        if (!failed && frames.isNotEmpty()) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (interactive) {
                        // Back to the location after exploring.
                        MapButton("Back to the location", onClick = { cx = homeX; cy = homeY; zoom = HOME_ZOOM }) {
                            Icon(Icons.Filled.LocationOn, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    Box(Modifier.weight(1f))
                    MapButton(if (playing) "Pause" else "Play the last 2 hours", onClick = { playing = !playing }) {
                        if (playing) {
                            Canvas(Modifier.size(14.dp)) {
                                val w = size.width * 0.3f
                                drawRect(Color.White, Offset(size.width * 0.12f, 0f), Size(w, size.height))
                                drawRect(Color.White, Offset(size.width * 0.58f, 0f), Size(w, size.height))
                            }
                        } else {
                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                }
                if (frames.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)) {
                        frames.indices.forEach { i ->
                            Box(
                                Modifier.weight(1f).fillMaxSize().padding(horizontal = 1.dp).clip(RoundedCornerShape(2.dp))
                                    .background(if (i <= frameIdx) Color.White else Color.White.copy(alpha = 0.25f))
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The radar's colour scale (RainViewer "universal blue"), light to heavy. */
private val RadarScale = listOf(
    Color(0xFF88DDEE), Color(0xFF0099CC), Color(0xFF0055AA), Color(0xFFFFEE00), Color(0xFFFF9900), Color(0xFFFF4400), Color(0xFFCC0000),
)

/** Round 44 dp button on top of the map. */
@Composable
private fun MapButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color(0x99000000))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Map card on the forecast page. The card itself does not capture drags, so the page keeps scrolling;
 * a tap opens the full-screen map that can be dragged and zoomed.
 */
@Composable
fun RadarCard(
    lat: Double, lon: Double, fmt: Format, zone: ZoneId = ZoneId.systemDefault(), active: Boolean = true,
    /**
     * No precipitation at the location now or in the next hours. The map is then lower and says so:
     * an empty map is not a puzzle and does not take half a screen.
     */
    dry: Boolean = false,
) {
    var time by remember(lat, lon) { mutableStateOf<String?>(null) }
    var fullScreen by remember { mutableStateOf(false) }
    val skyPause = LocalSkyPause.current
    DisposableEffect(fullScreen) {
        skyPause.value = fullScreen
        onDispose { skyPause.value = false }
    }
    GlassCard("Precipitation map", trailing = time) {
        Column(Modifier.padding(horizontal = 12.dp)) {
            Box {
                RadarMap(
                    lat, lon, fmt, zone, interactive = false,
                    modifier = Modifier.fillMaxWidth().aspectRatio(if (dry) 2f else 1.15f).clip(RoundedCornerShape(16.dp)),
                    onTap = { fullScreen = true }, onTime = { time = it }, history = active,
                )
                if (dry) {
                    Text(
                        "No rain here now", style = MaterialTheme.typography.labelMedium, color = Color.White,
                        modifier = Modifier.padding(10.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            // What the colours mean, from a light shower to a downpour.
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Light", style = MaterialTheme.typography.labelSmall, color = TextDim)
                Box(
                    Modifier.padding(horizontal = 8.dp).weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                        .background(Brush.horizontalGradient(RadarScale))
                )
                Text("Heavy", style = MaterialTheme.typography.labelSmall, color = TextDim)
            }
            Text(
                "Tap to explore · RainViewer · © OpenStreetMap",
                style = MaterialTheme.typography.labelSmall, color = TextFaint, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    if (fullScreen) {
        Dialog(onDismissRequest = { fullScreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            var fullTime by remember { mutableStateOf<String?>(null) }
            Box(Modifier.fillMaxSize().background(Color(0xFF1E2228))) {
                RadarMap(lat, lon, fmt, zone, interactive = true, modifier = Modifier.fillMaxSize().systemBarsPadding(), onTime = { fullTime = it })
                Row(
                    Modifier.fillMaxWidth().systemBarsPadding().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                        IconButton(onClick = { fullScreen = false }) { Icon(Icons.Filled.Close, "Close the map", tint = Color.White) }
                    }
                    Text(
                        listOfNotNull("Precipitation, past 2 hours", fullTime).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge, color = Color.White,
                        modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
