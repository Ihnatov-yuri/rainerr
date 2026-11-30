package app.rainerr.weather.domain

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Forecast
import java.time.LocalTime

/**
 * When a rain alert shows, from the 15-minute nowcast and the rain alert settings. With the default
 * settings this is the same countdown as [Live.countdown]: rain starting within the hour, of any
 * strength, and while it rains, the moment it stops.
 */
object RainAlertRules {
    /** The countdown to show, and whether it may make a sound. */
    data class Alert(val countdown: Live.Countdown, val sound: Boolean)

    /** Wet enough to count as rain at all, as everywhere else in the app. */
    private const val WET = 0.1

    /**
     * What to show now, or null when nothing should show, so a countdown already up goes away.
     * [local] is the phone's time of day, for quiet hours. [showing] says a countdown is up already:
     * in quiet hours it may still update, but nothing new appears. [mayRing] says the cool-down since
     * the last alert with sound is over.
     */
    fun decide(f: Forecast, now: Long, s: AppSettings, local: LocalTime, showing: Boolean, mayRing: Boolean): Alert? {
        val c = countdown(f, now, s) ?: return null
        val quiet = s.rainQuietHours && isQuiet(local, s.rainQuietFrom, s.rainQuietTo)
        if (quiet && !showing) return null
        return Alert(c, sound = c.starting && mayRing && !quiet)
    }

    /**
     * Rain starting within the chosen lead time or, while it rains, the moment it stops. A spell of rain
     * counts only when its heaviest 15 minutes reach the chosen minimum, so drizzle before a downpour
     * still counts down to the first drop, and a light spell is skipped for a heavier one behind it.
     */
    fun countdown(f: Forecast, now: Long, s: AppSettings): Live.Countdown? {
        val all = Live.upcomingNowcast(f, now)
        val pts = all.take(12)
        if (pts.size < 2) return null
        val slots = pts.map { it.precip }
        // One step more than is shown, when there is one: it tells whether a dry last step is the end.
        val ahead = all.take(13).map { it.precip }
        val min = s.rainAlertMinimum.mmPer15Min
        val kind = Live.precipKind(f, now)
        val from = pts[0].time - Live.NOWCAST_STEP
        var i = slots.indexOfFirst { it >= WET }
        if (slots[0] >= WET) {
            val stop = stopIndex(ahead, slots.size, 0) ?: return null
            if (s.rainAlertStopping && slots.subList(0, stop).max() >= min) {
                return Live.Countdown(false, pts[stop].time - Live.NOWCAST_STEP, kind, slots.subList(0, stop).sum(), slots, from)
            }
            // The rain falling now is too light to count, or its end is not wanted: a heavier spell
            // after it still gets its countdown.
            i = (stop until slots.size).firstOrNull { slots[it] >= WET } ?: -1
        }
        while (i >= 0) {
            val at = pts[i].time - Live.NOWCAST_STEP
            if (at - now > s.rainAlertLead.minutes * 60L) return null
            val end = stopIndex(ahead, slots.size, i) ?: slots.size
            if (slots.subList(i, end).max() >= min) return Live.Countdown(true, at, kind, slots.sum(), slots, from)
            i = (end until slots.size).firstOrNull { slots[it] >= WET } ?: -1
        }
        return null
    }

    /**
     * The first step after [from] that begins two dry steps in a row, so a short gap is not the end. A dry
     * step with nothing known after it does not count: one step is not enough to call it.
     */
    private fun stopIndex(slots: List<Double>, shown: Int, from: Int): Int? =
        (from + 1 until shown).firstOrNull { i -> slots[i] < WET && i + 1 < slots.size && slots[i + 1] < WET }

    /**
     * Whether [t] falls in the quiet hours from [from] up to [to], both in minutes after midnight. The
     * period may cross midnight, as 22:00 to 07:00 does. Equal times mean no quiet hours.
     */
    fun isQuiet(t: LocalTime, from: Int, to: Int): Boolean {
        val m = t.hour * 60 + t.minute
        val start = from.mod(24 * 60)
        val end = to.mod(24 * 60)
        return when {
            start == end -> false
            start < end -> m in start until end
            else -> m >= start || m < end
        }
    }
}
