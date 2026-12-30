package de.moritzbelli.gapmin.core

import java.io.File
import java.time.ZoneId
import java.util.zip.ZipFile

/**
 * How the data is laid out (running totals, timestamps, FIT files): docs/GADGETBRIDGE-DATEN.md
 *
 * Import a Gadgetbridge export (ZIP backup or the bare "Gadgetbridge" SQLite file)
 * into the app database. Incremental and idempotent: every source table keeps a
 * watermark in `meta`, rows are upserted, tracks are parsed once.
 *
 * Table/column names follow Gadgetbridge's GBDaoGenerator (greenDAO); lookups are
 * case/underscore-insensitive so small naming differences between versions don't break.
 */
data class ImportProgress(val step: String, val fraction: Float)
data class ImportResult(val activities: Int, val tracks: Int, val samples: Int, val nights: Int, val ms: Long)

class GadgetbridgeImport(
    private val db: Sql,
    /** Opens a SQLite file read-only. */
    private val openSqlite: (File) -> Sql,
    private val tmpDir: File,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private companion object {
        const val SLEEP_EVENT = 74L // FIT event "sleep"
        const val MARGIN_S = 2 * 86400L // re-read the last two days so late-synced samples are not missed
        val MONITOR_FILE = Regex("(?:^|/)files/([^/]+)/MONITOR/.*\\.fit$", RegexOption.IGNORE_CASE)
        const val ASCENT = 24L // Gadgetbridge GENERIC_METRIC_SAMPLE type: ascent of the watch day (m, running total)
        const val DESCENT = 25L
        val SLEEP_STATS = listOf(
            "averagestressduringsleep" to "gsleep_stress", "awakeningscount" to "gsleep_awakenings",
            "sleepdurationscore" to "gsleep_duration", "sleepqualityscore" to "gsleep_quality", "sleeprecoveryscore" to "gsleep_recovery",
            "deepsleepscore" to "gsleep_deep", "lightsleepscore" to "gsleep_light", "remsleepscore" to "gsleep_rem",
            "awaketimescore" to "gsleep_awake_time", "awakeningscountscore" to "gsleep_awakenings_score",
            "combinedawakescore" to "gsleep_awake", "interruptionsscore" to "gsleep_interruptions",
            "sleeprestlessnessscore" to "gsleep_restlessness",
        )
        val DB_NAME = Regex("(^|/)(gadgetbridge(\\.db)?|[^/]+\\.(db|sqlite))$", RegexOption.IGNORE_CASE)
        fun norm(s: String) = s.replace("_", "").lowercase()
        fun isSqlite(b: ByteArray) = b.size >= 15 && String(b, 0, 15, Charsets.ISO_8859_1) == "SQLite format 3"
        fun head(f: File, n: Int = 16): ByteArray = f.inputStream().use { s -> ByteArray(n).let { b -> val r = s.read(b); if (r < n) b.copyOf(maxOf(r, 0)) else b } }
    }

    fun run(export: File, onProgress: (ImportProgress) -> Unit = {}): ImportResult {
        val t0 = System.currentTimeMillis()
        onProgress(ImportProgress("Export lesen", 0.02f))
        tmpDir.mkdirs()
        val h = head(export)
        var zip: ZipFile? = null
        var dbFile: File? = null
        var lookup: (String?) -> ByteArray? = { null }
        var monitor: List<Monitor.File> = emptyList()
        try {
            if (h.size >= 2 && h[0] == 0x50.toByte() && h[1] == 0x4b.toByte()) {
                val z = ZipFile(export)
                zip = z
                val files = z.entries().toList().filter { !it.isDirectory }
                // Data export from Garmin Connect (not a Gadgetbridge backup)
                if (GarminExport.isExport(files.map { it.name })) return GarminExportImport(db).run(z, onProgress, t0)
                // Database: prefer the canonical name, otherwise sniff the SQLite header
                val candidates = files.filter { DB_NAME.containsMatchIn(it.name) }
                    .sortedByDescending { Regex("gadgetbridge$", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
                for (e in candidates) {
                    val out = File(tmpDir, "gb-import.sqlite")
                    z.getInputStream(e).use { inp -> out.outputStream().use { inp.copyTo(it) } }
                    if (isSqlite(head(out))) { dbFile = out; break }
                }
                val byRel = HashMap<String, java.util.zip.ZipEntry>()
                val byBase = HashMap<String, java.util.zip.ZipEntry>()
                for (e in files) {
                    byRel[e.name.replace(Regex("^.*?files/"), "")] = e
                    byBase[e.name.substringAfterLast('/')] = e
                }
                // the watch's own monitoring files (all-day distance per activity type, see Monitor)
                monitor = files.mapNotNull { e ->
                    val m = MONITOR_FILE.find(e.name) ?: return@mapNotNull null
                    Monitor.File(e.name.substringAfterLast('/'), m.groupValues[1], e.time) { z.getInputStream(e).use { it.readBytes() } }
                }
                lookup = { phonePath ->
                    if (phonePath.isNullOrEmpty()) null
                    else {
                        val rel = phonePath.replace(Regex("^.*?/files/"), "")
                        val e = byRel[rel] ?: byBase[phonePath.substringAfterLast('/')]
                        e?.let { z.getInputStream(it).use { s -> s.readBytes() } }
                    }
                }
            } else if (isSqlite(h)) {
                dbFile = export
            }
            val f = dbFile ?: throw IllegalArgumentException("Keine Gadgetbridge-Datenbank im Export gefunden")
            val gb = openSqlite(f)
            try {
                return importFrom(gb, lookup, monitor, onProgress, t0)
            } finally {
                gb.close()
            }
        } finally {
            zip?.close()
            if (dbFile != null && dbFile != export) dbFile.delete()
        }
    }

    private fun importFrom(gb: Sql, lookup: (String?) -> ByteArray?, monitor: List<Monitor.File>, onProgress: (ImportProgress) -> Unit, t0: Long): ImportResult {
        val tables = gb.query("SELECT name FROM sqlite_master WHERE type='table'").map { it[0].str()!! }.toSet()
        fun columns(table: String): Map<String, String> =
            gb.query("PRAGMA table_info($table)").associate { norm(it[1].str()!!) to it[1].str()!! }
        fun metaGet(k: String) = db.one("SELECT value FROM meta WHERE key = ?", listOf(k)).str()
        fun metaSet(k: String, v: Any) = db.exec("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)", listOf(k, v.toString()))

        // ---- devices -------------------------------------------------------
        val devices = HashMap<Long, String>()
        if ("DEVICE" in tables) {
            val c = columns("DEVICE")
            gb.forEach("SELECT ${c["id"] ?: "_id"}, ${c["identifier"]}, ${c["name"] ?: "NULL"}, ${c["manufacturer"] ?: "NULL"}, ${c["model"] ?: "NULL"} FROM DEVICE") { r ->
                val ident = r[1].str() ?: return@forEach
                devices[r[0].lng() ?: return@forEach] = ident
                db.exec("INSERT OR REPLACE INTO devices (id, name, manufacturer, model) VALUES (?,?,?,?)", listOf(ident, r[2].str(), r[3].str(), r[4].str()))
            }
        }
        fun dev(id: Any?) = id.lng()?.let { devices[it] } ?: "device-${id.lng() ?: id}"

        // ---- activities ----------------------------------------------------
        onProgress(ImportProgress("Aktivitäten", 0.08f))
        var activities = 0
        var tracks = 0
        if ("BASE_ACTIVITY_SUMMARY" in tables) {
            val c = columns("BASE_ACTIVITY_SUMMARY")
            fun col(k: String) = c[k] ?: "NULL"
            val res = gb.query(
                "SELECT ${col("name")}, ${col("starttime")}, ${col("endtime")}, ${col("activitykind")}, ${col("gpxtrack")}, " +
                    "${col("rawdetailspath")}, ${col("deviceid")}, ${col("summarydata")} FROM BASE_ACTIVITY_SUMMARY ORDER BY 2",
            )
            val known = db.query("SELECT id, has_track FROM activities").associate { it[0].str()!! to (it[1].lng() ?: 0L) }
            val upsert = db.prepare(
                """INSERT INTO activities (id, device_id, kind, sport, name, start_ts, end_ts, duration_s, distance_m, avg_hr, max_hr, min_hr,
                   avg_pace_s_km, ascent_m, descent_m, calories, avg_cadence, te_aerobic, te_anaerobic, recovery_h, summary_json, updated_at)
                 VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                 ON CONFLICT(id) DO UPDATE SET kind=excluded.kind, sport=excluded.sport, name=COALESCE(excluded.name, activities.name),
                   end_ts=excluded.end_ts, duration_s=excluded.duration_s, distance_m=excluded.distance_m, avg_hr=excluded.avg_hr,
                   max_hr=excluded.max_hr, min_hr=excluded.min_hr, avg_pace_s_km=excluded.avg_pace_s_km,
                   ascent_m=COALESCE(excluded.ascent_m, activities.ascent_m), descent_m=excluded.descent_m, calories=excluded.calories,
                   avg_cadence=excluded.avg_cadence, te_aerobic=excluded.te_aerobic, te_anaerobic=excluded.te_anaerobic,
                   recovery_h=excluded.recovery_h, summary_json=excluded.summary_json, updated_at=excluded.updated_at""",
            )
            val point = db.prepare("INSERT OR REPLACE INTO track_points VALUES (?,?,?,?,?,?,?,?,?)")
            try {
                for ((i, r) in res.withIndex()) {
                    val startS = toSeconds(r[1].lng() ?: continue)
                    val endS = toSeconds(r[2].lng() ?: startS)
                    val id = "${dev(r[6])}:$startS"
                    val sum = summary(r[7].str())
                    val sport = Runs.sportOf(r[3].lng())

                    var pts: List<TrackPoint> = emptyList()
                    if (known[id] != 1L) {
                        for (path in listOf(r[4].str(), r[5].str())) {
                            val bytes = lookup(path) ?: continue
                            pts = if (path!!.endsWith(".fit", true) || Tracks.isFit(bytes)) Tracks.parseFit(bytes) else Tracks.parseGpx(String(bytes))
                            if (pts.isNotEmpty()) break
                        }
                    }
                    val hrs = pts.mapNotNull { it.hr?.takeIf { h -> h > 0 } }
                    val distance = sum("distanceMeters") ?: pts.lastOrNull()?.dist
                    val duration = sum("activeSeconds") ?: (endS - startS).toDouble()
                    val avgHr = sum("averageHR") ?: hrs.takeIf { it.isNotEmpty() }?.average()
                    val pace = sum("averageKMPaceSeconds") ?: if (distance != null && distance > 0 && duration > 0) duration / (distance / 1000) else null
                    db.transaction {
                        upsert.run(
                            listOf(
                                id, dev(r[6]), r[3].lng(), sport, r[0].str()?.takeIf { it.isNotEmpty() },
                                startS, endS, duration, distance,
                                avgHr, sum("maxHR") ?: hrs.maxOrNull(), sum("minHR"),
                                pace, sum("ascentMeters") ?: sum("elevationGain") ?: Tracks.ascent(pts),
                                sum("descentMeters") ?: sum("elevationLoss"),
                                sum("caloriesBurnt"), sum("averageCadence"),
                                sum("aerobicTrainingEffect"), sum("anaerobicTrainingEffect"), sum("recoveryTime"),
                                r[7].str(), System.currentTimeMillis() / 1000,
                            ),
                        )
                        if (pts.isNotEmpty()) {
                            db.exec("DELETE FROM track_points WHERE activity_id = ?", listOf(id))
                            for (p in pts) point.run(listOf(id, p.ts, p.lat, p.lon, p.ele, p.hr?.toLong(), p.cadence?.toLong(), p.speed, p.dist))
                            val preview = Tracks.routePreview(pts)
                            db.exec(
                                "UPDATE activities SET has_track = 1, route_preview = ?, pace_cv = ? WHERE id = ?",
                                listOf(if (preview.isEmpty()) null else Json.write(preview.map { listOf(it.lat, it.lon) }), Tracks.paceVariation(pts), id),
                            )
                        }
                    }
                    activities++
                    if (pts.isNotEmpty()) tracks++
                    if (i % 10 == 0) onProgress(ImportProgress("Aktivitäten", 0.08f + 0.32f * i / res.size))
                }
            } finally {
                upsert.close()
                point.close()
            }
            dedupeActivities(db)
            classifyAllRuns(db)
        }

        // ---- time series ---------------------------------------------------
        var samples = 0
        var activityFromS: Long? = null
        var earliestSleepTs = Long.MAX_VALUE
        val stmts = ArrayList<Stmt>()
        val metricStmt = db.prepare("INSERT OR REPLACE INTO metric_samples (metric, device_id, ts, value) VALUES (?,?,?,?)").also { stmts.add(it) }
        fun metric(name: String, valid: (Double) -> Boolean = { true }): (String, Long, List<Any?>) -> Unit = { d, ts, v ->
            val x = v[0].num()
            if (x != null && valid(x)) metricStmt.run(listOf(name, d, ts, x))
        }

        /** `prime` sees the rows read only for context (warm-up before the re-read window), `write` the rows to store. */
        class Series(
            val table: String,
            val cols: List<String>,
            val warmupS: Long = 0,
            val prime: ((String, Long, List<Any?>) -> Unit)? = null,
            val write: (String, Long, List<Any?>) -> Unit,
        )
        val series = ArrayList<Series>()
        val minute = db.prepare("INSERT OR REPLACE INTO minute_samples VALUES (?,?,?,?,?,?,?,?)").also { stmts.add(it) }
        // steps, distance and active calories are running totals of the day in Gadgetbridge (see Cumulative)
        val counters = HashMap<String, Array<Cumulative>>()
        fun counters(d: String) = counters.getOrPut(d) { arrayOf(Cumulative.steps(), Cumulative.distanceCm(), Cumulative.kcal()) }
        series.add(
            Series(
                "GARMIN_ACTIVITY_SAMPLE", listOf("heartrate", "steps", "rawintensity", "rawkind", "distancecm", "activecalories"),
                warmupS = Cumulative.WARMUP_S,
                prime = { d, ts, v -> val c = counters(d); c[0].delta(ts, v[1].lng()); c[1].delta(ts, v[4].lng()); c[2].delta(ts, v[5].lng()) },
            ) { d, ts, v ->
                val h = v[0].lng() ?: 0
                val c = counters(d)
                minute.run(
                    listOf(
                        d, ts, if (h in 1..254) h else null, c[0].delta(ts, v[1].lng()), v[2].lng()?.takeIf { it >= 0 }, v[3].lng(),
                        c[1].delta(ts, v[4].lng()), c[2].delta(ts, v[5].lng()),
                    ),
                )
            },
        )
        series.add(Series("GARMIN_STRESS_SAMPLE", listOf("stress"), write = metric("stress") { it in 0.0..100.0 }))
        series.add(Series("GARMIN_BODY_ENERGY_SAMPLE", listOf("energy"), write = metric("body_battery") { it in 0.0..100.0 }))
        series.add(Series("GARMIN_SPO2_SAMPLE", listOf("spo2"), write = metric("spo2") { it > 50 && it <= 100 }))
        series.add(Series("GARMIN_RESPIRATORY_RATE_SAMPLE", listOf("respiratoryrate"), write = metric("respiration") { it > 0 && it < 80 }))
        series.add(Series("GARMIN_HRV_VALUE_SAMPLE", listOf("value"), write = metric("hrv") { it > 0 && it < 400 }))
        series.add(Series("GARMIN_HEART_RATE_RESTING_SAMPLE", listOf("heartrate"), write = metric("resting_hr") { it > 20 && it < 150 }))
        val stage = metric("sleep_stage")
        series.add(
            Series("GARMIN_SLEEP_STAGE_SAMPLE", listOf("stage")) { d, ts, v ->
                stage(d, ts, v)
                if (ts < earliestSleepTs) earliestSleepTs = ts
            },
        )
        val moderate = metric("intensity_moderate")
        val vigorous = metric("intensity_vigorous")
        // sleep start (type 0) / stop (type 1) events: the stage samples only mark where a stage ends
        val sleepEvent = metric("sleep_event")
        series.add(
            Series("GARMIN_EVENT_SAMPLE", listOf("event", "eventtype")) { d, ts, v ->
                if (v[0].lng() == SLEEP_EVENT && v[1].lng() in 0L..1L) {
                    sleepEvent(d, ts, listOf(v[1]))
                    if (ts < earliestSleepTs) earliestSleepTs = ts
                }
            },
        )
        // naps detected by the watch: start and end only, no stages
        val nap = metric("nap") { it > 0 && it <= 24 * 60 }
        series.add(
            Series("GARMIN_NAP_SAMPLE", listOf("endtimestamp")) { d, ts, v ->
                val end = v[0].lng()?.let { if (it > 100_000_000_000L) it / 1000 else it } ?: return@Series
                nap(d, ts, listOf((end - ts) / 60.0))
                if (ts < earliestSleepTs) earliestSleepTs = ts
            },
        )
        series.add(Series("GARMIN_INTENSITY_MINUTES_SAMPLE", listOf("moderate", "vigorous")) { d, ts, v -> moderate(d, ts, listOf(v[0])); vigorous(d, ts, listOf(v[1])) })
        series.add(Series("GARMIN_RESTING_METABOLIC_RATE_SAMPLE", listOf("restingmetabolicrate"), write = metric("rmr") { it > 500 && it < 5000 }))
        // watch battery (index 0 = the watch itself)
        val battery = metric("battery") { it in 0.0..100.0 }
        series.add(Series("BATTERY_LEVEL", listOf("level", "batteryindex")) { d, ts, v -> if ((v[1].lng() ?: 0L) == 0L) battery(d, ts, v) })
        // Garmin's own sleep assessment: sub-scores, awakenings, average stress, restless moments
        series.add(
            Series("GARMIN_SLEEP_STATS_SAMPLE", listOf("sleepscore") + SLEEP_STATS.map { it.first }) { d, ts, v ->
                v[0].num()?.takeIf { it > 0 && it <= 100 }?.let { metricStmt.run(listOf("garmin_sleep_score", d, ts, it)) }
                for ((i, k) in SLEEP_STATS.withIndex()) {
                    val x = v[i + 1].num() ?: continue
                    if (x >= 0) metricStmt.run(listOf(k.second, d, ts, x))
                }
            },
        )
        series.add(Series("GARMIN_SLEEP_RESTLESS_MOMENTS_SAMPLE", listOf("count"), write = metric("gsleep_restless") { it >= 0 }))
        // ascent/descent: running totals of the watch day (m); stored as increments in mm precision
        val climb = HashMap<String, Array<Climb>>()
        fun climb(d: String, type: Long?) = when (type) { ASCENT -> 0; DESCENT -> 1; else -> null }?.let { climb.getOrPut(d) { arrayOf(Climb(), Climb()) }[it] }
        series.add(
            Series(
                "GENERIC_METRIC_SAMPLE", listOf("metrictype", "metricscore"),
                warmupS = Cumulative.WARMUP_S,
                prime = { d, _, v -> climb(d, v[0].lng())?.delta(v[1].num()) },
            ) { d, ts, v ->
                val c = climb(d, v[0].lng()) ?: return@Series
                val inc = c.delta(v[1].num()) ?: return@Series
                metricStmt.run(listOf(if (v[0].lng() == ASCENT) "ascent" else "descent", d, ts, inc))
            },
        )
        val hrvSum = db.prepare("INSERT OR REPLACE INTO hrv_summary VALUES (?,?,?,?,?,?,?,?,?)").also { stmts.add(it) }
        series.add(
            Series(
                "GARMIN_HRV_SUMMARY_SAMPLE",
                listOf("weeklyaverage", "lastnightaverage", "lastnight5minhigh", "baselinelowupper", "baselinebalancedlower", "baselinebalancedupper", "statusnum"),
            ) { d, ts, v -> hrvSum.run(listOf(d, ts) + v.map { it.num() }) },
        )

        try {
            for ((si, s) in series.withIndex()) {
                onProgress(ImportProgress("Gesundheitsdaten", 0.4f + 0.45f * si / series.size))
                if (s.table !in tables) continue
                val c = columns(s.table)
                val cols = s.cols.map { c[it] ?: "NULL" }
                val tsCol = c["timestamp"] ?: "TIMESTAMP"
                val wmKey = "wm:${s.table}"
                val wm = metaGet(wmKey)?.toLongOrNull() ?: 0L
                // the watermark is stored in seconds; source units may be seconds or milliseconds
                val unitMs = (gb.one("SELECT MAX($tsCol) FROM ${s.table}").lng() ?: 0L) > 100_000_000_000L
                val fromS = maxOf(0L, wm - MARGIN_S)
                val readS = if (fromS > 0) maxOf(0L, fromS - s.warmupS) else 0L
                if (s.table == "GARMIN_ACTIVITY_SAMPLE") activityFromS = fromS
                val from = readS * (if (unitMs) 1000 else 1)
                var maxTs = wm
                db.transaction {
                    gb.forEach("SELECT $tsCol, ${c["deviceid"] ?: "DEVICE_ID"}, ${cols.joinToString(", ")} FROM ${s.table} WHERE $tsCol >= ? ORDER BY $tsCol", listOf(from)) { r ->
                        val raw = r[0].lng() ?: return@forEach
                        val ts = if (unitMs) raw / 1000 else raw
                        if (ts < fromS) {
                            s.prime?.invoke(dev(r[1]), ts, r.drop(2))
                            return@forEach
                        }
                        s.write(dev(r[1]), ts, r.drop(2))
                        if (ts > maxTs) maxTs = ts
                        samples++
                    }
                }
                metaSet(wmKey, maxTs)
            }
        } finally {
            stmts.forEach { it.close() }
        }

        // ---- distance from the watch's monitoring files (exact per activity type, see Monitor) ----
        activityFromS?.let { from ->
            onProgress(ImportProgress("Distanz", 0.85f))
            applyMonitorDistance(monitor, from)
        }

        // ---- profile from Gadgetbridge (height, weight, sleep goal) ----
        if ("USER_ATTRIBUTES" in tables) {
            val c = columns("USER_ATTRIBUTES")
            val order = c["validfromutc"] ?: c["id"] ?: "_id"
            val r = gb.query("SELECT ${c["heightcm"] ?: "NULL"}, ${c["weightkg"] ?: "NULL"}, ${c["sleepgoalmpd"] ?: "NULL"} FROM USER_ATTRIBUTES ORDER BY $order DESC LIMIT 1").firstOrNull()
            if (r != null) {
                r[0].num()?.takeIf { it in 100.0..250.0 }?.let { metaSet("profile:height_cm", it) }
                r[1].num()?.takeIf { it in 30.0..300.0 }?.let { metaSet("profile:weight_kg", it) }
                r[2].num()?.takeIf { it in 180.0..720.0 }?.let { metaSet("profile:sleep_goal_min", it) }
            }
        }
        // year of birth and sex of Gadgetbridge's user (BIRTHDAY as date in ms, GENDER 0 female, 1 male, 2 other), unless set in the app
        if ("USER" in tables && metaGet("profile:manual") != "1") {
            val c = columns("USER")
            val r = if (c["birthday"] != null) gb.query("SELECT ${c["birthday"]}, ${c["gender"] ?: "NULL"} FROM \"USER\" ORDER BY ${c["id"] ?: "_id"} DESC LIMIT 1").firstOrNull() else null
            if (r != null) {
                // 0 (1 Jan 1970) is what an unset profile looks like, not a birthday
                r[0].lng()?.takeIf { it != 0L }?.let { b -> if (kotlin.math.abs(b) > 100_000_000_000L) b / 1000 else b }?.let { s ->
                    java.time.Instant.ofEpochSecond(s).atZone(java.time.ZoneOffset.UTC).year
                }?.takeIf { it in 1900..java.time.LocalDate.now().year - 10 }?.let { metaSet("profile:birth_year", it) }
                when (r[1].lng()) { 0L -> metaSet("profile:sex", 0); 1L -> metaSet("profile:sex", 1) }
            }
        }

        // ---- daily records (Garmin Connect data export, see scripts/garmin_export_to_gb.py) ----
        if ("GAPMIN_DAILY" in tables) {
            onProgress(ImportProgress("Tageswerte", 0.86f))
            val daily = db.prepare("INSERT OR REPLACE INTO daily_summary (date, kind, data) VALUES (?,?,?)")
            try {
                db.transaction {
                    gb.forEach("SELECT DATE, KIND, DATA FROM GAPMIN_DAILY") { r ->
                        val date = r[0].str() ?: return@forEach
                        val kind = r[1].str() ?: return@forEach
                        daily.run(listOf(date, kind, r[2].str()))
                        samples++
                    }
                }
            } finally {
                daily.close()
            }
        }

        // ---- derived data --------------------------------------------------
        onProgress(ImportProgress("Schlaf auswerten", 0.88f))
        val nights = if (earliestSleepTs < Long.MAX_VALUE) SleepJob.recompute(db, earliestSleepTs, zone) else 0
        SleepEstimate.update(db)
        metaSet("last_import", System.currentTimeMillis() / 1000)
        onProgress(ImportProgress("Fertig", 1f))
        return ImportResult(activities, tracks, samples, nights, System.currentTimeMillis() - t0)
    }

    /**
     * Replaces the distance of the minute samples from `fromS` on with the increments from the monitoring files, where these
     * cover the time. Files from a day before the window are read too, so the running totals are known.
     */
    private fun applyMonitorDistance(files: List<Monitor.File>, fromS: Long) {
        for ((device, fs) in files.groupBy { it.device }) {
            val use = fs.filter { fromS == 0L || it.time / 1000 >= fromS - Cumulative.WARMUP_S }.sortedWith(compareBy({ it.time / 60_000 }, { it.name }))
            if (use.isEmpty()) continue
            val inc = Monitor.distanceIncrements(use.map { it.bytes() }, fromS)
            if (inc.isEmpty()) continue
            val a = maxOf(fromS, inc.keys.first())
            val b = inc.keys.last()
            db.transaction {
                db.exec("UPDATE minute_samples SET distance_cm = NULL WHERE device_id = ? AND ts >= ? AND ts <= ?", listOf(device, a, b))
                val st = db.prepare(
                    "INSERT INTO minute_samples (device_id, ts, distance_cm) VALUES (?,?,?) ON CONFLICT(device_id, ts) DO UPDATE SET distance_cm = excluded.distance_cm",
                )
                try {
                    for ((ts, cm) in inc) st.run(listOf(device, ts, cm))
                } finally {
                    st.close()
                }
            }
        }
    }

    /** Running total of the watch day (ascent/descent in m) to increments; a lower value is the restart at the watch's midnight. */
    private class Climb {
        private var prev = -1L
        fun delta(v: Double?): Double? {
            if (v == null || v < 0) return null
            val mm = Math.round(v * 1000)
            val d = if (prev < 0 || mm < prev) mm else mm - prev
            prev = mm
            return d / 1000.0
        }
    }

    private fun toSeconds(t: Long) = if (t > 100_000_000_000L) t / 1000 else t

    /** Gadgetbridge summary JSON: { key: { value, unit, group? } } */
    private fun summary(json: String?): (String) -> Double? {
        val obj = Json.parse(json).asMap() ?: emptyMap()
        return { key ->
            val e = obj[key]
            (if (e is Map<*, *>) e["value"] else e).asDouble()
        }
    }
}

/**
 * The same session can come from the Garmin Connect export and from Gadgetbridge (different ids). The export copy is removed
 * when Gadgetbridge has an activity of the same kind starting within [DUPLICATE_S]. Returns the number removed.
 */
const val DUPLICATE_S = 120L

fun dedupeActivities(db: Sql): Int {
    val runs = Runs.RUN_SPORTS.joinToString(",") { "'$it'" }
    val dup = """SELECT e.id FROM activities e WHERE e.device_id = ? AND EXISTS (
        SELECT 1 FROM activities g WHERE g.device_id != ? AND ABS(g.start_ts - e.start_ts) <= $DUPLICATE_S
          AND (g.sport = e.sport OR (g.sport IN ($runs) AND e.sport IN ($runs))))"""
    val ids = db.query(dup, listOf(GarminExport.DEVICE, GarminExport.DEVICE)).mapNotNull { it[0].str() }
    if (ids.isEmpty()) return 0
    db.transaction {
        for (id in ids) {
            db.exec("DELETE FROM track_points WHERE activity_id = ?", listOf(id))
            db.exec("DELETE FROM run_metrics WHERE activity_id = ?", listOf(id))
            db.exec("DELETE FROM activities WHERE id = ?", listOf(id))
        }
    }
    return ids.size
}

fun classifyAllRuns(db: Sql) {
    val hrMax = Runs.robustMaxHr(db.query("SELECT max_hr FROM activities WHERE max_hr IS NOT NULL").mapNotNull { it[0].num() })
    val rows = db.query("SELECT id, sport, distance_m, duration_s, avg_hr, pace_cv, start_ts, name FROM activities")
    val st = db.prepare("UPDATE activities SET category = ?, name = ? WHERE id = ?")
    try {
        db.transaction {
            for (r in rows) {
                val sport = r[1].str()
                val type = Runs.typeOf(sport) ?: continue
                // the internal run category only exists for runs; walking and cycling keep a null category
                val cat = if (type == ActivityType.RUN) Runs.classify(sport!!, r[2].num(), r[3].num(), r[4].num(), r[5].num(), hrMax) else null
                // keep user-given names; otherwise (re)generate from category
                val name = r[7].str()
                val keep = if (!name.isNullOrEmpty() && !name.startsWith("~")) name else null
                st.run(listOf(cat?.key, keep ?: "~${Runs.defaultName(type, r[6].lng() ?: 0)}", r[0]))
            }
        }
    } finally {
        st.close()
    }
}
