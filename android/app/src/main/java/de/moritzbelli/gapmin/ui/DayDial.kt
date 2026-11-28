package de.moritzbelli.gapmin.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.moritzbelli.gapmin.core.Fmt
import de.moritzbelli.gapmin.core.Sample
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Space outside the outer ring for the hour labels. */
private val EDGE = 18.dp

/** Rings as (inner radius, width) in fractions of the outer radius; the small gaps keep them apart. */
private val HR_RING = 0.80f to 0.20f
private val STRESS_RING = 0.655f to 0.125f
private val BB_RING = 0.485f to 0.15f
private val STEPS_RING = 0.355f to 0.11f
private const val CENTRE = 0.335f

private fun nearest(xs: List<Sample>, t: Long, maxGap: Long): Sample? {
    var best: Sample? = null
    for (s in xs) if (abs(s.ts - t) <= maxGap && (best == null || abs(s.ts - t) < abs(best.ts - t))) best = s
    return best
}

/**
 * 24-hour chronogram of one day as the summary of the day, midnight at the top, clockwise. Rings from outside in:
 * heart rate (radial bars between the day's min and max), stress (radial bars 0–100 in the Garmin category colour),
 * Body Battery (polar line 0–100) and steps (radial bars per 10 minutes). Today a hand marks the current time.
 * Tap a ring to read the values at that time (long-press and drag to scrub), tap the centre to reset.
 * The cursor is shared with the single charts below.
 */
@Composable
internal fun DayDial(
    date: String,
    b: DayBins,
    isToday: Boolean,
    cursor: Float?,
    onCursor: (Float?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val start = b.start
    val hrLo = remember(b) { b.hr.filterNotNull().minOrNull() ?: 40.0 }
    val hrHi = remember(b) { b.hr.filterNotNull().maxOrNull() ?: 160.0 }
    val stepHi = remember(b) { (b.steps.filterNotNull().maxOrNull() ?: 0.0).coerceAtLeast(50.0) }

    val sweep = remember(date) { Animatable(0f) }
    LaunchedEffect(date, b.loaded) { if (b.loaded) sweep.animateTo(1f, tween(G.T_HERO, easing = G.easeOut)) }
    val pulse by rememberInfiniteTransition(label = "now").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "pulse",
    )
    val set by rememberUpdatedState(onCursor)
    val haptic = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val nowMin = if (isToday) ((System.currentTimeMillis() / 1000 - start) / 60f).coerceIn(0f, 1440f) else null

    // values shown in the centre while reading
    val centre = remember(cursor, b) {
        val m = cursor ?: 1440f
        val t = start + (m * 60).toLong().coerceAtMost(86399)
        DialReadout(
            t = t,
            bb = if (cursor == null) b.bb.maxOfOrNull { it.value } else nearest(b.bb, t, 20 * 60)?.value,
            hr = cursor?.let { b.at(b.hr, it) },
            stress = cursor?.let { b.at(b.stress, it) },
            steps = cursor?.let { b.at(b.steps, it) },
        )
    }
    // without a cursor: today the current Body Battery, other days the maximum
    val bbNow = remember(b, nowMin != null) { if (nowMin != null) b.bb.lastOrNull()?.value else b.bb.maxOfOrNull { it.value } }

    Box(modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(date) {
                    fun minuteAt(o: Offset): Float? {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = minOf(size.width, size.height) / 2f - EDGE.toPx()
                        val dx = o.x - c.x
                        val dy = o.y - c.y
                        if (hypot(dx, dy) < r * CENTRE) return null
                        var a = atan2(dx, -dy) // 0 at the top, clockwise
                        if (a < 0) a += (2 * PI).toFloat()
                        return a / (2 * PI).toFloat() * 1440f
                    }
                    detectTapGestures(onTap = { o -> set(minuteAt(o)) })
                }
                .pointerInput(date) {
                    fun angleMin(o: Offset): Float {
                        var a = atan2(o.x - size.width / 2f, -(o.y - size.height / 2f))
                        if (a < 0) a += (2 * PI).toFloat()
                        return a / (2 * PI).toFloat() * 1440f
                    }
                    detectDragGesturesAfterLongPress(
                        onDragStart = { o ->
                            set(angleMin(o))
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDrag = { ch, _ ->
                            ch.consume()
                            set(angleMin(ch.position))
                        },
                    )
                },
        ) {
            val c = center
            val R = size.minDimension / 2f - EDGE.toPx()
            val limit = sweep.value * 1440f
            fun ang(min: Float) = (-90f + min / 1440f * 360f)
            fun pt(min: Float, r: Float): Offset {
                val a = Math.toRadians(ang(min).toDouble())
                return Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat())
            }

            // ring tracks
            for ((r0, w) in listOf(HR_RING, STRESS_RING, BB_RING, STEPS_RING)) drawCircle(G.surface2, R * (r0 + w / 2), c, style = Stroke(R * w))

            // hour ticks and labels
            for (h in 0 until 24) {
                val m = h * 60f
                val major = h % 6 == 0
                drawLine(if (major) G.hairlineStrong else G.hairline, pt(m, R + 2.dp.toPx()), pt(m, R + (if (major) 6 else 4).dp.toPx()), 1.dp.toPx())
                if (major) {
                    val tl = measurer.measure(h.toString().padStart(2, '0'), T.axis)
                    val p = pt(m, R + 12.dp.toPx())
                    drawText(tl, topLeft = Offset(p.x - tl.size.width / 2f, p.y - tl.size.height / 2f))
                }
            }

            // radial bars per 10-minute bin inside a ring; f maps a value to 0..1 of the ring width
            fun bars(xs: Array<Double?>, ring: Pair<Float, Float>, color: (Double) -> Color, f: (Double) -> Float) {
                val r0 = R * ring.first + 1.dp.toPx()
                val band = R * ring.second - 2.dp.toPx()
                val w = (2 * PI * (r0 + band / 2) / 144 * 0.58).toFloat()
                for (i in xs.indices) {
                    val v = xs[i] ?: continue
                    val m = i * 10f + 5f
                    if (m > limit) break
                    val k = f(v).coerceIn(0f, 1f)
                    drawLine(color(v), pt(m, r0 + w / 2), pt(m, r0 + w / 2 + (band - w) * k), w, cap = StrokeCap.Round)
                }
            }

            val hrSpan = (hrHi - hrLo).coerceAtLeast(1.0)
            bars(b.hr, HR_RING, { v -> G.heart.copy(alpha = 0.35f + 0.65f * ((v - hrLo) / hrSpan).toFloat()) }) { v ->
                ((v - hrLo) / hrSpan).toFloat() * 0.92f + 0.08f
            }
            bars(b.stress, STRESS_RING, { v -> stressColor(v).copy(alpha = 0.92f) }) { v -> (v / 100.0).toFloat() * 0.9f + 0.1f }

            // Body Battery: polar line inside its band, with a soft fill towards the band's base
            if (b.bb.size >= 2) {
                val r0 = R * BB_RING.first
                val band = R * BB_RING.second
                val line = Path()
                var started = false
                var prev: Long? = null
                // one closed polar area per continuous stretch: out along the values, back along the base circle
                val area = Path()
                val stretch = ArrayList<Float>()
                fun closeArea() {
                    if (stretch.size >= 2) {
                        val a = stretch.first()
                        val z = stretch.last()
                        val p = pt(z, r0)
                        area.lineTo(p.x, p.y)
                        val steps = ((z - a) / 10f).toInt().coerceAtLeast(1)
                        for (k in steps downTo 0) { val q = pt(a + (z - a) * k / steps, r0); area.lineTo(q.x, q.y) }
                        area.close()
                    }
                    stretch.clear()
                }
                for (s in b.bb) {
                    val m = (s.ts - start) / 60f
                    if (m < 0 || m > 1440f || m > limit) continue
                    val p = pt(m, r0 + band * (s.value / 100f).toFloat())
                    if (!started || (prev != null && s.ts - prev > 3600)) {
                        closeArea()
                        line.moveTo(p.x, p.y)
                        area.moveTo(p.x, p.y)
                    } else {
                        line.lineTo(p.x, p.y)
                        area.lineTo(p.x, p.y)
                    }
                    stretch.add(m)
                    started = true
                    prev = s.ts
                }
                closeArea()
                drawPath(area, G.battery.copy(alpha = 0.14f))
                drawPath(line, G.battery.copy(alpha = 0.18f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(line, G.battery, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            // steps per 10 minutes, scaled to the day's busiest bin
            bars(b.steps, STEPS_RING, { v -> G.activity.copy(alpha = 0.45f + 0.55f * (v / stepHi).toFloat().coerceIn(0f, 1f)) }) { v ->
                (v / stepHi).toFloat() * 0.9f + 0.1f
            }

            drawCentreGlow(c, R * CENTRE)
        }
        // overlay: current time and reading cursor; only this small layer redraws for the pulse
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val R = size.minDimension / 2f - EDGE.toPx()
            fun pt(min: Float, r: Float): Offset {
                val a = Math.toRadians((-90f + min / 1440f * 360f).toDouble())
                return Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat())
            }
            nowMin?.let { m ->
                if (m <= sweep.value * 1440f + 1) {
                    drawLine(G.accent.copy(alpha = 0.55f), pt(m, R * CENTRE), pt(m, R + 2.dp.toPx()), 1.2.dp.toPx(), cap = StrokeCap.Round)
                    val tip = pt(m, R + 2.dp.toPx())
                    drawCircle(G.accent.copy(alpha = 0.35f * (1 - pulse)), 3.dp.toPx() + 9.dp.toPx() * pulse, tip)
                    drawCircle(G.accent, 3.dp.toPx(), tip)
                }
            }
            cursor?.let { m ->
                drawLine(G.text1.copy(alpha = 0.7f), pt(m, R * CENTRE), pt(m, R * 1.0f), 1.dp.toPx())
                drawCircle(G.text1, 2.5.dp.toPx(), pt(m, R * 1.0f))
            }
        }

        AnimatedContent(
            targetState = cursor != null,
            transitionSpec = { fadeIn(tween(G.T_BASE)) togetherWith fadeOut(tween(G.T_FAST)) },
            label = "dialCentre",
        ) { reading ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (reading) {
                    Text(Fmt.time(centre.t), style = T.label, color = G.text1)
                    Spacer(Modifier.height(2.dp))
                    ValueUnit(Fmt.num(centre.hr), "bpm", T.xl.copy(fontSize = 22.sp), color = if (centre.hr == null) G.text3 else G.heart)
                    Text("Stress ${Fmt.num(centre.stress)}", style = T.stat, color = centre.stress?.let { stressColor(it) } ?: G.text3)
                    Text("BB ${Fmt.num(centre.bb)}", style = T.stat, color = G.battery)
                    Text("${Fmt.num(centre.steps ?: 0.0)} Schr.", style = T.stat, color = G.activity)
                } else {
                    Text(if (isToday) "BODY BATTERY" else "BB MAX", style = T.label)
                    CountUp(bbNow, { Fmt.num(it) }, style = T.hero.copy(fontSize = 44.sp), durationMs = G.T_HERO)
                    Text(if (isToday && nowMin != null) "jetzt · ${Fmt.time(System.currentTimeMillis() / 1000)}" else Fmt.dayShort(date), style = T.stat, color = G.text3)
                }
            }
        }
    }
}

private class DialReadout(val t: Long, val bb: Double?, val hr: Double?, val stress: Double?, val steps: Double?)

private fun DrawScope.drawCentreGlow(c: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.035f), Color.Transparent), c, r), r, c)
}
