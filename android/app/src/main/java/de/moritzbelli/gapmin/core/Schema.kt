package de.moritzbelli.gapmin.core

/**
 * App database schema (SQLite). Same tables as the former web app, so an existing
 * gapmin.sqlite keeps working, and the NAS mirrors them in PostgreSQL (server/migrations).
 *
 * Conventions: timestamps are UTC unix seconds (`*_ts`), distances in metres,
 * durations in seconds unless the column name says otherwise (`*_min`).
 */
object Schema {
    const val VERSION = 11

    val SQL = """
CREATE TABLE IF NOT EXISTS meta (
  key   TEXT PRIMARY KEY,
  value TEXT
);

CREATE TABLE IF NOT EXISTS devices (
  id           TEXT PRIMARY KEY,   -- Bluetooth identifier (MAC) from Gadgetbridge
  name         TEXT,
  manufacturer TEXT,
  model        TEXT
);

CREATE TABLE IF NOT EXISTS activities (
  id             TEXT PRIMARY KEY, -- "<device>:<start_ts>"
  device_id      TEXT,
  kind           INTEGER,          -- Gadgetbridge ActivityKind code
  sport          TEXT,             -- running | trail_running | cycling | walking | other ...
  category       TEXT,             -- runs: easy | recovery | long | tempo | intervals | trail
  name           TEXT,
  start_ts       INTEGER NOT NULL,
  end_ts         INTEGER,
  duration_s     REAL,
  distance_m     REAL,
  avg_hr         REAL,
  max_hr         REAL,
  min_hr         REAL,
  avg_pace_s_km  REAL,
  ascent_m       REAL,
  descent_m      REAL,
  calories       REAL,
  avg_cadence    REAL,
  te_aerobic     REAL,
  te_anaerobic   REAL,
  recovery_h     REAL,
  pace_cv        REAL,             -- variation of 30 s pace (detects intervals)
  has_track      INTEGER NOT NULL DEFAULT 0,
  route_preview  TEXT,             -- JSON [[lat, lon], ...] simplified, for gallery tiles
  summary_json   TEXT,             -- raw Gadgetbridge summary (all fields)
  updated_at     INTEGER
);
CREATE INDEX IF NOT EXISTS activities_start ON activities(start_ts);

CREATE TABLE IF NOT EXISTS track_points (
  activity_id TEXT    NOT NULL,
  ts          INTEGER NOT NULL,
  lat REAL, lon REAL, ele REAL,
  hr INTEGER, cadence INTEGER, speed REAL, dist_m REAL,
  PRIMARY KEY (activity_id, ts)
) WITHOUT ROWID;

-- All-day minute data (Garmin activity samples): steps, distance and calories per sample (not the running totals of Gadgetbridge)
CREATE TABLE IF NOT EXISTS minute_samples (
  device_id   TEXT    NOT NULL,
  ts          INTEGER NOT NULL,
  hr          INTEGER,
  steps       INTEGER,
  intensity   INTEGER,
  kind        INTEGER,
  distance_cm INTEGER,
  active_kcal INTEGER,
  PRIMARY KEY (device_id, ts)
) WITHOUT ROWID;

-- Single-value time series: stress, body_battery, spo2, respiration, hrv,
-- resting_hr, sleep_stage, garmin_sleep_score, intensity_moderate, intensity_vigorous,
-- sleep_event (0 = sleep start, 1 = sleep end, from the watch), nap (ts = start, value = duration in min, from the watch), rmr (kcal/day), battery (%), ascent/descent (m per sample),
-- gsleep_* (Garmin sleep sub-scores, awakenings, average stress, restless moments)
CREATE TABLE IF NOT EXISTS metric_samples (
  metric    TEXT    NOT NULL,
  device_id TEXT    NOT NULL,
  ts        INTEGER NOT NULL,
  value     REAL,
  PRIMARY KEY (metric, device_id, ts)
) WITHOUT ROWID;

CREATE TABLE IF NOT EXISTS hrv_summary (
  device_id               TEXT    NOT NULL,
  ts                      INTEGER NOT NULL,
  weekly_avg              REAL,
  last_night_avg          REAL,
  last_night_5min_high    REAL,
  baseline_low_upper      REAL,
  baseline_balanced_lower REAL,
  baseline_balanced_upper REAL,
  status                  INTEGER,
  PRIMARY KEY (device_id, ts)
) WITHOUT ROWID;

-- Daily records that have no time series behind them, e.g. from a Garmin Connect data export
-- (kind: garmin_uds | garmin_sleep | garmin_readiness | garmin_health | garmin_load | ... - data is the raw JSON of that day)
CREATE TABLE IF NOT EXISTS daily_summary (
  date TEXT NOT NULL,                 -- local calendar date YYYY-MM-DD
  kind TEXT NOT NULL,
  data TEXT,
  PRIMARY KEY (date, kind)
) WITHOUT ROWID;

-- One row per night, computed by the app (see docs/research/schlaf-score.md)
CREATE TABLE IF NOT EXISTS sleep_nights (
  night            TEXT PRIMARY KEY,  -- local date of waking up, YYYY-MM-DD
  device_id        TEXT,
  bed_ts           INTEGER,
  onset_ts         INTEGER,
  wake_ts          INTEGER,
  out_ts           INTEGER,
  tib_min          REAL,
  tst_min          REAL,
  sol_min          REAL,
  waso_min         REAL,
  awakenings       INTEGER,
  awakenings_long  INTEGER,
  efficiency       REAL,
  deep_min         REAL,
  light_min        REAL,
  rem_min          REAL,
  awake_min        REAL,
  hr_avg           REAL,
  hr_min           REAL,
  hrv_avg          REAL,
  stress_avg       REAL,
  resp_avg         REAL,
  spo2_avg         REAL,
  bb_gain          REAL,
  midpoint_min     REAL,              -- sleep midpoint, minutes after local midnight
  regularity_sd    REAL,              -- SD of onset/wake time over 7 nights (min)
  score            INTEGER,           -- Gapmin Sleep Score
  score_duration   REAL,
  score_continuity REAL,
  score_recovery   REAL,
  score_stages     REAL,
  score_regularity REAL,
  score_breathing  REAL,
  coverage         REAL,              -- share of weights backed by data (0-1)
  garmin_score     INTEGER,
  details          TEXT,              -- JSON: hypnogram, sub-metrics, factors
  updated_at       INTEGER
);

-- Sleep outside the night of its day (SleepJob, Sleep.splitNightsAndNaps): a session that ends the same local day as the night
-- but starts more than 2 h after the night's last recording, or a session too short for a night
CREATE TABLE IF NOT EXISTS sleep_naps (
  id        TEXT PRIMARY KEY,       -- "<device>:<onset_ts>"
  date      TEXT NOT NULL,          -- local date of waking up, as in sleep_nights.night
  device_id TEXT,
  bed_ts    INTEGER,
  onset_ts  INTEGER,
  wake_ts   INTEGER,
  out_ts    INTEGER,
  tib_min   REAL,
  tst_min   REAL,
  waso_min  REAL,
  efficiency REAL,
  deep_min  REAL,
  light_min REAL,
  rem_min   REAL,
  awake_min REAL,
  hr_avg    REAL,
  hrv_avg   REAL,
  stress_avg REAL,
  details   TEXT,                   -- JSON: hypnogram, physiology
  updated_at INTEGER
);
CREATE INDEX IF NOT EXISTS sleep_naps_date ON sleep_naps(date);

-- time ranges across devices (nightly physiology in SleepJob): without these every night scans the whole history
CREATE INDEX IF NOT EXISTS metric_samples_ts ON metric_samples(metric, ts);
CREATE INDEX IF NOT EXISTS minute_samples_ts ON minute_samples(ts);

-- Possible sleep the watch did not record (SleepEstimate). status: 0 open, 1 confirmed by the user (counts as sleep), 2 rejected
CREATE TABLE IF NOT EXISTS sleep_estimates (
  device_id  TEXT    NOT NULL,
  start_ts   INTEGER NOT NULL,
  end_ts     INTEGER NOT NULL,
  status     INTEGER NOT NULL DEFAULT 0,
  hr_avg     REAL,
  hr_limit   REAL,
  stress_avg REAL,
  PRIMARY KEY (device_id, start_ts)
);

-- Manual markers per local calendar date (see DayLabels): illness, alcohol, travel, number of coffees. No row = no marker.
CREATE TABLE IF NOT EXISTS day_labels (
  date    TEXT PRIMARY KEY,           -- YYYY-MM-DD
  sick    INTEGER NOT NULL DEFAULT 0,
  alcohol INTEGER NOT NULL DEFAULT 0,
  travel  INTEGER NOT NULL DEFAULT 0,
  coffee  INTEGER NOT NULL DEFAULT 0
);

-- Per-run analysis of the track (RunAnalysis): heart rate histogram, splits, best efforts, efficiency, grade-adjusted pace
CREATE TABLE IF NOT EXISTS run_metrics (
  activity_id TEXT PRIMARY KEY,
  version     INTEGER NOT NULL,
  data        TEXT                  -- JSON, NULL if the track is too short to analyse
);
"""

    fun migrate(db: Sql) {
        for (stmt in SQL.split(';')) {
            val s = stmt.lines().filterNot { it.trim().startsWith("--") }.joinToString("\n")
                .replace(Regex("--[^\n]*"), "").trim()
            if (s.isNotEmpty()) db.exec(s)
        }
        val old = db.one("SELECT value FROM meta WHERE key = 'schema_version'").lng()
        if (old != null && old < 3) upgradeTo3(db)
        if (old != null && old < 6) upgradeTo4(db) // versions 5 and 6 changed the counting again: read again as well
        if (old != null && old < 7) upgradeTo7(db)
        if (old != null && old < 8) SleepJob.rescore(db) // version 8: new calibration of the sleep score
        if (old != null && old < 9) SleepJob.recompute(db, 0) // version 9: several recordings per night, naps (sleep_naps)
        // version 11: estimated stages for naps. Only those, never all nights again: this runs before the first screen.
        // The estimate is an extra, so it must not keep the app from starting.
        if (old != null && old in 9..10) runCatching { db.transaction { StageEstimate.update(db) } }
        db.exec("INSERT OR REPLACE INTO meta (key, value) VALUES ('schema_version', ?)", listOf(VERSION.toString()))
    }

    /**
     * Version 3 fixes how Gadgetbridge data was read: steps/distance/calories were stored as running totals, and sleep stages
     * were taken as starting at their timestamp although Garmin stamps the end. The stored raw values are converted in place
     * and all nights with stage data are computed again; the sleep-start events come with the next import.
     */
    private fun upgradeTo3(db: Sql) {
        Cumulative.convertStoredMinuteSamples(db)
        db.exec("DELETE FROM sleep_nights WHERE device_id != ?", listOf(GarminExport.DEVICE))
        db.exec("DELETE FROM meta WHERE key = 'wm:GARMIN_EVENT_SAMPLE'")
        SleepJob.recompute(db, 0)
        dedupeActivities(db)
    }

    /**
     * Version 4 converts the running step/distance/calorie totals like Gadgetbridge (a lower total adds nothing instead of
     * being skipped until the old total is reached again). The stored values cannot be converted again, so the next import
     * reads all activity samples anew.
     */
    private fun upgradeTo4(db: Sql) {
        db.exec("DELETE FROM meta WHERE key = 'wm:GARMIN_ACTIVITY_SAMPLE'")
    }

    /**
     * Version 7 takes the distance from the watch's monitoring files and reads Garmin's sleep sub-scores: activity samples,
     * sleep stats and sleep stages are read again on the next import (the nights are then computed with the Garmin details).
     */
    private fun upgradeTo7(db: Sql) {
        db.exec("DELETE FROM meta WHERE key IN ('wm:GARMIN_ACTIVITY_SAMPLE', 'wm:GARMIN_SLEEP_STATS_SAMPLE', 'wm:GARMIN_SLEEP_STAGE_SAMPLE')")
    }
}
