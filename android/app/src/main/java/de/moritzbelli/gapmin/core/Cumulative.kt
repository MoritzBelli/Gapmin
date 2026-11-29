package de.moritzbelli.gapmin.core

/**
 * See docs/GADGETBRIDGE-DATEN.md before changing anything here.
 *
 * Gadgetbridge stores Garmin steps, distance and active calories as running totals: FitImporter writes the sum of the watch's
 * cumulative counters on every sample, and the counter restarts when the watch's day starts. Minutes without data are -1.
 *
 * This converts one counter of one device back to per-sample values the way Gadgetbridge adds them up for its day totals:
 * a sample counts what the total grew since the previous measured sample, a lower total (the watch's counter restarted) adds
 * nothing, and the local midnight changes nothing. The restart follows the watch's clock, not the phone's (the watch had a
 * wrong time zone for a while and restarted at 01:00), so a reset at our midnight would count the previous day again.
 * Checked against a real export: the day totals equal Gadgetbridge's (18388 and 3919 steps on 28/29 Nov 2026).
 *
 * The watch does not report every minute; one sample can hold the steps of a quarter of an hour. There is no plausibility
 * filter, Gadgetbridge has none either.
 */
class Cumulative {
    private var prev = -1L

    /** Per-sample value for the running total `v` (`ts` is kept for callers); null for "not measured". */
    @Suppress("UNUSED_PARAMETER")
    fun delta(ts: Long, v: Long?): Long? {
        if (v == null || v < 0) return null
        val d = if (prev < 0) v else maxOf(0L, v - prev)
        prev = v
        return d
    }

    companion object {
        /** Counters: steps, distance (cm), active calories (kcal). */
        fun steps() = Cumulative()
        fun distanceCm() = Cumulative()
        fun kcal() = Cumulative()

        /** Read this long before the first row to rewrite, so the running total before it is known. */
        const val WARMUP_S = 26 * 3600L

        /**
         * Rewrites `minute_samples` imported by older versions, which hold the raw running totals. Returns the number of rows.
         */
        fun convertStoredMinuteSamples(db: Sql): Int {
            val devices = db.query("SELECT DISTINCT device_id FROM minute_samples").mapNotNull { it[0].str() }
            var n = 0
            val st = db.prepare("UPDATE minute_samples SET steps = ?, distance_cm = ?, active_kcal = ? WHERE device_id = ? AND ts = ?")
            try {
                db.transaction {
                    for (d in devices) {
                        val steps = steps(); val dist = distanceCm(); val kcal = kcal()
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
