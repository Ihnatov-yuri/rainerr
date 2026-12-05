package app.rainerr.weather.wear

import app.rainerr.weather.data.Current
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.Hour
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Feels
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live

/**
 * What the watch says, worked out from the forecast without any Android types, so complications,
 * the tile and the app agree and the rules can be tested.
 */
object WatchText {
    /**
     * Rain in the next hours for a small slot.
     * [countdownTo] is set when the nowcast knows the minute rain starts or stops: the watch face then counts
     * down to it by itself. Otherwise [text] holds the hour the first wet hour starts, "now" or "Dry".
     */
    data class Rain(val title: String, val text: String, val countdownTo: Long? = null, val wet: Boolean)

    fun rain(f: Forecast, fmt: Format, now: Long): Rain {
        val zone = Live.zone(f)
        Live.countdown(f, now)?.let { c ->
            return Rain(if (c.starting) c.kind else "Stops", "", countdownTo = c.target, wet = true)
        }
        val hours = Live.upcomingHours(f, now).take(12)
        val first = hours.firstOrNull(Live::wetHour)
            ?: return Rain("12 h", "Dry", wet = false)
        val kind = Live.precipKind(f, now)
        return if (first.time <= now) Rain(kind, "now", wet = true)
        else Rain(kind, fmt.hourFull(first.time, zone), wet = true)
    }

    /** A sentence for the tile and the app, such as "Rain starting in about 20 min" or "Dry for 12 hours". */
    fun rainSentence(f: Forecast, fmt: Format, now: Long): String {
        Live.nowcastSummary(f, now)?.let { return it }
        val r = rain(f, fmt, now)
        return when {
            !r.wet -> "Dry for the next 12 hours"
            r.text == "now" -> "${r.title} now"
            else -> "${r.title} from ${r.text}"
        }
    }

    /** "14° / 6°" for today. */
    fun highLow(f: Forecast, fmt: Format, now: Long): String? =
        Live.today(f, now)?.let { "${fmt.temp(it.max)} / ${fmt.temp(it.min)}" }

    /**
     * The temperature now: measured, or how warm it feels when "Feels like on widgets" is on, the same
     * figure the phone's widgets show.
     */
    fun nowTemp(cur: Current, feelsLike: Boolean): Double = if (feelsLike) Feels.now(cur) else cur.temp

    /** An hour's temperature, as the phone's widgets show it. */
    fun hourTemp(h: Hour, feelsLike: Boolean): Double = if (feelsLike) Feels.forHour(h) else h.temp

    /**
     * "14° Partly cloudy · 16° / 6°", for a long slot; "Feels like 12° · Partly cloudy · 16° / 6°" when the
     * figures are how warm it feels. The high and low stay measured, as on the phone.
     */
    fun nowLong(f: Forecast, fmt: Format, now: Long, feelsLike: Boolean = false): String {
        val cur = Live.current(f, now)
        val first = if (feelsLike) "Feels like ${fmt.temp(nowTemp(cur, true))} · ${Condition.label(cur.code)}"
        else "${fmt.temp(cur.temp)} ${Condition.label(cur.code)}"
        return listOfNotNull(first, highLow(f, fmt, now)).joinToString(" · ")
    }
}
