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

/** Start of the 10-minute bin under the cursor, as clock text. */
private fun binClock(min: Float) = clock((min / 10f).toInt() * 10f)

/**
 * 24-hour chart frame shared by the single charts of the day: hairlines with labels on the left, 00/06/12/18/24 below,
 * tap or drag to set the shared cursor (the dial and all other charts follow), the content draws itself in from the left.
 */
@Composable
private fun IntradayChart(
    key: Any?,
    lo: Double,
    hi: Double,
    ticks: List<Double>,
    fmt: (Double) -> String,
    cursor: Float?,
    onCursor: (Float?) -> Unit,
    nowMin: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 132.dp,
    content: DrawScope.(x: (Float) -> Float, y: (Double) -> Float, limit: Float, bottom: Float) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val cur by rememberUpdatedState(cursor)
    val set by rememberUpdatedState(onCursor)
    val reveal = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { reveal.animateTo(1f, tween(G.T_DRAW + 300, easing = G.easeOut)) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(key) {
                val left = 30.dp.toPx()
                fun minute(px: Float) = ((px - left) / (size.width - left)).coerceIn(0f, 1f) * 1440f
                detectTapGestures(onTap = { o ->
                    val m = minute(o.x)
                    val now = cur
                    set(if (now != null && kotlin.math.abs(now - m) < 15f) null else m)
                })
            }
            .pointerInput(key) {
                val left = 30.dp.toPx()
                detectHorizontalDragGestures { ch, _ ->
                    ch.consume()
                    set(((ch.position.x - left) / (size.width - left)).coerceIn(0f, 1f) * 1440f)
                }
            },
    ) {
        val left = 30.dp.toPx()
        val right = size.width
        val top = 4.dp.toPx()
        val bottom = size.height - 16.dp.toPx()
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val x: (Float) -> Float = { m -> left + m / 1440f * (right - left) }
        val y: (Double) -> Float = { v -> (bottom - (v - lo) / span * (bottom - top)).toFloat() }

        for (v in ticks) {
            drawLine(G.hairline, Offset(left, y(v)), Offset(right, y(v)), 1.dp.toPx())
            val t = measurer.measure(fmt(v), T.axis)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(v) - t.size.height / 2f))
        }
        for (h in listOf(0, 6, 12, 18, 24)) {
            val px = x(h * 60f)
            if (h in 1..23) drawLine(G.hairline, Offset(px, top), Offset(px, bottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 6f)))
            val t = measurer.measure(h.toString().padStart(2, '0'), T.axis)
            val tx = when (h) { 0 -> left; 24 -> right - t.size.width; else -> px - t.size.width / 2f }
            drawText(t, topLeft = Offset(tx, bottom + 4.dp.toPx()))
        }
        content(x, y, reveal.value * 1440f, bottom)
        nowMin?.let { m -> drawLine(G.accent.copy(alpha = 0.45f), Offset(x(m), top), Offset(x(m), bottom), 1.dp.toPx()) }
        cursor?.let { m -> drawLine(G.text1.copy(alpha = 0.7f), Offset(x(m), top), Offset(x(m), bottom), 1.dp.toPx()) }
    }
}

/** One line of figures above a chart: the cursor reading when scrubbing, otherwise the day summary. */
@Composable
private fun Readout(text: String, active: Boolean) {
    Text(
        text, style = T.stat, color = if (active) G.text1 else G.text3, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = G.s2),
    )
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

private fun DrawScope.glowLine(p: Path, color: Color, width: Float) {
    drawPath(p, color.copy(alpha = 0.18f), style = Stroke(width * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(p, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private const val HR_INFO =
    "Herzfrequenz über den Tag: Linie = 10-Minuten-Mittel, Fläche = Minimum bis Maximum im selben Fenster. " +
        "Die gestrichelte Linie ist der von der Uhr ermittelte Ruhepuls. Antippen oder Ziehen liest eine Uhrzeit ab; " +
        "Kreis und alle Diagramme folgen."
private const val STRESS_INFO =
    "Garmin-Stress (0–100) aus der Herzfrequenzvariabilität, 10-Minuten-Mittel. Kategorien: 0–25 Ruhe, 26–50 niedrig, " +
        "51–75 mittel, 76–100 hoch. Während Bewegung misst die Uhr keinen Stress (Lücken). " +
        "Proprietärer Firstbeat-Wert, nur im eigenen Verlauf aussagekräftig."
private const val BB_INFO =
    "Body Battery (0–100), Firstbeats Schätzung der Energiereserve aus HRV, Stress, Aktivität und Schlaf. " +
        "Geladen/verbraucht = Summe der Anstiege bzw. Abfälle des Tages. Nicht unabhängig validiert, nur als Trend lesen."
private const val STEPS_INFO =
    "Balken: Schritte pro Stunde. Linie: kumulierte Schritte seit Mitternacht. Die Distanz stammt aus den Monitoring-Dateien " +
        "der Uhr (alle Aktivitätstypen), sonst aus Gadgetbridge."
private const val ACTIVITY_INFO =
    "Distanz: Summe aller Aktivitätstypen der Uhr (Gehen, Laufen, …) aus ihren Monitoring-Dateien. Die Uhr schreibt sie nur alle " +
        "paar Stunden, daher kein Tagesverlauf.\n\n" +
        "Stockwerke: Höhenmeter bergauf / 3 m, wie Garmin zählt (barometrischer Höhenmesser).\n\n" +
        "Kalorien gesamt = aktive Kalorien + Ruhekalorien. Ruhekalorien: der Grundumsatz (RMR) der Uhr, gleichmäßig über den Tag " +
        "verteilt, heute nur bis jetzt. Der RMR ist eine Schätzung aus Alter, Größe, Gewicht und Geschlecht."

/** The day's single charts below the dial: heart rate, stress, Body Battery and steps on a shared 24-hour axis. */
@Composable
internal fun DayCharts(d: HealthDay, b: DayBins, cursor: Float?, onCursor: (Float?) -> Unit, nowMin: Float?, reveal: RevealState, order: Int) {
    HeartCard(d, b, cursor, onCursor, nowMin, Modifier.reveal(reveal, "c-hr", order))
    Spacer(Modifier.height(G.s3))
    StressCard(d, b, cursor, onCursor, nowMin, Modifier.reveal(reveal, "c-stress", order + 1))
    Spacer(Modifier.height(G.s3))
    BatteryCard(d, b, cursor, onCursor, nowMin, Modifier.reveal(reveal, "c-bb", order + 2))
    Spacer(Modifier.height(G.s3))
    StepsCard(d, b, cursor, onCursor, nowMin, Modifier.reveal(reveal, "c-steps", order + 3))
    if (d.distanceKm != null || d.ascentM != null || d.rmr != null) {
        Spacer(Modifier.height(G.s3))
        ActivityCard(d, Modifier.reveal(reveal, "c-activity", order + 4))
    }
}

@Composable
private fun ActivityCard(d: HealthDay, modifier: Modifier) {
    GCard(modifier, padding = G.s4) {
        CardHead("Aktivität", null, info = ACTIVITY_INFO)
        Spacer(Modifier.height(G.s2))
        val total = d.totalKcal()
        val rest = d.restingKcal()
        StatRows(
            listOf(
                Triple("Distanz", d.distanceKm?.let { Fmt.num(it, if (it < 10) 2 else 1) } ?: "–", "km"),
                Triple("Stockwerke", d.floors?.let { Fmt.num(it) } ?: "–", ""),
                Triple("Höhenmeter", d.ascentM?.let { "↑ ${Fmt.num(it)}" } ?: "–", d.descentM?.let { "↓ ${Fmt.num(it)} m" } ?: "m"),
                Triple("Kalorien gesamt", total?.let { Fmt.num(it) } ?: "–", "kcal"),
                Triple("Aktiv", d.activeKcal?.let { Fmt.num(it) } ?: "–", "kcal"),
                Triple("Ruhe", rest?.let { Fmt.num(it) } ?: "–", "kcal"),
            ),
            columns = 3,
        )
    }
}

@Composable
private fun HeartCard(d: HealthDay, b: DayBins, cursor: Float?, onCursor: (Float?) -> Unit, nowMin: Float?, modifier: Modifier) {
    val vals = remember(b) { (b.hrMin.filterNotNull() + b.hrMax.filterNotNull()) }
    GCard(modifier, padding = G.s4) {
        CardHead("Puls", d.hrAvg?.let { "Ø ${Fmt.num(it)} bpm" }, info = HR_INFO)
        val c = cursor
        val text = if (c != null) {
            val v = b.at(b.hr, c)
            "${binClock(c)}  ·  " + (v?.let { "${Fmt.num(it)} bpm  (${Fmt.num(b.at(b.hrMin, c))}–${Fmt.num(b.at(b.hrMax, c))})" } ?: "keine Messung")
        } else "Min ${Fmt.num(d.hrMin)}  ·  Max ${Fmt.num(d.hrMax)}  ·  Ruhe ${Fmt.num(d.restingHr)} bpm"
        Readout(text, c != null)
        if (vals.isEmpty()) { Empty(b.loaded); return@GCard }
        val lo = (minOf(vals.min(), d.restingHr ?: vals.min()) - 5).coerceAtLeast(0.0)
        val hi = vals.max() + 5
        val mid = (lo + hi) / 2
        IntradayChart(b, lo, hi, listOf(lo + (hi - lo) * 0.1, mid, hi - (hi - lo) * 0.1), { Fmt.num(it) }, cursor, onCursor, nowMin) { x, y, limit, _ ->
            // min–max envelope per bin
            val w = (x(10f) - x(0f)) * 0.7f
            for (i in 0 until 144) {
                val a = b.hrMin[i] ?: continue
                val z = b.hrMax[i] ?: continue
                val m = i * 10f + 5f
                if (m > limit) break
                drawLine(G.heart.copy(alpha = 0.18f), Offset(x(m), y(z)), Offset(x(m), y(a)), w, cap = StrokeCap.Round)
            }
            d.restingHr?.let {
                drawLine(G.text3, Offset(x(0f), y(it)), Offset(x(1440f), y(it)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 5f)))
            }
            for (p in binPath(b.hr, x, y, limit)) glowLine(p, G.heart, 1.6.dp.toPx())
            cursor?.let { m -> b.at(b.hr, m)?.let { drawCircle(G.heart, 3.dp.toPx(), Offset(x((m / 10f).toInt() * 10f + 5f), y(it))) } }
        }
    }
}

@Composable
private fun StressCard(d: HealthDay, b: DayBins, cursor: Float?, onCursor: (Float?) -> Unit, nowMin: Float?, modifier: Modifier) {
    GCard(modifier, padding = G.s4) {
        CardHead("Stress", d.stressAvg?.let { "Ø ${Fmt.num(it)}" }, info = STRESS_INFO)
        val c = cursor
        val text = if (c != null) {
            "${binClock(c)}  ·  " + (b.at(b.stress, c)?.let { "${Fmt.num(it)}  ${stressWord(it)}" } ?: "keine Messung")
        } else "Max ${Fmt.num(d.stressMax)}  ·  Ruhe ${pct(d.stressRest)}  ·  hoch ${pct(d.stressHigh)}"
        Readout(text, c != null)
        if (b.stress.all { it == null }) { Empty(b.loaded); return@GCard }
        IntradayChart(b, 0.0, 100.0, listOf(25.0, 50.0, 75.0), { Fmt.num(it) }, cursor, onCursor, nowMin, height = 116.dp) { x, y, limit, bottom ->
            val w = (x(10f) - x(0f)) * 0.72f
            for (i in 0 until 144) {
                val v = b.stress[i] ?: continue
                val m = i * 10f
                if (m + 5f > limit) break
                val on = c == null || (c / 10f).toInt() == i
                drawRoundRect(
                    stressColor(v).copy(alpha = if (on) 0.95f else 0.4f),
                    Offset(x(m + 5f) - w / 2, y(v)), Size(w, (bottom - y(v)).coerceAtLeast(1.dp.toPx())), CornerRadius(w / 2),
                )
            }
        }
        if (d.stressRest != null) {
            Spacer(Modifier.height(G.s3))
            ShareBar(
                listOf((d.stressRest ?: 0.0) to G.stressRest, (d.stressLow ?: 0.0) to G.stressLow, (d.stressMed ?: 0.0) to G.stressMed, (d.stressHigh ?: 0.0) to G.stressHigh),
                height = 6.dp,
            )
            Spacer(Modifier.height(G.s2))
            ShareLegend(
                listOf(
                    Triple("Ruhe", pct(d.stressRest), G.stressRest),
                    Triple("Niedrig", pct(d.stressLow), G.stressLow),
                    Triple("Mittel", pct(d.stressMed), G.stressMed),
                    Triple("Hoch", pct(d.stressHigh), G.stressHigh),
                ),
            )
        }
    }
}

@Composable
private fun BatteryCard(d: HealthDay, b: DayBins, cursor: Float?, onCursor: (Float?) -> Unit, nowMin: Float?, modifier: Modifier) {
    GCard(modifier, padding = G.s4) {
        CardHead("Body Battery", d.bbMax?.let { "max ${Fmt.num(it)}" }, info = BB_INFO)
        val c = cursor
        val text = if (c != null) {
            val t = b.tsAt(c)
            "${clock(c)}  ·  " + (b.bb.minByOrNull { kotlin.math.abs(it.ts - t) }?.takeIf { kotlin.math.abs(it.ts - t) <= 20 * 60 }?.let { Fmt.num(it.value) } ?: "keine Messung")
        } else "Min ${Fmt.num(d.bbMin)}  ·  geladen +${Fmt.num(d.bbCharged)}  ·  verbraucht −${Fmt.num(d.bbDrained)}"
        Readout(text, c != null)
        if (b.bb.size < 2) { Empty(b.loaded); return@GCard }
        IntradayChart(b, 0.0, 100.0, listOf(0.0, 50.0, 100.0), { Fmt.num(it) }, cursor, onCursor, nowMin, height = 116.dp) { x, y, limit, bottom ->
            var line: Path? = null
            var area: Path? = null
            var first = 0f
            var lastM = 0f
            var prev: Long? = null
            fun flush() {
                val l = line ?: return
                val a = area!!
                a.lineTo(x(lastM), bottom); a.lineTo(x(first), bottom); a.close()
                drawPath(a, Brush.verticalGradient(listOf(G.battery.copy(alpha = 0.22f), Color.Transparent), startY = y(100.0), endY = bottom))
                glowLine(l, G.battery, 1.6.dp.toPx())
            }
            for (s in b.bb) {
                val m = b.minuteOf(s.ts)
                if (m < 0 || m > 1440f || m > limit) continue
                val px = x(m)
                val py = y(s.value)
                if (line == null || (prev != null && s.ts - prev > 3600)) {
                    flush()
                    line = Path().apply { moveTo(px, py) }
                    area = Path().apply { moveTo(px, py) }
                    first = m
                } else {
                    line!!.lineTo(px, py)
                    area!!.lineTo(px, py)
                }
                lastM = m
                prev = s.ts
            }
            flush()
        }
    }
}

@Composable
private fun StepsCard(d: HealthDay, b: DayBins, cursor: Float?, onCursor: (Float?) -> Unit, nowMin: Float?, modifier: Modifier) {
    val total = d.steps ?: b.stepsHour.sum().takeIf { it > 0 }
    GCard(modifier, padding = G.s4) {
        CardHead("Schritte", d.distanceKm?.let { "${Fmt.num(it, if (it < 10) 2 else 1)} km" }, info = STEPS_INFO)
        val c = cursor
        val text = if (c != null && b.hasSteps) {
            val h = (c / 60f).toInt().coerceIn(0, 23)
            "%02d–%02d Uhr  ·  %s  ·  bis %s: %s".format(h, h + 1, Fmt.num(b.stepsHour[h]), clock(c), Fmt.num(b.stepsUntil(c)))
        } else {
            val peak = b.stepsHour.indices.maxByOrNull { b.stepsHour[it] }?.takeIf { b.stepsHour[it] > 0 }
            "${Fmt.num(total)} Schritte" + (peak?.let { "  ·  meiste %02d–%02d Uhr".format(it, it + 1) } ?: "")
        }
        Readout(text, c != null)
        if (!b.hasSteps) { Empty(b.loaded, if (total != null) "Nur Tagessumme, keine Minutenwerte." else null); return@GCard }
        val hourMax = (b.stepsHour.maxOrNull() ?: 0.0).coerceAtLeast(100.0) * 1.1
        val cumTop = maxOf(1000.0, b.stepsUntil(1440f)) * 1.05
        val tickFmt: (Double) -> String = { v -> if (v >= 1000) "${Fmt.num(v / 1000, 1)}k" else Fmt.num(v) }
        IntradayChart(b, 0.0, hourMax, listOf(0.0, hourMax / 1.1 / 2, hourMax / 1.1), tickFmt, cursor, onCursor, nowMin) { x, y, limit, bottom ->
            val top = y(hourMax)
            fun yc(v: Double) = (bottom - v / cumTop * (bottom - top)).toFloat()
            val slot = x(60f) - x(0f)
            val sel = c?.let { (it / 60f).toInt() }
            for (h in 0 until 24) {
                val v = b.stepsHour[h]
                if (v <= 0 || h * 60f > limit) continue
                val on = sel == null || sel == h
                drawRoundRect(
                    G.activity.copy(alpha = if (on) 0.55f else 0.22f),
                    Offset(x(h * 60f) + slot * 0.15f, y(v)), Size(slot * 0.7f, (bottom - y(v)).coerceAtLeast(1.dp.toPx())), CornerRadius(minOf(slot * 0.35f, 3.dp.toPx())),
                )
            }
            val cum = Path()
            var acc = 0.0
            cum.moveTo(x(0f), yc(0.0))
            val end = minOf(limit, nowMin ?: 1440f)
            for (i in 0 until 144) {
                val m = i * 10f + 10f
                if (m > end + 10f) break
                acc += b.steps[i] ?: 0.0
                cum.lineTo(x(m), yc(acc))
            }
            glowLine(cum, G.activity, 1.8.dp.toPx())
        }
    }
}

@Composable
private fun Empty(loaded: Boolean, text: String? = null) {
    Text(text ?: if (loaded) "Keine Messwerte an diesem Tag." else "Lädt …", style = T.unit, color = G.text3, modifier = Modifier.padding(vertical = G.s4))
}

private fun pct(x: Double?) = x?.let { "${Fmt.num(it * 100)} %" } ?: "–"

private fun stressWord(v: Double) = when {
    v <= 25 -> "Ruhe"
    v <= 50 -> "niedrig"
    v <= 75 -> "mittel"
    else -> "hoch"
}
