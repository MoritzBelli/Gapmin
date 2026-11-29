package de.moritzbelli.gapmin.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.math.ln

/** Longevity index (docs/research/langlebigkeit.md): risk curves, weighting, windows, cadence and the demo export. */
class LongevityTest {
    @Test
    fun curvesFollowTheSources() {
        // share of the log-hazard difference: Ding 2025, 7 000 steps = (0 − ln 0,53) / (0 − ln 0,45)
        assertEquals(0.0, Longevity.STEPS.score(1500.0), 1e-9)
        assertEquals(100 * ln(0.53) / ln(0.45), Longevity.STEPS.score(7000.0), 1e-9)
        assertEquals(100.0, Longevity.STEPS.score(15000.0), 1e-9)
        // Arem 2015: 150 min/week lies between the 75 and 225 midpoints
        assertEquals(100 * ((ln(0.80) + ln(0.69)) / 2) / ln(0.61), Longevity.MVPA.score(150.0), 1e-9)
        // resting HR is linear from 45 (100) to 90 bpm (0)
        assertEquals(100.0, Longevity.RHR.score(40.0), 1e-9)
        assertEquals(66.6667, Longevity.RHR.score(60.0), 1e-3)
        assertEquals(0.0, Longevity.RHR.score(95.0), 1e-9)
        // sleep duration: plateau 7,28–9 h, falling to 0 at 11 h, monotone on the short side
        assertEquals(100.0, Longevity.TST.score(8.0), 1e-9)
        assertEquals(50.0, Longevity.TST.score(10.0), 1e-9)
        assertTrue(Longevity.TST.score(6.82) >= Longevity.TST.score(6.34))
        assertTrue(Longevity.TST.score(6.0) < Longevity.TST.score(7.0))
        // SRI: bottom quintile median 0, top 100
        assertEquals(0.0, Longevity.SRI.score(60.0), 1e-9)
        assertEquals(100.0, Longevity.SRI.score(92.0), 1e-9)
        // Mandsager 2018: the curve rises across the percentile groups
        val p = listOf(10.0, 25.0, 50.0, 75.0, 90.0, 99.0).map { Longevity.VO2.score(it) }
        assertEquals(p, p.sorted())
        assertEquals(0.0, p.first(), 1e-9)
        assertEquals(100.0, p.last(), 1e-9)
    }

    @Test
    fun fitnessNorms() {
        assertEquals(0.975, Longevity.phi(1.96), 1e-4)
        assertEquals(0.5, Longevity.phi(0.0), 1e-7)
        // HUNT 3: a 25-year-old man at the mean (54,4) is the 50th percentile; 3,5 ml/kg/min per decade less
        assertEquals(50.0, Longevity.vo2Percentile(54.4, 25.0, true), 1e-4)
        assertEquals(50.0, Longevity.vo2Percentile(43.0 - 3.5, 35.0, false), 1e-4)
        assertEquals(35.0, Longevity.fitnessAge(54.4 - 3.5, true), 1e-9)
        assertEquals("Elite", Longevity.vo2Group(98.0))
        assertEquals("Niedrig", Longevity.vo2Group(10.0))
    }

    @Test
    fun weightsAndCoverage() {
        assertEquals(1.0, LiDomain.entries.sumOf { it.weight }, 1e-9)
        for (d in LiDomain.entries) assertEquals(1.0, LiPart.of(d).sumOf { it.share }, 1e-9)
        val all = LiPart.entries.associateWith { 80.0 }
        val (i1, c1, _) = Longevity.assemble(all)
        assertEquals(80.0, i1!!, 1e-9)
        assertEquals(1.0, c1, 1e-9)
        // without fitness the other domains are scaled up and the coverage drops to 66 %
        val noFit = all - LiPart.VO2 + (LiPart.STEPS to 50.0)
        val (i2, c2, dom) = Longevity.assemble(noFit)
        val act = 0.54 * 50 + 0.46 * 80
        assertEquals(act, dom.getValue(LiDomain.ACTIVITY), 1e-9)
        assertEquals((0.34 * act + 0.16 * 80 + 0.16 * 80) / 0.66, i2!!, 1e-9)
        assertEquals(0.66, c2, 1e-9)
        // below 50 % coverage there is no index
        val (i3, c3, _) = Longevity.assemble(mapOf(LiPart.RHR to 90.0, LiPart.TST to 90.0))
        assertNull(i3)
        assertEquals(0.16 + 0.16 * 0.43, c3, 1e-9)
    }

    @Test
    fun stepsAreSpreadOverTheMinutesOfASample() {
        val rows = listOf(
            Triple("a", 6000L, 0L),
            Triple("a", 6060L, 100L), // one minute
            Triple("a", 6360L, 500L), // five minutes à 100
            Triple("a", 8000L, 900L), // after a gap of more than 15 min: unknown, left out
        )
        val m = Longevity.stepsPerMinute(rows)
        assertEquals(6, m.size)
        assertEquals(100.0, m.getValue(6000L / 60), 1e-9)
        for (k in 1..5) assertEquals(100.0, m.getValue(6000L / 60 + k), 1e-9)
        assertNull(m[(8000L - 1) / 60])
    }

    private fun day(epochDay: Long, steps: Double, rhr: Double, im: Double) = HealthDay(
        date = LocalDate.ofEpochDay(epochDay).toString(), hrAvg = 70.0, hrMin = 50.0, hrMax = 150.0, hrMinutes = 1300,
        restingHr = rhr, steps = steps, activeKcal = 400.0, imModerate = im, imVigorous = 0.0,
        stressAvg = 30.0, stressMax = 80.0, stressN = 300, stressRest = 0.4, stressLow = 0.3, stressMed = 0.2, stressHigh = 0.1,
        bbMax = 80.0, bbMin = 20.0, bbCharged = 50.0, bbDrained = 60.0,
        hrvNight = 50.0, hrvWeekly = 50.0, hrvLow = null, hrvHigh = null, hrvStatus = 4,
        spo2Avg = null, spo2Min = null, respAvg = 14.0, respMin = 12.0, respMax = 16.0,
    )

    @Test
    fun windowsAndLevers() {
        val today = LocalDate.of(2026, 11, 29).toEpochDay()
        // 40 days with 6 000 steps, 30 min/day moderate, resting HR 58; today has only 500 steps so far and must not count
        val days = (0L until 40L).map { k -> day(today - k, if (k == 0L) 500.0 else 6000.0, 58.0, 30.0) }
        val est = (0 until 5).map { Vo2Point(today - 10 - it * 7L, 48.0, "r$it") }
        val profile = LiProfile(1990, true)
        val s = Longevity.compute(days.sortedByDescending { it.epochDay }, emptyList(), emptyMap(), null, GarminDaily(), profile, today)!!
        val v = s.day.values
        assertEquals(6000.0, v.getValue(LiPart.STEPS).value, 1e-9)
        assertEquals(28, v.getValue(LiPart.STEPS).n)
        assertEquals(210.0, v.getValue(LiPart.MVPA).value, 1e-9)
        assertEquals(58.0, v.getValue(LiPart.RHR).value, 1e-9)
        assertNull(v[LiPart.VO2]) // no estimate passed
        assertEquals(0.50, s.day.coverage, 1e-9) // activity + heart
        assertNotNull(s.day.index)
        // VO2max via the estimates: percentile for a 36-year-old man
        val t = TrainingSummary(
            hr = HrAnchors(190.0, 50.0, true, true), activities = emptyList(), days = emptyList(), weeks = emptyList(),
            monotony = null, strain = null, tid28 = Tid(DoubleArray(5), DoubleArray(3)), tid90 = Tid(DoubleArray(5), DoubleArray(3)),
            vo2 = est, vo2Now = 48.0, vdot = null, bestsAll = emptyMap(), bests90 = emptyMap(), predictions = emptyList(), ef = emptyList(),
        )
        val s2 = Longevity.compute(days.sortedByDescending { it.epochDay }, emptyList(), emptyMap(), t, GarminDaily(), profile, today)!!
        val vo2 = s2.day.values.getValue(LiPart.VO2)
        assertEquals(48.0, vo2.value, 1e-9)
        val pct = Longevity.vo2Percentile(48.0, 36.0, true)
        assertEquals(Longevity.VO2.score(pct), vo2.score, 1e-9)
        assertEquals(Longevity.fitnessAge(48.0, true), s2.extras.fitnessAge!!, 1e-9)
        // a recent Garmin value takes precedence over the estimate
        val g = GarminDaily(vo2max = listOf(GarminValue(LocalDate.ofEpochDay(today - 3).toString(), 52.0)))
        assertEquals(52.0, Longevity.vo2At(today, est, g.vo2max)!!.first, 1e-9)
        // levers: more steps is the biggest gain; every lever improves the index
        assertTrue(s2.levers.isNotEmpty())
        assertTrue(s2.levers.all { it.gain > 0 })
        val steps = s2.levers.firstOrNull { it.part == LiPart.STEPS }
        assertNotNull(steps)
        assertEquals(7000.0, steps!!.to, 1e-9)
        // history: one value per day once 14 complete days exist
        assertTrue(s2.history.size >= 20)
        assertEquals(s2.day.epochDay, s2.history.last().epochDay)
    }

    @Test
    fun demoExport() {
        val demo = listOf("../../web/public/demo/gadgetbridge-demo.zip", "../web/public/demo/gadgetbridge-demo.zip").map(::File).first { it.exists() }
        val db = JdbcSql.open(null)
        Schema.migrate(db)
        GadgetbridgeImport(db, { JdbcSql.open(it, readOnly = true) }, File(System.getProperty("java.io.tmpdir"), "gapmin-li")).run(demo)
        RunAnalysis.update(db)
        // the demo user has no birthday (0): no fitness percentile until it is set in the app
        assertNull(Repo.profile(db).birthYear)
        assertEquals(true, Repo.profile(db).male)
        Repo.setProfile(db, 1990, true)
        val p = Repo.profile(db)
        assertEquals(1990, p.birthYear)
        assertTrue(p.manual)
        val nights = Repo.listNights(db)
        val days = Health.listDays(db, 100_000)
        val last = days.maxOf { it.epochDay }
        val li = Insights.compute(db, days, nights, last).longevity
        assertNotNull(li)
        val d = li!!.day
        println("demo index ${d.index} coverage ${d.coverage} ${d.values.values.map { "${it.part}=${Fmt.num(it.value, 1)}→${Fmt.num(it.score)}" }}")
        println("levers ${li.levers.map { "${it.part} ${it.from}→${it.to} +${Fmt.num(it.gain, 1)}" }}")
        println("extras ${li.extras}")
        assertNotNull(d.index)
        assertTrue(d.index!! in 0.0..100.0)
        assertTrue(d.values.containsKey(LiPart.STEPS))
        assertTrue(d.values.containsKey(LiPart.RHR))
        assertTrue(d.values.containsKey(LiPart.TST))
        assertTrue(li.history.size > 30)
        // the cadence comes from the minute samples
        assertNotNull(li.extras.peak30)
        assertTrue(li.extras.peak30!! in 20.0..200.0)
        // a re-import keeps the year of birth set by hand
        GadgetbridgeImport(db, { JdbcSql.open(it, readOnly = true) }, File(System.getProperty("java.io.tmpdir"), "gapmin-li")).run(demo)
        assertEquals(1990, Repo.profile(db).birthYear)
    }
}
