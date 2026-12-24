package app.rainerr.weather.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import app.rainerr.weather.domain.Sky
import app.rainerr.weather.ui.theme.skyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.sin
import kotlin.random.Random

/** Particles are generated once; each frame only evaluates positions (no allocations per frame). */
private class Particles(count: Int, seed: Int) {
    val x = FloatArray(count)
    val phase = FloatArray(count)
    val speed = FloatArray(count)
    val size = FloatArray(count)

    init {
        val r = Random(seed)
        for (i in 0 until count) {
            x[i] = r.nextFloat(); phase[i] = r.nextFloat(); speed[i] = 0.6f + r.nextFloat() * 0.8f; size[i] = r.nextFloat()
        }
    }
}

// Soft round shapes of radius 1 around the origin. They are created once and placed with a transform,
// so they cost no allocation per frame.
private val SunGlow = Brush.radialGradient(
    0f to Color(0x8CFFF3CF), 0.16f to Color(0x5CFFE7A6), 0.45f to Color(0x24FFD98A), 1f to Color.Transparent,
    center = Offset.Zero, radius = 1f,
)
private val SunRay = Brush.radialGradient(
    0f to Color.Transparent, 0.14f to Color(0x0EFFF0C4), 0.5f to Color(0x07FFF0C4), 1f to Color.Transparent, center = Offset.Zero, radius = 1f,
)
/** One beam of light from the origin to the right, a narrow wedge of length 1. */
private val RayShape = Path().apply { moveTo(0f, 0f); lineTo(1f, -0.11f); lineTo(1f, 0.11f); close() }

/** What a cloud layer is multiplied with. By day they stay well below white, so the text on top stays readable. */
private val DayFair = ColorFilter.lighting(Color(0xFFB4C8E2), Color.Black)
private val DayGrey = ColorFilter.lighting(Color(0xFF93A3B8), Color.Black)
private val DayRain = ColorFilter.lighting(Color(0xFF56647A), Color.Black)
private val DayStorm = ColorFilter.lighting(Color(0xFF353D50), Color.Black)
private val NightFair = ColorFilter.lighting(Color(0xFF5A6890), Color.Black)
private val NightGrey = ColorFilter.lighting(Color(0xFF465265), Color.Black)
private val NightRain = ColorFilter.lighting(Color(0xFF2C3644), Color.Black)
private val MilkyWay = ColorFilter.lighting(Color(0xFF8FA4E8), Color.Black)
private val FogDay = ColorFilter.lighting(Color(0xFF98A3B0), Color.Black)
private val FogNight = ColorFilter.lighting(Color(0xFF66717E), Color.Black)

private val HazeWhite = Brush.radialGradient(listOf(Color.White, Color.Transparent), center = Offset.Zero, radius = 1f)

/**
 * Full-screen sky: gradient for condition and time of day, plus animated weather. Clouds drift in two
 * layers at their own pace; rain falls in three depth layers under them; snow, stars with a shooting
 * star now and then, sun beams, fog and lightning cover the other conditions. Drawing reads the frame clock only in the draw phase and sits in its own
 * layer, so the animation never recomposes or redraws the forecast on top of it.
 *
 * [full] draws every layer; otherwise a calmer version with fewer particles. [strength] scales the
 * amount of rain or snow with how heavy it is (1 = moderate). [floor] is the height in pixels of the
 * top edge of the first card: rain and snow fall through the open sky, land there and go no further,
 * and the stars stop there, so none of them shows between the words on a card.
 */
@Composable
fun SkyBackground(
    sky: Sky, isDay: Boolean, animate: Boolean, modifier: Modifier = Modifier, full: Boolean = true, strength: Float = 1f,
    floor: () -> Float = { Float.MAX_VALUE },
    /** Where the animation starts, in seconds; a still sky stays there. */
    startAt: Float = 0f,
    /** Kept up to date with this sky, so the water drops on the cards can show what lies behind them. */
    copy: SkyCopy? = null,
) {
    val (top, bottom) = skyColors(sky, isDay)
    val topColor by animateColorAsState(top, tween(900), label = "skyTop")
    val bottomColor by animateColorAsState(bottom, tween(900), label = "skyBottom")
    val time = remember { mutableFloatStateOf(startAt) }
    val context = LocalContext.current
    // "Remove animations" in the system accessibility settings sets the animator scale to 0.
    val motionAllowed = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    // Rain and snow need every frame. Clouds, haze, stars and the sun drift so slowly that about
    // 15 frames a second look the same and leave the display and battery alone the rest of the time.
    val fast = sky in setOf(Sky.DRIZZLE, Sky.RAIN, Sky.SLEET, Sky.SNOW, Sky.THUNDER)
    if (animate && motionAllowed) {
        val starry = !isDay && (sky == Sky.CLEAR || sky == Sky.PARTLY)
        LaunchedEffect(fast, starry) {
            val start = withFrameMillis { it } - (time.floatValue * 1000f).toLong()
            while (true) {
                // A shooting star crosses the sky in under a second and needs every frame too.
                if (!fast && !(starry && meteor(time.floatValue + 0.1f) >= 0f)) delay(66)
                withFrameMillis { time.floatValue = (it - start) / 1000f }
            }
        }
    }
    // The clouds are worked out once per app start, off the main thread, and fade in when they are ready.
    var cloudsReady by remember { mutableStateOf(CloudTexture.ready) }
    LaunchedEffect(Unit) {
        if (!cloudsReady) { withContext(Dispatchers.Default) { CloudTexture.prepare() }; cloudsReady = true }
    }
    val cloudAlpha by animateFloatAsState(if (cloudsReady) 1f else 0f, tween(700), label = "clouds")
    val farRain = remember { Particles(150, 7) }
    val midRain = remember { Particles(90, 17) }
    val nearRain = remember { Particles(34, 29) }
    val snowP = remember { Particles(110, 11) }
    val starP = remember { Particles(170, 3) }
    val amount = (if (full) 1f else 0.5f) * strength.coerceIn(0.3f, 1.6f)

    Box(
        modifier
            .fillMaxSize()
            .then(
                if (copy == null) Modifier else Modifier
                    .onGloballyPositioned { copy.origin = it.positionInWindow() }
                    .drawWithContent {
                        // Drawn once into the copy, which is then shown here and looked through by the cards.
                        copy.layer.record { this@drawWithContent.drawContent() }
                        drawLayer(copy.layer)
                        // The same sky blurred once for all frosted cards, which only draw it.
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val blur = 14.dp.toPx()
                            copy.frost.renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
                            copy.frost.record { drawLayer(copy.layer) }
                        }
                        if (!copy.recorded) copy.recorded = true
                    }
            )
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val t = time.floatValue
            val ground = floor().coerceAtMost(size.height)
            val c = if (cloudsReady) cloudAlpha else 0f
            when (sky) {
                Sky.CLEAR -> if (isDay) sun(t) else stars(starP, t, ground)
                Sky.PARTLY -> {
                    if (isDay) sun(t, 0.75f) else stars(starP, t, ground, 0.6f)
                    puffs(t, if (isDay) DayFair else NightFair, (if (isDay) 0.45f else 0.75f) * c)
                }
                Sky.CLOUDY -> deck(t, if (isDay) DayGrey else NightGrey, 0.9f * c)
                Sky.FOG -> fog(t, if (isDay) FogDay else FogNight, c)
                Sky.DRIZZLE -> { deck(t, if (isDay) DayRain else NightRain, 0.85f * c); rain(farRain, midRain, nearRain, t, amount * 0.6f, full, heavy = false, ground = ground) }
                Sky.RAIN -> { deck(t, if (isDay) DayRain else NightRain, c); rain(farRain, midRain, nearRain, t, amount, full, heavy = strength > 1.2f, ground = ground) }
                Sky.SLEET -> { deck(t, if (isDay) DayRain else NightRain, 0.9f * c); rain(farRain, midRain, nearRain, t, amount * 0.6f, full, heavy = false, ground = ground); snow(snowP, t, 0.4f * amount, ground) }
                Sky.SNOW -> { deck(t, if (isDay) DayGrey else NightGrey, 0.7f * c); snow(snowP, t, amount, ground) }
                Sky.THUNDER -> {
                    lightning(t, ground)
                    deck(t, if (isDay) DayStorm else NightRain, c)
                    rain(farRain, midRain, nearRain, t, amount * 1.2f, full, heavy = true, ground = ground)
                }
            }
        }
    }
}

/** The sun beyond the top right corner: a warm glow that breathes, and beams that turn very slowly. */
private fun DrawScope.sun(t: Float, strength: Float = 1f) {
    val x = size.width * 0.86f
    val y = size.height * 0.05f
    val r = size.width * 0.95f * (1f + 0.03f * sin(t * 0.5f))
    blob(SunGlow, x, y, r, r, strength)
    for (i in 0 until 11) {
        // Uneven beams, each with its own length, width and pace of brightening.
        val reach = size.width * (0.9f + 0.7f * hash01(i, 1, 7))
        val wide = 0.6f + 1.1f * hash01(i, 2, 7)
        val glow = strength * (0.55f + 0.45f * sin(t * (0.25f + 0.2f * hash01(i, 3, 7)) + i * 2.1f))
        // Four wedges inside each other make one beam with soft sides.
        for (k in 1..4) withTransform({
            translate(x, y); rotate(i * 360f / 11 + 14f * hash01(i, 4, 7) + t * 0.7f, Offset.Zero); scale(reach, reach * wide * k / 4f, Offset.Zero)
        }) { drawPath(RayShape, SunRay, alpha = glow.coerceIn(0f, 1f)) }
    }
}

/**
 * A night sky: many faint stars and a few bright ones, slightly warm or blue, drifting very slowly over
 * the pale band of the Milky Way. They thin out at [ground], where the forecast starts.
 */
private fun DrawScope.stars(p: Particles, t: Float, ground: Float, density: Float = 1f) {
    if (ground <= 0f) return
    val w = size.width
    val h = size.height
    if (CloudTexture.ready) {
        val open = (ground / (h * 0.3f)).coerceIn(0f, 1f)
        withTransform({ rotate(-32f, Offset(w * 0.5f, h * 0.2f)); scale(1.7f, 1f, Offset(w * 0.5f, h * 0.2f)) }) {
            with(CloudTexture.veil) { layer(t * w * 0.0004f, h * 0.06f, w * 1.3f, h * 0.28f, 0.3f * open * density, MilkyWay) }
        }
    }
    val fadeBand = 90f.dp2px(this)
    val n = (p.x.size * density).toInt()
    for (i in 0 until n) {
        val y = p.phase[i] * h * 0.8f
        val fade = (ground - y) / fadeBand
        if (fade <= 0f) continue
        // As in the real sky, bright ones are rare.
        val m = p.size[i] * p.size[i] * p.size[i]
        val x = ((p.x[i] + t * 0.0005f) % 1f) * w
        // Two waves of different length: an irregular flicker, stronger for the small stars.
        val s = p.speed[i]
        val flicker = 0.5f * sin(t * 1.9f * s + i) + 0.5f * sin(t * 3.1f * s + i * 2.3f)
        val alpha = ((0.38f + 0.6f * m) * (1f + (0.45f - 0.25f * m) * flicker) * fade.coerceAtMost(1f)).coerceIn(0f, 1f)
        val radius = (0.6f + 1.1f * m).dp2px(this)
        val color = when (i % 7) { 0 -> StarWarm; 1, 2 -> StarBlue; else -> Color.White }
        val center = Offset(x, y)
        if (m > 0.55f) blob(HazeWhite, x, y, radius * 5f, radius * 5f, alpha * 0.22f)
        drawCircle(color, radius, center, alpha = alpha)
    }
    shootingStar(t, ground)
}

private val StarWarm = Color(0xFFFFE3C2)
private val StarBlue = Color(0xFFCBDCFF)

private const val METEOR_SLOT = 17f
private const val METEOR_TIME = 0.85f

/** How far the shooting star of this moment has come, 0..1, or -1 while there is none. */
private fun meteor(t: Float): Float {
    val slot = (t / METEOR_SLOT).toInt()
    // About two in three of the 17-second slots have one, at an unpredictable moment.
    if (hash01(slot, 1, 77) > 0.65f) return -1f
    val u = (t - slot * METEOR_SLOT - hash01(slot, 2, 77) * (METEOR_SLOT - 2f)) / METEOR_TIME
    return if (u in 0f..1f) u else -1f
}

private fun DrawScope.shootingStar(t: Float, ground: Float) {
    val u = meteor(t)
    // Scrolled down there is too little open sky left: it would cross the first card.
    if (u < 0f || ground < size.height * 0.28f) return
    val slot = (t / METEOR_SLOT).toInt()
    val left = hash01(slot, 3, 77) < 0.5f
    val dir = if (left) 1f else -1f
    val x0 = size.width * (if (left) 0.05f + 0.35f * hash01(slot, 4, 77) else 0.95f - 0.35f * hash01(slot, 4, 77))
    val y0 = ground.coerceAtMost(size.height * 0.4f) * (0.15f + 0.35f * hash01(slot, 5, 77))
    // It slows a little as it burns out.
    val way = size.width * 0.55f * (1f - (1f - u) * (1f - u))
    val head = Offset(x0 + dir * way, y0 + way * 0.42f)
    val glow = (u / 0.12f).coerceAtMost(1f) * ((1f - u) / 0.45f).coerceAtMost(1f)
    val tail = (size.width * 0.3f * glow).coerceAtMost(way)
    val end = Offset(head.x - dir * tail, head.y - tail * 0.42f)
    drawLine(
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f * glow), Color.Transparent), head, end),
        head, end, strokeWidth = 1.6f.dp2px(this), cap = StrokeCap.Round,
    )
    val r = 5f.dp2px(this)
    blob(HazeWhite, head.x, head.y, r, r, 0.6f * glow)
}

/** Loose clouds with sky between them, a far and a near layer. */
private fun DrawScope.puffs(t: Float, tint: ColorFilter, alpha: Float) {
    if (alpha <= 0f) return
    val w = size.width
    val h = size.height
    with(CloudTexture.puffs) {
        layer(-t * w * 0.004f + w * 0.9f, h * 0.02f, w * 1.7f, h * 0.2f, alpha * 0.6f, tint)
        layer(-t * w * 0.009f, h * 0.1f, w * 2.8f, h * 0.3f, alpha, tint)
    }
}

/** A closed deck of cloud along the top that frays towards the open sky below, in two layers. */
private fun DrawScope.deck(t: Float, tint: ColorFilter, alpha: Float) {
    if (alpha <= 0f) return
    val w = size.width
    val h = size.height
    with(CloudTexture.deck) {
        layer(-t * w * 0.004f + w * 1.1f, -h * 0.03f, w * 2.2f, h * 0.44f, alpha * 0.6f, tint)
        layer(-t * w * 0.01f, -h * 0.06f, w * 3f, h * 0.34f, alpha, tint)
    }
}

/** Banks of fog: long, soft veils that slide past each other and thicken and thin. */
private fun DrawScope.fog(t: Float, tint: ColorFilter, alpha: Float) {
    if (alpha <= 0f) return
    val w = size.width
    val h = size.height
    for (i in 0 until 4) {
        val dir = if (i % 2 == 0) 1f else -1f
        val breath = 0.75f + 0.25f * sin(t * 0.2f + i * 1.7f)
        with(CloudTexture.veil) {
            layer(dir * t * w * (0.01f + 0.004f * i) + w * 1.3f * i, h * (-0.12f + 0.13f * i), w * (2.2f + 0.5f * i), h * 0.36f, alpha * 0.6f * breath, tint)
        }
    }
}

private fun DrawScope.blob(brush: Brush, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
    withTransform({ translate(x, y); scale(rx, ry, Offset.Zero) }) { drawCircle(brush, 1f, Offset.Zero, alpha = alpha) }
}

/**
 * Rain in three depths: a fine distant curtain, a middle layer, and a few long, fast streaks close to
 * the glass. [amount] scales how many drops fall; [heavy] lengthens and tilts them.
 */
private fun DrawScope.rain(
    far: Particles, mid: Particles, near: Particles, t: Float, amount: Float, full: Boolean, heavy: Boolean, ground: Float,
) {
    val slant = if (heavy) 0.2f else 0.11f
    val stretch = if (heavy) 1.3f else 1f
    rainLayer(far, amount, t, 13f * stretch, 1f, Color(0x2EDCE9FA), 0.75f, slant, ground, splash = false)
    rainLayer(mid, amount, t, 26f * stretch, 1.4f, Color(0x47DCE9FA), 1.15f, slant, ground, splash = true)
    if (full) rainLayer(near, amount, t, 54f * stretch, 2.1f, Color(0x5CE6F0FF), 1.7f, slant, ground, splash = true)
}

private fun DrawScope.rainLayer(
    p: Particles, amount: Float, t: Float, lenDp: Float, widthDp: Float, color: Color, speed: Float, slant: Float,
    ground: Float, splash: Boolean,
) {
    // Round ends only show on the wider streaks; the fine distant ones are drawn the cheap way.
    val cap = if (widthDp > 1.2f) StrokeCap.Round else StrokeCap.Butt
    val n = (p.x.size * amount).toInt().coerceIn(0, p.x.size)
    val h = size.height
    val w = size.width
    val stroke = widthDp.dp2px(this)
    val fadeBand = 240f.dp2px(this)
    for (i in 0 until n) {
        val len = lenDp.dp2px(this) * (0.7f + p.size[i] * 0.6f)
        val y = ((p.phase[i] + t * p.speed[i] * speed) % 1.15f) * (h + len) - len
        // Drops start left of the screen so the slanted fall still covers the left edge.
        val x = (p.x[i] * (1f + slant) - slant) * w + y * slant
        // No hard line where the rain stops: every drop has its own landing depth on the card, half of
        // them splash there, and the rest carry on behind the glass and fade out.
        val land = ground + p.size[i] * 44f.dp2px(this)
        if (y + len <= land) {
            drawLine(color, Offset(x, y), Offset(x + len * slant, y + len), strokeWidth = stroke, cap = cap)
            continue
        }
        if (splash && i % 2 == 0) {
            if (y >= land) continue
            val hit = Offset(x + (land - y) * slant, land)
            drawLine(color, Offset(x, y), hit, strokeWidth = stroke, cap = cap)
            // Droplets jump from the landing point in small arcs, clear of the streak that is still coming in.
            val k = (y + len - land) / len
            val reach = (4f + lenDp * 0.16f).dp2px(this)
            val alpha = (color.alpha * 1.7f * (1f - k)).coerceIn(0f, 1f)
            for (d in 0 until 3) {
                val side = (d - 1) * 0.9f + (hash01(i, d, 5) - 0.5f) * 0.7f
                val rise = (0.6f + 0.6f * hash01(i, d, 6)) * 4f * k * (1f - k)
                drawCircle(
                    color, stroke * (0.55f + 0.25f * hash01(i, d, 8)), Offset(hit.x + side * reach * k, hit.y - rise * reach),
                    alpha = alpha / color.alpha,
                )
            }
        } else {
            val fade = 1f - (y + len - land) / fadeBand
            if (fade <= 0f) continue
            drawLine(
                color.copy(alpha = color.alpha * fade * 0.7f), Offset(x, y), Offset(x + len * slant, y + len),
                strokeWidth = stroke, cap = cap,
            )
        }
    }
}

private fun DrawScope.snow(p: Particles, t: Float, amount: Float, ground: Float) {
    val n = (p.x.size * amount).toInt().coerceIn(0, p.x.size)
    for (i in 0 until n) {
        // Large flakes are close: they fall faster, sway more and are brighter than the small ones behind.
        val depth = 0.4f + p.size[i] * 0.6f
        val y = ((p.phase[i] + t * p.speed[i] * 0.09f * depth) % 1.1f) * size.height
        // Flakes thin out over the first card instead of stopping at a line.
        val fade = 1f - ((y - ground) / 200f.dp2px(this)).coerceIn(0f, 1f)
        if (fade <= 0f) continue
        val x = p.x[i] * size.width + sin(t * 0.8f + p.phase[i] * 10f) * 14f.dp2px(this) * depth
        // Soft-edged, so a flake never reads as a dot of the interface.
        val r = (1.6f + p.size[i] * 3.6f).dp2px(this)
        blob(HazeWhite, x, y, r, r, (0.3f + 0.6f * depth * depth) * fade)
    }
}

/**
 * Lightning inside the clouds: a glow at a different place and after a different pause each time,
 * with a second, weaker flicker, and for about half of the strikes a bolt that comes out below them. The
 * screen as a whole never flashes.
 */
private fun DrawScope.lightning(t: Float, ground: Float) {
    val slot = (t / 4f).toInt()
    val seed = (slot * 7919 + 13) % 97 / 97f
    // Roughly every other slot stays dark, so strikes come 4 to 12 seconds apart.
    if (seed < 0.45f) return
    val u = t - slot * 4f - seed * 2.5f
    val a = when {
        u < 0f -> 0f
        u < 0.09f -> 0.55f
        u < 0.16f -> 0.1f
        u < 0.26f -> 0.35f
        u < 0.6f -> 0.35f * (1f - (u - 0.26f) / 0.34f)
        else -> 0f
    }
    if (a <= 0f) return
    val x = size.width * (0.15f + ((slot * 31 + 7) % 71) / 71f * 0.7f)
    blob(HazeWhite, x, size.height * 0.12f, size.width * 0.75f, size.height * 0.26f, a)
    drawRect(Color.White.copy(alpha = a * 0.06f))
    if (hash01(slot, 1, 41) < 0.55f) bolt(slot, x, ground, (a * 1.7f).coerceAtMost(1f))
}

/** A jagged bolt from the clouds towards [ground], with one branch. */
private fun DrawScope.bolt(slot: Int, x0: Float, ground: Float, alpha: Float) {
    val top = size.height * 0.1f
    val bottom = (ground * 0.95f).coerceAtMost(size.height * 0.42f)
    if (bottom - top < size.height * 0.08f) return
    val steps = 9
    val dy = (bottom - top) / steps
    val fork = 3 + (hash01(slot, 2, 41) * 3).toInt()
    fun run(x: Float, y: Float, count: Int, lean: Float, seed: Int, width: Float, light: Float) {
        var a = Offset(x, y)
        for (i in 0 until count) {
            val b = Offset(a.x + dy * (lean + (hash01(slot, i, seed) - 0.5f) * 1.5f), a.y + dy * (0.7f + 0.6f * hash01(slot, i, seed + 1)))
            drawLine(BoltGlow, a, b, strokeWidth = width * 5f, cap = StrokeCap.Round, alpha = light * 0.16f)
            drawLine(Color.White, a, b, strokeWidth = width, cap = StrokeCap.Round, alpha = light)
            if (seed == 43 && i == fork) run(b.x, b.y, 3, if (lean > 0) -0.7f else 0.7f, 53, width * 0.6f, light * 0.7f)
            a = b
        }
    }
    run(x0, top, steps, (hash01(slot, 3, 41) - 0.5f) * 0.5f, 43, 1.8f.dp2px(this), alpha)
}

private val BoltGlow = Color(0xFFB9C8FF)

private fun Float.dp2px(scope: DrawScope): Float = this * scope.density
