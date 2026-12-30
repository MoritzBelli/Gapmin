package de.moritzbelli.gapmin.core

import java.time.ZoneId
import kotlin.math.abs

/** Sleep the watch did not record, guessed from the minute data. Counts only once the user has confirmed it. */
data class PossibleSleep(
    val deviceId: String, val startTs: Long, val endTs: Long, val status: Int,
    val hrAvg: Double?, val hrLimit: Double?, val stressAvg: Double?,
) {
    val minutes: Double get() = (endTs - startTs) / 60.0

    /** The night (its date) this belongs to: the one it is part of or would join, else the day it ends. */
    fun nightOf(nights: List<SleepNight>, zone: ZoneId = ZoneId.systemDefault()): String =
        nights.firstOrNull { startTs <= it.outTs + Sleep.JOIN_GAP_S && endTs >= it.bedTs - Sleep.JOIN_GAP_S }?.night
            ?: SleepJob.localClock(endTs, zone).date
}

/**
 * Finds sleep that is missing from the watch's recordings (a nap, one half of a split night): stretches without steps in which
 * the heart rate is close to the personal sleeping heart rate, stress is in the resting range and Body Battery does not fall.
 * Lying still awake looks the same to these signals, so a find is only a question to the user (see [decide]).
 * Rationale: docs/research/schlaf-score.md. All thresholds are in [Config].
 */
object SleepEstimate {
    const val OPEN = 0
    const val CONFIRMED = 1
    const val REJECTED = 2

    data class Config(
        /** Only the last days are searched; older gaps nobody can remember. */
        val lookbackDays: Int = 30,
        val baselineNights: Int = 28,
        val minBaselineNights: Int = 5,
        /** Heart rate limit between the mean sleeping (0) and the median resting awake heart rate (1). */
        val hrShare: Double = 0.4,
        /** Half width of the running median of the heart rate (min). */
        val smoothMin: Int = 2,
        /** Shorter interruptions (turning over, a missing value) do not end a stretch (min). */
        val mergeGapMin: Int = 5,
        val minDurationMin: Int = 20,
        /** Rest directly before or after a recorded sleep is lying in bed, not a separate sleep (min). */
        val recordingMarginMin: Int = 20,
        /** Garmin's resting range ends at 25. */
        val maxStress: Double = 25.0,
        val minStressSamples: Int = 3,
        /** A step count covers the time since the previous record, at most this long (min). */
        val stepsBackMin: Int = 5,
        /** Body Battery is compared between the values nearest to start and end, at most this far away (min). */
        val bodyBatteryNearMin: Int = 20,
    )

    val CONFIG = Config()

    class Minute(val ts: Long, val hr: Double?, val steps: Long?)
    class Found(val start: Long, val end: Long, val hrAvg: Double, val hrLimit: Double, val stressAvg: Double)

    /** Pure detection. `recorded` are the sleep intervals the watch already knows, `minutes` and the samples are sorted by time. */
    fun detect(
        minutes: List<Minute>, recorded: List<LongRange>, sleepHr: Double, stress: List<Sample>, bodyBattery: List<Sample>, c: Config = CONFIG,
    ): List<Found> {
        if (minutes.isEmpty()) return emptyList()
        val t0 = minutes.first().ts / 60
        val n = (minutes.last().ts / 60 - t0 + 1).toInt()
        val hr = DoubleArray(n) { Double.NaN }
        val moving = BooleanArray(n)
        var prev = -1
        for (m in minutes) {
            val i = (m.ts / 60 - t0).toInt()
            if (m.hr != null && m.hr > 25 && m.hr < 220) hr[i] = m.hr
            if (m.steps != null) {
                if (m.steps > 0) for (k in maxOf(0, prev + 1, i - c.stepsBackMin + 1)..i) moving[k] = true
                prev = i
            }
        }
        val inRecording = BooleanArray(n)
        for (r in recorded) {
            val a = (r.first / 60 - t0).coerceIn(0, n.toLong()).toInt()
            val b = (r.last / 60 - t0).coerceIn(-1, n - 1L).toInt()
            for (i in a..b) inRecording[i] = true
        }
        val awake = (0 until n).filter { !hr[it].isNaN() && !moving[it] && !inRecording[it] }.map { hr[it] }.sorted()
        if (awake.isEmpty()) return emptyList()
        val awakeHr = awake[awake.size / 2]
        if (awakeHr <= sleepHr) return emptyList()
        val limit = sleepHr + c.hrShare * (awakeHr - sleepHr)

        fun calm(i: Int): Boolean {
            if (moving[i]) return false
            val xs = (maxOf(0, i - c.smoothMin)..minOf(n - 1, i + c.smoothMin)).map { hr[it] }.filter { !it.isNaN() }.sorted()
            return xs.isNotEmpty() && xs[xs.size / 2] <= limit
        }
        val runs = ArrayList<IntArray>()
        for (i in 0 until n) {
            if (!calm(i)) continue
            val last = runs.lastOrNull()
            if (last != null && i - last[1] - 1 <= c.mergeGapMin) last[1] = i else runs.add(intArrayOf(i, i))
        }

        val margin = c.recordingMarginMin * 60L
        val out = ArrayList<Found>()
        for ((a, b) in runs.map { it[0] to it[1] }) {
            if (b - a < c.minDurationMin) continue
            val start = (t0 + a) * 60
            val end = (t0 + b) * 60
            if (recorded.any { start <= it.last + margin && end >= it.first - margin }) continue
            val s = stress.filter { it.ts in start..end && it.value >= 0 }.map { it.value }
            if (s.size < c.minStressSamples || s.average() > c.maxStress) continue
            fun bb(t: Long) = bodyBattery.minByOrNull { abs(it.ts - t) }?.takeIf { abs(it.ts - t) <= c.bodyBatteryNearMin * 60L }?.value
            val b0 = bb(start)
            val b1 = bb(end)
            if (b0 != null && b1 != null && b1 < b0) continue
            out.add(Found(start, end, (a..b).map { hr[it] }.filter { !it.isNaN() }.average(), limit, s.average()))
        }
        return out
    }

    /**
     * Searches the last days again and replaces the open finds. What the user has confirmed or rejected stays as it is.
     * Changes neither nights nor scores.
     */
    fun update(db: Sql, c: Config = CONFIG) {
        val last = db.one("SELECT MAX(ts) FROM minute_samples WHERE hr IS NOT NULL").lng() ?: return
        val from = last - c.lookbackDays * 86400L
        val devices = db.query("SELECT DISTINCT device_id FROM minute_samples WHERE hr IS NOT NULL AND ts >= ?", listOf(from)).map { it[0].str()!! }
        val found = devices.associateWith { d ->
            val base = db.query(
                "SELECT hr_avg FROM sleep_nights WHERE device_id = ? AND hr_avg IS NOT NULL ORDER BY night DESC LIMIT ?", listOf(d, c.baselineNights),
            ).mapNotNull { it[0].num() }
            if (base.size < c.minBaselineNights) return@associateWith emptyList<Found>()
            fun metric(k: String) =
                db.query("SELECT ts, value FROM metric_samples WHERE metric = ? AND device_id = ? AND ts >= ? ORDER BY ts", listOf(k, d, from))
                    .mapNotNull { r -> r[1].num()?.let { Sample(r[0].lng()!!, it) } }
            val minutes = db.query("SELECT ts, hr, steps FROM minute_samples WHERE device_id = ? AND ts >= ? ORDER BY ts", listOf(d, from))
                .map { Minute(it[0].lng()!!, it[1].num(), it[2].lng()) }
            detect(minutes, SleepJob.recordedIntervals(db, d, from), base.average(), metric("stress"), metric("body_battery"), c)
        }
        db.transaction {
            db.exec("DELETE FROM sleep_estimates WHERE status = $OPEN")
            for ((d, xs) in found) {
                for (x in xs) {
                    val decided = db.one(
                        "SELECT 1 FROM sleep_estimates WHERE device_id = ? AND start_ts < ? AND end_ts > ? LIMIT 1", listOf(d, x.end, x.start),
                    )
                    if (decided != null) continue
                    db.exec(
                        "INSERT INTO sleep_estimates (device_id, start_ts, end_ts, status, hr_avg, hr_limit, stress_avg) VALUES (?,?,?,?,?,?,?)",
                        listOf(d, x.start, x.end, OPEN, x.hrAvg, x.hrLimit, x.stressAvg),
                    )
                }
            }
        }
    }

    /** The user's answer ([CONFIRMED], [REJECTED] or back to [OPEN]); the nights from there on are computed again. */
    fun decide(db: Sql, deviceId: String, startTs: Long, status: Int) {
        db.exec("UPDATE sleep_estimates SET status = ? WHERE device_id = ? AND start_ts = ?", listOf(status, deviceId, startTs))
        // a night built with (or only from) this stretch must not survive a withdrawn answer
        db.exec(
            """DELETE FROM sleep_nights WHERE device_id = ? AND EXISTS (SELECT 1 FROM sleep_estimates e
              WHERE e.device_id = sleep_nights.device_id AND e.start_ts = ? AND e.start_ts < sleep_nights.out_ts AND e.end_ts > sleep_nights.bed_ts)""",
            listOf(deviceId, startTs),
        )
        SleepJob.recompute(db, startTs)
    }

    fun list(db: Sql): List<PossibleSleep> =
        db.query("SELECT device_id, start_ts, end_ts, status, hr_avg, hr_limit, stress_avg FROM sleep_estimates ORDER BY start_ts").map { r ->
            PossibleSleep(r[0].str()!!, r[1].lng()!!, r[2].lng()!!, r[3].lng()!!.toInt(), r[4].num(), r[5].num(), r[6].num())
        }
}
