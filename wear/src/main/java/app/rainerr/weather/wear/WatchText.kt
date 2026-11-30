package app.rainerr.weather.wear

import app.rainerr.weather.data.Forecast
import app.rainerr.weather.domain.Condition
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

    /** "Partly cloudy · 14° / 6°", for a long slot. */
    fun nowLong(f: Forecast, fmt: Format, now: Long): String {
        val cur = Live.current(f, now)
        return listOfNotNull("${fmt.temp(cur.temp)} ${Condition.label(cur.code)}", highLow(f, fmt, now)).joinToString(" · ")
    }
}
