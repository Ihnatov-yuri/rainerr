package app.rainerr.weather.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.tan

/**
 * Precipitation radar from RainViewer (free for personal use, past 2 hours, max zoom 7)
 * drawn over OpenStreetMap tiles. Base tiles are cached on disk for 30 days, as the OSM tile policy asks.
 */
object Radar {
    const val ZOOM = 7
    private const val MAPS = "https://api.rainviewer.com/public/weather-maps.json"
    private const val OSM = "https://tile.openstreetmap.org"

    data class Frame(val time: Long, val url: String)

    private val memory = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Turns the colourful OSM style into a dark, muted map so precipitation stands out. */
    private val darkMap = ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                -0.1794f, -0.3522f, -0.0684f, 0f, 172f,
                -0.1794f, -0.3522f, -0.0684f, 0f, 176f,
                -0.1794f, -0.3522f, -0.0684f, 0f, 184f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
    )

    /** RainViewer publishes a new frame every 10 minutes, so the list is reused for a few minutes. */
    private const val FRAMES_TTL_MS = 3 * 60_000L
    @Volatile private var lastFrames: Pair<Long, List<Frame>>? = null

    /** The frame list from a recent [frames] call, without touching the network. */
    fun cachedFrames(): List<Frame>? =
        lastFrames?.takeIf { System.currentTimeMillis() - it.first < FRAMES_TTL_MS }?.second

    suspend fun frames(): List<Frame> {
        cachedFrames()?.let { return it }
        return fetchFrames().also { if (it.isNotEmpty()) lastFrames = System.currentTimeMillis() to it }
    }

    private suspend fun fetchFrames(): List<Frame> {
        val root = Http.getJson(MAPS)
        val host = root.str("host") ?: throw IOException("No radar host")
        val radar = root.obj("radar") ?: throw IOException("No radar")
        val past = radar.arr("past").orEmpty() + radar.arr("nowcast").orEmpty()
        return past.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val time = o.long("time") ?: return@mapNotNull null
            val path = o.str("path") ?: return@mapNotNull null
            Frame(time, "$host$path/256")
        }
    }

    /** World pixel position (256 px tiles) of a coordinate at [zoom], Web Mercator. */
    fun worldPx(lat: Double, lon: Double, zoom: Int = ZOOM): Pair<Double, Double> {
        val n = 256.0 * (1 shl zoom)
        val x = (lon + 180.0) / 360.0 * n
        val latRad = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        val y = (1.0 - ln(tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / PI) / 2.0 * n
        return x to y
    }

    private fun wrapX(x: Int, zoom: Int = ZOOM): Int { val n = 1 shl zoom; return ((x % n) + n) % n }
    private fun baseKey(x: Int, y: Int, zoom: Int = ZOOM) = "osm/$zoom/${wrapX(x, zoom)}/$y"
    private fun radarUrl(frame: Frame, x: Int, y: Int) =
        // Colour scheme 2 (universal blue), smoothed, snow shown in its own colours.
        "${frame.url}/$ZOOM/${wrapX(x)}/$y/2/1_1.png"

    /** Tiles that are already decoded, so a map that comes back on screen is drawn at once. */
    fun cachedBaseTile(x: Int, y: Int, zoom: Int = ZOOM): ImageBitmap? = memory.get(baseKey(x, y, zoom))
    fun cachedRadarTile(frame: Frame, x: Int, y: Int): ImageBitmap? = memory.get(radarUrl(frame, x, y))

    /** A dark base map tile; the radar uses [ZOOM], the ride map zooms in further. */
    suspend fun baseTile(context: Context, x: Int, y: Int, zoom: Int = ZOOM): ImageBitmap? {
        val n = 1 shl zoom
        val wx = wrapX(x, zoom)
        if (y !in 0 until n) return null
        val key = baseKey(x, y, zoom)
        memory.get(key)?.let { return it }
        val file = File(context.cacheDir, "tiles/$key.png")
        val cached = withContext(Dispatchers.IO) {
            runCatching {
                file.takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() < 30L * 24 * 3600 * 1000 }?.readBytes()
            }.getOrNull()
        }
        cached?.let { bytes ->
            decode(bytes, dark = true)?.let { memory.put(key, it); return it }
            withContext(Dispatchers.IO) { file.delete() } // Corrupt cache entry: fetch it again.
        }
        val bytes = withContext(Dispatchers.IO) {
            download("$OSM/$zoom/$wx/$y.png")?.also { data ->
                // Write to a temporary file first so a crash never leaves a truncated tile behind.
                // A full or cleared cache only costs the copy on disk, not the tile.
                runCatching {
                    file.parentFile?.mkdirs()
                    val tmp = File(file.path + ".tmp")
                    tmp.writeBytes(data)
                    if (!tmp.renameTo(file)) tmp.delete()
                }
            }
        } ?: return null
        return decode(bytes, dark = true)?.also { memory.put(key, it) }
    }

    suspend fun radarTile(frame: Frame, x: Int, y: Int): ImageBitmap? {
        if (y !in 0 until (1 shl ZOOM)) return null
        val url = radarUrl(frame, x, y)
        memory.get(url)?.let { return it }
        val bytes = withContext(Dispatchers.IO) { download(url) } ?: return null
        // Radar data is smooth: half resolution looks the same on screen and uses a quarter of the memory.
        return decode(bytes, sampleSize = 2)?.also { memory.put(url, it) }
    }

    /** [dark] bakes the map colours in once here, so drawing a frame is a plain copy with no colour filter. */
    private suspend fun decode(bytes: ByteArray, sampleSize: Int = 1, dark: Boolean = false): ImageBitmap? =
        withContext(Dispatchers.Default) {
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@withContext null
            if (!dark) return@withContext src.asImageBitmap()
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = darkMap })
            src.recycle()
            out.asImageBitmap()
        }

    private fun download(url: String): ByteArray? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", Http.USER_AGENT)
            if (conn.responseCode != 200) null else conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
