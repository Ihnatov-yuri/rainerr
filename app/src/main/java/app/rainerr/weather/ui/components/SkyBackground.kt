package app.rainerr.weather.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import app.rainerr.weather.domain.Sky
import app.rainerr.weather.ui.theme.skyColors
import kotlin.math.abs
import kotlinx.coroutines.delay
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
// so clouds and haze cost no allocation per frame.
private val CloudDark = Brush.radialGradient(
    listOf(Color(0xE6141A22), Color(0x80141A22), Color.Transparent), center = Offset.Zero, radius = 1f,
)
private val CloudMist = Brush.radialGradient(listOf(Color(0x1AC9D6E6), Color.Transparent), center = Offset.Zero, radius = 1f)
private val SunGlow = Brush.radialGradient(
    listOf(Color(0x66FFE9A8), Color(0x22FFD36B), Color.Transparent), center = Offset.Zero, radius = 1f,
)
private val HazeWhite = Brush.radialGradient(listOf(Color.White, Color.Transparent), center = Offset.Zero, radius = 1f)

/**
 * Full-screen sky: gradient for condition and time of day, plus animated weather. Rain falls in three
 * depth layers under a slowly drifting bank of storm clouds; snow, stars, sun glow, haze and lightning
 * cover the other conditions. Drawing reads the frame clock only in the draw phase and sits in its own
 * layer, so the animation never recomposes or redraws the forecast on top of it.
 *
 * [full] draws every layer; otherwise a calmer version with fewer particles. [strength] scales the
 * amount of rain or snow with how heavy it is (1 = moderate). [floor] is the height in pixels of the
 * top edge of the first card: rain and snow fall through the open sky, land there and go no further.
 */
@Composable
fun SkyBackground(
    sky: Sky, isDay: Boolean, animate: Boolean, modifier: Modifier = Modifier, full: Boolean = true, strength: Float = 1f,
    floor: () -> Float = { Float.MAX_VALUE },
) {
    val (top, bottom) = skyColors(sky, isDay)
    val topColor by animateColorAsState(top, tween(900), label = "skyTop")
    val bottomColor by animateColorAsState(bottom, tween(900), label = "skyBottom")
    val time = remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    // "Remove animations" in the system accessibility settings sets the animator scale to 0.
    val motionAllowed = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    // Rain and snow need every frame. Clouds, haze, stars and the sun drift so slowly that about
    // 15 frames a second look the same and leave the display and battery alone the rest of the time.
    val fast = sky in setOf(Sky.DRIZZLE, Sky.RAIN, Sky.SLEET, Sky.SNOW, Sky.THUNDER)
    if (animate && motionAllowed) {
        LaunchedEffect(fast) {
            val start = withFrameMillis { it } - (time.floatValue * 1000f).toLong()
            while (true) {
                if (!fast) delay(66)
                withFrameMillis { time.floatValue = (it - start) / 1000f }
            }
        }
    }
    val farRain = remember { Particles(150, 7) }
    val midRain = remember { Particles(90, 17) }
    val nearRain = remember { Particles(34, 29) }
    val snowP = remember { Particles(110, 11) }
    val starP = remember { Particles(90, 3) }
    val hazeP = remember { Particles(5, 5) }
    val cloudP = remember { Particles(9, 13) }
    val amount = (if (full) 1f else 0.5f) * strength.coerceIn(0.3f, 1.6f)

    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val t = time.floatValue
            val ground = floor().coerceAtMost(size.height)
            when (sky) {
                Sky.CLEAR -> if (isDay) sunGlow(t) else stars(starP, t)
                Sky.PARTLY -> { if (isDay) sunGlow(t) else stars(starP, t, 0.5f); haze(hazeP, t, 0.06f) }
                Sky.CLOUDY -> { clouds(cloudP, t, if (isDay) 0.35f else 0.55f); overcast(cloudP, t, if (isDay) 0.16f else 0.09f) }
                Sky.FOG -> haze(hazeP, t, 0.12f)
                Sky.DRIZZLE -> { clouds(cloudP, t, 0.6f); rain(farRain, midRain, nearRain, t, amount * 0.6f, full, heavy = false, ground = ground) }
                Sky.RAIN -> { clouds(cloudP, t, 0.85f); rain(farRain, midRain, nearRain, t, amount, full, heavy = strength > 1.2f, ground = ground) }
                Sky.SLEET -> { clouds(cloudP, t, 0.7f); rain(farRain, midRain, nearRain, t, amount * 0.6f, full, heavy = false, ground = ground); snow(snowP, t, 0.4f * amount, ground) }
                Sky.SNOW -> { clouds(cloudP, t, 0.3f); snow(snowP, t, amount, ground) }
                Sky.THUNDER -> { clouds(cloudP, t, 1f); rain(farRain, midRain, nearRain, t, amount * 1.2f, full, heavy = true, ground = ground); lightning(t) }
            }
        }
    }
}

private fun DrawScope.blob(brush: Brush, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
    withTransform({ translate(x, y); scale(rx, ry, Offset.Zero) }) { drawCircle(brush, 1f, Offset.Zero, alpha = alpha) }
}

private fun DrawScope.sunGlow(t: Float) {
    val r = size.width * 0.75f * (1f + 0.04f * sin(t * 0.6f))
    blob(SunGlow, size.width * 0.85f, size.height * 0.06f, r, r, 1f)
}

private fun DrawScope.stars(p: Particles, t: Float, density: Float = 1f) {
    val n = (p.x.size * density).toInt()
    for (i in 0 until n) {
        val alpha = 0.25f + 0.6f * abs(sin(t * 0.7f * p.speed[i] + p.phase[i] * 6.28f))
        // Most stars are pinpricks over the whole sky; every ninth one is bright and has a soft halo.
        val bright = i % 9 == 0
        val radius = (if (bright) 1.1f + p.size[i] * 0.9f else 0.45f + p.size[i] * 0.75f).dp2px(this)
        val center = Offset(p.x[i] * size.width, p.phase[i] * size.height * 0.8f)
        if (bright) drawCircle(Color.White.copy(alpha = alpha * 0.07f), radius * 2.2f, center)
        drawCircle(Color.White.copy(alpha = if (bright) alpha else alpha * 0.8f), radius, center)
    }
}

/** A bank of dark cloud along the top edge that drifts slowly; [darkness] is 0..1. */
private fun DrawScope.clouds(p: Particles, t: Float, darkness: Float) {
    val w = size.width
    val h = size.height
    blob(CloudDark, w / 2, -h * 0.03f, w * 1.1f, h * 0.2f, darkness * 0.85f)
    for (i in p.x.indices) {
        val r = w * (0.4f + p.size[i] * 0.35f)
        val x = ((p.x[i] * 1.5f + t * 0.007f * p.speed[i]) % 1.5f - 0.25f) * w
        val y = h * (-0.03f + p.phase[i] * 0.13f)
        blob(CloudDark, x, y, r, r * 0.5f, darkness)
        // A paler rim under every other cloud gives the bank some depth.
        if (i % 2 == 0) blob(CloudMist, x + r * 0.2f, y + r * 0.32f, r * 0.9f, r * 0.3f, darkness)
    }
}

/** Broad pale cloud in two slow layers across the upper half of an overcast sky. */
private fun DrawScope.overcast(p: Particles, t: Float, alpha: Float) {
    val w = size.width
    val h = size.height
    for (i in p.x.indices) {
        val near = i % 2 == 0
        val r = w * (if (near) 0.55f else 0.4f) * (0.8f + p.size[i] * 0.5f)
        val x = ((p.x[i] * 1.6f + t * (if (near) 0.006f else 0.003f) * p.speed[i]) % 1.6f - 0.3f) * w
        val y = h * (0.1f + p.phase[i] * 0.34f)
        blob(HazeWhite, x, y, r, r * 0.38f, alpha * (if (near) 1f else 0.7f))
    }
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
            val k = (y + len - land) / len
            val reach = (3f + lenDp * 0.16f).dp2px(this) * k
            val c = color.copy(alpha = color.alpha * 1.5f * (1f - k))
            drawLine(c, hit, Offset(hit.x - reach, hit.y - reach * 0.8f), strokeWidth = stroke, cap = cap)
            drawLine(c, hit, Offset(hit.x + reach * 1.1f, hit.y - reach * 0.7f), strokeWidth = stroke, cap = cap)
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

private fun DrawScope.haze(p: Particles, t: Float, alpha: Float) {
    for (i in p.x.indices) {
        val r = size.width * (0.35f + p.size[i] * 0.4f)
        val x = ((p.x[i] + t * 0.008f * p.speed[i]) % 1.4f - 0.2f) * size.width
        blob(HazeWhite, x, size.height * (0.08f + p.phase[i] * 0.5f), r, r, alpha)
    }
}

/**
 * Lightning inside the clouds: a glow at a different place and after a different pause each time,
 * with a second, weaker flicker. The screen as a whole never flashes.
 */
private fun DrawScope.lightning(t: Float) {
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
    blob(HazeWhite, x, size.height * 0.05f, size.width * 0.75f, size.height * 0.2f, a)
    drawRect(Color.White.copy(alpha = a * 0.06f))
}

private fun Float.dp2px(scope: DrawScope): Float = this * scope.density
