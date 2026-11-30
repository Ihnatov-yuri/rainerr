package app.rainerr.weather

import app.rainerr.weather.data.Forecast
import app.rainerr.weather.data.MetNo
import app.rainerr.weather.data.OpenMeteo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.time.ZoneId

object Fixtures {
    fun json(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.classLoader!!.getResource(name)!!.readText()) as JsonObject

    /** A full forecast built from recorded API responses, with every timestamp moved so it was fetched at [now]. */
    fun forecast(now: Long = System.currentTimeMillis() / 1000): Forecast {
        val p = OpenMeteo.parsePrimary(json("openmeteo_primary.json"))
        val zone = ZoneId.of(p.timezone)
        val cons = OpenMeteo.parseConsensus(json("openmeteo_consensus.json"))
        val met = MetNo.parse(json("metno.json"))
        val base = Forecast(
            locationId = "paris", timezone = p.timezone, fetchedAt = p.current.time * 1000, model = "Auto (best local model)",
            current = p.current, hourly = p.hourly, daily = p.daily, nowcast = p.nowcast,
            consensus = cons.copy(models = cons.models + MetNo.dailyRun(met, zone, cons.dates)),
        )
        // Shift by whole days for daily data so dates stay on local midnight, and exactly for the rest.
        val delta = now - p.current.time
        val dayDelta = Math.round(delta / 86400.0) * 86400
        return base.copy(
            fetchedAt = now * 1000,
            current = base.current.copy(time = base.current.time + delta),
            hourly = base.hourly.map { it.copy(time = it.time + delta) },
            nowcast = base.nowcast.map { it.copy(time = it.time + delta) },
            daily = base.daily.map {
                it.copy(date = it.date + dayDelta, sunrise = it.sunrise?.plus(dayDelta), sunset = it.sunset?.plus(dayDelta))
            },
            consensus = base.consensus?.copy(dates = base.consensus!!.dates.map { it + dayDelta }),
        )
    }
}
