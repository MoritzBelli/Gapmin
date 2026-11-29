package de.moritzbelli.gapmin.core

import java.time.Instant
import java.time.ZoneId

/**
 * Gadgetbridge stores Garmin steps, distance and active calories as running totals of the day: FitImporter writes the sum of the
 * watch's cumulative counters per activity type, and only AbstractSampleProvider.convertCumulativeSteps turns them into
 * per-sample values when Gadgetbridge reads them. Minutes without data are stored as -1.
 *
 * This converts one counter of one device back to per-sample values exactly like Gadgetbridge does (convertCumulativeSteps
 * and ActivityAnalysis): the value of a sample is the difference to the previous measured total of the same local day, the
 * first sample of a day holds its whole total, and a lower total adds nothing. A lower total within the day is normal: the
 * watch reports the counters per activity type (walking, running, ...) and a new monitoring file may lack a type, so the sum
 * drops and grows on from there. Keeping the old, higher total as reference instead would drop every step until the sum
 * catches up again.
 *
 * The watch does not write a record every minute (Gadgetbridge fills the gaps with -1 rows), so one value can hold the steps of
 * several minutes. Plausibility is therefore checked per elapsed minute (`maxPerMin`), not per row; it removes the jump when a
 * missing activity type comes back, whose steps were already counted.
 */
class Cumulative(private val zone: ZoneId = ZoneId.systemDefault(), private val maxPerMin: Long = Long.MAX_VALUE / 2) {
    private var prev = -1L
    private var prevTs = Long.MIN_VALUE
    private var prevDay = Long.MIN_VALUE

    /** Per-sample value for the running total `v` at `ts` (unix s); null for "not measured". */
    fun delta(ts: Long, v: Long?): Long? {
        if (v == null || v < 0) return null
        // the sample at 00:00 still closes the previous day (Garmin timestamps end the interval), as in Gadgetbridge's sameDay
        val day = Instant.ofEpochSecond(ts - 1).atZone(zone).toLocalDate().toEpochDay()
        val first = prev < 0 || day != prevDay
        val d = if (first) v else v - prev
        val minutes = maxOf(1L, (ts - prevTs + 59) / 60)
        prev = v
        prevTs = ts
        prevDay = day
        if (first) return d
        if (d <= 0) return 0
        // a jump far beyond what is possible in the elapsed time is a glitch, not activity
        return if (d.toDouble() / minutes > maxPerMin) null else d
    }

    companion object {
        /** Counters with their plausibility limits per minute: steps, distance (cm), active calories (kcal). */
        fun steps(zone: ZoneId = ZoneId.systemDefault()) = Cumulative(zone, 300)
        fun distanceCm(zone: ZoneId = ZoneId.systemDefault()) = Cumulative(zone, 60_000)
        fun kcal(zone: ZoneId = ZoneId.systemDefault()) = Cumulative(zone, 40)

        /** Read this long before the first row to rewrite, so the running total before it is known. */
        const val WARMUP_S = 26 * 3600L

        /**
         * Rewrites `minute_samples` imported by older versions, which hold the raw running totals. Returns the number of rows.
         */
        fun convertStoredMinuteSamples(db: Sql, zone: ZoneId = ZoneId.systemDefault()): Int {
            val devices = db.query("SELECT DISTINCT device_id FROM minute_samples").mapNotNull { it[0].str() }
            var n = 0
            val st = db.prepare("UPDATE minute_samples SET steps = ?, distance_cm = ?, active_kcal = ? WHERE device_id = ? AND ts = ?")
            try {
                db.transaction {
                    for (d in devices) {
                        val steps = steps(zone); val dist = distanceCm(zone); val kcal = kcal(zone)
                        val rows = db.query("SELECT ts, steps, distance_cm, active_kcal FROM minute_samples WHERE device_id = ? ORDER BY ts", listOf(d))
                        for (r in rows) {
                            val ts = r[0].lng() ?: continue
                            st.run(listOf(steps.delta(ts, r[1].lng()), dist.delta(ts, r[2].lng()), kcal.delta(ts, r[3].lng()), d, ts))
                            n++
                        }
                    }
                }
            } finally {
                st.close()
            }
            return n
        }
    }
}
