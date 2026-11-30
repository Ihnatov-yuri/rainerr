package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.data.CardSetting
import app.rainerr.weather.data.ForecastCard
import app.rainerr.weather.data.ForecastCard.DAILY
import app.rainerr.weather.data.ForecastCard.DETAILS
import app.rainerr.weather.data.ForecastCard.HOURLY
import app.rainerr.weather.data.ForecastCard.MODELS
import app.rainerr.weather.data.ForecastCard.NOWCAST
import app.rainerr.weather.data.ForecastCard.RADAR
import app.rainerr.weather.data.ForecastCard.SUN
import app.rainerr.weather.data.ForecastCards
import app.rainerr.weather.data.TempUnit
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ForecastCardsTest {
    // The same settings as SettingsStore and the watch payload use.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun decode(cards: String) = json.decodeFromString<AppSettings>("""{"tempUnit":"FAHRENHEIT","forecastCards":$cards}""")

    @Test fun defaultIsTodaysOrderAllShown() {
        assertEquals(listOf(NOWCAST, HOURLY, DAILY, DETAILS, SUN, RADAR, MODELS), AppSettings().forecastCards.map { it.id })
        assertEquals(true, AppSettings().forecastCards.all { it.visible })
    }

    @Test fun settingsWithoutTheListGetTheDefault() {
        val s = json.decodeFromString<AppSettings>("""{"tempUnit":"FAHRENHEIT"}""")
        assertEquals(ForecastCards.DEFAULT, s.forecastCards)
    }

    @Test fun roundTripKeepsOrderAndVisibility() {
        val cards = listOf(CardSetting(SUN), CardSetting(HOURLY, visible = false)) +
            ForecastCard.entries.filter { it != SUN && it != HOURLY }.map { CardSetting(it) }
        val s = AppSettings(forecastCards = cards)
        val text = json.encodeToString(AppSettings.serializer(), s)
        assert(text.contains(""""forecastCards":[{"id":"sun","visible":true},{"id":"hourly","visible":false}""")) { text }
        assertEquals(s, json.decodeFromString<AppSettings>(text))
    }

    @Test fun unknownIdsAreDroppedAndTheRestOfTheSettingsSurvive() {
        val s = decode("""[{"id":"pollen","visible":true},{"id":"sun"},{"id":"radar","visible":false},{"nonsense":1},"hourly"]""")
        assertEquals(TempUnit.FAHRENHEIT, s.tempUnit)
        assertEquals(SUN, s.forecastCards[0].id)
        assertEquals(CardSetting(RADAR, visible = false), s.forecastCards[1])
        assertFalse(s.forecastCards.any { it.id.name == "POLLEN" })
    }

    @Test fun missingCardsAreAppendedShownInDefaultOrder() {
        val s = decode("""[{"id":"models","visible":false},{"id":"hourly","visible":true}]""")
        assertEquals(listOf(MODELS, HOURLY, NOWCAST, DAILY, DETAILS, SUN, RADAR), s.forecastCards.map { it.id })
        assertEquals(listOf(false, true, true, true, true, true, true), s.forecastCards.map { it.visible })
    }

    @Test fun duplicatesKeepTheFirstEntry() {
        val s = decode("""[{"id":"sun","visible":false},{"id":"sun","visible":true}]""")
        assertEquals(1, s.forecastCards.count { it.id == SUN })
        assertEquals(CardSetting(SUN, visible = false), s.forecastCards.first())
    }

    @Test fun aBrokenListFallsBackToTheDefault() {
        assertEquals(ForecastCards.DEFAULT, decode("null").forecastCards)
        assertEquals(ForecastCards.DEFAULT, decode("""{"id":"sun"}""").forecastCards)
        assertEquals(ForecastCards.DEFAULT, decode("[]").forecastCards)
    }

    @Test fun dryDayKeepsTheDefaultOrder() {
        assertEquals(listOf(NOWCAST, HOURLY, DAILY, DETAILS, SUN, RADAR, MODELS), ForecastCards.order(ForecastCards.DEFAULT, wet = false))
    }

    @Test fun wetDayMovesTheMapRightAfterTheDailyCard() {
        // As before cards could be ordered: rain soon, hourly, 14-day, then the map.
        assertEquals(listOf(NOWCAST, HOURLY, DAILY, RADAR, DETAILS, SUN, MODELS), ForecastCards.order(ForecastCards.DEFAULT, wet = true))
        val noNowcast = ForecastCards.order(ForecastCards.DEFAULT, wet = true) { it != NOWCAST }
        assertEquals(listOf(HOURLY, DAILY, RADAR, DETAILS, SUN, MODELS), noNowcast)
    }

    @Test fun wetDayWithTheDailyCardHiddenPutsTheMapInItsPlace() {
        val hidden = ForecastCards.setVisible(ForecastCards.DEFAULT, DAILY, false)
        assertEquals(listOf(NOWCAST, HOURLY, RADAR, DETAILS, SUN, MODELS), ForecastCards.order(hidden, wet = true))
        assertEquals(listOf(NOWCAST, HOURLY, DETAILS, SUN, RADAR, MODELS), ForecastCards.order(hidden, wet = false))
    }

    @Test fun wetDayFollowsAMovedDailyCard() {
        val cards = ForecastCards.move(ForecastCards.move(ForecastCards.DEFAULT, DAILY, -1), DAILY, -1)
        assertEquals(listOf(DAILY, NOWCAST, HOURLY, DETAILS, SUN, RADAR, MODELS), cards.map { it.id })
        assertEquals(listOf(DAILY, RADAR, NOWCAST, HOURLY, DETAILS, SUN, MODELS), ForecastCards.order(cards, wet = true))
    }

    @Test fun mapAboveTheDailyCardNeverMovesDown() {
        var cards = ForecastCards.DEFAULT
        repeat(5) { cards = ForecastCards.move(cards, RADAR, -1) }
        assertEquals(RADAR, cards.first().id)
        assertEquals(listOf(RADAR, NOWCAST, HOURLY, DAILY, DETAILS, SUN, MODELS), ForecastCards.order(cards, wet = true))
        // Moved to just above the 14-day card, it stays there.
        val near = ForecastCards.move(ForecastCards.move(ForecastCards.move(ForecastCards.DEFAULT, RADAR, -1), RADAR, -1), RADAR, -1)
        assertEquals(listOf(NOWCAST, HOURLY, RADAR, DAILY, DETAILS, SUN, MODELS), ForecastCards.order(near, wet = true))
    }

    @Test fun hiddenMapStaysHiddenWhenWet() {
        val cards = ForecastCards.setVisible(ForecastCards.DEFAULT, RADAR, false)
        assertEquals(listOf(NOWCAST, HOURLY, DAILY, DETAILS, SUN, MODELS), ForecastCards.order(cards, wet = true))
    }

    @Test fun hiddenAndUnavailableCardsAreLeftOut() {
        val cards = ForecastCards.setVisible(ForecastCards.DEFAULT, DETAILS, false)
        assertEquals(listOf(HOURLY, DAILY, SUN, RADAR), ForecastCards.order(cards, wet = false) { it != NOWCAST && it != MODELS })
    }

    @Test fun userOrderIsKept() {
        var cards = ForecastCards.move(ForecastCards.DEFAULT, MODELS, -1)
        cards = ForecastCards.move(cards, DAILY, -1)
        assertEquals(listOf(NOWCAST, DAILY, HOURLY, DETAILS, SUN, MODELS, RADAR), ForecastCards.order(cards, wet = false))
    }

    @Test fun moveStopsAtTheEnds() {
        assertEquals(ForecastCards.DEFAULT, ForecastCards.move(ForecastCards.DEFAULT, NOWCAST, -1))
        assertEquals(ForecastCards.DEFAULT, ForecastCards.move(ForecastCards.DEFAULT, MODELS, 1))
    }
}
