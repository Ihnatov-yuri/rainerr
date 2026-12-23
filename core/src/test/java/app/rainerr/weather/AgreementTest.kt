package app.rainerr.weather

import app.rainerr.weather.domain.Agreement
import app.rainerr.weather.domain.Agreement.Level.HIGH
import app.rainerr.weather.domain.Agreement.Level.LOW
import app.rainerr.weather.domain.Agreement.Level.MEDIUM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgreementTest {
    private fun level(vararg mm: Double) = Agreement.precipitation(mm.toList())?.level

    @Test
    fun modelsAgreeOnADryDayEvenWithAFewDrops() {
        assertEquals(HIGH, level(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0))
        assertEquals(HIGH, level(0.0, 0.0, 0.3, 0.1, 0.0, 0.0, 0.0))
    }

    @Test
    fun dryAgainstWetIsADisagreement() {
        assertEquals(MEDIUM, level(0.0, 1.2, 2.0, 1.5, 1.1, 0.9, 2.2))
        assertEquals(LOW, level(0.0, 0.0, 0.0, 3.0, 2.5, 4.0, 1.0))
        val p = Agreement.precipitation(listOf(0.0, 0.0, 0.0, 3.0, 2.5, 4.0, 1.0))!!
        assertEquals(4, p.wet)
        assertEquals(7, p.models)
        assertEquals(0.0, p.min, 0.0)
        assertEquals(4.0, p.max, 0.0)
    }

    @Test
    fun onAWetDayTheAmountsDecide() {
        assertEquals(HIGH, level(1.0, 2.4, 1.5, 2.0))
        assertEquals(HIGH, level(9.0, 12.0, 15.0, 11.0))
        assertEquals(MEDIUM, level(1.0, 5.0, 2.0, 2.5))
        assertEquals(LOW, level(1.0, 14.0, 3.0, 4.0))
    }

    @Test
    fun oneModelCannotAgree() {
        assertNull(Agreement.precipitation(listOf(1.0)))
        assertNull(Agreement.precipitation(emptyList()))
    }

    @Test
    fun temperatureKeepsItsSteps() {
        assertEquals(listOf(HIGH, HIGH, MEDIUM, LOW), listOf(1.0, 2.0, 4.0, 5.0).map(Agreement::temperature))
    }
}
