package app.rainerr.weather.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.rainerr.weather.BuildConfig
import app.rainerr.weather.data.Http
import app.rainerr.weather.data.HttpStatusException
import app.rainerr.weather.data.arr
import app.rainerr.weather.data.long
import app.rainerr.weather.data.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * Self-update from the project's GitHub releases. CI publishes a signed APK for every `vX.Y.Z` tag;
 * the app compares that version with its own, downloads the APK and hands it to the system installer.
 * The repository is public, so no account or token is involved.
 */
object Updater {
    @Serializable
    data class Release(
        val version: String,
        val notes: String,
        /** Public download URL of the APK asset. */
        val downloadUrl: String,
        val size: Long,
    )

    class NotFoundException : IOException("No release found")

    private val API_HEADERS = mapOf("Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28")

    suspend fun latest(): Release {
        val root = try {
            Http.getJson("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest", API_HEADERS)
        } catch (e: HttpStatusException) {
            throw if (e.code == 404) NotFoundException() else e
        }
        return parse(root) ?: throw NotFoundException()
    }

    internal fun parse(root: JsonObject): Release? {
        val tag = root.str("tag_name") ?: return null
        val version = tag.removePrefix("v")
        val apks = root.arr("assets")?.mapNotNull { it as? JsonObject }
            ?.filter { it.str("name")?.endsWith(".apk") == true }.orEmpty()
        // The phone's own APK by name. A release may also carry the watch app, which has the same
        // application id: installed on the phone it would replace this app, so it is never taken.
        val apk = apks.firstOrNull { it.str("name") == "Rainerr-$version.apk" }
            ?: apks.firstOrNull { a -> a.str("name").orEmpty().lowercase().let { "watch" !in it && "wear" !in it } }
            ?: return null
        return Release(
            version = version,
            notes = root.str("body").orEmpty(),
            downloadUrl = apk.str("browser_download_url") ?: return null,
            size = apk.long("size") ?: 0L,
        )
    }

    /** True when [remote] (e.g. "1.1.0") is a higher version than [local] (e.g. "1.0.0" or "1.0.0-debug"). */
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Downloads the release APK into the cache, reporting progress from 0 to 1. */
    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "Rainerr-${release.version}.apk")
            // A finished download is reused, for example after the installer was cancelled.
            if (release.size > 0 && target.length() == release.size) {
                onProgress(1f)
                return@withContext target
            }
            dir.listFiles()?.forEach { it.delete() } // Keep only the APK being downloaded.
            val tmp = File(dir, target.name + ".part")

            val conn = URL(release.downloadUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", Http.USER_AGENT)
            try {
                val code = conn.responseCode
                if (code != 200) throw IOException("Download failed (HTTP $code)")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (release.size > 0 && tmp.length() != release.size) {
                tmp.delete()
                throw IOException("Download incomplete")
            }
            if (!tmp.renameTo(target)) throw IOException("Couldn't save the update")
            target
        }

    /** Whether Android lets this app open the installer (the "Install unknown apps" switch). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the user allows Rainerr to install updates. */
    fun openInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Hands the APK to the system installer, which asks the user to confirm. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Update check state lives outside DataStore so it is never included in cloud backups. */
class UpdatePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("update_state", Context.MODE_PRIVATE)

    var lastCheck: Long
        get() = prefs.getLong("last_check", 0)
        set(value) = prefs.edit().putLong("last_check", value).apply()

    /** Latest release seen by any check, so the update banner survives app restarts between checks. */
    var knownRelease: Updater.Release?
        get() = prefs.getString("known_release", null)?.let {
            runCatching { kotlinx.serialization.json.Json.decodeFromString<Updater.Release>(it) }.getOrNull()
        }
        set(value) = prefs.edit()
            .putString("known_release", value?.let { kotlinx.serialization.json.Json.encodeToString(it) }).apply()

    var lastNotifiedVersion: String?
        get() = prefs.getString("last_notified", null)
        set(value) = prefs.edit().putString("last_notified", value).apply()
}
