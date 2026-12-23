package app.rainerr.weather.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedButton
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import app.rainerr.weather.domain.DetailTile
import app.rainerr.weather.domain.DetailTiles
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.provider.Settings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import app.rainerr.weather.data.Current
import app.rainerr.weather.data.Day
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.Hour
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.domain.Agreement
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Feels
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Moon
import androidx.compose.foundation.layout.BoxWithConstraints
import app.rainerr.weather.domain.RidePlanner
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.R
import app.rainerr.weather.domain.Sky
import app.rainerr.weather.ui.theme.CardStroke
import app.rainerr.weather.ui.theme.CardVeil
import app.rainerr.weather.ui.theme.LitEdge
import app.rainerr.weather.ui.theme.RainBlue
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import java.time.Instant
import kotlinx.coroutines.delay
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val CardShape = RoundedCornerShape(24.dp)

/**
 * How the cards are drawn; set once for the forecast from the appearance settings and the sky.
 * [raindrops] lets rain land on the cards, [wetness] says how hard it rains (1 = moderate) and
 * [animated] is off when the sky animation is switched off.
 */
data class Look(
    val veil: Color = CardVeil, val raindrops: Boolean = false, val largeTiles: Boolean = false,
    val wetness: Float = 1f, val animated: Boolean = true,
)

val LocalLook = staticCompositionLocalOf { Look() }

/**
 * Rain landing on a card, as on a window: many fine beads of water with a bright lower rim. Each one
 * appears, the larger ones settle a little, and after a while it dries off and another lands elsewhere.
 * The layer lies over the card in its own graphics layer, so the card's content is not redrawn.
 */
@Composable
private fun RainOnGlass(seed: Int, modifier: Modifier) {
    val look = LocalLook.current
    if (!look.raindrops) return
    val context = LocalContext.current
    val motionAllowed = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val time = remember { mutableFloatStateOf(0f) }
    if (look.animated && motionAllowed) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            // Beads change slowly, so a few updates a second are enough.
            while (true) { withFrameMillis { time.floatValue = (it - start) / 1000f }; delay(120) }
        }
    }
    val wetness = look.wetness
    Spacer(
        // Kept as one texture between updates: the animated sky then costs a single copy per card.
        modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
            // Offset so the card is already wet when it first appears.
            val t = time.floatValue + 60f
            val count = (size.width / density * (size.height / density) / 1500f * wetness).toInt().coerceIn(6, 80)
            for (i in 0 until count) {
                // A drop stays for a good while, so the card reads as wet rather than busy.
                val period = 14f + hash01(seed, i, 0) * 22f
                val local = t + hash01(seed, i, 1) * period
                val cycle = (local / period).toInt()
                val u = local - cycle * period
                // A new place for every landing.
                val x = hash01(seed + cycle * 31, i, 2) * size.width
                var y = hash01(seed + cycle * 31, i, 3) * size.height
                val f = hash01(seed + cycle * 31, i, 4)
                // Mostly fine beads with a few larger drops.
                val full = (1.1f + f * f * f * 3.2f) * density
                val alpha = ((period - u) / 3f).coerceIn(0f, 1f) * (u / 0.35f).coerceIn(0f, 1f)
                // The larger drops settle a little lower after landing, then hold.
                if (f > 0.7f) y += ((u - 1f) * 2.5f).coerceIn(0f, 9f) * density * f
                val rx = full * (u / 0.35f).coerceIn(0.5f, 1f)
                val ry = rx * (1f + 0.25f * f)
                // Water bends the light: a faint dark body, brighter in its lower half, with a glint on top.
                // All filled shapes: an outlined rim reads as a stray letter next to text.
                drawOval(Color.Black.copy(alpha = 0.13f * alpha), Offset(x - rx, y - ry), Size(rx * 2, ry * 2))
                drawOval(Color.White.copy(alpha = 0.13f * alpha), Offset(x - rx * 0.78f, y - ry * 0.1f), Size(rx * 1.56f, ry * 1.0f))
                if (f > 0.4f) drawCircle(Color.White.copy(alpha = 0.3f * alpha), rx * 0.22f, Offset(x - rx * 0.3f, y - ry * 0.42f))
            }
        }
    )
}

@Composable
fun GlassCard(
    title: String?, modifier: Modifier = Modifier, trailing: String? = null,
    /** A control at the right of the heading, such as a switch. */
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val look = LocalLook.current
    Box(modifier.fillMaxWidth().clip(CardShape).background(look.veil).border(1.dp, LitEdge, CardShape)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            if (title != null) {
                Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // A plain sentence-case heading: the card's name, not an all-caps label above it.
                    Text(title, style = MaterialTheme.typography.titleSmall, color = TextDim, modifier = Modifier.weight(1f))
                    if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = TextFaint)
                    action?.invoke()
                }
            }
            content()
        }
        RainOnGlass(title.hashCode(), Modifier.matchParentSize())
    }
}

// ---- Hero ------------------------------------------------------------------------------------

@Composable
fun Hero(
    current: Current, today: Day?, fmt: Format, nowcast: String?,
    /** "3° colder than yesterday · 4° above normal" */
    compare: String? = null,
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fmt.temp(current.temp), style = MaterialTheme.typography.displayLarge, color = Color.White)
            Image(
                painterResource(Condition.icon(current.code, current.isDay)), contentDescription = null,
                modifier = Modifier.size(84.dp).padding(start = 4.dp),
            )
        }
        Text(Condition.label(current.code), style = MaterialTheme.typography.titleLarge, color = Color.White)
        val parts = buildList {
            // Only when it differs: "Feels like 18°" next to 18° says nothing.
            Feels.now(current).takeIf { fmt.tempValue(it) != fmt.tempValue(current.temp) }?.let { add("Feels like ${fmt.temp(it)}") }
            today?.let { add("H ${fmt.temp(it.max)}  L ${fmt.temp(it.min)}") }
        }
        if (parts.isNotEmpty()) {
            Text(parts.joinToString("  ·  "), style = MaterialTheme.typography.bodyLarge, color = TextDim,
                modifier = Modifier.padding(top = 4.dp))
        }
        if (compare != null) {
            Text(compare, style = MaterialTheme.typography.bodyMedium, color = TextFaint, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp, start = 24.dp, end = 24.dp))
        }
        if (nowcast != null) {
            Text(
                nowcast, style = MaterialTheme.typography.labelLarge, color = Color.White,
                modifier = Modifier
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(RainBlue.copy(alpha = 0.28f))
                    .border(1.dp, LitEdge, RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

// ---- Precipitation nowcast (15-minute bars) --------------------------------------------------

@Composable
fun NowcastCard(f: Forecast, fmt: Format, zone: ZoneId, now: Long = Live.nowSec()) {
    val pts = Live.upcomingNowcast(f, now).take(12)
    if (pts.none { it.precip >= 0.1 }) return
    val peak = pts.maxOf { it.precip }
    val max = maxOf(peak, 1.0)
    val total = pts.sumOf { it.precip }
    val span = if (pts.size >= 10) "3 hours" else "${pts.size * 15} min"
    GlassCard("Next $span", trailing = "per 15 min") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            // The amount in plain words: a bar chart alone does not say how wet it gets.
            Text(
                "About ${fmt.precip(total)} in total, ${Format.intensity(peak * 4)} at its peak.",
                style = MaterialTheme.typography.bodyMedium, color = TextDim, modifier = Modifier.padding(bottom = 12.dp),
            )
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                val gap = 4.dp.toPx()
                val bw = (size.width - gap * (pts.size - 1)) / pts.size
                val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                pts.forEachIndexed { i, p ->
                    // Anything measurable stays visible as a short bar.
                    val h = if (p.precip < 0.05) 0f
                    else ((p.precip / max).toFloat().coerceIn(0f, 1f) * size.height).coerceAtLeast(4.dp.toPx())
                    val x = i * (bw + gap)
                    drawRoundRect(Color.White.copy(alpha = 0.1f), Offset(x, 0f), Size(bw, size.height), radius)
                    if (h > 0f) drawRoundRect(RainBlue, Offset(x, size.height - h), Size(bw, h), radius)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text("Now", style = MaterialTheme.typography.labelSmall, color = TextFaint, modifier = Modifier.weight(1f))
                pts.getOrNull(pts.size / 2)?.let {
                    Text(fmt.clock(it.time - Live.NOWCAST_STEP, zone), style = MaterialTheme.typography.labelSmall, color = TextFaint,
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                }
                Text(fmt.clock(pts.last().time, zone), style = MaterialTheme.typography.labelSmall, color = TextFaint,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }
    }
}

// ---- Hourly with temperature curve -----------------------------------------------------------

/**
 * The next hours in one view: time, sky, chance of rain, the temperature as a curve, the amount of
 * precipitation as a bar, and the wind as an arrow with its speed. Rows for rain only take space when
 * some hour has rain to show, so a dry day stays calm and a wet one gets the detail.
 */
@Composable
fun HourlyCard(
    hours: List<Hour>, fmt: Format, zone: ZoneId, summary: String?, sunEvents: List<Pair<Long, Boolean>> = emptyList(),
    /** Changes when the forecast was updated; the row then slides back to "Now". */
    updatedAt: Long = 0,
    /** Draws how warm each hour feels as a dashed curve over the measured one. */
    feelsLike: Boolean = false,
    /** Shows the "Feels like" switch in the heading when set. */
    onToggleFeelsLike: (() -> Unit)? = null,
) {
    if (hours.isEmpty()) return
    val feels = remember(hours, feelsLike) { if (feelsLike) hours.map { Feels.forHour(it) } else null }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    val sunStyle = TextStyle(color = SunGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    // Sunrise and sunset get their own lane above the curve, so their badges never sit on a temperature.
    val sunShown = sunEvents.filter { (t, _) -> t >= hours.first().time && t <= hours.last().time }
    val sunrise = painterResource(R.drawable.ic_sunrise)
    val sunset = painterResource(R.drawable.ic_sunset)
    // From 15% up; below that a number under every icon is noise.
    fun chance(h: Hour): Int? = h.precipProb?.takeIf { it >= 15 }
    val anyChance = hours.any { chance(it) != null }
    val anyAmount = hours.any { (it.precip ?: 0.0) >= 0.1 }
    val anyWind = hours.any { it.windSpeed != null }
    val maxAmount = maxOf(hours.maxOf { it.precip ?: 0.0 }, 1.0)
    val timeH = 22.dp
    val iconH = 42.dp
    val chanceH = if (anyChance) 20.dp else 0.dp
    val sunLane = if (sunShown.isNotEmpty()) 28.dp else 0.dp
    val curveH = 70.dp + sunLane
    val rainH = if (anyAmount) 44.dp else 0.dp
    GlassCard("Hourly forecast") {
        if (summary != null) {
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = TextDim,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp))
        }
        BoxWithConstraints {
            // Whole columns fill the card exactly, so no hour is cut in half at the edge when the row is
            // at rest; the edges fade out to show that the row scrolls.
            val inner = maxWidth - 16.dp
            val itemW = inner / (inner / 56.dp).toInt().coerceAtLeast(4)
            val scroll = rememberScrollState()
            // After an update, and when the hour turns, the row starts at "Now" again.
            LaunchedEffect(updatedAt, hours.first().time) { scroll.animateScrollTo(0) }
            Row(
                Modifier
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val fade = 20.dp.toPx()
                        if (scroll.canScrollBackward) {
                            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = fade), blendMode = BlendMode.DstIn)
                        }
                        if (scroll.canScrollForward) {
                            drawRect(
                                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                    .horizontalScroll(scroll).padding(horizontal = 8.dp)
            ) {
                Box {
                    Row {
                        hours.forEachIndexed { i, h ->
                            val time = if (i == 0) "Now" else fmt.hour(h.time, zone)
                            val amount = h.precip ?: 0.0
                            val spoken = buildString {
                                append("$time, ${Condition.label(h.code)}, ${fmt.temp(h.temp)}")
                                chance(h)?.let { append(", $it% chance of precipitation") }
                                if (amount >= 0.1) append(", ${fmt.precip(amount)}")
                                h.windSpeed?.let { w -> append(", wind ${fmt.wind(w)}"); h.windDir?.let { append(" from ${Format.compass(it)}") } }
                            }
                            Column(
                                Modifier.width(itemW).clearAndSetSemantics { contentDescription = spoken },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    time, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                                    color = if (i == 0) Color.White else TextDim, modifier = Modifier.height(timeH),
                                )
                                Image(painterResource(Condition.icon(h.code, h.isDay)), null, Modifier.padding(top = 6.dp).size(iconH - 6.dp))
                                Text(
                                    chance(h)?.let { "$it%" } ?: "", style = MaterialTheme.typography.labelMedium,
                                    color = RainBlue, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.height(chanceH),
                                )
                                Spacer(Modifier.height(curveH))
                                if (anyAmount) {
                                    // How much falls: a bar on a common scale, with the figure under it.
                                    Column(Modifier.height(rainH), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(Modifier.height(22.dp), contentAlignment = Alignment.BottomCenter) {
                                            if (amount >= 0.1) {
                                                Box(
                                                    Modifier.width(16.dp).height((22 * (amount / maxAmount).coerceIn(0.2, 1.0)).dp)
                                                        .clip(RoundedCornerShape(4.dp)).background(RainBlue)
                                                )
                                            }
                                        }
                                        Text(
                                            if (amount >= 0.1) fmt.precip(amount).substringBefore(' ') else "",
                                            style = MaterialTheme.typography.labelSmall, color = RainBlue, maxLines = 1,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                                if (anyWind) {
                                    val speed = h.windSpeed
                                    val color = when {
                                        speed == null -> TextFaint
                                        speed < 20 -> Good
                                        speed < 39 -> Okay
                                        speed < 62 -> Warn
                                        else -> Bad
                                    }
                                    Box(Modifier.padding(top = 6.dp).size(18.dp), contentAlignment = Alignment.Center) {
                                        h.windDir?.let { dir ->
                                            // Arrow points where the wind blows to (meteorological direction + 180°).
                                            Canvas(Modifier.size(15.dp).rotate(dir + 180f)) {
                                                val a = Path().apply {
                                                    moveTo(size.width / 2, 0f); lineTo(size.width * 0.88f, size.height)
                                                    lineTo(size.width / 2, size.height * 0.72f); lineTo(size.width * 0.12f, size.height); close()
                                                }
                                                drawPath(a, color)
                                            }
                                        }
                                    }
                                    Text(
                                        speed?.let { fmt.wind(it).substringBefore(' ') } ?: "–", style = MaterialTheme.typography.labelLarge,
                                        color = TextDim, maxLines = 1, modifier = Modifier.padding(top = 2.dp),
                                    )
                                    // The unit once, under the first figure, instead of a note in the heading.
                                    if (i == 0) Text(fmt.wind(10.0).substringAfter(' '), style = MaterialTheme.typography.labelSmall,
                                        color = TextFaint, maxLines = 1)
                                }
                            }
                        }
                    }
                    Canvas(Modifier.matchParentSize()) {
                        // The curve lives in its own band between the sky rows above and rain and wind below.
                        val bandTop = (timeH + iconH + chanceH).toPx()
                        val top = bandTop + sunLane.toPx() + 30.dp.toPx()
                        val bottom = bandTop + curveH.toPx() - 10.dp.toPx()
                        val actual = hours.map { fmt.tempValue(it.temp) }
                        val felt = feels?.map { fmt.tempValue(it) }
                        // Feels like takes over the curve and its figures. Where it differs from the measured
                        // temperature, the gap is shaded; both share one scale, so the gap reads true.
                        val temps = felt ?: actual
                        val gap = felt != null && showsGap(felt, actual)
                        val all = if (gap) actual + felt!! else temps
                        val mid = (all.min() + all.max()) / 2f
                        val half = maxOf((all.max() - all.min()) / 2f, 3f)
                        val lo = mid - half
                        val range = half * 2
                        val step = itemW.toPx()
                        val pts = temps.mapIndexed { i, t ->
                            Offset(step * i + step / 2, bottom - (t - lo) / range * (bottom - top))
                        }
                        val path = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 1 until pts.size) {
                                val p0 = pts[i - 1]
                                val p1 = pts[i]
                                val mx = (p0.x + p1.x) / 2
                                cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
                            }
                        }
                        if (gap) {
                            feelsGap(pts, actual.mapIndexed { i, t -> Offset(step * i + step / 2, bottom - (t - lo) / range * (bottom - top)) })
                        }
                        drawPath(path, Brush.horizontalGradient(listOf(Color(0xFFFFD36B), Color(0xFFFF9F68))),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                        // Sunrise and sunset at their exact time: a badge with a sun on the horizon and the time,
                        // and a faint dashed line down through the curve.
                        for ((t, isRise) in sunShown) {
                            val x = step * ((t - hours.first().time) / 3600f) + step / 2
                            val label = measurer.measure(fmt.clock(t, zone), sunStyle)
                            val glyph = 18.dp.toPx()
                            val padH = 8.dp.toPx()
                            val gap = 6.dp.toPx()
                            val w = padH + glyph + gap + label.size.width + padH
                            val h = 26.dp.toPx()
                            val left = (x - w / 2).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
                            val y0 = bandTop
                            drawLine(
                                SunGold.copy(alpha = 0.45f), Offset(x, y0 + h), Offset(x, bottom + 6.dp.toPx()),
                                strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
                            )
                            drawRoundRect(Color(0xFF2B2A22).copy(alpha = 0.85f), Offset(left, y0), Size(w, h), CornerRadius(h / 2))
                            drawRoundRect(SunGold.copy(alpha = 0.5f), Offset(left, y0), Size(w, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
                            translate(left + padH, y0 + (h - glyph) / 2) {
                                with(if (isRise) sunrise else sunset) {
                                    draw(Size(glyph, glyph), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(SunGold))
                                }
                            }
                            drawText(label, topLeft = Offset(left + padH + glyph + gap, y0 + (h - label.size.height) / 2))
                        }
                        pts.forEachIndexed { i, p ->
                            drawCircle(Color.White, 3.5.dp.toPx(), p)
                            val label = measurer.measure(fmt.temp(feels?.get(i) ?: hours[i].temp), labelStyle)
                            drawText(label, topLeft = Offset(p.x - label.size.width / 2f + 3f, p.y - label.size.height - 6.dp.toPx()))
                        }
                    }
                }
            }
        }
        if (onToggleFeelsLike != null) {
            // What "Feels like" means and what its shading shows is explained in Settings, under Forecast.
            ActualOrFeels(feelsLike, onToggleFeelsLike, Modifier.padding(horizontal = 16.dp).padding(top = 12.dp))
        }
    }
}

internal val SunGold = Color(0xFFFFC94D)
private val FeelsColder = Color(0xFF8AB4FF)
private val FeelsWarmer = Color(0xFFFF9F68)

/** Whether the feels-like curve is far enough from the measured one, as shown, for the gap to be worth shading. */
private fun showsGap(felt: List<Int>, actual: List<Int>): Boolean =
    felt.zip(actual).any { (f, a) -> kotlin.math.abs(f - a) >= 2 }

/** The smooth curve both charts draw through their points; [reverse] runs it from the last point back. */
private fun Path.smoothThrough(pts: List<Offset>, reverse: Boolean = false) {
    val p = if (reverse) pts.asReversed() else pts
    for (i in 1 until p.size) {
        val mx = (p[i - 1].x + p[i].x) / 2
        cubicTo(mx, p[i - 1].y, mx, p[i].y, p[i].x, p[i].y)
    }
}

/**
 * The gap between how warm it feels and the measured temperature, as shading between the two curves: blue
 * where it feels colder, orange where it feels warmer. It is strongest at the feels-like curve and fades
 * towards the measured temperature, so there is no second line to run along the curve or through its figures.
 */
private fun DrawScope.feelsGap(felt: List<Offset>, measured: List<Offset>) {
    if (felt.size < 2 || measured.size != felt.size) return
    val curve = Path().apply { moveTo(felt.first().x, felt.first().y); smoothThrough(felt) }
    val band = Path().apply {
        moveTo(felt.first().x, felt.first().y); smoothThrough(felt)
        lineTo(measured.last().x, measured.last().y); smoothThrough(measured, reverse = true)
        close()
    }
    val above = Path().apply { addPath(curve); lineTo(felt.last().x, 0f); lineTo(felt.first().x, 0f); close() }
    val below = Path().apply { addPath(curve); lineTo(felt.last().x, size.height); lineTo(felt.first().x, size.height); close() }
    val ys = felt.map { it.y } + measured.map { it.y }
    val highest = ys.min()
    val lowest = ys.max()
    // Measured above the curve: it feels colder. Below: it feels warmer.
    clipPath(above) {
        drawPath(band, Brush.verticalGradient(
            0f to FeelsColder.copy(alpha = 0f), 0.55f to FeelsColder.copy(alpha = 0.09f), 1f to FeelsColder.copy(alpha = 0.42f),
            startY = highest, endY = maxOf(felt.maxOf { it.y }, highest + 1f)))
    }
    clipPath(below) {
        drawPath(band, Brush.verticalGradient(
            0f to FeelsWarmer.copy(alpha = 0.42f), 0.45f to FeelsWarmer.copy(alpha = 0.09f), 1f to FeelsWarmer.copy(alpha = 0f),
            startY = minOf(felt.minOf { it.y }, lowest - 1f), endY = lowest))
    }
}

/** "Actual | Feels like" under the hourly chart: which temperature the curve and its figures show. */
@Composable
private fun ActualOrFeels(feelsLike: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val outer = RoundedCornerShape(50)
    Row(
        modifier.fillMaxWidth().height(36.dp).clip(outer).background(Color.Black.copy(alpha = 0.22f)).padding(3.dp),
    ) {
        for ((label, on) in listOf("Actual" to !feelsLike, "Feels like" to feelsLike)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(outer)
                    .background(if (on) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { if (!on) onToggle() }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else TextDim, maxLines = 1)
            }
        }
    }
}

/** The sunrise or sunset icon and the time. */
@Composable
private fun SunTime(t: Long, rise: Boolean, fmt: Format, zone: ZoneId) {
    Icon(painterResource(if (rise) R.drawable.ic_sunrise else R.drawable.ic_sunset), null, tint = SunGold, modifier = Modifier.size(18.dp))
    Text(fmt.clock(t, zone), style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1,
        modifier = Modifier.padding(start = 5.dp))
}

// ---- Daily with range bars -------------------------------------------------------------------

@Composable
fun DailyCard(
    days: List<Day>, fmt: Format, zone: ZoneId, todayEpochDay: Long, currentTemp: Double?, showRiding: Boolean = true,
    /** Hourly data for the chart of an opened day. */
    hourly: List<Hour> = emptyList(),
    /** Lowest low to highest high of the independent models per day: drawn as the bar's fuzzy edge. */
    spread: Map<Long, ClosedFloatingPointRange<Double>> = emptyMap(),
    /** The chart of an opened day shows how warm it feels, as the hourly forecast does. */
    feelsLike: Boolean = false,
    /** The rider's own limits for the riding tag. */
    ridingLimits: RidingLimits = RidingLimits(),
) {
    if (days.isEmpty()) return
    // Room for the motorcycle mark only when some day earns it.
    val rideW = if (showRiding && days.any { Riding.day(it, ridingLimits).level == Riding.Level.GOOD }) 28.dp else 0.dp
    val haptics = LocalHapticFeedback.current
    // One day is open at a time: opening another closes the first.
    var openDay by rememberSaveable { mutableStateOf<Long?>(null) }
    // The scale makes room for the fuzzy edges too, so no edge is cut off.
    val lo = minOf(days.minOf { it.min }, spread.values.minOfOrNull { it.start } ?: Double.MAX_VALUE)
    val hi = maxOf(days.maxOf { it.max }, spread.values.maxOfOrNull { it.endInclusive } ?: -Double.MAX_VALUE)
    // The hint goes once a few days have been opened: by then it is known.
    val hints = LocalContext.current.getSharedPreferences("hints", android.content.Context.MODE_PRIVATE)
    var opened by remember { androidx.compose.runtime.mutableIntStateOf(hints.getInt("day_opened", 0)) }
    // With the models' spread drawn, the bars themselves say how sure a day is and the divider can go.
    val fuzzyTrend = days.drop(RELIABLE_DAYS).any { it.date in spread }
    GlassCard("${days.size}-day forecast", trailing = if (opened < 3) "Tap a day for details" else null) {
        days.forEachIndexed { i, d ->
            val expanded = openDay == d.date
            val name = fmt.weekday(d.date, zone, todayEpochDay)
            val amount = d.precipSum ?: 0.0
            val prob = d.precipProb
            // Chance and amount belong together: "25%" alone does not say how much falls.
            val chance = dayChance(d)
            val wet = amount >= 0.1 || chance != null
            val riding = if (showRiding) Riding.day(d, ridingLimits) else null
            val spoken = buildString {
                append("$name ${fmt.dayMonth(d.date, zone)}, ${Condition.label(d.code)}, high ${fmt.temp(d.max)}, low ${fmt.temp(d.min)}")
                if (chance != null) append(", $chance% chance of precipitation")
                if (wet) append(", ${fmt.precip(amount)}")
                if (riding?.level == Riding.Level.GOOD) append(", good for motorcycling")
                spread[d.date]?.let { r -> append(", models range from ${fmt.temp(r.start)} to ${fmt.temp(r.endInclusive)}") }
            }
            // Beyond a week a forecast is a trend: the rows are set apart and drawn fainter.
            val trend = i >= RELIABLE_DAYS
            if (i == RELIABLE_DAYS && !fuzzyTrend) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(1.dp).background(CardStroke))
                    Text("Trend only beyond here", style = MaterialTheme.typography.labelSmall, maxLines = 1,
                        color = TextFaint, modifier = Modifier.padding(horizontal = 10.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(CardStroke))
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = if (expanded) "Hide details" else "Show details") {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        openDay = if (expanded) null else d.date
                        if (!expanded && opened < 3) { opened++; hints.edit().putInt("day_opened", opened).apply() }
                    }
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Row(
                    Modifier.heightIn(min = 36.dp).alpha(if (trend) (if (fuzzyTrend) 0.85f else 0.7f) else 1f)
                        .clearAndSetSemantics { contentDescription = if (trend) "$spoken, trend only" else spoken },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The date under the weekday: two weeks repeat every day name, so "Fri" alone is ambiguous.
                    Column(Modifier.width(58.dp)) {
                        Text(if (name == "Tomorrow") fmt.weekdayShort(d.date, zone) else name, style = MaterialTheme.typography.bodyLarge,
                            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fmt.dayMonth(d.date, zone), style = MaterialTheme.typography.labelSmall,
                            color = TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // The chance of rain sits under the icon, so dry days leave no hole in the row.
                    Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(Condition.icon(d.code, true)), null, Modifier.size(30.dp))
                        // From 20% up: "5%" under a rain icon only adds noise. The details give the amount.
                        // Without a chance in the data (the MET Norway fallback has none) the amount stands in.
                        // A label wider than the column ("12.4 mm", "100%" at a large font) stays on one line
                        // and centred under the icon: wrapped or clipped, it shrank to "12.4" at the left edge.
                        if (chance != null || (prob == null && amount >= 0.1)) {
                            CentredLabel(
                                if (chance != null) "$chance%" else fmt.precip(amount),
                                MaterialTheme.typography.labelSmall.copy(color = RainBlue, fontWeight = FontWeight.Medium),
                                // 4 dp past each side of the column, into the free space by the date and the low.
                                maxWidth = 52.dp,
                            )
                        }
                    }
                    if (rideW > 0.dp) {
                        Box(Modifier.width(rideW), contentAlignment = Alignment.Center) {
                            if (riding?.level == Riding.Level.GOOD) {
                                Icon(painterResource(R.drawable.ic_motorcycle), null, tint = RideGreen, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    Text(fmt.temp(d.min), style = MaterialTheme.typography.bodyLarge, color = TextFaint,
                        textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(38.dp))
                    RangeBar(d.min, d.max, lo, hi, if (i == 0) currentTemp else null,
                        Modifier.weight(1f).padding(horizontal = 8.dp), fuzz = spread[d.date])
                    Text(fmt.temp(d.max), style = MaterialTheme.typography.bodyLarge, color = Color.White,
                        maxLines = 1, modifier = Modifier.width(38.dp))
                    val turn = animateFloatAsState(if (expanded) 180f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "chevron")
                    Icon(
                        Icons.Filled.KeyboardArrowDown, null, tint = TextFaint,
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn.value },
                    )
                }
                AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    val dayHours = remember(hourly, d.date, zone) {
                        // A day is 23 or 25 hours long when the clocks change.
                        val end = Instant.ofEpochSecond(d.date).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toEpochSecond()
                        hourly.filter { it.time >= d.date && it.time < end }
                    }
                    DayDetails(d, fmt, zone, riding, trend, dayHours, spread[d.date], feelsLike)
                }
            }
        }
    }
}

/**
 * One line of text centred in its column. It may reach past the column up to [maxWidth] in all, evenly on
 * both sides; wider than that, it is set smaller to fit instead of covering what is next to it.
 */
@Composable
private fun CentredLabel(text: String, style: TextStyle, maxWidth: Dp) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fitted = remember(text, style, density, maxWidth) {
        val width = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val room = with(density) { maxWidth.toPx() }
        if (width <= room) style else style.copy(fontSize = style.fontSize * (room / width).coerceAtLeast(0.7f))
    }
    Text(
        text, style = fitted, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
        modifier = Modifier.wrapContentWidth(unbounded = true),
    )
}

/** Days a forecast is dependable for; later days are shown as a trend. */
private const val RELIABLE_DAYS = 7

private val RideGreen = Color(0xFF7BE0A1)

fun ridingColor(level: Riding.Level): Color = when (level) {
    Riding.Level.GOOD -> rideStepColor(RidePlanner.Step.GOOD)
    Riding.Level.FAIR -> rideStepColor(RidePlanner.Step.FAIR)
    Riding.Level.POOR -> rideStepColor(RidePlanner.Step.POOR)
}

/**
 * Green to red in five steps for the ride planner, so a point that is nearly fine no longer looks the
 * same as one that is cold and dark. Good, Fair and Poor keep the colours of the three levels.
 */
fun rideStepColor(step: RidePlanner.Step): Color = when (step) {
    RidePlanner.Step.GOOD -> RideGreen
    RidePlanner.Step.NEARLY -> Color(0xFFC6E07A)
    RidePlanner.Step.FAIR -> Color(0xFFFFD36B)
    RidePlanner.Step.ROUGH -> Color(0xFFFFA463)
    RidePlanner.Step.POOR -> Color(0xFFFF7A7A)
}

/** Today's riding outlook: "Best riding hours today: 10:00 to 16:00." or "Today: rain, cool." */
internal fun ridingTodayText(verdict: Riding.Verdict, window: Pair<Long, Long>?, fmt: Format, zone: ZoneId): String = when {
    window != null -> "Best riding hours today: ${fmt.clock(window.first, zone)} to ${fmt.clock(window.second, zone)}."
    verdict.reasons.isNotEmpty() -> "Today: ${verdict.reasons.joinToString(", ")}."
    else -> "No good riding hours are left today."
}

/** "Good for motorcycling" or "Poor for motorcycling: rain, cool". */
internal fun ridingText(v: Riding.Verdict): String =
    "${v.level.label} for motorcycling" + if (v.reasons.isEmpty()) "" else ": " + v.reasons.joinToString(", ")

/** What falls: "snow", "rain" or, for a dry weather code, the neutral "precipitation". */
private fun precipWord(code: Int): String = when (Condition.sky(code)) {
    Sky.SNOW -> "snow"
    Sky.SLEET -> "sleet"
    Sky.DRIZZLE, Sky.RAIN, Sky.THUNDER -> "rain"
    else -> "precipitation"
}

/**
 * The chance of precipitation worth showing next to a day, from 20% up, or null.
 *
 * The chance and the amount come from different sources: the chance is the share of Open-Meteo's
 * ensemble runs that give at least 0.1 mm in some hour of the day, the amount is the main model's. Far
 * ahead they often disagree, and "41%" under a sun on a day the main model keeps dry reads as a mistake.
 * So the chance is shown only for a day with a measurable amount, or one whose amount is not known.
 */
internal fun dayChance(d: Day): Int? {
    val prob = d.precipProb ?: return null
    if (prob < 20) return null
    val amount = d.precipSum ?: return prob
    return prob.takeIf { amount >= 0.1 }
}

/** How wet a day gets: "No precipitation expected." or "40% chance of rain, about 2.1 mm over the day." */
internal fun dayRainText(d: Day, fmt: Format): String {
    val amount = d.precipSum ?: 0.0
    val word = precipWord(d.code)
    return when {
        amount < 0.1 && (d.precipProb ?: 0) < 20 -> "No precipitation expected."
        amount < 0.1 -> "Most likely dry: under 0.1 mm expected. Some forecasts give a few drops (${d.precipProb}% chance)."
        d.precipProb != null -> "${d.precipProb}% chance of $word, about ${fmt.precip(amount)} over the day."
        else -> "About ${fmt.precip(amount)} of $word over the day."
    }
}

/** The details of an opened day. Internal so the screenshot tests can show one open. */
@Composable
internal fun DayDetails(
    d: Day, fmt: Format, zone: ZoneId, riding: Riding.Verdict? = null, trend: Boolean = false, hours: List<Hour> = emptyList(),
    spread: ClosedFloatingPointRange<Double>? = null,
    feelsLike: Boolean = false,
    /** Screenshot tests only: a finger held at this share of the chart's width. */
    previewTouch: Float? = null,
) {
    val rain = dayRainText(d, fmt)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
        Text("${fmt.date(d.date, zone)} · ${Condition.label(d.code)}", style = MaterialTheme.typography.bodyMedium, color = Color.White)
        Text(rain, style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.padding(top = 2.dp))
        val normal = listOfNotNull(fmt.dayVsNormal(d, zone), fmt.rainVsNormal(d, zone)).joinToString(" ")
        if (normal.isNotEmpty()) {
            Text(normal, style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.padding(top = 2.dp))
        }
        if (trend) {
            Text(
                "More than a week ahead: read this as a trend, not as a plan." +
                    (spread?.let { " The models range from ${fmt.temp(it.start)} to ${fmt.temp(it.endInclusive)}." } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = TextFaint, modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (hours.size >= 12) DayChart(hours, fmt, zone, Modifier.padding(top = 10.dp), feelsLike, previewTouch)
        if (riding != null) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_motorcycle), null, tint = ridingColor(riding.level), modifier = Modifier.size(16.dp))
                Text(ridingText(riding), style = MaterialTheme.typography.bodySmall, color = TextDim,
                    modifier = Modifier.padding(start = 6.dp))
            }
        }
        DayFacts(d, fmt, zone)
    }
}

/**
 * Wind, UV, sunrise and sunset for a day in one compact line without text labels: the wind arrow and
 * unit, "UV" with a dot in its level colour, and the sunrise and sunset icons say what each figure is.
 * On a narrow screen or with large text the line wraps instead of cutting a figure off.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DayFacts(d: Day, fmt: Format, zone: ZoneId) {
    val rise = d.sunrise?.takeIf { r -> (d.sunset ?: return@takeIf false) > r }
    val set = d.sunset?.takeIf { rise != null }
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = SpreadWithGap,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Two pairs, so a line that wraps keeps sunrise next to sunset.
        if (d.windMax != null || d.uvMax != null) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        d.windMax?.let { w ->
            val color = when {
                w < 20 -> Good
                w < 39 -> Okay
                w < 62 -> Warn
                else -> Bad
            }
            Fact {
                d.windDir?.let { dir ->
                    // Arrow points where the wind blows to (meteorological direction + 180°).
                    Canvas(Modifier.padding(end = 6.dp).size(14.dp).rotate(dir + 180f)) {
                        val a = Path().apply {
                            moveTo(size.width / 2, 0f); lineTo(size.width * 0.88f, size.height)
                            lineTo(size.width / 2, size.height * 0.72f); lineTo(size.width * 0.12f, size.height); close()
                        }
                        drawPath(a, color)
                    }
                }
                FactText(fmt.wind(w))
            }
        }
        d.uvMax?.let { uv ->
            val color = when {
                uv < 3 -> Good
                uv < 6 -> Okay
                uv < 8 -> Warn
                uv < 11 -> Bad
                else -> Extreme
            }
            Fact {
                Box(Modifier.padding(end = 6.dp).size(9.dp).clip(CircleShape).background(color))
                FactText("UV ${uv.roundToInt()}")
            }
        }
        }
        if (rise != null && set != null) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Fact { SunTime(rise, rise = true, fmt, zone) }
            Fact { SunTime(set, rise = false, fmt, zone) }
        }
    }
}

/**
 * Spreads the figures across the line like SpaceBetween, but keeps at least 14 dp between them: when
 * they do not fit with that gap, the line wraps instead of the figures running into each other.
 */
private val SpreadWithGap = object : Arrangement.Horizontal {
    override val spacing = 14.dp

    override fun androidx.compose.ui.unit.Density.arrange(
        totalSize: Int, sizes: IntArray, layoutDirection: androidx.compose.ui.unit.LayoutDirection, outPositions: IntArray,
    ) {
        val arrangement = if (sizes.size <= 1) Arrangement.Start else Arrangement.SpaceBetween
        with(arrangement) { arrange(totalSize, sizes, layoutDirection, outPositions) }
    }
}

/** One figure of [DayFacts]: its sign and value on a single line. */
@Composable
private fun Fact(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun FactText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1)
}

/**
 * The day hour by hour: along the top, for each block of three hours, the sky as an icon, the median
 * temperature and, when it is wet, the total that falls in the block; below that the temperature as a curve with its high and low marked, precipitation
 * as bars along the bottom, and under the time axis the wind every three hours as an arrow with its speed.
 * Everything is laid out once per size and data, not on every frame.
 */
@Composable
private fun DayChart(
    hours: List<Hour>, fmt: Format, zone: ZoneId, modifier: Modifier = Modifier, feelsLike: Boolean = false, previewTouch: Float? = null,
) {
    val measurer = rememberTextMeasurer()
    // Where a finger rests on the chart, in pixels from the left; NaN when nobody touches it.
    val scrub = remember { mutableFloatStateOf(Float.NaN) }
    val readoutBig = androidx.compose.ui.text.SpanStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val readoutSmall = androidx.compose.ui.text.SpanStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    // The curve shows how warm it feels when that is chosen; the measured temperature then stays behind it.
    val shown = remember(hours, feelsLike) { if (feelsLike) hours.map { Feels.forHour(it) } else hours.map { it.temp } }
    val axisStyle = TextStyle(color = TextFaint, fontSize = 11.sp)
    val valueStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    val rainStyle = TextStyle(color = RainBlue, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val now = Live.nowSec()
    val total = hours.sumOf { it.precip ?: 0.0 }
    val windy = hours.filter { it.windSpeed != null }
    val spoken = "Hourly chart. Temperature from ${fmt.temp(hours.minOf { it.temp })} to ${fmt.temp(hours.maxOf { it.temp })}" +
        (if (total >= 0.1) ", ${fmt.precip(total)} of precipitation" else ", no precipitation") +
        (windy.maxByOrNull { it.windSpeed ?: 0.0 }?.let { h ->
            ", wind up to ${fmt.wind(h.windSpeed ?: 0.0)}" + (h.windDir?.let { " from ${Format.compass(it)}" } ?: "")
        } ?: "") + "."
    // The wind strip needs its own band under the time axis.
    val windBand = if (windy.isEmpty()) 0.dp else 42.dp
    // Every three hours along the top, one figure set per block (00 to 03, 03 to 06, ...), placed in the
    // middle hour of its block: the sky, the median temperature of the block's hours and, when the block is wet,
    // the total that falls in those three hours. So the day reads at a glance, without sliding a finger.
    val slots = remember(hours, zone) { hours.indices.filter { Instant.ofEpochSecond(hours[it].time).atZone(zone).hour % 3 == 0 } }
    val slotIcons = slots.map { i ->
        val block = hours.subList(i, minOf(i + 3, hours.size))
        painterResource(Condition.icon(slotCode(block), block[block.size / 2].isDay))
    }
    // A block's total, with its unit, only when it is measurable and does not round to "0 in".
    val slotRain = slots.map { i ->
        val mm = hours.subList(i, minOf(i + 3, hours.size)).sumOf { it.precip ?: 0.0 }
        fmt.precip(mm).takeIf { mm >= 0.1 && it != fmt.precip(0.0) }
    }
    val slotTempStyle = TextStyle(color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    val slotRainStyle = TextStyle(color = RainBlue, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val anyWet = slotRain.any { it != null }
    // The strip, and the room under it for the high's label, grow with the font size, so the figures and
    // the label never run into each other or into the curve. Measured once per font size.
    val (stripBand, hiRoom) = remember(slots.isEmpty(), anyWet, density) {
        with(density) {
            val strip = if (slots.isEmpty()) 0f else SlotIcon.toPx() + 2.dp.toPx() + measurer.measure("0°", slotTempStyle).size.height +
                (if (anyWet) measurer.measure("0", slotRainStyle).size.height else 0)
            strip.toDp() to (measurer.measure("0°", valueStyle).size.height + 8.dp.toPx()).toDp()
        }
    }
    // Without a strip the slider's figures use a 30 dp lane that the high's label may reach into; the strip
    // takes that lane's place and the high's label gets its own room under it.
    val extra = if (slots.isEmpty()) 0.dp else stripBand + hiRoom - 36.dp
    Spacer(
        modifier.fillMaxWidth().height(146.dp + windBand + extra).clearAndSetSemantics { contentDescription = spoken }
            // Touch and slide across the chart for the figures at any moment, as in Apple Weather. The chart
            // keeps the touch, so sliding sideways does not scroll the page and a tap does not close the day.
            .pointerInput(hours) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    scrub.floatValue = down.position.x
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) { change.consume(); break }
                        val d = change.position - change.previousPosition
                        if (kotlin.math.abs(d.x) >= kotlin.math.abs(d.y)) change.consume()
                        scrub.floatValue = change.position.x
                    }
                    scrub.floatValue = Float.NaN
                }
            }
            .drawWithCache {
            // A strip along the top holds the slider's figures, so they never cover the curve.
            val lane = 30.dp.toPx()
            val stripH = stripBand.toPx()
            val top = if (slots.isEmpty()) lane + 6.dp.toPx() else stripH + hiRoom.toPx()
            // The slider's figures sit in the middle of the strip, over the icons they hide while a finger is down.
            val laneTop = ((stripH - lane) / 2).coerceAtLeast(0f)
            val bottom = size.height - 18.dp.toPx() - windBand.toPx()
            val start = hours.first().time
            val span = (hours.last().time - start).coerceAtLeast(3600).toFloat()
            fun x(t: Long) = (t - start) / span * size.width
            val gap = feelsLike && showsGap(shown.map { fmt.tempValue(it) }, hours.map { fmt.tempValue(it.temp) })
            val both = if (gap) shown + hours.map { it.temp } else shown
            val lo = both.min()
            val hi = both.max()
            val range = (hi - lo).coerceAtLeast(3.0)
            // The curve keeps clear of the precipitation bars in the lower third.
            val curveBottom = bottom - (bottom - top) * 0.34f
            fun y(temp: Double) = (curveBottom - (temp - lo) / range * (curveBottom - top)).toFloat()
            val pts = hours.mapIndexed { i, h -> Offset(x(h.time), y(shown[i])) }
            val measured = if (gap) hours.map { Offset(x(it.time), y(it.temp)) } else null
            val curve = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) {
                    val mx = (pts[i - 1].x + pts[i].x) / 2
                    cubicTo(mx, pts[i - 1].y, mx, pts[i].y, pts[i].x, pts[i].y)
                }
            }
            val area = Path().apply { addPath(curve); lineTo(size.width, bottom); lineTo(0f, bottom); close() }
            val areaBrush = Brush.verticalGradient(listOf(Color(0x40FFD36B), Color.Transparent), startY = top, endY = bottom)
            val lineBrush = Brush.horizontalGradient(listOf(Color(0xFFFFD36B), Color(0xFFFF9F68)))
            val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            val maxRain = maxOf(hours.maxOf { it.precip ?: 0.0 }, 1.0)
            val barW = (size.width / hours.size * 0.6f).coerceAtLeast(2.dp.toPx())
            val barMax = (bottom - top) * 0.3f
            val hiIdx = shown.indices.maxBy { shown[it] }
            val loIdx = shown.indices.minBy { shown[it] }
            // The day's row gives the measured low and high. A feels-like curve says so on its own marks, or
            // "20°" on the chart reads as a mistake next to "17°" in the row.
            fun mark(v: Double) = androidx.compose.ui.text.buildAnnotatedString {
                if (feelsLike) withStyle(androidx.compose.ui.text.SpanStyle(color = TextDim, fontSize = 11.sp)) { append("feels ") }
                append(fmt.temp(v))
            }
            val hiLabel = measurer.measure(mark(shown[hiIdx]), valueStyle)
            val loLabel = measurer.measure(mark(shown[loIdx]), valueStyle)
            /** A value between the hours, for the moment under the finger. */
            fun at(values: List<Double>, t: Long): Double {
                val k = ((t - start) / 3600.0).coerceIn(0.0, (hours.size - 1).toDouble())
                val i = k.toInt().coerceAtMost(hours.size - 2)
                return values[i] + (values[i + 1] - values[i]) * (k - i)
            }
            val actual = hours.map { it.temp }
            val felt = if (feelsLike) shown else hours.map { Feels.forHour(it) }
            // A label every six hours along the bottom.
            val ticks = hours.filter { Instant.ofEpochSecond(it.time).atZone(zone).hour % 6 == 0 }
                .map { x(it.time) to measurer.measure(fmt.hour(it.time, zone), axisStyle) }
            // The day's total only without the strip: the strip gives the amount of every wet three hours.
            val rainLabel = if (total >= 0.1 && slots.isEmpty()) measurer.measure(fmt.precip(total), rainStyle) else null
            val iconPx = SlotIcon.toPx()
            // A block is three hours wide on the chart.
            val slotW = 3 * 3600 / span * size.width
            class Slot(val x: Float, val icon: androidx.compose.ui.graphics.painter.Painter,
                       val temp: androidx.compose.ui.text.TextLayoutResult, val rain: androidx.compose.ui.text.TextLayoutResult?, val rainX: Float)
            // Over the block's middle hour, in line with the bars and the wind arrows the chart draws at each hour.
            val mids = slots.map { i -> x((hours[i].time + hours[minOf(i + 3, hours.size) - 1].time) / 2) }
            // The amounts are laid out together, so two wet blocks side by side never print over each other:
            // "0.2 mm" is wider than a block on a phone, and the last block sits close to the edge.
            val wet = slotRain.indices.filter { slotRain[it] != null }
            val rainGap = 4.dp.toPx()
            fun rainLayout(scale: Float, unit: Boolean, force: Boolean = false): Pair<List<androidx.compose.ui.text.TextLayoutResult>, FloatArray>? {
                val style = slotRainStyle.copy(fontSize = slotRainStyle.fontSize * scale)
                val laid = wet.map { n -> measurer.measure(slotRain[n]!!.let { if (unit) it else it.substringBeforeLast(' ') }, style) }
                val xs = FloatArray(wet.size) { mids[wet[it]] }
                fun half(k: Int) = laid[k].size.width / 2f
                fun apart(k: Int) = half(k - 1) + half(k) + rainGap
                // Pushed right of the left edge and of the one before, then left of the right edge and of the one after.
                for (k in xs.indices) xs[k] = maxOf(xs[k], half(k), if (k > 0) xs[k - 1] + apart(k) else 0f)
                for (k in xs.indices.reversed()) xs[k] = minOf(xs[k], size.width - half(k), if (k < xs.lastIndex) xs[k + 1] - apart(k + 1) else Float.MAX_VALUE)
                // Still overlapping, off the chart, or moved so far it reads as the next block's: does not fit.
                val fits = xs.indices.all { k ->
                    xs[k] - half(k) >= -0.5f && (k == 0 || xs[k] - xs[k - 1] >= apart(k) - 0.5f) &&
                        kotlin.math.abs(xs[k] - mids[wet[k]]) <= slotW / 2
                }
                return if (fits || force) laid to xs else null
            }
            // The unit stays where it can, set smaller if need be; only when even that is too wide does it go.
            val rains = if (wet.isEmpty()) null else
                rainLayout(1f, true) ?: rainLayout(0.85f, true) ?: rainLayout(0.7f, true) ?: rainLayout(1f, false) ?: rainLayout(0.7f, false, force = true)
            val strip = slots.mapIndexed { n, i ->
                val end = minOf(i + 3, hours.size)
                val temp = measurer.measure(fmt.temp(median(shown.subList(i, end))), slotTempStyle)
                val k = wet.indexOf(n)
                val rain = if (k >= 0) rains?.first?.get(k) else null
                val half = maxOf(iconPx, temp.size.width.toFloat()) / 2
                val sx = mids[n].coerceIn(half, (size.width - half).coerceAtLeast(half))
                Slot(sx, slotIcons[n], temp, rain, if (rain != null) rains!!.second[k] else sx)
            }
            val grid = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            // Wind every three hours: where it blows to, how fast, coloured by strength.
            val arrowR = 7.dp.toPx()
            val arrow = Path().apply {
                moveTo(0f, -arrowR); lineTo(arrowR * 0.75f, arrowR)
                lineTo(0f, arrowR * 0.45f); lineTo(-arrowR * 0.75f, arrowR); close()
            }
            class Wind(val x: Float, val turn: Float?, val color: Color, val label: androidx.compose.ui.text.TextLayoutResult)
            val winds = windy.filter { Instant.ofEpochSecond(it.time).atZone(zone).hour % 3 == 0 }.map { h ->
                val v = h.windSpeed ?: 0.0
                val color = when {
                    v < 20 -> Good
                    v < 39 -> Okay
                    v < 62 -> Warn
                    else -> Bad
                }
                Wind(
                    x(h.time).coerceIn(arrowR, size.width - arrowR),
                    // The arrow points where the wind blows to (meteorological direction + 180°).
                    h.windDir?.let { it + 180f }, color,
                    measurer.measure(fmt.wind(v).substringBefore(' '), axisStyle.copy(color = TextDim)),
                )
            }
            onDrawBehind {
                for ((tx, label) in ticks) {
                    drawLine(Color.White.copy(alpha = 0.12f), Offset(tx, top), Offset(tx, bottom), 1.dp.toPx(), pathEffect = grid)
                    drawText(label, topLeft = Offset((tx - label.size.width / 2f).coerceIn(0f, size.width - label.size.width), bottom + 3.dp.toPx()))
                }
                drawLine(Color.White.copy(alpha = 0.25f), Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())
                hours.forEach { h ->
                    val p = h.precip ?: 0.0
                    if (p >= 0.05) {
                        val bh = ((p / maxRain).toFloat() * barMax).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(RainBlue, Offset(x(h.time) - barW / 2, bottom - bh), Size(barW, bh), CornerRadius(barW / 3))
                    }
                }
                drawPath(area, areaBrush)
                measured?.let { feelsGap(pts, it) }
                drawPath(curve, lineBrush, style = stroke)
                val sx = scrub.floatValue.takeUnless { it.isNaN() } ?: previewTouch?.let { it * size.width } ?: Float.NaN
                if (!sx.isNaN()) {
                    // The slider: a line through the chart, a dot on the curve and the figures above it.
                    val px = sx.coerceIn(0f, size.width)
                    val t = start + (px / size.width * span).toLong()
                    val v = at(shown, t)
                    val rainNow = hours.firstOrNull { it.time > t }?.precip ?: 0.0
                    val other = if (feelsLike) "Actual ${fmt.temp(at(actual, t))}" else "Feels like ${fmt.temp(at(felt, t))}"
                    // One line: "11:14  2°  Actual 5°", with the figure that the curve shows in large type.
                    val text = androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(readoutSmall) { append(fmt.clock(t, zone) + "   ") }
                        withStyle(readoutBig) { append(fmt.temp(v)) }
                        withStyle(readoutSmall) { append("   " + other + if (rainNow >= 0.1) " · ${fmt.precip(rainNow)}" else "") }
                    }
                    val label = measurer.measure(text)
                    val w = label.size.width + 20.dp.toPx()
                    val left = (px - w / 2).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(px, laneTop + lane), Offset(px, bottom), 1.5.dp.toPx())
                    drawRoundRect(Color(0xFF16283F).copy(alpha = 0.92f), Offset(left, laneTop), Size(w, lane), CornerRadius(lane / 2))
                    drawText(label, topLeft = Offset(left + 10.dp.toPx(), laneTop + (lane - label.size.height) / 2))
                    val dot = Offset(px, y(v))
                    drawCircle(Color.Black.copy(alpha = 0.35f), 8.dp.toPx(), dot)
                    drawCircle(Color.White, 6.5.dp.toPx(), dot)
                }
                if (sx.isNaN()) for ((idx, label) in listOf(hiIdx to hiLabel, loIdx to loLabel)) {
                    val p = pts[idx]
                    drawCircle(Color.White, 3.5.dp.toPx(), p)
                    val lx = (p.x - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
                    // The high is labelled above its point, the low below.
                    val ly = if (idx == hiIdx) p.y - label.size.height - 4.dp.toPx() else p.y + 5.dp.toPx()
                    drawText(label, topLeft = Offset(lx, ly.coerceAtLeast(stripH + 2.dp.toPx())))
                }
                if (sx.isNaN()) for (slot in strip) {
                    translate(slot.x - iconPx / 2, 0f) { with(slot.icon) { draw(Size(iconPx, iconPx)) } }
                    val ty = iconPx + 2.dp.toPx()
                    drawText(slot.temp, topLeft = Offset(slot.x - slot.temp.size.width / 2f, ty))
                    slot.rain?.let { drawText(it, topLeft = Offset(slot.rainX - it.size.width / 2f, ty + slot.temp.size.height)) }
                }
                if (rainLabel != null && sx.isNaN()) drawText(rainLabel, topLeft = Offset(size.width - rainLabel.size.width, 0f))
                if (now in start..hours.last().time) {
                    drawLine(Color.White.copy(alpha = 0.7f), Offset(x(now), top), Offset(x(now), bottom), 1.5.dp.toPx())
                }
                if (winds.isNotEmpty()) {
                    val cy = bottom + 27.dp.toPx()
                    for (wnd in winds) {
                        if (wnd.turn != null) {
                            withTransform({ translate(wnd.x, cy); rotate(wnd.turn, Offset.Zero) }) { drawPath(arrow, wnd.color) }
                        } else {
                            drawCircle(wnd.color, 2.dp.toPx(), Offset(wnd.x, cy))
                        }
                        val lx = (wnd.x - wnd.label.size.width / 2f).coerceIn(0f, size.width - wnd.label.size.width)
                        drawText(wnd.label, topLeft = Offset(lx, cy + arrowR + 3.dp.toPx()))
                    }
                }
            }
        }
    )
}

/** The middle value: for a block of three hours the one between the warmest and the coldest. */
private fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val m = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[m] else (sorted[m - 1] + sorted[m]) / 2
}

/** Size of the sky icons along the top of the day chart. */
private val SlotIcon = 20.dp

/**
 * The sky for three hours of the day chart. Wet hours decide: a wet hour can carry a dry code (for example
 * "Cloudy" with 0.4 mm), and then the icon shows rain, or snow below freezing. Otherwise the middle hour.
 */
private fun slotCode(block: List<Hour>): Int {
    val wettest = block.maxBy { it.precip ?: 0.0 }
    if ((wettest.precip ?: 0.0) < 0.1) return block[block.size / 2].code
    return when (Condition.sky(wettest.code)) {
        Sky.DRIZZLE, Sky.RAIN, Sky.SLEET, Sky.SNOW, Sky.THUNDER -> wettest.code
        else -> if (wettest.temp <= 0.0) 71 else 61
    }
}

/**
 * A day's low to high on the scale of the whole period. [fuzz], the range the independent models give,
 * is drawn as a soft glow around the bar: narrow when they agree, wide and blurry when they do not.
 */
@Composable
private fun RangeBar(
    min: Double, max: Double, lo: Double, hi: Double, current: Double?, modifier: Modifier,
    fuzz: ClosedFloatingPointRange<Double>? = null,
) {
    Canvas(modifier.height(14.dp)) {
        val span = (hi - lo).coerceAtLeast(1.0)
        val barH = 6.dp.toPx()
        val top = (size.height - barH) / 2
        val r = barH / 2
        fun x(t: Double) = ((t - lo) / span * size.width).toFloat()
        drawRoundRect(Color.White.copy(alpha = 0.14f), Offset(0f, top), Size(size.width, barH), CornerRadius(r, r))
        val x0 = x(min)
        val x1 = x(max).coerceAtLeast(x0 + barH)
        if (fuzz != null) {
            val f0 = x(fuzz.start).coerceAtMost(x0)
            val f1 = x(fuzz.endInclusive).coerceAtLeast(x1)
            // Only worth drawing when the models disagree by more than a hair.
            if (f1 - f0 > (x1 - x0) + 4.dp.toPx()) {
                val w = f1 - f0
                val a = (x0 - f0) / w
                val b = (x1 - f0) / w
                drawRoundRect(
                    Brush.horizontalGradient(
                        0f to tempColor(fuzz.start).copy(alpha = 0f),
                        (a * 0.6f) to tempColor(min).copy(alpha = 0.18f),
                        a to tempColor(min).copy(alpha = 0.4f),
                        b to tempColor(max).copy(alpha = 0.4f),
                        (b + (1 - b) * 0.4f) to tempColor(max).copy(alpha = 0.18f),
                        1f to tempColor(fuzz.endInclusive).copy(alpha = 0f),
                        startX = f0, endX = f1,
                    ),
                    topLeft = Offset(f0, 0f), size = Size(w, size.height), cornerRadius = CornerRadius(size.height / 2, size.height / 2),
                )
            }
        }
        drawRoundRect(
            Brush.horizontalGradient(listOf(tempColor(min), tempColor(max)), startX = x0, endX = x1),
            topLeft = Offset(x0, top), size = Size(x1 - x0, barH), cornerRadius = CornerRadius(r, r),
        )
        if (current != null) {
            val cx = x(current).coerceIn(x0, x1)
            drawCircle(Color.Black.copy(alpha = 0.35f), r + 2.dp.toPx(), Offset(cx, size.height / 2))
            drawCircle(Color.White, r + 0.5f, Offset(cx, size.height / 2))
        }
    }
}

/** Colour scale for temperatures in °C (blue cold to red hot). */
private fun tempColor(c: Double): Color = when {
    c < -10 -> Color(0xFF8E7CFF)
    c < 0 -> Color(0xFF6CB8FF)
    c < 10 -> Color(0xFF5ED6C8)
    c < 18 -> Color(0xFFB9E06A)
    c < 25 -> Color(0xFFFFD36B)
    c < 32 -> Color(0xFFFF9F68)
    else -> Color(0xFFFF6B6B)
}

// ---- Detail tiles ----------------------------------------------------------------------------

private val Good = Color(0xFF7BE0A1)
private val Okay = Color(0xFFFFD36B)
private val Warn = Color(0xFFFF9F68)
private val Bad = Color(0xFFFF7A7A)
private val Extreme = Color(0xFFB48CFF)

/**
 * One metric: a number with its unit, a level in words and colour, and a scale bar that shows where
 * the value sits. [scale] colours make a gradient with a marker; without them the bar fills up to
 * [fraction] in the level colour. [detail] is the explanation, hidden until the tile is tapped.
 */
private class Tile(
    val id: DetailTile,
    val label: String,
    val value: String,
    val level: String,
    val color: Color,
    val fraction: Float,
    val detail: String,
    val scale: List<Color>? = null,
    val windDir: Int? = null,
)

@Composable
fun DetailsGrid(
    f: Forecast, current: Current, today: Day?, fmt: Format, tomorrow: Day? = null,
    /** Remaining hours of today for the riding window; null hides the motorcycling tile. */
    ridingHours: List<Hour>? = null, zone: ZoneId = Live.zone(f),
    /** The next dry stretch; the tile shows only when rain is about in the next 24 hours. */
    dry: Live.DryOutlook = Live.DryOutlook.AllDry,
    /** The rider's own limits for the motorcycling tile. */
    ridingLimits: RidingLimits = RidingLimits(),
    /** Names of the tiles the user has hidden. */
    hidden: Set<String> = emptySet(),
    /** Hides a tile or brings it back, by its name; without it, holding a tile does nothing. */
    onHide: ((String, Boolean) -> Unit)? = null,
    /** A tile with its panel open from the start: the explanation, or what holding it opens. */
    openTile: DetailTile? = null, openHeld: Boolean = false,
) {
    val all = remember(f, current, today, fmt, tomorrow, ridingHours, zone, dry, ridingLimits) { buildList {
        Feels.now(current).let { fl ->
            // Compared as shown: "8°" next to "11°" must not be called "as measured".
            val diff = (fmt.tempValue(fl) - fmt.tempValue(current.temp)).toDouble()
            // The usual figure is for the shade. On a clear day the sun adds several degrees, so both are given.
            val sun = Feels.inSun(fl, current.windSpeed, current.radiation)
                ?.takeIf { current.isDay && fmt.tempValue(it) - fmt.tempValue(fl) >= 2 }
            val (level, why) = when {
                sun != null -> "${fmt.temp(sun)} in the sun" to
                    "In the shade it feels like ${fmt.temp(fl)}, against the measured ${fmt.temp(current.temp)}. " +
                    "In direct sun, out of the wind, it feels like about ${fmt.temp(sun)}."
                diff <= -3 -> "Colder" to "Wind chill: the wind makes it feel colder than the measured ${fmt.temp(current.temp)}."
                diff >= 3 -> "Warmer" to "Heat index: the humidity makes it feel warmer than the measured ${fmt.temp(current.temp)}."
                else -> "As measured" to "Similar to the measured temperature of ${fmt.temp(current.temp)}."
            }
            add(Tile(DetailTile.FEELS_LIKE, "Feels like", fmt.temp(fl), level, tempColor(sun ?: fl), ((fl + 10) / 45).toFloat(), why,
                scale = listOf(-10.0, 0.0, 8.0, 15.0, 22.0, 29.0, 35.0).map { tempColor(it) }))
        }
        current.humidity?.let { h ->
            val (level, color) = when {
                h < 30 -> "Dry" to Okay
                h <= 60 -> "Comfortable" to Good
                h <= 80 -> "Humid" to RainBlue
                else -> "Very humid" to Color(0xFF8E9BFF)
            }
            add(Tile(DetailTile.HUMIDITY, "Humidity", "$h %", level, color, h / 100f,
                current.dewPoint?.let { "The dew point is ${fmt.temp(it)} right now. Above 16 °C dew point the air feels muggy." }
                    ?: "Relative humidity of the air."))
        }
        current.windSpeed?.let { w ->
            val (level, color) = when {
                w < 6 -> "Calm" to Good
                w < 20 -> "Light" to Good
                w < 39 -> "Moderate" to Okay
                w < 62 -> "Strong" to Warn
                else -> "Storm" to Bad
            }
            val detail = listOfNotNull(
                current.windDir?.let { "From ${Format.compass(it)}" } ?: "Direction unknown",
                current.windGusts?.let { "gusts up to ${fmt.wind(it)}" },
                today?.windMax?.let { "today's maximum ${fmt.wind(it)}" },
            ).joinToString(", ") + "."
            add(Tile(DetailTile.WIND, "Wind", fmt.wind(w), level + (current.windDir?.let { " · ${Format.compass(it)}" } ?: ""), color,
                (w / 75).toFloat(), detail, windDir = current.windDir))
        }
        val useMax = current.uv == null || (!current.isDay && today?.uvMax != null)
        (if (useMax) today?.uvMax else current.uv)?.let { uv ->
            val color = when {
                uv < 3 -> Good
                uv < 6 -> Okay
                uv < 8 -> Warn
                uv < 11 -> Bad
                else -> Extreme
            }
            add(Tile(DetailTile.UV, if (useMax) "UV max" else "UV index", "${uv.roundToInt()}", Format.uvLevel(uv), color, (uv / 11).toFloat(),
                Format.uvAdvice(uv) + "." + (today?.uvMax?.takeIf { !useMax }?.let { " Today's maximum is ${it.roundToInt()}." } ?: ""),
                scale = listOf(Good, Okay, Warn, Bad, Extreme)))
        }
        val air = f.airQuality
        air?.europeanAqi?.let { aqi ->
            val parts = listOfNotNull(
                air.pm25?.let { "PM2.5 ${it.roundToInt()}" }, air.pm10?.let { "PM10 ${it.roundToInt()}" },
                air.no2?.let { "NO₂ ${it.roundToInt()}" }, air.ozone?.let { "ozone ${it.roundToInt()}" },
            )
            add(Tile(DetailTile.AIR_QUALITY, "Air quality", "$aqi", Format.europeanAqiLevel(aqi), aqiColor(aqi), aqi / 100f,
                "European air quality index, lower is better." + if (parts.isEmpty()) "" else " " + parts.joinToString(", ") + " µg/m³.",
                scale = listOf(20, 40, 60, 80, 100).map { aqiColor(it) }))
        }
        today?.precipSum?.let { sum ->
            val level = when {
                sum < 0.25 -> "Dry"
                sum < 5 -> "Light"
                sum < 15 -> "Moderate"
                else -> "Heavy"
            }
            val detail = listOfNotNull(
                today.precipProb?.let { "$it% chance today" } ?: "Expected today",
                "${fmt.precip(sum)} in total",
                tomorrow?.precipSum?.let { "tomorrow ${fmt.precip(it)}" },
            ).joinToString(", ") + "."
            add(Tile(DetailTile.RAIN, "Rain today", fmt.precip(sum), level, RainBlue, (sum / 20).toFloat(), detail))
        }
        when (dry) {
            Live.DryOutlook.AllDry -> Unit
            Live.DryOutlook.NoBreak -> add(Tile(DetailTile.DRY_SPELL, "Dry spell", "None", "in the next 24 h", RainBlue, 0f,
                "No break of ${Live.MIN_DRY_HOURS} hours or more without rain in the next 24 hours."))
            is Live.DryOutlook.Window -> {
                val w = dry.w
                val hoursLong = (w.end - w.start) / 3600
                val until = if (w.open) "for at least $hoursLong h" else "until ${fmt.clock(w.end, zone)}"
                add(Tile(
                    DetailTile.DRY_SPELL, "Dry spell", if (w.dryNow) "Now" else fmt.clock(w.start, zone), until, Good,
                    (hoursLong / 12f).coerceIn(0.15f, 1f),
                    (if (w.dryNow) "Dry now, $until." else "The next dry spell starts at ${fmt.clock(w.start, zone)} and lasts ${until.removePrefix("for ")}.") +
                        " Time for a walk, a ride or the washing.",
                ))
            }
        }
        if (ridingHours != null && today != null) {
            val verdict = Riding.day(today, ridingLimits)
            val window = Riding.bestWindow(ridingHours, ridingLimits)
            // Without a good hour left, a good day is over for riding.
            val level = if (window == null && verdict.level == Riding.Level.GOOD) Riding.Level.FAIR else verdict.level
            val short = when {
                window != null -> "${fmt.hourFull(window.first, zone)} to ${fmt.hourFull(window.second, zone)}"
                verdict.reasons.isNotEmpty() -> verdict.reasons.first().replaceFirstChar { it.uppercase() }
                else -> "No hours left"
            }
            val detail = ridingTodayText(verdict, window, fmt, zone) +
                " Good means ${Riding.goodMeans(ridingLimits, fmt)}."
            add(Tile(DetailTile.RIDING, "Riding", level.label, short, ridingColor(level), when (level) {
                Riding.Level.GOOD -> 1f
                Riding.Level.FAIR -> 0.55f
                Riding.Level.POOR -> 0.15f
            }, detail))
        }
        current.pressure?.let {
            val (level, color) = when {
                it < 1000 -> "Low" to RainBlue
                it > 1022 -> "High" to Okay
                else -> "Normal" to Good
            }
            add(Tile(DetailTile.PRESSURE, "Pressure", fmt.pressure(it), level, color, ((it - 970) / 80).toFloat(),
                "Sea-level pressure. Low pressure often brings unsettled weather, high pressure settled weather.",
                scale = listOf(RainBlue, Good, Okay)))
        }
        current.visibility?.let {
            val (level, color) = when {
                it < 1_000 -> "Poor" to Bad
                it < 4_000 -> "Hazy" to Warn
                it < 10_000 -> "Fair" to Okay
                else -> "Clear" to Good
            }
            add(Tile(DetailTile.VISIBILITY, "Visibility", fmt.distance(it), level, color, (it / 20_000).toFloat(), Format.visibilityLevel(it) + "."))
        }
    } }
    val tiles = remember(all, hidden) { all.filter { it.id.name !in hidden } }
    // One panel at a time, under the row it belongs to. After a tile is hidden, the row is all that is left of it.
    var kind by rememberSaveable { mutableStateOf(if (openHeld) PanelKind.MANAGE else PanelKind.EXPLAIN) }
    var panelTile by rememberSaveable { mutableStateOf(openTile?.name) }
    var panelRow by rememberSaveable { mutableIntStateOf(0) }
    val look = LocalLook.current
    if (tiles.isEmpty()) {
        if (hidden.isNotEmpty() && onHide != null) {
            // All of them hidden: the way back stays in their place.
            TilePanel(Panel(PanelKind.EMPTY, null, null), 0.dp, hidden) { name, hide -> panelTile = null; onHide(name, hide) }
        }
        return
    }
    BoxWithConstraints {
        // Large: two wide tiles per row with big figures. Compact: three per row on phones.
        val gap = if (look.largeTiles) 12.dp else 8.dp
        val columns = if (look.largeTiles) (maxWidth / 168.dp).toInt().coerceIn(2, 4) else (maxWidth / 112.dp).toInt().coerceIn(2, 5)
        // Larger text needs wider tiles.
        val threeFit = (maxWidth - gap * 2) / 3 >= 96.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val rows = remember(tiles.size, columns, threeFit) { DetailTiles.rows(tiles.size, columns, threeFit) }
        val starts = remember(rows) { rows.runningFold(0) { sum, n -> sum + n } }
        fun rowOf(i: Int) = starts.indexOfLast { it <= i }.coerceAtMost(rows.lastIndex)

        val width = constraints.maxWidth.toFloat()
        val gapPx = with(LocalDensity.current) { gap.toPx() }
        // When a tile goes or comes back, the others slide to their new places.
        val move: AnimationSpec<Float> = if (look.animated) spring(dampingRatio = 0.85f, stiffness = 320f) else snap()
        val slots = tiles.mapIndexed { i, t ->
            key(t.id) {
                val row = rowOf(i)
                val w = (width - gapPx * (rows[row] - 1)) / rows[row]
                Slot(
                    x = animateFloatAsState((i - starts[row]) * (w + gapPx), move, label = "x"),
                    width = animateFloatAsState(w, move, label = "width"),
                    row = animateFloatAsState(row.toFloat(), move, label = "row"),
                    target = row,
                )
            }
        }
        // Tiles that come back later fade in; the first ones are simply there.
        var settled by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { settled = true }
        val rowCount = animateFloatAsState(rows.size.toFloat(), move, label = "rows")

        val shownTile = tiles.firstOrNull { it.id.name == panelTile }
        val panel = when {
            panelTile == null -> null
            kind == PanelKind.HIDDEN -> DetailTile.entries.firstOrNull { it.name == panelTile && it.name in hidden }?.let { Panel(kind, it, null) }
            else -> shownTile?.let { Panel(kind, it.id, it) }
        }
        val panelAt = if (kind == PanelKind.HIDDEN) panelRow.coerceIn(0, rows.lastIndex) else tiles.indexOf(shownTile).let { if (it < 0) -1 else rowOf(it) }

        Layout(
            contents = listOf(
                {
                    tiles.forEachIndexed { i, t ->
                        key(t.id) {
                            val row = rowOf(i)
                            TileView(
                                t, column = i - starts[row], selected = panel?.tile === t, large = look.largeTiles && rows[row] <= columns, late = settled,
                                onHold = if (onHide == null) null else { { kind = PanelKind.MANAGE; panelTile = t.id.name } },
                            ) {
                                panelTile = if (panel?.tile === t) null else t.id.name
                                kind = PanelKind.EXPLAIN
                            }
                        }
                    }
                },
                {
                    rows.indices.forEach { r ->
                        key(r) {
                            TilePanel(panel.takeIf { panelAt == r }, gap, hidden) { name, hide ->
                                onHide?.invoke(name, hide)
                                if (hide) { panelRow = r; panelTile = name; kind = PanelKind.HIDDEN } else panelTile = null
                            }
                        }
                    }
                },
            ),
        ) { (tileNodes, panelNodes), box ->
            val placedTiles = tileNodes.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(slots[i].width.value.roundToInt().coerceAtLeast(0))) }
            val placedPanels = panelNodes.map { it.measure(Constraints.fixedWidth(box.maxWidth)) }
            val heights = IntArray(rows.size)
            placedTiles.forEachIndexed { i, p -> heights[slots[i].target] = maxOf(heights[slots[i].target], p.height) }
            val g = gap.roundToPx()
            // The top of each row, and of the place after the last one.
            val tops = IntArray(rows.size + 1)
            for (r in rows.indices) tops[r + 1] = tops[r] + heights[r] + placedPanels[r].height + g
            // Between two rows while moving; a tile from a row that has gone starts below the last one.
            fun top(row: Float): Float {
                if (row >= rows.size) return tops[rows.size] + (row - rows.size) * (heights.last() + g)
                val r = row.coerceAtLeast(0f)
                val a = r.toInt()
                return tops[a] + (tops[a + 1] - tops[a]) * (r - a)
            }
            layout(box.maxWidth, (top(rowCount.value) - g).roundToInt().coerceAtLeast(0)) {
                for (r in rows.indices) placedPanels[r].place(0, tops[r] + heights[r])
                placedTiles.forEachIndexed { i, p -> p.place(slots[i].x.value.roundToInt(), top(slots[i].row.value).roundToInt()) }
            }
        }
    }
}

/** Where a tile is, on its way to row [target]: read while laying out, so moving does not recompose anything. */
private class Slot(val x: State<Float>, val width: State<Float>, val row: State<Float>, val target: Int)

/** What the panel under a row is for: the explanation, the options of a held tile, "hidden, undo", or no tiles left. */
private enum class PanelKind { EXPLAIN, MANAGE, HIDDEN, EMPTY }

private class Panel(val kind: PanelKind, val id: DetailTile?, val tile: Tile?)

/**
 * The panel right under a row of tiles: what the tapped tile means, or hiding the held one. It unfolds,
 * folds away with its content still on it, and fades over to the next panel in the same row.
 */
@Composable
private fun TilePanel(
    panel: Panel?, gap: androidx.compose.ui.unit.Dp, hidden: Set<String>, onHide: (String, Boolean) -> Unit,
) {
    val look = LocalLook.current
    AnimatedContent(
        panel, contentKey = { p -> p?.let { it.kind to it.id } }, label = "tilePanel",
        transitionSpec = {
            (fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(120)))
                .using(SizeTransform(clip = true) { _, _ -> spring(dampingRatio = 0.85f, stiffness = 420f) })
        },
    ) { p ->
        if (p == null) { Spacer(Modifier.fillMaxWidth()); return@AnimatedContent }
        val shape = RoundedCornerShape(16.dp)
        val color = p.tile?.color ?: Color.White
        Column(
            Modifier.padding(top = gap).fillMaxWidth().clip(shape).background(look.veil)
                .border(1.dp, color.copy(alpha = 0.45f), shape)
                .padding(horizontal = 12.dp, vertical = if (p.kind == PanelKind.EXPLAIN) 12.dp else 0.dp),
        ) {
            when (p.kind) {
                PanelKind.EXPLAIN -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 10.dp).size(8.dp).clip(CircleShape).background(color))
                    val detail = p.tile?.detail.orEmpty()
                    Text(remember(detail) { unbreakable(detail) }, style = MaterialTheme.typography.bodySmall, color = TextDim)
                }
                PanelKind.MANAGE, PanelKind.EMPTY -> androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.tile?.let { t -> PanelButton("Hide ${t.label}", color) { onHide(t.id.name, true) } }
                    for (t in DetailTile.of(hidden)) PanelButton("+ ${t.label}", Color.White, "Show ${t.label}") { onHide(t.name, false) }
                }
                PanelKind.HIDDEN -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${p.id?.label} hidden", style = MaterialTheme.typography.bodyMedium, color = TextDim, modifier = Modifier.weight(1f))
                    PanelButton("Undo", Color.White) { p.id?.let { onHide(it.name, false) } }
                }
            }
        }
    }
}

/** A small button in the panel of a held tile: "Hide Wind", or "+ UV index" for one that is hidden. */
@Composable
private fun PanelButton(text: String, color: Color, spoken: String = text, onClick: () -> Unit) {
    OutlinedButton(
        onClick, Modifier.heightIn(min = 32.dp), contentPadding = PaddingValues(horizontal = 12.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1,
            modifier = Modifier.semantics { contentDescription = spoken })
    }
}

@Composable
private fun TileView(t: Tile, column: Int, selected: Boolean, large: Boolean, late: Boolean, onHold: (() -> Unit)?, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(if (large) 22.dp else 18.dp)
    val number = t.value.substringBefore(' ')
    val unit = t.value.substringAfter(' ', "")
    // The scale runs up to its value when the tile first comes into view, one column after the other. A
    // refresh later on moves it from the old value to the new one. Still when the animations are off.
    val intro = remember { Animatable(if (look.animated) 0f else 1f) }
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(seen, look.animated) {
        if (!look.animated) intro.snapTo(1f)
        else if (seen && intro.value < 1f) {
            delay(column * 70L)
            intro.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 70f))
        }
    }
    val appear = remember { Animatable(if (late && look.animated) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(220, delayMillis = 140)) }
    val fraction = animateFloatAsState(t.fraction.coerceIn(0f, 1f), spring(stiffness = 90f), label = "scale")
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 700f), label = "press")
    val turn = animateFloatAsState(if (selected) 180f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "chevron")
    val edge by animateColorAsState(if (selected) t.color.copy(alpha = 0.6f) else Color.Transparent, label = "edge")
    Box(
        Modifier
            .onVisibilityChanged(minFractionVisible = 0.4f) { if (it) seen = true }
            .graphicsLayer { scaleX = press.value; scaleY = press.value; alpha = appear.value }
            .clip(shape)
            .background(look.veil)
            .border(1.dp, LitEdge, shape)
            .border(1.dp, edge, shape)
            .combinedClickable(
                interactionSource = touch, indication = LocalIndication.current,
                onClickLabel = if (selected) "Close" else "Explain", onClick = onClick,
                onLongClickLabel = if (onHold != null) "Hide or show tiles" else null, onLongClick = onHold,
            )
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (large) 16.dp else 12.dp, vertical = if (large) 14.dp else 10.dp)
                .clearAndSetSemantics { contentDescription = "${t.label}: ${t.value}, ${t.level}. ${t.detail}" }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.label, style = if (large) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                    color = TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                // The compact tile has no room to spare; there the whole tile being a button has to do.
                if (large) {
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = TextFaint,
                        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn.value })
                }
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = if (large) 6.dp else 2.dp)) {
                // Figures are set tight, about -0.025em; the unit beside them keeps normal spacing.
                Text(number, style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
                    color = Color.White, maxLines = 1, letterSpacing = if (large) (-0.8).sp else (-0.5).sp,
                    modifier = Modifier.alignByBaseline())
                if (unit.isNotEmpty()) {
                    Text(unit, style = MaterialTheme.typography.labelMedium, color = TextDim, maxLines = 1,
                        modifier = Modifier.padding(start = 3.dp).alignByBaseline())
                }
                if (t.windDir != null) {
                    // Arrow points where the wind blows to (meteorological direction + 180°); it swings in like a vane.
                    Canvas(
                        Modifier.padding(start = 6.dp, bottom = 6.dp).size(13.dp)
                            .graphicsLayer { rotationZ = t.windDir + 180f - (1f - intro.value) * 140f }
                    ) {
                        val p = Path().apply {
                            moveTo(size.width / 2, 0f); lineTo(size.width, size.height)
                            lineTo(size.width / 2, size.height * 0.72f); lineTo(0f, size.height); close()
                        }
                        drawPath(p, t.color)
                    }
                }
            }
            Text(t.level, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
                color = t.color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ScaleBar(t, Modifier.padding(top = if (large) 10.dp else 7.dp)) { fraction.value * intro.value }
        }
        RainOnGlass(t.label.hashCode(), Modifier.matchParentSize())
    }
}

/** Keeps a number with its unit and "µg/m³" in one piece, so a line never ends in "16" or starts with "d.". */
private fun unbreakable(text: String): String =
    text.replace(Regex("(\\d) (?=[°%a-zA-Zµ])"), "$1\u00A0").replace("µg/m³", "µg\u2060/\u2060m³")

/** Where the value sits: a marker on a colour scale, or a bar filled in the level colour. */
@Composable
private fun ScaleBar(t: Tile, modifier: Modifier = Modifier, at: () -> Float) {
    Canvas(modifier.fillMaxWidth().height(5.dp)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        val x = at().coerceIn(0f, 1f) * size.width
        if (t.scale != null) {
            drawRoundRect(Brush.horizontalGradient(t.scale), cornerRadius = r, alpha = 0.55f)
            val cx = x.coerceIn(size.height / 2, size.width - size.height / 2)
            drawCircle(Color.Black.copy(alpha = 0.4f), size.height / 2 + 2.5.dp.toPx(), Offset(cx, size.height / 2))
            drawCircle(Color.White, size.height / 2 + 1.dp.toPx(), Offset(cx, size.height / 2))
        } else {
            drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = r)
            // Below the width of its round ends the bar would jump into view, so it fades in there.
            if (x > 0f) drawRoundRect(t.color, alpha = (x / size.height).coerceAtMost(1f), size = Size(x.coerceAtLeast(size.height), size.height), cornerRadius = r)
        }
    }
}

private fun aqiColor(aqi: Int): Color = when {
    aqi <= 20 -> Color(0xFF50F0E6)
    aqi <= 40 -> Color(0xFF50CCAA)
    aqi <= 60 -> Color(0xFFF0E641)
    aqi <= 80 -> Color(0xFFFF5050)
    aqi <= 100 -> Color(0xFF960032)
    else -> Color(0xFF7D2181)
}

// ---- Model agreement -------------------------------------------------------------------------

/** Whether [ConsensusCard] has enough data to show: today, tomorrow and at least two models. */
fun hasConsensus(f: Forecast, zone: ZoneId, todayEpochDay: Long): Boolean {
    val c = f.consensus ?: return false
    val idx0 = c.dates.indexOfFirst { Instant.ofEpochSecond(it).atZone(zone).toLocalDate().toEpochDay() == todayEpochDay }
    return idx0 >= 0 && idx0 + 1 < c.dates.size && c.models.count { it.highs.getOrNull(idx0 + 1) != null } >= 2
}

@Composable
fun ConsensusCard(
    f: Forecast, fmt: Format, zone: ZoneId, todayEpochDay: Long,
    /** Whether the table with each model's figures is open from the start. */
    startOpen: Boolean = false,
) {
    val c = f.consensus ?: return
    val idx0 = c.dates.indexOfFirst { Instant.ofEpochSecond(it).atZone(zone).toLocalDate().toEpochDay() == todayEpochDay }
    if (idx0 < 0 || idx0 + 1 >= c.dates.size) return
    val idx1 = idx0 + 1
    val runs = c.models.filter { it.highs.getOrNull(idx1) != null }
    if (runs.size < 2) return
    val tomorrowHighs = runs.mapNotNull { it.highs.getOrNull(idx1) }
    // Judged on the rounded figure that is shown next to it.
    val spread = fmt.tempValue(tomorrowHighs.max()) - fmt.tempValue(tomorrowHighs.min())
    val rain = Agreement.precipitation(runs.mapNotNull { it.precip.getOrNull(idx1) })
    var open by rememberSaveable { mutableStateOf(startOpen) }
    val turn = animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "chevron")
    GlassCard(
        "Model agreement", trailing = "Tomorrow, ${runs.size} models",
        modifier = Modifier.clip(CardShape).clickable(onClickLabel = if (open) "Hide the models" else "Show each model") { open = !open },
        action = {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = TextFaint,
                modifier = Modifier.padding(start = 6.dp).size(18.dp).graphicsLayer { rotationZ = turn.value })
        },
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            // At least 8 degrees and 5 mm wide, so models that nearly agree also look close together.
            val mid = (tomorrowHighs.max() + tomorrowHighs.min()) / 2
            val half = maxOf(4.0, (tomorrowHighs.max() - tomorrowHighs.min()) / 2)
            AgreementRow(
                "Temperature", Agreement.temperature(spread.toDouble()), tomorrowHighs.map { ((it - mid + half) / (2 * half)).toFloat() },
                if (spread == 0) fmt.temp(mid) else "${fmt.temp(tomorrowHighs.min())} to ${fmt.temp(tomorrowHighs.max())}",
                spoken = "highs within $spread°",
            )
            if (rain != null) {
                val width = maxOf(5.0, rain.max)
                AgreementRow(
                    "Precipitation", rain.level, runs.mapNotNull { it.precip.getOrNull(idx1) }.map { (it / width).toFloat() },
                    agreementRange(rain, fmt), spoken = agreementText(rain, fmt),
                )
            }
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                ModelTable(runs, idx0, idx1, fmt)
            }
        }
    }
}

/** Each model's high, low and precipitation, a line per model. Very large text leaves room for tomorrow only. */
@Composable
private fun ModelTable(runs: List<app.rainerr.weather.data.ModelRun>, today: Int, tomorrow: Int, fmt: Format) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val days = if (scale <= 1.3f) listOf("Today" to today, "Tomorrow" to tomorrow) else listOf("Tomorrow" to tomorrow)
    val temps = 72.dp * scale
    val amounts = 34.dp * scale
    val unit = fmt.precip(1.0).substringAfter(' ')
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
            Spacer(Modifier.weight(1f))
            for ((name, _) in days) {
                Text(name, style = MaterialTheme.typography.labelSmall, color = TextFaint, modifier = Modifier.width(temps), textAlign = TextAlign.End, maxLines = 1)
                Text(unit, style = MaterialTheme.typography.labelSmall, color = TextFaint, modifier = Modifier.width(amounts), textAlign = TextAlign.End, maxLines = 1)
            }
        }
        for (run in runs) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(run.label, style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            for ((_, i) in days) {
                val mm = run.precip.getOrNull(i)
                val wet = (mm ?: 0.0) >= Agreement.WET_MM
                Text(hiLo(run.highs.getOrNull(i), run.lows.getOrNull(i), fmt), style = MaterialTheme.typography.bodySmall,
                    color = if (i == tomorrow) Color.White else TextDim, modifier = Modifier.width(temps), textAlign = TextAlign.End, maxLines = 1)
                Text(
                    when { mm == null -> ""; wet -> fmt.precip(mm).substringBefore(' '); else -> "Dry" },
                    style = MaterialTheme.typography.bodySmall, color = if (wet) RainBlue else TextFaint,
                    modifier = Modifier.width(amounts), textAlign = TextAlign.End, maxLines = 1,
                )
            }
        }
    }
}

/** The amounts the models give for tomorrow: "Dry", "1.5 mm" or "0 to 3.8 mm". */
internal fun agreementRange(p: Agreement.Precipitation, fmt: Format): String {
    if (p.wet == 0) return "Dry"
    val least = fmt.precip(p.min)
    val most = fmt.precip(p.max)
    return if (least == most) most else "${least.substringBefore(' ')} to $most"
}

/** What the models say about tomorrow's precipitation together: "5 of 7 expect it, up to 2.4 mm". */
internal fun agreementText(p: Agreement.Precipitation, fmt: Format): String {
    val most = fmt.precip(p.max)
    return when (p.wet) {
        0 -> "All expect it dry"
        p.models -> if (fmt.precip(p.min) == most) "All expect $most" else "${fmt.precip(p.min)} to $most"
        else -> "${p.wet} of ${p.models} expect it, up to $most"
    }
}

/**
 * One thing the models are compared on: a dot per model on a line, at [dots] from 0 to 1, and the range.
 * Close together means they agree; the colour says how well.
 */
@Composable
private fun AgreementRow(what: String, level: Agreement.Level, dots: List<Float>, range: String, spoken: String) {
    val color = when (level) {
        Agreement.Level.HIGH -> Good
        Agreement.Level.MEDIUM -> Okay
        Agreement.Level.LOW -> Warn
    }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .clearAndSetSemantics { contentDescription = "$what: ${level.label.lowercase()} agreement, $spoken" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(what, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.width(92.dp * scale), maxLines = 1)
        Canvas(Modifier.weight(1f).height(12.dp).padding(horizontal = 6.dp)) {
            val y = size.height / 2
            val r = 4.dp.toPx()
            drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, y), Offset(size.width, y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            // See-through, so models that say the same add up to a brighter dot.
            for (d in dots) drawCircle(color, r, Offset(r + d.coerceIn(0f, 1f) * (size.width - 2 * r), y), alpha = 0.6f)
        }
        Text(range, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.width(92.dp * scale), textAlign = TextAlign.End, maxLines = 1)
    }
}

private fun hiLo(hi: Double?, lo: Double?, fmt: Format): String =
    if (hi == null || lo == null) "–" else "${fmt.temp(hi)} / ${fmt.temp(lo)}"

// ---- Attribution -----------------------------------------------------------------------------

@Composable
fun Attribution(f: Forecast, location: app.rainerr.weather.data.SavedLocation? = null, fmt: Format? = null) {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // Exactly where the forecast is for: on a coast or in hills, a few kilometres change the weather.
        if (location != null && fmt != null) {
            Text(
                "Forecast for ${fmt.coordinates(location.lat, location.lon)}" + (f.elevation?.let { " · ${fmt.elevation(it)} above sea level" } ?: ""),
                style = MaterialTheme.typography.labelMedium, color = TextFaint, textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Text(
            if (f.usedFallback) "Forecast: MET Norway (Open-Meteo unreachable)" else "Forecast model: ${f.model}",
            style = MaterialTheme.typography.labelMedium, color = TextFaint, textAlign = TextAlign.Center,
        )
        Text(
            "Data: Open-Meteo.com and MET Norway · CC BY 4.0",
            style = MaterialTheme.typography.labelSmall, color = TextFaint, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp).clickable { uri.openUri("https://open-meteo.com/") },
        )
        Text(
            "Models: ECMWF, DWD, Météo-France, UK Met Office, NOAA",
            style = MaterialTheme.typography.labelSmall, color = TextFaint, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** One-line description of the next 24 hours for the hourly card header. */
fun hourlySummary(hours: List<Hour>, fmt: Format, nowcast: String? = null): String? {
    if (hours.size < 6) return null
    val next = hours.take(24)
    val maxT = next.maxBy { it.temp }
    val minT = next.minBy { it.temp }
    val wetIdx = next.indexOfFirst { (it.precip ?: 0.0) >= 0.3 || ((it.precipProb ?: 0) >= 70 && (it.precip ?: 0.0) >= 0.1) }
    val total = next.sumOf { it.precip ?: 0.0 }
    val wetCode = next.firstOrNull { (it.precip ?: 0.0) >= 0.1 }?.code
    // Total amount in words, so a chance in percent is never the whole story.
    val amount = if (total >= 0.1 && wetCode != null) " About ${fmt.precip(total)} of ${precipWord(wetCode)} in the next 24 hours." else ""
    // A wet hour can carry a dry weather code (for example "Cloudy" with 0.4 mm): name the precipitation.
    fun wetLabel(code: Int) = if (precipWord(code) == "precipitation") "Rain" else Condition.label(code)
    if (nowcast != null) {
        // The 15-minute nowcast already describes the next hours; avoid a second, coarser opinion.
        return "High ${fmt.temp(maxT.temp)}, low ${fmt.temp(minT.temp)} over the next 24 hours.$amount"
    }
    return when {
        wetIdx == 0 -> "${wetLabel(next[0].code)} now, " + (next.indexOfFirst { (it.precip ?: 0.0) < 0.1 }
            .takeIf { it > 0 }?.let { "easing in about $it h." } ?: "continuing through the day.") + amount
        wetIdx > 0 -> "${wetLabel(next[wetIdx].code)} expected in about $wetIdx h.$amount"
        abs(maxT.temp - minT.temp) < 2 -> "Dry and steady around ${fmt.temp(next.first().temp)} for the next 24 hours."
        else -> "Dry for the next 24 hours. High ${fmt.temp(maxT.temp)}, low ${fmt.temp(minT.temp)}."
    }
}
