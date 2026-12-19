package de.moritzbelli.gapmin.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import de.moritzbelli.gapmin.core.Fmt
import kotlin.math.cos

/** How the track charts of a run are shown: over distance, or coloured onto the route. */
enum class TrackView(val label: String) { TIMELINE("Verlauf"), ROUTE("Strecke") }

/** Low → high effort as one ramp of the heart colour (v3: no rainbow scales). */
internal val INTENSITY = listOf(G.mix(G.heart, 0.42f), G.mix(G.heart, 0.70f), G.zone5)

/** Low → high altitude: light grey-teal to the accent #003333. */
internal val ELEVATION = listOf(Color(0xFFC5D2D2), Color(0xFF5F8080), Color(0xFF003333))

private fun ramp(stops: List<Color>, f: Float): Color {
    val x = f.coerceIn(0f, 1f) * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    return lerp(stops[i], stops[i + 1], x - i)
}

/**
 * One track quantity projected onto the route: every piece of the path in the colour of its value (robust 2–98 % range,
 * `invert` for pace so that faster is "hotter"). Long-press and drag along the route reads the value of the nearest point;
 * the legend below spans the colour range.
 */
@Composable
fun RouteHeatCard(
    title: String,
    unit: String,
    s: TrackSeries,
    y: List<Double?>,
    stops: List<Color>,
    aspect: Float,
    invert: Boolean = false,
    format: (Double) -> String,
) {
    val vals = remember(y) { y.filterNotNull().sorted() }
    val lo = vals[(vals.size * 0.02).toInt()]
    val hi = vals[((vals.size - 1) * 0.98).toInt()]
    val span = (hi - lo).takeIf { it > 1e-6 } ?: 1.0
    val avg = remember(y) { vals.average() }
    fun frac(v: Double): Float = ((v - lo) / span).toFloat().let { if (invert) 1 - it else it }

    // route in a unit box (equirectangular, latitude-corrected), aspect kept
    val unitPts = remember(s) {
        val known = s.lat.indices.filter { s.lat[it] != null && s.lon[it] != null }
        val k = cos(known.map { s.lat[it]!! }.average() * Math.PI / 180)
        val xs = s.lon.map { it?.times(k) }
        val ys = s.lat.map { it?.let { a -> -a } }
        val minX = known.minOf { xs[it]!! }; val maxX = known.maxOf { xs[it]!! }
        val minY = known.minOf { ys[it]!! }; val maxY = known.maxOf { ys[it]!! }
        val w = (maxX - minX).coerceAtLeast(1e-9); val h = (maxY - minY).coerceAtLeast(1e-9)
        val sc = 1.0 / maxOf(w, h)
        s.lat.indices.map { i ->
            if (xs[i] == null || ys[i] == null) null
            else Offset(((xs[i]!! - minX) * sc).toFloat(), ((ys[i]!! - minY) * sc).toFloat())
        } to Size((w * sc).toFloat(), (h * sc).toFloat())
    }
    var scrub by remember { mutableStateOf<Int?>(null) }
    val haptic = LocalHapticFeedback.current

    GCard(padding = G.s4) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(title, style = T.mdMedium, modifier = Modifier.weight(1f))
            val i = scrub
            if (i != null && y[i] != null) {
                Label("${Fmt.km(s.dist[i], 1)} km  ")
                ValueUnit(format(y[i]!!), unit, T.mdMedium)
            } else {
                Label("Ø  ")
                ValueUnit(format(avg), unit, T.mdMedium.copy(color = G.text2))
            }
        }
        Spacer(Modifier.height(G.s3))
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .pointerInput(s) {
                    fun place(): Pair<Float, Offset> {
                        val (_, box) = unitPts
                        val pad = size.width.coerceAtMost(size.height) * 0.06f
                        val sc = minOf((size.width - 2 * pad) / box.width.coerceAtLeast(1e-6f), (size.height - 2 * pad) / box.height.coerceAtLeast(1e-6f))
                        return sc to Offset((size.width - box.width * sc) / 2, (size.height - box.height * sc) / 2)
                    }
                    fun nearest(o: Offset): Int? {
                        val (sc, off) = place()
                        var best: Int? = null
                        var bd = Float.MAX_VALUE
                        unitPts.first.forEachIndexed { i, p ->
                            if (p == null) return@forEachIndexed
                            val d = (Offset(off.x + p.x * sc, off.y + p.y * sc) - o).getDistanceSquared()
                            if (d < bd) { bd = d; best = i }
                        }
                        return best
                    }
                    detectDragGesturesAfterLongPress(
                        onDragStart = { scrub = nearest(it); haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onDragEnd = { scrub = null },
                        onDragCancel = { scrub = null },
                        onDrag = { ch, _ -> ch.consume(); scrub = nearest(ch.position) },
                    )
                },
        ) {
            val (pts, box) = unitPts
            val pad = size.minDimension * 0.06f
            val sc = minOf((size.width - 2 * pad) / box.width.coerceAtLeast(1e-6f), (size.height - 2 * pad) / box.height.coerceAtLeast(1e-6f))
            val off = Offset((size.width - box.width * sc) / 2, (size.height - box.height * sc) / 2)
            fun at(i: Int): Offset? = pts[i]?.let { Offset(off.x + it.x * sc, off.y + it.y * sc) }
            val sw = 3.dp.toPx()

            // base: the whole route, quiet, so gaps without a value stay readable
            val base = Path()
            var open = false
            for (i in pts.indices) {
                val p = at(i)
                if (p == null) { open = false; continue }
                if (!open) { base.moveTo(p.x, p.y); open = true } else base.lineTo(p.x, p.y)
            }
            drawPath(base, G.surface3, style = Stroke(sw * 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // coloured pieces with a soft halo underneath
            for (pass in 0..1) for (i in 1 until pts.size) {
                val a = at(i - 1) ?: continue
                val b = at(i) ?: continue
                val v = listOfNotNull(y[i - 1], y[i]).takeIf { it.isNotEmpty() }?.average() ?: continue
                val c = ramp(stops, frac(v))
                if (pass == 0) drawLine(c.copy(alpha = 0.16f), a, b, sw * 3f, cap = StrokeCap.Butt)
                else drawLine(c, a, b, sw, cap = StrokeCap.Round)
            }

            // start ring and finish dot as on the route drawing
            pts.indices.firstOrNull { pts[it] != null }?.let { at(it) }?.let {
                drawCircle(G.bg, sw * 1.4f, it); drawCircle(G.text1, sw * 1.4f, it, style = Stroke(sw * 0.6f))
            }
            pts.indices.lastOrNull { pts[it] != null }?.let { at(it) }?.let { drawCircle(G.text1, sw * 1.2f, it) }

            scrub?.let { i ->
                at(i)?.let { p ->
                    val c = y[i]?.let { ramp(stops, frac(it)) } ?: G.text1
                    drawCircle(G.text1.copy(alpha = 0.18f), 12.dp.toPx(), p)
                    drawCircle(G.bg, 6.dp.toPx(), p)
                    drawCircle(c, 6.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(G.s3))
        // legend: the colour range with its ends; pace runs slow → fast like the colours
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRoundRect(Brush.horizontalGradient(stops), Offset.Zero, size, CornerRadius(size.height / 2))
        }
        Row(Modifier.fillMaxWidth().padding(top = G.s1)) {
            Label(format(if (invert) hi else lo), Modifier.weight(1f))
            Label(format(if (invert) lo else hi))
        }
    }
}
