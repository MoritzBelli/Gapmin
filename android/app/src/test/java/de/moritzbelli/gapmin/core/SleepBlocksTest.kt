package de.moritzbelli.gapmin.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * A night recorded in several pieces: pieces at most 2 h apart are one night, a piece further away is a nap
 * (own hypnogram, partly credited to the duration of the night).
 */
class SleepBlocksTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private fun ts(date: String, h: Int, m: Int = 0) = LocalDate.parse(date).atTime(h, m).atZone(berlin).toEpochSecond()

    /** (sample time = END of the stage, stage). */
    private fun ev(vararg x: Pair<Long, Int>) = x.map { StageEvent(it.first, it.second) }

    /** Recording 1 of 22:00 to 02:20: 260 min of sleep (the start event at 22:00, stage samples stamp the end of the stage). */
    private fun firstRecording(db: Sql) {
        start(db, ts("2026-12-10", 22))
        stage(db, ts("2026-12-10", 22, 20), Stage.LIGHT)
        stage(db, ts("2026-12-10", 23, 20), Stage.DEEP)
        stage(db, ts("2026-12-11", 0, 20), Stage.LIGHT)
        stage(db, ts("2026-12-11", 1, 20), Stage.DEEP)
        stage(db, ts("2026-12-11", 2, 20), Stage.REM)
    }

    private fun stage(db: Sql, t: Long, st: Int) =
        db.exec("INSERT INTO metric_samples (metric, device_id, ts, value) VALUES ('sleep_stage', 'w', ?, ?)", listOf(t, st.toDouble()))

    private fun start(db: Sql, t: Long) =
        db.exec("INSERT INTO metric_samples (metric, device_id, ts, value) VALUES ('sleep_event', 'w', ?, 0.0)", listOf(t))

    private fun fresh(): Sql = JdbcSql.open(null).also { Schema.migrate(it) }

    @Test
    fun aStartEventBetweenTwoSamplesBeginsANewRecording() {
        val a = ts("2026-12-11", 2, 20)
        val b = ts("2026-12-11", 4, 20)
        val events = ev(a - 3600 to Stage.LIGHT, a to Stage.DEEP, b + 1800 to Stage.LIGHT)
        val one = Sleep.splitBlocks(events, listOf(a - 7200))
        assertEquals("without a start event in between, a 3 h gap is a long stage", 1, one.size)
        val two = Sleep.splitBlocks(events, listOf(a - 7200, b))
        assertEquals(2, two.size)
        assertEquals(b, two[1].start)
        assertEquals(a - 7200, two[0].start)
        // without any event only a gap over 3 h separates the recordings
        assertEquals(2, Sleep.splitBlocks(ev(a to Stage.LIGHT, a + 3 * 3600 + 60 to Stage.LIGHT)).size)
        assertEquals(1, Sleep.splitBlocks(ev(a to Stage.LIGHT, a + 3 * 3600 to Stage.LIGHT)).size)
    }

    @Test
    fun recordingsTwoHoursApartAreOneNightAndThePauseIsAwakeTime() {
        val db = fresh()
        firstRecording(db)
        // awake from 02:20 to 03:50 (90 min), second recording 03:50 to 06:50: 70 min light, 60 deep, 50 REM
        start(db, ts("2026-12-11", 3, 50))
        stage(db, ts("2026-12-11", 5, 0), Stage.LIGHT)
        stage(db, ts("2026-12-11", 6, 0), Stage.DEEP)
        stage(db, ts("2026-12-11", 6, 50), Stage.REM)

        assertEquals(1, SleepJob.recompute(db, 0, berlin))
        assertEquals(0L, db.one("SELECT COUNT(*) FROM sleep_naps").lng())
        val n = Repo.listNights(db).single()
        assertEquals("2026-12-11", n.night)
        assertEquals(260.0 + 180.0, n.tstMin, 1e-9)
        assertEquals(90.0, n.wasoMin, 1e-9)
        assertEquals(1, n.awakeningsLong)
        assertEquals(ts("2026-12-10", 22), n.bedTs)
        assertEquals(ts("2026-12-11", 6, 50), n.wakeTs)
        assertEquals(listOf(HypnoBreak(260, 90)), n.breaks)
        // the pause is part of the hypnogram as awake
        val pause = n.hypnogram.single { it.stage == Stage.AWAKE }
        assertEquals(HypnoSeg(260, 90, Stage.AWAKE), pause)
        assertEquals(0.0, n.napMin, 1e-9)
        db.close()
    }

    @Test
    fun aRecordingMoreThanTwoHoursLaterIsANapWithItsOwnHypnogram() {
        val db = fresh()
        firstRecording(db)
        // 02:20 to 05:20 awake (3 h), second recording 05:20 to 07:00: 60 min light, 40 REM
        start(db, ts("2026-12-11", 5, 20))
        stage(db, ts("2026-12-11", 6, 20), Stage.LIGHT)
        stage(db, ts("2026-12-11", 7, 0), Stage.REM)

        assertEquals(1, SleepJob.recompute(db, 0, berlin))
        val n = Repo.listNights(db).single()
        assertEquals(260.0, n.tstMin, 1e-9)
        assertEquals(0.0, n.wasoMin, 1e-9)
        assertEquals(100.0, n.napMin, 1e-9)
        val nap = Repo.listNaps(db).single()
        assertEquals("2026-12-11", nap.date)
        assertEquals(100.0, nap.tstMin, 1e-9)
        assertEquals(60.0, nap.lightMin, 1e-9)
        assertEquals(40.0, nap.remMin, 1e-9)
        assertEquals(listOf(HypnoSeg(0, 60, Stage.LIGHT), HypnoSeg(60, 40, Stage.REM)), nap.hypnogram)

        // the nap makes up for half of its sleep in the duration score of the night
        val without = fresh().also { firstRecording(it); SleepJob.recompute(it, 0, berlin) }
        val d0 = Repo.listNights(without).single().components[Component.DURATION]!!
        val d1 = n.components[Component.DURATION]!!
        assertTrue("duration with nap $d1 > without $d0", d1 > d0)
        assertEquals(50.0, Sleep.napCreditMin(260.0, 100.0), 1e-9)

        // computing again (e.g. after the next import) gives the same rows
        SleepJob.recompute(db, 0, berlin)
        assertEquals(1L, db.one("SELECT COUNT(*) FROM sleep_naps").lng())
        assertEquals(1L, db.one("SELECT COUNT(*) FROM sleep_nights").lng())
        // and re-scoring from the stored columns keeps the credit
        SleepJob.rescore(db, berlin)
        assertEquals(d1, Repo.listNights(db).single().components[Component.DURATION]!!, 1e-9)
        without.close()
        db.close()
    }

    @Test
    fun aNapCreditNeverPushesANightPastEightHours() {
        assertEquals(0.0, Sleep.napCreditMin(500.0, 60.0), 1e-9)
        assertEquals(30.0, Sleep.napCreditMin(400.0, 60.0), 1e-9)
        assertEquals(60.0, Sleep.napCreditMin(300.0, 400.0), 1e-9) // at most 120 min of nap count, half of it
        assertEquals(20.0, Sleep.napCreditMin(460.0, 120.0), 1e-9) // up to 8 h
        assertEquals(0.0, Sleep.napCreditMin(300.0, 0.0), 1e-9)
    }

    @Test
    fun theLongestSessionOfADayIsTheNightAndShortOnesAreNaps() {
        fun m(bed: Long, tstMin: Double, spanH: Int) = NightMetrics(
            bed = bed, onset = bed, wake = bed + spanH * 3600L, out = bed + spanH * 3600L, tibMin = tstMin, tstMin = tstMin, solMin = 0.0,
            wasoMin = 0.0, awakenings = 0, awakeningsLong = 0, efficiency = 1.0, deepMin = 0.0, lightMin = tstMin, remMin = 0.0, awakeMin = 0.0,
            remLatencyMin = null, deepFirstHalfShare = null, remSecondHalfShare = null, segments = emptyList(),
        )
        val night = m(ts("2026-12-10", 23), 400.0, 7)       // wakes 06:00 on the 11th
        val nap = m(ts("2026-12-11", 14), 45.0, 1)          // 14:00 to 15:00
        val tiny = m(ts("2026-12-11", 16), 8.0, 1)          // too short for a nap
        val secondNight = m(ts("2026-12-11", 23), 420.0, 8) // wakes on the 12th
        val lone = m(ts("2026-12-13", 13), 90.0, 2)         // a day without a night: too short to be one
        val (nights, naps) = Sleep.splitNightsAndNaps(listOf(night, nap, tiny, secondNight, lone), berlin) { it }
        assertEquals(listOf(night, secondNight), nights.sortedBy { it.bed })
        assertEquals(listOf(nap, lone), naps.sortedBy { it.bed })
    }
}
