package app.rainerr.weather.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A copy of the animated sky that the cards can look through. [SkyBackground] records itself into
 * [layer] every frame and keeps [origin], its top left corner in the window, so a card can draw the
 * part of the sky that lies behind it and bend it inside its water drops. [frost] is the same sky
 * blurred, for frosted cards.
 */
@Stable
class SkyCopy(val layer: GraphicsLayer, val frost: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    var recorded by mutableStateOf(false)
}

@Composable
fun rememberSkyCopy(): SkyCopy {
    val layer = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    return remember(layer, frost) { SkyCopy(layer, frost) }
}

/** The sky behind the cards, when the screen has one to look through. Without it the drops are drawn by hand. */
val LocalSkyCopy = staticCompositionLocalOf<SkyCopy?> { null }

/**
 * Water on one card, as on a window in the rain. Beads of many sizes land all the time; where one
 * lands on a drop it joins it. A drop heavy enough runs down in short jerky stretches, wanders a
 * little, takes in the drops below it and leaves a wet streak and a few small beads behind. Still
 * drops dry off after a while and streaks sooner. Positions are in pixels of the card.
 */
internal class DropField(seed: Int) {
    private val rnd = Random(seed)
    var width = 0f
        private set
    var height = 0f
        private set

    val x = FloatArray(MAX)
    val y = FloatArray(MAX)
    val r = FloatArray(MAX)
    private val vy = FloatArray(MAX)
    private val drift = FloatArray(MAX)
    private val sliding = BooleanArray(MAX)
    /** A streak is the thin wet line a running drop leaves; it never joins or runs. */
    private val streak = BooleanArray(MAX)
    /** Seconds a running drop still holds before it moves on. */
    private val hold = FloatArray(MAX)
    /** Seconds until a still drop or a streak has dried off. */
    private val life = FloatArray(MAX)
    private val trail = FloatArray(MAX)
    private val beads = IntArray(MAX)
    /** How tall a still drop or a streak is against its width. */
    private val tall = FloatArray(MAX)
    private val outline = IntArray(MAX)
    var count = 0
        private set
    var anySliding = false
        private set

    private var spawnDebt = 0f
    private var density = 1f

    /** Alpha of drop [i]: a drop fades over its last three seconds, a streak over its whole life. */
    fun alpha(i: Int): Float = when {
        sliding[i] -> 1f
        streak[i] -> 0.6f * (life[i] / 4f).coerceIn(0f, 1f)
        else -> (life[i] / 3f).coerceIn(0f, 1f)
    }

    /** How tall drop [i] is against its width: a running drop is drawn out. */
    fun stretch(i: Int): Float = if (sliding[i]) 1.3f else tall[i]

    /** Which of the few drop outlines [i] has, so they are not all the same oval. */
    fun shape(i: Int): Int = outline[i]

    fun isStreak(i: Int): Boolean = streak[i]

    fun resize(w: Float, h: Float, density: Float, wetness: Float) {
        if (w == width && h == height) return
        val first = width == 0f
        width = w; height = h; this.density = density
        // Drops that no longer fit go.
        var k = 0
        while (k < count) { if (x[k] > w || y[k] > h) remove(k) else k++ }
        // Already wet when the card first shows: run the field for a while in coarse steps.
        if (first) repeat(600) { step(1f / 15f, wetness) }
    }

    fun step(dtIn: Float, wetness: Float) {
        if (width <= 0f || height <= 0f) return
        // Long enough for the few steps a second of still beads, short enough to keep a running drop smooth.
        val dt = dtIn.coerceIn(0f, 0.15f)
        val d = density
        // About one landing per 1500 dp² of card every 12 seconds at moderate rain.
        val areaDp = width / d * (height / d)
        spawnDebt += areaDp / 1500f * wetness.coerceIn(0.2f, 2f) / 12f * dt
        while (spawnDebt >= 1f) { spawnDebt -= 1f; land() }

        anySliding = false
        var i = 0
        while (i < count) {
            if (sliding[i]) {
                anySliding = true
                if (hold[i] > 0f) {
                    hold[i] -= dt
                } else {
                    // A heavier drop runs faster. Glass is never quite clean, so it catches now and then.
                    val terminal = ((r[i] / d - 1.6f) * 30f).coerceIn(16f, 170f) * d
                    vy[i] += (terminal - vy[i]) * min(1f, dt * 6f)
                    val dy = vy[i] * dt
                    y[i] += dy
                    x[i] += drift[i] * dy
                    trail[i] -= dy
                    if (rnd.nextFloat() < dt * 1.2f) {
                        hold[i] = 0.06f + rnd.nextFloat() * 0.45f
                        vy[i] *= 0.2f
                        drift[i] = (rnd.nextFloat() - 0.5f) * 0.35f
                    }
                    // One streak per short stretch of the way, however far the drop came this step.
                    while (trail[i] <= 0f && sliding[i]) leaveTrail(i, -trail[i])
                    if (r[i] < STOP * d) { sliding[i] = false; life[i] = 6f + rnd.nextFloat() * 10f; tall[i] = 1.1f }
                }
                if (y[i] - r[i] > height) { remove(i); continue }
                if (sliding[i]) swallow(i)
            } else {
                life[i] -= dt
                if (life[i] <= 0f) { remove(i); continue }
                // Too heavy to hold: it lets go after a moment.
                if (!streak[i] && r[i] > SLIDE * d && rnd.nextFloat() < dt * 2f) startSliding(i)
            }
            i++
        }
    }

    /**
     * Behind a running drop: a wet streak over a stretch of the way it ran, [back] pixels further up
     * than its top, and now and then a bead.
     */
    private fun leaveTrail(i: Int, back: Float) {
        val gap = r[i] * (0.6f + rnd.nextFloat() * 0.4f)
        trail[i] += gap
        val wide = r[i] * 0.28f
        val half = gap * 0.65f
        // Above the drop's own top, so the streak never paints over the drop.
        val top = y[i] - r[i] * stretch(i) - back
        if (add(x[i], top - half, wide, streakSlot = true)) {
            val k = count - 1
            streak[k] = true
            tall[k] = (half / wide).coerceAtLeast(1f)
            life[k] = 2.5f + rnd.nextFloat() * 1.5f
        }
        if (++beads[i] % (2 + rnd.nextInt(3)) == 0) {
            // A bead left behind takes a little of the water.
            val br = r[i] * (0.18f + rnd.nextFloat() * 0.17f)
            if (add(x[i] + (rnd.nextFloat() - 0.5f) * r[i] * 0.5f, top - r[i] * 0.2f, br)) {
                r[i] = sqrt(max(r[i] * r[i] - br * br, 0f))
                if (r[i] < STOP * density) { sliding[i] = false; life[i] = 6f + rnd.nextFloat() * 10f; tall[i] = 1.1f }
            }
        }
    }

    /** A new bead lands; on a drop it joins it. */
    private fun land() {
        val f = rnd.nextFloat()
        // Mostly small beads, some medium drops and now and then a big one that soon runs.
        val dp = if (rnd.nextFloat() < 0.1f) 4.2f + rnd.nextFloat() * 3.4f else 1f + f * f * 3.6f
        val rr = dp * density
        val px = rnd.nextFloat() * width
        val py = rnd.nextFloat() * height
        for (j in 0 until count) {
            if (streak[j] || r[j] <= 0f) continue
            val dx = x[j] - px; val dy = y[j] - py
            val reach = r[j] + rr
            if (dx * dx + dy * dy < reach * reach * 0.6f) {
                r[j] = min(sqrt(r[j] * r[j] + rr * rr), MAX_R * density)
                if (!sliding[j]) life[j] = max(life[j], 8f + rnd.nextFloat() * 14f)
                return
            }
        }
        add(px, py, rr)
    }

    private fun startSliding(i: Int) {
        sliding[i] = true
        vy[i] = 0f
        hold[i] = rnd.nextFloat() * 0.2f
        drift[i] = (rnd.nextFloat() - 0.5f) * 0.3f
        trail[i] = r[i]
    }

    /**
     * A running drop takes in every drop it touches on its way down, but not the beads and streaks it
     * has just left above it. A swallowed drop is left with no water and no time, so it is cleared on
     * its next step.
     */
    private fun swallow(i: Int) {
        for (j in 0 until count) {
            if (j == i || r[j] <= 0f || streak[j] || y[j] < y[i] - r[i] * 0.3f) continue
            val dx = x[j] - x[i]; val dy = y[j] - y[i]
            val reach = (r[j] + r[i]) * 0.85f
            if (dx * dx + dy * dy < reach * reach) {
                r[i] = min(sqrt(r[i] * r[i] + r[j] * r[j]), MAX_R * density)
                r[j] = 0f; life[j] = 0f; sliding[j] = false
            }
        }
    }

    /**
     * Adds a drop, or with [streakSlot] a streak. Streaks may take only part of the room; when the
     * field is full a new drop takes the place of the oldest streak.
     */
    private fun add(px: Float, py: Float, rr: Float, streakSlot: Boolean = false): Boolean {
        if (px < 0f || px > width || py < 0f || py > height) return false
        if (streakSlot && streaks() >= MAX_STREAKS) return false
        if (count >= MAX) {
            var oldest = -1
            for (j in 0 until count) if (streak[j] && (oldest < 0 || life[j] < life[oldest])) oldest = j
            if (oldest < 0) return false
            remove(oldest)
        }
        val k = count++
        x[k] = px; y[k] = py; r[k] = rr; vy[k] = 0f; drift[k] = 0f; hold[k] = 0f; trail[k] = 0f
        sliding[k] = false; streak[k] = false; beads[k] = 0
        tall[k] = 0.95f + rnd.nextFloat() * 0.2f
        outline[k] = rnd.nextInt(SHAPES)
        life[k] = 14f + rnd.nextFloat() * 22f
        return true
    }

    private fun streaks(): Int {
        var n = 0
        for (j in 0 until count) if (streak[j]) n++
        return n
    }

    private fun remove(i: Int) {
        val last = --count
        if (i == last) return
        x[i] = x[last]; y[i] = y[last]; r[i] = r[last]; vy[i] = vy[last]; drift[i] = drift[last]
        sliding[i] = sliding[last]; streak[i] = streak[last]; hold[i] = hold[last]; life[i] = life[last]
        trail[i] = trail[last]; beads[i] = beads[last]; tall[i] = tall[last]; outline[i] = outline[last]
    }

    companion object {
        /** How many drop outlines there are to choose from. */
        const val SHAPES = 4
        private const val MAX = 260
        private const val MAX_STREAKS = 110
        /** Radius in dp above which a drop is heavy enough to run. */
        private const val SLIDE = 3.2f
        /** A running drop that has shrunk below this radius in dp stops. */
        private const val STOP = 2f
        private const val MAX_R = 9f
    }
}

/** The water on one card and what the two layers that draw it share. */
@Stable
internal class WetGlass(seed: Int, val bends: Boolean) {
    val field = DropField(seed)
    /** Bumped on every step, so the layers that read it draw again. */
    val frame = mutableIntStateOf(0)
    var visible by mutableStateOf(true)
    /** Where the card sits in the window. */
    var origin by mutableStateOf(Offset.Zero)
    /** The shader side, made on first use; a [Lens] on Android 13 and later. */
    var lens: Any? = null
    /** The latest lens effect, an android.graphics.RenderEffect; null until the first map is painted. */
    var effect by mutableStateOf<Any?>(null)
    /** The [frame] the lens map was last painted for. */
    var paintedFrame = -1
    /** Set when the shader could not be made on this phone: the drops are then drawn by hand. */
    var broken by mutableStateOf(false)
}

/**
 * Water drops for a card, or null when rain does not land on the cards. Moves them every frame
 * while one runs, a few times a second otherwise, and not at all when the card is out of view or the
 * animations are off.
 */
@Composable
internal fun rememberWetGlass(seed: Int): WetGlass? {
    val look = LocalLook.current
    if (!look.raindrops) return null
    val sky = LocalSkyCopy.current
    val bends = sky != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val glass = remember(seed, bends) { WetGlass(seed, bends) }
    val context = LocalContext.current
    // "Remove animations" in the system accessibility settings sets the animator scale to 0.
    val motionAllowed = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val wetness = look.wetness
    if (look.animated && motionAllowed && glass.visible) {
        LaunchedEffect(glass, wetness) {
            var last = withFrameNanos { it }
            while (true) {
                // Beads on their own change slowly; a running drop needs every frame.
                if (!glass.field.anySliding) delay(90)
                val now = withFrameNanos { it }
                glass.field.step((now - last) / 1e9f, wetness)
                last = now
                glass.frame.intValue++
            }
        }
    }
    return glass
}

/**
 * The card's background: its veil, or in rain frosted glass, as a wet window fogs up. The sky behind
 * the card is then shown blurred, with the veil and a faint haze over it, and the drops and streaks
 * on top show the same sky sharp, so they look like water clearing the glass. The blur is worked out
 * once for the whole sky in [SkyCopy.frost] and shared by every card.
 */
@Composable
internal fun Modifier.glassBackground(veil: Color): Modifier {
    val sky = LocalSkyCopy.current
    if (!LocalLook.current.frost || sky == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return background(veil)
    }
    val origin = remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { origin.value = it.positionInWindow() }
        .drawBehind {
            if (sky.recorded) {
                val shift = sky.origin - origin.value
                translate(shift.x, shift.y) { drawLayer(sky.frost) }
            }
            drawRect(veil)
            drawRect(Color.White.copy(alpha = 0.05f))
        }
}

/**
 * Lies over the card's veil and under its text: inside each drop it shows the sky behind the card,
 * bent and turned over as a lens does, clearer than the frosted glass around it, with a dark rim at
 * the top, a bright crescent of light at the bottom and a small glint. Android 13 and later; [WetGlassHighlights] draws the drops by hand on
 * older phones.
 */
@Composable
internal fun WetGlassLens(glass: WetGlass, modifier: Modifier) {
    val look = LocalLook.current
    val density = LocalDensity.current.density
    val sky = LocalSkyCopy.current
    Spacer(
        modifier
            .onVisibilityChanged(minFractionVisible = 0.01f) { glass.visible = it }
            .onGloballyPositioned { glass.origin = it.positionInWindow() }
            .then(
                if (glass.bends && sky != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Modifier
                        .graphicsLayer {
                            renderEffect = if (glass.broken) null else (glass.effect as RenderEffect?)?.asComposeRenderEffect()
                        }
                        .drawBehind {
                            val frame = glass.frame.intValue
                            glass.field.resize(size.width, size.height, density, look.wetness)
                            if (glass.broken) return@drawBehind
                            // The map is painted once per step of the drops, so a redraw for another reason
                            // makes no new effect. A phone whose driver turns the shader down still gets
                            // drops, drawn by hand.
                            if (frame != glass.paintedFrame) {
                                glass.paintedFrame = frame
                                val painted = runCatching {
                                    val lens = glass.lens as Lens? ?: Lens().also { glass.lens = it }
                                    lens.paint(glass.field, size.width, size.height, density)
                                    glass.effect = lens.effect()
                                }
                                if (painted.isFailure) { glass.broken = true; return@drawBehind }
                            }
                            // Without the effect in place the copy would show as plain sky over the veil.
                            if (glass.effect == null || glass.field.count == 0 || !sky.recorded) return@drawBehind
                            val shift = sky.origin - glass.origin
                            translate(shift.x, shift.y) { drawLayer(sky.layer) }
                        }
                } else {
                    Modifier.drawBehind {
                        glass.frame.intValue
                        glass.field.resize(size.width, size.height, density, look.wetness)
                    }
                }
            )
    )
}

/**
 * Drawn over the card's text. With the lens this layer is empty; without it the drops are painted:
 * a body filled with the sky turned upside down, a dark rim, a bright crescent at the bottom and a
 * glint.
 */
@Composable
internal fun WetGlassHighlights(glass: WetGlass, modifier: Modifier) {
    if (glass.bends && !glass.broken) return
    val look = LocalLook.current
    val body = remember(look.skyTop, look.skyBottom) {
        // A drop shows the sky behind it upside down: the light horizon at the top, the dark zenith below.
        Brush.verticalGradient(
            0f to lighten(look.skyBottom, 0.35f), 1f to look.skyTop, startY = -1f, endY = 1f,
        )
    }
    Spacer(modifier.drawBehind {
        glass.frame.intValue
        paintDrops(glass.field, body)
    })
}

private fun lighten(c: Color, amount: Float) = Color(
    c.red + (1f - c.red) * amount, c.green + (1f - c.green) * amount, c.blue + (1f - c.blue) * amount, 1f,
)

private fun DrawScope.paintDrops(f: DropField, body: Brush) {
    // Streaks first, so a drop always lies on top of the wet line behind it.
    for (pass in 0..1) for (i in 0 until f.count) {
        if (f.isStreak(i) != (pass == 0)) continue
        val a = f.alpha(i)
        if (a <= 0.01f) continue
        val rx = f.r[i]
        val ry = rx * f.stretch(i)
        val cx = f.x[i]; val cy = f.y[i]
        if (f.isStreak(i)) {
            // A wet streak is a faint, slightly lighter line.
            withTransform({ translate(cx, cy); scale(rx, ry, Offset.Zero) }) {
                drawCircle(Color.White, 1f, Offset.Zero, alpha = 0.1f * a)
            }
            continue
        }
        // Filled shapes only: an outlined rim reads as a stray letter next to text.
        // Water on glass: a dark edge, strongest at the top, the sky upside down inside, light
        // gathered in a bright crescent at the bottom and a small glint near the top.
        withTransform({ translate(cx, cy - ry * 0.06f); scale(rx * 1.1f, ry * 1.1f, Offset.Zero) }) {
            drawCircle(Color.Black, 1f, Offset.Zero, alpha = 0.3f * a)
        }
        withTransform({ translate(cx, cy); scale(rx, ry, Offset.Zero) }) {
            drawCircle(body, 1f, Offset.Zero, alpha = 0.75f * a)
        }
        withTransform({ translate(cx, cy + ry * 0.5f); scale(rx * 0.72f, ry * 0.36f, Offset.Zero) }) {
            drawCircle(Color.White, 1f, Offset.Zero, alpha = 0.32f * a)
        }
        if (rx > 1.4f * density) {
            drawCircle(Color.White, rx * 0.2f, Offset(cx - rx * 0.35f, cy - ry * 0.45f), alpha = 0.7f * a)
        }
    }
}

/**
 * The shader side of the lens. Each frame the drops are painted into a small map: a sprite whose red
 * and green say which way the surface of the water faces and whose blue says how thick it is. The
 * shader reads the map and, inside a drop, takes the sky from the other side of it.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class Lens {
    private val shader = RuntimeShader(AGSL)
    private val maps = arrayOfNulls<Bitmap>(2)
    private var current = 0
    private var mapScale = 0.5f
    private val canvas = android.graphics.Canvas()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()
    private var effect: RenderEffect? = null

    fun effect(): RenderEffect? = effect

    fun paint(f: DropField, w: Float, h: Float, density: Float) {
        if (w < 1f || h < 1f) return
        // About two map pixels to the dp: smooth enough for the finest bead, light enough to send each frame.
        mapScale = min(0.5f, 2f / density)
        val mw = max(1, (w * mapScale).toInt())
        val mh = max(1, (h * mapScale).toInt())
        // Two maps in turn, so the one being drawn is never the one on screen.
        current = 1 - current
        var map = maps[current]
        if (map == null || map.width != mw || map.height != mh) {
            map?.recycle()
            map = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
            maps[current] = map
        }
        map.eraseColor(0)
        canvas.setBitmap(map)
        // Streaks first, so a drop always lies on top of the wet line behind it.
        for (pass in 0..1) for (i in 0 until f.count) {
            if (f.isStreak(i) != (pass == 0)) continue
            val a = f.alpha(i)
            if (a <= 0.01f) continue
            val rx = f.r[i] * mapScale
            val ry = rx * f.stretch(i)
            val cx = f.x[i] * mapScale; val cy = f.y[i] * mapScale
            dst.set(cx - rx, cy - ry, cx + rx, cy + ry)
            paint.alpha = (a * 255).toInt()
            canvas.drawBitmap(if (pass == 0) streakSprite else sprites[f.shape(i)], null, dst, paint)
        }
        canvas.setBitmap(null)
        shader.setInputShader("drops", BitmapShader(map, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setFloatUniform("mapScale", mapScale, mapScale)
        shader.setFloatUniform("bend", 10f * density)
        effect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        const val SPRITE = 96

        /**
         * The drop outlines: each a lump of water seen from above, flatter on top and fuller at the
         * bottom, its edge a little uneven. Red and green say which way the surface faces, blue how
         * thick the water is. The first outline is a plain one.
         */
        val sprites: Array<Bitmap> by lazy { Array(DropField.SHAPES) { sprite(it) } }

        /**
         * A streak: a thin film of water, nearly flat, so it only clears the frosted glass and bends
         * the sky a little, with no rim, crescent or glint of its own.
         */
        val streakSprite: Bitmap by lazy {
            val px = IntArray(SPRITE * SPRITE)
            val c = SPRITE / 2f
            val rad = c - 3f
            for (j in 0 until SPRITE) for (i in 0 until SPRITE) {
                val dx = (i + 0.5f - c) / rad
                val dy = (j + 0.5f - c) / rad
                val d = sqrt(dx * dx + dy * dy)
                if (d >= 1f) continue
                val cover = ((1f - d) * rad / 4f).coerceIn(0f, 1f)
                val rr = ((dx * 0.12f * 0.5f + 0.5f) * 255).toInt().coerceIn(0, 255)
                val gg = ((dy * 0.12f * 0.5f + 0.5f) * 255).toInt().coerceIn(0, 255)
                px[j * SPRITE + i] = ((cover * 255).toInt() shl 24) or (rr shl 16) or (gg shl 8) or 255
            }
            Bitmap.createBitmap(px, SPRITE, SPRITE, Bitmap.Config.ARGB_8888)
        }

        private fun sprite(shape: Int): Bitmap {
            val px = IntArray(SPRITE * SPRITE)
            val c = SPRITE / 2f
            val rad = c - 3f
            val wobble = if (shape == 0) 0f else 0.07f
            val p1 = shape * 1.7f
            val p2 = shape * 2.9f
            for (j in 0 until SPRITE) for (i in 0 until SPRITE) {
                val dx = (i + 0.5f - c) / rad
                val raw = (j + 0.5f - c) / rad
                val dy = if (raw < 0f) raw * 1.12f else raw * 0.95f
                val angle = kotlin.math.atan2(dy, dx)
                // How far the edge reaches in this direction.
                val reach = 1f - wobble * (0.6f + 0.6f * sin(2f * angle + p1) + 0.4f * sin(3f * angle + p2))
                val d = sqrt(dx * dx + dy * dy) / reach
                if (d >= 1f) continue
                val cover = ((1f - d) * rad * reach / 1.5f).coerceIn(0f, 1f)
                // Seen from above the water rises like a dome: thin and steep at the edge, thickest in the middle.
                val z = sqrt(1f - d * d)
                val nx = dx / reach / max(sqrt(dx * dx + dy * dy) / reach, 1e-3f) * d
                val ny = dy / reach / max(sqrt(dx * dx + dy * dy) / reach, 1e-3f) * d
                val rr = ((nx * 0.5f + 0.5f) * 255).toInt().coerceIn(0, 255)
                val gg = ((ny * 0.5f + 0.5f) * 255).toInt().coerceIn(0, 255)
                val bb = (z * 255).toInt().coerceIn(0, 255)
                val aa = (cover * 255).toInt().coerceIn(0, 255)
                px[j * SPRITE + i] = (aa shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
            return Bitmap.createBitmap(px, SPRITE, SPRITE, Bitmap.Config.ARGB_8888)
        }

        val AGSL = """
            uniform shader content;
            uniform shader drops;
            uniform float2 mapScale;
            uniform float bend;

            half4 main(float2 p) {
                float4 d = drops.eval(p * mapScale);
                if (d.a < 0.02) return half4(0.0);
                float3 m = d.rgb / d.a;
                float2 n = m.rg * 2.0 - 1.0;
                float z = m.b;
                // Light through a drop is turned over and squeezed: take the sky from the other side,
                // further out towards the edge.
                float4 seen = content.eval(p - n * bend * (1.6 - 0.6 * z));
                if (seen.a < 0.99) seen = content.eval(p);
                float3 normal = normalize(float3(n, max(z, 0.08)));
                float glint = pow(max(dot(normal, normalize(float3(-0.35, -0.7, 0.62))), 0.0), 40.0);
                float edge = 1.0 - smoothstep(0.0, 0.55, z);
                float top = 1.0 - smoothstep(-0.5, 0.25, n.y);
                float bottom = smoothstep(0.05, 0.75, n.y);
                if (seen.a < 0.01) {
                    // No sky to look through yet: the glint alone.
                    float g = glint * d.a;
                    return half4(g, g, g, g);
                }
                // Water on glass: a dark rim, strongest at the top, and the light it gathers as a bright
                // crescent along the bottom.
                float3 c = seen.rgb * (1.0 - 0.6 * edge * (0.45 + 0.55 * top))
                    + float3(0.85, 0.9, 1.0) * (0.38 * edge * bottom + 0.9 * glint);
                return half4(half3(c * d.a), half(d.a));
            }
        """.trimIndent()
    }
}
