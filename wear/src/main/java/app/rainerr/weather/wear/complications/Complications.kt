package app.rainerr.weather.wear.complications

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.wear.MainActivity
import app.rainerr.weather.wear.WatchData
import app.rainerr.weather.wear.WatchText
import app.rainerr.weather.wear.format
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Shared by the complications: the stored forecast, a tap that opens the app, and the weather icon. */
abstract class RainerrComplication : SuspendingComplicationDataSourceService() {
    protected fun text(s: String): ComplicationText = PlainComplicationText.Builder(s).build()

    protected val openApp: PendingIntent by lazy {
        PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** The colour icon where the face shows colour, and the same shape tinted where it does not. */
    protected fun icon(res: Int) = Icon.createWithResource(this, res)
    protected fun mono(res: Int) = MonochromaticImage.Builder(icon(res)).build()
    protected fun small(res: Int) = SmallImage.Builder(icon(res), SmallImageType.ICON).build()

    final override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val p = WatchData.current(this) ?: return NoDataComplicationData()
        return build(request.complicationType, p, format(p.settings), WatchData.nowSec()) ?: NoDataComplicationData()
    }

    abstract fun build(type: ComplicationType, p: WatchPayload, fmt: Format, now: Long): ComplicationData?
}

/**
 * Temperature and sky now; in a long slot also the condition and today's high and low. With "Feels like on
 * widgets" on, the temperature is how warm it feels, as on the phone's widgets.
 */
class NowComplication : RainerrComplication() {
    override fun build(type: ComplicationType, p: WatchPayload, fmt: Format, now: Long): ComplicationData? {
        val f = p.forecast
        val cur = Live.current(f, now)
        val feelsLike = p.settings.widgetFeelsLike
        val temp = fmt.temp(WatchText.nowTemp(cur, feelsLike))
        val res = Condition.icon(cur.code, cur.isDay)
        val desc = text("${if (feelsLike) "Feels like $temp" else temp}, ${Condition.label(cur.code)} in ${p.location.name}")
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(temp), desc)
                .setMonochromaticImage(mono(res)).setSmallImage(small(res)).setTapAction(openApp).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(WatchText.nowLong(f, fmt, now, feelsLike)), desc)
                .setTitle(text(p.location.name)).setMonochromaticImage(mono(res)).setSmallImage(small(res))
                .setTapAction(openApp).build()
            else -> null
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val res = Condition.icon(2, true)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text("14°"), text("Weather now"))
                .setMonochromaticImage(mono(res)).setSmallImage(small(res)).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text("14° Partly cloudy · 16° / 8°"), text("Weather now"))
                .setTitle(text("Your place")).setMonochromaticImage(mono(res)).setSmallImage(small(res)).build()
            else -> null
        }
    }
}

/**
 * Rain in the next hours. When the nowcast knows the minute rain starts or stops, the face counts down to it
 * on its own ("Rain 20m"); otherwise the hour rain is expected, or "Dry".
 */
class RainComplication : RainerrComplication() {
    override fun build(type: ComplicationType, p: WatchPayload, fmt: Format, now: Long): ComplicationData? {
        val f = p.forecast
        val r = WatchText.rain(f, fmt, now)
        val res = if (r.wet) Condition.icon(61, true) else Condition.icon(0, Live.current(f, now).isDay)
        val body: ComplicationText = r.countdownTo?.let { at ->
            TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.SHORT_SINGLE_UNIT, CountDownTimeReference(Instant.ofEpochSecond(at)))
                .setMinimumTimeUnit(TimeUnit.MINUTES).build()
        } ?: text(r.text)
        val desc = text(WatchText.rainSentence(f, fmt, now))
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(body, desc).setTitle(text(r.title))
                .setMonochromaticImage(mono(res)).setTapAction(openApp).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(WatchText.rainSentence(f, fmt, now)), desc)
                .setMonochromaticImage(mono(res)).setTapAction(openApp).build()
            else -> null
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val res = Condition.icon(61, true)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text("20m"), text("Rain"))
                .setTitle(text("Rain")).setMonochromaticImage(mono(res)).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text("Rain starting in about 20 min"), text("Rain"))
                .setMonochromaticImage(mono(res)).build()
            else -> null
        }
    }
}

/** Today's high and low; as a ranged value, where the temperature now sits between them. */
class HighLowComplication : RainerrComplication() {
    override fun build(type: ComplicationType, p: WatchPayload, fmt: Format, now: Long): ComplicationData? {
        val f = p.forecast
        val today = Live.today(f, now) ?: return null
        val cur = Live.current(f, now)
        val desc = text("Today ${fmt.temp(today.max)} high, ${fmt.temp(today.min)} low, ${fmt.temp(cur.temp)} now")
        return when (type) {
            ComplicationType.RANGED_VALUE -> {
                val lo = fmt.tempValue(today.min).toFloat()
                val hi = fmt.tempValue(today.max).toFloat().coerceAtLeast(lo + 1)
                val value = fmt.tempValue(cur.temp).toFloat().coerceIn(lo, hi)
                RangedValueComplicationData.Builder(value, lo, hi, desc)
                    .setText(text(fmt.temp(cur.temp))).setTitle(text(fmt.temp(today.max)))
                    .setTapAction(openApp).build()
            }
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(fmt.temp(today.max)), desc)
                .setTitle(text(fmt.temp(today.min))).setTapAction(openApp).build()
            else -> null
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(12f, 6f, 16f, text("High and low"))
            .setText(text("12°")).setTitle(text("16°")).build()
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text("16°"), text("High and low"))
            .setTitle(text("6°")).build()
        else -> null
    }
}
