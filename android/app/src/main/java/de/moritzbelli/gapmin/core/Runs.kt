package de.moritzbelli.gapmin.core

import java.time.Instant
import java.time.ZoneId

/** Internal classification of runs (used by the training analysis, not shown in the list). */
enum class RunCategory(val key: String, val label: String) {
    EASY("easy", "Locker"),
    RECOVERY("recovery", "Regeneration"),
    LONG("long", "Langer Lauf"),
    TEMPO("tempo", "Tempo"),
    INTERVALS("intervals", "Intervalle"),
    TRAIL("trail", "Trail");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: EASY
    }
}

/** What the activity list shows: the three kinds of outdoor activity, derived from the sport. */
enum class ActivityType(val key: String, val label: String) {
    RUN("run", "Laufen"),
    HIKE("hike", "Wandern"),
    BIKE("bike", "Fahrrad"),
}

object Runs {
    // Gadgetbridge ActivityKind codes (model/ActivityKind.java)
    private val KINDS = mapOf(
        0x10L to "running", 0x20L to "walking", 0x80L to "cycling", 0x100L to "treadmill", 0x800L to "indoor_cycling",
        0x04000001L to "indoor_track", 0x04000067L to "cross_country_running", 0x040000b0L to "indoor_running",
        0x040000b1L to "running", 0x040000b2L to "walking", 0x040000b3L to "cycling", 0x040000f2L to "trail_running",
    )

    fun sportOf(kind: Long?): String = KINDS[kind] ?: "other"

    val RUN_SPORTS = setOf("running", "trail_running", "treadmill", "indoor_running", "indoor_track", "cross_country_running")
    fun isRun(sport: String?) = sport in RUN_SPORTS

    val HIKE_SPORTS = setOf("walking")
    val BIKE_SPORTS = setOf("cycling", "indoor_cycling")

    /** The activity type shown in the list, or null for sports that are not listed. */
    fun typeOf(sport: String?): ActivityType? = when (sport) {
        in RUN_SPORTS -> ActivityType.RUN
        in HIKE_SPORTS -> ActivityType.HIKE
        in BIKE_SPORTS -> ActivityType.BIKE
        else -> null
    }

    /**
     * Highest plausible maximum heart rate: values outside 120–230 are ignored, and a single optical spike more than 8 bpm
     * above the next highest value is dropped.
     */
    fun robustMaxHr(values: List<Double>): Double? {
        val m = values.filter { it in 120.0..230.0 }.sortedDescending()
        return when {
            m.isEmpty() -> null
            m.size >= 2 && m[0] - m[1] > 8 -> m[1]
            else -> m[0]
        }
    }

    /**
     * Heuristic, relative to the athlete's own runs:
     * trail by sport, intervals by pace variation, long by distance/duration,
     * tempo / recovery by average HR relative to the highest max HR seen.
     */
    fun classify(sport: String, distanceM: Double?, durationS: Double?, avgHr: Double?, paceCv: Double?, hrMax: Double?): RunCategory {
        if (sport == "trail_running" || sport == "cross_country_running") return RunCategory.TRAIL
        if (paceCv != null && paceCv > 0.16) return RunCategory.INTERVALS
        val km = (distanceM ?: 0.0) / 1000
        val min = (durationS ?: 0.0) / 60
        if (km >= 15 || min >= 85) return RunCategory.LONG
        if (avgHr != null && avgHr > 0 && hrMax != null && hrMax > 0) {
            val rel = avgHr / hrMax
            if (rel >= 0.85) return RunCategory.TEMPO
            if (rel <= 0.74 && km < 9) return RunCategory.RECOVERY
        }
        return RunCategory.EASY
    }

    /** "Morgenlauf", "Nachmittagswanderung", "Abendfahrt" … */
    fun defaultName(type: ActivityType, startTs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val h = Instant.ofEpochSecond(startTs).atZone(zone).hour
        val i = when { h < 11 -> 0; h < 14 -> 1; h < 18 -> 2; else -> 3 }
        return when (type) {
            ActivityType.RUN -> listOf("Morgenlauf", "Mittagslauf", "Nachmittagslauf", "Abendlauf")[i]
            ActivityType.HIKE -> listOf("Morgenwanderung", "Mittagswanderung", "Nachmittagswanderung", "Abendwanderung")[i]
            ActivityType.BIKE -> listOf("Morgenfahrt", "Mittagsfahrt", "Nachmittagsfahrt", "Abendfahrt")[i]
        }
    }
}
