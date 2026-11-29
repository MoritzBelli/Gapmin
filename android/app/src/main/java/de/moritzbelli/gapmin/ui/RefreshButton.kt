package de.moritzbelli.gapmin.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import de.moritzbelli.gapmin.core.ImportProgress
import kotlinx.coroutines.delay

/** What the header refresh button needs: the running import (if any) and the action. */
class RefreshControl(val busy: ImportProgress?, val onRefresh: () -> Unit)

/** Provided once by [GapminApp]; every [ScreenHeader] puts the button top right when it is set. */
val LocalRefresh = compositionLocalOf<RefreshControl?> { null }

/**
 * Round "update from the watch" button. Idle: sync icon. Working: the icon turns and a ring around it fills with the
 * progress of sync and import, no text. A short grace period bridges the gap between the sync and the import step so
 * the ring does not flicker back to idle in between.
 */
@Composable
fun RefreshButton(c: RefreshControl, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(c.busy) {
        // never run backwards within one refresh (sync, export and import report their own fractions)
        if (c.busy != null) shown = maxOf(shown ?: 0f, c.busy.fraction)
        else if (shown != null) {
            delay(400)
            shown = null
        }
    }
    val working = shown != null
    val progress by animateFloatAsState((shown ?: 0f).coerceIn(0f, 1f), tween(G.T_SLOW, easing = G.easeOut), label = "refreshProgress")
    val ring by animateFloatAsState(if (working) 1f else 0f, tween(G.T_BASE), label = "refreshRing")
    val tint by animateColorAsState(if (working) G.accent else G.text2, tween(G.T_BASE), label = "refreshTint")
    // one rotation value: turns while working, then finishes its turn and stops upright instead of snapping back
    val turn = remember { Animatable(0f) }
    LaunchedEffect(working) {
        if (working) {
            while (true) turn.animateTo(turn.value + 360f, tween(1100, easing = LinearEasing))
        } else if (turn.value % 360f != 0f) {
            turn.animateTo((kotlin.math.floor(turn.value / 360f) + 1f) * 360f, tween(G.T_SLOW, easing = G.easeOut))
            turn.snapTo(0f)
        }
    }

    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(G.surface2)
            .pressable({ if (!working) c.onRefresh() }, haptic = true),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (ring > 0f) {
                val w = 2.dp.toPx()
                val inset = w / 2 + 1.dp.toPx()
                val sz = Size(size.width - inset * 2, size.height - inset * 2)
                val tl = Offset(inset, inset)
                drawArc(G.hairlineStrong.copy(alpha = ring), 0f, 360f, false, tl, sz, style = Stroke(w))
                drawArc(G.accent.copy(alpha = ring), -90f, 360f * progress.coerceAtLeast(0.04f), false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Icon(GIcons.Sync, "Von der Uhr aktualisieren", tint = tint, modifier = Modifier.size(17.dp).rotate(turn.value))
    }
}
