package app.rainerr.weather.work

import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.ui.components.dayRainText
import app.rainerr.weather.ui.components.ridingTodayText
import app.rainerr.weather.ui.components.ridingText
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * What the daily summary says, from the forecast alone, so it can be tested. The sentences are the
 * ones the forecast screen uses for a day and for today's riding outlook.
 */
object DailySummaryText {
    data class Summary(val title: String, val body: String)

    /**
     * "Paris · High 18°, low 12°" over "Mostly clear, no precipitation expected. Best riding hours today:
     * 10:00 to 16:00." Null when the forecast does not reach today.
     */
    fun build(
        place: String, f: Forecast, fmt: Format, riding: Boolean, now: Long,
        limits: RidingLimits = RidingLimits(),
    ): Summary? {
        val today = Live.today(f, now) ?: return null
        val zone = Live.zone(f)
        val title = "$place · High ${fmt.temp(today.max)}, low ${fmt.temp(today.min)}"
        val sky = "${Condition.label(today.code)}, ${dayRainText(today, fmt).replaceFirstChar { it.lowercase() }}"
        val ride = if (!riding) null else {
            // The hours that are left of today in the location's own time zone, as on the forecast screen.
            val todayEpochDay = Live.todayEpochDay(f, now)
            val hours = Live.upcomingHours(f, now).filter {
                Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate().toEpochDay() == todayEpochDay
            }
            val verdict = Riding.day(today, limits)
            val window = Riding.bestWindow(hours, limits)
            // Without a window, "Poor for motorcycling: rain" says more on its own than "Today: rain".
            if (window == null && verdict.reasons.isNotEmpty()) ridingText(verdict) + "."
            else ridingTodayText(verdict, window, fmt, zone)
        }
        return Summary(title, listOfNotNull(sky, ride).joinToString(" "))
    }
}

/** When the daily summary is due, on the phone's own clock. */
object DailySchedule {
    /** [minutes] after midnight as a time of day: 420 is 07:00. */
    fun time(minutes: Int): LocalTime = Math.floorMod(minutes, 24 * 60).let { LocalTime.of(it / 60, it % 60) }

    /**
     * [time] on the day of [now]. On the day the clocks go forward a time inside the skipped hour moves
     * on by that hour (02:30 becomes 03:30); on the day they go back, the first of the two is taken.
     */
    fun today(now: ZonedDateTime, time: LocalTime): ZonedDateTime = ZonedDateTime.of(now.toLocalDate(), time, now.zone)

    /** The first [time] strictly after [now]: later today, or else tomorrow. */
    fun next(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val today = today(now, time)
        return if (today.isAfter(now)) today else ZonedDateTime.of(now.toLocalDate().plusDays(1), time, now.zone)
    }

    /** How long to wait for the next summary. Real time, so a day with a clock change is 23 or 25 hours. */
    fun delay(now: ZonedDateTime, time: LocalTime): Duration = Duration.between(now.toInstant(), next(now, time).toInstant())

    /** Whether today's summary is due: its time has come. A run that is late still counts on the same day. */
    fun due(now: ZonedDateTime, time: LocalTime): Boolean = !now.isBefore(today(now, time))
}
