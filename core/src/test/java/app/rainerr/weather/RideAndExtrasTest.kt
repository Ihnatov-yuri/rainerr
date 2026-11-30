package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Hour
import app.rainerr.weather.data.LatLon
import app.rainerr.weather.data.Normals
import app.rainerr.weather.data.NowcastPoint
import app.rainerr.weather.data.RideHour
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.data.Route
import app.rainerr.weather.data.Routing
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.RidePlanner
import app.rainerr.weather.domain.Riding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class RideAndExtrasTest {
    private val t0 = 2_000_000_000L / 3600 * 3600

    private fun hour(i: Int, precip: Double = 0.0, prob: Int = 0, temp: Double = 18.0) =
        Hour(time = t0 + i * 3600L, temp = temp, code = if (precip > 0) 61 else 1, isDay = true, precipProb = prob, precip = precip)

    private fun rideHours(precipAt: (Int) -> Double = { 0.0 }, temp: (Int) -> Double = { 18.0 }, isDay: (Int) -> Boolean = { true }) =
        (0 until 72).map { i ->
            RideHour(t0 + i * 3600L, temp(i), precipAt(i), if (precipAt(i) > 0) 80 else 5, if (precipAt(i) > 0) 63 else 1, isDay(i), 10.0, 20.0, 30_000.0)
        }

    // ---- Routing ---------------------------------------------------------------------------------

    @Test
    fun decodesPolyline6() {
        // Two points, (38.5, -120.2) and (40.7, -120.95), encoded with six decimals.
        val pts = Routing.decodePolyline("_izlhA~rlgdF_{geC~ywl@", 1e6)
        assertEquals(2, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-6)
        assertEquals(-120.2, pts[0].lon, 1e-6)
        assertEquals(40.7, pts[1].lat, 1e-6)
        assertEquals(-120.95, pts[1].lon, 1e-6)
    }

    @Test
    fun samplesEvenlyAlongTheRouteWithTimes() {
        val route = Routing.straight(LatLon(52.0, 13.0), LatLon(52.0, 15.0)) // ~137 km straight, ~178 km routed
        val wps = RidePlanner.sample(route)
        assertTrue(wps.size in 3..16)
        assertEquals(0.0, wps.first().km, 1e-9)
        assertEquals(0L, wps.first().offsetS)
        assertEquals(route.durationS, wps.last().offsetS.toDouble(), 2.0)
        // Times grow with the distance.
        assertTrue(wps.zipWithNext().all { (a, b) -> b.km > a.km && b.offsetS > a.offsetS })
    }

    // ---- Riding a route ------------------------------------------------------------------------------

    private val wps = listOf(
        RidePlanner.Waypoint(LatLon(0.0, 0.0), 0.0, 0),
        RidePlanner.Waypoint(LatLon(0.0, 0.5), 50.0, 3600),
        RidePlanner.Waypoint(LatLon(0.0, 1.0), 100.0, 7200),
    )

    @Test
    fun checksEachPointAtTheTimeItIsReached() {
        // Rain only at the middle point, only in the hour ending at t0 + 12 h (11:00 to 12:00).
        val dry = rideHours()
        val wet = rideHours(precipAt = { if (it == 12) 3.0 else 0.0 })
        val series = listOf(dry, wet, dry)
        // Leaving at 10:30 reaches the middle at 11:30, in the rain.
        val inRain = RidePlanner.evaluate(wps, series, t0 + 10 * 3600 + 1800, RidingLimits())!!
        assertEquals(Riding.Level.POOR, inRain.level)
        assertTrue(inRain.checks[1].reasons.contains("rain"))
        assertEquals("rain", inRain.issues.first().reason)
        assertEquals(50.0, inRain.issues.first().fromKm, 1e-9)
        // Leaving at 12:00 reaches the middle at 13:00, after the shower.
        val after = RidePlanner.evaluate(wps, series, t0 + 12 * 3600, RidingLimits())!!
        assertEquals(Riding.Level.GOOD, after.level)
        assertEquals(0.0, after.rainMm, 1e-9)
    }

    @Test
    fun bestWindowsAvoidRainAndDarkness() {
        // Rain from 08:00 to 14:00 everywhere, dark from 18:00 to 07:00.
        val hours = rideHours(precipAt = { if (it % 24 in 9..14) 2.0 else 0.0 }, isDay = { it % 24 in 7..17 })
        val series = listOf(hours, hours, hours)
        val outlooks = RidePlanner.scan(wps, series, now = t0 + 6 * 3600, limits = RidingLimits(), hours = 24)
        assertTrue(outlooks.isNotEmpty())
        val best = RidePlanner.bestWindows(outlooks)
        assertTrue(best.isNotEmpty())
        val w = best.first()
        assertEquals(Riding.Level.GOOD, w.best.level)
        // Good departures: dry and light all the way, so after the rain and back before dark (14:00 to 15:00).
        val hourOfDay = ((w.best.departure - t0) / 3600) % 24
        assertTrue("best departure at $hourOfDay h", hourOfDay in 14..15)
    }

    @Test
    fun coldAndWindAreNamed() {
        val (level, reasons, _) = RidePlanner.judge(2.0, 0.0, 0, 1, 60.0, 80.0, true, 20_000.0, RidingLimits())
        assertEquals(Riding.Level.POOR, level)
        assertTrue(reasons.containsAll(listOf("risk of ice", "strong wind")))
        val (mild, why, _) = RidePlanner.judge(9.0, 0.0, 0, 1, 10.0, 20.0, false, 20_000.0, RidingLimits())
        assertEquals(Riding.Level.FAIR, mild)
        assertTrue(why.containsAll(listOf("cool", "dark")))
    }

    // ---- Dry spell -----------------------------------------------------------------------------------

    @Test
    fun findsTheNextDrySpell() {
        assertEquals(Live.DryOutlook.AllDry, Live.dryOutlook((0 until 24).map { hour(it) }))
        assertEquals(Live.DryOutlook.NoBreak, Live.dryOutlook((0 until 24).map { hour(it, precip = 1.0) }))
        // Wet for 3 hours, dry for 4, wet again.
        val hours = (0 until 24).map { hour(it, precip = if (it < 3 || it in 7..10) 1.0 else 0.0) }
        val w = (Live.dryOutlook(hours) as Live.DryOutlook.Window).w
        assertEquals(t0 + 3 * 3600, w.start)
        assertEquals(t0 + 7 * 3600, w.end)
        assertTrue(!w.dryNow && !w.open)
        // A lone dry hour is not a spell.
        val lone = (0 until 24).map { hour(it, precip = if (it == 2) 0.0 else 1.0) }
        assertEquals(Live.DryOutlook.NoBreak, Live.dryOutlook(lone))
    }

    // ---- Yesterday and normals -------------------------------------------------------------------------

    @Test
    fun comparesWithYesterdayAndNormals() {
        val now = t0 + 30 * 3600
        val f = Fixtures.forecast(now).let { f -> f.copy(hourly = (0 until 48).map { hour(it, temp = if (it < 24) 10.0 else 14.0) }) }
        assertEquals(10.0, Live.yesterdayTemp(f, now)!!, 1e-9)
        val fmt = Format(AppSettings(), true, Locale.UK)
        assertEquals("4° warmer than yesterday", fmt.vsYesterday(14.0, 10.0))
        assertEquals("3° colder than yesterday", fmt.vsYesterday(7.2, 10.0))
        assertEquals("Same as yesterday", fmt.vsYesterday(10.2, 9.9))
        assertEquals("4° above normal", fmt.vsNormal(12.0, 8.0))
        assertEquals("Normal for the season", fmt.vsNormal(8.6, 8.0))
        // Without yesterday's hours there is nothing to compare.
        assertNull(Live.yesterdayTemp(f.copy(hourly = f.hourly.drop(30)), now))
    }

    @Test
    fun buildsSmoothNormals() {
        val start = LocalDate.of(1991, 1, 1)
        val dates = (0 until 365 * 3 + 1).map { start.plusDays(it.toLong()) }
        // A clean seasonal cycle: 20° in midsummer, 0° in midwinter.
        val highs = dates.map { 10.0 - 10.0 * kotlin.math.cos(2 * Math.PI * (it.dayOfYear - 15) / 365.0) }
        val n = Normals.fromDaily(dates, highs, highs.map { it - 8 })!!
        assertEquals(366, n.max.size)
        val july = n.forDate(LocalDate.of(2026, 7, 15))!!
        val jan = n.forDate(LocalDate.of(2026, 1, 15))!!
        assertTrue(july.first > 19 && jan.first < 1)
        assertEquals(8.0, july.first - july.second, 0.2)
        assertNotNull(n.forDate(LocalDate.of(2028, 2, 29)))
    }

    // ---- Countdown ---------------------------------------------------------------------------------------

    @Test
    fun countsDownToRainAndToItsEnd() {
        val now = t0 + 60
        val base = Fixtures.forecast(now)
        fun with(vararg mm: Double) = base.copy(nowcast = mm.mapIndexed { i, v -> NowcastPoint(t0 + (i + 1) * Live.NOWCAST_STEP, v) })
        // Dry for 30 minutes, then rain.
        val soon = Live.countdown(with(0.0, 0.0, 0.5, 0.8, 0.4, 0.0, 0.0, 0.0), now)!!
        assertTrue(soon.starting)
        assertEquals(t0 + 2 * Live.NOWCAST_STEP, soon.target)
        assertEquals(8, soon.slots.size)
        // Raining, dry from the third step on.
        val stopping = Live.countdown(with(0.6, 0.4, 0.0, 0.0, 0.0), now)!!
        assertTrue(!stopping.starting)
        assertEquals(t0 + 2 * Live.NOWCAST_STEP, stopping.target)
        assertEquals(1.0, stopping.total, 1e-9)
        // Rain more than an hour away: no countdown yet.
        assertNull(Live.countdown(with(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5), now))
    }

    @Test
    fun modelSpreadCoversEveryModel() {
        val f = Fixtures.forecast()
        val days = Live.days(f)
        val spread = Live.modelSpread(f, days)
        assertTrue(spread.isNotEmpty())
        for (d in days) {
            val r = spread[d.date] ?: continue
            assertTrue(r.start <= d.min && r.endInclusive >= d.max)
        }
    }

    @Test
    fun feelsWarmerInTheSun() {
        val f = app.rainerr.weather.domain.Feels
        // A clear November afternoon on the Costa Tropical: 18 °C, 48 %, a light breeze, 468 W/m² of sun.
        // In the shade that feels as measured.
        assertEquals(18.1, f.feelsLike(18.1, 48, 9.4), 1e-9)
        // The sun adds about 4 °C there, close to what was felt outside (21 to 22 °C against 17 to 18 °C).
        assertEquals(3.9, f.sunBonus(9.4, 468.0), 0.2)
        assertEquals(19.8, f.inSun(15.9, 9.4, 468.0)!!, 0.2)
        // Midday summer sun with a light breeze: about the Bureau of Meteorology's 8 °C, never more.
        assertEquals(8.0, f.sunBonus(5.0, 900.0), 0.5)
        assertEquals(8.0, f.sunBonus(0.0, 1100.0), 1e-9)
        // No sun adds nothing, and a little sun adds a little: no jump when clouds come over.
        assertEquals(0.0, f.sunBonus(9.4, 0.0), 1e-9)
        assertTrue(f.sunBonus(9.4, 100.0) < 1.0)
        assertNull(f.inSun(15.9, null, 468.0))
    }

    @Suppress("unused")
    private fun route(vararg p: LatLon) = Route(p.toList(), 0.0, 0.0, "test")
}
