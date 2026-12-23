package app.rainerr.weather.domain

/** The detail tiles, by the name under which a hidden one is kept in the settings. */
enum class DetailTile(val label: String) {
    FEELS_LIKE("Feels like"), HUMIDITY("Humidity"), WIND("Wind"), UV("UV index"), AIR_QUALITY("Air quality"),
    RAIN("Rain today"), DRY_SPELL("Dry spell"), RIDING("Riding"), PRESSURE("Pressure"), VISIBILITY("Visibility");

    companion object {
        /** The tiles named in [names], in their usual order; names this version does not know are left out. */
        fun of(names: Set<String>): List<DetailTile> = entries.filter { it.name in names }
    }
}

object DetailTiles {
    /**
     * How many of [count] tiles go in each row, so that every row is filled from edge to edge and no tile
     * is left alone on the last one. With two [columns] an odd number ends in a row of three smaller tiles,
     * when [threeFit]. With more columns the rows differ by one tile at most: ten in three columns are
     * 3, 3, 2 and 2.
     */
    fun rows(count: Int, columns: Int, threeFit: Boolean = true): List<Int> {
        if (count <= 0) return emptyList()
        val pairs = columns <= 2
        val rows = if (pairs && threeFit) maxOf(1, count / 2) else (count + columns - 1) / columns
        val each = count / rows
        val extra = count % rows
        return List(rows) { i -> each + if (if (pairs && threeFit) i >= rows - extra else i < extra) 1 else 0 }
    }
}
