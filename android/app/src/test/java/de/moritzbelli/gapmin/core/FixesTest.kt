package de.moritzbelli.gapmin.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Regression tests for the review of 29.11.2026 (docs in the Gapmin project: code-review-2026-11-29). */
class FixesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun ts(date: String, h: Int, m: Int = 0) = LocalDate.parse(date).atTime(h, m).atZone(berlin).toEpochSecond()

    @Test
    fun runningTotalsBecomePerSampleValues() {
        val c = Cumulative(berlin)
        // a day starts with a counter that already holds the steps since midnight
        assertEquals(120L, c.delta(ts("2026-11-28", 8, 0), 120))
        assertEquals(30L, c.delta(ts("2026-11-28", 8, 1), 150))
        assertNull(c.delta(ts("2026-11-28", 8, 2), -1)) // not measured
        assertEquals(10L, c.delta(ts("2026-11-28", 8, 3), 160))
        assertEquals(0L, c.delta(ts("2026-11-28", 23, 59), 160))
        // midnight reset: the counter goes down
        assertEquals(5L, c.delta(ts("2026-11-29", 0, 1), 5))
        // new day after a long gap without a lower value (watch off overnight): still a new counter
        val g = Cumulative(berlin)
        g.delta(ts("2026-11-28", 21, 0), 9000)
        assertEquals(12000L, g.delta(ts("2026-11-29", 10, 0), 12000))
        // the sample stamped 00:00 still belongs to the day before
        val h = Cumulative(berlin)
        h.delta(ts("2026-11-28", 23, 59), 9000)
        assertEquals(10L, h.delta(ts("2026-11-29", 0, 0), 9010))
    }

    @Test
    fun sparseRecordsAndClockChanges() {
        // the watch writes a record only every few minutes: 1200 steps in 5 minutes are real, not a glitch
        val c = Cumulative.steps(berlin)
        c.delta(ts("2026-11-29", 9, 0), 1000)
        assertEquals(1200L, c.delta(ts("2026-11-29", 9, 5), 2200))
        // but 5000 steps in one minute are
        assertNull(c.delta(ts("2026-11-29", 9, 6), 7200))
        // the next monitoring file lacks the running counter: the sum drops and grows on from there (as Gadgetbridge counts it)
        val k = Cumulative.steps(berlin)
        val t0 = ts("2026-11-28", 9, 0)
        // file 1: walking 2000 + running 9000; file 2: only walking, 2000 -> 9000
        val seq = listOf(t0 to 2000L, t0 + 3600 to 11000L, t0 + 7200 to 2100L) + (1..70).map { t0 + 7200 + it * 60L to 2100L + it * 100 }
        val sum = seq.mapNotNull { (t, v) -> k.delta(t, v) }.sum()
        assertEquals(11000L + 7000L, sum)
        // the missing counter comes back: its steps were counted already, the jump is not counted again
        assertNull(k.delta(seq.last().first + 60, 9100L + 9000L))
        assertEquals(50L, k.delta(seq.last().first + 120, 18150L))
        // a watch with a wrong time zone restarts its counter at 01:00 local: the lower total adds nothing, then it counts on
        val z = Cumulative.steps(berlin)
        z.delta(ts("2026-11-29", 0, 58), 9000)
        z.delta(ts("2026-11-29", 0, 59), 9002)
        assertEquals(0L, z.delta(ts("2026-11-29", 1, 0), 4))
        assertEquals(6L, z.delta(ts("2026-11-29", 1, 1), 10))
    }

    @Test
    fun storedRunningTotalsAreConvertedOnUpgrade() {
        val db = JdbcSql.open(null)
        Schema.migrate(db)
        db.exec("UPDATE meta SET value = '2' WHERE key = 'schema_version'")
        val t0 = ts("2026-11-28", 9)
        for ((i, v) in listOf(100L, 160L, -1L, 200L, 260L).withIndex()) {
            db.exec("INSERT INTO minute_samples VALUES ('dev', ?, 60, ?, 10, 0, ?, ?)", listOf(t0 + i * 60, v, if (v < 0) -1 else v * 70, if (v < 0) -1 else v / 20))
        }
        Schema.migrate(db)
        val steps = db.query("SELECT steps FROM minute_samples ORDER BY ts").map { it[0].lng() }
        assertEquals(listOf(100L, 60L, null, 40L, 60L), steps)
        assertEquals(260.0, Health.listDays(db, 100_000, berlin).first().steps!!, 1e-9)
        assertEquals(Schema.VERSION.toString(), db.one("SELECT value FROM meta WHERE key = 'schema_version'").str())
        db.close()
    }

    @Test
    fun stageSamplesMarkTheEndOfTheStage() {
        val bed = ts("2026-11-29", 0, 0)
        fun at(min: Int) = bed + min * 60L
        // start event at 0, then: light until 20, awake until 25 (5 min), light until 200 (175 min), REM until 260, awake until 263
        val ev = listOf(
            StageEvent(at(20), Stage.LIGHT), StageEvent(at(25), Stage.AWAKE), StageEvent(at(200), Stage.LIGHT),
            StageEvent(at(260), Stage.REM), StageEvent(at(263), Stage.AWAKE),
        )
        val m = Sleep.nightMetrics(ev, start = bed)!!
        assertEquals(bed, m.bed)
        assertEquals(195.0, m.lightMin, 1e-9)
        assertEquals(60.0, m.remMin, 1e-9)
        assertEquals(8.0, m.awakeMin, 1e-9)
        assertEquals(5.0, m.wasoMin, 1e-9) // only the awakening between falling asleep and the last waking
        assertEquals(at(260), m.wake)
        assertEquals(263.0, m.tibMin, 1e-9)
        // without a start event the first interval is unknown
        val n = Sleep.nightMetrics(ev)!!
        assertEquals(at(20), n.bed)
        assertEquals(175.0, n.lightMin, 1e-9)
        // unmeasurable is a gap, not awake
        val u = Sleep.nightMetrics(listOf(StageEvent(at(60), Stage.LIGHT), StageEvent(at(90), Stage.UNMEASURABLE), StageEvent(at(150), Stage.DEEP)), start = bed)!!
        assertEquals(0.0, u.awakeMin, 1e-9)
        assertEquals(120.0, u.tibMin, 1e-9)
    }

    @Test
    fun localDaysFollowTheTimeZoneRules() {
        val db = JdbcSql.open(null)
        Schema.migrate(db)
        // 00:30 local in winter (UTC+1) and in summer (UTC+2): both belong to that local day, not to the day before
        for (t in listOf(ts("2026-01-15", 0, 30), ts("2026-07-15", 0, 30), ts("2026-03-29", 3, 30), ts("2026-10-25", 2, 30))) {
            db.exec("INSERT INTO minute_samples VALUES ('dev', ?, 60, 10, 0, 0, 0, 0)", listOf(t))
        }
        val sql = Health.localDaySql(berlin, ts("2025-12-01", 0), ts("2026-12-01", 0))
        val days = db.query("SELECT $sql FROM minute_samples ORDER BY ts").map { it[0].str() }
        assertEquals(listOf("2026-01-15", "2026-03-29", "2026-07-15", "2026-10-25"), days)
        db.close()
    }

    @Test
    fun exportDuplicatesOfWatchActivitiesAreRemoved() {
        val db = JdbcSql.open(null)
        Schema.migrate(db)
        val t = ts("2026-11-28", 17)
        fun act(id: String, dev: String, start: Long, sport: String) =
            db.exec("INSERT INTO activities (id, device_id, sport, start_ts, distance_m) VALUES (?,?,?,?,5000)", listOf(id, dev, sport, start))
        act("AA:$t", "AA", t, "running")
        act("${GarminExport.DEVICE}:${t + 40}", GarminExport.DEVICE, t + 40, "trail_running") // same run, other run sport
        act("${GarminExport.DEVICE}:${t - 7200}", GarminExport.DEVICE, t - 7200, "running") // different run
        act("${GarminExport.DEVICE}:${t + 10}x", GarminExport.DEVICE, t + 10, "cycling") // other sport
        assertEquals(1, dedupeActivities(db))
        assertEquals(3L, db.one("SELECT COUNT(*) FROM activities").lng())
        db.close()
    }

    @Test
    fun loadAveragesStartAtTheFirstWeeksMean() {
        val acts = (0 until 60).filter { it % 2 == 0 }.map { d ->
            TrainingActivity("a$d", "running", RunCategory.EASY, d * 86400L, 20000L + d, 3600.0, 10000.0, 150.0, 175.0, 0.0, null)
        }
        val t = Training.summarize(acts, emptyList(), today = 20000L + 59)!!
        // steady training: the ratio stays near 1 instead of starting far above it
        val acwr = t.days.mapNotNull { it.acwr }
        assertTrue(acwr.isNotEmpty() && acwr.all { it in 0.7..1.4 })
        assertNull(t.days[26].acwr)
    }

    @Test
    fun trendErrorAccountsForAutocorrelation() {
        // a slow wave around a small slope: residuals are strongly autocorrelated
        val pts = (0 until 60).map { it.toDouble() to 0.01 * it + kotlin.math.sin(it / 6.0) }
        val tr = Stat.trend(pts)!!
        val naive = run {
            val mx = pts.map { it.first }.average(); val my = pts.map { it.second }.average()
            val sxx = pts.sumOf { (it.first - mx) * (it.first - mx) }
            val res = pts.sumOf { (x, y) -> val e = y - (my + tr.slope * (x - mx)); e * e } / (pts.size - 2)
            kotlin.math.sqrt(res / sxx)
        }
        assertTrue(tr.se > 2 * naive)
    }
}
