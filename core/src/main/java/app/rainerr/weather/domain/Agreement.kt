package app.rainerr.weather.domain

import kotlin.math.max

/** How far the independent forecast models agree about one day. */
object Agreement {
    enum class Level(val label: String) { HIGH("High"), MEDIUM("Medium"), LOW("Low") }

    /** From this amount on a model expects precipitation, mm: the least that is measured. */
    const val WET_MM = 0.1

    /** [spread] is the difference between the warmest and the coldest high as shown, in the user's degrees. */
    fun temperature(spread: Double): Level = when {
        spread <= 2.0 -> Level.HIGH
        spread <= 4.0 -> Level.MEDIUM
        else -> Level.LOW
    }

    /** [wet] of [models] expect precipitation; the amounts run from [min] to [max] mm. */
    data class Precipitation(val wet: Int, val models: Int, val min: Double, val max: Double, val level: Level)

    /**
     * Whether the models agree that it stays dry or gets wet, and if wet, on roughly how much. A few tenths
     * of a millimetre against a dry day is no disagreement worth the name. Null with fewer than two models.
     */
    fun precipitation(amounts: List<Double>): Precipitation? {
        if (amounts.size < 2) return null
        val sorted = amounts.sorted()
        val low = sorted.first()
        val high = sorted.last()
        val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
        val wet = amounts.count { it >= WET_MM }
        val dissent = minOf(wet, amounts.size - wet).toDouble() / amounts.size
        val level = when {
            high < 0.5 -> Level.HIGH
            dissent > 0.3 -> Level.LOW
            // One or two models see it differently.
            dissent > 0.0 -> Level.MEDIUM
            high - low <= max(2.0, median) -> Level.HIGH
            high - low <= max(6.0, median * 2) -> Level.MEDIUM
            else -> Level.LOW
        }
        return Precipitation(wet, amounts.size, low, high, level)
    }
}
