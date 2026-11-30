package app.rainerr.weather.wear

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.text.format.DateFormat
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.domain.Format
import app.rainerr.weather.wear.complications.HighLowComplication
import app.rainerr.weather.wear.complications.NowComplication
import app.rainerr.weather.wear.complications.RainComplication
import app.rainerr.weather.wear.tile.ForecastTile
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import app.rainerr.weather.data.WatchPayload
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

class WatchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WatchRefresh.schedule(this)
    }
}

/** The watch's own number formats with the phone's units. */
fun Context.format(settings: AppSettings) = Format(settings, DateFormat.is24HourFormat(this))

/** Redraws everything on the watch that shows the forecast. */
object Surfaces {
    fun update(context: Context) {
        for (c in listOf(NowComplication::class.java, RainComplication::class.java, HighLowComplication::class.java)) {
            ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, c)).requestUpdateAll()
        }
        TileService.getUpdater(context).requestUpdate(ForecastTile::class.java)
    }
}

/** Receives the phone's forecast. Runs on a background thread, and the events are only valid inside it. */
class PhoneListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.dataItem.uri.path != WatchPayload.PATH) continue
            when (event.type) {
                DataEvent.TYPE_CHANGED -> {
                    val bytes = DataMapItem.fromDataItem(event.dataItem).dataMap.getByteArray(WatchPayload.KEY)
                    val payload = bytes?.let(WatchPayload::decode) ?: continue
                    runBlocking { WatchData.save(applicationContext, payload) }
                }
                DataEvent.TYPE_DELETED -> runBlocking { WatchData.clear(applicationContext) }
            }
        }
    }
}

/**
 * Hourly on the watch: picks up the phone's latest copy and, when that is over two hours old (phone out of
 * reach or switched off), fetches the forecast itself. Also keeps "now" on the tile current.
 */
class WatchRefresh(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WatchData.pullFromPhone(applicationContext)
        WatchData.refreshIfStale(applicationContext)
        Surfaces.update(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WatchRefresh>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("rainerr-watch-refresh", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
