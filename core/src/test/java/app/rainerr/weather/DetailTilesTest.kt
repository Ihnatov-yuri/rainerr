package app.rainerr.weather

import app.rainerr.weather.data.AppSettings
import app.rainerr.weather.domain.DetailTile
import app.rainerr.weather.domain.DetailTiles
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailTilesTest {
    @Test
    fun anOddNumberOfLargeTilesEndsInARowOfThree() {
        assertEquals(listOf(2, 2, 2, 3), DetailTiles.rows(9, 2))
        assertEquals(listOf(2, 2, 2, 2, 2), DetailTiles.rows(10, 2))
        assertEquals(listOf(3), DetailTiles.rows(3, 2))
        // Too narrow for three, as with a very large font: the last one takes the row.
        assertEquals(listOf(2, 2, 1), DetailTiles.rows(5, 2, threeFit = false))
    }

    @Test
    fun noTileIsLeftAloneWithMoreColumns() {
        assertEquals(listOf(3, 3, 2, 2), DetailTiles.rows(10, 3))
        assertEquals(listOf(3, 2, 2), DetailTiles.rows(7, 3))
        assertEquals(listOf(3, 3, 3), DetailTiles.rows(9, 4))
        for (columns in 2..5) for (count in 1..10) {
            val rows = DetailTiles.rows(count, columns)
            assertEquals("$count in $columns", count, rows.sum())
            assertTrue("$count in $columns: $rows", count == 1 || rows.all { it in 2..maxOf(3, columns) })
        }
        assertTrue(DetailTiles.rows(0, 2).isEmpty())
    }

    @Test
    fun hiddenTilesSurviveOlderAndNewerSettings() {
        val json = Json { ignoreUnknownKeys = true }
        assertTrue(json.decodeFromString<AppSettings>("{}").hiddenTiles.isEmpty())
        val s = json.decodeFromString<AppSettings>("""{"hiddenTiles":["WIND","POLLEN","FEELS_LIKE"]}""")
        assertEquals(listOf(DetailTile.FEELS_LIKE, DetailTile.WIND), DetailTile.of(s.hiddenTiles))
        assertEquals(s, json.decodeFromString<AppSettings>(json.encodeToString(AppSettings.serializer(), s)))
    }
}
