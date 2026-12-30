package de.moritzbelli.gapmin.core

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Night detection, sleep metrics and the Gapmin Sleep Score (GSS).
 * Rationale, thresholds and sources: docs/research/schlaf-score.md
 * Pure functions only; database access lives in SleepJob.
 */
object Stage {
    const val UNMEASURABLE = 0
    const val AWAKE = 1
    const val LIGHT = 2
    const val DEEP = 3
    const val REM = 4
    /** Asleep, stage unknown: naps from the watch and confirmed estimates have only a start and an end. */
    const val ASLEEP = 5
}

data class StageEvent(val ts: Long, val stage: Int)
data class Sample(val ts: Long, val value: Double)
data class Segment(val start: Long, var end: Long, val stage: Int)

data class NightMetrics(
    val bed: Long, val onset: Long, val wake: Long, val out: Long,
    val tibMin: Double, val tstMin: Double, val solMin: Double, val wasoMin: Double,
    val awakenings: Int, val awakeningsLong: Int, val efficiency: Double,
    val deepMin: Double, val lightMin: Double, val remMin: Double, val awakeMin: Double,
    val remLatencyMin: Double?,
    val deepFirstHalfShare: Double?,
    val remSecondHalfShare: Double?,
    val segments: List<Segment>,
    /** Pauses between two recordings of one night (awake, not recorded); they are part of [segments] as awake. */
    val breaks: List<Segment> = emptyList(),
)

data class NightPhysiology(
    val hrAvg: Double?, val hrMin: Double?, val hrMinTs: Long?, val hrDayAvg: Double?, val hrDip: Double?,
    val hrvAvg: Double?, val hrvMax: Double?, val stressAvg: Double?,
    val respAvg: Double?, val respMin: Double?, val respMax: Double?,
    val spo2Avg: Double?, val spo2Min: Double?, val spo2Below90: Double?, val bbGain: Double?,
)

data class Baselines(val nights: Int, val lnHrvMean: Double?, val lnHrvSd: Double?, val hrMean: Double?, val respMean: Double?)
data class Regularity(val nights: Int, val spreadMin: Double?, val midpointMin: Double)

enum class Component(val key: String, val weight: Double, val label: String, val hint: String) {
    DURATION("duration", 0.25, "Dauer", "7–9 h Schlaf (AASM, NSF)"),
    CONTINUITY("continuity", 0.25, "Kontinuität", "Effizienz, Wachzeit, Aufwachen (NSF 2017)"),
    RECOVERY("recovery", 0.25, "Erholung", "HRV, Schlafpuls, Stress vs. dein Normal"),
    STAGES("stages", 0.10, "Phasen", "Tief-, REM-, Leichtschlaf-Anteile"),
    REGULARITY("regularity", 0.10, "Regelmäßigkeit", "Gleiche Schlafzeiten (NSF 2023)"),
    BREATHING("breathing", 0.05, "Atmung", "Atemfrequenz und SpO2"),
}

data class ScoreResult(
    val score: Int,
    val label: String,
    val components: Map<Component, Double?>,
    val coverage: Double,
    val provisional: Boolean,
    val factors: List<String>,
)

object Sleep {
    /** Recordings less than this apart (in seconds) belong to the same night; further apart, the later one is a nap. */
    const val JOIN_GAP_S = 2 * 3600L
    /** Without a sleep-start event a stage sample further than this after the previous one cannot be told from a long stage. */
    private const val NO_EVENT_GAP_S = 3 * 3600L
    private const val START_EVENT_MAX_S = 3 * 3600L

    /** A night needs at least this much sleep and span; anything shorter that is left over is a nap. */
    const val NIGHT_MIN_TST_MIN = 120.0
    const val NIGHT_MIN_SPAN_S = 3 * 3600L
    const val NAP_MIN_TST_MIN = 15.0

    /** A nap makes up for half of its sleep (at most 120 min of it), but only up to a night of 8 h. */
    private const val NAP_CREDIT = 0.5
    private const val NAP_CREDIT_MAX_MIN = 120.0
    private const val NAP_FILL_TO_MIN = 480.0

    /** One uninterrupted recording of the watch: its sleep-start event (if known) and the stage samples up to its end. */
    class SleepBlock(val start: Long?, val events: List<StageEvent>) {
        /** Where the first known interval begins: the start event, else the first sample (its own interval is unknown). */
        val from: Long get() = start ?: events.first().ts
        val to: Long get() = events.last().ts
    }

    /**
     * Stage samples of one device → recordings. A new recording begins where the watch logged a sleep-start event between two
     * samples; without events a gap longer than [NO_EVENT_GAP_S] has to do (a shorter one cannot be told from a long stage).
     */
    fun splitBlocks(events: List<StageEvent>, starts: List<Long> = emptyList()): List<SleepBlock> {
        val groups = ArrayList<MutableList<StageEvent>>()
        for (e in events.sortedBy { it.ts }) {
            val cur = groups.lastOrNull()
            val prev = cur?.last()
            if (cur == null || prev == null || e.ts - prev.ts > NO_EVENT_GAP_S || starts.any { it > prev.ts && it < e.ts }) {
                groups.add(mutableListOf(e))
            } else {
                cur.add(e)
            }
        }
        return groups.mapIndexed { i, g ->
            val first = g.first().ts
            val after = groups.getOrNull(i - 1)?.last()?.ts ?: Long.MIN_VALUE
            SleepBlock(starts.lastOrNull { it <= first && first - it <= START_EVENT_MAX_S && it > after }, g)
        }
    }

    /** Sleep of which only start and end are known, as a block of [Stage.ASLEEP] (one sample per hour, see `maxSegS` of [toSegments]). */
    fun unstagedBlock(start: Long, end: Long): SleepBlock {
        val ts = generateSequence(start + 3600) { it + 3600 }.takeWhile { it < end }.toList() + end
        return SleepBlock(start, ts.map { StageEvent(it, Stage.ASLEEP) })
    }

    /** Recordings at most `maxGapS` apart form one session (one night, or one nap). */
    fun groupBlocks(blocks: List<SleepBlock>, maxGapS: Long = JOIN_GAP_S): List<List<SleepBlock>> {
        val out = ArrayList<MutableList<SleepBlock>>()
        for (b in blocks.sortedBy { it.from }) {
            val cur = out.lastOrNull()
            if (cur == null || b.from - cur.last().to > maxGapS) out.add(mutableListOf(b)) else cur.add(b)
        }
        return out
    }

    /**
     * Local date a session belongs to: the day it ends. Per such day the longest session that qualifies as a night is the
     * night (the later one on a tie); every other session with enough sleep is a nap of that day.
     */
    fun <T> splitNightsAndNaps(items: List<T>, zone: ZoneId, metrics: (T) -> NightMetrics): Pair<List<T>, List<T>> {
        fun day(t: T) = Instant.ofEpochSecond(metrics(t).wake).atZone(zone).toLocalDate()
        fun isNight(t: T) = metrics(t).let { it.tstMin >= NIGHT_MIN_TST_MIN && it.out - it.bed >= NIGHT_MIN_SPAN_S }
        val nights = ArrayList<T>()
        val naps = ArrayList<T>()
        for ((_, same) in items.groupBy { day(it) }) {
            val night = same.filter { isNight(it) }.maxWithOrNull(compareBy<T>({ metrics(it).tstMin }, { metrics(it).wake }))
            if (night != null) nights.add(night)
            for (t in same) if (t !== night && metrics(t).tstMin >= NAP_MIN_TST_MIN) naps.add(t)
        }
        return nights to naps
    }

    /** Minutes of a night that naps of the same day make up for (see [NAP_CREDIT]). */
    fun napCreditMin(tstMin: Double, napMin: Double): Double =
        if (napMin <= 0 || tstMin >= NAP_FILL_TO_MIN) 0.0 else min(NAP_CREDIT * min(napMin, NAP_CREDIT_MAX_MIN), NAP_FILL_TO_MIN - tstMin)

    /**
     * Stage samples → contiguous segments. Garmin (as stored by Gadgetbridge) stamps a stage sample at the END of the stage:
     * sample i covers (t[i-1], t[i]] (GarminActivitySampleProvider.overlaySleep, RangeMap UPPER_BOUND). The first sample starts
     * at the sleep-start event if one is known; without it its interval is unknown. Unmeasurable stages and intervals longer
     * than `maxSegS` (no samples in between) are left out as unknown, they count neither as sleep nor as awake.
     */
    fun toSegments(events: List<StageEvent>, start: Long? = null, maxSegS: Long = 3 * 3600): List<Segment> {
        val segs = ArrayList<Segment>()
        for (i in events.indices) {
            val b = events[i].ts
            val a = if (i > 0) events[i - 1].ts else start?.takeIf { it < b } ?: continue
            val stage = events[i].stage
            if (b - a > maxSegS || stage !in Stage.AWAKE..Stage.ASLEEP) continue
            val prev = segs.lastOrNull()
            if (prev != null && prev.stage == stage && prev.end == a) prev.end = b else segs.add(Segment(a, b, stage))
        }
        return segs
    }

    private fun isSleep(s: Int) = s == Stage.LIGHT || s == Stage.DEEP || s == Stage.REM || s == Stage.ASLEEP
    private fun minutes(s: Long) = s / 60.0
    private fun minutes(s: Double) = s / 60.0

    /** Metrics of one recording; `start` is the sleep-start event of the watch (if any). */
    fun nightMetrics(events: List<StageEvent>, start: Long? = null): NightMetrics? = metricsOf(toSegments(events, start))

    /**
     * Metrics of a session of one or more recordings. The pause between two recordings is time awake (the watch records no
     * stages then), so it counts as waking after sleep onset and lowers the efficiency.
     */
    fun sessionMetrics(blocks: List<SleepBlock>): NightMetrics? {
        val segs = ArrayList<Segment>()
        val breaks = ArrayList<Segment>()
        for (b in blocks.sortedBy { it.from }) {
            val part = toSegments(b.events, b.start)
            if (part.isEmpty()) continue
            val last = segs.lastOrNull()
            if (last != null && part.first().start > last.end) {
                val gap = Segment(last.end, part.first().start, Stage.AWAKE)
                breaks.add(gap)
                if (last.stage == Stage.AWAKE) last.end = gap.end else segs.add(Segment(gap.start, gap.end, Stage.AWAKE))
            }
            for (x in part) {
                val l = segs.lastOrNull()
                if (l != null && l.stage == x.stage && l.end == x.start) l.end = x.end else segs.add(Segment(x.start, x.end, x.stage))
            }
        }
        return metricsOf(segs, breaks)
    }

    private fun metricsOf(segs: List<Segment>, breaks: List<Segment> = emptyList()): NightMetrics? {
        val sleepSegs = segs.filter { isSleep(it.stage) }
        if (sleepSegs.isEmpty()) return null
        val bed = segs.first().start
        val out = segs.last().end
        val onset = sleepSegs.first().start
        val wake = sleepSegs.last().end

        var deep = 0L; var light = 0L; var rem = 0L; var asleep = 0L; var awake = 0L; var waso = 0L
        var awakenings = 0; var awakeningsLong = 0
        for (s in segs) {
            val d = s.end - s.start
            when (s.stage) {
                Stage.DEEP -> deep += d
                Stage.LIGHT -> light += d
                Stage.REM -> rem += d
                Stage.ASLEEP -> asleep += d
                else -> {
                    awake += d
                    if (s.start >= onset && s.end <= wake) {
                        waso += d
                        awakenings++
                        if (d > 5 * 60) awakeningsLong++
                    }
                }
            }
        }
        val tst = deep + light + rem + asleep
        // time in bed without the unknown gaps (no data), so they do not count as lost sleep
        val tib = tst + awake
        val mid = onset + (wake - onset) / 2.0
        fun share(stage: Int, first: Boolean): Double? {
            var inHalf = 0.0
            var total = 0.0
            for (s in segs) {
                if (s.stage != stage) continue
                total += s.end - s.start
                val a = if (first) s.start.toDouble() else max(s.start.toDouble(), mid)
                val b = if (first) min(s.end.toDouble(), mid) else s.end.toDouble()
                if (b > a) inHalf += b - a
            }
            return if (total > 0) inHalf / total else null
        }
        val firstRem = segs.firstOrNull { it.stage == Stage.REM }

        return NightMetrics(
            bed = bed, onset = onset, wake = wake, out = out,
            tibMin = minutes(tib), tstMin = minutes(tst), solMin = minutes(onset - bed), wasoMin = minutes(waso),
            awakenings = awakenings, awakeningsLong = awakeningsLong, efficiency = if (tib > 0) tst.toDouble() / tib else 0.0,
            deepMin = minutes(deep), lightMin = minutes(light), remMin = minutes(rem), awakeMin = minutes(awake),
            remLatencyMin = firstRem?.let { minutes(it.start - onset) },
            deepFirstHalfShare = share(Stage.DEEP, true),
            remSecondHalfShare = share(Stage.REM, false),
            segments = segs,
            breaks = breaks,
        )
    }

    private fun mean(xs: List<Double>) = if (xs.isEmpty()) null else xs.average()
    private fun within(xs: List<Sample>, a: Long, b: Long) = xs.filter { it.ts in a..b }

    class PhysioInput(
        val hr: List<Sample>, val hrDay: List<Sample>, val hrv: List<Sample>, val stress: List<Sample>,
        val resp: List<Sample>, val spo2: List<Sample>, val bb: List<Sample>,
    )

    fun nightPhysiology(m: NightMetrics, d: PhysioInput): NightPhysiology {
        val hr = within(d.hr, m.onset, m.wake).filter { it.value > 25 && it.value < 220 }
        var hrMin: Double? = null
        var hrMinTs: Long? = null
        var i = 0
        while (i + 5 <= hr.size) {
            var s = 0.0
            for (k in i until i + 5) s += hr[k].value
            val avg = s / 5
            if (hrMin == null || avg < hrMin) { hrMin = avg; hrMinTs = hr[i + 2].ts }
            i++
        }
        val hrAvg = mean(hr.map { it.value })
        val hrDayAvg = mean(d.hrDay.filter { it.value > 25 && it.value < 220 }.map { it.value })

        val hrv = within(d.hrv, m.bed, m.out).map { it.value }.filter { it > 0 }
        val stress = within(d.stress, m.onset, m.wake).map { it.value }.filter { it in 0.0..100.0 }
        val resp = within(d.resp, m.onset, m.wake).map { it.value }.filter { it > 3 && it < 60 }
        val spo2 = within(d.spo2, m.bed, m.out).map { it.value }.filter { it in 50.0..100.0 }

        fun nearest(t: Long): Sample? {
            var best: Sample? = null
            for (s in d.bb) if (abs(s.ts - t) <= 3600 && (best == null || abs(s.ts - t) < abs(best.ts - t))) best = s
            return best
        }
        val bbStart = nearest(m.onset)
        val bbEnd = nearest(m.wake)

        return NightPhysiology(
            hrAvg = hrAvg, hrMin = hrMin, hrMinTs = hrMinTs, hrDayAvg = hrDayAvg,
            hrDip = if (hrAvg != null && hrDayAvg != null && hrDayAvg != 0.0) 1 - hrAvg / hrDayAvg else null,
            hrvAvg = mean(hrv), hrvMax = hrv.maxOrNull(),
            stressAvg = mean(stress),
            respAvg = mean(resp), respMin = resp.minOrNull(), respMax = resp.maxOrNull(),
            spo2Avg = mean(spo2), spo2Min = spo2.minOrNull(),
            spo2Below90 = if (spo2.isEmpty()) null else spo2.count { it < 90 }.toDouble() / spo2.size,
            bbGain = if (bbStart != null && bbEnd != null) bbEnd.value - bbStart.value else null,
        )
    }

    /** Linear 0 → 100 between `bad` and `good` (works for either direction), clamped. */
    fun ramp(x: Double, bad: Double, good: Double) = max(0.0, min(100.0, (x - bad) / (good - bad) * 100))

    /** Piecewise-linear interpolation through (x, y) knots sorted by x. */
    private fun interp(x: Double, vararg knots: Pair<Double, Double>): Double {
        if (x <= knots[0].first) return knots[0].second
        for (i in 1 until knots.size) {
            val (x0, y0) = knots[i - 1]
            val (x1, y1) = knots[i]
            if (x <= x1) return y0 + (x - x0) / (x1 - x0) * (y1 - y0)
        }
        return knots.last().second
    }

    private fun fmtH(min: Double) = "${floor(min / 60).toInt()}:${(min % 60).roundToInt().toString().padStart(2, '0')} h"

    /** Stage minutes of the naps of a day, already weighted by how much they can be trusted (StageEstimate.weight). */
    data class NapStages(val deep: Double, val light: Double, val rem: Double)

    private fun deepScore(pct: Double) = interp(pct, 5.0 to 0.0, 10.0 to 55.0, 16.0 to 85.0, 21.0 to 100.0, 26.0 to 95.0, 40.0 to 65.0)
    private fun remScore(pct: Double) = interp(pct, 5.0 to 0.0, 10.0 to 40.0, 15.0 to 72.0, 20.0 to 90.0, 24.0 to 100.0, 30.0 to 92.0, 41.0 to 30.0)

    /**
     * Deep, light and REM minutes the stage sub-score is computed from: the night alone, or together with the naps of its day if
     * that scores higher. So naps can make up for missing deep or REM sleep, but a nap (mostly light) never costs points.
     * Nights without stages stay unrated.
     */
    fun stageMinutes(deep: Double, light: Double, rem: Double, nap: NapStages?): Triple<Double, Double, Double> {
        val night = Triple(deep, light, rem)
        if (nap == null || deep + light + rem <= 0) return night
        val both = Triple(deep + nap.deep, light + nap.light, rem + nap.rem)
        fun score(m: Triple<Double, Double, Double>): Double {
            val total = m.first + m.second + m.third
            return deepScore(m.first / total * 100) + remScore(m.third / total * 100)
        }
        return if (score(both) > score(night)) both else night
    }

    /** Sub-score of one input; `share` is its weight inside the component. */
    data class PartScore(val component: Component, val key: String, val label: String, val share: Double, val score: Double?)

    class PartInput(
        val tstMin: Double, val efficiency: Double, val wasoMin: Double, val awakeningsLong: Int, val solMin: Double,
        val deepMin: Double, val lightMin: Double, val remMin: Double,
        val hrvAvg: Double?, val hrAvg: Double?, val stressAvg: Double?, val respAvg: Double?, val spo2Avg: Double?,
        val regularityNights: Int, val regularitySpread: Double?, val b: Baselines,
        /** Sleep of naps on the same day (min), partly credited to the duration. */
        val napMin: Double = 0.0,
        val napStages: NapStages? = null,
    )

    /** z of ln(nightly HRV) against the personal 28-night baseline (needs 7 nights). */
    fun hrvZ(hrvAvg: Double?, b: Baselines): Double? =
        if (hrvAvg != null && hrvAvg > 0 && b.nights >= 7 && b.lnHrvMean != null && b.lnHrvSd != null && b.lnHrvSd != 0.0) {
            (ln(hrvAvg) - b.lnHrvMean) / max(b.lnHrvSd, 0.03)
        } else {
            null
        }

    /** All sub-scores (0-100) of the GSS, see docs/research/schlaf-score.md §2.2. */
    fun parts(x: PartInput): List<PartScore> {
        val personal = x.b.nights >= 7
        // no plateaus: 100 only at the optimum, the thresholds from the literature sit around 80 to 90 points
        val duration = interp((x.tstMin + napCreditMin(x.tstMin, x.napMin)) / 60, 4.0 to 0.0, 5.0 to 30.0, 6.0 to 60.0, 7.0 to 82.0, 7.5 to 90.0, 8.0 to 96.0, 8.5 to 100.0, 9.0 to 98.0, 10.0 to 88.0, 11.0 to 75.0, 12.0 to 65.0)

        val z = hrvZ(x.hrvAvg, x.b)
        val hrv = when {
            x.hrvAvg == null -> null
            z != null -> interp(z, -2.0 to 0.0, -1.0 to 45.0, 0.0 to 78.0, 0.5 to 86.0, 1.0 to 93.0, 2.0 to 100.0, 3.0 to 92.0)
            else -> ramp(x.hrvAvg, 20.0, 60.0) // grob, bis eine Baseline existiert
        }
        val hr = when {
            x.hrAvg == null -> null
            personal && x.b.hrMean != null -> interp(x.hrAvg - x.b.hrMean, -6.0 to 100.0, -3.0 to 92.0, 0.0 to 80.0, 3.0 to 60.0, 6.0 to 30.0, 9.0 to 0.0)
            else -> ramp(-x.hrAvg, -75.0, -50.0)
        }
        val stress = x.stressAvg?.let { interp(it, 5.0 to 100.0, 10.0 to 92.0, 15.0 to 82.0, 25.0 to 50.0, 40.0 to 0.0) }

        // shares of the sleep with known stages (all of it, unless a part without stages was added)
        val (deep, light, rem) = stageMinutes(x.deepMin, x.lightMin, x.remMin, x.napStages)
        val staged = deep + light + rem
        val unstaged = staged <= 0 && x.tstMin > 0
        fun pct(v: Double) = if (staged > 0) v / staged * 100 else 0.0

        val reg = if (x.regularityNights >= 3 && x.regularitySpread != null) {
            interp(x.regularitySpread, 0.0 to 100.0, 30.0 to 88.0, 45.0 to 76.0, 60.0 to 64.0, 90.0 to 38.0, 120.0 to 15.0, 150.0 to 0.0)
        } else {
            null
        }
        val resp = x.respAvg?.let {
            if (personal && x.b.respMean != null) interp(it - x.b.respMean, 0.0 to 100.0, 1.0 to 85.0, 2.0 to 55.0, 3.0 to 25.0, 4.0 to 0.0)
            else if (it in 11.8..19.2) 100.0 else 50.0
        }
        val spo2 = x.spo2Avg?.let { interp(it, 88.0 to 0.0, 90.0 to 40.0, 92.0 to 75.0, 94.0 to 92.0, 96.0 to 100.0) }

        return listOf(
            PartScore(Component.DURATION, "tst", "Gesamtschlafzeit (TST)", 1.0, duration),
            PartScore(Component.CONTINUITY, "se", "Schlafeffizienz (SE)", 0.4, interp(x.efficiency * 100, 70.0 to 0.0, 75.0 to 25.0, 85.0 to 65.0, 90.0 to 80.0, 95.0 to 92.0, 99.0 to 100.0)),
            PartScore(Component.CONTINUITY, "waso", "Wach nach Einschlafen (WASO)", 0.3, interp(x.wasoMin, 0.0 to 100.0, 10.0 to 90.0, 20.0 to 78.0, 40.0 to 40.0, 60.0 to 0.0)),
            PartScore(Component.CONTINUITY, "wake", "Aufwachphasen > 5 min", 0.2, interp(x.awakeningsLong.toDouble(), 0.0 to 100.0, 1.0 to 90.0, 2.0 to 70.0, 3.0 to 45.0, 4.0 to 20.0, 6.0 to 0.0)),
            // the watch usually starts the night at sleep onset: a latency of 0 means "not measured", not "perfect"
            PartScore(Component.CONTINUITY, "sol", "Einschlaflatenz (SOL)", 0.1, if (x.solMin < 1) null else interp(x.solMin, 15.0 to 92.0, 30.0 to 75.0, 45.0 to 45.0, 60.0 to 0.0)),
            PartScore(Component.RECOVERY, "hrv", "HRV, ln RMSSD (z)", 0.5, hrv),
            PartScore(Component.RECOVERY, "hr", "Schlafpuls (Δ zum Mittel)", 0.3, hr),
            PartScore(Component.RECOVERY, "stress", "Stress im Schlaf", 0.2, stress),
            PartScore(Component.STAGES, "deep", "Tiefschlaf-Anteil", 0.5, if (unstaged) null else deepScore(pct(deep))),
            PartScore(Component.STAGES, "rem", "REM-Anteil", 0.5, if (unstaged) null else remScore(pct(rem))),
            PartScore(Component.REGULARITY, "reg", "Streuung Einschlaf-/Aufwachzeit", 1.0, reg),
            PartScore(Component.BREATHING, "resp", "Atemfrequenz", 0.6, resp),
            PartScore(Component.BREATHING, "spo2", "SpO2", 0.4, spo2),
        )
    }

    fun componentScores(ps: List<PartScore>): Map<Component, Double?> {
        val out = LinkedHashMap<Component, Double?>()
        for (c in Component.entries) out[c] = weighted(*ps.filter { it.component == c }.map { it.score to it.share }.toTypedArray())
        return out
    }

    fun scoreNight(m: NightMetrics, p: NightPhysiology, b: Baselines, r: Regularity, napMin: Double = 0.0): ScoreResult {
        val ps = parts(
            PartInput(
                m.tstMin, m.efficiency, m.wasoMin, m.awakeningsLong, m.solMin, m.deepMin, m.lightMin, m.remMin,
                p.hrvAvg, p.hrAvg, p.stressAvg, p.respAvg, p.spo2Avg, r.nights, r.spreadMin, b, napMin,
            ),
        )
        val components = componentScores(ps)
        val personal = b.nights >= 7

        val notes = HashMap<Component, String>()
        val credit = napCreditMin(m.tstMin, napMin)
        notes[Component.DURATION] = (if (m.tstMin < 420) "Kurz geschlafen (${fmtH(m.tstMin)})" else "Lang geschlafen (${fmtH(m.tstMin)})") +
            (if (credit >= 1) ", Nickerchen gleicht ${credit.roundToInt()} min aus" else "")
        notes[Component.CONTINUITY] = when {
            m.wasoMin > 20 -> "${m.wasoMin.roundToInt()} min wach nach dem Einschlafen"
            m.awakeningsLong > 1 -> "${m.awakeningsLong}× länger wach"
            else -> "Schlafeffizienz ${(m.efficiency * 100).roundToInt()} %"
        }
        if (hrvZ(p.hrvAvg, b) != null) {
            val pct = ((p.hrvAvg!! / exp(b.lnHrvMean!!) - 1) * 100).roundToInt()
            notes[Component.RECOVERY] = if (pct < 0) "HRV ${-pct} % unter deinem Normal" else "HRV $pct % über deinem Normal"
        }
        if (personal && p.hrAvg != null && b.hrMean != null && p.hrAvg - b.hrMean > 3) {
            notes[Component.RECOVERY] = "Schlafpuls ${"%.0f".format(p.hrAvg - b.hrMean)} bpm über Normal"
        }
        if (notes[Component.RECOVERY] == null) {
            notes[Component.RECOVERY] = p.stressAvg?.let { "Stress im Schlaf ${it.roundToInt()}" } ?: "Erholung"
        }
        val staged = m.deepMin + m.lightMin + m.remMin
        val deepPct = if (staged > 0) m.deepMin / staged * 100 else 0.0
        val remPct = if (staged > 0) m.remMin / staged * 100 else 0.0
        notes[Component.STAGES] = when {
            deepPct < 13 -> "Wenig Tiefschlaf (${deepPct.roundToInt()} %)"
            remPct < 18 -> "Wenig REM-Schlaf (${remPct.roundToInt()} %)"
            else -> "Schlafphasen"
        }
        notes[Component.REGULARITY] = r.spreadMin?.let { "Schlafzeiten schwanken um ±${it.roundToInt()} min" } ?: "Regelmäßigkeit"
        notes[Component.BREATHING] = when {
            p.respAvg != null && b.respMean != null && p.respAvg - b.respMean >= 3 ->
                "Atemfrequenz erhöht (${"%.1f".format(java.util.Locale.GERMANY, p.respAvg)}/min)"
            p.spo2Avg != null && p.spo2Avg < 93 -> "Niedrige Sauerstoffsättigung (${p.spo2Avg.roundToInt()} %)"
            else -> "Atmung"
        }

        var sumW = 0.0
        var sum = 0.0
        val losses = ArrayList<Pair<Component, Double>>()
        for (k in Component.entries) {
            val v = components[k] ?: continue
            sumW += k.weight
            sum += k.weight * v
            losses.add(k to k.weight * (100 - v))
        }
        val score = if (sumW > 0) Math.round(sum / sumW).toInt() else 0
        val factors = losses
            .filter { (k, l) -> l >= 2 && (components[k] ?: 100.0) < 85 }
            .sortedByDescending { it.second }
            .take(2)
            .map { notes[it.first]!! }

        return ScoreResult(
            score = score,
            label = label(score),
            components = components,
            coverage = sumW,
            provisional = !personal,
            factors = factors,
        )
    }

    fun label(score: Int) = when {
        score >= 90 -> "Hervorragend"
        score >= 80 -> "Gut"
        score >= 60 -> "Ausreichend"
        else -> "Schlecht"
    }

    private fun weighted(vararg parts: Pair<Double?, Double>): Double? {
        var w = 0.0
        var s = 0.0
        for ((v, k) in parts) if (v != null) { w += k; s += v * k }
        return if (w > 0) s / w else null
    }

    /**
     * Sample SD of clock times in minutes around their circular mean (handles the midnight wrap). Not a robust estimator on
     * purpose: two or three shifted nights (weekend) must show up.
     */
    fun clockSpread(minutesOfDay: List<Double>): Double? {
        if (minutesOfDay.size < 2) return null
        val ang = minutesOfDay.map { it / 1440 * 2 * Math.PI }
        val c = atan2(ang.map { sin(it) }.average(), ang.map { cos(it) }.average())
        val centre = ((c / (2 * Math.PI)) * 1440 + 1440) % 1440
        val sum = minutesOfDay.sumOf {
            var d = it - centre
            if (d > 720) d -= 1440
            if (d < -720) d += 1440
            d * d
        }
        return sqrt(sum / (minutesOfDay.size - 1))
    }
}
