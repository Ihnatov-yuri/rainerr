package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.DeviceLocation
import app.rainerr.weather.domain.Format
import app.rainerr.weather.ui.components.hourlySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text the app builds itself, from the shared forecast logic in :core. */
class AppTextTest {
    @Test
    fun hourlySummaryNamesPrecipitationAndAmount() {
        val fmt = Format(AppSettings(), is24h = true)
        val base = Fixtures.forecast(2_000_000_000L).hourly.take(24)
        // Wet hours that carry a dry weather code must not read "Cloudy expected".
        val wet = base.mapIndexed { i, h -> h.copy(code = 3, precip = if (i >= 3) 0.5 else 0.0, precipProb = 80) }
        val s = hourlySummary(wet, fmt)!!
        assertTrue(s, s.startsWith("Rain expected in about 3 h."))
        assertTrue(s, s.contains("About 10 mm") || s.contains("About 11 mm"))
        val dry = base.map { it.copy(precip = 0.0, precipProb = 0) }
        assertTrue(hourlySummary(dry, fmt)!!.startsWith("Dry"))
    }

    @Test
    fun namesTheTownNotTheProvince() {
        fun p(loc: String?, sub: String?) = DeviceLocation.Place(loc, sub, "Granada", "Andalusia", "Spain")
        // No town in any result: say so instead of passing the province off as one.
        assertEquals("My location" to "Granada, Andalusia, Spain", DeviceLocation.name(listOf(p(null, null))))
        // A town in a later result wins over the province in the first.
        assertEquals("Almuñécar" to "Andalusia, Spain", DeviceLocation.name(listOf(p(null, null), p("Almuñécar", null))))
        // A village that is only a sub-locality still beats the province.
        assertEquals("La Herradura", DeviceLocation.name(listOf(p(null, "La Herradura")))!!.first)
    }
}
