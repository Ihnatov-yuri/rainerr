package app.rainerr.weather.data

import kotlinx.serialization.Serializable

/**
 * The rider's own comfort limits for the motorcycle riding outlook. Stored metric (°C, mm, km/h) and
 * shown in the chosen units. The defaults are the fixed rules the app had before, so a rider who never
 * opens these settings sees the same verdicts.
 *
 * Only the edge of "good" is set here. Where a fair day turns poor follows from it: real rain from three
 * times the accepted amount (at least 1 mm), strong wind and gusts 20 km/h above the accepted ones. Ice and
 * fog stay fixed, as they are about the road, not about comfort.
 */
@Serializable
data class RidingLimits(
    /** Coolest temperature that is still comfortable, °C. */
    val coolestC: Double = 12.0,
    /** Warmest temperature that is still comfortable, °C. */
    val warmestC: Double = 26.0,
    /** Most precipitation that still leaves the road practically dry, mm per day or per hour ridden. */
    val rainMm: Double = 0.2,
    /** Average wind from this speed on counts against a ride, km/h. */
    val windyKmh: Double = 30.0,
    /** Gusts from this speed on count against a ride, km/h. Used along a route, where gusts are known. */
    val gustyKmh: Double = 55.0,
    /**
     * The rider rides only in daylight: no best riding hours after sunset, darkness is a drawback on a
     * route, and rain or thunder deep in the night (more than two hours after sunset or one before
     * sunrise) does not spoil a riding day.
     */
    val darkCounts: Boolean = true,
    /**
     * With [darkCounts], the best riding hours may also take in the twilight: from an hour before sunrise
     * to two hours after sunset, the same riding time the rain rule uses. Off by default.
     */
    val twilight: Boolean = false,
) {
    /** From this amount on, rain makes it poor. */
    val rainPoorMm: Double get() = maxOf(1.0, rainMm * 3)

    /** From this average wind on, it is poor. */
    val stormyKmh: Double get() = windyKmh + 20

    /** From these gusts on, it is poor. */
    val gustPoorKmh: Double get() = gustyKmh + 20

    companion object {
        /** 5 to 18 °C in steps of 1. Below 5 °C a day already counts as poor for the risk of ice. */
        val COOLEST_C: List<Double> = (5..18).map { it.toDouble() }
        /** 20 to 35 °C in steps of 1, so the comfortable range is always at least 2 °C wide. */
        val WARMEST_C: List<Double> = (20..35).map { it.toDouble() }
        /** None, a trace that barely wets the road, up to steady light rain. */
        val RAIN_MM: List<Double> = listOf(0.0, 0.2, 0.5, 1.0, 2.0)
        /** 20 to 50 km/h in steps of 5. */
        val WINDY_KMH: List<Double> = (20..50 step 5).map { it.toDouble() }
        /** 35 to 90 km/h in steps of 5. */
        val GUSTY_KMH: List<Double> = (35..90 step 5).map { it.toDouble() }
    }
}
