package app.rainerr.weather.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.rainerr.weather.R
import app.rainerr.weather.app
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Today's forecast for the first location, once a day at the time the user picks.
 *
 * Planned with WorkManager as one run at a time: each run waits until the next occurrence of the
 * time and plans the one after it. That needs no exact-alarm permission and survives reboots and app
 * updates. While the phone dozes the run can come a little late, so a late run still posts on the
 * same day, and a run that comes twice posts only once.
 */
object DailySummary {
    private const val WORK = "rainerr-daily-summary"
    private const val CHANNEL = "daily_summary"
    private const val PREFS = "daily_summary"
    private const val KEY_LAST = "last_posted"
    private const val KEY_PLANNED = "planned_for"
    private const val ID = 1003
    private const val REFRESH_TIMEOUT_MS = 60_000L

    /** Plans the next summary. [policy] KEEP leaves a run that is already planned as it is. */
    fun schedule(context: Context, minutes: Int, policy: ExistingWorkPolicy) {
        val delay = DailySchedule.delay(ZonedDateTime.now(), DailySchedule.time(minutes))
        val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, policy, request)
        // KEEP may have left an older plan in place: its own time stays on record.
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (policy != ExistingWorkPolicy.KEEP || !prefs.contains(KEY_PLANNED)) {
            prefs.edit().putLong(KEY_PLANNED, System.currentTimeMillis() + delay.toMillis()).apply()
        }
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PLANNED).apply()
    }

    /** Plans again from the settings, after a reboot, an app update or a change of the clock or time zone. */
    suspend fun replan(context: Context) {
        val s = context.app.settings.currentSettings()
        if (!s.dailySummary) return cancel(context)
        val planned = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_PLANNED, 0)
        if (planned in 1..System.currentTimeMillis()) {
            // The planned run is overdue and has not finished, as after a night with the phone off. Planning
            // from now would replace it with tomorrow's and skip today, so it runs at once instead; it
            // posts once a day and plans the next one itself.
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<DailySummaryWorker>().build(),
            )
        } else {
            schedule(context, s.dailySummaryAt, ExistingWorkPolicy.REPLACE)
        }
    }

    /**
     * Keeps the plan in line with the settings while the app runs: switching the summary on or off or
     * picking another time plans it again. At start a run that is already planned is kept.
     */
    fun follow(context: Context, settings: Flow<AppSettings>, scope: CoroutineScope) {
        scope.launch {
            var first = true
            settings.map { if (it.dailySummary) it.dailySummaryAt else null }.distinctUntilChanged().collect { at ->
                if (at == null) cancel(context)
                else schedule(context, at, if (first) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE)
                first = false
            }
        }
    }

    /** Refreshes the first location, or takes the last forecast when offline, and posts today's summary once. */
    internal suspend fun post(context: Context, settings: AppSettings, key: String) {
        if (!RainAlerts.canPost(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_LAST, null) == key) return
        val app = context.app
        if (settings.backgroundLocation && app.deviceLocation.hasBackgroundPermission() &&
            app.settings.currentLocations().any { it.isDevice }
        ) {
            runCatching { app.repository.updateDeviceLocation() }
        }
        val location = app.settings.currentLocations().firstOrNull() ?: return
        val forecast = withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
            runCatching { app.repository.refresh(location, settings, full = false) }.getOrNull()
        } ?: app.repository.cached(location.id) ?: return
        val fmt = Format(settings, android.text.format.DateFormat.is24HourFormat(context))
        val summary = DailySummaryText.build(location.name, forecast, fmt, settings.ridingTag, Live.nowSec(), settings.riding) ?: return

        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 5, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rain)
            .setContentTitle(summary.title)
            .setContentText(summary.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary.body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
            prefs.edit().putString(KEY_LAST, key).apply()
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Daily summary", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Today's forecast for your first location, once a day at the time you choose"
                }
            )
        }
    }
}

/** One daily summary: posts it when its time has come, then plans the next one. */
class DailySummaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = applicationContext.app.settings.currentSettings()
        if (!settings.dailySummary) return Result.success()
        val time = DailySchedule.time(settings.dailySummaryAt)
        val now = ZonedDateTime.now()
        // Too early happens when the clock was set back after planning: the next plan is then later today.
        if (DailySchedule.due(now, time)) {
            try {
                DailySummary.post(applicationContext, settings, "${now.toLocalDate()} $time")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A summary that fails to build must not stop the next one from being planned.
            }
        }
        // Appended to this run, which is still going: REPLACE would cancel it.
        DailySummary.schedule(applicationContext, settings.dailySummaryAt, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

/** Plans the summary again after a reboot or app update, and when the clock or the time zone changes. */
class DailySummaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                DailySummary.replan(context)
            } finally {
                pending.finish()
            }
        }
    }
}
