package app.rainerr.weather

import app.rainerr.weather.domain.Astro
import app.rainerr.weather.domain.Moon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class AstroTest {
    private fun at(iso: String) = Instant.parse(iso).epochSecond

    @Test
    fun fullMoonMatchesTheEclipseOfMarch2026() {
        // Total lunar eclipse, greatest at 11:33 UTC on 3 March 2026: the Moon is full then.
        val full = Moon.nextFull(at("2026-02-20T00:00:00Z"))
        assertTrue("full moon at ${Instant.ofEpochSecond(full)}", abs(full - at("2026-03-03T11:38:00Z")) < 2 * 3600)
    }

    @Test
    fun newMoonMatchesTheSolarEclipseOfAugust2026() {
        // Total solar eclipse over Spain on 12 August 2026: new moon at about 17:37 UTC.
        val new = Moon.nextNew(at("2026-08-01T00:00:00Z"))
        assertTrue("new moon at ${Instant.ofEpochSecond(new)}", abs(new - at("2026-08-12T17:37:00Z")) < 2 * 3600)
    }

    @Test
    fun newAndFullMoonAreRightToWithinMinutes() {
        // New moon of the solar eclipse of 8 April 2024 at 18:21 UTC, full moon of 14 March 2025 at 06:55 UTC.
        val new = Moon.nextNew(at("2024-04-01T00:00:00Z"))
        assertTrue("new moon at ${Instant.ofEpochSecond(new)}", abs(new - at("2024-04-08T18:21:00Z")) < 10 * 60)
        val full = Moon.nextFull(at("2025-03-01T00:00:00Z"))
        assertTrue("full moon at ${Instant.ofEpochSecond(full)}", abs(full - at("2025-03-14T06:55:00Z")) < 10 * 60)
    }

    @Test
    fun namesThePhases() {
        assertEquals("Full moon", Moon.phase(at("2026-03-03T11:38:00Z")).name)
        assertTrue(Moon.phase(at("2026-03-03T11:38:00Z")).illumination >= 99)
        assertEquals("New moon", Moon.phase(at("2026-08-12T17:37:00Z")).name)
        assertTrue(Moon.phase(at("2026-08-12T17:37:00Z")).illumination <= 1)
        val waxing = Moon.phase(at("2026-08-16T12:00:00Z"))
        assertEquals("Waxing crescent", waxing.name)
        assertTrue(waxing.waxing)
        assertTrue(Moon.isNear(at("2026-03-03T20:00:00Z"), 180.0))
    }

    @Test
    fun sunIsHighAtMiddayInJuneAndUnderTheHorizonAtMidnight() {
        // Paris, summer solstice: about 64.6° at solar noon (about 11:50 UTC).
        val noon = Astro.sunAltitude(at("2026-06-21T11:50:00Z"), 48.85, 2.35)
        assertEquals(64.6, noon, 0.6)
        assertTrue(Astro.sunAltitude(at("2026-06-21T23:50:00Z"), 48.85, 2.35) < -15)
        // At sunrise the centre of the Sun is about 0.83° below the horizon (06:47 local, 04:47 UTC).
        assertEquals(-0.83, Astro.sunAltitude(at("2026-06-21T03:47:00Z"), 48.85, 2.35), 0.6)
    }

    @Test
    fun moonRisesAndSetsOnAnOrdinaryDay() {
        val zone = ZoneId.of("Europe/Paris")
        val day = LocalDate.of(2026, 11, 27).atStartOfDay(zone).toEpochSecond()
        val (rise, set) = Astro.moonRiseSet(day, day + 86_400, 48.85, 2.35)
        // A waning gibbous moon three days after full rises in the evening and sets late in the morning.
        assertNotNull(rise)
        assertNotNull(set)
        val riseHour = Instant.ofEpochSecond(rise!!).atZone(zone).hour
        val setHour = Instant.ofEpochSecond(set!!).atZone(zone).hour
        assertTrue("rise at $riseHour", riseHour in 17..22)
        assertTrue("set at $setHour", setHour in 9..14)
    }
}
