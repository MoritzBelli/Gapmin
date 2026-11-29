package de.moritzbelli.gapmin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.moritzbelli.gapmin.core.DaySeries
import de.moritzbelli.gapmin.core.Fmt
import de.moritzbelli.gapmin.core.HealthDay
import de.moritzbelli.gapmin.core.Insights
import de.moritzbelli.gapmin.core.RunSummary
import de.moritzbelli.gapmin.core.SleepNight
import de.moritzbelli.gapmin.core.Training
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import kotlin.math.exp

private const val DIAL_INFO =
    "Zusammenfassung des Tages als 24-Stunden-Kreis, Mitternacht oben, im Uhrzeigersinn. Von außen nach innen: Puls (10-Minuten-Mittel, " +
        "Balkenlänge zwischen Tagesminimum und -maximum), Stress (Balkenlänge 0–100, Farbe nach Garmin-Kategorie), Body Battery (Linie, 0–100) " +
        "und Schritte (pro 10 Minuten, gemessen am aktivsten Abschnitt des Tages). Heute markiert ein Zeiger die aktuelle Uhrzeit.\n\n" +
        "Antippen eines Rings zeigt die Werte zu dieser Uhrzeit, lange drücken und ziehen fährt den Tag ab, Antippen der Mitte setzt zurück. " +
        "Die Einzeldiagramme darunter folgen derselben Uhrzeit.\n\n" +
        "Stress und Body Battery sind proprietäre Firstbeat-Algorithmen ohne unabhängige Validierung: gut für Verläufe einer Person, " +
        "nicht für Vergleiche zwischen Personen. Quellen und Schwellen: docs/research/gesundheit.md. Kein Medizinprodukt."

private const val SIGNAL_INFO =
    "Drei Signale, bewusst nicht zu einem Score verrechnet:\n\n" +
        "HRV: 7-Tage-Mittel von ln RMSSD gegen den kleinsten relevanten Unterschied (Baseline ± 0,5 SD der 60 Tage davor). " +
        "Darunter spricht für unvollständige Erholung (Plews 2012/2013; Vesterinen 2016; Javaloyes 2019).\n\n" +
        "Belastung: Verhältnis akuter zu chronischer Trainingslast (EWMA 7/28 Tage, Banister-TRIMP). 0,8–1,3 gilt als günstiger Bereich, " +
        "über 1,5 als sprunghafte Steigerung (Gabbett 2016; Williams 2017). Die Aussagekraft für Verletzungen ist umstritten (Impellizzeri 2020).\n\n" +
        "Schlaf: Gapmin-Schlafscore der Nacht (docs/research/schlaf-score.md)."

private fun localDate(ts: Long): String = Instant.ofEpochSecond(ts).atZone(ZoneId.systemDefault()).toLocalDate().toString()

/** Rolling 7-day sum of weighted intensity minutes, keyed by epoch day. */
internal fun weekIntensity(days: List<HealthDay>): Map<Long, Double> {
    val im = days.associate { it.epochDay to it.imWeighted }
    return days.associate { x -> x.epochDay to (0L..6L).sumOf { im[x.epochDay - it] ?: 0.0 } }
}

/**
 * Start screen: the day at a glance. A 24-hour chronogram as summary, three recovery/load signals, the single 24-hour charts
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
    LaunchedEffect(date) { if (date != null && d != null) loadDay(date) { series = it } }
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
            ScreenHeader(title, "${Fmt.dayLong(date)} · KW ${ld.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}")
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
        if (d != null) {
            item(key = "dial-$date") { DialCard(d, bins, today, cursor, { cursor = it }, nowMin, Modifier.reveal(reveal, "dial", 0)) }
            item(key = "signals") { Signals(d, night, insights, onOpenTrends, onOpenTraining, onOpenSleep, Modifier.reveal(reveal, "signals", 1)) }
            item(key = "charts-head") {
                Text("EINZELWERTE · 24 H", style = T.label, color = G.text2, modifier = Modifier.padding(start = G.s1, top = G.s2))
            }
            item(key = "charts-$date") { Column { DayCharts(d, bins, cursor, { cursor = it }, nowMin, reveal, 2) } }
        }
        if (night != null) {
            item(key = "sleep") { SleepToday(night, sameDay = night.night == date, onClick = onOpenSleep, modifier = Modifier.reveal(reveal, "sleep", 7)) }
        }
        itemsIndexed(dayRuns, key = { _, r -> "run-${r.id}" }) { i, run ->
            TodayRun(run, onClick = { onOpenRun(run) }, modifier = Modifier.reveal(reveal, "run-${run.id}", 8 + i))
        }
    }
}

@Composable
private fun DialCard(
    d: HealthDay,
    b: DayBins,
    today: Boolean,
    cursor: Float?,
    onCursor: (Float?) -> Unit,
    nowMin: Float?,
    modifier: Modifier,
) {
    GCard(modifier, padding = G.s3) {
        Column(Modifier.padding(horizontal = G.s1, vertical = G.s1)) { CardHead("Tagesverlauf", "24 h", info = DIAL_INFO) }
        DayDial(d.date, b, today, cursor, onCursor)
        Spacer(Modifier.height(G.s3))
        val steps = d.steps ?: b.stepsUntil(1440f).takeIf { it > 0 }
        ShareLegend(
            listOf(
                Triple("Puls", if (d.hrMin != null && d.hrMax != null) "${Fmt.num(d.hrMin)}–${Fmt.num(d.hrMax)}" else "–", G.heart),
                Triple("Stress", d.stressAvg?.let { "Ø ${Fmt.num(it)}" } ?: "–", G.stressMed),
                Triple("Batterie", if (d.bbCharged != null) "+${Fmt.num(d.bbCharged)} / −${Fmt.num(d.bbDrained)}" else "–", G.battery),
                Triple("Schritte", steps?.let { Fmt.num(it) } ?: "–", G.activity),
            ),
            Modifier.padding(horizontal = G.s2, vertical = G.s1),
        )
    }
}

/** HRV guidance, training load balance and sleep: three independent signals for the day. */
@Composable
private fun Signals(
    d: HealthDay,
    night: SleepNight?,
    insights: Insights,
    onHrv: () -> Unit,
    onLoad: () -> Unit,
    onSleep: () -> Unit,
    modifier: Modifier,
) {
    val hrv = insights.hrv.firstOrNull { it.date == d.date }
    val load = insights.training?.day(d.epochDay)
    val acwr = load?.acwr
    var info by remember { mutableStateOf(false) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = G.s1), verticalAlignment = Alignment.CenterVertically) {
            Text("SIGNALE", style = T.label, color = G.text2, modifier = Modifier.weight(1f))
            InfoButton(info, { info = !info })
        }
        InfoPanel(info, SIGNAL_INFO, Modifier.padding(bottom = G.s2))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(G.s2)) {
            SignalCard(
                "HRV 7 T",
                hrv?.roll7?.let { Fmt.num(exp(it)) } ?: "–", "ms",
                when (hrv?.status) { -1 -> "unter Normal"; 0 -> "normal"; 1 -> "über Normal"; else -> "im Aufbau" },
                when (hrv?.status) { -1 -> G.bad; 1 -> G.caution; 0 -> G.good; else -> G.text3 },
                Modifier.weight(1f), onHrv,
            )
            SignalCard(
                "Belastung",
                acwr?.let { Fmt.num(it, 2) } ?: "–", "ACWR",
                if (acwr == null) (if (load != null) "im Aufbau" else "keine Daten") else Training.acwrLabel(acwr),
                when {
                    acwr == null -> G.text3
                    acwr > 1.5 -> G.bad
                    acwr > 1.3 -> G.caution
                    acwr >= 0.8 -> G.good
                    else -> G.text2
                },
                Modifier.weight(1f), onLoad,
            )
            SignalCard(
                "Schlaf",
                night?.score?.toString() ?: "–", "GSS",
                night?.label ?: "keine Nacht",
                night?.let { G.scoreColor(it.score.toDouble()) } ?: G.text3,
                Modifier.weight(1f), onSleep,
            )
        }
    }
}

@Composable
private fun SignalCard(label: String, value: String, unit: String, status: String, tone: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .background(G.panel)
            .pressable(onClick, haptic = true)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Text(label.uppercase(), style = T.label, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        ValueUnit(value, unit, T.xl.copy(fontSize = 22.sp))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(tone, 6.dp)
            Spacer(Modifier.width(5.dp))
            Text(status, style = T.stat.copy(fontSize = 10.sp), color = tone, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SleepToday(n: SleepNight, sameDay: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val color = G.scoreColor(n.score.toDouble())
    GCard(modifier.pressable(onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreRing(n.score, color, Modifier.size(84.dp), fontSize = 28.sp)
            Spacer(Modifier.width(G.s4))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(if (sameDay) "Schlaf" else "Letzte Nacht · ${Fmt.dayShort(n.night)}")
                Text(n.label, style = T.lg.copy(fontSize = 21.sp), color = color)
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
            listOf(n.deepMin to G.stageDeep, n.lightMin to G.stageLight, n.remMin to G.stageRem, n.wasoMin to G.stageAwake),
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
    val color = G.runColor(run.category)
    GCard(modifier.pressable(onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Lauf · ${Fmt.time(run.startTs)}", Modifier.weight(1f))
            TypeTag(run.category.label, color)
        }
        Spacer(Modifier.height(G.s3))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ValueUnit(Fmt.km(run.distanceM), "km", T.xxl)
                Spacer(Modifier.height(G.s3))
                Row(Modifier.fillMaxWidth()) {
                    StatCell("Zeit", Fmt.duration(run.durationS), "", Modifier.weight(1.25f), T.sm.copy(color = G.text1))
                    StatCell("Pace", Fmt.pace(run.paceSPerKm), "", Modifier.weight(1f), T.sm.copy(color = G.text1))
                    StatCell("HF", run.avgHr?.toString() ?: "–", "", Modifier.weight(0.7f), T.sm.copy(color = G.text1))
                }
            }
            Spacer(Modifier.width(G.s4))
            RouteShape(run.preview, color, Modifier.size(88.dp), strokeWidth = 1.5.dp, paddingFraction = 0.1f)
        }
    }
}
