package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.NowcastPoint
import app.rainerr.weather.data.RainIntensity
import app.rainerr.weather.data.RainLead
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.RainAlertRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class RainAlertRulesTest {
    private val t0 = 2_000_000_000L / 3600 * 3600
    private val now = t0 + 60
    private val base = Fixtures.forecast(now)
    private val noon = LocalTime.of(12, 0)

    /** Nowcast steps from now on: the first one holds "now". */
    private fun with(vararg mm: Double) = base.copy(nowcast = mm.mapIndexed { i, v -> NowcastPoint(t0 + (i + 1) * Live.NOWCAST_STEP, v) })

    /** Dry for [dry] steps, then [mm] for four steps, then dry. */
    private fun rainAfter(dry: Int, mm: Double = 0.5) = with(*DoubleArray(12) { i -> if (i in dry until dry + 4) mm else 0.0 })

    private fun decide(f: app.rainerr.weather.data.Forecast, s: AppSettings = AppSettings(), at: LocalTime = noon, showing: Boolean = false, mayRing: Boolean = true) =
        RainAlertRules.decide(f, now, s, at, showing, mayRing)

    @Test
    fun defaultsMatchTheOldCountdown() {
        val cases = listOf(
            with(0.0, 0.0, 0.5, 0.8, 0.4, 0.0, 0.0, 0.0),
            with(0.6, 0.4, 0.0, 0.0, 0.0),
            with(0.6, 0.0, 0.3, 0.0, 0.0, 0.0),
            with(0.6, 0.6, 0.6, 0.6),
            with(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5),
            with(0.0, 0.1, 0.0, 0.0),
            with(0.0, 0.05, 0.09, 0.0),
            with(0.2),
            rainAfter(4), rainAfter(5), rainAfter(0),
        )
        for (f in cases) assertEquals(Live.countdown(f, now), RainAlertRules.countdown(f, now, AppSettings()))
    }

    @Test
    fun leadTime() {
        fun starts(f: app.rainerr.weather.data.Forecast, lead: RainLead) =
            RainAlertRules.countdown(f, now, AppSettings(rainAlertLead = lead))?.starting == true
        // Rain from the second step: 14 minutes away.
        assertTrue(starts(rainAfter(1), RainLead.MIN_15))
        // 29 minutes away.
        assertFalse(starts(rainAfter(2), RainLead.MIN_15))
        assertTrue(starts(rainAfter(2), RainLead.MIN_30))
        // 59 minutes away.
        assertFalse(starts(rainAfter(4), RainLead.MIN_30))
        assertTrue(starts(rainAfter(4), RainLead.MIN_60))
        // 74 minutes away: only the two-hour lead.
        assertFalse(starts(rainAfter(5), RainLead.MIN_60))
        assertTrue(starts(rainAfter(5), RainLead.MIN_120))
        // 119 minutes is still within two hours, 134 is not.
        assertTrue(starts(rainAfter(8), RainLead.MIN_120))
        assertFalse(starts(rainAfter(9), RainLead.MIN_120))
        val c = RainAlertRules.countdown(rainAfter(5), now, AppSettings(rainAlertLead = RainLead.MIN_120))!!
        assertEquals(t0 + 5 * Live.NOWCAST_STEP, c.target)
    }

    @Test
    fun lightestRainWorthAnAlert() {
        fun alerts(mm: Double, min: RainIntensity) =
            RainAlertRules.countdown(rainAfter(2, mm), now, AppSettings(rainAlertMinimum = min)) != null
        // 0.1 mm in 15 minutes is drizzle: any.
        assertTrue(alerts(0.1, RainIntensity.ANY))
        assertFalse(alerts(0.1, RainIntensity.LIGHT))
        // 1 mm an hour is where light rain starts, 2.5 mm an hour where moderate starts.
        assertFalse(alerts(0.2, RainIntensity.LIGHT))
        assertTrue(alerts(0.25, RainIntensity.LIGHT))
        assertFalse(alerts(0.6, RainIntensity.MODERATE))
        assertTrue(alerts(0.625, RainIntensity.MODERATE))
        assertTrue(alerts(2.0, RainIntensity.MODERATE))
        // The same steps as the words the app uses for the rate.
        assertEquals("light", app.rainerr.weather.domain.Format.intensity(RainIntensity.LIGHT.mmPer15Min * 4))
        assertEquals("moderate", app.rainerr.weather.domain.Format.intensity(RainIntensity.MODERATE.mmPer15Min * 4))
    }

    @Test
    fun heavierRainCountsDownToTheFirstDrop() {
        val moderate = AppSettings(rainAlertMinimum = RainIntensity.MODERATE)
        // Drizzle from 15 minutes on that turns into a downpour: counts down to the drizzle.
        val c = RainAlertRules.countdown(with(0.0, 0.1, 0.2, 1.5, 1.0, 0.0, 0.0), now, moderate)!!
        assertTrue(c.starting)
        assertEquals(t0 + Live.NOWCAST_STEP, c.target)
        // A spell of drizzle, a dry break, then a downpour: the drizzle is skipped.
        val later = RainAlertRules.countdown(with(0.0, 0.2, 0.0, 0.0, 1.5, 1.0, 0.0, 0.0), now, moderate)!!
        assertEquals(t0 + 4 * Live.NOWCAST_STEP, later.target)
        // Unless the downpour is beyond the lead time.
        assertNull(RainAlertRules.countdown(with(0.0, 0.2, 0.2, 0.0, 0.0, 0.0, 1.5, 1.0, 0.0), now, moderate.copy(rainAlertLead = RainLead.MIN_60)))
        // While it drizzles, no countdown to the end of it.
        assertNull(RainAlertRules.countdown(with(0.2, 0.2, 0.0, 0.0), now, moderate))
        assertNotNull(RainAlertRules.countdown(with(0.8, 0.2, 0.0, 0.0), now, moderate))
    }

    @Test
    fun countdownToTheEndCanBeTurnedOff() {
        val raining = with(0.6, 0.4, 0.0, 0.0, 0.0)
        assertFalse(decide(raining)!!.countdown.starting)
        assertNull(decide(raining, AppSettings(rainAlertStopping = false)))
        // Rain still starting is unaffected.
        assertTrue(decide(rainAfter(2), AppSettings(rainAlertStopping = false))!!.countdown.starting)
    }

    @Test
    fun soundOnlyForStartingRainAfterTheCoolDown() {
        assertTrue(decide(rainAfter(2))!!.sound)
        assertFalse(decide(rainAfter(2), mayRing = false)!!.sound)
        assertFalse(decide(with(0.6, 0.4, 0.0, 0.0))!!.sound)
    }

    @Test
    fun quietHoursAcrossMidnight() {
        val (from, to) = 22 * 60 to 7 * 60
        assertFalse(RainAlertRules.isQuiet(LocalTime.of(21, 59), from, to))
        assertTrue(RainAlertRules.isQuiet(LocalTime.of(22, 0), from, to))
        assertTrue(RainAlertRules.isQuiet(LocalTime.of(23, 59), from, to))
        assertTrue(RainAlertRules.isQuiet(LocalTime.MIDNIGHT, from, to))
        assertTrue(RainAlertRules.isQuiet(LocalTime.of(6, 59), from, to))
        assertFalse(RainAlertRules.isQuiet(LocalTime.of(7, 0), from, to))
        assertFalse(RainAlertRules.isQuiet(noon, from, to))
    }

    @Test
    fun quietHoursWithinADay() {
        val (from, to) = 13 * 60 to 15 * 60 + 30
        assertFalse(RainAlertRules.isQuiet(LocalTime.of(12, 59), from, to))
        assertTrue(RainAlertRules.isQuiet(LocalTime.of(13, 0), from, to))
        assertTrue(RainAlertRules.isQuiet(LocalTime.of(15, 29), from, to))
        assertFalse(RainAlertRules.isQuiet(LocalTime.of(15, 30), from, to))
        assertFalse(RainAlertRules.isQuiet(LocalTime.of(23, 0), from, to))
        // The same time twice is no quiet hours at all.
        assertFalse(RainAlertRules.isQuiet(LocalTime.of(8, 0), 8 * 60, 8 * 60))
    }

    @Test
    fun quietHoursHoldNewAlertsButLetOneShowingUpdate() {
        val quiet = AppSettings(rainQuietHours = true)
        val night = LocalTime.of(23, 30)
        // Nothing new at night.
        assertNull(decide(rainAfter(2), quiet, night))
        // A countdown already up keeps updating, without sound.
        val update = decide(rainAfter(2), quiet, night, showing = true)!!
        assertTrue(update.countdown.starting)
        assertFalse(update.sound)
        // Outside the quiet hours, or with them off, it alerts as usual.
        assertTrue(decide(rainAfter(2), quiet, LocalTime.of(7, 0))!!.sound)
        assertTrue(decide(rainAfter(2), AppSettings(), night)!!.sound)
        // Dry: nothing to show, so a countdown that is up goes.
        assertNull(decide(with(0.0, 0.0, 0.0, 0.0), quiet, night, showing = true))
    }
}
