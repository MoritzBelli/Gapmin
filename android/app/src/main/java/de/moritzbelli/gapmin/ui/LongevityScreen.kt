package de.moritzbelli.gapmin.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.moritzbelli.gapmin.core.Fmt
import de.moritzbelli.gapmin.core.LiDay
import de.moritzbelli.gapmin.core.LiDomain
import de.moritzbelli.gapmin.core.LiPart
import de.moritzbelli.gapmin.core.LiValue
import de.moritzbelli.gapmin.core.Longevity
import de.moritzbelli.gapmin.core.LongevityState
import java.time.LocalDate
import kotlin.math.roundToInt

/** Identity colour of a domain (one colour per quantity, DESIGN.md). */
internal fun domainColor(d: LiDomain): Color = when (d) {
    LiDomain.FITNESS -> G.fitness
    LiDomain.ACTIVITY -> G.activity
    LiDomain.HEART -> G.heart
    LiDomain.SLEEP -> G.sleepColor
}

/** Rating tone of the index: only for the pill dot, never for text (design concept v3). */
private fun tone(index: Double?): Color = when {
    index == null -> G.text3
    index >= 70 -> G.good
    index >= 50 -> G.caution
    else -> G.bad
}

private fun dayLabel(epochDay: Long) = Fmt.dayShort(LocalDate.ofEpochDay(epochDay).toString())

internal const val LI_INFO =
    "Langlebigkeitsindex 0–100 aus den Kennzahlen der Uhr, die in großen Kohorten und Metaanalysen die Gesamtsterblichkeit " +
        "vorhersagen: Fitness (VO2max, 34 %), Aktivität (Schritte und Intensitätsminuten, 34 %), Herz (Ruhepuls, 16 %), " +
        "Schlaf (Regelmäßigkeit und Dauer, 16 %).\n\n" +
        "Jede Kennzahl wird entlang der Risikokurve ihrer Quelle bewertet: 100 = günstigstes, 0 = ungünstigstes Niveau der Studie. " +
        "Die Gewichte folgen der Stärke der Evidenz. Fenster 28 Tage, daher ändert sich der Wert langsam.\n\n" +
        "Kein Medizinprodukt, keine Lebenserwartung. Quellen: docs/research/langlebigkeit.md"

/**
 * Ring of the index: four segments in the domain colours, length = weight, fill = domain score. The number sits in the middle.
 */
@Composable
fun LongevityRing(day: LiDay?, modifier: Modifier = Modifier, size: Dp = 132.dp, stroke: Dp = 9.dp, numberSize: Float = 40f) {
    val a = remember(day?.epochDay) { Animatable(0f) }
    LaunchedEffect(day?.epochDay, day?.index) { a.animateTo(1f, tween(G.T_HERO, easing = G.easeOut)) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2 + 3.dp.toPx()
            val box = Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
            val tl = Offset(inset, inset)
            val gap = 7f
            var start = -90f + gap / 2
            for (d in LiDomain.entries) {
                val sweep = 360f * d.weight.toFloat() - gap
                val c = domainColor(d)
                val s = day?.domains?.get(d)
                drawArc(if (s == null) G.surface2 else c.copy(alpha = 0.14f), start, sweep, false, tl, box, style = Stroke(w, cap = StrokeCap.Round))
                if (s != null && s > 0.5) {
                    val f = (s / 100).toFloat().coerceIn(0f, 1f) * a.value
                    // glow under the arc, then the arc itself
                    drawArc(c.copy(alpha = 0.22f), start, sweep * f, false, tl, box, style = Stroke(w * 2.2f, cap = StrokeCap.Round))
                    drawArc(c, start, sweep * f, false, tl, box, style = Stroke(w, cap = StrokeCap.Round))
                }
                start += sweep + gap
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CountUp(day?.index, { it.roundToInt().toString() }, style = T.hero.copy(fontSize = numberSize.sp, lineHeight = numberSize.sp), durationMs = G.T_HERO)
            Text("von 100", style = T.label, color = G.text3)
        }
    }
}

/** Pill with dot and word for the rating (never coloured text). */
@Composable
internal fun RatingPill(text: String, toneColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(G.surface2).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(toneColor, 6.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, style = T.sm, color = G.text1, maxLines = 1)
    }
}

/** Thin bar 0–100 for a part score. */
@Composable
private fun ScoreBar(score: Double, color: Color, modifier: Modifier = Modifier) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(score) { a.animateTo((score / 100).toFloat().coerceIn(0f, 1f), tween(G.T_DRAW, easing = G.easeOut)) }
    Box(modifier.height(4.dp).clip(RoundedCornerShape(2.dp)).background(G.surface3)) {
        Box(Modifier.fillMaxWidth(a.value).height(4.dp).clip(RoundedCornerShape(2.dp)).background(color))
    }
}

private fun leverText(l: de.moritzbelli.gapmin.core.LiLever): String {
    val u = when (l.part) {
        LiPart.STEPS -> " /Tag"
        LiPart.MVPA -> " min/Wo."
        LiPart.RHR -> " bpm"
        LiPart.TST -> " h"
        LiPart.VO2 -> ""
        LiPart.SRI -> ""
    }
    return "${l.part.label} ${Longevity.fmtValue(l.part, l.from)} → ${Longevity.fmtValue(l.part, l.to)}$u"
}

/** Start-screen card: the index of the shown day as ring with the four domains and the biggest lever. Tapping opens the details. */
@Composable
fun LongevityHero(state: LongevityState, epochDay: Long?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val latest = epochDay == null || epochDay >= state.day.epochDay
    val day = if (latest) state.day else state.at(epochDay!!)
    GCard(modifier.fillMaxWidth().pressable(onOpen, haptic = true)) {
        CardHead("Langlebigkeit", if (latest) "28 T" else "28 T bis ${dayLabel(day?.epochDay ?: epochDay!!)}", LI_INFO)
        Row(verticalAlignment = Alignment.CenterVertically) {
            LongevityRing(day, size = 128.dp)
            Spacer(Modifier.width(G.s4))
            Column(Modifier.weight(1f)) {
                RatingPill(day?.label ?: "Zu wenig Daten", tone(day?.index))
                Spacer(Modifier.height(G.s3))
                for (d in LiDomain.entries) {
                    val s = day?.domains?.get(d)
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (s == null) G.surface3 else domainColor(d), 7.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(d.label, style = T.sm, color = G.text2, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(s?.let { Fmt.num(it) } ?: "–", style = T.mdMedium.copy(fontSize = 14.sp), color = if (s == null) G.text3 else G.text1)
                    }
                }
            }
        }
        val prev = if (latest) state.ago(28) else null
        val lever = if (latest) state.levers.firstOrNull() else null
        if (lever != null || (prev?.index != null && day?.index != null)) {
            Spacer(Modifier.height(G.s4))
            Hairline()
            Spacer(Modifier.height(G.s3))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (lever != null) {
                    Column(Modifier.weight(1f)) {
                        Label("GRÖSSTER HEBEL")
                        Text(leverText(lever), style = T.sm, color = G.text1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("+${Fmt.num(lever.gain, 1)}", style = T.mdMedium, color = G.text1)
                } else Spacer(Modifier.weight(1f))
                if (prev?.index != null && day?.index != null) {
                    Spacer(Modifier.width(G.s4))
                    Column(horizontalAlignment = Alignment.End) {
                        Label("VOR 28 T")
                        Text(Fmt.signed(day.index - prev.index, 1), style = T.stat, color = G.text2)
                    }
                }
            }
        }
    }
}

/** Full-screen detail: ring, history, levers and the derivation of every part with the unscored measures of the same topic. */
@Composable
fun LongevityScreen(
    state: LongevityState?,
    onClose: () -> Unit,
    onGoToData: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    val reveal = rememberReveal()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(G.bg).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = G.s4, end = G.s4, bottom = G.s7),
        verticalArrangement = Arrangement.spacedBy(G.s3),
    ) {
        item(key = "head") {
            ScreenHeader("Langlebigkeit", state?.let { "Index · 28 Tage bis ${dayLabel(it.day.epochDay)}" } ?: "Noch keine Daten") {
                Box(Modifier.size(40.dp).clip(CircleShape).background(G.surface2).pressable(onClose, haptic = true), contentAlignment = Alignment.Center) {
                    Icon(GIcons.Close, "Schließen", tint = G.text1, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (state == null) {
            item(key = "empty") {
                GCard(Modifier.fillMaxWidth()) {
                    Text("Für den Index braucht Gapmin mindestens 14 Tage mit Schritten und Ruhepuls.", style = T.md, color = G.text2)
                }
            }
            return@LazyColumn
        }
        val day = state.day
        item(key = "hero") { IndexHero(state, Modifier.reveal(reveal, "hero", 0)) }
        if (state.age == null || state.profile.male == null) {
            item(key = "profile") {
                GCard(Modifier.fillMaxWidth().reveal(reveal, "profile", 1)) {
                    CardHead("Profil fehlt")
                    Text(
                        "Für das Fitness-Perzentil braucht Gapmin Geburtsjahr und Geschlecht. Ohne sie fehlt die Fitness (34 %) im Index." +
                            (state.vo2?.let { " Deine VO2max: ${Fmt.num(it.first, 1)} ml/kg/min." } ?: ""),
                        style = T.md, color = G.text2,
                    )
                    Spacer(Modifier.height(G.s3))
                    PillButton("In Daten eintragen", primary = true, onClick = onGoToData)
                }
            }
        }
        if (state.comparable.size >= 7) item(key = "history") { IndexHistory(state, Modifier.reveal(reveal, "history", 2)) }
        if (state.levers.isNotEmpty()) item(key = "levers") { Levers(state, Modifier.reveal(reveal, "levers", 3)) }
        item(key = "derivation") { Derivation(day, state, Modifier.reveal(reveal, "derivation", 4)) }
        item(key = "method") {
            GCard(Modifier.fillMaxWidth().reveal(reveal, "method", 6)) {
                CardHead("Methode", info = METHOD_INFO)
                Text(
                    "Teilscore = erreichter Anteil der Risikodifferenz der Studienkurve. Index = gewichtetes Mittel der Domänen. " +
                        "Unter 50 % Datenabdeckung gibt es keinen Index.",
                    style = T.sm, color = G.text2,
                )
            }
        }
    }
}

private const val METHOD_INFO =
    "Teilscore s = 100 · (L_max − L(x)) / (L_max − L_min), L = ln HR der Studienkurve (linear zwischen den Stützstellen).\n\n" +
        "Domänengewicht ∝ log-Hazard-Kontrast der stärksten Quelle: Fitness HR 0,47 (Lang 2024), Aktivität HR 0,47 (Paluch 2022), " +
        "Ruhepuls RR 1,45 (Zhang 2016), Schlafregelmäßigkeit HR 0,70 (Windred 2024) → 34 / 34 / 16 / 16 %.\n\n" +
        "Nicht im Index: HRV (keine Normwerte für nächtliche Handgelenk-HRV), Sitzzeit und Ruhe-Aktivitäts-Rhythmus (aus den Gadgetbridge-" +
        "Daten nicht zuverlässig), Stress und Body Battery (nicht validiert). Rauchen, Blutdruck, Blutwerte und Ernährung misst die Uhr nicht.\n\n" +
        "Beobachtungsdaten: Die Kennzahlen sind Risikomarker, keine bewiesenen Ursachen."

@Composable
private fun IndexHero(state: LongevityState, modifier: Modifier) {
    val day = state.day
    GCard(modifier.fillMaxWidth()) {
        CardHead("Index", "Stand ${dayLabel(day.epochDay)}", LI_INFO)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            LongevityRing(day, size = 212.dp, stroke = 13.dp, numberSize = 60f)
        }
        Spacer(Modifier.height(G.s4))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { RatingPill(day.label, tone(day.index)) }
        Spacer(Modifier.height(G.s4))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (d in LiDomain.entries) {
                val s = day.domains[d]
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (s == null) G.surface3 else domainColor(d), 6.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(d.label, style = T.unit, color = G.text2, maxLines = 1)
                    }
                    Text(s?.let { Fmt.num(it) } ?: "–", style = T.xl.copy(fontSize = 22.sp), color = if (s == null) G.text3 else G.text1)
                    Text("${(d.weight * 100).roundToInt()} %", style = T.axis)
                }
            }
        }
        Spacer(Modifier.height(G.s4))
        val d28 = state.ago(28)?.index
        val d90 = state.ago(90)?.index
        StatTable(
            listOf(
                "Δ 28 T" to (if (d28 != null && day.index != null) Fmt.signed(day.index - d28, 1) else "–"),
                "Δ 90 T" to (if (d90 != null && day.index != null) Fmt.signed(day.index - d90, 1) else "–"),
                "Daten" to "${(day.coverage * 100).roundToInt()} %",
                "Exakt" to (day.index?.let { Fmt.num(it, 1) } ?: "–"),
            ),
        )
    }
}

private enum class HistView(val label: String) { INDEX("Index"), DOMAINS("Domänen") }

@Composable
private fun IndexHistory(state: LongevityState, modifier: Modifier) {
    var view by remember { mutableStateOf(HistView.INDEX) }
    val to = state.day.epochDay
    val hist = state.comparable
    var range by remember { mutableIntStateOf(365) }
    val from = maxOf(hist.first().epochDay, to - range)
    val win = hist.filter { it.epochDay >= from }
    GCard(modifier.fillMaxWidth()) {
        CardHead("Verlauf", "${win.size} Tage")
        Segmented(HistView.entries.map { it to it.label }, view, { view = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(G.s2))
        Segmented(listOf(7 to "1 W", 30 to "1 M", 90 to "3 M", 365 to "1 J"), range, { range = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(G.s4))
        val series = when (view) {
            HistView.INDEX -> listOf(
                ChartSeries("Index", win.mapNotNull { d -> d.index?.let { d.epochDay to it } }, G.text1, width = 1.8.dp),
            )
            HistView.DOMAINS -> LiDomain.entries.map { dom ->
                ChartSeries(dom.label, win.mapNotNull { d -> d.domains[dom]?.let { d.epochDay to it } }, domainColor(dom), width = 1.4.dp)
            }
        }
        TimeChart(series, from, to, { Fmt.num(it) }, height = 150.dp, band = if (view == HistView.INDEX) 70.0 to 85.0 else null)
        if (view == HistView.DOMAINS) {
            Spacer(Modifier.height(G.s3))
            ShareLegend(LiDomain.entries.map { Triple(it.label, state.day.domains[it]?.let { s -> Fmt.num(s) } ?: "–", domainColor(it)) })
        } else {
            Spacer(Modifier.height(G.s3))
            val xs = win.mapNotNull { it.index }
            StatTable(
                listOf(
                    "Ø" to Fmt.num(xs.average(), 1),
                    "Min" to Fmt.num(xs.minOrNull(), 1),
                    "Max" to Fmt.num(xs.maxOrNull(), 1),
                    "Band" to "70–85",
                ),
            )
        }
    }
}

@Composable
private fun Levers(state: LongevityState, modifier: Modifier) {
    GCard(modifier.fillMaxWidth()) {
        CardHead(
            "Hebel", "Punkte im Index",
            "Für jede Kennzahl rechnet Gapmin den Index mit dem nächsten Zielwert neu: nächste Stützstelle der Studienkurve " +
                "(Schritte, Intensitätsminuten, Schlafregelmäßigkeit, Schlafdauer), Ruhepuls −5 bpm, VO2max +3,5 ml/kg/min (1 MET, " +
                "11–17 % weniger Sterberisiko je MET, Lang 2024).",
        )
        state.levers.forEachIndexed { i, l ->
            if (i > 0) Hairline(Modifier.padding(vertical = G.s3))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(domainColor(l.part.domain), 7.dp)
                Spacer(Modifier.width(G.s3))
                Text(leverText(l), style = T.md, color = G.text1, modifier = Modifier.weight(1f), maxLines = 2)
                Text("+${Fmt.num(l.gain, 1)}", style = T.lg, color = G.text1)
            }
        }
    }
}

private fun partInfo(p: LiPart): String = when (p) {
    LiPart.VO2 ->
        "Perzentil für Alter und Geschlecht nach HUNT 3 (Loe 2013: 54,4 ± 8,4 bzw. 43,0 ± 7,7 ml/kg/min mit 25 Jahren, −3,5 je Jahrzehnt). " +
            "Bewertet über die Risikostufen nach Mandsager 2018 (HR gegen Elite: niedrig 5,04, unterdurchschnittlich 2,59, " +
            "überdurchschnittlich 1,84, hoch 1,29). Quelle: Garmin-Wert ≤ 60 Tage, sonst Gapmin-Schätzung aus den Läufen."
    LiPart.STEPS ->
        "Ø Schritte der letzten 28 vollständigen Tage mit ≥ 10 h Tragezeit. Kurve nach Ding 2025 (Lancet Public Health): gegenüber " +
            "2 000 Schritten HR 0,77 bei 3 000, 0,57 bei 5 000, 0,53 bei 7 000, 0,52 bei 10 000, 0,45 bei 12 000."
    LiPart.MVPA ->
        "Intensitätsminuten pro Woche (moderat + 2 × intensiv, wie die WHO-Äquivalenz). Kurve nach Arem 2015 (661 137 Personen): HR 0,80 " +
            "unter 150 min, 0,69 bei 1–2 ×, 0,63 bei 2–3 ×, 0,61 bei 3–5 × des Minimums, danach Plateau."
    LiPart.RHR ->
        "Median des Garmin-Ruhepulses über 28 Tage. Linear nach Zhang 2016 (CMAJ, 1,25 Mio.): RR 1,09 je 10 bpm ab 45 bpm; 45 bpm = 100, " +
            "90 bpm = 0. Der Handgelenkswert liegt meist unter dem klinisch gemessenen, die Bewertung fällt daher eher günstig aus."
    LiPart.SRI ->
        "Mittel des Sleep Regularity Index (je Nacht über 7 Tage). Quintile nach Windred 2024 (60 977 Personen): Median 65,1 / 75,6 / " +
            "81,0 / 85,2 / 89,8 mit HR 1 / 0,80 / 0,75 / 0,72 / 0,70. Regelmäßigkeit sagte die Sterblichkeit besser vorher als die Dauer."
    LiPart.TST ->
        "Ø Gesamtschlafzeit der Nächte in 28 Tagen. Quintile der gemessenen Dauer nach Windred 2024: 5,5 h → HR 1, 6,3–6,8 h → 0,82, " +
            "7,3–7,9 h → 0,76. Über 9 h sinkt die Bewertung bis 11 h auf 0 (Designentscheidung, Daten aus Selbstauskünften)."
}

@Composable
private fun Derivation(day: LiDay, state: LongevityState, modifier: Modifier) {
    GCard(modifier.fillMaxWidth()) {
        CardHead("Herleitung", "Wert · Teilscore")
        val extras = extraRows(state)
        LiDomain.entries.forEachIndexed { i, d ->
            if (i > 0) Spacer(Modifier.height(G.s5))
            val s = day.domains[d]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(domainColor(d), 8.dp)
                Spacer(Modifier.width(G.s2))
                Text(d.label, style = T.mdMedium, modifier = Modifier.weight(1f))
                Text("${(d.weight * 100).roundToInt()} % · ", style = T.stat, color = G.text3)
                Text(s?.let { Fmt.num(it) } ?: "–", style = T.mdMedium, color = if (s == null) G.text3 else G.text1)
            }
            Spacer(Modifier.height(G.s2))
            for (p in LiPart.of(d)) PartRow(p, day.values[p], state)
            // measures of the same topic that are not scored: same row, no score bar
            val more = extras.filter { it.domain == d }
            if (more.isNotEmpty()) {
                Hairline(Modifier.padding(vertical = G.s2))
                Text("Zusätzlich · nicht im Index", style = T.stat, color = G.text3)
                more.forEach { ExtraRow(it) }
            }
        }
    }
}

@Composable
private fun ExtraRow(x: LiExtra) {
    var open by remember(x.label) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(x.label, style = T.sm, color = G.text1, maxLines = 1)
                if (x.meta.isNotEmpty()) Text(x.meta, style = T.stat, color = G.text3, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            ValueUnit(x.value, x.unit, T.lg.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Light))
            InfoButton(open, { open = !open })
        }
        InfoPanel(open, x.info)
    }
}

@Composable
private fun PartRow(p: LiPart, v: LiValue?, state: LongevityState) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.label, style = T.sm, color = G.text1, maxLines = 1)
                Text(partMeta(p, v, state), style = T.stat, color = G.text3, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                ValueUnit(v?.let { Longevity.fmtValue(p, it.value) } ?: "–", if (v == null) "" else p.unit, T.lg.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Light))
            }
            InfoButton(open, { open = !open })
        }
        if (v != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScoreBar(v.score, domainColor(p.domain), Modifier.weight(1f))
                Spacer(Modifier.width(G.s3))
                Text(Fmt.num(v.score), style = T.stat, color = G.text2, modifier = Modifier.width(28.dp), maxLines = 1)
            }
        }
        InfoPanel(open, partInfo(p))
    }
}

private fun partMeta(p: LiPart, v: LiValue?, state: LongevityState): String {
    if (v == null) return when (p) {
        LiPart.VO2 -> if (state.vo2 != null) "Alter oder Geschlecht fehlt" else "keine Schätzung (mind. 3 Läufe in 90 Tagen)"
        LiPart.MVPA -> "keine Intensitätsminuten"
        LiPart.SRI -> "zu wenige Nächte"
        LiPart.TST -> "weniger als 10 Nächte"
        else -> "weniger als 14 Tage"
    }
    return when (p) {
        LiPart.VO2 -> {
            val pct = state.extras.vo2Percentile
            listOfNotNull(pct?.let { "P${Fmt.num(it)} · ${Longevity.vo2Group(it)}" }, v.detail).joinToString(" · ")
        }
        LiPart.SRI -> "${v.n} Werte"
        LiPart.TST -> "${v.n} Nächte"
        else -> "${v.n} Tage"
    }
}

/** One of the nine measures that are not part of the index; it sits under the domain it belongs to. */
private data class LiExtra(val domain: LiDomain, val label: String, val value: String, val unit: String, val meta: String, val info: String)

private fun extraRows(state: LongevityState): List<LiExtra> {
    val e = state.extras
    val male = state.profile.male
    return listOfNotNull(
        e.fitnessAge?.let {
            LiExtra(
                LiDomain.FITNESS,
                "Fitnessalter", if (it <= 20.0) "≤ 20" else Fmt.num(it), "Jahre",
                state.age?.let { a -> "Alter $a · ${Fmt.signed(it - a)} Jahre" } ?: "nach HUNT 3",
                "Alter, in dem das Mittel der HUNT-Studie deiner VO2max entspricht: 25 + (${if (male == false) "43,0" else "54,4"} − VO2max) / 0,35. " +
                    "Konzept der NTNU, auch Grundlage des Garmin-Fitnessalters.",
            )
        },
        e.peak30?.let {
            LiExtra(
                LiDomain.ACTIVITY,
                "Peak-30-Kadenz", Fmt.num(it), "Schr./min", "Ø ${e.cadenceDays} Tage",
                "Mittel der 30 schrittstärksten Minuten eines Tages. In der UK Biobank über die Schrittzahl hinaus mit niedrigerem Risiko " +
                    "verbunden (del Pozo Cruz 2022). Gadgetbridge fasst teils mehrere Minuten zusammen; Gapmin verteilt die Schritte gleichmäßig, " +
                    "der Wert fällt daher eher zu niedrig aus.",
            )
        },
        e.briskMin?.let {
            LiExtra(
                LiDomain.ACTIVITY,
                "Zügige Minuten", Fmt.num(it), "min/Tag", "≥ 100 Schritte/min",
                "Minuten mit mindestens 100 Schritten pro Minute, das entspricht moderater Intensität (CADENCE-Adults, Tudor-Locke 2018/2019).",
            )
        },
        if (e.stepDays > 0) LiExtra(
            LiDomain.ACTIVITY,
            "Aktive Tage", "${e.activeDays}", "von ${e.stepDays}", "≥ 7 000 Schritte",
            "Tage mit mindestens 7 000 Schritten in den letzten 28 Tagen. Dort flacht die Risikokurve nach Ding 2025 ab.",
        ) else null,
        e.rhrDelta?.let {
            LiExtra(
                LiDomain.HEART,
                "Ruhepuls-Verlauf", Fmt.signed(it, 1), "bpm", e.rhrDeltaRef ?: "",
                "Median der letzten 28 Tage gegen denselben Zeitraum ${e.rhrDeltaRef}. Ein dauerhafter Anstieg ging in der HUNT-Studie mit " +
                    "höherem Risiko einher (Nauman 2011).",
            )
        },
        e.hrDip?.let {
            LiExtra(
                LiDomain.SLEEP,
                "Nächtlicher Pulsabfall", Fmt.num(it * 100), "%", e.nonDipShare?.let { s -> "${Fmt.num(s * 100)} % der Nächte < 10 %" } ?: "",
                "1 − Schlaf-HF / Tages-HF. Unter 10 % gilt als „non-dipping“ und war in einer klinischen Kohorte mit höherer Sterblichkeit " +
                    "verbunden (Ben-Dov 2007). Nur Einordnung, nicht im Index.",
            )
        },
        e.hrv?.let {
            LiExtra(
                LiDomain.HEART,
                "HRV (Nacht)", Fmt.num(it), "ms", "geom. Ø ${e.hrvNights} Nächte",
                "Nicht im Index: Die Mortalitätsdaten stammen aus kurzen EKG-Messungen, für die nächtliche Handgelenk-HRV gibt es keine " +
                    "validierten Normwerte (Jarczok 2022). Steuerung gegen die eigene Baseline unter Trends.",
            )
        },
    )
}
