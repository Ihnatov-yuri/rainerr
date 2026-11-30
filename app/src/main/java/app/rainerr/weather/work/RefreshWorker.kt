package app.rainerr.weather.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.rainerr.weather.app
import app.rainerr.weather.data.RefreshInterval
import app.rainerr.weather.update.UpdateNotifier
import app.rainerr.weather.widget.Widgets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Background refresh: updates every saved location, then re-renders all widgets. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val settings = app.settings.currentSettings()
        if (settings.backgroundLocation && app.deviceLocation.hasBackgroundPermission() &&
            app.settings.currentLocations().any { it.isDevice }
        ) {
            runCatching { app.repository.updateDeviceLocation() }
        }
        val locations = app.settings.currentLocations()
        var failures = 0
        var followUp: Long? = null
        // Only the first location is used in the background, by the widgets and the rain alerts. The
        // others are refreshed when the app is opened, which saves requests and battery every interval.
        locations.take(1).forEach { loc ->
            val f = try {
                app.repository.refresh(loc, settings, full = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (f == null) failures++ else if (settings.rainAlerts) followUp = RainAlerts.check(applicationContext, loc, f)
        }
        Widgets.updateAll(applicationContext)
        WatchSync.publish(applicationContext)
        Widgets.publishPreviews(applicationContext)
        UpdateNotifier.checkDaily(applicationContext)
        // Planned last: when this run is itself the follow-up, the new request replaces it, and replacing
        // a running worker cancels it.
        followUp?.let { RefreshScheduler.refreshSoon(applicationContext, it) }
        return if (failures > 0 && runAttemptCount < 3) Result.retry() else Result.success()
    }
}

object RefreshScheduler {
    private const val PERIODIC = "rainerr-refresh"
    private const val ONE_SHOT = "rainerr-refresh-now"
    private const val FOLLOW_UP = "rainerr-refresh-countdown"

    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(context: Context, interval: RefreshInterval, replace: Boolean) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(interval.minutes, TimeUnit.MINUTES)
            // The periodic refresh waits while the battery is low; a tap on refresh still runs at once.
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** One more refresh in [minutes], to keep a rain countdown right. A newer request replaces the last. */
    fun refreshSoon(context: Context, minutes: Long) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(constraints)
            .setInitialDelay(minutes, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(FOLLOW_UP, ExistingWorkPolicy.REPLACE, request)
    }

    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(constraints).build()
        // KEEP: a refresh that is already running or queued is not cancelled by another tap.
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.KEEP, request)
    }
}
