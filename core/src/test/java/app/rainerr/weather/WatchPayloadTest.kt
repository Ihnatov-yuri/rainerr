package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.domain.Live
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPayloadTest {
    private val now = 2_000_000_000L
    private val paris = SavedLocation("paris", "Paris", "Île-de-France", 48.857, 2.352)

    @Test
    fun keepsWhatTheWatchShowsFromNowOn() {
        val f = Fixtures.forecast(now)
        // Two hours after the fetch, so there are past hours and nowcast steps to drop.
        val later = now + 2 * 3600 + 600
        val p = WatchPayload.of(paris, AppSettings(), f, later)

        assertEquals(WatchPayload.HOURS, p.forecast.hourly.size)
        // The first hour is the one that contains "now", as on the phone.
        assertEquals(Live.upcomingHours(f, later).first(), p.forecast.hourly.first())
        assertTrue(p.forecast.hourly.first().time <= later)
        assertEquals(Live.today(f, later), p.forecast.daily.first())
        assertEquals(WatchPayload.DAYS, p.forecast.daily.size)
        assertTrue(p.forecast.nowcast.all { it.time > later })
        assertNull(p.forecast.consensus)
        // What the watch's own logic reads from it matches the phone.
        assertEquals(Live.current(f, later), Live.current(p.forecast, later))
        assertEquals(Live.nowcastSummary(f, later), Live.nowcastSummary(p.forecast, later))
    }

    @Test
    fun survivesTheTripAndFitsInOneDataItem() {
        val settings = AppSettings(tempUnit = TempUnit.FAHRENHEIT, ridingTag = false)
        val p = WatchPayload.of(paris, settings, Fixtures.forecast(now), now)
        val bytes = p.encode()
        // The Data Layer refuses items over 100 KB; stay far below so the sync stays quick on Bluetooth.
        assertTrue("payload is ${bytes.size} bytes", bytes.size < 20_000)
        val back = WatchPayload.decode(bytes)
        assertEquals(p, back)
        assertEquals(TempUnit.FAHRENHEIT, back!!.settings.tempUnit)
    }

    @Test
    fun readsWhatANewerPhoneSendsAndRejectsGarbage() {
        val bytes = WatchPayload.of(paris, AppSettings(), Fixtures.forecast(now), now).encode()
        val newer = bytes.decodeToString().replaceFirst("{", "{\"somethingNew\":1,").encodeToByteArray()
        assertNotNull(WatchPayload.decode(newer))
        assertNull(WatchPayload.decode("not json".encodeToByteArray()))
    }
}
