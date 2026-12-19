package de.moritzbelli.gapmin.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayLabelsTest {
    @Test
    fun saveLoadAndRemove() {
        val db = JdbcSql.open(null)
        Schema.migrate(db)
        assertTrue(DayLabels.load(db).isEmpty())

        DayLabels.save(db, "2026-12-19", DayLabel(sick = true, coffee = 3))
        DayLabels.save(db, "2026-12-18", DayLabel(alcohol = true, travel = true))
        val all = DayLabels.load(db)
        assertEquals(DayLabel(sick = true, coffee = 3), all["2026-12-19"])
        assertEquals(DayLabel(alcohol = true, travel = true), all["2026-12-18"])

        // overwriting and clearing: a day without any marker has no row
        DayLabels.save(db, "2026-12-19", DayLabel(coffee = 1))
        assertEquals(DayLabel(coffee = 1), DayLabels.load(db)["2026-12-19"])
        DayLabels.save(db, "2026-12-19", DayLabel())
        assertEquals(setOf("2026-12-18"), DayLabels.load(db).keys)
        db.close()
    }

    @Test
    fun existingDatabaseGetsTheTable() {
        // the schema is applied on every start with CREATE IF NOT EXISTS: older databases gain day_labels without a version step
        val db = JdbcSql.open(null)
        Schema.migrate(db)
        db.exec("DROP TABLE day_labels")
        Schema.migrate(db)
        DayLabels.save(db, "2026-12-19", DayLabel(sick = true))
        assertEquals(true, DayLabels.load(db)["2026-12-19"]?.sick)
        db.close()
    }
}
