package app.rainerr.weather

import app.rainerr.weather.data.LatLon
import app.rainerr.weather.data.RidingLimits
import app.rainerr.weather.domain.RidePlanner
import app.rainerr.weather.domain.RidePlanner.Step
import app.rainerr.weather.domain.Riding
import org.junit.Assert.assertEquals
import org.junit.Test

class RideStepTest {
    /** The step of one point: dry, clear and calm unless said otherwise. */
    private fun step(
        temp: Double = 18.0, precip: Double = 0.0, prob: Int = 0, code: Int = 1, wind: Double = 10.0,
        gusts: Double? = 20.0, isDay: Boolean = true, visibility: Double? = 30_000.0,
    ): Step {
        val (level, _, penalty) = RidePlanner.judge(temp, precip, prob, code, wind, gusts, isDay, visibility, RidingLimits())
        return RidePlanner.step(level, penalty)
    }

    @Test
    fun goodAndPoorKeepTheirOwnColour() {
        assertEquals(Step.GOOD, step())
        assertEquals(Step.GOOD, RidePlanner.step(Riding.Level.GOOD, 0.9))
        assertEquals(Step.POOR, step(code = 45)) // fog
        assertEquals(Step.POOR, step(temp = 2.0)) // risk of ice
        assertEquals(Step.POOR, step(precip = 1.5))
        assertEquals(Step.POOR, RidePlanner.step(Riding.Level.POOR, 0.0))
    }

    @Test
    fun fairIsSplitByHowMuchIsWrong() {
        // A little cool or warm in daylight: nearly good.
        assertEquals(Step.NEARLY, step(temp = 11.0))
        assertEquals(Step.NEARLY, step(temp = 8.5))
        assertEquals(Step.NEARLY, step(temp = 28.0))
        // One real drawback: fair.
        assertEquals(Step.FAIR, step(isDay = false))
        assertEquals(Step.FAIR, step(wind = 20.0, gusts = 60.0))
        assertEquals(Step.FAIR, step(temp = 32.0))
        assertEquals(Step.FAIR, step(temp = 5.0))
        assertEquals(Step.FAIR, step(precip = 0.1, prob = 70, code = 80)) // showers about
        // Darkness with cold, or drizzle that wets the road: rough.
        assertEquals(Step.ROUGH, step(temp = 8.0, isDay = false))
        assertEquals(Step.ROUGH, step(precip = 0.3, prob = 60, code = 61))
        assertEquals(Step.ROUGH, step(precip = 0.6, prob = 80, code = 61))
        assertEquals(Step.ROUGH, step(temp = 10.0, isDay = false, wind = 20.0, gusts = 60.0))
    }

    @Test
    fun thresholdsSitBetweenTheSteps() {
        assertEquals(Step.NEARLY, RidePlanner.step(Riding.Level.FAIR, RidePlanner.NEARLY_BELOW - 0.01))
        assertEquals(Step.FAIR, RidePlanner.step(Riding.Level.FAIR, RidePlanner.NEARLY_BELOW))
        assertEquals(Step.FAIR, RidePlanner.step(Riding.Level.FAIR, RidePlanner.ROUGH_FROM - 0.01))
        assertEquals(Step.ROUGH, RidePlanner.step(Riding.Level.FAIR, RidePlanner.ROUGH_FROM))
    }

    @Test
    fun stepsRunFromGreenToRed() {
        assertEquals(listOf(Step.GOOD, Step.NEARLY, Step.FAIR, Step.ROUGH, Step.POOR), Step.entries.sorted())
    }

    @Test
    fun aRideTakesTheStepOfItsWorstPoint() {
        val wp = RidePlanner.Waypoint(LatLon(0.0, 0.0), 0.0, 0)
        fun check(level: Riding.Level, penalty: Double) =
            RidePlanner.Check(wp, 0, 15.0, 0.0, 0, 1, 10.0, null, true, level, emptyList(), penalty)
        val nearly = RidePlanner.Outlook(0, 3600, Riding.Level.FAIR, 0.3,
            listOf(check(Riding.Level.GOOD, 0.0), check(Riding.Level.FAIR, 0.75), check(Riding.Level.GOOD, 0.0)))
        assertEquals(Step.NEARLY, nearly.step)
        val rough = nearly.copy(checks = nearly.checks + check(Riding.Level.FAIR, 4.5))
        assertEquals(Step.ROUGH, rough.step)
        val poor = rough.copy(level = Riding.Level.POOR, checks = rough.checks + check(Riding.Level.POOR, 8.0))
        assertEquals(Step.POOR, poor.step)
    }
}
