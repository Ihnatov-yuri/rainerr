package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.work.DailySchedule
import app.rainerr.weather.work.DailySummaryText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class DailySummaryTest {
    private val fmt = Format(AppSettings(), is24h = true, locale = Locale.UK)

    // The recorded Paris forecast as fetched, read at 07:00 on its second day (a cool, mostly clear day).
    private val fetched = 1_795_633_200L
    private val forecast: Forecast = Fixtures.forecast(fetched)
    private val zone = Live.zone(forecast)
    private val morning = forecast.daily[1].date + 7 * 3600

    @Test
    fun summaryNamesPlaceHighLowSkyRainAndRide() {
        val s = DailySummaryText.build("Paris", forecast, fmt, riding = true, now = morning)!!
        assertEquals("Paris · High 6°, low 1°", s.title)
        // The day's 1.0 mm falls almost all at night: only rain in daylight counts against a ride.
        val today = forecast.daily.first { it.rideRain != null && it.precipSum == 1.0 }
        assertTrue("daylight rain ${today.rideRain}", today.rideRain!! <= 0.2)
        assertEquals(
            "Mostly clear, 25% chance of precipitation, about 1.0 mm over the day. Fair for motorcycling: cool.",
            s.body,
        )
    }

    @Test
    fun noRideOutlookWhenTheTagIsOff() {
        val s = DailySummaryText.build("Paris", forecast, fmt, riding = false, now = morning)!!
        assertEquals("Mostly clear, 25% chance of precipitation, about 1.0 mm over the day.", s.body)
    }

    @Test
    fun aDryMildDayGivesTheBestRidingHours() {
        val day = forecast.daily[1]
        val mild = forecast.copy(
            daily = forecast.daily.map {
                if (it.date == day.date) it.copy(code = 1, max = 20.0, min = 11.0, precipSum = 0.0, precipProb = 0, windMax = 15.0) else it
            },
            hourly = forecast.hourly.map {
                if (it.time >= day.date && it.time < day.date + 86_400) it.copy(temp = 18.0, precip = 0.0, precipProb = 0, code = 1, windSpeed = 10.0) else it
            },
        )
        val s = DailySummaryText.build("Paris", mild, fmt, riding = true, now = morning)!!
        assertEquals("Paris · High 20°, low 11°", s.title)
        // Daylight in the fixture that day: the hours starting 09:00 to 16:00, so riding ends at 17:00.
        assertEquals("Mostly clear, no precipitation expected. Best riding hours today: 09:00 to 17:00.", s.body)
    }

    @Test
    fun aWetDayNamesWhatFalls() {
        val day = forecast.daily[1]
        val wet = forecast.copy(daily = forecast.daily.map { if (it.date == day.date) it.copy(code = 61, precipSum = 3.2, precipProb = 70) else it })
        val s = DailySummaryText.build("Paris", wet, fmt, riding = false, now = morning)!!
        assertEquals("Light rain, 70% chance of rain, about 3.2 mm over the day.", s.body)
    }

    @Test
    fun followsTheUnits() {
        val us = Format(AppSettings(tempUnit = app.rainerr.weather.data.TempUnit.FAHRENHEIT), is24h = false, locale = Locale.US)
        assertEquals("Paris · High 42°, low 34°", DailySummaryText.build("Paris", forecast, us, riding = false, now = morning)!!.title)
    }

    @Test
    fun nothingWhenTheForecastIsTooOld() {
        assertNull(DailySummaryText.build("Paris", forecast, fmt, riding = true, now = forecast.daily.last().date + 2 * 86_400))
    }

    // ---- When the next summary is due -------------------------------------------------------------

    private val paris = ZoneId.of("Europe/Paris")
    private val seven = LocalTime.of(7, 0)
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = ZonedDateTime.of(LocalDateTime.of(y, m, d, h, min), paris)

    @Test
    fun nextIsLaterTodayOrTomorrow() {
        assertEquals(at(2026, 6, 10, 7), DailySchedule.next(at(2026, 6, 10, 6), seven))
        assertEquals(Duration.ofHours(1), DailySchedule.delay(at(2026, 6, 10, 6), seven))
        // At the time itself, the next one is tomorrow: the run that is going now posts today's.
        assertEquals(at(2026, 6, 11, 7), DailySchedule.next(at(2026, 6, 10, 7), seven))
        assertEquals(Duration.ofHours(23), DailySchedule.delay(at(2026, 6, 10, 8), seven))
        // Across the end of a month and a year.
        assertEquals(at(2027, 1, 1, 7), DailySchedule.next(at(2026, 12, 31, 22), seven))
    }

    @Test
    fun clocksGoingForwardShortenTheWait() {
        // 29 March 2026: at 02:00 the clocks in Paris go forward to 03:00.
        assertEquals(at(2026, 3, 29, 7), DailySchedule.next(at(2026, 3, 28, 8), seven))
        assertEquals(Duration.ofHours(22), DailySchedule.delay(at(2026, 3, 28, 8), seven))
        assertEquals(Duration.ofHours(8), DailySchedule.delay(at(2026, 3, 28, 22), seven))
        // A time inside the skipped hour comes an hour later that day, and at its usual time after.
        val half2 = LocalTime.of(2, 30)
        val inGap = DailySchedule.next(at(2026, 3, 29, 0), half2)
        assertEquals(LocalDateTime.of(2026, 3, 29, 3, 30), inGap.toLocalDateTime())
        assertEquals(Duration.ofHours(2).plusMinutes(30), DailySchedule.delay(at(2026, 3, 29, 0), half2))
        assertEquals(LocalDateTime.of(2026, 3, 30, 2, 30), DailySchedule.next(inGap, half2).toLocalDateTime())
    }

    @Test
    fun clocksGoingBackLengthenTheWait() {
        // 25 October 2026: at 03:00 the clocks in Paris go back to 02:00.
        assertEquals(at(2026, 10, 25, 7), DailySchedule.next(at(2026, 10, 24, 8), seven))
        assertEquals(Duration.ofHours(24), DailySchedule.delay(at(2026, 10, 24, 8), seven))
        assertEquals(Duration.ofHours(25), DailySchedule.delay(at(2026, 10, 24, 7), seven))
        // 02:30 happens twice that night: the summary comes at the first, and not again an hour later.
        val half2 = LocalTime.of(2, 30)
        val first = DailySchedule.next(at(2026, 10, 25, 0), half2)
        assertEquals(LocalDateTime.of(2026, 10, 25, 2, 30), first.toLocalDateTime())
        assertEquals(Duration.ofHours(2).plusMinutes(30), DailySchedule.delay(at(2026, 10, 25, 0), half2))
        assertEquals(LocalDate.of(2026, 10, 26), DailySchedule.next(first, half2).toLocalDate())
        assertEquals(LocalDate.of(2026, 10, 26), DailySchedule.next(first.withLaterOffsetAtOverlap(), half2).toLocalDate())
    }

    @Test
    fun dueOnceItsTimeHasComeThatDay() {
        assertFalse(DailySchedule.due(at(2026, 6, 10, 6, 59), seven))
        assertTrue(DailySchedule.due(at(2026, 6, 10, 7), seven))
        // Late after a night in doze: still today's summary.
        assertTrue(DailySchedule.due(at(2026, 6, 10, 11, 30), seven))
    }

    @Test
    fun minutesBecomeATimeOfDay() {
        assertEquals(LocalTime.of(7, 0), DailySchedule.time(AppSettings().dailySummaryAt))
        assertEquals(LocalTime.of(23, 45), DailySchedule.time(23 * 60 + 45))
        assertEquals(LocalTime.of(0, 0), DailySchedule.time(24 * 60))
    }
}
