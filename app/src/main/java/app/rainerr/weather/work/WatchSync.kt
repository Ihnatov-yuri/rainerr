package app.rainerr.weather.work

import android.content.Context
import android.net.Uri
import android.util.Log
import app.rainerr.weather.app
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.domain.Live
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Keeps the watch app's forecast up to date through the Wearable Data Layer. Called wherever the widgets
 * are re-rendered for a new forecast or new settings, since the watch shows the same first location.
 *
 * The phone holds one data item and replaces it. The Data Layer delivers it when the watch is in reach and
 * skips the transfer when nothing in it changed. On a phone without Wear OS support the call fails quietly.
 */
object WatchSync {
    private const val TAG = "WatchSync"

    /** One at a time: each run reads the state when it starts, so the newest state is also the last one sent. */
    private val lock = Mutex()

    /** From the app's screens: sends in the background, so a slow Play services never holds up the UI. */
    fun publishSoon(context: Context) {
        context.app.appScope.launch { publish(context) }
    }

    suspend fun publish(context: Context) = lock.withLock { send(context) }

    private suspend fun send(context: Context) = withContext(Dispatchers.IO) {
        val app = context.app
        val client = Wearable.getDataClient(context)
        val location = app.settings.currentLocations().firstOrNull()
        if (location == null) {
            // No place left: the watch stops showing the last one.
            val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchPayload.PATH).build()
            run(client.deleteDataItems(uri))
            return@withContext
        }
        // A place added a moment ago has no forecast yet; its first refresh publishes it.
        val forecast = app.cache.read(location.id) ?: return@withContext
        val payload = WatchPayload.of(location, app.settings.currentSettings(), forecast, Live.nowSec())
        val request = PutDataMapRequest.create(WatchPayload.PATH).apply {
            dataMap.putByteArray(WatchPayload.KEY, payload.encode())
        }.asPutDataRequest()
            // Sent at once instead of in the next batch, which can be half an hour away.
            .setUrgent()
        run(client.putDataItem(request))
    }

    private fun run(task: Task<*>) {
        try {
            Tasks.await(task, 10, TimeUnit.SECONDS)
        } catch (e: Exception) {
            // No Wear OS support on this phone, or Play services did not answer: the watch keeps its copy.
            Log.d(TAG, "Watch not updated: ${e.message}")
        }
    }
}
