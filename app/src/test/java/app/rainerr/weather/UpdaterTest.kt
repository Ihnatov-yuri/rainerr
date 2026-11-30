package app.rainerr.weather

import app.rainerr.weather.update.Updater
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test
    fun parsesReleaseAndPicksApkAsset() {
        val r = Updater.parse(Fixtures.json("github_release.json"))!!
        assertEquals("1.4.0", r.version)
        assertTrue(r.downloadUrl.endsWith("Rainerr-1.4.0.apk"))
        assertEquals(1923883L, r.size)
    }

    @Test
    fun neverPicksTheWatchApp() {
        val root = Fixtures.json("github_release.json")
        val assets = root["assets"] as JsonArray
        fun asset(name: String) = JsonObject(
            (assets.last() as JsonObject) + mapOf(
                "name" to JsonPrimitive(name),
                "browser_download_url" to JsonPrimitive("https://github.com/download/$name"),
            ),
        )
        // The watch app listed first, even as an .apk: the phone's own is still the one chosen.
        val withWatch = JsonObject(root + ("assets" to JsonArray(listOf(asset("Rainerr-Watch-1.4.0.apk")) + assets)))
        assertTrue(Updater.parse(withWatch)!!.downloadUrl.endsWith("/Rainerr-1.4.0.apk"))
        // Only a watch APK: no update rather than the wrong app.
        val onlyWatch = JsonObject(root + ("assets" to JsonArray(listOf(asset("rainerr-wear-1.4.0.apk")))))
        assertNull(Updater.parse(onlyWatch))
    }

    @Test
    fun comparesVersions() {
        assertTrue(Updater.isNewer("1.4.0", "1.3.0"))
        assertTrue(Updater.isNewer("v1.10.0", "1.9.9"))
        assertTrue(Updater.isNewer("2.0", "1.99.99"))
        assertFalse(Updater.isNewer("1.3.0", "1.3.0"))
        assertFalse(Updater.isNewer("1.3.0", "1.3.0-debug"))
        assertFalse(Updater.isNewer("1.2.9", "1.3.0"))
    }
}
