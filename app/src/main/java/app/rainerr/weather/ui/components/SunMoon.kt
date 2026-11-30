package app.rainerr.weather.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rainerr.weather.data.Day
import app.rainerr.weather.data.Forecast
import app.rainerr.weather.domain.Astro
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Moon
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.ui.theme.TextFaint
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

private val SunCore = Color(0xFFFFC531)
private val SunWarm = Color(0xFFFFD36B)
private val MoonLit = Color(0xFFF4EED8)
private val MoonShade = Color(0xFFD9CFAF)

/** Everything the sun and moon card shows, worked out once per place, day and minute. */
private class SkyDay(
    val start: Long, val end: Long,
    /** The Sun's height every 10 minutes of the local day, degrees. */
    val sun: List<Pair<Long, Double>>,
    val rise: Long?, val set: Long?, val noon: Long, val noonAltitude: Double,
    /** Daylight today and the change since yesterday, in seconds; null in polar day or night. */
    val daylight: Long?, val daylightChange: Long?,
    /** The next sunrise or sunset from now, and which one it is. */
    val nextSun: Pair<Long, Boolean>?,
    val moon: Moon.Phase, val moonRise: Long?, val moonSet: Long?, val nextFull: Long, val nextNew: Long,
) {
    companion object {
        fun of(f: Forecast, today: Day?, lat: Double, lon: Double, zone: ZoneId, now: Long): SkyDay {
            val date = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
            val start = date.atStartOfDay(zone).toEpochSecond()
            val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond()
            val sun = (start..end step 600L).map { it to Astro.sunAltitude(it, lat, lon) }
            val high = sun.maxBy { it.second }
            val rise = today?.sunrise
            val set = today?.sunset
            val daylight = if (rise != null && set != null && set > rise) set - rise else null
            val yesterday = f.daily.firstOrNull { Instant.ofEpochSecond(it.date).atZone(zone).toLocalDate() == date.minusDays(1) }
            val before = yesterday?.let { y -> y.sunrise?.let { r -> y.sunset?.let { s -> s - r } } }
            // The coming sunrise or sunset, from today's and the next days' times.
            val nextSun = f.daily.asSequence()
                .flatMap { d -> sequenceOf(d.sunrise?.let { it to true }, d.sunset?.let { it to false }) }
                .filterNotNull().filter { it.first > now }.minByOrNull { it.first }
            val (moonRise, moonSet) = Astro.moonRiseSet(start, end, lat, lon)
            return SkyDay(
                start, end, sun, rise, set, high.first, high.second,
                daylight, if (daylight != null && before != null) daylight - before else null, nextSun,
                Moon.phase(now), moonRise, moonSet, Moon.nextFull(now), Moon.nextNew(now),
            )
        }
    }
}

/** "8 h 46 min", "45 min" */
private fun duration(seconds: Long): String {
    val min = (seconds + 30) / 60
    return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"
}

/** "3 min longer than yesterday", "about the same as yesterday" */
private fun change(seconds: Long): String {
    val min = abs(seconds) / 60
    val sec = abs(seconds) % 60
    return when {
        abs(seconds) < 30 -> "about the same as yesterday"
        min == 0L -> "$sec s ${if (seconds > 0) "longer" else "shorter"} than yesterday"
        else -> "${min} min ${if (seconds > 0) "longer" else "shorter"} than yesterday"
    }
}

/**
 * The sun and moon of the day. The Sun's real path across the local day: how high it gets, when it is up
 * and where it is now, with a countdown to the next sunrise or sunset. Under it the Moon as it looks
 * tonight, with its rise and set and the next full and new moon.
 */
@Composable
fun SunMoonCard(f: Forecast, today: Day?, lat: Double, lon: Double, fmt: Format, zone: ZoneId, now: Long = Live.nowSec()) {
    val minute = now / 60
    val sky = remember(f.fetchedAt, lat, lon, zone, minute) { SkyDay.of(f, today, lat, lon, zone, minute * 60) }
    val headline = when {
        sky.nextSun != null && sky.nextSun.first - now < 20 * 3600 ->
            (if (sky.nextSun.second) "Sunrise" else "Sunset") + " in ${duration(sky.nextSun.first - now)}"
        sky.noonAltitude < -0.83 -> "The sun stays below the horizon today"
        sky.sun.all { it.second > -0.83 } -> "The sun stays up all day"
        else -> null
    }
    val daylightLine = sky.daylight?.let { d ->
        "Daylight ${duration(d)}" + (sky.daylightChange?.let { ", ${change(it)}" } ?: "")
    }
    GlassCard("Sun and moon") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Column(Modifier.clearAndSetSemantics {
                contentDescription = listOfNotNull(
                    headline, daylightLine,
                    sky.rise?.let { "Sunrise ${fmt.clock(it, zone)}" }, sky.set?.let { "Sunset ${fmt.clock(it, zone)}" },
                ).joinToString(". ")
            }) {
                if (headline != null) Text(headline, style = MaterialTheme.typography.titleMedium, color = Color.White)
                if (daylightLine != null) {
                    Text(daylightLine, style = MaterialTheme.typography.bodyMedium, color = TextDim, modifier = Modifier.padding(top = 2.dp))
                }
                SunPath(sky, fmt, zone, now, Modifier.fillMaxWidth().padding(top = 12.dp).height(116.dp))
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp).height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            MoonRow(sky, fmt, zone, now, lat < 0)
        }
    }
}

/**
 * The Sun's height over the local day as a curve: daylight above the horizon line, the night below it
 * drawn flatter so the day keeps most of the room. A glowing disc marks where the Sun is now.
 */
@Composable
private fun SunPath(sky: SkyDay, fmt: Format, zone: ZoneId, now: Long, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val timeStyle = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    val hintStyle = TextStyle(color = TextFaint, fontSize = 11.sp)
    Canvas(modifier) {
        val w = size.width
        val labels = 34.dp.toPx()
        val top = 12.dp.toPx()
        val horizon = (size.height - labels) * 0.74f
        val dayH = horizon - top
        val nightH = size.height - labels - horizon - 2.dp.toPx()
        // One scale for most of the year, so a winter sun is visibly lower than a summer one.
        val upScale = dayH / max(48.0, sky.noonAltitude)
        val lowest = sky.sun.minOf { it.second }
        val downScale = nightH / max(20.0, -lowest)
        fun x(t: Long) = ((t - sky.start).toFloat() / (sky.end - sky.start)) * w
        fun y(alt: Double) = (if (alt >= 0) horizon - alt * upScale else horizon - alt * downScale).toFloat()

        val pts = sky.sun.map { (t, a) -> Offset(x(t), y(a)) }
        val curve = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val p0 = pts[i - 1]
                val p1 = pts[i]
                quadraticTo(p0.x, p0.y, (p0.x + p1.x) / 2, (p0.y + p1.y) / 2)
            }
            lineTo(pts.last().x, pts.last().y)
        }
        // Daylight: a warm wash under the curve, above the horizon only.
        val area = Path().apply {
            addPath(curve)
            lineTo(w, horizon)
            lineTo(0f, horizon)
            close()
        }
        clipRect(0f, 0f, w, horizon) {
            drawPath(area, Brush.verticalGradient(listOf(SunWarm.copy(alpha = 0.34f), SunWarm.copy(alpha = 0.04f)), top, horizon))
            drawPath(curve, SunWarm, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        clipRect(0f, horizon, w, size.height) {
            drawPath(curve, Color.White.copy(alpha = 0.32f), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        }
        drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, horizon), Offset(w, horizon), 1.dp.toPx())

        // Sunrise and sunset under the horizon, where the curve crosses it.
        fun mark(t: Long, rise: Boolean) {
            val cx = x(t)
            drawLine(Color.White.copy(alpha = 0.5f), Offset(cx, horizon - 4.dp.toPx()), Offset(cx, horizon + 4.dp.toPx()), 1.5.dp.toPx())
            val time = measurer.measure(fmt.clock(t, zone), timeStyle)
            val hint = measurer.measure(if (rise) "Sunrise" else "Sunset", hintStyle)
            val bw = max(time.size.width, hint.size.width)
            val left = (cx - bw / 2f).coerceIn(0f, w - bw)
            val ty = size.height - labels + 2.dp.toPx()
            drawText(time, topLeft = Offset(left + (bw - time.size.width) / 2f, ty))
            drawText(hint, topLeft = Offset(left + (bw - hint.size.width) / 2f, ty + time.size.height))
        }
        sky.rise?.takeIf { it in sky.start..sky.end }?.let { mark(it, true) }
        sky.set?.takeIf { it in sky.start..sky.end }?.let { mark(it, false) }

        // Where the Sun is now.
        if (now in sky.start..sky.end) {
            // Read from the samples, so the disc sits exactly on the drawn curve.
            val i = ((now - sky.start) / 600).toInt().coerceIn(0, sky.sun.lastIndex - 1)
            val (t0, a0) = sky.sun[i]
            val alt = a0 + (sky.sun[i + 1].second - a0) * (now - t0) / 600.0
            val p = Offset(x(now), y(alt))
            if (alt > -0.83) {
                drawCircle(Brush.radialGradient(listOf(SunWarm.copy(alpha = 0.55f), Color.Transparent), p, 22.dp.toPx()), 22.dp.toPx(), p)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3C4), SunCore), p, 8.dp.toPx()), 8.dp.toPx(), p)
            } else {
                drawCircle(Color(0xFF1B2A44), 6.dp.toPx(), p)
                drawCircle(Color.White.copy(alpha = 0.55f), 6.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
            }
        }
        // The highest point of the day, as a quiet caption over the curve.
        if (sky.noonAltitude > 3) {
            val text = measurer.measure("${sky.noonAltitude.toInt()}° at ${fmt.clock(sky.noon, zone)}", hintStyle)
            val nx = (x(sky.noon) - text.size.width / 2f).coerceIn(0f, w - text.size.width)
            val ny = (y(sky.noonAltitude) - text.size.height - 6.dp.toPx()).coerceAtLeast(0f)
            drawText(text, topLeft = Offset(nx, ny))
        }
    }
}

@Composable
private fun MoonRow(sky: SkyDay, fmt: Format, zone: ZoneId, now: Long, southern: Boolean) {
    val moon = sky.moon
    val full = Moon.isNear(now, 180.0)
    val new = Moon.isNear(now, 0.0)
    val times = listOfNotNull(
        sky.moonRise?.let { "rises ${fmt.clock(it, zone)}" },
        sky.moonSet?.let { "sets ${fmt.clock(it, zone)}" },
    ).sortedBy { if (it.startsWith("rises")) sky.moonRise else sky.moonSet }
    val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate().toEpochDay()
    fun day(t: Long): String {
        val d = Instant.ofEpochSecond(t).atZone(zone).toLocalDate().toEpochDay()
        return when (d - today) {
            0L -> "today"
            1L -> "tomorrow"
            else -> "${fmt.weekdayShort(t, zone)} ${fmt.dayMonth(t, zone)}"
        }
    }
    val events = listOf(sky.nextFull to "Full moon", sky.nextNew to "New moon").sortedBy { it.first }
        .filterNot { (_, name) -> (name == "Full moon" && full) || (name == "New moon" && new) }
        .joinToString("  ·  ") { (t, name) -> "$name ${day(t)}" }
    val lit = "${moon.illumination}% lit"
    val summary = listOf(lit, times.joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { null })
        .filterNotNull().joinToString("  ·  ")
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "Moon: ${moon.name}, $summary. $events"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MoonDisc(moon.elongation, southern, Modifier.size(60.dp))
        Column(Modifier.weight(1f)) {
            Text(moon.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = TextDim, modifier = Modifier.padding(top = 2.dp))
            if (events.isNotEmpty()) {
                Text(events, style = MaterialTheme.typography.bodySmall, color = TextFaint, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/**
 * The Moon as it looks tonight. The lit part is drawn from the phase: from the right while it waxes and
 * the left while it wanes, mirrored south of the equator, where the Moon is seen the other way up. The
 * dark part keeps a faint earthshine, and a few soft maria give the disc a surface.
 */
@Composable
fun MoonDisc(elongation: Double, southern: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2 * 0.86f
        val c = Offset(size.width / 2, size.height / 2)
        val lit = ((1 - cos(Math.toRadians(elongation))) / 2).toFloat()
        // A halo that grows with the lit share.
        drawCircle(Brush.radialGradient(listOf(MoonLit.copy(alpha = 0.22f * lit), Color.Transparent), c, r * 1.16f / 0.86f), r * 1.16f / 0.86f, c)
        // Earthshine on the dark side.
        drawCircle(Color(0xFF2B3850), r, c)
        drawCircle(Color.White.copy(alpha = 0.10f), r, c, style = Stroke(1.dp.toPx()))
        val k = cos(Math.toRadians(elongation)).toFloat() // 1 at new moon, -1 at full moon
        val litPath = Path().apply {
            val box = Rect(c.x - r, c.y - r, c.x + r, c.y + r)
            val ell = Rect(c.x - r * abs(k), c.y - r, c.x + r * abs(k), c.y + r)
            arcTo(box, -90f, 180f, true)
            arcTo(ell, 90f, if (k > 0) -180f else 180f, false)
            close()
        }
        val fromLeft = (elongation >= 180) != southern
        withTransform({ if (fromLeft) scale(-1f, 1f, c) }) {
            clipPath(litPath) {
                drawCircle(Brush.radialGradient(listOf(MoonLit, MoonShade), Offset(c.x + r * 0.3f, c.y - r * 0.3f), r * 1.5f), r, c)
            }
        }
        // Maria, faint enough to read as the Moon's surface rather than as marks.
        maria(c, r, southern)
    }
}

private fun DrawScope.maria(c: Offset, r: Float, southern: Boolean) {
    val flip = if (southern) -1f else 1f
    // Roughly where the large dark plains lie on the near side: a few broad, soft patches.
    val spots = listOf(Triple(-0.22f, -0.22f, 0.42f), Triple(0.22f, -0.12f, 0.34f), Triple(-0.02f, 0.32f, 0.26f))
    for ((dx, dy, rr) in spots) {
        val p = Offset(c.x + dx * r * flip, c.y + dy * r * flip)
        drawCircle(Brush.radialGradient(listOf(Color(0x1E5C5848), Color(0x005C5848)), p, r * rr), r * rr, p)
    }
}
