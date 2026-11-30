package app.rainerr.weather.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.rainerr.weather.BuildConfig
import app.rainerr.weather.R
import app.rainerr.weather.ui.MainActivity
import app.rainerr.weather.work.RainAlerts

/** Daily background check; posts one notification per new version. */
object UpdateNotifier {
    private const val CHANNEL = "updates"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val RETRY_MS = 3 * 60 * 60 * 1000L

    suspend fun checkDaily(context: Context) {
        if (BuildConfig.PLAY) return
        val prefs = UpdatePrefs(context)
        if (System.currentTimeMillis() - prefs.lastCheck < DAY_MS) return
        val release = runCatching { Updater.latest() }.getOrNull()
        if (release == null) {
            // Not on every background refresh: a check that fails is tried again in three hours.
            prefs.lastCheck = System.currentTimeMillis() - DAY_MS + RETRY_MS
            return
        }
        prefs.lastCheck = System.currentTimeMillis()
        prefs.knownRelease = release
        if (!Updater.isNewer(release.version, BuildConfig.VERSION_NAME)) return
        if (prefs.lastNotifiedVersion == release.version || !RainAlerts.canPost(context)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_LOW))
            }
        }
        val open = PendingIntent.getActivity(
            context, 4, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // What changed, as plain lines: the bold leads of the changelog lose their markers.
        val changes = Changelog.releaseItems(release.notes).map { it.replace("**", "") }
        val text = if (changes.isEmpty()) "Open Rainerr and tap Update." else changes.joinToString("\n") { "• $it" }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rain)
            .setContentTitle("Rainerr ${release.version} is available")
            // Collapsed, one line: the leads of the changes ("About page, Updates say what changed").
            .setContentText(changes.joinToString(", ") { it.substringBefore(':') }.ifEmpty { "Open Rainerr and tap Update." })
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n\nOpen Rainerr and tap Update."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(1002, notification)
            prefs.lastNotifiedVersion = release.version
        } catch (_: SecurityException) {
        }
    }
}
