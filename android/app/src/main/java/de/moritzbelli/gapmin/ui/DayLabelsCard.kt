package de.moritzbelli.gapmin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.moritzbelli.gapmin.core.DayLabel

/**
 * Markers of the shown day, ticked off by hand: what the watch cannot see but what moves HRV, resting heart rate and sleep.
 * Illness, alcohol and travel are on/off, coffee is a count. An active marker is shown by the accent fill and a tick,
 * never by colour alone.
 */
@Composable
fun DayLabelsCard(label: DayLabel, onChange: (DayLabel) -> Unit, modifier: Modifier = Modifier) {
    GCard(modifier, padding = G.s4) {
        CardHead("Markierungen")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(G.s2)) {
            LabelChip("Krank", label.sick, Modifier.weight(1f)) { onChange(label.copy(sick = !label.sick)) }
            LabelChip("Alkohol", label.alcohol, Modifier.weight(1f)) { onChange(label.copy(alcohol = !label.alcohol)) }
            LabelChip("Reise", label.travel, Modifier.weight(1f)) { onChange(label.copy(travel = !label.travel)) }
        }
        Spacer(Modifier.height(G.s3))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Kaffee", style = T.md, color = G.text1, modifier = Modifier.weight(1f))
            StepButton("−", enabled = label.coffee > 0) { onChange(label.copy(coffee = (label.coffee - 1).coerceAtLeast(0))) }
            Text(
                label.coffee.toString(), style = T.xl, color = if (label.coffee > 0) G.text1 else G.text3,
                textAlign = TextAlign.Center, modifier = Modifier.width(48.dp),
            )
            StepButton("+", enabled = label.coffee < DayLabel.MAX_COFFEE) { onChange(label.copy(coffee = (label.coffee + 1).coerceAtMost(DayLabel.MAX_COFFEE))) }
        }
    }
}

@Composable
private fun LabelChip(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(if (on) G.accent else G.surface3)
            .pressable(onClick, haptic = true),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (on) "✓ $text" else text, style = T.sm, color = if (on) G.onAccent else G.text1, maxLines = 1)
    }
}

@Composable
private fun StepButton(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(G.surface3)
            .then(if (enabled) Modifier.pressable(onClick, haptic = true) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, style = T.xl, color = if (enabled) G.text1 else G.text3)
    }
}
