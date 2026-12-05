package app.rainerr.weather.wear

import app.rainerr.weather.Fixtures
import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.NowcastPoint
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTextTest {
    private val now = 2_000_000_000L
    private val fmt = Format(AppSettings(), is24h = true)

    /** The recorded forecast with every hour dry and a 3-hour nowcast built from [slots] (mm per 15 min). */
    private fun forecast(slots: List<Double> = List(12) { 0.0 }, wetHourIn: Int? = null): Forecast {
        val f = Fixtures.forecast(now)
        val first = Live.upcomingHours(f, now).first().time
        return f.copy(
            current = f.current.copy(precip = 0.0, code = 2),
            hourly = f.hourly.map { h ->
                val wet = wetHourIn != null && h.time == first + wetHourIn * 3600L
                h.copy(code = if (wet) 61 else 2, precip = if (wet) 1.5 else 0.0, precipProb = if (wet) 80 else 0)
            },
            nowcast = slots.mapIndexed { i, mm -> NowcastPoint(now + (i + 1) * Live.NOWCAST_STEP, mm) },
        )
    }

    @Test
    fun countsDownToRainTheNowcastSees() {
        // Dry for 15 and 15 minutes, then rain: it starts 30 minutes from now.
        val r = WatchText.rain(forecast(listOf(0.0, 0.0) + List(10) { 0.6 }), fmt, now)
        assertTrue(r.wet)
        assertEquals("Rain", r.title)
        assertEquals(now + 30 * 60, r.countdownTo)
    }

    @Test
    fun countsDownToTheEndOfRain() {
        val r = WatchText.rain(forecast(List(4) { 0.6 } + List(8) { 0.0 }), fmt, now)
        assertEquals("Stops", r.title)
        assertEquals(now + 60 * 60, r.countdownTo)
    }

    @Test
    fun namesTheHourOfLaterRainAndSaysDryOtherwise() {
        val later = WatchText.rain(forecast(wetHourIn = 5), fmt, now)
        assertTrue(later.wet)
        assertNull(later.countdownTo)
        val first = Live.upcomingHours(forecast(), now).first().time
        assertEquals(fmt.hourFull(first + 5 * 3600, Live.zone(forecast())), later.text)
        assertTrue(WatchText.rainSentence(forecast(wetHourIn = 5), fmt, now).startsWith("Rain from "))

        val dry = WatchText.rain(forecast(), fmt, now)
        assertFalse(dry.wet)
        assertEquals("Dry", dry.text)
        assertEquals("Dry for the next 12 hours", WatchText.rainSentence(forecast(), fmt, now))
    }

    @Test
    fun usesThePhonesUnits() {
        val f = forecast()
        val today = Live.today(f, now)!!
        val us = Format(AppSettings(tempUnit = TempUnit.FAHRENHEIT), is24h = false)
        assertEquals("${us.temp(today.max)} / ${us.temp(today.min)}", WatchText.highLow(f, us, now))
        assertTrue(WatchText.nowLong(f, us, now).contains(us.temp(Live.current(f, now).temp)))
    }

    /** With "Feels like on widgets" on, the figure now is the phone's feels-like one; the high and low stay measured. */
    @Test
    fun feelsLikeFollowsTheWidgetSwitch() {
        // Cold and windy, so how warm it feels is well below the measured temperature.
        val base = forecast()
        val f = base.copy(
            current = base.current.copy(temp = 2.0, windSpeed = 30.0, humidity = 80),
            hourly = base.hourly.map { it.copy(temp = 2.0, windSpeed = 30.0, humidity = 80) },
        )
        val cur = Live.current(f, now)
        val feels = app.rainerr.weather.domain.Feels.now(cur)
        assertTrue(feels < cur.temp - 2)
        assertEquals(cur.temp, WatchText.nowTemp(cur, feelsLike = false), 0.0)
        assertEquals(feels, WatchText.nowTemp(cur, feelsLike = true), 0.0)
        val long = WatchText.nowLong(f, fmt, now, feelsLike = true)
        assertTrue(long, long.startsWith("Feels like ${fmt.temp(feels)} · "))
        assertTrue(long, long.endsWith(WatchText.highLow(f, fmt, now)!!))
        val h = Live.upcomingHours(f, now).first()
        assertEquals(app.rainerr.weather.domain.Feels.forHour(h), WatchText.hourTemp(h, feelsLike = true), 0.0)
        assertEquals(h.temp, WatchText.hourTemp(h, feelsLike = false), 0.0)
    }
}
