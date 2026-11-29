package de.moritzbelli.gapmin.core

import java.time.Instant
import java.time.ZoneId

/**
 * Gadgetbridge stores Garmin steps, distance and active calories as running totals of the day: FitImporter writes the sum of the
 * watch's cumulative counters per activity type, and only AbstractSampleProvider.convertCumulativeSteps turns them into
 * per-sample values when Gadgetbridge reads them. Minutes without data are stored as -1.
 *
 * This converts one counter of one device back to per-sample values. The counter restarts at midnight on the watch; a reset is
 * recognised by the value going down, or by a new local day after a gap of more than [RESET_GAP_S] (no sample around midnight).
 */
class Cumulative(private val zone: ZoneId = ZoneId.systemDefault()) {
    private var prev = -1L
    private var prevTs = Long.MIN_VALUE
    private var prevDay = Long.MIN_VALUE

    /** Per-sample value for the running total `v` at `ts` (unix s); null for "not measured". */
    fun delta(ts: Long, v: Long?): Long? {
        if (v == null || v < 0) return null
        // the sample at 00:00 still closes the previous day (Garmin timestamps end the interval)
        val day = Instant.ofEpochSecond(ts - 1).atZone(zone).toLocalDate().toEpochDay()
        val reset = prev < 0 || v < prev || (day != prevDay && ts - prevTs > RESET_GAP_S)
        val d = if (reset) v else v - prev
        prev = v
        prevTs = ts
        prevDay = day
        return d
    }

    companion object {
        const val RESET_GAP_S = 3 * 3600L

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
                        val steps = Cumulative(zone); val dist = Cumulative(zone); val kcal = Cumulative(zone)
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
