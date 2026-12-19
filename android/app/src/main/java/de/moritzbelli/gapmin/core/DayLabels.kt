package de.moritzbelli.gapmin.core

/**
 * Manual markers of a day that the watch cannot see but that move HRV, resting heart rate and sleep:
 * illness, alcohol, travel / time shift and the number of coffees. Stored per local calendar date in `day_labels`;
 * a day without any marker has no row.
 */
data class DayLabel(
    val sick: Boolean = false,
    val alcohol: Boolean = false,
    val travel: Boolean = false,
    val coffee: Int = 0,
) {
    val isEmpty: Boolean get() = !sick && !alcohol && !travel && coffee <= 0

    companion object { const val MAX_COFFEE = 20 }
}

object DayLabels {
    /** All markers by date (YYYY-MM-DD). */
    fun load(db: Sql): Map<String, DayLabel> {
        val out = HashMap<String, DayLabel>()
        db.forEach("SELECT date, sick, alcohol, travel, coffee FROM day_labels") { r ->
            val date = r[0].str() ?: return@forEach
            out[date] = DayLabel(
                sick = (r[1].lng() ?: 0L) != 0L,
                alcohol = (r[2].lng() ?: 0L) != 0L,
                travel = (r[3].lng() ?: 0L) != 0L,
                coffee = (r[4].lng() ?: 0L).toInt().coerceIn(0, DayLabel.MAX_COFFEE),
            )
        }
        return out
    }

    /** Saves the markers of one day; an empty set removes the row. */
    fun save(db: Sql, date: String, label: DayLabel) {
        if (label.isEmpty) {
            db.exec("DELETE FROM day_labels WHERE date = ?", listOf(date))
            return
        }
        db.exec(
            "INSERT OR REPLACE INTO day_labels (date, sick, alcohol, travel, coffee) VALUES (?,?,?,?,?)",
            listOf(date, if (label.sick) 1 else 0, if (label.alcohol) 1 else 0, if (label.travel) 1 else 0, label.coffee.coerceIn(0, DayLabel.MAX_COFFEE)),
        )
    }
}
