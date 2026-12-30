package de.moritzbelli.gapmin.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Sleep the watch did not record with stages: naps it detected itself, and stretches only Gapmin finds (asked, then counted). */
class SleepEstimateTest {
    private val zone = ZoneId.systemDefault()
    private val day0 = LocalDate.parse("2026-12-01")
    private fun ts(day: Int, h: Int, m: Int = 0) = day0.plusDays(day.toLong()).atTime(h, m).atZone(zone).toEpochSecond()
    private fun metric(db: Sql, k: String, t: Long, v: Double) =
        db.exec("INSERT OR REPLACE INTO metric_samples (metric, device_id, ts, value) VALUES (?, 'w', ?, ?)", listOf(k, t, v))

    /** Body state of a minute: heart rate, steps, stress (null = moving, not measured), Body Battery change per minute. */
    private class State(val hr: Int, val steps: Int, val stress: Double?, val bb: Double)
    private val asleep = State(50, 0, 12.0, 0.1)
    private val desk = State(66, 0, 35.0, -0.05)
    private val walking = State(90, 60, null, -0.1)

    /**
     * Eight days, nights recorded 00:06 to 08:25; desk by day with a walk every hour. `extra` overrides stretches.
     * Heart rate varies by ±2 bpm.
     */
    private fun db(extra: List<Pair<LongRange, State>> = emptyList()): Sql {
        val db = JdbcSql.open(null).also { Schema.migrate(it) }
        db.transaction {
            var bb = 50.0
            var t = ts(0, 0)
            while (t < ts(8, 0)) {
                val clock = SleepJob.localClock(t, zone).minutes
                val s = extra.firstOrNull { t in it.first }?.second ?: when {
                    clock in 6.0..505.0 -> asleep
                    clock % 60 < 5 -> walking
                    else -> desk
                }
                val hr = s.hr + ((t / 60 * 7919) % 5).toInt() - 2
                db.exec("INSERT INTO minute_samples (device_id, ts, hr, steps) VALUES ('w', ?, ?, ?)", listOf(t, hr, s.steps))
                bb = (bb + s.bb).coerceIn(5.0, 100.0)
                if (t % 180 == 0L) {
                    s.stress?.let { metric(db, "stress", t, it) }
                    metric(db, "body_battery", t, Math.rint(bb))
                }
                t += 60
            }
            for (d in 0 until 8) {
                metric(db, "sleep_event", ts(d, 0, 6), 0.0)
                metric(db, "sleep_stage", ts(d, 2, 0), 2.0)
                metric(db, "sleep_stage", ts(d, 4, 0), 3.0)
                metric(db, "sleep_stage", ts(d, 6, 30), 2.0)
                metric(db, "sleep_stage", ts(d, 8, 25), 4.0)
            }
        }
        SleepJob.recompute(db, 0)
        SleepEstimate.update(db)
        return db
    }

    private fun near(expected: Long, actual: Long) = assertTrue("${(actual - expected) / 60} min off", abs(actual - expected) <= 5 * 60)

    @Test
    fun anOrdinaryDayHasNoPossibleSleep() {
        val db = db()
        assertEquals(8, Repo.listNights(db).size)
        assertEquals(emptyList<PossibleSleep>(), SleepEstimate.list(db))
        db.close()
    }

    @Test
    fun aMissedNapIsAskedAndCountsOnlyAfterConfirmation() {
        val db = db(listOf(ts(6, 14, 10)..ts(6, 15, 0) to asleep))
        val x = SleepEstimate.list(db).single()
        near(ts(6, 14, 10), x.startTs); near(ts(6, 15, 0), x.endTs)
        assertEquals(SleepEstimate.OPEN, x.status)
        val night = x.nightOf(Repo.listNights(db))
        assertEquals("2026-12-07", night)
        val before = Repo.listNights(db)
        assertEquals(0, Repo.listNaps(db).size)

        SleepEstimate.decide(db, x.deviceId, x.startTs, SleepEstimate.CONFIRMED)
        val nap = Repo.listNaps(db).single()
        assertEquals(night, nap.date)
        assertEquals(SleepJob.SOURCE_CONFIRMED, nap.source)
        assertEquals(x.minutes, nap.tstMin, 0.01)
        assertEquals(0.0, nap.deepMin + nap.lightMin + nap.remMin, 0.0)
        assertEquals(nap.tstMin, Repo.listNights(db).single { it.night == night }.napMin, 0.01)

        // the next import neither asks again nor forgets the answer
        SleepJob.recompute(db, ts(6, 0)); SleepEstimate.update(db)
        assertEquals(SleepEstimate.CONFIRMED, SleepEstimate.list(db).single().status)
        assertEquals(1, Repo.listNaps(db).size)

        SleepEstimate.decide(db, x.deviceId, x.startTs, SleepEstimate.REJECTED)
        SleepEstimate.update(db)
        assertEquals(SleepEstimate.REJECTED, SleepEstimate.list(db).single().status)
        assertEquals(0, Repo.listNaps(db).size)
        assertEquals(before.map { listOf(it.night, it.score, it.tstMin, it.bedTs) }, Repo.listNights(db).map { listOf(it.night, it.score, it.tstMin, it.bedTs) })
        db.close()
    }

    @Test
    fun theMissedFirstHalfOfANightJoinsItOnceConfirmed() {
        // asleep 21:00 to 22:40, up again, recording from 00:06 on: 86 min apart
        val db = db(listOf(ts(6, 21, 0)..ts(6, 22, 40) to asleep))
        val x = SleepEstimate.list(db).single()
        near(ts(6, 21, 0), x.startTs)
        val before = Repo.listNights(db).single { it.night == "2026-12-08" }
        assertEquals("2026-12-08", x.nightOf(Repo.listNights(db)))

        SleepEstimate.decide(db, x.deviceId, x.startTs, SleepEstimate.CONFIRMED)
        val n = Repo.listNights(db).single { it.night == "2026-12-08" }
        assertEquals(8, Repo.listNights(db).size)
        assertEquals(0, Repo.listNaps(db).size)
        assertEquals(x.startTs, n.bedTs)
        assertEquals(before.tstMin + x.minutes, n.tstMin, 0.01)
        assertEquals((ts(7, 0, 6) - x.endTs) / 60.0, n.wasoMin, 0.01)
        assertEquals(x.minutes, n.unstagedMin, 1.0)
        // the share of the stages refers to the part with stages, so it does not change
        assertEquals(before.components[Component.STAGES]!!, n.components[Component.STAGES]!!, 1e-9)
        assertEquals("2026-12-08", x.nightOf(Repo.listNights(db)))

        SleepEstimate.decide(db, x.deviceId, x.startTs, SleepEstimate.OPEN)
        val undone = Repo.listNights(db).single { it.night == "2026-12-08" }
        assertEquals(before.bedTs, undone.bedTs)
        assertEquals(before.score, undone.score)
        db.close()
    }

    @Test
    fun aLongConfirmedSleepOnADayWithoutANightDisappearsWithItsConfirmation() {
        val db = db()
        db.exec("INSERT INTO sleep_estimates (device_id, start_ts, end_ts, status) VALUES ('w', ?, ?, 0)", listOf(ts(9, 1), ts(9, 6)))
        SleepEstimate.decide(db, "w", ts(9, 1), SleepEstimate.CONFIRMED)
        val n = Repo.listNights(db).first()
        assertEquals("2026-12-10", n.night)
        assertEquals(300.0, n.tstMin, 0.01)
        assertNull(n.components[Component.STAGES])
        SleepEstimate.decide(db, "w", ts(9, 1), SleepEstimate.REJECTED)
        assertEquals("2026-12-08", Repo.listNights(db).first().night)
        db.close()
    }

    @Test
    fun quietButAwakeStretchesAreNotAsked() {
        // calm heart rate, but stress above the resting range / Body Battery falling / walking about / rest that leads into the night
        assertEquals(0, SleepEstimate.list(db(listOf(ts(6, 14)..ts(6, 15) to State(51, 0, 40.0, 0.1)))).size)
        assertEquals(0, SleepEstimate.list(db(listOf(ts(6, 14)..ts(6, 15) to State(51, 0, 12.0, -0.1)))).size)
        assertEquals(0, SleepEstimate.list(db(listOf(ts(6, 14)..ts(6, 15) to State(51, 20, 12.0, 0.1)))).size)
        assertEquals(0, SleepEstimate.list(db(listOf(ts(6, 23)..ts(7, 0, 10) to asleep))).size)
        assertEquals(0, SleepEstimate.list(db(listOf(ts(6, 14)..ts(6, 14, 12) to asleep))).size)
    }

    @Test
    fun aNapTheWatchDetectedIsShownWithoutAskingAndReplacesAnEstimate() {
        val db = db(listOf(ts(6, 14, 10)..ts(6, 15, 0) to asleep))
        val x = SleepEstimate.list(db).single()
        SleepEstimate.decide(db, x.deviceId, x.startTs, SleepEstimate.CONFIRMED)
        metric(db, "nap", ts(6, 14, 12), 45.0)
        SleepJob.recompute(db, ts(6, 14)); SleepEstimate.update(db)
        val nap = Repo.listNaps(db).single()
        assertEquals(SleepJob.SOURCE_WATCH, nap.source)
        assertEquals(45.0, nap.tstMin, 0.01)
        db.close()
    }

    @Test
    fun aNapGetsEstimatedStagesFromTheUsersNightsAndTheyNeverCount() {
        val db = db()
        // the heart rate of the nights follows their stages: light 52, deep 46, REM 58
        for (d in 0 until 8) {
            for ((a, b, hr) in listOf(Triple(ts(d, 2), ts(d, 4), 46), Triple(ts(d, 6, 30), ts(d, 8, 25), 58))) {
                db.exec("UPDATE minute_samples SET hr = ? + (ts / 60) % 2 WHERE ts >= ? AND ts < ?", listOf(hr, a, b))
            }
        }
        db.exec("UPDATE minute_samples SET hr = 52 + (ts / 60) % 2 WHERE ts >= ? AND ts < ?", listOf(ts(6, 14), ts(6, 14, 30)))
        db.exec("UPDATE minute_samples SET hr = 46 + (ts / 60) % 2 WHERE ts >= ? AND ts < ?", listOf(ts(6, 14, 30), ts(6, 15)))
        metric(db, "nap", ts(6, 14), 60.0)
        SleepJob.recompute(db, 0)
        val nap = Repo.listNaps(db).single()
        assertEquals(60, nap.estimate.sumOf { it.durMin })
        assertEquals(Stage.LIGHT, nap.estimate.first().stage)
        assertTrue(nap.estimate.any { it.stage == Stage.DEEP })
        assertTrue(nap.fit!!.agreement > nap.fit!!.alwaysLight)
        assertEquals(0.0, nap.deepMin + nap.lightMin + nap.remMin, 0.0)

        // a night with little deep sleep: the deep sleep of the nap makes up for some of it, once
        db.exec("UPDATE metric_samples SET ts = ? WHERE metric = 'sleep_stage' AND ts = ?", listOf(ts(6, 3, 20), ts(6, 2)))
        SleepJob.recompute(db, 0)
        fun night() = Repo.listNights(db).single { it.night == "2026-12-07" }
        val with = night()
        assertTrue(with.napStages!!.deep > 0)
        assertEquals(40.0, with.deepMin, 1.0)
        SleepJob.recompute(db, ts(7, 0))
        assertEquals(with.score, night().score)
        db.exec("DELETE FROM metric_samples WHERE metric = 'nap'")
        SleepJob.recompute(db, 0)
        assertNull(night().napStages)
        assertTrue(with.components[Component.STAGES]!! > night().components[Component.STAGES]!!)
        db.close()
    }

    @Test
    fun theUpgradeEstimatesNapsWithoutComputingAllNightsAgain() {
        val db = db()
        metric(db, "nap", ts(6, 14), 60.0)
        SleepJob.recompute(db, 0)
        db.exec("UPDATE sleep_nights SET tst_min = 1 WHERE night = '2026-12-02'")
        db.exec("UPDATE meta SET value = '10' WHERE key = 'schema_version'")
        Schema.migrate(db)
        assertEquals(1.0, Repo.listNights(db).single { it.night == "2026-12-02" }.tstMin, 0.0)
        assertEquals(60, Repo.listNaps(db).single().estimate.sumOf { it.durMin })
        db.close()
    }

    @Test
    fun aLightNapNeverCostsStagePoints() {
        val night = Sleep.stageMinutes(90.0, 280.0, 100.0, Sleep.NapStages(0.0, 60.0, 0.0))
        assertEquals(Triple(90.0, 280.0, 100.0), night)
    }

    @Test
    fun noStagesAreEstimatedFromTooFewNights() {
        val db = db()
        db.exec("DELETE FROM metric_samples WHERE metric = 'sleep_stage' AND ts < ?", listOf(ts(5, 0)))
        db.exec("DELETE FROM sleep_nights")
        metric(db, "nap", ts(6, 14), 60.0)
        SleepJob.recompute(db, 0)
        assertEquals(0, Repo.listNaps(db).single().estimate.size)
        db.close()
    }

    @Test
    fun napsAreReadFromTheGadgetbridgeTable() {
        val f = java.io.File.createTempFile("gapmin", ".sqlite").also { it.delete() }
        JdbcSql.open(f).also { gb ->
            gb.exec("CREATE TABLE DEVICE (_id INTEGER PRIMARY KEY, NAME TEXT, MANUFACTURER TEXT, IDENTIFIER TEXT, MODEL TEXT)")
            gb.exec("INSERT INTO DEVICE VALUES (1, 'FR265', 'Garmin', 'w', 'FR265')")
            gb.exec("CREATE TABLE GARMIN_NAP_SAMPLE (TIMESTAMP INTEGER, DEVICE_ID INTEGER, USER_ID INTEGER, END_TIMESTAMP INTEGER)")
            gb.exec("INSERT INTO GARMIN_NAP_SAMPLE VALUES (?, 1, 1, ?)", listOf(ts(6, 14) * 1000, ts(6, 14, 40) * 1000))
            gb.close()
        }
        val db = JdbcSql.open(null).also { Schema.migrate(it) }
        GadgetbridgeImport(db, { JdbcSql.open(it, readOnly = true) }, java.io.File(System.getProperty("java.io.tmpdir"))).run(f)
        val nap = Repo.listNaps(db).single()
        assertEquals(ts(6, 14), nap.onsetTs)
        assertEquals(40.0, nap.tstMin, 0.01)
        assertEquals(SleepJob.SOURCE_WATCH, nap.source)
        f.delete()
        db.close()
    }
}
