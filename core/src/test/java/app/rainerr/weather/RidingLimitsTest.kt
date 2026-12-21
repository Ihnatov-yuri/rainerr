package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Day
import app.rainerr.weather.data.Hour
import app.rainerr.weather.data.PrecipUnit
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.data.SavedLocation
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.data.WindUnit
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Format
import app.rainerr.weather.domain.RidePlanner
import app.rainerr.weather.domain.RidePlanner.Step
import app.rainerr.weather.domain.Riding
import app.rainerr.weather.domain.Riding.Level
import app.rainerr.weather.domain.Sky
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RidingLimitsTest {
    private val defaults = RidingLimits()

    // ---- The defaults are the old fixed rules ------------------------------------------------------

    @Test
    fun defaultsAreTheOldFixedValues() {
        assertEquals(12.0, defaults.coolestC, 0.0)
        assertEquals(26.0, defaults.warmestC, 0.0)
        assertEquals(0.2, defaults.rainMm, 0.0)
        assertEquals(30.0, defaults.windyKmh, 0.0)
        assertEquals(55.0, defaults.gustyKmh, 0.0)
        assertTrue(defaults.darkCounts)
        assertEquals(1.0, defaults.rainPoorMm, 0.0)
        assertEquals(50.0, defaults.stormyKmh, 0.0)
        assertEquals(75.0, defaults.gustPoorKmh, 0.0)
        // Each default is one of the options Settings offers, so it shows as picked.
        assertTrue(defaults.coolestC in RidingLimits.COOLEST_C)
        assertTrue(defaults.warmestC in RidingLimits.WARMEST_C)
        assertTrue(defaults.rainMm in RidingLimits.RAIN_MM)
        assertTrue(defaults.windyKmh in RidingLimits.WINDY_KMH)
        assertTrue(defaults.gustyKmh in RidingLimits.GUSTY_KMH)
    }

    // ---- Rain at night does not spoil a riding day ----------------------------------------------------

    /** A mild, calm day: 24 hours, daylight from 08:00 to 17:00, with [rain] mm in each listed hour. */
    private fun dayWithRain(rain: Map<Int, Double>, code: (Int) -> Int = { h -> if (h in rain) 61 else 1 }): Day {
        val hours = (0 until 24).map { h ->
            Hour(time = h * 3600L, temp = 18.0, code = code(h), isDay = h in 8..16, precip = rain[h] ?: 0.0, windSpeed = 10.0)
        }
        val d = Day(date = 0, code = 61, max = 20.0, min = 12.0, precipSum = hours.sumOf { it.precip ?: 0.0 }, windMax = 15.0)
        return Riding.withRidingHours(d, hours)
    }

    @Test
    fun rainOnlyAtNightLeavesAGoodRidingDay() {
        // 6 mm between 01:00 and 05:00, dry all the riding hours: good, where the whole day's 6 mm made it poor.
        val night = dayWithRain((1..5).associateWith { 1.2 })
        assertEquals(0.0, night.rideRain!!, 1e-9)
        assertEquals(Level.GOOD, Riding.day(night, defaults).level)
        // Rain in daylight still counts as before.
        val afternoon = dayWithRain((13..15).associateWith { 1.0 })
        assertEquals(Level.POOR, Riding.day(afternoon, defaults).level)
        assertEquals(listOf("rain"), Riding.day(afternoon, defaults).reasons)
        // A rider who also rides in the dark keeps the whole day's rain.
        assertEquals(Level.POOR, Riding.day(night, defaults.copy(darkCounts = false)).level)
    }

    @Test
    fun theRidingHoursRunFromAnHourBeforeSunriseToTwoAfterSunset() {
        // Sunrise 08:15 and sunset 16:55: the riding hours are 07:15 to 18:55.
        fun at(hour: Int, sunTimes: Boolean = true): Day {
            val hours = (0 until 24).map { h ->
                Hour(time = h * 3600L, temp = 18.0, code = 1, isDay = h in 8..16, precip = if (h == hour) 2.0 else 0.0, windSpeed = 10.0)
            }
            val d = Day(date = 0, code = 61, max = 20.0, min = 12.0, precipSum = 2.0, windMax = 15.0)
                .let { if (sunTimes) it.copy(sunrise = 8 * 3600L + 15 * 60, sunset = 16 * 3600L + 55 * 60) else it }
            return Riding.withRidingHours(d, hours)
        }
        assertEquals(Level.POOR, Riding.day(at(7), defaults).level) // the hour before sunrise
        assertEquals(Level.POOR, Riding.day(at(18), defaults).level) // the ride home after sunset
        assertEquals(Level.GOOD, Riding.day(at(6), defaults).level)
        assertEquals(Level.GOOD, Riding.day(at(19), defaults).level)
        // Without sun times, the daylight hours of the data (08:00 to 17:00) stand in for them.
        assertEquals(Level.POOR, Riding.day(at(7, sunTimes = false), defaults).level)
        assertEquals(Level.POOR, Riding.day(at(18, sunTimes = false), defaults).level)
        assertEquals(Level.GOOD, Riding.day(at(20, sunTimes = false), defaults).level)
    }

    @Test
    fun twilightStretchesTheBestRidingHoursWhenSwitchedOn() {
        // A good day in every way, with daylight from 08:00 to 17:00 (the hours starting 08:00 to 16:00).
        val hours = (0 until 24).map { h -> Hour(time = h * 3600L, temp = 18.0, code = 1, isDay = h in 8..16, precip = 0.0, windSpeed = 10.0) }
        assertEquals(8 * 3600L to 17 * 3600L, Riding.bestWindow(hours, defaults))
        // Twilight: from 07:00, an hour before the first daylight, to 19:00, two hours after the last.
        assertEquals(7 * 3600L to 19 * 3600L, Riding.bestWindow(hours, defaults.copy(twilight = true)))
        // It changes nothing for a rider who rides in the dark anyway.
        assertEquals(0L to 24 * 3600L, Riding.bestWindow(hours, defaults.copy(darkCounts = false, twilight = true)))
        assertFalse(RidingLimits().twilight)
    }

    @Test
    fun thunderAtNightLeavesAGoodRidingDay() {
        val stormyNight = dayWithRain(mapOf(2 to 3.0)) { h -> if (h == 2) 95 else 1 }.copy(code = 95)
        assertEquals(Level.GOOD, Riding.day(stormyNight, defaults).level)
        assertEquals(Level.POOR, Riding.day(stormyNight, defaults.copy(darkCounts = false)).level)
    }

    @Test
    fun aDayWithoutItsHoursIsJudgedWhole() {
        // Beyond the hourly data: nothing is known about when it rains, so all of it counts.
        val d = Day(date = 0, code = 61, max = 20.0, min = 12.0, precipSum = 6.0, windMax = 15.0)
        val partial = (0 until 10).map { h -> Hour(time = h * 3600L, temp = 18.0, code = 1, isDay = h >= 8, precip = 0.0) }
        assertEquals(d, Riding.withRidingHours(d, partial))
        assertEquals(Level.POOR, Riding.day(d, defaults).level)
    }

    @Test
    fun defaultDaysGetExactlyTheOldVerdicts() {
        val codes = listOf(0, 2, 45, 61, 66, 73, 95)
        val temps = listOf(-2.0, 3.0, 4.9, 5.0, 8.0, 11.9, 12.0, 19.0, 26.0, 26.1, 31.0)
        val amounts = listOf(null, 0.0, 0.1, 0.2, 0.21, 0.5, 0.99, 1.0, 4.0)
        val winds = listOf(null, 0.0, 29.9, 30.0, 49.9, 50.0, 70.0)
        var n = 0
        for (code in codes) for (max in temps) for (amount in amounts) for (wind in winds) {
            val d = Day(date = 0, code = code, max = max, min = max - 8, precipSum = amount, precipProb = 40, windMax = wind)
            assertEquals("$d", oldDay(d), Riding.day(d, defaults))
            n++
        }
        assertEquals(7 * 11 * 9 * 7, n)
    }

    @Test
    fun defaultPointsGetExactlyTheOldLevelReasonsPenaltyAndStep() {
        val temps = listOf(-1.0, 2.9, 3.0, 5.0, 8.0, 8.5, 9.0, 11.99, 12.0, 20.0, 26.0, 26.01, 28.0, 30.0, 30.01, 33.0)
        val precips = listOf(0.0, 0.1, 0.2, 0.21, 0.3, 0.6, 0.99, 1.0, 2.5)
        val probs = listOf(null, 0, 59, 60, 90)
        val codes = listOf(1, 45, 61, 73, 80, 95)
        val winds = listOf(0.0, 29.9, 30.0, 49.9, 50.0, 60.0)
        val gusts = listOf(null, 20.0, 54.9, 55.0, 74.9, 75.0)
        val visibilities = listOf(null, 500.0, 1_000.0, 3_999.0, 20_000.0)
        for (t in temps) for (p in precips) for (prob in probs) for (code in codes) for (w in winds) for (g in gusts)
            for (day in listOf(true, false)) for (v in visibilities) {
                val old = oldJudge(t, p, prob, code, w, g, day, v)
                val now = RidePlanner.judge(t, p, prob, code, w, g, day, v, defaults)
                assertEquals(old.first, now.first)
                assertEquals(old.second, now.second)
                // Bit for bit, so no point moves across a step boundary.
                assertEquals(old.third, now.third, 0.0)
                assertEquals(RidePlanner.step(old.first, old.third), RidePlanner.step(now.first, now.third))
            }
    }

    @Test
    fun defaultHoursGetTheOldBestWindow() {
        val hours = (0 until 24).map { i ->
            Hour(time = i * 3600L, temp = 6.0 + i, code = if (i == 9) 45 else 2, isDay = i in 6..19,
                precip = if (i == 14) 0.3 else 0.0, precipProb = 0, windSpeed = if (i == 17) 30.0 else 10.0)
        }
        for (h in hours) assertEquals("$h", oldGoodHour(h), Riding.goodHour(h, defaults))
        // 12 °C from 6:00, fog at 9:00, then good from 10:00 to 13:00 before the drizzle at 14:00.
        assertEquals(10 * 3600L to 14 * 3600L, Riding.bestWindow(hours, defaults))
    }

    // ---- Changed limits change the verdict and the step ------------------------------------------------

    private val day = Day(date = 0, code = 1, max = 21.0, min = 11.0, precipSum = 0.0, precipProb = 5, windMax = 14.0)

    private fun step(
        limits: RidingLimits, temp: Double = 18.0, precip: Double = 0.0, prob: Int = 0, code: Int = 1, wind: Double = 10.0,
        gusts: Double? = 20.0, isDay: Boolean = true,
    ): Step {
        val (level, _, penalty) = RidePlanner.judge(temp, precip, prob, code, wind, gusts, isDay, 30_000.0, limits)
        return RidePlanner.step(level, penalty)
    }

    private fun penalty(limits: RidingLimits, temp: Double = 18.0, precip: Double = 0.0) =
        RidePlanner.judge(temp, precip, 0, 1, 10.0, 20.0, true, 30_000.0, limits).third

    @Test
    fun aHardierRiderAcceptsCoolerDays() {
        val hardy = defaults.copy(coolestC = 8.0)
        assertEquals(Level.FAIR, Riding.day(day.copy(max = 9.0), defaults).level)
        assertEquals(Level.GOOD, Riding.day(day.copy(max = 9.0), hardy).level)
        assertEquals(listOf("cool"), Riding.day(day.copy(max = 7.0), hardy).reasons)
        // Ice stays ice, whatever the rider accepts.
        assertEquals(Level.POOR, Riding.day(day.copy(max = 4.0), hardy.copy(coolestC = 5.0)).level)
        assertEquals(Level.POOR, RidePlanner.judge(2.0, 0.0, 0, 1, 10.0, 20.0, true, 30_000.0, hardy.copy(coolestC = 5.0)).first)

        // The steps count from the rider's coolest: 6 °C is 6 below the default but only 2 below 8 °C.
        assertEquals(Step.GOOD, step(hardy, temp = 9.0))
        assertEquals(Step.FAIR, step(defaults, temp = 6.0))
        assertEquals(Step.NEARLY, step(hardy, temp = 6.0))
        assertEquals(penalty(defaults, temp = 10.0), penalty(hardy, temp = 6.0), 1e-9)
        // The dark at 4 °C below the coolest is rough, as 8 °C was with the default.
        assertEquals(Step.ROUGH, step(hardy, temp = 4.0, isDay = false))
        assertEquals(Step.FAIR, step(hardy, temp = 8.0, isDay = false))
    }

    @Test
    fun aRiderWhoLikesItWarmAcceptsHotterDays() {
        val warm = defaults.copy(coolestC = 16.0, warmestC = 32.0)
        assertEquals(Level.FAIR, Riding.day(day.copy(max = 30.0), defaults).level)
        assertEquals(Level.GOOD, Riding.day(day.copy(max = 30.0), warm).level)
        assertEquals(listOf("cool"), Riding.day(day.copy(max = 14.0), warm).reasons)
        assertEquals(Step.FAIR, step(defaults, temp = 32.0))
        assertEquals(Step.GOOD, step(warm, temp = 32.0))
        assertEquals(Step.NEARLY, step(warm, temp = 34.0))
        assertEquals(Step.FAIR, step(warm, temp = 38.0))
        assertEquals(Step.NEARLY, step(warm, temp = 14.0))
    }

    @Test
    fun theRainLimitMovesLightAndRealRain() {
        val wet = defaults.copy(rainMm = 1.0)
        assertEquals(3.0, wet.rainPoorMm, 0.0)
        assertEquals(Level.GOOD, Riding.day(day.copy(precipSum = 0.8), wet).level)
        assertEquals(Level.POOR, Riding.day(day.copy(precipSum = 2.0), defaults).level)
        assertEquals(listOf("light rain"), Riding.day(day.copy(precipSum = 2.0), wet).reasons)
        assertEquals(Level.POOR, Riding.day(day.copy(precipSum = 3.0), wet).level)
        // Just over the rider's limit weighs as much as just over 0.2 mm with the default.
        assertEquals(penalty(defaults, precip = 0.25), penalty(wet, precip = 1.05), 1e-9)
        assertEquals(Step.GOOD, step(wet, precip = 0.6, code = 61))
        assertEquals(Step.FAIR, step(wet, precip = 1.1, code = 61))
        assertEquals(Step.POOR, step(wet, precip = 3.0, code = 61))

        val dry = defaults.copy(rainMm = 0.0)
        assertEquals(1.0, dry.rainPoorMm, 0.0)
        assertEquals(listOf("light rain"), Riding.day(day.copy(precipSum = 0.1), dry).reasons)
        assertEquals(Step.FAIR, step(dry, precip = 0.1, code = 61))
        assertFalse(Riding.goodHour(Hour(time = 0, temp = 18.0, code = 61, isDay = true, precip = 0.1, windSpeed = 5.0), dry))
    }

    @Test
    fun theWindLimitsMoveWindyAndStormy() {
        val calm = defaults.copy(windyKmh = 20.0)
        val brave = defaults.copy(windyKmh = 40.0, gustyKmh = 70.0)
        assertEquals(listOf("windy"), Riding.day(day.copy(windMax = 25.0), calm).reasons)
        assertEquals(Level.POOR, Riding.day(day.copy(windMax = 40.0), calm).level)
        assertEquals(Level.GOOD, Riding.day(day.copy(windMax = 38.0), brave).level)
        assertEquals(Level.FAIR, Riding.day(day.copy(windMax = 55.0), brave).level)
        assertEquals(Level.POOR, Riding.day(day.copy(windMax = 60.0), brave).level)
        // Gusts along a route.
        assertEquals(Step.FAIR, step(defaults, wind = 20.0, gusts = 60.0))
        assertEquals(Step.GOOD, step(brave, wind = 20.0, gusts = 60.0))
        assertEquals(Step.FAIR, step(brave, wind = 20.0, gusts = 80.0))
        assertEquals(Step.POOR, step(brave, wind = 20.0, gusts = 90.0))
        assertEquals(Step.FAIR, step(calm, wind = 22.0, gusts = 30.0))
    }

    @Test
    fun theDarkCanBeLeftOut() {
        val owl = defaults.copy(darkCounts = false)
        assertEquals(Step.FAIR, step(defaults, isDay = false))
        assertEquals(Step.GOOD, step(owl, isDay = false))
        // Cold is still cold at night.
        assertEquals(Step.NEARLY, step(owl, temp = 10.0, isDay = false))
        val night = (20 until 24).map { Hour(time = it * 3600L, temp = 16.0, code = 0, isDay = false, precip = 0.0, windSpeed = 5.0) }
        assertEquals(null, Riding.bestWindow(night, defaults))
        assertEquals(20 * 3600L to 24 * 3600L, Riding.bestWindow(night, owl))
    }

    // ---- Stored and shown -------------------------------------------------------------------------------

    @Test
    fun olderSettingsReadWithTheDefaultLimits() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString<AppSettings>("""{"tempUnit":"FAHRENHEIT","ridingTag":true}""")
        assertEquals(defaults, old.riding)
        val mine = AppSettings(riding = RidingLimits(coolestC = 8.0, warmestC = 30.0, rainMm = 0.5, windyKmh = 40.0, gustyKmh = 70.0, darkCounts = false))
        assertEquals(mine, json.decodeFromString<AppSettings>(json.encodeToString(mine)))
        // A newer phone may add limits an older build does not know: they are skipped.
        val newer = json.decodeFromString<AppSettings>("""{"riding":{"coolestC":9.0,"someLaterLimit":3}}""")
        assertEquals(defaults.copy(coolestC = 9.0), newer.riding)
    }

    @Test
    fun theWatchGetsTheRidersLimits() {
        val now = 2_000_000_000L
        val limits = RidingLimits(coolestC = 8.0, windyKmh = 45.0, darkCounts = false)
        val p = WatchPayload.of(SavedLocation("p", "Paris", "", 48.857, 2.352), AppSettings(riding = limits), Fixtures.forecast(now), now)
        assertEquals(limits, WatchPayload.decode(p.encode())!!.settings.riding)
    }

    @Test
    fun goodMeansSpeaksTheRidersUnits() {
        assertEquals(
            "12° to 26°C, at most 0.2 mm of rain, no fog and wind under 30 km/h",
            Riding.goodMeans(defaults, Format(AppSettings(), true, java.util.Locale.UK)),
        )
        val us = AppSettings(tempUnit = TempUnit.FAHRENHEIT, windUnit = WindUnit.MPH, precipUnit = PrecipUnit.INCH)
        assertEquals(
            "46° to 86°F, no rain, no fog and wind under 25 mph",
            Riding.goodMeans(RidingLimits(coolestC = 8.0, warmestC = 30.0, rainMm = 0.0, windyKmh = 40.0), Format(us, true, java.util.Locale.US)),
        )
    }

    // ---- The rules as they were before the limits, word for word -----------------------------------

    private fun oldDay(d: Day): Riding.Verdict {
        val poor = ArrayList<String>()
        val fair = ArrayList<String>()
        val amount = d.precipSum ?: 0.0
        when (Condition.sky(d.code)) {
            Sky.SNOW -> poor += "snow"
            Sky.SLEET -> poor += "sleet"
            Sky.THUNDER -> poor += "thunderstorms"
            Sky.FOG -> poor += "fog"
            else -> Unit
        }
        val named = poor.any { it != "fog" }
        when {
            amount <= 0.2 || named -> Unit
            amount >= 1.0 -> poor += "rain"
            else -> fair += "light rain"
        }
        when {
            d.max < 5.0 -> poor += "cold, risk of ice"
            d.max < 12.0 -> fair += "cool"
            d.max > 26.0 -> fair += "hot"
        }
        d.windMax?.let {
            when {
                it >= 50.0 -> poor += "strong wind"
                it >= 30.0 -> fair += "windy"
            }
        }
        return when {
            poor.isNotEmpty() -> Riding.Verdict(Level.POOR, poor + fair)
            fair.isNotEmpty() -> Riding.Verdict(Level.FAIR, fair)
            else -> Riding.Verdict(Level.GOOD, emptyList())
        }
    }

    private fun oldGoodHour(h: Hour): Boolean =
        h.isDay && (h.precip ?: 0.0) <= 0.2 && h.temp >= 12.0 && h.temp <= 26.0 &&
            (h.windSpeed ?: 0.0) < 30.0 &&
            Condition.sky(h.code) !in setOf(Sky.FOG, Sky.SNOW, Sky.SLEET, Sky.THUNDER)

    private fun oldJudge(
        temp: Double, precip: Double, prob: Int?, code: Int, wind: Double, gusts: Double?, isDay: Boolean, visibility: Double?,
    ): Triple<Level, List<String>, Double> {
        val poor = ArrayList<String>()
        val fair = ArrayList<String>()
        var p = 0.0
        when (Condition.sky(code)) {
            Sky.SNOW -> { poor += "snow"; p += 12 }
            Sky.SLEET -> { poor += "sleet"; p += 12 }
            Sky.THUNDER -> { poor += "thunderstorms"; p += 12 }
            Sky.FOG -> { poor += "fog"; p += 8 }
            else -> Unit
        }
        val named = poor.any { it != "fog" }
        when {
            named -> Unit
            precip >= 1.0 -> { poor += "rain"; p += 8 + precip * 3 }
            precip > 0.2 -> { fair += "light rain"; p += 3 + precip * 3 }
            (prob ?: 0) >= 60 && precip > 0 -> { fair += "showers about"; p += 1.5 }
        }
        p += (prob ?: 0) * 0.01
        when {
            temp < 3 -> { poor += "risk of ice"; p += 10 }
            temp < 12.0 -> { fair += "cool"; p += 0.5 + (12.0 - temp) * 0.25 }
            temp > 26.0 + 4 -> { fair += "hot"; p += 1 + (temp - 26.0) * 0.2 }
            temp > 26.0 -> { fair += "warm"; p += 0.5 }
        }
        val g = gusts ?: wind
        when {
            wind >= 50.0 || g >= 75 -> { poor += "strong wind"; p += 10 }
            wind >= 30.0 || g >= 55 -> { fair += "gusty"; p += 2 }
        }
        if (!isDay) { fair += "dark"; p += 2.5 }
        if (visibility != null && "fog" !in poor) {
            when {
                visibility < 1_000 -> { poor += "fog"; p += 8 }
                visibility < 4_000 -> { fair += "poor visibility"; p += 2 }
            }
        }
        val level = when {
            poor.isNotEmpty() -> Level.POOR
            fair.isNotEmpty() -> Level.FAIR
            else -> Level.GOOD
        }
        return Triple(level, poor + fair, p)
    }
}
