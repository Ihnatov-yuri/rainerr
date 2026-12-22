package app.rainerr.weather.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.abs
import kotlin.math.floor

/**
 * Clouds worked out once from layered noise: soft, uneven shapes with lit tops and shaded undersides, in
 * greys that each sky tints. The left and right edges match, so a layer drifts past without a seam, and
 * a frame costs one textured rectangle per layer.
 */
internal class CloudTexture private constructor(seed: Int, private val shape: Shape) {
    /**
     * [DECK] closes the sky at the top and frays towards the bottom, [PUFFS] are fair-weather clouds with
     * round tops on a level base, and [VEIL] is a soft, even mist without any edges.
     */
    enum class Shape { DECK, PUFFS, VEIL }

    private val brush = ShaderBrush(ImageShader(render(seed).asImageBitmap(), TileMode.Repeated, TileMode.Clamp))

    /** Draws the layer from [y] down, [height] tall and [width] long before it repeats, moved left by [shift]. */
    fun DrawScope.layer(shift: Float, y: Float, width: Float, height: Float, alpha: Float, tint: ColorFilter?) {
        val sx = width / W
        val sy = height / H
        val from = ((shift % width) + width) % width
        withTransform({ translate(-from, y); scale(sx, sy, Offset.Zero) }) {
            drawRect(brush, Offset(from / sx, 0f), Size(size.width / sx, H.toFloat()), alpha = alpha.coerceIn(0f, 1f), colorFilter = tint)
        }
    }

    private fun render(seed: Int): Bitmap {
        val density = FloatArray(W * H)
        for (y in 0 until H) for (x in 0 until W) density[y * W + x] = density(x, y, seed)
        val pixels = IntArray(W * H)
        for (y in 0 until H) for (x in 0 until W) {
            val d = density[y * W + x]
            // Light comes from above: where the cloud above a point is thinner, the point is lit.
            val above = density[maxOf(0, y - 7) * W + x]
            val lit = smooth(-0.06f, 0.22f, d - above)
            val thick = smooth(0.1f, 0.75f, d)
            // The base of a loose cloud lies in its own shadow, thin edges included.
            val under = if (shape == Shape.PUFFS) 1f - 0.42f * smooth(0.4f, 0.8f, y.toFloat() / H) else 1f
            val grey = if (shape == Shape.VEIL) 1f else ((0.86f - 0.4f * thick + 0.42f * lit) * under).coerceIn(0f, 1f)
            val alpha = when (shape) {
                Shape.DECK -> smooth(0f, 0.42f, d)
                Shape.PUFFS -> smooth(0f, 0.34f, d)
                Shape.VEIL -> d.coerceIn(0f, 1f)
            }
            val g = (grey * 255).toInt()
            pixels[y * W + x] = ((alpha * 255).toInt() shl 24) or (g shl 16) or (g shl 8) or g
        }
        return Bitmap.createBitmap(pixels, W, H, Bitmap.Config.ARGB_8888)
    }

    private fun density(x: Int, y: Int, seed: Int): Float {
        val u = x.toFloat() / W
        val v = y.toFloat() / H
        if (shape == Shape.VEIL) {
            val n = 0.65f * noise(u * 3, v * 1.6f, 3, seed) + 0.35f * noise(u * 7, v * 3.2f, 7, seed + 9)
            return smooth(0.2f, 0.95f, n) * smooth(0f, 0.5f, v) * (1f - smooth(0.5f, 1f, v))
        }
        // Each octave has a whole number of cells across the width, which makes the edges meet.
        var sum = 0f
        var weight = 0.5f
        var cells = 5
        for (octave in 0 until 5) {
            val n = noise(u * cells, v * cells * H / W, cells, seed + octave * 101)
            // Folded noise gives the rounded, cauliflower edge; plain noise the large uneven masses.
            sum += weight * if (octave == 0) n else 1f - abs(2f * n - 1f)
            weight *= 0.5f
            cells *= 2
        }
        if (shape == Shape.DECK) return sum - 0.12f - 0.85f * v * v - 0.1f * v
        // A cloud stands on its base as high as the column of air under it reaches.
        val base = 0.74f + 0.06f * noise(u * 9, 0.5f, 9, seed + 3)
        val column = 0.6f * noise(u * 4, 0.5f, 4, seed + 1) + 0.4f * noise(u * 11, 0.5f, 11, seed + 2)
        val up = (base - v) / base
        val body = 2.3f * (column - 0.4f) - 1.15f * up.coerceAtLeast(0f) + 1.3f * (sum - 0.52f)
        return body - 5f * (v - base).coerceAtLeast(0f) - 1.5f * (1f - smooth(0f, 0.12f, v))
    }

    companion object {
        private const val W = 512
        private const val H = 160

        /** Built on first use, which takes some milliseconds: ask for them off the main thread. */
        val deck: CloudTexture by lazy { CloudTexture(5, Shape.DECK) }
        val puffs: CloudTexture by lazy { CloudTexture(23, Shape.PUFFS) }
        val veil: CloudTexture by lazy { CloudTexture(41, Shape.VEIL) }

        @Volatile
        var ready = false
            private set

        fun prepare() {
            deck
            puffs
            veil
            ready = true
        }

        private fun smooth(from: Float, to: Float, x: Float): Float {
            val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /** Value noise, repeating every [period] cells along x. */
        private fun noise(x: Float, y: Float, period: Int, seed: Int): Float {
            val ix = floor(x).toInt()
            val iy = floor(y).toInt()
            val fx = (x - ix).let { it * it * (3f - 2f * it) }
            val fy = (y - iy).let { it * it * (3f - 2f * it) }
            fun at(cx: Int, cy: Int) = hash01(((cx % period) + period) % period, cy, seed)
            val top = at(ix, iy) + (at(ix + 1, iy) - at(ix, iy)) * fx
            val bottom = at(ix, iy + 1) + (at(ix + 1, iy + 1) - at(ix, iy + 1)) * fx
            return top + (bottom - top) * fy
        }
    }
}

/** Cheap repeatable random number in 0..1, so nothing has to be stored per particle. */
internal fun hash01(a: Int, b: Int, c: Int): Float {
    var h = a * 374761393 + b * 668265263 + c * 1274126177
    h = (h xor (h ushr 13)) * 1103515245
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}
