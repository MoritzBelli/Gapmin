package de.moritzbelli.gapmin.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Gapmin Longevity Index (GLI): one number 0–100 from the watch's measures that predict all-cause mortality in large cohorts and
 * meta-analyses, weighted by the strength of that evidence. Every measure is scored along the risk curve of its source
 * (share of the achievable log-hazard reduction), measures of the same thing form a domain, domain weights are proportional to
 * the log-hazard contrast of the strongest source. Method, curves and sources: docs/research/langlebigkeit.md
 */
enum class LiDomain(val key: String, val label: String, val weight: Double) {
    FITNESS("fitness", "Fitness", 0.34),
    ACTIVITY("activity", "Aktivität", 0.34),
    HEART("heart", "Herz", 0.16),
    SLEEP("sleep", "Schlaf", 0.16),
}

enum class LiPart(val domain: LiDomain, val key: String, val label: String, val share: Double, val unit: String) {
    VO2(LiDomain.FITNESS, "vo2", "VO2max", 1.0, "ml/kg/min"),
    STEPS(LiDomain.ACTIVITY, "steps", "Schritte", 0.54, "/Tag"),
    MVPA(LiDomain.ACTIVITY, "mvpa", "Intensitätsminuten", 0.46, "min/Woche"),
    RHR(LiDomain.HEART, "rhr", "Ruhepuls", 1.0, "bpm"),
    SRI(LiDomain.SLEEP, "sri", "Schlafregelmäßigkeit", 0.57, "SRI"),
    TST(LiDomain.SLEEP, "tst", "Schlafdauer", 0.43, "h"),
    ;

    companion object {
        fun of(d: LiDomain) = entries.filter { it.domain == d }
    }
}

/**
 * Risk curve from a source: support points x → ln(HR), linear in between, constant outside. The score is the share of the
 * log-hazard difference between the worst and the best level of the curve that a value reaches (0–100).
 */
class RiskCurve(val points: List<Pair<Double, Double>>) {
    private val worst = points.maxOf { it.second }
    private val best = points.minOf { it.second }

    fun lnHr(x: Double): Double {
        if (x <= points.first().first) return points.first().second
        if (x >= points.last().first) return points.last().second
        for (i in 1 until points.size) {
            val (x1, y1) = points[i]
            if (x <= x1) {
                val (x0, y0) = points[i - 1]
                return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
            }
        }
        return points.last().second
    }

    fun score(x: Double): Double = (100 * (worst - lnHr(x)) / (worst - best)).coerceIn(0.0, 100.0)
}

/** Age and sex for the fitness percentile. `male`: true / false, null = unknown. */
data class LiProfile(val birthYear: Int?, val male: Boolean?) {
    fun age(epochDay: Long): Int? = birthYear?.let { LocalDate.ofEpochDay(epochDay).year - it }?.takeIf { it in 10..110 }
}

data class LiValue(val part: LiPart, val value: Double, val score: Double, val n: Int, val detail: String? = null)

data class LiDay(
    val epochDay: Long,
    /** null below 50 % data coverage. */
    val index: Double?,
    /** Share of the weights backed by data (0–1). */
    val coverage: Double,
    val domains: Map<LiDomain, Double>,
    val values: Map<LiPart, LiValue>,
) {
    val label: String get() = Longevity.label(index)
}

data class LiLever(val part: LiPart, val from: Double, val to: Double, val gain: Double)

/** Further measures computed from the data that are not part of the index (docs/research/langlebigkeit.md §2.6). */
data class LiExtras(
    val fitnessAge: Double? = null,
    val vo2Percentile: Double? = null,
    val peak30: Double? = null,
    val briskMin: Double? = null,
    val cadenceDays: Int = 0,
    val activeDays: Int = 0,
    val stepDays: Int = 0,
    val rhrDelta: Double? = null,
    /** "vor 1 Jahr" or "vor 90 Tagen". */
    val rhrDeltaRef: String? = null,
    /** Mean nocturnal heart-rate dip (fraction) and share of nights below 10 %. */
    val hrDip: Double? = null,
    val nonDipShare: Double? = null,
    val dipNights: Int = 0,
    /** Geometric mean of the nightly HRV (ms). */
    val hrv: Double? = null,
    val hrvNights: Int = 0,
)

data class LongevityState(
    val day: LiDay,
    /** Oldest first, only days with an index. */
    val history: List<LiDay>,
    val levers: List<LiLever>,
    val extras: LiExtras,
    val profile: LiProfile,
    val age: Int?,
    /** VO2max used for the reference day and its source, also when age or sex are missing and it cannot be scored. */
    val vo2: Pair<Double, String>? = null,
) {
    fun at(epochDay: Long): LiDay? = history.lastOrNull { it.epochDay <= epochDay && it.epochDay > epochDay - 3 }

    /** Days with about the same data coverage as the reference day; only these are compared and drawn (no jumps when a part starts). */
    val comparable: List<LiDay> get() = history.filter { it.coverage >= day.coverage - 0.05 }
    fun ago(days: Int): LiDay? = comparable.lastOrNull { it.epochDay <= day.epochDay - days }
}

/** Everything the index needs about one day, precomputed once. */
private class DayIn(val steps: Double?, val worn: Boolean, val im: Double?, val rhr: Double?)

object Longevity {
    const val WINDOW = 28
    const val MIN_COVERAGE = 0.5

    // ---- risk curves (support points and sources: docs/research/langlebigkeit.md §2.1) ----------------------------

    /** Ding et al. 2025, all-cause mortality vs 2 000 steps/day. */
    val STEPS = RiskCurve(listOf(2000.0 to 0.0, 3000.0 to ln(0.77), 5000.0 to ln(0.57), 7000.0 to ln(0.53), 10000.0 to ln(0.52), 12000.0 to ln(0.45)))

    /** Arem et al. 2015, category midpoints in multiples of 150 min/week (moderate + 2 × vigorous). */
    val MVPA = RiskCurve(listOf(0.0 to 0.0, 75.0 to ln(0.80), 225.0 to ln(0.69), 375.0 to ln(0.63), 600.0 to ln(0.61)))

    /** Zhang et al. 2016: RR 1,09 per 10 bpm, linear from 45 bpm. */
    val RHR = RiskCurve(listOf(45.0 to 0.0, 90.0 to 4.5 * ln(1.09)))

    /** Windred et al. 2024, SRI quintile medians, fully adjusted. */
    val SRI = RiskCurve(listOf(65.10 to 0.0, 75.62 to ln(0.80), 80.99 to ln(0.75), 85.22 to ln(0.72), 89.80 to ln(0.70)))

    /**
     * Windred et al. 2024, accelerometer sleep duration quintile medians (quintiles 2 and 3 pooled so the curve falls
     * monotonically); above 9 h falling to the worst level at 11 h (design decision, self-reported data, see §1.7).
     */
    private val Q23 = (ln(0.82) + ln(0.83)) / 2
    val TST = RiskCurve(listOf(5.54 to 0.0, 6.34 to Q23, 6.82 to Q23, 7.28 to ln(0.76), 9.0 to ln(0.76), 11.0 to 0.0))

    /** Mandsager et al. 2018: HR vs elite at the midpoints of the age- and sex-specific percentile groups. */
    val VO2 = RiskCurve(listOf(12.5 to ln(5.04), 37.5 to ln(2.59), 62.5 to ln(1.84), 86.35 to ln(1.29), 98.85 to 0.0))

    fun curve(p: LiPart): RiskCurve = when (p) {
        LiPart.VO2 -> VO2
        LiPart.STEPS -> STEPS
        LiPart.MVPA -> MVPA
        LiPart.RHR -> RHR
        LiPart.SRI -> SRI
        LiPart.TST -> TST
    }

    // ---- fitness norms (HUNT 3, Loe et al. 2013) ---------------------------------------------------------------

    private fun vo2Mean25(male: Boolean) = if (male) 54.4 else 43.0
    private fun vo2Sd(male: Boolean) = if (male) 8.4 else 7.7
    private const val VO2_DECLINE = 0.35 // ml/kg/min per year (3,5 per decade)

    fun vo2Mean(age: Double, male: Boolean) = vo2Mean25(male) - VO2_DECLINE * (age.coerceIn(20.0, 90.0) - 25)

    fun vo2Percentile(vo2: Double, age: Double, male: Boolean): Double =
        100 * phi((vo2 - vo2Mean(age, male)) / vo2Sd(male))

    /** Age at which the HUNT mean equals the given VO2max (NTNU fitness age), limited to 20–90. */
    fun fitnessAge(vo2: Double, male: Boolean): Double = (25 + (vo2Mean25(male) - vo2) / VO2_DECLINE).coerceIn(20.0, 90.0)

    /** Mandsager et al. 2018 groups. */
    fun vo2Group(pct: Double) = when {
        pct < 25 -> "Niedrig"
        pct < 50 -> "Unterdurchschnittlich"
        pct < 75 -> "Überdurchschnittlich"
        pct < 97.7 -> "Hoch"
        else -> "Elite"
    }

    /** Standard normal CDF (Abramowitz & Stegun 7.1.26, |error| < 1,5e-7). */
    fun phi(z: Double): Double {
        val x = abs(z) / sqrt(2.0)
        val t = 1 / (1 + 0.3275911 * x)
        val y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
        return if (z >= 0) (1 + y) / 2 else (1 - y) / 2
    }

    fun label(index: Double?) = when {
        index == null -> "Zu wenig Daten"
        index >= 85 -> "Sehr gut"
        index >= 70 -> "Gut"
        index >= 50 -> "Mittel"
        else -> "Ausbaufähig"
    }

    // ---- assembly ---------------------------------------------------------------------------------------------

    /** Index, coverage and domain scores from the part scores that have data. */
    fun assemble(scores: Map<LiPart, Double>): Triple<Double?, Double, Map<LiDomain, Double>> {
        val domains = LinkedHashMap<LiDomain, Double>()
        var coverage = 0.0
        for (d in LiDomain.entries) {
            val parts = LiPart.of(d).filter { it in scores }
            if (parts.isEmpty()) continue
            val sh = parts.sumOf { it.share }
            domains[d] = parts.sumOf { it.share * scores.getValue(it) } / sh
            coverage += d.weight * sh / LiPart.of(d).sumOf { it.share }
        }
        val w = domains.keys.sumOf { it.weight }
        val index = if (w > 0 && coverage >= MIN_COVERAGE - 1e-9) domains.entries.sumOf { (d, s) -> d.weight * s } / w else null
        return Triple(index, coverage, domains)
    }

    private fun median(xs: List<Double>): Double {
        val s = xs.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** VO2max as of a day: a recent Garmin value (≤ 60 d, validated against lab tests), else Gapmin's estimate, else an older Garmin value. */
    fun vo2At(end: Long, estimates: List<Vo2Point>, garmin: List<GarminValue>): Pair<Double, String>? {
        val g = garmin.mapNotNull { v -> runCatching { LocalDate.parse(v.date).toEpochDay() }.getOrNull()?.let { it to v.value } }
            .filter { it.first <= end }.maxByOrNull { it.first }
        if (g != null && g.first > end - 60) return g.second to "Garmin"
        val recent = estimates.filter { it.epochDay in (end - 89)..end }.takeLast(8).map { it.value }
        if (recent.size >= 3) return median(recent) to "Gapmin, ${recent.size} Läufe"
        if (g != null && g.first > end - 365) return g.second to "Garmin, ${end - g.first} T alt"
        return null
    }

    private class Ctx(
        val byDay: Map<Long, DayIn>,
        val nights: Map<Long, SleepNight>,
        val sri: Map<Long, Double>,
        val vo2: List<Vo2Point>,
        val garminVo2: List<GarminValue>,
        val profile: LiProfile,
        val today: Long,
    )

    private fun values(c: Ctx, end: Long): Map<LiPart, LiValue> {
        val out = LinkedHashMap<LiPart, LiValue>()
        fun put(p: LiPart, x: Double, n: Int, detail: String? = null) { out[p] = LiValue(p, x, curve(p).score(x), n, detail) }

        // activity and resting HR: complete days only (today is still running)
        val actEnd = if (end >= c.today) c.today - 1 else end
        val win = ((actEnd - WINDOW + 1)..actEnd).mapNotNull { c.byDay[it] }
        val worn = win.filter { it.worn && (it.steps ?: 0.0) > 0 }
        if (worn.size >= 14) {
            put(LiPart.STEPS, worn.mapNotNull { it.steps }.average(), worn.size)
            if (worn.any { it.im != null }) put(LiPart.MVPA, worn.sumOf { it.im ?: 0.0 } / worn.size * 7, worn.size)
        }
        val rhr = win.mapNotNull { it.rhr }.filter { it in 25.0..130.0 }
        if (rhr.size >= 14) put(LiPart.RHR, median(rhr), rhr.size)

        // sleep: nights that ended in the window, including the day itself
        val nights = ((end - WINDOW + 1)..end).mapNotNull { c.nights[it] }.filter { it.tstMin > 60 }
        if (nights.size >= 10) put(LiPart.TST, nights.sumOf { it.tstMin } / nights.size / 60, nights.size)
        val sri = ((end - WINDOW + 1)..end).mapNotNull { c.sri[it] }
        if (sri.size >= 3) put(LiPart.SRI, sri.average(), sri.size)

        // fitness: percentile for age and sex
        val age = c.profile.age(end)
        val male = c.profile.male
        val vo2 = vo2At(end, c.vo2, c.garminVo2)
        if (vo2 != null && age != null && male != null) {
            val pct = vo2Percentile(vo2.first, age.toDouble(), male)
            out[LiPart.VO2] = LiValue(LiPart.VO2, vo2.first, curve(LiPart.VO2).score(pct), 1, vo2.second)
        }
        return out
    }

    private fun dayOf(c: Ctx, end: Long): LiDay {
        val v = values(c, end)
        val (index, coverage, domains) = assemble(v.mapValues { it.value.score })
        return LiDay(end, index, coverage, domains, v)
    }

    /** Next improvement step of a measure: the next support point of its curve, −5 bpm resting HR, +1 MET VO2max. */
    fun target(v: LiValue, profile: LiProfile, epochDay: Long): Double? = when (v.part) {
        LiPart.STEPS -> listOf(3000.0, 5000.0, 7000.0, 10000.0, 12000.0).firstOrNull { it > v.value + 100 }
        LiPart.MVPA -> listOf(75.0, 150.0, 225.0, 300.0, 375.0, 600.0).firstOrNull { it > v.value + 5 }
        LiPart.RHR -> (v.value - 5).coerceAtLeast(45.0).takeIf { it < v.value - 0.5 }
        LiPart.SRI -> listOf(75.62, 80.99, 85.22, 89.80).firstOrNull { it > v.value + 0.5 }
        LiPart.TST -> when {
            v.value < 6.34 -> 6.34
            v.value < 7.28 -> 7.28
            v.value > 9.0 -> 9.0
            else -> null
        }
        LiPart.VO2 -> if (profile.male != null && profile.age(epochDay) != null && v.score < 99.5) v.value + 3.5 else null
    }

    private fun scoreOf(p: LiPart, x: Double, profile: LiProfile, epochDay: Long): Double? =
        if (p == LiPart.VO2) {
            val age = profile.age(epochDay); val male = profile.male
            if (age == null || male == null) null else curve(p).score(vo2Percentile(x, age.toDouble(), male))
        } else curve(p).score(x)

    fun levers(day: LiDay, profile: LiProfile, max: Int = 3): List<LiLever> {
        val base = day.index ?: return emptyList()
        val scores = day.values.mapValues { it.value.score }
        return day.values.values.mapNotNull { v ->
            val to = target(v, profile, day.epochDay) ?: return@mapNotNull null
            val s = scoreOf(v.part, to, profile, day.epochDay) ?: return@mapNotNull null
            val idx = assemble(scores + (v.part to s)).first ?: return@mapNotNull null
            LiLever(v.part, v.value, to, idx - base).takeIf { it.gain >= 0.3 }
        }.sortedByDescending { it.gain }.take(max)
    }

    /**
     * Index of `today` (or the newest day with data before it) and its history over `historyDays`, plus levers and the extra
     * measures. `db` is only needed for the cadence (minute samples); without it those stay empty.
     */
    fun compute(
        days: List<HealthDay>,
        nights: List<SleepNight>,
        sri: Map<String, Double>,
        training: TrainingSummary?,
        garmin: GarminDaily,
        profile: LiProfile,
        today: Long = LocalDate.now().toEpochDay(),
        db: Sql? = null,
        historyDays: Int = 400,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LongevityState? {
        if (days.isEmpty() && nights.isEmpty()) return null
        val byDay = days.associate { d ->
            // without minute samples (Garmin export days) the day total counts as worn
            d.epochDay to DayIn(d.steps, d.hrMinutes == 0 || d.hrMinutes >= 600, d.imWeighted, d.restingHr)
        }
        val c = Ctx(
            byDay = byDay,
            nights = nights.associateBy { LocalDate.parse(it.night).toEpochDay() },
            sri = sri.mapKeys { LocalDate.parse(it.key).toEpochDay() },
            vo2 = training?.vo2 ?: emptyList(),
            garminVo2 = garmin.vo2max,
            profile = profile,
            today = today,
        )
        val first = minOf(byDay.keys.minOrNull() ?: today, c.nights.keys.minOrNull() ?: today)
        val history = (maxOf(first, today - historyDays)..today).map { dayOf(c, it) }.filter { it.index != null }
        val day = history.lastOrNull() ?: dayOf(c, today)
        if (day.values.isEmpty()) return null
        val vo2 = vo2At(day.epochDay, c.vo2, c.garminVo2)
        return LongevityState(
            day = day,
            history = history,
            levers = levers(day, profile),
            extras = extras(days, nights, day, vo2?.first, profile, db, zone),
            profile = profile,
            age = profile.age(day.epochDay),
            vo2 = vo2,
        )
    }

    // ---- extra measures -----------------------------------------------------------------------------------------

    fun extras(days: List<HealthDay>, nights: List<SleepNight>, day: LiDay, vo2: Double?, profile: LiProfile, db: Sql?, zone: ZoneId): LiExtras {
        val end = day.epochDay
        val age = profile.age(end)
        val male = profile.male
        val win = days.filter { it.epochDay in (end - WINDOW + 1)..end && (it.steps ?: 0.0) > 0 }
        val cad = if (db != null) runCatching { cadence(db, end, zone) }.getOrNull() else null

        fun rhrMedian(to: Long): Double? {
            val xs = days.filter { it.epochDay in (to - WINDOW + 1)..to }.mapNotNull { it.restingHr }.filter { it in 25.0..130.0 }
            return if (xs.size >= 14) median(xs) else null
        }
        val rhrNow = rhrMedian(end)
        val yearAgo = rhrMedian(end - 365)
        val ago90 = rhrMedian(end - 90)
        val (delta, ref) = when {
            rhrNow != null && yearAgo != null -> (rhrNow - yearAgo) to "vor 1 Jahr"
            rhrNow != null && ago90 != null -> (rhrNow - ago90) to "vor 90 Tagen"
            else -> null to null
        }

        val from = LocalDate.ofEpochDay(end - WINDOW + 1).toString()
        val to = LocalDate.ofEpochDay(end).toString()
        val win28 = nights.filter { it.night in from..to }
        val dips = win28.mapNotNull { it.physiology.hrDip }.filter { it in -0.5..0.8 }
        val hrv = days.filter { it.epochDay in (end - WINDOW + 1)..end }.mapNotNull { it.hrvNight }.filter { it > 0 }

        return LiExtras(
            fitnessAge = if (vo2 != null && male != null) fitnessAge(vo2, male) else null,
            vo2Percentile = if (vo2 != null && male != null && age != null) vo2Percentile(vo2, age.toDouble(), male) else null,
            peak30 = cad?.first, briskMin = cad?.second, cadenceDays = cad?.third ?: 0,
            activeDays = win.count { (it.steps ?: 0.0) >= 7000 }, stepDays = win.size,
            rhrDelta = delta, rhrDeltaRef = ref,
            hrDip = if (dips.size >= 5) dips.average() else null,
            nonDipShare = if (dips.size >= 5) dips.count { it < 0.10 }.toDouble() / dips.size else null,
            dipNights = dips.size,
            hrv = if (hrv.size >= 7) exp(hrv.map { ln(it) }.average()) else null,
            hrvNights = hrv.size,
        )
    }

    /** Longest gap over which the steps of one sample are spread evenly (the watch writes every few minutes up to 15). */
    const val MAX_SPREAD_S = 900L

    /**
     * Steps per minute from the stored samples. A sample holds the steps since the previous measured sample of its device;
     * they are spread evenly over those minutes (at most [MAX_SPREAD_S]; after a longer gap the spread is unknown and the sample
     * is left out). Minute keys are the minute start (unix s / 60). Two devices: the larger value of a minute counts.
     */
    fun stepsPerMinute(rows: List<Triple<String, Long, Long>>): Map<Long, Double> {
        val out = HashMap<Long, Double>()
        for ((_, list) in rows.groupBy { it.first }) {
            val mine = HashMap<Long, Double>()
            var prev: Long? = null
            for ((_, ts, steps) in list.sortedBy { it.second }) {
                val p = prev
                prev = ts
                if (p == null || steps <= 0) continue
                val dt = ts - p
                if (dt <= 0 || dt > MAX_SPREAD_S) continue
                // the sample closes the interval (p, ts]: minutes ending at ts, ts − 60, …
                val n = maxOf(1L, (dt + 30) / 60)
                val per = steps.toDouble() / n
                for (k in 0 until n) {
                    val m = (ts - 1 - k * 60) / 60
                    mine[m] = (mine[m] ?: 0.0) + per
                }
            }
            for ((m, v) in mine) out[m] = maxOf(out[m] ?: 0.0, v)
        }
        return out
    }

    /**
     * Peak-30 cadence (mean of the 30 highest minutes of a day, del Pozo Cruz et al. 2022) and minutes ≥ 100 steps/min
     * (moderate intensity, Tudor-Locke et al.), each averaged over the days of the window with ≥ 1 000 steps.
     */
    fun cadence(db: Sql, end: Long, zone: ZoneId): Triple<Double, Double, Int>? {
        val fromTs = LocalDate.ofEpochDay(end - WINDOW + 1).atStartOfDay(zone).toEpochSecond()
        val toTs = LocalDate.ofEpochDay(end + 1).atStartOfDay(zone).toEpochSecond()
        val rows = db.query(
            "SELECT device_id, ts, steps FROM minute_samples WHERE ts > ? AND ts <= ? AND steps IS NOT NULL AND steps >= 0 ORDER BY device_id, ts",
            listOf(fromTs - MAX_SPREAD_S, toTs),
        ).mapNotNull { r -> val ts = r[1].lng() ?: return@mapNotNull null; Triple(r[0].str() ?: "", ts, r[2].lng() ?: 0L) }
        val perMin = stepsPerMinute(rows)
        val byDay = HashMap<Long, MutableList<Double>>()
        for ((m, v) in perMin) {
            val ts = m * 60
            if (ts < fromTs || ts >= toTs) continue
            byDay.getOrPut(Instant.ofEpochSecond(ts).atZone(zone).toLocalDate().toEpochDay()) { ArrayList() }.add(v)
        }
        val per = byDay.values.filter { it.sum() >= 1000 }.map { xs ->
            val top = xs.sortedDescending().take(30)
            top.sum() / 30 to xs.count { it >= 100 }.toDouble()
        }
        if (per.size < 7) return null
        return Triple(per.map { it.first }.average(), per.map { it.second }.average(), per.size)
    }

    // ---- formatting helpers shared by the UI -----------------------------------------------------------------------

    fun fmtValue(p: LiPart, x: Double): String = when (p) {
        LiPart.STEPS -> Fmt.num(Math.round(x / 100.0) * 100.0)
        LiPart.MVPA, LiPart.RHR -> Fmt.num(x)
        LiPart.SRI -> Fmt.num(x, 1)
        LiPart.TST -> Fmt.hm(x * 60)
        LiPart.VO2 -> Fmt.num(x, 1)
    }

    fun points(d: LiDomain, s: Double) = (d.weight * s).roundToInt()
}
