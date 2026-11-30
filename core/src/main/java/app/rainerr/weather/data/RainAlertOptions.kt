package app.rainerr.weather.data

/** How long before the rain starts the alert comes. The nowcast covers the next 3 hours. */
enum class RainLead(val minutes: Int, val label: String) {
    MIN_15(15, "Within 15 minutes"),
    MIN_30(30, "Within 30 minutes"),
    MIN_60(60, "Within an hour"),
    MIN_120(120, "Within 2 hours"),
}

/**
 * The lightest rain worth an alert, judged by the heaviest 15 minutes of the coming rain. The steps
 * follow Format.intensity: light from 1 mm an hour, moderate from 2.5 mm an hour. [ANY] is the
 * 0.1 mm in 15 minutes that counts as wet everywhere else in the app.
 */
enum class RainIntensity(val mmPer15Min: Double, val label: String, val description: String) {
    ANY(0.1, "Any, even drizzle", "Every shower and drizzle"),
    LIGHT(1.0 / 4, "Light or heavier", "Skips drizzle and the faintest showers"),
    MODERATE(2.5 / 4, "Moderate or heavier", "Only rain that soaks you, not a passing shower"),
}
