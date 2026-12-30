package de.moritzbelli.gapmin.core

/** Read models for the UI. */
data class RunSummary(
    val id: String,
    val name: String,
    val category: RunCategory,
    val type: ActivityType = ActivityType.RUN,
    val sport: String = "running",
    val startTs: Long,
    val distanceM: Double,
    val durationS: Double,
    val paceSPerKm: Double,
    val avgHr: Int?,
    val maxHr: Int?,
    val ascentM: Int?,
    val teAerobic: Double?,
    val calories: Int?,
    val cadence: Int?,
    val preview: List<LatLon>,
    /** Track analysis (RunAnalysis), null without a usable track. */
    val metrics: RunMetrics? = null,
    /** Garmin values from the activity summary. */
    val teAnaerobic: Double? = null,
    val recoveryH: Double? = null,
) {
    /** Average speed in km/h (cycling shows speed instead of pace). */
    val speedKmh: Double get() = if (durationS > 0) distanceM / durationS * 3.6 else 0.0
}

data class TrackSample(
    val t: Long, val dist: Double?, val speed: Double?, val hr: Double?, val ele: Double?,
    val lat: Double? = null, val lon: Double? = null,
)

data class HypnoSeg(val offsetMin: Int, val durMin: Int, val stage: Int)

data class SleepNight(
    val night: String,
    val bedTs: Long, val onsetTs: Long, val wakeTs: Long, val outTs: Long,
    val tibMin: Double, val tstMin: Double, val solMin: Double, val wasoMin: Double,
    val awakenings: Int, val awakeningsLong: Int, val efficiency: Double,
    val deepMin: Double, val lightMin: Double, val remMin: Double, val awakeMin: Double,
    val midpointMin: Double, val regularitySd: Double?,
    val score: Int,
    val components: Map<Component, Double?>,
    val coverage: Double,
    val garminScore: Int?,
    // details
    val hypnogram: List<HypnoSeg>,
    val remLatencyMin: Double?,
    val deepFirstHalfShare: Double?,
    val remSecondHalfShare: Double?,
    val physiology: NightPhysiology,
    val baselineNights: Int,
    val lnHrvMean: Double?,
    val lnHrvSd: Double?,
    val hrMean: Double?,
    val respMean: Double?,
    val factors: List<String>,
    val label: String,
    val provisional: Boolean,
    /** Garmin's assessment of the night: sub-scores (0–100) and stress, awakenings, restless (see GadgetbridgeImport.SLEEP_STATS). */
    val garmin: Map<String, Double> = emptyMap(),
    /** Sleep of naps on the same day (min) that counted towards the duration score, see Sleep.napCreditMin. */
    val napMin: Double = 0.0,
    /** Weighted stage minutes of the naps of the day, see Sleep.stageMinutes. */
    val napStages: Sleep.NapStages? = null,
    /** Pauses between the recordings of the night (offset, duration in min from bed time); they show as awake in the hypnogram. */
    val breaks: List<HypnoBreak> = emptyList(),
) {
    /** Sleep of the night without known stages (a nap of the watch or a confirmed estimate that belongs to the night). */
    val unstagedMin: Double get() = hypnogram.filter { it.stage == Stage.ASLEEP }.sumOf { it.durMin }.toDouble()
}

data class HypnoBreak(val offsetMin: Int, val durMin: Int)

/** Sleep outside the night of its day: a second recording more than 2 h after the night, or one too short for a night. */
data class SleepNap(
    val id: String,
    /** Local day it ends; belongs to the night with the same date. */
    val date: String,
    val bedTs: Long, val onsetTs: Long, val wakeTs: Long, val outTs: Long,
    val tibMin: Double, val tstMin: Double, val wasoMin: Double, val efficiency: Double,
    val deepMin: Double, val lightMin: Double, val remMin: Double, val awakeMin: Double,
    val hrAvg: Double?, val hrvAvg: Double?, val stressAvg: Double?,
    val hypnogram: List<HypnoSeg>,
    /** SleepJob.SOURCE_WATCH or SOURCE_CONFIRMED if the nap has no stages of its own, else null. */
    val source: String? = null,
    /** Stages estimated by Gapmin (StageEstimate), only for naps without stages of the watch; empty if not possible. */
    val estimate: List<HypnoSeg> = emptyList(),
    val fit: StageEstimate.Fit? = null,
)

/** The watch: battery level with its course and the drain since the last charge. */
data class WatchInfo(
    val name: String?, val level: Double?, val levelTs: Long?,
    /** % per day since the last charge (needs at least 12 h) and the days that would last at that rate. */
    val drainPerDay: Double?, val daysLeft: Double?,
    val history: List<Sample>,
) {
    companion object {
        fun of(name: String?, history: List<Sample>): WatchInfo {
            val last = history.lastOrNull()
            // the last charge: the last rise of at least 2 %
            var start = 0
            for (i in 1 until history.size) if (history[i].value >= history[i - 1].value + 2) start = i
            val seg = history.subList(start, history.size)
            var rate: Double? = null
            if (seg.size >= 2) {
                val span = (seg.last().ts - seg.first().ts) / 86400.0
                val drop = seg.first().value - seg.last().value
                if (span >= 0.5 && drop > 0) rate = drop / span
            }
            return WatchInfo(name, last?.value, last?.ts, rate, rate?.let { r -> last?.value?.let { it / r } }, history)
        }
    }
}

/** Body data from Gadgetbridge's user settings. */
/**
 * Body data from Gadgetbridge. Year of birth and sex come from Gadgetbridge's user too and can be set in the app (`manual`);
 * the longevity index needs them for the fitness percentile.
 */
data class Profile(
    val heightCm: Double?, val weightKg: Double?, val sleepGoalMin: Double?,
    val birthYear: Int? = null, val male: Boolean? = null, val manual: Boolean = false,
) {
    val bmi: Double? get() = if (heightCm != null && weightKg != null && heightCm > 0) weightKg / (heightCm / 100 * heightCm / 100) else null
    val li: LiProfile get() = LiProfile(birthYear, male)
}

data class Stats(val activities: Int, val nights: Int, val samples: Long, val lastImport: Long?, val lastSync: Long?)

object Repo {
    fun listRuns(db: Sql): List<RunSummary> =
        db.query(
            """SELECT a.id, a.name, a.category, a.sport, a.start_ts, a.distance_m, a.duration_s, a.avg_pace_s_km, a.avg_hr, a.max_hr,
                      a.ascent_m, a.te_aerobic, a.route_preview, a.calories, a.avg_cadence, r.data, a.te_anaerobic, a.recovery_h
               FROM activities a LEFT JOIN run_metrics r ON r.activity_id = a.id ORDER BY a.start_ts DESC""",
        ).filter { Runs.typeOf(it[3].str()) != null }.map { r ->
            RunSummary(
                id = r[0].str()!!,
                name = (r[1].str() ?: Runs.typeOf(r[3].str())!!.label).removePrefix("~"),
                category = RunCategory.of(r[2].str()),
                type = Runs.typeOf(r[3].str())!!,
                sport = r[3].str()!!,
                startTs = r[4].lng() ?: 0,
                distanceM = r[5].num() ?: 0.0,
                durationS = r[6].num() ?: 0.0,
                paceSPerKm = r[7].num() ?: 0.0,
                avgHr = r[8].num()?.let { Math.round(it).toInt() },
                maxHr = r[9].num()?.let { Math.round(it).toInt() },
                ascentM = r[10].num()?.let { Math.round(it).toInt() },
                teAerobic = r[11].num(),
                calories = r[13].num()?.let { Math.round(it).toInt() },
                cadence = r[14].num()?.let { Math.round(it).toInt() },
                preview = Json.parse(r[12].str()).asList()?.mapNotNull { p ->
                    val l = p.asList() ?: return@mapNotNull null
                    val lat = l.getOrNull(0).asDouble() ?: return@mapNotNull null
                    val lon = l.getOrNull(1).asDouble() ?: return@mapNotNull null
                    LatLon(lat, lon)
                } ?: emptyList(),
                metrics = RunMetrics.parse(r[15].str()),
                teAnaerobic = r[16].num(),
                recoveryH = r[17].num()?.let { if (it > 96) it / 60 else it }, // Garmin caps at 96 h; larger values are minutes
            )
        }

    fun track(db: Sql, activityId: String): List<TrackSample> =
        db.query("SELECT ts, dist_m, speed, hr, ele, lat, lon FROM track_points WHERE activity_id = ? ORDER BY ts", listOf(activityId))
            .map { TrackSample(it[0].lng()!!, it[1].num(), it[2].num(), it[3].num(), it[4].num(), it[5].num(), it[6].num()) }

    fun listNights(db: Sql, limit: Int = 3650): List<SleepNight> {
        val cols = listOf(
            "night", "bed_ts", "onset_ts", "wake_ts", "out_ts", "tib_min", "tst_min", "sol_min", "waso_min", "awakenings",
            "awakenings_long", "efficiency", "deep_min", "light_min", "rem_min", "awake_min", "midpoint_min", "regularity_sd",
            "score", "score_duration", "score_continuity", "score_recovery", "score_stages", "score_regularity", "score_breathing",
            "coverage", "garmin_score", "details",
        )
        return db.query("SELECT ${cols.joinToString()} FROM sleep_nights ORDER BY night DESC LIMIT ?", listOf(limit)).map { r ->
            val d = Json.parse(r[27].str()).asMap() ?: emptyMap()
            val p = d["physiology"].asMap() ?: emptyMap()
            val b = d["baselines"].asMap() ?: emptyMap()
            fun pd(k: String) = p[k].asDouble()
            SleepNight(
                night = r[0].str()!!,
                bedTs = r[1].lng() ?: 0, onsetTs = r[2].lng() ?: 0, wakeTs = r[3].lng() ?: 0, outTs = r[4].lng() ?: 0,
                tibMin = r[5].num() ?: 0.0, tstMin = r[6].num() ?: 0.0, solMin = r[7].num() ?: 0.0, wasoMin = r[8].num() ?: 0.0,
                awakenings = r[9].lng()?.toInt() ?: 0, awakeningsLong = r[10].lng()?.toInt() ?: 0, efficiency = r[11].num() ?: 0.0,
                deepMin = r[12].num() ?: 0.0, lightMin = r[13].num() ?: 0.0, remMin = r[14].num() ?: 0.0, awakeMin = r[15].num() ?: 0.0,
                midpointMin = r[16].num() ?: 0.0, regularitySd = r[17].num(),
                score = r[18].lng()?.toInt() ?: 0,
                components = Component.entries.withIndex().associate { (i, c) -> c to r[19 + i].num() },
                coverage = r[25].num() ?: 0.0,
                garminScore = r[26].lng()?.toInt(),
                hypnogram = d["hypnogram"].asList()?.mapNotNull { s ->
                    val l = s.asList() ?: return@mapNotNull null
                    HypnoSeg(l[0].asDouble()?.toInt() ?: 0, l[1].asDouble()?.toInt() ?: 0, l[2].asDouble()?.toInt() ?: 0)
                } ?: emptyList(),
                remLatencyMin = d["remLatencyMin"].asDouble(),
                deepFirstHalfShare = d["deepFirstHalfShare"].asDouble(),
                remSecondHalfShare = d["remSecondHalfShare"].asDouble(),
                physiology = NightPhysiology(
                    hrAvg = pd("hrAvg"), hrMin = pd("hrMin"), hrMinTs = pd("hrMinTs")?.toLong(), hrDayAvg = pd("hrDayAvg"), hrDip = pd("hrDip"),
                    hrvAvg = pd("hrvAvg"), hrvMax = pd("hrvMax"), stressAvg = pd("stressAvg"),
                    respAvg = pd("respAvg"), respMin = pd("respMin"), respMax = pd("respMax"),
                    spo2Avg = pd("spo2Avg"), spo2Min = pd("spo2Min"), spo2Below90 = pd("spo2Below90"), bbGain = pd("bbGain"),
                ),
                baselineNights = b["nights"].asDouble()?.toInt() ?: 0,
                lnHrvMean = b["lnHrvMean"].asDouble(),
                lnHrvSd = b["lnHrvSd"].asDouble(),
                hrMean = b["hrMean"].asDouble(),
                respMean = b["respMean"].asDouble(),
                factors = d["factors"].asList()?.mapNotNull { it as? String } ?: emptyList(),
                label = d["label"] as? String ?: "",
                provisional = d["provisional"] as? Boolean ?: false,
                garmin = d["garmin"].asMap()?.mapNotNull { (k, v) -> v.asDouble()?.let { k to it } }?.toMap() ?: emptyMap(),
                napMin = d["napMin"].asDouble() ?: 0.0,
                napStages = d["napStages"].asList()?.mapNotNull { it.asDouble() }?.takeIf { it.size == 3 }
                    ?.let { Sleep.NapStages(it[0], it[1], it[2]) },
                breaks = d["breaks"].asList()?.mapNotNull { s ->
                    val l = s.asList() ?: return@mapNotNull null
                    HypnoBreak(l[0].asDouble()?.toInt() ?: 0, l[1].asDouble()?.toInt() ?: 0)
                } ?: emptyList(),
            )
        }
    }

    fun listNaps(db: Sql, limit: Int = 3650): List<SleepNap> =
        db.query(
            """SELECT id, date, bed_ts, onset_ts, wake_ts, out_ts, tib_min, tst_min, waso_min, efficiency, deep_min, light_min, rem_min,
              awake_min, hr_avg, hrv_avg, stress_avg, details FROM sleep_naps ORDER BY onset_ts DESC LIMIT ?""",
            listOf(limit),
        ).map { r ->
            val d = Json.parse(r[17].str()).asMap() ?: emptyMap()
            SleepNap(
                id = r[0].str()!!, date = r[1].str()!!,
                bedTs = r[2].lng() ?: 0, onsetTs = r[3].lng() ?: 0, wakeTs = r[4].lng() ?: 0, outTs = r[5].lng() ?: 0,
                tibMin = r[6].num() ?: 0.0, tstMin = r[7].num() ?: 0.0, wasoMin = r[8].num() ?: 0.0, efficiency = r[9].num() ?: 0.0,
                deepMin = r[10].num() ?: 0.0, lightMin = r[11].num() ?: 0.0, remMin = r[12].num() ?: 0.0, awakeMin = r[13].num() ?: 0.0,
                hrAvg = r[14].num(), hrvAvg = r[15].num(), stressAvg = r[16].num(),
                hypnogram = d["hypnogram"].asList()?.mapNotNull { s ->
                    val l = s.asList() ?: return@mapNotNull null
                    HypnoSeg(l[0].asDouble()?.toInt() ?: 0, l[1].asDouble()?.toInt() ?: 0, l[2].asDouble()?.toInt() ?: 0)
                } ?: emptyList(),
                source = d["source"].str(),
                estimate = d["estimate"].asList()?.mapNotNull { s ->
                    val l = s.asList() ?: return@mapNotNull null
                    HypnoSeg(l[0].asDouble()?.toInt() ?: 0, l[1].asDouble()?.toInt() ?: 0, l[2].asDouble()?.toInt() ?: 0)
                } ?: emptyList(),
                fit = d["fit"].asList()?.mapNotNull { it.asDouble()?.toInt() }?.takeIf { it.size == 3 }
                    ?.let { StageEstimate.Fit(it[0], it[1], it[2]) },
            )
        }

    fun stats(db: Sql) = Stats(
        activities = db.one("SELECT COUNT(*) FROM activities").lng()?.toInt() ?: 0,
        nights = db.one("SELECT COUNT(*) FROM sleep_nights").lng()?.toInt() ?: 0,
        samples = db.one("SELECT (SELECT COUNT(*) FROM metric_samples) + (SELECT COUNT(*) FROM minute_samples)").lng() ?: 0,
        lastImport = db.one("SELECT value FROM meta WHERE key = 'last_import'").lng(),
        lastSync = db.one("SELECT value FROM meta WHERE key = 'last_sync'").lng(),
    )

    fun watch(db: Sql, days: Int = 30): WatchInfo {
        val from = System.currentTimeMillis() / 1000 - days * 86400L
        val hist = db.query("SELECT ts, value FROM metric_samples WHERE metric = 'battery' AND ts >= ? ORDER BY ts", listOf(from))
            .mapNotNull { r -> r[1].num()?.let { Sample(r[0].lng()!!, it) } }
        val dev = db.query(
            "SELECT d.name, d.model FROM devices d WHERE d.id = (SELECT device_id FROM metric_samples WHERE metric = 'battery' ORDER BY ts DESC LIMIT 1)",
        ).firstOrNull()
        return WatchInfo.of(dev?.get(0).str() ?: dev?.get(1).str(), hist)
    }

    fun profile(db: Sql): Profile {
        fun m(k: String) = db.one("SELECT value FROM meta WHERE key = ?", listOf("profile:$k")).num()
        return Profile(
            m("height_cm"), m("weight_kg"), m("sleep_goal_min"),
            birthYear = m("birth_year")?.toInt()?.takeIf { it in 1900..2100 },
            male = m("sex")?.let { if (it == 1.0) true else if (it == 0.0) false else null },
            manual = m("manual") == 1.0,
        )
    }

    /** Year of birth and sex set by hand; they then take precedence over Gadgetbridge's values on later imports. */
    fun setProfile(db: Sql, birthYear: Int?, male: Boolean?) {
        fun set(k: String, v: Any?) =
            if (v == null) db.exec("DELETE FROM meta WHERE key = ?", listOf("profile:$k"))
            else db.exec("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)", listOf("profile:$k", v.toString()))
        set("birth_year", birthYear)
        set("sex", male?.let { if (it) 1 else 0 })
        set("manual", 1)
    }

    fun getSetting(db: Sql, key: String): String =
        db.one("SELECT value FROM meta WHERE key = ?", listOf("setting:$key")).str() ?: ""

    fun setSetting(db: Sql, key: String, value: String) =
        db.exec("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)", listOf("setting:$key", value))
}
