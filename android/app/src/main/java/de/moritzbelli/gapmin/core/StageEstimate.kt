package de.moritzbelli.gapmin.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Estimates the sleep stages of a nap that has only a start and an end. Learned from the user's own nights with stages of the
 * watch: per stage a Gaussian naive Bayes on three minute features (heart rate against the median of the session, its
 * minute-to-minute change, stress), joined by the stage transitions of those nights and decoded with Viterbi. The estimate
 * never changes the stage totals; in the stage sub-score of the night it counts with [weight], and only if it helps
 * (Sleep.stageMinutes). Design decision, not validated against polysomnography.
 */
object StageEstimate {
    private val STAGES = intArrayOf(Stage.LIGHT, Stage.DEEP, Stage.REM)
    private const val NIGHTS = 28
    private const val MIN_NIGHTS = 5
    private const val MIN_MINUTES_PER_STAGE = 30
    /** Neighbouring minutes are far from independent, so each one counts only partly against the transitions. */
    private const val EMISSION_WEIGHT = 0.3
    private const val FEATURES = 3

    /** One session minute by minute: features (null = not measured) and, for training, the stage of the watch. */
    class Session(val x: List<Array<Double?>>, val stage: IntArray? = null)

    class Model internal constructor(
        private val mean: Array<DoubleArray>, private val variance: Array<DoubleArray>, private val trans: Array<DoubleArray>,
    ) {
        fun decode(s: Session): IntArray {
            val n = s.x.size
            if (n == 0) return IntArray(0)
            val k = STAGES.size
            fun emission(t: Int, c: Int): Double {
                var sum = 0.0
                for (f in 0 until FEATURES) {
                    val v = s.x[t][f] ?: continue
                    sum += -0.5 * ((v - mean[c][f]) * (v - mean[c][f]) / variance[c][f] + ln(variance[c][f]))
                }
                return EMISSION_WEIGHT * sum
            }
            val back = Array(n) { IntArray(k) }
            // sleep starts light
            var best = DoubleArray(k) { c -> emission(0, c) + if (STAGES[c] == Stage.LIGHT) 0.0 else -20.0 }
            for (t in 1 until n) {
                val next = DoubleArray(k)
                for (c in 0 until k) {
                    var arg = 0
                    for (p in 1 until k) if (best[p] + ln(trans[p][c]) > best[arg] + ln(trans[arg][c])) arg = p
                    back[t][c] = arg
                    next[c] = best[arg] + ln(trans[arg][c]) + emission(t, c)
                }
                best = next
            }
            var c = best.indices.maxByOrNull { best[it] }!!
            val out = IntArray(n)
            for (t in n - 1 downTo 0) {
                out[t] = STAGES[c]
                c = back[t][c]
            }
            return out
        }
    }

    /** Null if a stage has too few minutes to learn from. */
    fun train(nights: List<Session>): Model? {
        val k = STAGES.size
        val sum = Array(k) { DoubleArray(FEATURES) }
        val sq = Array(k) { DoubleArray(FEATURES) }
        val count = Array(k) { IntArray(FEATURES) }
        val minutes = IntArray(k)
        val trans = Array(k) { DoubleArray(k) { 0.5 } }
        for (night in nights) {
            var prev = -1
            night.x.forEachIndexed { t, x ->
                val c = STAGES.indexOf(night.stage!![t])
                if (c >= 0) {
                    minutes[c]++
                    if (prev >= 0) trans[prev][c] += 1.0
                    for (f in 0 until FEATURES) {
                        val v = x[f] ?: continue
                        sum[c][f] += v
                        sq[c][f] += v * v
                        count[c][f]++
                    }
                }
                prev = c
            }
        }
        if (minutes.any { it < MIN_MINUTES_PER_STAGE }) return null
        val mean = Array(k) { c -> DoubleArray(FEATURES) { f -> if (count[c][f] > 0) sum[c][f] / count[c][f] else 0.0 } }
        val variance = Array(k) { c ->
            DoubleArray(FEATURES) { f -> if (count[c][f] > 1) maxOf(0.25, sq[c][f] / count[c][f] - mean[c][f] * mean[c][f]) else 1e6 }
        }
        for (row in trans) {
            val total = row.sum()
            for (i in row.indices) row[i] /= total
        }
        return Model(mean, variance, trans)
    }

    /** Minutes of `from..to`; `stageAt` labels them for training. */
    fun session(from: Long, to: Long, hr: List<Sample>, stress: List<Sample>, stageAt: ((Long) -> Int)? = null): Session {
        val n = ((to - from) / 60).toInt()
        fun perMinute(samples: List<Sample>): Array<Double?> {
            val sum = DoubleArray(n)
            val c = IntArray(n)
            for (s in samples) {
                val i = ((s.ts - from) / 60).toInt()
                if (s.ts >= from && i < n) {
                    sum[i] += s.value
                    c[i]++
                }
            }
            return Array(n) { if (c[it] > 0) sum[it] / c[it] else null }
        }
        val h = perMinute(hr)
        val st = perMinute(stress.filter { it.value >= 0 })
        fun around(a: Array<Double?>, i: Int, r: Int) = (maxOf(0, i - r)..minOf(n - 1, i + r)).mapNotNull { a[it] }
        val sorted = h.filterNotNull().sorted()
        val median = if (sorted.isEmpty()) null else sorted[sorted.size / 2]
        val change = Array<Double?>(n) { i -> if (i > 0 && h[i] != null && h[i - 1] != null) abs(h[i]!! - h[i - 1]!!) else null }
        val x = List(n) { i ->
            val level = around(h, i, 2)
            val moving = around(change, i, 5)
            val s = around(st, i, 3)
            arrayOf(
                if (level.isEmpty() || median == null) null else level.average() - median,
                if (moving.isEmpty()) null else moving.average(),
                if (s.isEmpty()) null else s.average(),
            )
        }
        return Session(x, stageAt?.let { at -> IntArray(n) { at(from + it * 60L + 30) } })
    }

    /** How often the estimate matches the watch on nights it has not seen, and what "always light" would reach. */
    data class Fit(val nights: Int, val agreement: Int, val alwaysLight: Int)

    fun evaluate(nights: List<Session>): Fit? {
        var hit = 0
        var light = 0
        var total = 0
        var used = 0
        for ((i, night) in nights.withIndex()) {
            val model = train(nights.filterIndexed { j, _ -> j != i }) ?: continue
            val got = model.decode(night)
            used++
            night.stage!!.forEachIndexed { t, s ->
                if (s in STAGES) {
                    total++
                    if (got[t] == s) hit++
                    if (s == Stage.LIGHT) light++
                }
            }
        }
        if (total == 0) return null
        return Fit(used, (hit * 100.0 / total).roundToInt(), (light * 100.0 / total).roundToInt())
    }

    private fun hr(db: Sql, device: String, a: Long, b: Long) =
        db.query("SELECT ts, hr FROM minute_samples WHERE device_id = ? AND hr > 0 AND ts >= ? AND ts < ? ORDER BY ts", listOf(device, a, b))
            .map { Sample(it[0].lng()!!, it[1].num()!!) }

    private fun stress(db: Sql, device: String, a: Long, b: Long) =
        db.query("SELECT ts, value FROM metric_samples WHERE metric = 'stress' AND device_id = ? AND ts >= ? AND ts < ? ORDER BY ts", listOf(device, a, b))
            .mapNotNull { r -> r[1].num()?.let { Sample(r[0].lng()!!, it) } }

    private fun nights(db: Sql, device: String): List<Session> =
        db.query("SELECT bed_ts, out_ts, details FROM sleep_nights WHERE device_id = ? ORDER BY night DESC LIMIT ?", listOf(device, NIGHTS * 2))
            .mapNotNull { r ->
                val bed = r[0].lng() ?: return@mapNotNull null
                val segments = Json.parse(r[2].str()).asMap()?.get("hypnogram").asList().orEmpty().mapNotNull { s ->
                    val l = s.asList() ?: return@mapNotNull null
                    Triple(l[0].asDouble()!!.toLong(), l[1].asDouble()!!.toLong(), l[2].asDouble()!!.toInt())
                }
                if (segments.none { it.third == Stage.DEEP || it.third == Stage.REM }) return@mapNotNull null
                val out = r[1].lng()!!
                session(bed, out, hr(db, device, bed, out), stress(db, device, bed, out)) { ts ->
                    val m = (ts - bed) / 60
                    segments.firstOrNull { m >= it.first && m < it.first + it.second }?.third ?: Stage.UNMEASURABLE
                }
            }.take(NIGHTS)

    /** Share of the estimate that goes beyond always saying "light": 0 (no better) to 1 (matches the watch). */
    fun weight(fit: Fit): Double =
        if (fit.alwaysLight >= 100) 0.0 else ((fit.agreement - fit.alwaysLight).toDouble() / (100 - fit.alwaysLight)).coerceIn(0.0, 1.0)

    /** Stage minutes of the naps of one day: stages of the watch count fully, estimated ones with [weight]. */
    private fun napStages(db: Sql, night: String, device: String): Sleep.NapStages? {
        var deep = 0.0
        var light = 0.0
        var rem = 0.0
        for (r in db.query("SELECT deep_min, light_min, rem_min, details FROM sleep_naps WHERE date = ? AND device_id = ?", listOf(night, device))) {
            val d = Json.parse(r[3].str()).asMap().orEmpty()
            if (d["source"].str() == null) {
                deep += r[0].num() ?: 0.0
                light += r[1].num() ?: 0.0
                rem += r[2].num() ?: 0.0
                continue
            }
            val f = d["fit"].asList()?.mapNotNull { it.asDouble()?.toInt() }?.takeIf { it.size == 3 } ?: continue
            val w = weight(Fit(f[0], f[1], f[2]))
            for (s in d["estimate"].asList().orEmpty()) {
                val l = s.asList() ?: continue
                val min = w * l[1].asDouble()!!
                when (l[2].asDouble()!!.toInt()) {
                    Stage.DEEP -> deep += min
                    Stage.LIGHT -> light += min
                    Stage.REM -> rem += min
                }
            }
        }
        return if (deep + light + rem > 0) Sleep.NapStages(deep, light, rem) else null
    }

    /** Stage sub-score and score of every night with naps on its day, computed from the stored columns (safe to repeat). */
    private fun countNaps(db: Sql) {
        val rows = db.query(
            """SELECT night, device_id, deep_min, light_min, rem_min, details, score_duration, score_continuity, score_recovery,
              score_stages, score_regularity, score_breathing FROM sleep_nights""",
        )
        for (r in rows) {
            val night = r[0].str()!!
            val details = LinkedHashMap<String, Any?>(Json.parse(r[5].str()).asMap().orEmpty())
            val nap = napStages(db, night, r[1].str() ?: "")
            if (nap == null && details["napStages"] == null) continue
            val (deep, light, rem) = Sleep.stageMinutes(r[2].num() ?: 0.0, r[3].num() ?: 0.0, r[4].num() ?: 0.0, nap)
            if (deep + light + rem <= 0 || r[9].num() == null) continue
            val parts = Sleep.parts(
                Sleep.PartInput(0.0, 1.0, 0.0, 0, 0.0, deep, light, rem, null, null, null, null, null, 0, null, Baselines(0, null, null, null, null)),
            )
            val stages = Sleep.componentScores(parts)[Component.STAGES] ?: continue
            // columns 6..11 are the sub-scores in the order of Component
            var sum = 0.0
            var w = 0.0
            for ((i, c) in Component.entries.withIndex()) {
                val v = (if (c == Component.STAGES) stages else r[6 + i].num()) ?: continue
                sum += c.weight * v
                w += c.weight
            }
            val score = Math.round(sum / w).toInt()
            if (nap == null) details.remove("napStages") else details["napStages"] = listOf(nap.deep, nap.light, nap.rem)
            details["label"] = Sleep.label(score)
            db.exec(
                "UPDATE sleep_nights SET score = ?, score_stages = ?, details = ? WHERE night = ?",
                listOf(score, stages, Json.write(details), night),
            )
        }
    }

    /** Writes "estimate" and "fit" into the details of every nap without stages of the watch. */
    fun update(db: Sql) {
        val naps = db.query("SELECT id, device_id, bed_ts, out_ts, details FROM sleep_naps")
            .filter { Json.parse(it[4].str()).asMap()?.get("source").str() != null }
        for ((device, list) in naps.groupBy { it[1].str() ?: "" }) {
            val nights = nights(db, device)
            val model = if (nights.size >= MIN_NIGHTS) train(nights) else null
            val fit = model?.let { evaluate(nights) }
            for (r in list) {
                val bed = r[2].lng()!!
                val out = r[3].lng()!!
                val details = LinkedHashMap<String, Any?>(Json.parse(r[4].str()).asMap().orEmpty().mapKeys { it.key.toString() })
                details.remove("estimate")
                details.remove("fit")
                val s = session(bed, out, hr(db, device, bed, out), stress(db, device, bed, out))
                val measured = s.x.count { it[0] != null }
                if (model != null && fit != null && measured >= 10 && measured * 2 >= s.x.size) {
                    val stages = model.decode(s)
                    val segments = ArrayList<IntArray>() // offset, duration, stage
                    stages.forEachIndexed { t, st ->
                        val last = segments.lastOrNull()
                        if (last != null && last[2] == st) last[1]++ else segments.add(intArrayOf(t, 1, st))
                    }
                    details["estimate"] = segments.map { it.toList() }
                    details["fit"] = listOf(fit.nights, fit.agreement, fit.alwaysLight)
                }
                db.exec("UPDATE sleep_naps SET details = ? WHERE id = ?", listOf(Json.write(details), r[0].str()))
            }
        }
        countNaps(db)
    }
}
