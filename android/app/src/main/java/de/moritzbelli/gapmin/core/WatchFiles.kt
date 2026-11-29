package de.moritzbelli.gapmin.core

/**
 * Reads the watch's own wellness files (FIT monitoring, sleep and HRV-status files) into the same tables a Gadgetbridge
 * import fills, so days and nights from the Garmin Connect export get the same day curves and hypnograms.
 *
 * The field numbers were checked against Gadgetbridge's parsed values of the same files (see docs/GADGETBRIDGE-DATEN.md).
 * Counters (steps, distance, active calories) are running totals per activity type and need all records in time order, so
 * they are collected and written in [finish]; everything else is written file by file.
 */
class WatchFiles(private val db: Sql, private val device: String) {
    companion object {
        private const val EPOCH = 631065600L
        const val TYPE_MONITORING = 32L
        const val TYPE_SLEEP = 49L
        const val TYPE_HRV_STATUS = 68L

        /** FIT file type from the file_id message (null if not a FIT file). */
        fun fileType(bytes: ByteArray): Long? {
            var t: Long? = null
            try {
                Fit.scan(bytes, setOf(0)) { _, _, _, f -> t = f[0]; throw Found }
            } catch (_: Found) {
                // file_id is the first message: stop there
            }
            return t
        }

        private object Found : RuntimeException() {
            private fun readResolve(): Any = Found
        }

        // Garmin sleep assessment (message 346): field → metric (scores 0–100, count, stress × 100)
        private val SLEEP_STATS = mapOf(
            0 to "gsleep_awake", 1 to "gsleep_awake_time", 2 to "gsleep_awakenings_score", 3 to "gsleep_deep",
            4 to "gsleep_duration", 5 to "gsleep_light", 7 to "gsleep_quality", 8 to "gsleep_recovery", 9 to "gsleep_rem",
            10 to "gsleep_restlessness", 11 to "gsleep_awakenings", 14 to "gsleep_interruptions",
        )
    }

    /** Data at or after this time is left out (another device, e.g. Gadgetbridge, already has it). */
    private val skipFrom: Long = db.one("SELECT MIN(ts) FROM minute_samples WHERE device_id != ?", listOf(device)).lng() ?: Long.MAX_VALUE
    private val counters = ArrayList<Monitor.Rec>()
    var files = 0
        private set
    /** Earliest sleep data written (for SleepJob.recompute), null if none. */
    var earliestSleepTs: Long? = null
        private set

    private val metric = db.prepare("INSERT OR REPLACE INTO metric_samples (metric, device_id, ts, value) VALUES (?,?,?,?)")
    private val hr = db.prepare(
        "INSERT INTO minute_samples (device_id, ts, hr) VALUES (?,?,?) ON CONFLICT(device_id, ts) DO UPDATE SET hr = excluded.hr",
    )

    private fun put(name: String, ts: Long, v: Double) { if (ts < skipFrom) metric.run(listOf(name, device, ts, v)) }

    /** Reads one file if it is a wellness file. Returns false for other files (activities etc.). */
    fun add(bytes: ByteArray): Boolean {
        when (fileType(bytes)) {
            TYPE_MONITORING -> monitoring(bytes)
            TYPE_SLEEP -> sleep(bytes)
            TYPE_HRV_STATUS -> hrvStatus(bytes)
            else -> return false
        }
        files++
        return true
    }

    private fun monitoring(bytes: ByteArray) {
        db.transaction {
            Fit.scan(bytes, setOf(55, 227, 297, 211, 269)) { global, ts, last, f ->
                when (global) {
                    55 -> {
                        val t = ts ?: f[26]?.let { t16 -> Fit.fromTs16(last, t16) } ?: return@scan
                        if (t >= skipFrom) return@scan
                        f[27]?.takeIf { it in 25..250 }?.let { hr.run(listOf(device, t, it)) }
                        // intensity minutes and climbing are increments per record
                        f[33]?.takeIf { it in 1..60 }?.let { put("intensity_moderate", t, it.toDouble()) }
                        f[34]?.takeIf { it in 1..60 }?.let { put("intensity_vigorous", t, it.toDouble()) }
                        f[31]?.takeIf { it in 1..100_000 }?.let { put("ascent", t, it / 1000.0) }
                        f[32]?.takeIf { it in 1..100_000 }?.let { put("descent", t, it / 1000.0) }
                    }
                    227 -> {
                        // stress_level: value (sint16, < 0 = not measured), time; field 3 = Body Battery
                        val t = f[1]?.plus(EPOCH) ?: return@scan
                        f[0]?.takeIf { it in 0..100 }?.let { put("stress", t, it.toDouble()) }
                        f[3]?.takeIf { it in 0..100 }?.let { put("body_battery", t, it.toDouble()) }
                    }
                    297 -> f[0]?.takeIf { it in 100..8000 }?.let { v -> ts?.let { put("respiration", it, v / 100.0) } }
                    211 -> (f[1] ?: f[0])?.takeIf { it in 21..149 }?.let { v -> ts?.let { put("resting_hr", it, v.toDouble()) } }
                    269 -> f[0]?.takeIf { it in 51..100 }?.let { v -> ts?.let { put("spo2", it, v.toDouble()) } }
                }
            }
        }
        for (r in Monitor.records(bytes)) if (r.ts < skipFrom) counters.add(r)
    }

    private fun sleep(bytes: ByteArray) {
        val stats = HashMap<String, Double>()
        var score: Double? = null
        var start: Long? = null
        var end: Long? = null
        var restless: Double? = null
        db.transaction {
            Fit.scan(bytes, setOf(275, 346, 382, 521)) { global, ts, _, f ->
                when (global) {
                    275 -> {
                        val t = ts ?: return@scan
                        val st = f[0]?.takeIf { it in 0..4 } ?: return@scan
                        if (t < skipFrom) {
                            put("sleep_stage", t, st.toDouble())
                            earliestSleepTs = minOf(earliestSleepTs ?: t, t)
                        }
                    }
                    346 -> {
                        for ((k, name) in SLEEP_STATS) f[k]?.takeIf { it in 0..100 }?.let { stats[name] = it.toDouble() }
                        f[15]?.takeIf { it in 0..10_000 }?.let { stats["gsleep_stress"] = it / 100.0 }
                        if (score == null) f[6]?.takeIf { it in 1..100 }?.let { score = it.toDouble() }
                    }
                    382 -> restless = f[1]?.toDouble()
                    521 -> {
                        f[1]?.takeIf { it in 1..100 }?.let { score = it.toDouble() }
                        start = f[3]?.plus(EPOCH)
                        end = f[5]?.plus(EPOCH)
                    }
                }
            }
            start?.let { put("sleep_event", it, 0.0); earliestSleepTs = minOf(earliestSleepTs ?: it, it) }
            val wake = end ?: return@transaction
            put("sleep_event", wake, 1.0)
            score?.let { put("garmin_sleep_score", wake, it) }
            for ((k, v) in stats) put(k, wake, v)
            restless?.let { put("gsleep_restless", wake, it) }
        }
    }

    private fun hrvStatus(bytes: ByteArray) {
        db.transaction {
            Fit.scan(bytes, setOf(370, 371)) { global, ts, _, f ->
                val t = ts ?: return@scan
                if (t >= skipFrom) return@scan
                when (global) {
                    371 -> f[0]?.let { v -> (v / 128.0).takeIf { it > 0 && it < 400 }?.let { put("hrv", t, it) } }
                    370 -> {
                        fun ms(k: Int) = f[k]?.let { Math.round(it / 128.0) }
                        db.exec(
                            "INSERT OR REPLACE INTO hrv_summary (device_id, ts, weekly_avg, last_night_avg, last_night_5min_high, baseline_low_upper, baseline_balanced_lower, baseline_balanced_upper, status) VALUES (?,?,?,?,?,?,?,?,?)",
                            listOf(device, t, ms(0), ms(1), ms(2), ms(3), ms(4), ms(5), f[6]),
                        )
                    }
                }
            }
        }
    }

    /** Writes the counters (steps, distance, active calories) and closes the statements. */
    fun finish() {
        try {
            if (counters.isEmpty()) return
            counters.sortBy { it.ts }
            val steps = Monitor.increments(counters, 0) { it.steps }
            val dist = Monitor.increments(counters, 0) { it.distanceCm }
            val kcal = Monitor.increments(counters, 0) { it.kcal }
            val st = db.prepare(
                """INSERT INTO minute_samples (device_id, ts, steps, distance_cm, active_kcal) VALUES (?,?,?,?,?)
                   ON CONFLICT(device_id, ts) DO UPDATE SET steps = excluded.steps, distance_cm = excluded.distance_cm, active_kcal = excluded.active_kcal""",
            )
            try {
                db.transaction {
                    for (ts in (steps.keys + dist.keys + kcal.keys).toSortedSet()) {
                        st.run(listOf(device, ts, steps[ts] ?: 0L, dist[ts], kcal[ts] ?: 0L))
                    }
                }
            } finally {
                st.close()
            }
        } finally {
            metric.close()
            hr.close()
        }
    }
}
