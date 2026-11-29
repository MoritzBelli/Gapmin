package de.moritzbelli.gapmin.core

import java.time.LocalDate

/** Derived analyses for the UI, computed once per refresh (off the main thread). */
data class Insights(
    val training: TrainingSummary? = null,
    /** HRV guidance per health day, newest first (same order as `days`). */
    val hrv: List<HrvGuideDay> = emptyList(),
    /** SRI per night (7 days ending with it). */
    val sri: Map<String, Double> = emptyMap(),
    val garmin: GarminDaily = GarminDaily(),
    /** Longevity index with history, levers and extra measures (docs/research/langlebigkeit.md). */
    val longevity: LongevityState? = null,
) {
    companion object {
        fun compute(db: Sql, days: List<HealthDay>, nights: List<SleepNight>, today: Long = LocalDate.now().toEpochDay()): Insights {
            val training = Training.summarize(Training.list(db), days, today)
            val sri = Rhythm.sriSeries(nights)
            val garmin = runCatching { Garmin.load(db) }.getOrDefault(GarminDaily())
            val profile = runCatching { Repo.profile(db) }.getOrNull()?.li ?: LiProfile(null, null)
            return Insights(
                training = training,
                hrv = HrvGuide.series(days),
                sri = sri,
                garmin = garmin,
                longevity = runCatching { Longevity.compute(days, nights, sri, training, garmin, profile, today, db) }.getOrNull(),
            )
        }
    }
}
