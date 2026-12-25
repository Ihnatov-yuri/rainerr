package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.ForecastModel
import app.rainerr.weather.data.KnmiRadar
import app.rainerr.weather.data.NowcastPoint
import app.rainerr.weather.data.choiceFor
import app.rainerr.weather.data.MetNo
import app.rainerr.weather.data.OpenMeteo
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.data.WindUnit
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.Live
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.domain.Sky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class ParsingTest {
    @Test
    fun autoPicksTheRegionalModel() {
        fun id(lat: Double, lon: Double) = ForecastModel.AUTO.choiceFor(lat, lon).apiId
        assertEquals("knmi_seamless", id(52.13, 5.03))      // Maarssen
        assertEquals("knmi_seamless", id(50.85, 4.35))      // Brussels
        assertEquals("ukmo_seamless", id(51.51, -0.13))     // London
        assertEquals("meteofrance_seamless", id(48.86, 2.35)) // Paris
        assertEquals("best_match", id(36.75, -3.86))        // La Herradura
        assertEquals("best_match", id(28.1, -15.43))        // Las Palmas
        // KNMI has hourly steps only: the next three hours come from the best match.
        assertEquals("best_match", ForecastModel.AUTO.choiceFor(52.13, 5.03).nowcastFrom)
        assertEquals("meteofrance_seamless", id(41.92, 8.74)) // Ajaccio
        assertEquals("meteofrance_seamless", id(50.72, 1.61)) // Boulogne-sur-Mer
        assertEquals("ukmo_seamless", id(50.85, 0.57))      // Hastings
        assertEquals("best_match", id(45.46, 9.19))         // Milan
        assertEquals("best_match", id(50.11, 8.68))         // Frankfurt
        // A model chosen in Settings is used everywhere.
        assertEquals("icon_seamless", ForecastModel.ICON.choiceFor(52.13, 5.03).apiId)
    }

    @Test
    fun readsKnmiRadarNowcastIntoQuarterHours() {
        // As the map service answers for a forecast: per run, the 5-minute values by time. Newest run wins.
        val root = kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"name":"precipitation_nowcast","units":"mm","dims":["reference_time","time"],"data":{
                 "2026-12-24T20:10:00Z":{"2026-12-24T20:15:00Z":"9.0"},
                 "2026-12-24T20:15:00Z":{"2026-12-24T20:20:00Z":"0.0","2026-12-24T20:25:00Z":"0.1","2026-12-24T20:30:00Z":"0.2",
                   "2026-12-24T20:35:00Z":"0.3","2026-12-24T20:40:00Z":"0.0","2026-12-24T20:45:00Z":"0.0","2026-12-24T20:50:00Z":"1.0"}}}]"""
        )
        val five = KnmiRadar.parse(root)
        assertEquals(7, five.size)
        val steps = KnmiRadar.steps(five)
        // Quarter hours ending 20:30 and 20:45; the one ending 21:00 is not whole yet.
        assertEquals(listOf(1798144200L, 1798145100L), steps.map { it.time })
        assertEquals(0.3, steps[0].precip, 1e-9)
        assertEquals(0.3, steps[1].precip, 1e-9)
        // The model keeps the quarter before the radar's first and every one the radar lacks.
        val model = listOf(NowcastPoint(1798143300L, 1.0), NowcastPoint(1798144200L, 5.0), NowcastPoint(1798146000L, 2.0))
        val merged = KnmiRadar.merge(model, steps).map { it.precip }
        listOf(1.0, 0.3, 0.3, 2.0).forEachIndexed { i, v -> assertEquals(v, merged[i], 1e-9) }
        assertEquals(4, merged.size)
        // A rate per hour is turned into five-minute amounts.
        val rate = KnmiRadar.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"units":"mm/h","data":{"2026-12-24T20:20:00Z":"1.2"}}]"""))
        assertEquals(0.1, rate.single().second, 1e-9)
        assertTrue(KnmiRadar.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"data":{"2026-12-24T20:20:00Z":"NaN"}}]""")).isEmpty())
        // A gap inside the radar's span takes the radar's neighbours, not the model.
        val gappy = listOf(NowcastPoint(1798144200L, 0.0), NowcastPoint(1798146000L, 0.4))
        val withModel = listOf(NowcastPoint(1798145100L, 3.0))
        assertEquals(listOf(0.0, 0.2, 0.4), KnmiRadar.merge(withModel, gappy).map { it.precip })
        // Units it does not know make the answer unusable.
        assertTrue(KnmiRadar.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"units":"kg/m2/s","data":{"2026-12-24T20:20:00Z":"0.0005"}}]""")).isEmpty())
        // A value that cannot be five minutes of rain makes the answer unusable.
        assertTrue(KnmiRadar.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"data":{"2026-12-24T20:20:00Z":"-1"}}]""")).isEmpty())
    }

    @Test
    fun mergesTwoModelsFirstOneFirst() {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"timezone":"Europe/Amsterdam","hourly_units":{"time":"unixtime"},
               "current":{"time":1,"temperature_2m_knmi_seamless":5.0,"temperature_2m_best_match":6.0,"uv_index_knmi_seamless":null,"uv_index_best_match":1.0},
               "hourly":{"time":[1,2,3],"temperature_2m_knmi_seamless":[1.0,2.0,null],"temperature_2m_best_match":[9.0,9.0,3.0],
                         "precipitation_probability_best_match":[10,20,30]},
               "minutely_15":{"time":[1,2],"precipitation_knmi_seamless":[0.0,0.0],"precipitation_best_match":[0.4,0.6]}}"""
        ) as kotlinx.serialization.json.JsonObject
        val m = OpenMeteo.mergeModels(root, "knmi_seamless", "best_match", nowcastFirst = "best_match")
        val c = m["current"] as kotlinx.serialization.json.JsonObject
        assertEquals("5.0", c["temperature_2m"].toString())
        assertEquals("1.0", c["uv_index"].toString())
        val h = m["hourly"] as kotlinx.serialization.json.JsonObject
        assertEquals("[1.0,2.0,3.0]", h["temperature_2m"].toString())
        assertEquals("[10,20,30]", h["precipitation_probability"].toString())
        assertEquals("[1,2,3]", h["time"].toString())
        val q = m["minutely_15"] as kotlinx.serialization.json.JsonObject
        assertEquals("[0.4,0.6]", q["precipitation"].toString())
    }

    @Test
    fun parsesOpenMeteoPrimary() {
        val p = OpenMeteo.parsePrimary(Fixtures.json("openmeteo_primary.json"))
        assertEquals("Europe/Paris", p.timezone)
        assertEquals(48, p.hourly.size)
        assertTrue(p.daily.size >= 10)
        assertEquals(12, p.nowcast.size)
        assertTrue(p.daily.all { it.max >= it.min })
        assertNotNull(p.daily.first().sunrise)
    }

    @Test
    fun hourlyPrecipitationBelongsToTheHourThatFollowsItsSlot() {
        // Open-Meteo stamps an hour's amount at its end: the amount shown for 14:00 is the one stamped 15:00.
        val root = Fixtures.json("openmeteo_primary.json")
        val raw = (root["hourly"] as kotlinx.serialization.json.JsonObject)["precipitation"] as kotlinx.serialization.json.JsonArray
        val p = OpenMeteo.parsePrimary(root)
        for (i in 0 until p.hourly.size - 1) {
            assertEquals(raw[i + 1].toString().toDoubleOrNull(), p.hourly[i].precip)
        }
    }

    @Test
    fun dailyDatesStayOnTheirOwnDayAcrossAClockChange() {
        // Sydney, asked while on summer time (+11 h): the API steps by 24 h at that one offset, so the
        // days after the clocks go back on 5 April 2026 arrive stamped 23:00 of the day before.
        val root = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"utc_offset_seconds":39600,"timezone":"Australia/Sydney","daily":{"time":[1775307600,1775394000,1775480400],
               "temperature_2m_max_ecmwf_ifs":[20,21,22]}}"""
        ) as kotlinx.serialization.json.JsonObject
        val zone = ZoneId.of("Australia/Sydney")
        val dates = OpenMeteo.parseConsensus(root).dates.map { java.time.Instant.ofEpochSecond(it).atZone(zone) }
        assertEquals(listOf(5, 6, 7), dates.map { it.dayOfMonth })
        assertTrue(dates.all { it.hour == 0 })
    }

    @Test
    fun parsesConsensusModels() {
        val c = OpenMeteo.parseConsensus(Fixtures.json("openmeteo_consensus.json"))
        assertEquals(7, c.dates.size)
        assertTrue("expected most models, got ${c.models.map { it.id }}", c.models.size >= 5)
        assertTrue(c.models.all { it.highs.size == c.dates.size })
    }

    @Test
    fun parsesMetNoAndAggregatesDaily() {
        val pts = MetNo.parse(Fixtures.json("metno.json"))
        assertTrue(pts.size > 50)
        val c = OpenMeteo.parseConsensus(Fixtures.json("openmeteo_consensus.json"))
        val run = MetNo.dailyRun(pts, ZoneId.of("Europe/Paris"), c.dates)
        assertEquals(c.dates.size, run.highs.size)
        assertTrue(run.highs.drop(1).take(4).all { it != null })
        // "Now" is the start of the stored forecast, so the test does not expire as the fixture ages.
        val fallback = MetNo.toForecast("x", pts, ZoneId.of("Europe/Paris"), now = pts.first().time)
        assertTrue(fallback.usedFallback)
        assertTrue(fallback.daily.size >= 7)
    }

    @Test
    fun metNoFallbackDaysKeepWindDirectionSunTimesAndEveryHour() {
        val pts = MetNo.parse(Fixtures.json("metno.json"))
        val zone = ZoneId.of("Europe/Paris")
        val f = MetNo.toForecast("x", pts, zone, now = pts.first().time, lat = 48.85, lon = 2.35)
        // Every hourly step is kept, not only the first 48, so the third day still gets its chart.
        assertEquals(pts.count { it.symbol1h != null }, f.hourly.size)
        assertTrue(f.daily.all { it.windDir != null })
        for (d in f.daily) {
            val rise = d.sunrise ?: error("no sunrise on ${d.date}")
            val set = d.sunset ?: error("no sunset on ${d.date}")
            // Paris in late November and early December: up at about 08:15, down at about 16:55.
            val r = java.time.Instant.ofEpochSecond(rise).atZone(zone).toLocalTime()
            val s = java.time.Instant.ofEpochSecond(set).atZone(zone).toLocalTime()
            assertTrue("sunrise $r", r.hour == 8)
            assertTrue("sunset $s", s.hour == 16 || (s.hour == 17 && s.minute < 10))
        }
    }

    @Test
    fun dominantWindDirectionIsWeightedBySpeed() {
        fun p(dir: Double, ms: Double) = MetNo.Point(0, 0.0, null, null, ms, dir, null, null, null, null, null, null, null)
        // Across north: 350° and 10° average to 0°, not 180°.
        assertEquals(0, MetNo.dominantDirection(listOf(p(350.0, 5.0), p(10.0, 5.0))))
        // A strong westerly outweighs a light easterly.
        assertEquals(270, MetNo.dominantDirection(listOf(p(270.0, 10.0), p(90.0, 2.0))))
        assertEquals(null, MetNo.dominantDirection(listOf(p(90.0, 0.0))))
    }

    @Test
    fun mapsMetNoSymbols() {
        assertEquals(0, MetNo.symbolToWmo("clearsky_day"))
        assertEquals(80, MetNo.symbolToWmo("lightrainshowers_night"))
        assertEquals(95, MetNo.symbolToWmo("rainandthunder"))
        assertEquals(95, MetNo.symbolToWmo("heavyrainshowersandthunder_day"))
        assertEquals(85, MetNo.symbolToWmo("lightsnowshowers_polartwilight"))
        assertEquals(66, MetNo.symbolToWmo("lightsleet"))
        assertEquals(Sky.SNOW, Condition.sky(MetNo.symbolToWmo("heavysnow")))
    }

    @Test
    fun moonPhases() {
        // Known full moon 2024-01-25 17:54 UTC and new moon 2024-02-09 22:59 UTC.
        assertEquals("Full moon", app.rainerr.weather.domain.Moon.phase(1706205240L).name)
        assertEquals("New moon", app.rainerr.weather.domain.Moon.phase(1707519540L).name)
        assertTrue(app.rainerr.weather.domain.Moon.phase(1706205240L).illumination >= 98)
    }

    @Test
    fun formatsUnits() {
        val f = Format(AppSettings(tempUnit = TempUnit.FAHRENHEIT, windUnit = WindUnit.MS), is24h = true)
        assertEquals("32°", f.temp(0.0))
        assertEquals("72°", f.temp(22.2))
        assertEquals("10 m/s", f.wind(36.0))
        assertEquals("N", Format.compass(359))
        assertEquals("SW", Format.compass(225))
    }

    @Test
    fun liveViewsFollowTheClock() {
        val now = 2_000_000_000L
        val f = Fixtures.forecast(now)
        assertEquals(f.current.temp, Live.current(f, now).temp, 0.0)
        // Three hours later the current conditions come from the matching hourly slot.
        val later = now + 3 * 3600
        val slot = f.hourly.last { it.time <= later }
        assertEquals(slot.temp, Live.current(f, later).temp, 0.0)
        assertTrue(Live.upcomingHours(f, later).first().time <= later)
        assertNotNull(Live.today(f, now))
    }

    @Test
    fun widgetsAreRedrawnWhenTheirFiguresChange() {
        val now = 2_000_000_000L
        val f = Fixtures.forecast(now)
        val zone = Live.zone(f)
        val dry = f.copy(nowcast = f.nowcast.map { it.copy(precip = 0.0) })
        // Dry: at the next full hour of the place, sooner only while the fetched reading is still trusted.
        val nextHour = java.time.Instant.ofEpochSecond(now).atZone(zone)
            .truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1).toEpochSecond()
        assertEquals(minOf(nextHour, f.current.time + 45 * 60), Live.nextChange(dry, now))
        // An hour on, the reading has expired: only the next hour is left.
        val later = now + 3600
        val nextAfter = java.time.Instant.ofEpochSecond(later).atZone(zone)
            .truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1).toEpochSecond()
        assertEquals(nextAfter, Live.nextChange(dry, later))
        assertTrue(Live.nextChange(dry, later) > later)
        // A rain countdown on show moves in 5-minute steps.
        val wet = f.copy(nowcast = f.nowcast.map { it.copy(precip = 0.5) })
        val t = f.nowcast.first().time - 60
        val hourAfterT = java.time.Instant.ofEpochSecond(t).atZone(zone)
            .truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1).toEpochSecond()
        val expected = listOfNotNull(t + 5 * 60, hourAfterT, (f.current.time + 45 * 60).takeIf { it > t }).min()
        assertEquals(expected, Live.nextChange(wet, t))
    }

    @Test
    fun nowcastDescribesUpcomingRain() {
        val now = 2_000_000_000L
        val f = Fixtures.forecast(now)
        val s = Live.nowcastSummary(f, now)
        if (f.nowcast.any { it.precip >= 0.1 }) assertNotNull(s)
        val dry = f.copy(nowcast = f.nowcast.map { it.copy(precip = 0.0) })
        assertEquals(null, Live.nowcastSummary(dry, now))
        val wetLater = f.copy(
            current = f.current.copy(code = 3, precip = 0.0),
            nowcast = f.nowcast.mapIndexed { i, p -> p.copy(precip = if (i >= 4) 0.5 else 0.0) },
        )
        assertTrue(Live.nowcastSummary(wetLater, f.nowcast.first().time)!!.contains("starting in about 45 min"))
        // Already raining with a short dry gap ahead: a pause, not a start.
        val pause = wetLater.copy(current = f.current.copy(code = 61, precip = 0.3))
        assertTrue(Live.nowcastSummary(pause, f.nowcast.first().time)!!.contains("picking up again in about 45 min"))
    }

    @Test
    fun formatsNegativeTemperaturesAndSmallAmounts() {
        // The decimal separator follows the locale; the expectations below are written for English.
        val f = Format(AppSettings(), is24h = true, locale = java.util.Locale.US)
        assertEquals("\u22123°", f.temp(-3.2))
        assertEquals("0°", f.temp(-0.4))
        assertEquals("0 mm", f.precip(0.0))
        assertEquals("0.4 mm", f.precip(0.4))
        assertEquals("12 mm", f.precip(12.3))
    }

    @Test
    fun dayMonthFollowsTheLocaleOrder() {
        // 26 Nov 2026, noon UTC
        val t = java.time.LocalDate.of(2026, 11, 26).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() + 43_200
        val utc = java.time.ZoneOffset.UTC
        assertEquals("Nov 26", Format(AppSettings(), true, java.util.Locale.US).dayMonth(t, utc))
        assertEquals("26 Nov", Format(AppSettings(), true, java.util.Locale.UK).dayMonth(t, utc))
        assertEquals("26 Nov", Format(AppSettings(), true, java.util.Locale.GERMANY).dayMonth(t, utc))
    }

    @Test
    fun defaultUnitsFollowTheRegion() {
        assertEquals(TempUnit.FAHRENHEIT, app.rainerr.weather.data.defaultSettings(java.util.Locale.US).tempUnit)
        assertEquals(WindUnit.MPH, app.rainerr.weather.data.defaultSettings(java.util.Locale.UK).windUnit)
        assertEquals(TempUnit.CELSIUS, app.rainerr.weather.data.defaultSettings(java.util.Locale.UK).tempUnit)
        assertEquals(AppSettings(), app.rainerr.weather.data.defaultSettings(java.util.Locale.GERMANY))
    }

    @Test
    fun ridingOutlook() {
        val R = app.rainerr.weather.domain.Riding
        val day = app.rainerr.weather.data.Day(date = 0, code = 1, max = 21.0, min = 11.0, precipSum = 0.0, precipProb = 5, windMax = 14.0)
        assertEquals(Riding.Level.GOOD, R.day(day, app.rainerr.weather.data.RidingLimits()).level)
        assertEquals(Riding.Level.FAIR, R.day(day.copy(max = 9.0), app.rainerr.weather.data.RidingLimits()).level)
        // Your thresholds: 12 to 26 °C and up to 0.2 mm are good, fog is bad.
        assertEquals(Riding.Level.GOOD, R.day(day.copy(max = 12.0), app.rainerr.weather.data.RidingLimits()).level)
        assertEquals(Riding.Level.GOOD, R.day(day.copy(max = 26.0, precipSum = 0.2, precipProb = 70), app.rainerr.weather.data.RidingLimits()).level)
        assertEquals(listOf("hot"), R.day(day.copy(max = 27.0), app.rainerr.weather.data.RidingLimits()).reasons)
        assertEquals(listOf("light rain", "windy"), R.day(day.copy(precipSum = 0.5, windMax = 38.0), app.rainerr.weather.data.RidingLimits()).reasons)
        assertEquals(Riding.Level.POOR, R.day(day.copy(code = 45), app.rainerr.weather.data.RidingLimits()).level)
        assertEquals(Riding.Level.POOR, R.day(day.copy(precipSum = 4.0), app.rainerr.weather.data.RidingLimits()).level)
        assertEquals(Riding.Level.POOR, R.day(day.copy(code = 73), app.rainerr.weather.data.RidingLimits()).level)
        assertEquals(Riding.Level.POOR, R.day(day.copy(max = 3.0), app.rainerr.weather.data.RidingLimits()).level)

        fun hour(i: Int, temp: Double = 18.0, precip: Double = 0.0, isDay: Boolean = true) =
            app.rainerr.weather.data.Hour(time = i * 3600L, temp = temp, code = 2, isDay = isDay, precip = precip, precipProb = 0, windSpeed = 10.0)
        // Good 1..2, rain at 3, good 4..7, night from 8: the longer run wins and ends after its last hour.
        val hours = listOf(hour(1), hour(2), hour(3, precip = 0.6), hour(4), hour(5), hour(6), hour(7), hour(8, isDay = false))
        assertEquals(4 * 3600L to 8 * 3600L, R.bestWindow(hours, app.rainerr.weather.data.RidingLimits()))
        assertEquals(null, R.bestWindow(hours.map { it.copy(temp = 4.0) }, app.rainerr.weather.data.RidingLimits()))
    }

    @Test
    fun metNoPrecipitationDoesNotDropHoursAtTheSixHourSwitch() {
        fun p(t: Long, p1: Double?, p6: Double?) =
            MetNo.Point(t, 5.0, null, null, null, null, null, null, null, null, p1, null, p6)
        val h = 3600L
        // Hourly until 12:00, then 6-hourly: the 12:00 point's 6 h amount covers 12:00 to 18:00.
        val pts = listOf(p(10 * h, 1.0, 9.0), p(11 * h, 1.0, 9.0), p(12 * h, 1.0, 6.0), p(18 * h, null, 3.0))
        assertEquals(listOf(1.0, 1.0, 6.0, 3.0), MetNo.intervalPrecip(pts))
    }
}
