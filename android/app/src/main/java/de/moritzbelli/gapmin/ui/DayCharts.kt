package de.moritzbelli.gapmin.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.moritzbelli.gapmin.core.DaySeries
import de.moritzbelli.gapmin.core.Fmt
import de.moritzbelli.gapmin.core.HealthDay
import de.moritzbelli.gapmin.core.Sample
import androidx.compose.ui.unit.sp
import de.moritzbelli.gapmin.core.Stage
import de.moritzbelli.gapmin.core.SleepNight
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The day's intraday samples binned once for the dial and the single charts: 144 bins of 10 minutes
 * (heart rate mean/min/max, stress mean, steps sum) plus hourly steps.
 */
/**
 * The day's samples in 144 ten-minute bins of the local wall clock. On the two days with a clock change the clock decides,
 * not the elapsed time: the repeated hour in October falls into the same bins, the skipped hour in March stays empty.
 */
internal class DayBins(series: DaySeries?, val start: Long, val zone: ZoneId = ZoneId.systemDefault()) {
    private val date: LocalDate = Instant.ofEpochSecond(start).atZone(zone).toLocalDate()

    /** Minute of the local day (0–1440) of a timestamp. */
    fun minuteOf(ts: Long): Float {
        val z = Instant.ofEpochSecond(ts).atZone(zone)
        val d = z.toLocalDate()
        return when {
            d.isBefore(date) -> 0f
            d.isAfter(date) -> 1440f
            else -> z.hour * 60 + z.minute + z.second / 60f
        }
    }

    /** Timestamp of a minute of the local day. */
    fun tsAt(min: Float): Long {
        val m = min.toInt().coerceIn(0, 1440)
        if (m >= 1440) return date.plusDays(1).atStartOfDay(zone).toEpochSecond()
        return date.atTime(LocalTime.of(m / 60, m % 60)).atZone(zone).toEpochSecond() + ((min - m) * 60).toLong()
    }

    val hr: Array<Double?> = bins(series?.hr, ::minuteOf) { it.average() }
    val hrMin: Array<Double?> = bins(series?.hr, ::minuteOf) { it.min() }
    val hrMax: Array<Double?> = bins(series?.hr, ::minuteOf) { it.max() }
    val stress: Array<Double?> = bins(series?.stress, ::minuteOf) { it.average() }
    val steps: Array<Double?> = bins(series?.steps, ::minuteOf) { it.sum() }
    val stepsHour: DoubleArray = DoubleArray(24) { h -> (0 until 6).sumOf { steps[h * 6 + it] ?: 0.0 } }
    val bb: List<Sample> = series?.bb ?: emptyList()
    val hasSteps = series?.steps?.isNotEmpty() == true
    val loaded = series != null

    /** Steps from midnight up to the given minute of the day. */
    fun stepsUntil(min: Float): Double {
        val n = (min / 10f).toInt().coerceIn(0, 144)
        return (0 until n).sumOf { steps[it] ?: 0.0 }
    }

    fun at(xs: Array<Double?>, min: Float): Double? = xs.getOrNull((min / 10f).toInt().coerceIn(0, 143))

    companion object {
        private fun bins(xs: List<Sample>?, minute: (Long) -> Float, agg: (List<Double>) -> Double): Array<Double?> {
            val acc = Array(144) { ArrayList<Double>(0) }
            if (xs != null) for (s in xs) {
                val i = (minute(s.ts) / 10f).toInt()
                if (i in 0 until 144) acc[i].add(s.value)
            }
            return Array(144) { if (acc[it].isEmpty()) null else agg(acc[it]) }
        }
    }
}

private fun clock(min: Float): String {
    val m = min.toInt().coerceIn(0, 1439)
    return "%02d:%02d".format(m / 60, m % 60)
}

/**
 * v3 "Tagesspuren": the day's channels stacked on one shared 24-hour axis (DESIGN.md, plot rule 1) instead of one card
 * per channel. Every lane has its own y scale and its name in the top left; one cursor reads all lanes (and the dial).
 * Sleep is a band of the night's stages, heart rate a line with its 10-minute range, stress one hue as an area,
 * Body Battery a line that breaks at gaps (no held values), steps hourly bars (the day's total is a number, not a
 * second line on the same axis).
 */
@Composable
internal fun DayLanes(
    b: DayBins,
    night: SleepNight?,
    restingHr: Double?,
    cursor: Float?,
    onCursor: (Float?) -> Unit,
    nowMin: Float?,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val cur by rememberUpdatedState(cursor)
    val set by rememberUpdatedState(onCursor)
    val reveal = remember(b) { Animatable(0f) }
    LaunchedEffect(b) { reveal.animateTo(1f, tween(G.T_DRAW + 300, easing = G.easeOut)) }
    // the night's stages as (from, to, stage) in minutes of this day
    val sleep = remember(night, b) {
        night?.let { n ->
            n.hypnogram.mapNotNull { s ->
                val a = b.minuteOf(n.bedTs + s.offsetMin * 60L)
                val z = b.minuteOf(n.bedTs + (s.offsetMin + s.durMin) * 60L)
                if (z <= 0f || a >= 1440f || z - a <= 0f) null else Triple(a, z, s.stage)
            }
        } ?: emptyList()
    }
    val hrVals = remember(b) { b.hrMin.filterNotNull() + b.hrMax.filterNotNull() }
    val hasHr = hrVals.isNotEmpty()
    val hasStress = remember(b) { b.stress.any { it != null } }
    val hasBb = b.bb.size >= 2
    val lanes = buildList {
        if (sleep.isNotEmpty()) add(Lane.SLEEP)
        if (hasHr) add(Lane.HR)
        if (hasStress) add(Lane.STRESS)
        if (hasBb) add(Lane.BB)
        if (b.hasSteps) add(Lane.STEPS)
    }
    if (lanes.isEmpty()) {
        Text(if (b.loaded) "Keine Messwerte an diesem Tag." else "Lädt …", style = T.unit, color = G.text3, modifier = Modifier.padding(vertical = G.s4))
        return
    }
    val laneH = 46.dp
    val sleepH = 24.dp
    val gap = 14.dp
    val axisH = 18.dp
    val total = lanes.fold(0.dp) { acc, l -> acc + (if (l == Lane.SLEEP) sleepH else laneH) + gap } + axisH
    val nameStyle = T.name.copy(fontSize = 11.sp, lineHeight = 13.sp)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(total)
            .pointerInput(b) {
                detectTapGestures(onTap = { o ->
                    val m = (o.x / size.width).coerceIn(0f, 1f) * 1440f
                    val now = cur
                    set(if (now != null && kotlin.math.abs(now - m) < 15f) null else m)
                })
            }
            .pointerInput(b) {
                detectHorizontalDragGestures { ch, _ ->
                    ch.consume()
                    set((ch.position.x / size.width).coerceIn(0f, 1f) * 1440f)
                }
            },
    ) {
        val w = size.width
        val limit = reveal.value * 1440f
        fun x(m: Float) = m / 1440f * w
        val plotBottom = size.height - axisH.toPx()
        for (h in listOf(6, 12, 18)) drawLine(G.hairline, Offset(x(h * 60f), 0f), Offset(x(h * 60f), plotBottom), 1.dp.toPx())
        var top = 0f
        for (lane in lanes) {
            val lh = (if (lane == Lane.SLEEP) sleepH else laneH).toPx()
            val bottom = top + lh
            val inner = top + 14.dp.toPx() // room for the lane name
            drawLine(G.hairline, Offset(0f, bottom), Offset(w, bottom), 1.dp.toPx())
            when (lane) {
                Lane.SLEEP -> for ((a, z, st) in sleep) {
                    if (a > limit || st == Stage.AWAKE || st == Stage.UNMEASURABLE) continue
                    val c = when (st) { Stage.DEEP -> G.stageDeep; Stage.REM -> G.stageRem; else -> G.stageLight }
                    drawRoundRect(c, Offset(x(a), bottom - 8.dp.toPx()), Size((x(minOf(z, limit)) - x(a) - 0.5f).coerceAtLeast(1f), 8.dp.toPx()), CornerRadius(2.dp.toPx()))
                }
                Lane.HR -> {
                    val lo = (minOf(hrVals.min(), restingHr ?: hrVals.min()) - 3).coerceAtLeast(0.0)
                    val hi = hrVals.max() + 3
                    fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - inner)).toFloat()
                    val bw = (x(10f) - x(0f)) * 0.7f
                    for (i in 0 until 144) {
                        val a = b.hrMin[i] ?: continue
                        val z = b.hrMax[i] ?: continue
                        val m = i * 10f + 5f
                        if (m > limit) break
                        drawLine(G.heart.copy(alpha = 0.16f), Offset(x(m), y(z)), Offset(x(m), y(a)), bw, cap = StrokeCap.Round)
                    }
                    for (p in binPath(b.hr, ::x, ::y, limit)) glowLine(p, G.heart, 1.4.dp.toPx())
                    cursor?.let { m -> b.at(b.hr, m)?.let { drawCircle(G.panelSolid, 4.dp.toPx(), Offset(x((m / 10f).toInt() * 10f + 5f), y(it))); drawCircle(G.heart, 2.6.dp.toPx(), Offset(x((m / 10f).toInt() * 10f + 5f), y(it))) } }
                    rangeText(measurer, "${Fmt.num(hrVals.min())}–${Fmt.num(hrVals.max())}", w, top)
                }
                Lane.STRESS -> {
                    fun y(v: Double) = (bottom - v / 100.0 * (bottom - inner)).toFloat()
                    for (t in listOf(25.0, 50.0, 75.0)) drawLine(if (t == 50.0) G.hairline else G.hairline.copy(alpha = 0.04f), Offset(0f, y(t)), Offset(w, y(t)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 5f)))
                    // one hue, area under the line per uninterrupted run
                    var run: Path? = null
                    var firstX = 0f
                    var lastX = 0f
                    var last = -100
                    fun close() {
                        val r = run ?: return
                        r.lineTo(lastX, bottom); r.lineTo(firstX, bottom); r.close()
                        drawPath(r, G.stress.copy(alpha = 0.28f))
                        run = null
                    }
                    for (i in 0 until 144) {
                        val v = b.stress[i] ?: continue
                        val m = i * 10f + 5f
                        if (m > limit) break
                        if (run == null || i - last > 3) { close(); run = Path().apply { moveTo(x(m), bottom); lineTo(x(m), y(v)) }; firstX = x(m) } else run!!.lineTo(x(m), y(v))
                        lastX = x(m); last = i
                    }
                    close()
                    for (p in binPath(b.stress, ::x, ::y, limit)) drawPath(p, G.stress, style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    rangeText(measurer, "0–100", w, top)
                }
                Lane.BB -> {
                    fun y(v: Double) = (bottom - v / 100.0 * (bottom - inner)).toFloat()
                    var path: Path? = null
                    var prev: Long? = null
                    val paths = ArrayList<Path>()
                    for (s in b.bb) {
                        val m = b.minuteOf(s.ts)
                        if (m < 0 || m > 1440f || m > limit) continue
                        if (path == null || (prev != null && s.ts - prev > 3600)) { path = Path().also { paths.add(it) }; path.moveTo(x(m), y(s.value)) } else path.lineTo(x(m), y(s.value))
                        prev = s.ts
                    }
                    for (p in paths) glowLine(p, G.battery, 1.4.dp.toPx())
                    rangeText(measurer, "0–100", w, top)
                }
                Lane.STEPS -> {
                    val hi = (b.stepsHour.maxOrNull() ?: 0.0).coerceAtLeast(100.0)
                    val slot = x(60f) - x(0f)
                    val sel = cursor?.let { (it / 60f).toInt() }
                    for (h in 0 until 24) {
                        val v = b.stepsHour[h]
                        if (v <= 0 || h * 60f > limit) continue
                        val bh = (v / hi * (bottom - inner)).toFloat().coerceAtLeast(1.5.dp.toPx())
                        drawRoundRect(
                            G.activity.copy(alpha = if (sel == null || sel == h) 1f else 0.4f),
                            Offset(x(h * 60f) + slot * 0.14f, bottom - bh), Size(slot * 0.72f, bh), CornerRadius(minOf(slot * 0.3f, 2.dp.toPx())),
                        )
                    }
                    rangeText(measurer, "max ${Fmt.num(hi)}/h", w, top)
                }
            }
            val t = measurer.measure(lane.label, nameStyle)
            drawText(t, topLeft = Offset(0f, top))
            top = bottom + gap.toPx()
        }
        for (h in listOf(0, 6, 12, 18, 24)) {
            val t = measurer.measure(h.toString().padStart(2, '0'), T.axis)
            val tx = when (h) { 0 -> 0f; 24 -> w - t.size.width; else -> x(h * 60f) - t.size.width / 2f }
            drawText(t, topLeft = Offset(tx, plotBottom + 4.dp.toPx()))
        }
        nowMin?.let { m -> drawLine(G.accent.copy(alpha = 0.5f), Offset(x(m), 0f), Offset(x(m), plotBottom), 1.dp.toPx()) }
        cursor?.let { m -> drawLine(G.text1.copy(alpha = 0.6f), Offset(x(m), 0f), Offset(x(m), plotBottom), 1.dp.toPx()) }
    }
}

private enum class Lane(val label: String) { SLEEP("Schlaf"), HR("Puls"), STRESS("Stress"), BB("Body Battery"), STEPS("Schritte") }

private fun DrawScope.rangeText(measurer: androidx.compose.ui.text.TextMeasurer, text: String, w: Float, top: Float) {
    val t = measurer.measure(text, T.axis)
    drawText(t, topLeft = Offset(w - t.size.width, top))
}

/** Polyline through binned values; breaks where more than `gap` bins are missing. */
private fun binPath(xs: Array<Double?>, x: (Float) -> Float, y: (Double) -> Float, limit: Float, gap: Int = 3): List<Path> {
    val out = ArrayList<Path>()
    var path: Path? = null
    var last = -100
    for (i in xs.indices) {
        val v = xs[i] ?: continue
        val m = i * 10f + 5f
        if (m > limit) break
        if (path == null || i - last > gap) { path = Path().also { out.add(it) }; path.moveTo(x(m), y(v)) } else path.lineTo(x(m), y(v))
        last = i
    }
    return out
}

/** Glow only on the main lines of a chart (plot rule 7). */
private fun DrawScope.glowLine(p: Path, color: Color, width: Float) {
    drawPath(p, color.copy(alpha = 0.16f), style = Stroke(width * 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(p, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Values at the cursor or, without one, the day's summary: one monospace line above the lanes. */
internal fun lanesReadout(d: HealthDay, b: DayBins, min: Float?, live: Boolean): String {
    if (min == null) {
        return listOfNotNull(
            d.hrAvg?.let { "Ø ${Fmt.num(it)} bpm" },
            d.stressAvg?.let { "Stress Ø ${Fmt.num(it)}" },
            d.bbMax?.let { "BB max ${Fmt.num(it)}" },
            (d.steps ?: b.stepsHour.sum().takeIf { it > 0 })?.let { "${Fmt.num(it)} Schritte" },
        ).joinToString(" · ").ifEmpty { "–" }
    }
    val m = min.coerceIn(0f, 1439f)
    val t = b.tsAt(m)
    val bb = b.bb.filter { kotlin.math.abs(it.ts - t) <= 30 * 60 }.minByOrNull { kotlin.math.abs(it.ts - t) }?.value
    return listOfNotNull(
        (if (live) "Jetzt " else "") + clock(m),
        b.at(b.hr, m)?.let { "${Fmt.num(it)} bpm" },
        b.at(b.stress, m)?.let { "Stress ${Fmt.num(it)}" },
        bb?.let { "BB ${Fmt.num(it)}" },
        if (b.hasSteps) "${Fmt.num(b.stepsUntil(m))} Schr." else null,
    ).joinToString(" · ")
}

internal const val VALUES_INFO =
    "Tageswerte der Uhr. Stress: Firstbeat-Wert 0–100 aus HRV, nur in Ruhe gemessen; Anteile = Zeit in Ruhe (0–25) bzw. hoch (76–100). " +
        "Body Battery: proprietäre Energieschätzung, geladen/verbraucht = Summe der Anstiege bzw. Abfälle. Beide nicht unabhängig validiert, " +
        "nur als eigener Verlauf aussagekräftig.\n\n" +
        "Distanz: alle Aktivitätstypen der Uhr aus ihren Monitoring-Dateien. Stockwerke: Höhenmeter bergauf / 3 m. " +
        "Kalorien gesamt = aktive Kalorien + Grundumsatz (RMR, gleichmäßig über den Tag verteilt, heute nur bis jetzt)."

/** All day totals in one table (replaces the readout lines of the former single charts). */
@Composable
internal fun DayValuesCard(d: HealthDay, modifier: Modifier = Modifier) {
    GCard(modifier, padding = G.s4) {
        CardHead("Tageswerte", null, info = VALUES_INFO)
        val total = d.totalKcal()
        StatRows(
            listOf(
                Triple("Schritte", d.steps?.let { Fmt.num(it) } ?: "–", ""),
                Triple("Distanz", d.distanceKm?.let { Fmt.num(it, if (it < 10) 2 else 1) } ?: "–", "km"),
                Triple("Stockwerke", d.floors?.let { Fmt.num(it) } ?: "–", ""),
                Triple("Puls Ø", d.hrAvg?.let { Fmt.num(it) } ?: "–", "bpm"),
                Triple("Ruhepuls", d.restingHr?.let { Fmt.num(it) } ?: "–", "bpm"),
                Triple("Puls max", d.hrMax?.let { Fmt.num(it) } ?: "–", "bpm"),
                Triple("Stress Ø", d.stressAvg?.let { Fmt.num(it) } ?: "–", ""),
                Triple("In Ruhe", pct(d.stressRest), ""),
                Triple("Hoher Stress", pct(d.stressHigh), ""),
                Triple("Body Battery", d.bbMax?.let { Fmt.num(it) } ?: "–", d.bbMin?.let { "min ${Fmt.num(it)}" } ?: ""),
                Triple("Geladen", d.bbCharged?.let { "+${Fmt.num(it)}" } ?: "–", ""),
                Triple("Verbraucht", d.bbDrained?.let { "−${Fmt.num(it)}" } ?: "–", ""),
                Triple("Kalorien", total?.let { Fmt.num(it) } ?: "–", "kcal"),
                Triple("Aktiv", d.activeKcal?.let { Fmt.num(it) } ?: "–", "kcal"),
                Triple("Höhenmeter", d.ascentM?.let { "↑ ${Fmt.num(it)}" } ?: "–", "m"),
            ),
            columns = 3,
        )
    }
}

private fun pct(x: Double?) = x?.let { "${Fmt.num(it * 100)} %" } ?: "–"
