package de.moritzbelli.gapmin.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Space outside the outer ring for the hour labels. */
private val EDGE = 18.dp

/** Rings as (inner radius, width) in fractions of the outer radius; the small gaps keep them apart. */
private val HR_RING = 0.745f to 0.255f
private val STRESS_RING = 0.555f to 0.175f
private val BB_RING = 0.335f to 0.205f
private val STEPS_RING = 0.165f to 0.155f
private const val CENTRE = 0.15f

/** How long a finger has to rest on the dial before dragging reads values instead of scrolling the page. */
private const val HOLD_MS = 160L
private const val HOLD = 0
private const val TAP = 1
private const val SCROLL = 2

/**
 * 24-hour chronogram of one day as the summary of the day, midnight at the top, clockwise. Rings from outside in:
 * heart rate (radial bars between the day's min and max), stress (radial bars 0–100 in the Garmin category colour),
 * Body Battery (polar line 0–100) and steps (radial bars per 10 minutes). Today a hand marks the current time.
 * The centre stays empty so the rings get the room. Tap to read the values at that time, rest the finger briefly and drag
 * to scrub through the day (the page does not scroll meanwhile), tap the centre to reset. The values are shown below the
 * dial by the caller; the cursor is shared with the single charts.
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
    val nowMin = if (isToday) b.minuteOf(System.currentTimeMillis() / 1000) else null

    Box(modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(date) {
                    val hub = { r: Float -> r * CENTRE }
                    fun radius() = minOf(size.width, size.height) / 2f - EDGE.toPx()
                    fun angleMin(o: Offset): Float {
                        var a = atan2(o.x - size.width / 2f, -(o.y - size.height / 2f)) // 0 at the top, clockwise
                        if (a < 0) a += (2 * PI).toFloat()
                        return a / (2 * PI).toFloat() * 1440f
                    }
                    fun inHub(o: Offset) = hypot(o.x - size.width / 2f, o.y - size.height / 2f) < hub(radius())
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val slop = viewConfiguration.touchSlop
                        // wait briefly: lifting = tap, moving away early = the page scrolls, resting = scrub
                        var outcome = HOLD
                        withTimeoutOrNull(HOLD_MS) {
                            while (outcome == HOLD) {
                                val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                outcome = when {
                                    ch == null || !ch.pressed -> TAP
                                    (ch.position - down.position).getDistance() > slop -> SCROLL
                                    else -> HOLD
                                }
                            }
                        }
                        when {
                            outcome == TAP -> set(if (inHub(down.position)) null else angleMin(down.position))
                            outcome == SCROLL -> Unit
                            else -> {
                                var last = angleMin(down.position)
                                set(last)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) break
                                    ch.consume()
                                    val m = angleMin(ch.position)
                                    // a light tick on every full hour passed
                                    if ((m / 60f).toInt() != (last / 60f).toInt() && abs(m - last) < 720f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    last = m
                                    set(m)
                                }
                            }
                        }
                    }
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
                    val m = b.minuteOf(s.ts)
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

    }
}

