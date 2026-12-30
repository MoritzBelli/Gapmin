package de.moritzbelli.gapmin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.moritzbelli.gapmin.core.DayLabel
import de.moritzbelli.gapmin.core.DaySeries
import de.moritzbelli.gapmin.core.Fmt
import de.moritzbelli.gapmin.core.HealthDay
import de.moritzbelli.gapmin.core.Insights
import de.moritzbelli.gapmin.core.RunSummary
import de.moritzbelli.gapmin.core.SleepNight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import kotlin.math.abs
import kotlin.math.exp

private const val DIAL_INFO =
    "Zusammenfassung des Tages als 24-Stunden-Kreis, Mitternacht oben, im Uhrzeigersinn. Von außen nach innen: Puls (10-Minuten-Mittel, " +
        "Balkenlänge zwischen Tagesminimum und -maximum), Stress (Balkenlänge 0–100, Farbe nach Garmin-Kategorie), Body Battery (Linie, 0–100) " +
        "und Schritte (pro 10 Minuten, gemessen am aktivsten Abschnitt des Tages). Heute markiert ein Zeiger die aktuelle Uhrzeit.\n\n" +
        "Antippen zeigt die Werte zu dieser Uhrzeit unter dem Kreis, kurz halten und ziehen fährt den Tag ab, Antippen der Mitte setzt zurück. " +
        "Schritte zählen dabei vom Tagesbeginn bis zur gewählten Uhrzeit. Die Einzeldiagramme darunter folgen derselben Uhrzeit.\n\n" +
        "Stress und Body Battery sind proprietäre Firstbeat-Algorithmen ohne unabhängige Validierung: gut für Verläufe einer Person, " +
        "nicht für Vergleiche zwischen Personen. Quellen und Schwellen: docs/research/gesundheit.md. Kein Medizinprodukt."

private const val FORM_INFO =
    "Kurze Einordnung aus vier Werten, ohne sie zu einem Score zu verrechnen. Jeder Wert ist unauffällig, auffällig oder deutlich auffällig; " +
        "zwei deutliche Auffälligkeiten ergeben „Erholung priorisieren“, eine deutliche oder zwei leichte „Etwas angeschlagen“.\n\n" +
        "HRV: 7-Tage-Mittel von ln RMSSD gegen den kleinsten relevanten Unterschied (Baseline ± 0,5 SD der 60 Tage davor). " +
        "Darunter spricht für unvollständige Erholung, darüber ist leicht auffällig (Plews 2012/2013; Vesterinen 2016; Javaloyes 2019).\n\n" +
        "Schlaf: Gapmin-Schlafscore der Nacht, ab 80 gut, unter 60 schwach (docs/research/schlaf-score.md).\n\n" +
        "Belastung: Verhältnis akuter zu chronischer Trainingslast (EWMA 7/28 Tage, Banister-TRIMP). 0,8–1,3 gilt als günstig, " +
        "über 1,3 als erhöht, über 1,5 als sprunghaft (Gabbett 2016; Williams 2017). Die Aussagekraft für Verletzungen ist umstritten (Impellizzeri 2020).\n\n" +
        "Ruhepuls: gegen den Median der 28 Tage davor; 5 Schläge darüber sind auffällig (Buchheit 2014). Kein Medizinprodukt."

private fun localDate(ts: Long): String = Instant.ofEpochSecond(ts).atZone(ZoneId.systemDefault()).toLocalDate().toString()

/** Rolling 7-day sum of weighted intensity minutes, keyed by epoch day. */
internal fun weekIntensity(days: List<HealthDay>): Map<Long, Double> {
    val im = days.associate { it.epochDay to it.imWeighted }
    return days.associate { x -> x.epochDay to (0L..6L).sumOf { im[x.epochDay - it] ?: 0.0 } }
}

/**
 * Start screen: the day at a glance. A 24-hour chronogram as summary, a short readiness summary, the single 24-hour charts
 * (heart rate, stress, Body Battery, steps) that share the dial's cursor, last night's sleep and the day's runs.
 * Long-term figures live in Trends. The day strip walks back through earlier days.
 */
@Composable
fun TodayScreen(
    days: List<HealthDay>,
    nights: List<SleepNight>,
    runs: List<RunSummary>,
    insights: Insights,
    selected: Int,
    onSelect: (Int) -> Unit,
    loadDay: (String, (DaySeries) -> Unit) -> Unit,
    listState: LazyListState,
    bottomPadding: Dp,
    onOpenSleep: () -> Unit,
    onOpenRun: (RunSummary) -> Unit,
    onOpenTraining: () -> Unit,
    onOpenTrends: () -> Unit,
    onGoToData: () -> Unit,
    dataVersion: Int = 0,
    onOpenLongevity: () -> Unit = {},
    label: DayLabel = DayLabel(),
    onLabel: (String, DayLabel) -> Unit = { _, _ -> },
) {
    val d = days.getOrNull(selected)
    // the night that ended on the shown day; for the newest day fall back to the latest recorded night
    val night = remember(nights, d, selected) {
        nights.firstOrNull { it.night == d?.date } ?: if (selected == 0) nights.firstOrNull() else null
    }
    val date = d?.date ?: night?.night
    val dayRuns = remember(runs, date) { if (date == null) emptyList() else runs.filter { localDate(it.startTs) == date } }
    val reveal = rememberReveal()
    // intraday samples of the shown day, binned once for the dial and the single charts
    var series by remember(date) { mutableStateOf<DaySeries?>(null) }
    // nach einem Import neu laden; die alte Kurve bleibt stehen, bis die neue da ist
    LaunchedEffect(date, dataVersion) { if (date != null && d != null) loadDay(date) { series = it } }
    val start = remember(date) { date?.let { LocalDate.parse(it).atStartOfDay(ZoneId.systemDefault()).toEpochSecond() } ?: 0L }
    val bins = remember(series, start) { DayBins(series, start) }
    // reading cursor in minutes after midnight, shared by the dial and all charts of the day
    var cursor by remember(date) { mutableStateOf<Float?>(null) }
    val nowMin = if (date != null && LocalDate.parse(date) == LocalDate.now()) bins.minuteOf(System.currentTimeMillis() / 1000) else null

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = G.s4, end = G.s4, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(G.s3),
    ) {
        if (date == null) {
            item(key = "head") { ScreenHeader("Heute", "Noch keine Daten") }
            item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = G.s8), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Noch keine Tagesdaten.", style = T.md, color = G.text2)
                    Spacer(Modifier.height(G.s4))
                    PillButton("Zu Daten", primary = true, onClick = onGoToData)
                }
            }
            return@LazyColumn
        }
        val ld = LocalDate.parse(date)
        val today = ld == LocalDate.now()
        item(key = "head") {
            val title = when (ld) {
                LocalDate.now() -> "Heute"
                LocalDate.now().minusDays(1) -> "Gestern"
                else -> Fmt.dayShort(date)
            }
            // the meta line adds to the title instead of repeating it
            val kw = "KW ${ld.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
            val wd = ld.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.GERMAN)
            ScreenHeader(title, if (title == "Heute" || title == "Gestern") "${Fmt.dayLong(date)} · $kw" else "$wd · $kw")
        }
        if (days.isNotEmpty()) {
            item(key = "strip") {
                DayStrip(
                    days, selected, onSelect,
                    key = { it.date },
                    level = { x -> x.bbMax?.let { (it / 100).toFloat() } },
                    color = G.battery,
                    dayOfMonth = { LocalDate.parse(it.date).dayOfMonth },
                    weekday = { Fmt.weekdayLetter(it.date) },
                )
            }
        }
        // the longevity index is the central element: 28-day level up to the shown day (docs/research/langlebigkeit.md)
        insights.longevity?.let { li ->
            item(key = "longevity") {
                LongevityHero(li, d?.epochDay ?: LocalDate.parse(date).toEpochDay(), onOpenLongevity, Modifier.reveal(reveal, "longevity", 0))
            }
        }
        if (d != null) {
            // the day's lanes come first (one chart, one time axis), then the day form (verdict + four figures), then the numbers
            item(key = "lanes-$date") {
                LanesCard(d, bins, today, cursor, { cursor = it }, nowMin, Modifier.reveal(reveal, "lanes", 0))
            }
            item(key = "form") { DayForm(d, days, night, insights, onOpenTrends, onOpenTraining, onOpenSleep, Modifier.reveal(reveal, "form", 1)) }
            item(key = "values-$date") { DayValuesCard(d, Modifier.reveal(reveal, "values", 2)) }
        }
        if (night != null) {
            item(key = "sleep") { SleepToday(night, sameDay = night.night == date, onClick = onOpenSleep, modifier = Modifier.reveal(reveal, "sleep", 7)) }
        }
        itemsIndexed(dayRuns, key = { _, r -> "run-${r.id}" }) { i, run ->
            TodayRun(run, onClick = { onOpenRun(run) }, modifier = Modifier.reveal(reveal, "run-${run.id}", 8 + i))
        }
        // markers of the shown day come last: tick off what the watch cannot see
        item(key = "labels-$date") { DayLabelsCard(label, { onLabel(date, it) }) }
    }
}

private enum class DayView { LANES, DIAL }

/**
 * v3 "Tagesspuren": all channels of the day on one 24-hour axis, one cursor. The 24-hour dial stays as the second view
 * of the same data (switch in the head).
 */
@Composable
private fun LanesCard(
    d: HealthDay,
    b: DayBins,
    today: Boolean,
    cursor: Float?,
    onCursor: (Float?) -> Unit,
    nowMin: Float?,
    modifier: Modifier,
) {
    var view by rememberSaveable { mutableStateOf(DayView.LANES) }
    var info by remember { mutableStateOf(false) }
    GCard(modifier, padding = G.s4) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("TAGESSPUREN", style = T.label, color = G.text2, modifier = Modifier.weight(1f))
            Segmented(listOf(DayView.LANES to "Spuren", DayView.DIAL to "Kreis"), view, { view = it }, Modifier.width(148.dp))
            InfoButton(info, { info = !info })
        }
        InfoPanel(info, if (view == DayView.DIAL) DIAL_INFO else LANES_INFO)
        Spacer(Modifier.height(G.s3))
        if (view == DayView.LANES) {
            val live = cursor == null && nowMin != null
            Text(
                lanesReadout(d, b, cursor ?: nowMin, live), style = T.stat, color = if (cursor != null) G.text1 else G.text2,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(G.s3))
            DayLanes(b, d.restingHr, cursor, onCursor, nowMin)
        } else {
            DayDial(d.date, b, today, cursor, onCursor)
            Spacer(Modifier.height(G.s3))
            DialReadout(b, cursor ?: nowMin, live = cursor == null && nowMin != null)
        }
    }
}

private const val LANES_INFO =
    "Alle Kanäle des Tages auf einer 24-Stunden-Achse: Schlaf der Nacht (Tief, Leicht, REM), Puls (Linie = 10-Minuten-Mittel, " +
        "heller Streifen = Minimum bis Maximum), Stress (0–100, gepunktet 25/50/75 = Garmin-Kategorien), Body Battery (0–100, " +
        "Lücken bleiben Lücken) und Schritte pro Stunde. Jede Spur hat ihre eigene Skala, rechts oben steht ihr Bereich.\n\n" +
        "Antippen oder Ziehen liest eine Uhrzeit ab, die Werte stehen in der Zeile darüber; erneutes Antippen setzt zurück. " +
        "Der gelbe Strich ist jetzt. „Kreis“ zeigt dieselben Daten als 24-Stunden-Ring."

private fun nearestBb(b: DayBins, t: Long, maxGap: Long): Double? =
    b.bb.filter { abs(it.ts - t) <= maxGap }.minByOrNull { abs(it.ts - t) }?.value

/** Values at the cursor (today without cursor: now). Without either the cells stay empty. */
@Composable
private fun DialReadout(b: DayBins, min: Float?, live: Boolean) {
    val m = min?.coerceIn(0f, 1439f)
    val t = m?.let { b.tsAt(it) }
    Column(Modifier.fillMaxWidth().padding(horizontal = G.s2, vertical = G.s1)) {
        Text(
            when {
                t == null -> "--:--"
                live -> "JETZT · ${Fmt.time(t)}"
                else -> Fmt.time(t)
            },
            style = T.label, color = if (t == null) G.text3 else G.text1,
        )
        Spacer(Modifier.height(G.s2))
        ShareLegend(
            listOf(
                Triple("Puls", m?.let { b.at(b.hr, it) }?.let { "${Fmt.num(it)} bpm" } ?: "–", G.heart),
                Triple("Stress", m?.let { b.at(b.stress, it) }?.let { Fmt.num(it) } ?: "–", G.stress),
                Triple("Batterie", t?.let { nearestBb(b, it, 30 * 60) }?.let { Fmt.num(it) } ?: "–", G.battery),
                Triple("Schritte", m?.let { if (b.hasSteps) Fmt.num(b.stepsUntil(it)) else null } ?: "–", G.activity),
            ),
        )
    }
}

private enum class Level { OK, WARN, BAD }

private class FormPart(val label: String, val value: String, val level: Level?, val issue: String?, val onClick: () -> Unit, val short: String? = null)

/** Median resting HR of the 28 days before the shown day, if at least 7 are known. */
private fun rhrBaseline(days: List<HealthDay>, epochDay: Long): Double? {
    val xs = days.filter { it.epochDay in (epochDay - 28) until epochDay }.mapNotNull { it.restingHr }.sorted()
    if (xs.size < 7) return null
    return if (xs.size % 2 == 1) xs[xs.size / 2] else (xs[xs.size / 2 - 1] + xs[xs.size / 2]) / 2
}

/**
 * Short readiness summary of the day: a verdict and one line from HRV, sleep, load and resting HR, each tappable.
 * Deliberately rule-based and transparent (FORM_INFO), not a score.
 */
@Composable
private fun DayForm(
    d: HealthDay,
    days: List<HealthDay>,
    night: SleepNight?,
    insights: Insights,
    onTrends: () -> Unit,
    onLoad: () -> Unit,
    onSleep: () -> Unit,
    modifier: Modifier,
) {
    val parts = remember(d, days, night, insights) {
        val hrv = insights.hrv.firstOrNull { it.date == d.date }
        val acwr = insights.training?.day(d.epochDay)?.acwr
        val base = rhrBaseline(days, d.epochDay)
        val rhr = d.restingHr
        val diff = if (rhr != null && base != null) rhr - base else null
        listOf(
            FormPart(
                "HRV", hrv?.roll7?.let { "${Fmt.num(exp(it))} ms" } ?: "–",
                when (hrv?.status) { -1 -> Level.BAD; 1 -> Level.WARN; 0 -> Level.OK; else -> null },
                when (hrv?.status) { -1 -> "HRV unter Normal"; 1 -> "HRV über Normal"; else -> null },
                onTrends,
                when (hrv?.status) { -1 -> "Niedrig"; 1 -> "Hoch"; 0 -> "Normal"; else -> null },
            ),
            FormPart(
                "Schlaf", night?.score?.toString() ?: "–",
                night?.score?.let { if (it >= 80) Level.OK else if (it >= 60) Level.WARN else Level.BAD },
                night?.score?.let { if (it < 60) "schwacher Schlaf" else if (it < 80) "mäßiger Schlaf" else null },
                onSleep,
                night?.score?.let { if (it < 60) "Schwach" else if (it < 80) "Mäßig" else "Gut" },
            ),
            FormPart(
                "Last", acwr?.let { Fmt.num(it, 2) } ?: "–",
                acwr?.let { if (it > 1.5) Level.BAD else if (it > 1.3) Level.WARN else Level.OK },
                acwr?.let { if (it > 1.5) "sprunghafte Belastung" else if (it > 1.3) "erhöhte Belastung" else null },
                onLoad,
                acwr?.let { if (it > 1.5) "Sprunghaft" else if (it > 1.3) "Erhöht" else "Günstig" },
            ),
            FormPart(
                "Ruhepuls", rhr?.let { "${Fmt.num(it)} bpm" } ?: "–",
                diff?.let { if (it >= 5) Level.WARN else Level.OK },
                diff?.takeIf { it >= 5 }?.let { "Ruhepuls +${Fmt.num(it)}" },
                onTrends,
                diff?.let { if (it >= 5) "+${Fmt.num(it)} bpm" else "Normal" },
            ),
        )
    }
    val known = parts.count { it.level != null }
    val bad = parts.count { it.level == Level.BAD }
    val warn = parts.count { it.level == Level.WARN }
    val (verdict, status) = when {
        known < 2 -> "Noch zu wenig Daten" to null
        bad >= 2 -> "Erholung priorisieren" to Status.BAD
        bad == 1 || warn >= 2 -> "Etwas angeschlagen" to Status.CAUTION
        warn == 1 -> "Solide" to Status.GOOD
        else -> "Gut erholt" to Status.GOOD
    }
    val issues = parts.mapNotNull { it.issue }
    val line = when {
        known < 2 -> "Braucht einige Nächte mit HRV, Schlaf und Ruhepuls."
        issues.isEmpty() -> "Alle Werte im üblichen Bereich."
        else -> issues.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
    }
    var info by remember { mutableStateOf(false) }
    GCard(modifier, padding = G.s4) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("TAGESFORM", style = T.label, color = G.text2, modifier = Modifier.weight(1f))
            status?.let { StatusPill(statusText(it), it) }
            InfoButton(info, { info = !info })
        }
        InfoPanel(info, FORM_INFO, Modifier.padding(bottom = G.s2))
        Spacer(Modifier.height(G.s1))
        // the verdict stays white; the assessment is the pill next to it (DESIGN.md v3, colour role 3)
        Text(verdict, style = T.lg.copy(fontSize = 24.sp))
        Spacer(Modifier.height(4.dp))
        Text(line, style = T.sm, color = G.text2)
        Spacer(Modifier.height(G.s3))
        Column(verticalArrangement = Arrangement.spacedBy(G.s2)) {
            for (row in parts.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(G.s2)) {
                    for (p in row) FormTile(p, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun FormTile(p: FormPart, modifier: Modifier) {
    val st = when (p.level) { Level.OK -> Status.GOOD; Level.WARN -> Status.CAUTION; Level.BAD -> Status.BAD; null -> null }
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(G.surface2)
            .pressable(p.onClick, haptic = true)
            .heightIn(min = 92.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(p.label, style = T.name)
        Text(p.value, style = T.xl.copy(fontSize = 28.sp, lineHeight = 30.sp), maxLines = 1)
        if (st != null && p.short != null) StatusPill(p.short, st)
    }
}

@Composable
private fun SleepToday(n: SleepNight, sameDay: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val color = G.sleepColor
    GCard(modifier.pressable(onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreRing(n.score, color, Modifier.size(84.dp), fontSize = 28.sp)
            Spacer(Modifier.width(G.s4))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(if (sameDay) "Schlaf" else "Letzte Nacht · ${Fmt.dayShort(n.night)}")
                Text(n.label, style = T.lg.copy(fontSize = 21.sp))
                Text("${Fmt.time(n.onsetTs)} – ${Fmt.time(n.wakeTs)} · ${Fmt.hm(n.tstMin)} h", style = T.stat, color = G.text2)
            }
            Icon(GIcons.Next, null, tint = G.text3, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(G.s4))
        if (n.hypnogram.isNotEmpty()) {
            Hypnogram(n, Modifier.fillMaxWidth().height(84.dp))
            Spacer(Modifier.height(G.s3))
        }
        ShareBar(
            listOf(n.deepMin to G.stageDeep, n.lightMin to G.stageLight, n.remMin to G.stageRem, n.unstagedMin to G.hairlineStrong, n.wasoMin to G.stageAwake),
            height = 6.dp,
        )
        Spacer(Modifier.height(G.s2))
        ShareLegend(
            listOf(
                Triple("Tief", Fmt.hm(n.deepMin), G.stageDeep),
                Triple("Leicht", Fmt.hm(n.lightMin), G.stageLight),
                Triple("REM", Fmt.hm(n.remMin), G.stageRem),
                // like Garmin: awake time between falling asleep and the last waking (WASO)
                Triple("Wach", Fmt.hm(n.wasoMin), G.stageAwake),
            ),
        )
    }
}

@Composable
private fun TodayRun(run: RunSummary, onClick: () -> Unit, modifier: Modifier) {
    val color = G.typeColor(run.type)
    GCard(modifier.pressable(onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("${run.type.label} · ${Fmt.time(run.startTs)}", Modifier.weight(1f))
            TypeTag(run.type.label, color)
        }
        Spacer(Modifier.height(G.s3))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ValueUnit(Fmt.km(run.distanceM), "km", T.xxl)
                Spacer(Modifier.height(G.s3))
                Row(Modifier.fillMaxWidth()) {
                    StatCell("Zeit", Fmt.duration(run.durationS), "", Modifier.weight(1.25f), T.sm.copy(color = G.text1))
                    StatCell(run.paceLabel(), run.paceValue(), "", Modifier.weight(1f), T.sm.copy(color = G.text1))
                    StatCell("HF", run.avgHr?.toString() ?: "–", "", Modifier.weight(0.7f), T.sm.copy(color = G.text1))
                }
            }
            Spacer(Modifier.width(G.s4))
            RouteShape(run.preview, color, Modifier.size(88.dp), strokeWidth = 1.5.dp, paddingFraction = 0.1f)
        }
    }
}

private fun statusText(s: Status) = when (s) {
    Status.GOOD -> "Erholt"
    Status.CAUTION -> "Beobachten"
    Status.SERIOUS -> "Erhöht"
    Status.BAD -> "Belastet"
}
