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
        val c = Cumulative.steps()
        assertEquals(120L, c.delta(ts("2026-11-28", 8, 0), 120))
        assertEquals(30L, c.delta(ts("2026-11-28", 8, 1), 150))
        assertNull(c.delta(ts("2026-11-28", 8, 2), -1)) // not measured
        assertEquals(10L, c.delta(ts("2026-11-28", 8, 3), 160))
        assertEquals(0L, c.delta(ts("2026-11-28", 23, 59), 160))
    }

    @Test
    fun countsLikeGadgetbridge() {
        // excerpt of a real export (Forerunner 265, watch clock one hour ahead): the counter restarts at 01:00, not at midnight
        val rows = listOf(
            ts("2026-11-28", 0, 0) to 3504L, ts("2026-11-28", 1, 0) to 3543L, ts("2026-11-28", 9, 31) to 15L,
            ts("2026-11-28", 15, 29) to 1430L, ts("2026-11-28", 15, 30) to 2825L, ts("2026-11-28", 23, 59) to 18364L,
            ts("2026-11-29", 0, 2) to 18364L, ts("2026-11-29", 1, 0) to 18480L, ts("2026-11-29", 1, 13) to 36L,
            ts("2026-11-29", 10, 0) to 3839L,
        )
        val c = Cumulative.steps()
        c.delta(ts("2026-11-27", 23, 59), 3504) // the day before (warm-up)
        val perDay = HashMap<java.time.LocalDate, Long>()
        for ((t, v) in rows) {
            val day = java.time.Instant.ofEpochSecond(t - 1).atZone(berlin).toLocalDate()
            perDay.merge(day, c.delta(t, v) ?: 0, Long::plus)
        }
        // Gadgetbridge shows 18388 and 3919 steps for these days
        assertEquals(18388L, perDay[java.time.LocalDate.of(2026, 11, 28)])
        assertEquals(3919L, perDay[java.time.LocalDate.of(2026, 11, 29)])
    }

    /** Minimal FIT file: monitoring_info (local offset) and monitoring records (ts, activity type, distance in cm). */
    private fun monitorFit(offsetS: Long, recs: List<Triple<Long, Int, Long>>): ByteArray {
        val epoch = 631065600L
        val body = java.io.ByteArrayOutputStream()
        fun u(v: Long, n: Int) { for (k in 0 until n) body.write(((v shr (8 * k)) and 0xFF).toInt()) }
        // definition local 0: monitoring_info (103): 253 u32, 0 u32
        body.write(0x40); body.write(0); body.write(0); u(103, 2); body.write(2)
        body.write(253); body.write(4); body.write(0x86); body.write(0); body.write(4); body.write(0x86)
        val t0 = recs.first().first - epoch
        body.write(0x00); u(t0, 4); u(t0 + offsetS, 4)
        // definition local 1: monitoring (55): 253 u32, 5 u8, 2 u32
        body.write(0x41); body.write(0); body.write(0); u(55, 2); body.write(3)
        body.write(253); body.write(4); body.write(0x86); body.write(5); body.write(1); body.write(0); body.write(2); body.write(4); body.write(0x86)
        for ((t, type, cm) in recs) { body.write(0x01); u(t - epoch, 4); body.write(type); u(cm, 4) }
        val data = body.toByteArray()
        val h = java.io.ByteArrayOutputStream()
        h.write(14); h.write(0x20); h.write(0); h.write(0)
        for (k in 0 until 4) h.write((data.size shr (8 * k)) and 0xFF)
        h.write(".FIT".toByteArray()); h.write(0); h.write(0)
        return h.toByteArray() + data + byteArrayOf(0, 0)
    }

    @Test
    fun distanceFollowsEveryActivityTypeOfTheMonitoringFiles() {
        val walk = 6; val run = 1
        val t = ts("2026-11-28", 10)
        // file 1: walking 1 km, running 5 km; file 2 lacks the running record and repeats an older walking total
        val f1 = monitorFit(3600, listOf(Triple(t, walk, 100_000L), Triple(t + 600, run, 500_000L)))
        val f2 = monitorFit(3600, listOf(Triple(t + 3600, walk, 90_000L), Triple(t + 4200, walk, 250_000L)))
        // next watch day: the walking total starts over
        val f3 = monitorFit(3600, listOf(Triple(ts("2026-11-29", 9), walk, 30_000L)))
        val inc = Monitor.distanceIncrements(listOf(f1, f2, f3), 0)
        assertEquals(100_000L + 500_000L + 150_000L + 30_000L, inc.values.sum())
        assertEquals(30_000L, inc[ts("2026-11-29", 9)])
        // with a window: earlier records only set the totals
        val w = Monitor.distanceIncrements(listOf(f1, f2, f3), t + 3000)
        assertEquals(150_000L + 30_000L, w.values.sum())
    }

    @Test
    fun timestamp16CountsOnFromTheLastFullTimestamp() {
        val epoch = 631065600L
        val last = epoch + 1_164_874_620L
        val low = (last - epoch) and 0xFFFF
        assertEquals(last + 60, Fit.fromTs16(last, (low + 60) and 0xFFFF))
        // across the 16-bit wrap
        val nearWrap = epoch + 0x1_0000L * 20_000 - 30
        assertEquals(nearWrap + 90, Fit.fromTs16(nearWrap, ((nearWrap - epoch) + 90) and 0xFFFF))
        // watch clock set back by an hour: the record lies before the last full timestamp, not 17 h ahead
        assertEquals(last - 3600, Fit.fromTs16(last, (low - 3600) and 0xFFFF))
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
