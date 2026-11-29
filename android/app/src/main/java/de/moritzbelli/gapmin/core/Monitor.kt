package de.moritzbelli.gapmin.core

/**
 * All-day distance from the watch's own monitoring files (the MONITOR FIT files in the Gadgetbridge export).
 *
 * The watch keeps one running total per activity type (walking, running, generic, ...) that restarts at the watch's midnight.
 * Gadgetbridge sums the totals of the types seen in each file. For distance the field is often missing, so its sum loses whole
 * types and the day total in Gadgetbridge is far off (real export: 10.0 instead of 15.3 km on one day). Here every type is
 * followed on its own across files, and the increase of each type counts once.
 */
object Monitor {
    private const val MONITORING = 55
    private const val MONITORING_INFO = 103

    class File(val name: String, val device: String, val time: Long, val bytes: () -> ByteArray)

    /** One monitoring record: timestamp (unix s), local offset of the watch (s), activity type, distance in cm. */
    data class Rec(val ts: Long, val offsetS: Long, val type: Int, val distanceCm: Long)

    fun records(bytes: ByteArray): List<Rec> {
        val out = ArrayList<Rec>()
        var offset: Long? = null
        Fit.scan(bytes, setOf(MONITORING, MONITORING_INFO)) { global, ts, last, f ->
            when (global) {
                MONITORING_INFO -> {
                    val local = f[0]
                    if (ts != null && local != null) offset = local + 631065600L - ts
                }
                MONITORING -> {
                    // timestamp_16 (field 26) counts on from the last full timestamp
                    val t = ts ?: f[26]?.let { t16 -> last + ((t16 - last) and 0xFFFF) } ?: return@scan
                    // activity type: own field, or the low 5 bits of current_activity_type_intensity
                    val type = f[5]?.toInt() ?: f[24]?.toInt()?.and(0x1F) ?: return@scan
                    val dist = f[2] ?: return@scan // scale 100 → raw value is cm
                    out.add(Rec(t, offset ?: 0L, type, dist))
                }
            }
        }
        return out
    }

    /**
     * Distance per timestamp (cm) of one device. Files are taken in the given order; records before `fromS` only set the
     * running totals. A lower total of a type on the same watch day is an older record (files overlap) and adds nothing;
     * on a new watch day the total starts over. Returns the increments with ts >= fromS.
     */
    fun distanceIncrements(files: List<ByteArray>, fromS: Long): Map<Long, Long> {
        data class State(var day: Long, var v: Long)
        val state = HashMap<Int, State>()
        val out = java.util.TreeMap<Long, Long>()
        for (bytes in files) {
            for (r in records(bytes)) {
                val day = Math.floorDiv(r.ts + r.offsetS - 1, 86400L)
                val s = state[r.type]
                val inc = when {
                    // first record of a type: with a day of files before the window read for context, it starts its day
                    s == null -> r.distanceCm
                    day > s.day -> r.distanceCm
                    day < s.day || r.distanceCm < s.v -> continue
                    else -> r.distanceCm - s.v
                }
                if (s == null) state[r.type] = State(day, r.distanceCm) else { s.day = day; s.v = r.distanceCm }
                if (r.ts >= fromS && inc > 0) out.merge(r.ts, inc, Long::plus)
            }
        }
        return out
    }
}
