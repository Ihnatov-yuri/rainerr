package app.rainerr.weather.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.rainerr.weather.R
import app.rainerr.weather.app
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.RainLead
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.RainAlertRules
import app.rainerr.weather.ui.MainActivity
import java.time.LocalTime

/**
 * Rain alerts as a live countdown: "Rain starting at 14:20" counting down to the minute, and while it
 * rains, "Rain stopping around 14:50". The system ticks the countdown itself, so nothing runs every
 * minute; while a countdown is up the forecast is checked again every 15 minutes to keep it right.
 * On Android 16 the countdown also sits as a chip in the status bar.
 *
 * Only the start of rain makes a sound, at most once per rain event (3 h cool-down). How far ahead,
 * how heavy, the countdown to the end and quiet hours follow the settings, see [RainAlertRules].
 */
object RainAlerts {
    private const val CHANNEL = "rain_alerts"
    private const val CHANNEL_LIVE = "rain_countdown"
    private const val PREFS = "rain_alerts"
    private const val KEY_LAST = "last_alert"
    private const val KEY_HIDDEN_UNTIL = "hidden_until"
    private const val COOL_DOWN_MS = 3 * 60 * 60 * 1000L
    private const val ID = 1001
    private const val FOLLOW_UP_MIN = 15L
    /** The soonest look at rain that is about to come within the lead time. */
    private const val LEAD_FOLLOW_UP_MIN = 5L

    /** Takes down a countdown that is showing: it is ongoing and cannot be swiped away. */
    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(ID)

    /**
     * [check] for callers outside the refresh worker, which then plan the follow-up themselves. Inside the
     * worker the follow-up must wait until the run is done: enqueuing it replaces the running worker.
     */
    suspend fun checkNow(context: Context, location: SavedLocation, forecast: Forecast) {
        check(context, location, forecast)?.let { RefreshScheduler.refreshSoon(context, it) }
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() && (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    /**
     * Shows, updates or takes down the countdown. Returns in how many minutes to look again, or null when
     * the next regular refresh is soon enough.
     */
    suspend fun check(context: Context, location: SavedLocation, forecast: Forecast): Long? {
        if (!canPost(context)) return null
        val now = Live.nowSec()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val settings = context.app.settings.currentSettings()
        val showing = runCatching {
            context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == ID }
        }.getOrDefault(false)
        val mayRing = System.currentTimeMillis() - prefs.getLong(KEY_LAST, 0) >= COOL_DOWN_MS
        // Lead time, lightest rain, the end of the rain and quiet hours, in the phone's own time.
        val decision = RainAlertRules.decide(forecast, now, settings, LocalTime.now(), showing, mayRing)
        if (decision == null || System.currentTimeMillis() < prefs.getLong(KEY_HIDDEN_UNTIL, 0)) {
            NotificationManagerCompat.from(context).cancel(ID)
            if (decision != null) return null
            // Rain the nowcast sees beyond the chosen lead time: look again when it comes within it, so the
            // alert does not wait for a regular refresh that may be hours away.
            val later = RainAlertRules.countdown(forecast, now, settings.copy(rainAlertLead = RainLead.entries.last()))
            if (later?.starting != true) return null
            return ((later.target - now) / 60 - settings.rainAlertLead.minutes).coerceAtLeast(LEAD_FOLLOW_UP_MIN)
        }
        val c = decision.countdown
        val alert = decision.sound
        val fmt = Format(settings, android.text.format.DateFormat.is24HourFormat(context))
        val zone = Live.zone(forecast)

        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val hide = PendingIntent.getBroadcast(
            context, 4, Intent(context, HideReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (c.starting) "${c.kind} starting at ${fmt.clock(c.target, zone)}"
        else "${c.kind} stopping around ${fmt.clock(c.target, zone)}"
        val text = if (c.starting) "${location.name} · about ${fmt.precip(c.total)} in the next 3 hours"
        else "${location.name} · about ${fmt.precip(c.total)} more until then"

        // The next three hours as a bar: blue where it rains, grey where it is dry, a mark at the change.
        val minutes = c.slots.size * 15
        val progress = NotificationCompat.ProgressStyle()
            .setStyledByProgress(false)
            .setProgressSegments(c.slots.map { mm ->
                NotificationCompat.ProgressStyle.Segment(15).setColor(
                    when {
                        mm < 0.1 -> 0xFF5A6B80.toInt()
                        mm < 0.5 -> 0xFF8AB4FF.toInt()
                        mm < 2.0 -> 0xFF4A8BF5.toInt()
                        else -> 0xFF2456C9.toInt()
                    }
                )
            })
            .addProgressPoint(
                // The bar starts with the slot that holds "now", up to 15 minutes ago.
                NotificationCompat.ProgressStyle.Point(((c.target - (if (c.from > 0) c.from else now)) / 60).toInt().coerceIn(0, minutes)).setColor(0xFFFFFFFF.toInt())
            )
            .setProgress(0)

        val notification = NotificationCompat.Builder(context, if (c.starting) CHANNEL else CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_stat_rain)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, "Hide", hide)
            .setStyle(progress)
            // The system counts down to the start or the end of the rain without any work from the app.
            .setWhen(c.target * 1000)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShortCriticalText(c.kind)
            .setOngoing(true)
            .setRequestPromotedOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(!alert)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // Gone by itself shortly after the moment it counts down to.
            .setTimeoutAfter(((c.target - now) * 1000 + 10 * 60_000).coerceAtLeast(60_000))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
            if (alert) prefs.edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
            return FOLLOW_UP_MIN
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post.
            return null
        }
    }

    /** "Hide" on the countdown: gone for this rain event. */
    class HideReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_HIDDEN_UNTIL, System.currentTimeMillis() + COOL_DOWN_MS).apply()
            NotificationManagerCompat.from(context).cancel(ID)
        }
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Rain alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Counts down to rain or snow starting at your first location"
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_LIVE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_LIVE, "Rain stopping", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "While it rains, counts down to the moment it stops, without sound"
                }
            )
        }
    }
}
