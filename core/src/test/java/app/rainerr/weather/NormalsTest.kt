package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.Day
import app.rainerr.weather.data.Normals
import app.rainerr.weather.data.NormalsStore
import app.rainerr.weather.data.TempUnit
import app.rainerr.weather.domain.Format
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class NormalsTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private val fmt = Format(AppSettings(), true, Locale.UK)

    /**
     * Two years of archive data as Open-Meteo sends it: 15° / 5° every day, and from November to January
     * 4 mm on every other day, light drizzle under 1 mm on the rest; dry the rest of the year.
     */
    private fun archive(withPrecip: Boolean = true, gaps: Boolean = false): JsonObject {
        val start = LocalDate.of(2015, 1, 1)
        val dates = (0 until 731).map { start.plusDays(it.toLong()) }
        fun arr(f: (LocalDate) -> Double?) = JsonArray(dates.map { d -> f(d)?.let { JsonPrimitive(it) } ?: JsonNull })
        val daily = mutableMapOf(
            "time" to JsonArray(dates.map { JsonPrimitive(it.toString()) }),
            "temperature_2m_max" to arr { 15.0 },
            "temperature_2m_min" to arr { 5.0 },
        )
        if (withPrecip) daily["precipitation_sum"] = arr { d ->
            when {
                gaps && d.dayOfMonth == 3 -> null
                d.monthValue in listOf(11, 12, 1) -> if (d.dayOfMonth % 2 == 0) 4.0 else 0.4
                else -> 0.0
            }
        }
        return JsonObject(mapOf("daily" to JsonObject(daily)))
    }

    private fun epoch(date: LocalDate) = date.atStartOfDay(utc).toEpochSecond()

    private fun day(
        date: LocalDate = LocalDate.of(2026, 11, 5), max: Double = 17.0, min: Double = 10.0,
        precip: Double? = 0.0, prob: Int? = 5, code: Int = 3,
        normalMax: Double? = 17.0, normalMin: Double? = 10.0, wetChance: Double? = null, wetAmount: Double? = null,
    ) = Day(
        date = epoch(date), code = code, max = max, min = min, precipSum = precip, precipProb = prob,
        normalMax = normalMax, normalMin = normalMin, normalWetChance = wetChance, normalWetAmount = wetAmount,
    )

    // ---- Parsing and the cache ----------------------------------------------------------------------------

    @Test
    fun parsesPrecipitationIntoWetDays() {
        val n = NormalsStore.parse(archive())!!
        assertEquals(Normals.VERSION, n.version)
        assertTrue(NormalsStore.isCurrent(n))
        val (novChance, novAmount) = n.wetForDate(LocalDate.of(2026, 11, 20))!!
        // Every other day reaches 1 mm; the drizzle on the others does not count as wet.
        assertEquals(0.5, novChance, 0.05)
        assertEquals(4.0, novAmount, 0.01)
        val (julChance, julAmount) = n.wetForDate(LocalDate.of(2026, 7, 15))!!
        assertEquals(0.0, julChance, 1e-9)
        assertEquals(0.0, julAmount, 1e-9)
        // The edge of the wet season is smoothed over two weeks rather than a step.
        val edge = n.wetForDate(LocalDate.of(2026, 11, 1))!!.first
        assertTrue("expected a partial chance, got $edge", edge > 0.1 && edge < 0.4)
        assertEquals(15.0, n.forDate(LocalDate.of(2026, 3, 1))!!.first, 1e-9)
    }

    @Test
    fun missingPrecipitationValuesKeepTheTemperatures() {
        val n = NormalsStore.parse(archive(gaps = true))!!
        assertEquals(0.5, n.wetForDate(LocalDate.of(2026, 12, 3))!!.first, 0.1)
        assertEquals(5.0, n.forDate(LocalDate.of(2026, 12, 3))!!.second, 1e-9)
    }

    @Test
    fun archiveWithoutPrecipitationStillGivesTemperatures() {
        val n = NormalsStore.parse(archive(withPrecip = false))!!
        assertNull(n.wetChance)
        assertNull(n.wetForDate(LocalDate.of(2026, 11, 20)))
        assertNotNull(n.forDate(LocalDate.of(2026, 11, 20)))
        // Written by this version, so it is not fetched again and again.
        assertTrue(NormalsStore.isCurrent(n))
    }

    @Test
    fun oldCacheFileReadsAndIsStale() {
        val json = Json { ignoreUnknownKeys = true }
        val old = """{"max":${List(366) { 15.0 }},"min":${List(366) { 5.0 }}}"""
        val n = json.decodeFromString<Normals>(old)
        assertFalse(NormalsStore.isCurrent(n))
        assertNull(n.wetForDate(LocalDate.of(2026, 11, 20)))
        assertEquals(15.0 to 5.0, n.forDate(LocalDate.of(2026, 11, 20)))
        // Applied to a forecast, it fills the temperatures and leaves the rain normals out.
        val applied = NormalsStore.apply(listOf(day(normalMax = null, normalMin = null)), n, utc).single()
        assertEquals(15.0, applied.normalMax!!, 1e-9)
        assertNull(applied.normalWetChance)
        // A file written now keeps its version and precipitation through a round trip.
        val fresh = NormalsStore.parse(archive())!!
        val back = json.decodeFromString<Normals>(json.encodeToString(Normals.serializer(), fresh))
        assertTrue(NormalsStore.isCurrent(back))
        assertEquals(fresh.wetChance, back.wetChance)
    }

    @Test
    fun appliesRainNormalsToDays() {
        val n = NormalsStore.parse(archive())!!
        val d = NormalsStore.apply(listOf(day(date = LocalDate.of(2026, 11, 20), normalMax = null, normalMin = null)), n, utc).single()
        assertEquals(0.5, d.normalWetChance!!, 0.05)
        assertEquals(4.0, d.normalWetAmount!!, 0.01)
    }

    @Test
    fun cachedForecastWithoutRainNormalsDecodes() {
        val d = Json { ignoreUnknownKeys = true }.decodeFromString<Day>(
            """{"date":1793836800,"code":3,"max":17.0,"min":10.0,"normalMax":17.0,"normalMin":10.0}"""
        )
        assertNull(d.normalWetChance)
        assertNull(fmt.rainVsNormal(d, utc))
    }

    // ---- Temperature against normal ----------------------------------------------------------------------

    @Test
    fun saysWarmerCoolerOrAboutNormal() {
        assertEquals("Warmer than usual for early November: 21° against a normal 17°.", fmt.dayVsNormal(day(max = 21.0), utc))
        assertEquals(
            "Warmer than usual for early November: 21° / 14° against a normal 17° / 10°.",
            fmt.dayVsNormal(day(max = 21.0, min = 14.0), utc),
        )
        assertEquals("Cooler than usual for early November: 13° against a normal 17°.", fmt.dayVsNormal(day(max = 13.0), utc))
        assertEquals(
            "Cooler than usual for early November: 13° / 6° against a normal 17° / 10°.",
            fmt.dayVsNormal(day(max = 13.0, min = 6.0), utc),
        )
        // Within about 2° it is normal.
        assertEquals("About normal for early November (17° / 10°).", fmt.dayVsNormal(day(max = 18.2, min = 9.0), utc))
        // A high near normal but a night that is not.
        assertEquals(
            "About normal for early November by day, with a milder night: 14° against a normal 10°.",
            fmt.dayVsNormal(day(max = 17.0, min = 14.0), utc),
        )
        assertEquals(
            "About normal for early November by day, with a colder night: 7° against a normal 10°.",
            fmt.dayVsNormal(day(max = 16.0, min = 7.0), utc),
        )
        assertNull(fmt.dayVsNormal(day(normalMax = null), utc))
    }

    @Test
    fun fahrenheitNeedsAboutTwoCelsiusToo() {
        val f = Format(AppSettings(tempUnit = TempUnit.FAHRENHEIT), true, Locale.US)
        // 1.5 °C is 3 °F: still normal.
        assertEquals("About normal for early November (63° / 50°).", f.dayVsNormal(day(max = 18.5), utc))
        assertEquals("Warmer than usual for early November: 67° against a normal 63°.", f.dayVsNormal(day(max = 19.5), utc))
    }

    // ---- Rain against normal -----------------------------------------------------------------------------

    @Test
    fun wetDayInAWetSeason() {
        assertEquals(
            "Rain is usual now: about 1 day in 2 is wet.",
            fmt.rainVsNormal(day(precip = 6.0, prob = 80, code = 63, wetChance = 0.5, wetAmount = 5.0), utc),
        )
        assertEquals(
            "Rain is usual now: most days are wet.",
            fmt.rainVsNormal(day(precip = 6.0, prob = 80, code = 63, wetChance = 0.75, wetAmount = 5.0), utc),
        )
        assertEquals(
            "Rain is not unusual now: about 1 day in 3 is wet.",
            fmt.rainVsNormal(day(precip = 3.0, prob = 60, code = 61, wetChance = 0.33, wetAmount = 5.0), utc),
        )
        assertEquals(
            "Snow or rain is usual now: about 2 days in 3 are wet.",
            fmt.rainVsNormal(day(precip = 3.0, prob = 70, code = 73, wetChance = 0.6, wetAmount = 4.0), utc),
        )
        // Much more than a usual wet day brings.
        assertEquals(
            "Heavier than usual for early November, when a wet day brings about 4.0 mm.",
            fmt.rainVsNormal(day(precip = 25.0, prob = 90, code = 65, wetChance = 0.5, wetAmount = 4.0), utc),
        )
    }

    @Test
    fun wetDayInADrySeason() {
        assertEquals(
            "Wet for early November, when only about 1 day in 5 has rain.",
            fmt.rainVsNormal(day(precip = 4.0, prob = 70, code = 61, wetChance = 0.2, wetAmount = 3.0), utc),
        )
        assertEquals(
            "Wet for early November, when rain is rare.",
            fmt.rainVsNormal(day(precip = 4.0, prob = 70, code = 61, wetChance = 0.03, wetAmount = 3.0), utc),
        )
    }

    @Test
    fun dryDays() {
        assertEquals(
            "A dry day, at a time of year when about 1 day in 2 is wet.",
            fmt.rainVsNormal(day(precip = 0.0, prob = 10, wetChance = 0.5, wetAmount = 4.0), utc),
        )
        assertEquals(
            "Dry, as usual: only about 1 day in 5 is wet now.",
            fmt.rainVsNormal(day(precip = 0.2, prob = 20, wetChance = 0.2, wetAmount = 4.0), utc),
        )
        assertEquals(
            "Dry, as usual: rain is rare in early November.",
            fmt.rainVsNormal(day(precip = 0.0, prob = 0, wetChance = 0.02, wetAmount = 2.0), utc),
        )
    }

    @Test
    fun uncertainDaysOnlySayWhatIsUsual() {
        // 2 mm at 40 % could go either way.
        assertEquals(
            "At this time of year about 1 day in 2 is wet.",
            fmt.rainVsNormal(day(precip = 2.0, prob = 40, code = 80, wetChance = 0.5, wetAmount = 4.0), utc),
        )
        assertEquals(
            "Rain is rare in early November.",
            fmt.rainVsNormal(day(precip = null, prob = null, wetChance = 0.05, wetAmount = 2.0), utc),
        )
    }
}
