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
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A copy of the animated sky that the cards can look through. [SkyBackground] records itself into
 * [layer] every frame and keeps [origin], its top left corner in the window, so a card can draw the
 * part of the sky that lies behind it and bend it inside its water drops.
 */
@Stable
class SkyCopy(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    var recorded by mutableStateOf(false)
}

@Composable
fun rememberSkyCopy(): SkyCopy {
    val layer = rememberGraphicsLayer()
    return remember(layer) { SkyCopy(layer) }
}

/** The sky behind the cards, when the screen has one to look through. Without it the drops are drawn by hand. */
val LocalSkyCopy = staticCompositionLocalOf<SkyCopy?> { null }

/**
 * Water on one card, as on a window in the rain. Fine beads land all the time. Where they land on a
 * drop they join it; once a drop is heavy enough it runs down in short jerky stretches, wanders a
 * little, swallows the drops in its way and leaves a line of small beads behind. Still drops dry off
 * after a while. Positions are in pixels of the card.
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
    /** Seconds a running drop still holds before it moves on. */
    private val hold = FloatArray(MAX)
    /** Seconds until a still drop has dried off. */
    val life = FloatArray(MAX)
    private val trail = FloatArray(MAX)
    var count = 0
        private set
    var anySliding = false
        private set

    private var spawnDebt = 0f
    private var density = 1f

    /** Alpha of drop [i]: it fades over its last three seconds. */
    fun alpha(i: Int): Float = if (sliding[i]) 1f else (life[i] / 3f).coerceIn(0f, 1f)

    /** How tall drop [i] is against its width: a running drop is drawn out a little. */
    fun stretch(i: Int): Float = if (sliding[i]) 1.22f else 1.06f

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
        // As many landings as the old beads had, about one per 1500 dp² of card every 20 seconds at
        // moderate rain, a little more since running drops sweep many of them away.
        val areaDp = width / d * (height / d)
        spawnDebt += areaDp / 1500f * wetness.coerceIn(0.2f, 2f) / 14f * dt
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
                    val terminal = ((r[i] / d - 2.2f) * 26f).coerceIn(14f, 150f) * d
                    vy[i] += (terminal - vy[i]) * min(1f, dt * 6f)
                    val dy = vy[i] * dt
                    y[i] += dy
                    x[i] += drift[i] * dy
                    trail[i] -= dy
                    if (rnd.nextFloat() < dt * 1.4f) {
                        hold[i] = 0.08f + rnd.nextFloat() * 0.5f
                        vy[i] *= 0.2f
                        drift[i] = (rnd.nextFloat() - 0.5f) * 0.35f
                    }
                    // A bead left behind takes a little of the water.
                    if (trail[i] <= 0f) {
                        trail[i] = r[i] * (0.9f + rnd.nextFloat() * 1.2f)
                        val br = r[i] * (0.16f + rnd.nextFloat() * 0.16f)
                        if (add(x[i] + (rnd.nextFloat() - 0.5f) * r[i] * 0.4f, y[i] - r[i] * 0.9f, br, still = true)) {
                            r[i] = sqrt(max(r[i] * r[i] - br * br, 0f))
                        }
                    }
                    if (r[i] < STOP * d) { sliding[i] = false; life[i] = 6f + rnd.nextFloat() * 10f }
                }
                if (y[i] - r[i] > height) { remove(i); continue }
                if (sliding[i]) swallow(i)
            } else {
                life[i] -= dt
                if (life[i] <= 0f) { remove(i); continue }
                // Too heavy to hold: it lets go after a moment.
                if (r[i] > SLIDE * d && rnd.nextFloat() < dt * 2.5f) startSliding(i)
            }
            i++
        }
    }

    /** A new bead lands; on a drop it joins it. */
    private fun land() {
        val f = rnd.nextFloat()
        // Mostly fine beads with a few larger drops.
        val rr = (0.9f + f * f * f * 3.4f) * density
        val px = rnd.nextFloat() * width
        val py = rnd.nextFloat() * height
        for (j in 0 until count) {
            val dx = x[j] - px; val dy = y[j] - py
            val reach = r[j] + rr
            if (dx * dx + dy * dy < reach * reach * 0.6f) {
                r[j] = sqrt(r[j] * r[j] + rr * rr)
                if (!sliding[j]) life[j] = max(life[j], 8f + rnd.nextFloat() * 14f)
                return
            }
        }
        add(px, py, rr, still = true)
    }

    private fun startSliding(i: Int) {
        sliding[i] = true
        vy[i] = 0f
        hold[i] = rnd.nextFloat() * 0.2f
        drift[i] = (rnd.nextFloat() - 0.5f) * 0.3f
        trail[i] = r[i]
    }

    /**
     * A running drop takes in every drop it touches on its way down, but not the beads it has just
     * left above it. A swallowed drop is left with no water and no time, so it is cleared on its next step.
     */
    private fun swallow(i: Int) {
        for (j in 0 until count) {
            if (j == i || r[j] <= 0f || y[j] < y[i] - r[i] * 0.3f) continue
            val dx = x[j] - x[i]; val dy = y[j] - y[i]
            val reach = (r[j] + r[i]) * 0.85f
            if (dx * dx + dy * dy < reach * reach) {
                r[i] = min(sqrt(r[i] * r[i] + r[j] * r[j]), MAX_R * density)
                r[j] = 0f; life[j] = 0f; sliding[j] = false
            }
        }
    }

    private fun add(px: Float, py: Float, rr: Float, still: Boolean): Boolean {
        if (count >= MAX || px < 0f || px > width || py < 0f || py > height) return false
        val k = count++
        x[k] = px; y[k] = py; r[k] = rr; vy[k] = 0f; drift[k] = 0f; hold[k] = 0f; trail[k] = 0f
        sliding[k] = !still
        life[k] = 14f + rnd.nextFloat() * 22f
        return true
    }

    private fun remove(i: Int) {
        val last = --count
        if (i == last) return
        x[i] = x[last]; y[i] = y[last]; r[i] = r[last]; vy[i] = vy[last]; drift[i] = drift[last]
        sliding[i] = sliding[last]; hold[i] = hold[last]; life[i] = life[last]; trail[i] = trail[last]
    }

    private companion object {
        const val MAX = 160
        /** Radius in dp above which a drop is heavy enough to run. */
        const val SLIDE = 3.6f
        /** A running drop that has shrunk below this radius in dp stops. */
        const val STOP = 2.4f
        const val MAX_R = 7f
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
 * Lies over the card's veil and under its text: inside each drop it shows the sky behind the card,
 * bent and turned over as a lens does, clearer than the frosted glass around it, with a glint at the
 * top and a darker lower edge. Android 13 and later; [WetGlassHighlights] draws the drops by hand on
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
 * a body filled with the sky turned upside down, a dark lower edge and a glint.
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
    for (i in 0 until f.count) {
        val a = f.alpha(i)
        if (a <= 0.01f) continue
        val rx = f.r[i]
        val ry = rx * f.stretch(i)
        val cx = f.x[i]; val cy = f.y[i]
        // Filled shapes only: an outlined rim reads as a stray letter next to text.
        withTransform({ translate(cx, cy + ry * 0.12f); scale(rx * 1.08f, ry * 1.1f, Offset.Zero) }) {
            drawCircle(Color.Black, 1f, Offset.Zero, alpha = 0.2f * a)
        }
        withTransform({ translate(cx, cy); scale(rx, ry, Offset.Zero) }) {
            drawCircle(body, 1f, Offset.Zero, alpha = 0.62f * a)
        }
        // Light gathers in the lower half, the window behind shows as a small bright spot on top.
        withTransform({ translate(cx, cy + ry * 0.35f); scale(rx * 0.7f, ry * 0.45f, Offset.Zero) }) {
            drawCircle(Color.White, 1f, Offset.Zero, alpha = 0.16f * a)
        }
        if (rx > 1.6f * density) {
            drawCircle(Color.White, rx * 0.24f, Offset(cx - rx * 0.32f, cy - ry * 0.42f), alpha = 0.55f * a)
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
        for (i in 0 until f.count) {
            val a = f.alpha(i)
            if (a <= 0.01f) continue
            val rx = f.r[i] * mapScale
            val ry = rx * f.stretch(i)
            val cx = f.x[i] * mapScale; val cy = f.y[i] * mapScale
            dst.set(cx - rx, cy - ry, cx + rx, cy + ry)
            paint.alpha = (a * 255).toInt()
            canvas.drawBitmap(sprite, null, dst, paint)
        }
        canvas.setBitmap(null)
        shader.setInputShader("drops", BitmapShader(map, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setFloatUniform("mapScale", mapScale, mapScale)
        shader.setFloatUniform("bend", 9f * density)
        effect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        const val SPRITE = 96

        /** One drop: a half sphere seen from above, its facing in red and green and its depth in blue. */
        val sprite: Bitmap by lazy {
            val px = IntArray(SPRITE * SPRITE)
            val c = SPRITE / 2f
            val rad = c - 2f
            for (j in 0 until SPRITE) for (i in 0 until SPRITE) {
                val nx = (i + 0.5f - c) / rad
                // A drop on a window is flatter on top and fuller at the bottom.
                val raw = (j + 0.5f - c) / rad
                val ny = if (raw < 0f) raw * 1.08f else raw * 0.96f
                val d = sqrt(nx * nx + ny * ny)
                if (d >= 1f) continue
                val cover = ((1f - d) * rad / 1.5f).coerceIn(0f, 1f)
                val z = sqrt(1f - d * d)
                val rr = ((nx * 0.5f + 0.5f) * 255).toInt().coerceIn(0, 255)
                val gg = ((ny * 0.5f + 0.5f) * 255).toInt().coerceIn(0, 255)
                val bb = (z * 255).toInt().coerceIn(0, 255)
                val aa = (cover * 255).toInt().coerceIn(0, 255)
                px[j * SPRITE + i] = (aa shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
            Bitmap.createBitmap(px, SPRITE, SPRITE, Bitmap.Config.ARGB_8888)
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
                // Light through a drop is turned over: take the sky from the other side, more at the edge.
                float4 seen = content.eval(p - n * bend * (1.2 - 0.4 * z));
                if (seen.a < 0.99) seen = content.eval(p);
                float3 normal = normalize(float3(n, max(z, 0.08)));
                float glint = pow(max(dot(normal, normalize(float3(-0.4, -0.65, 0.65))), 0.0), 28.0);
                float lower = (1.0 - smoothstep(0.0, 0.45, z)) * smoothstep(-0.2, 0.6, n.y);
                float upper = (1.0 - smoothstep(0.0, 0.5, z)) * (1.0 - smoothstep(-0.7, 0.1, n.y));
                if (seen.a < 0.01) {
                    // No sky to look through yet: the glint alone.
                    float g = glint * d.a;
                    return half4(g, g, g, g);
                }
                float3 c = seen.rgb * (1.08 - 0.45 * lower + 0.12 * upper) + glint * 0.9;
                return half4(half3(c * d.a), half(d.a));
            }
        """.trimIndent()
    }
}
