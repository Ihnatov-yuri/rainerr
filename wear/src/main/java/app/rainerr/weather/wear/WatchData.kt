package app.rainerr.weather.wear

import android.content.Context
import android.net.Uri
import android.util.Log
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.OpenMeteo
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.domain.Live
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The watch's copy of the phone's first location and forecast, kept in one small file so complications
 * and the tile can draw it at once. It is filled by the phone through the Data Layer and, when that copy
 * gets old, by the watch asking Open-Meteo itself.
 */
object WatchData {
    private const val TAG = "WatchData"
    private const val FILE = "watch.json"

    /** Older than this, the watch fetches the forecast itself. The phone refreshes every 30 min to 3 h. */
    const val STALE_MS = 2 * 60 * 60 * 1000L

    private val lock = Mutex()
    private var loaded = false
    private val state = MutableStateFlow<WatchPayload?>(null)
    val payload: StateFlow<WatchPayload?> = state.asStateFlow()

    suspend fun current(context: Context): WatchPayload? {
        lock.withLock { load(context) }
        return state.value
    }

    private suspend fun load(context: Context) {
        if (loaded) return
        state.value = withContext(Dispatchers.IO) {
            File(context.filesDir, FILE).takeIf { it.exists() }?.readBytes()?.let(WatchPayload::decode)
        }
        loaded = true
    }

    /**
     * Keeps [incoming] unless what is stored is a newer forecast for the same place. Then only its settings
     * are taken: a units change on the phone arrives with the phone's older forecast.
     */
    suspend fun save(context: Context, incoming: WatchPayload) {
        val changed = lock.withLock {
            load(context)
            val old = state.value
            val next = if (old != null && old.location.id == incoming.location.id &&
                // "My location" keeps its id wherever the phone is: the place itself has to match too.
                old.location.lat == incoming.location.lat && old.location.lon == incoming.location.lon &&
                old.forecast.fetchedAt > incoming.forecast.fetchedAt
            ) {
                old.copy(settings = incoming.settings, location = incoming.location)
            } else {
                incoming
            }
            if (next == old) return@withLock false
            withContext(Dispatchers.IO) {
                val f = File(context.filesDir, FILE)
                val tmp = File(f.path + ".tmp")
                tmp.writeBytes(next.encode())
                tmp.renameTo(f)
            }
            state.value = next
            true
        }
        if (changed) Surfaces.update(context)
    }

    /** The phone has no place left. */
    suspend fun clear(context: Context) {
        lock.withLock {
            withContext(Dispatchers.IO) { File(context.filesDir, FILE).delete() }
            state.value = null
            loaded = true
        }
        Surfaces.update(context)
    }

    /**
     * Reads the phone's data item directly. The listener gets every change while the app is installed;
     * this covers the first start, when the phone sent its forecast before the watch app existed.
     */
    suspend fun pullFromPhone(context: Context) = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchPayload.PATH).build()
            val items = Tasks.await(Wearable.getDataClient(context).getDataItems(uri), 10, TimeUnit.SECONDS)
            val bytes = try {
                items.firstOrNull()?.let { DataMapItem.fromDataItem(it).dataMap.getByteArray(WatchPayload.KEY) }
            } finally {
                items.release()
            }
            bytes?.let(WatchPayload::decode)?.let { save(context, it) }
        } catch (e: Exception) {
            Log.d(TAG, "No forecast from the phone: ${e.message}")
        }
    }

    /** Fetches the forecast on the watch when the phone's copy is older than [STALE_MS]. */
    suspend fun refreshIfStale(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val p = current(context) ?: return
        if (nowMs - p.forecast.fetchedAt < STALE_MS) return
        try {
            val loc = p.location
            val primary = OpenMeteo.forecast(loc.lat, loc.lon, p.settings.model)
            val fresh = Forecast(
                locationId = loc.id,
                timezone = primary.timezone,
                fetchedAt = nowMs,
                model = primary.modelLabel.ifEmpty { p.settings.model.label },
                current = primary.current,
                hourly = primary.hourly,
                // The phone's normals for these days stay; the watch does not download them.
                daily = primary.daily.map { d ->
                    p.forecast.daily.firstOrNull { it.date == d.date }
                        ?.let { old ->
                            d.copy(
                                normalMax = old.normalMax, normalMin = old.normalMin,
                                normalWetChance = old.normalWetChance, normalWetAmount = old.normalWetAmount,
                            )
                        } ?: d
                },
                nowcast = primary.nowcast,
                elevation = primary.elevation,
                airQuality = p.forecast.airQuality,
            )
            // The phone may have sent another place, other settings or a newer forecast meanwhile: its word
            // is the last one, and what was fetched for the old state is dropped.
            if (current(context) != p) return
            save(context, WatchPayload.of(loc, p.settings, fresh, nowMs / 1000))
        } catch (e: Exception) {
            Log.d(TAG, "Watch fetch failed: ${e.message}")
        }
    }

    /** "Now" for everything on the watch, in one place so tests can move it. */
    fun nowSec(): Long = Live.nowSec()
}
