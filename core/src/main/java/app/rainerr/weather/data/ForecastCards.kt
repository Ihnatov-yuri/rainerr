package app.rainerr.weather.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

/**
 * The cards of a forecast page that can be hidden and moved. The hero, the update banner, the
 * "what's new" card and the attribution always stay where they are.
 * The serial names are what Settings stores, so they never change once released.
 */
@Serializable
enum class ForecastCard(val label: String, val description: String) {
    @SerialName("nowcast") NOWCAST("Rain soon", "Rain for the next hours in 15-minute steps, only when rain is coming"),
    @SerialName("hourly") HOURLY("Hourly forecast", "Temperature, rain and wind for the next 24 hours"),
    @SerialName("daily") DAILY("14-day forecast", "Highs, lows and rain for the next two weeks"),
    @SerialName("details") DETAILS("Details", "Feels like, wind, humidity, air quality and more"),
    @SerialName("sun") SUN("Sun and moon", "Sunrise, sunset, daylight and the moon phase"),
    @SerialName("radar") RADAR("Precipitation map", "Radar of rain and snow around you, moved up while it rains"),
    @SerialName("models") MODELS("Model agreement", "How far the forecast models agree on temperature and precipitation"),
}

/** One card on the forecast page and whether it is shown. */
@Serializable
data class CardSetting(val id: ForecastCard, val visible: Boolean = true)

object ForecastCards {
    /** Today's order on a dry day, with every card shown. While it rains [order] moves the map up. */
    val DEFAULT: List<CardSetting> = ForecastCard.entries.map { CardSetting(it) }

    /**
     * A saved list made whole: each card once (the first entry wins), and cards the list does not
     * know yet, added by a later version, appended at the end and shown.
     */
    fun normalize(saved: List<CardSetting>): List<CardSetting> {
        val seen = LinkedHashMap<ForecastCard, CardSetting>()
        for (s in saved) if (s.id !in seen) seen[s.id] = s
        for (c in ForecastCard.entries) if (c !in seen) seen[c] = CardSetting(c)
        return seen.values.toList()
    }

    /**
     * The cards a page shows, in order. [wet] is true while it rains or rain is coming: the map then
     * moves up to right after the 14-day card's place in the list (it never moves down), even when that
     * card is hidden. Hidden cards are left out, and so are cards with nothing to show, which [available] reports.
     */
    fun order(saved: List<CardSetting>, wet: Boolean, available: (ForecastCard) -> Boolean = { true }): List<ForecastCard> {
        val all = normalize(saved).toMutableList()
        if (wet) {
            val radar = all.indexOfFirst { it.id == ForecastCard.RADAR }
            val daily = all.indexOfFirst { it.id == ForecastCard.DAILY }
            if (radar > daily + 1) all.add(daily + 1, all.removeAt(radar))
        }
        return all.filter { it.visible && available(it.id) }.map { it.id }
    }

    /** Moves [card] one place up ([by] -1) or down ([by] 1); at either end the list stays as it is. */
    fun move(saved: List<CardSetting>, card: ForecastCard, by: Int): List<CardSetting> {
        val all = normalize(saved).toMutableList()
        val from = all.indexOfFirst { it.id == card }
        val to = from + by
        if (from < 0 || to !in all.indices) return all
        all.add(to, all.removeAt(from))
        return all
    }

    fun setVisible(saved: List<CardSetting>, card: ForecastCard, visible: Boolean): List<CardSetting> =
        normalize(saved).map { if (it.id == card) it.copy(visible = visible) else it }
}

/**
 * Reads the card list leniently: an entry with an id this version does not know, or that is malformed,
 * is dropped instead of failing the whole settings file, and missing cards are appended.
 */
object ForecastCardsSerializer : KSerializer<List<CardSetting>> {
    private val list = ListSerializer(CardSetting.serializer())
    override val descriptor: SerialDescriptor = list.descriptor

    override fun serialize(encoder: Encoder, value: List<CardSetting>) = list.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<CardSetting> {
        val json = decoder as? JsonDecoder ?: throw SerializationException("Forecast cards are stored as JSON")
        val array = json.decodeJsonElement() as? JsonArray ?: return ForecastCards.DEFAULT
        val saved = array.mapNotNull { runCatching { json.json.decodeFromJsonElement(CardSetting.serializer(), it) }.getOrNull() }
        return ForecastCards.normalize(saved)
    }
}
