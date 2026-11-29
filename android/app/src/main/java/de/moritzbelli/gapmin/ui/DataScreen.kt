package de.moritzbelli.gapmin.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.moritzbelli.gapmin.UiState
import de.moritzbelli.gapmin.core.Fmt
import de.moritzbelli.gapmin.core.ImportProgress
import de.moritzbelli.gapmin.core.Profile
import de.moritzbelli.gapmin.core.WatchInfo
import kotlin.math.roundToInt

class DataActions(
    val importUri: (android.net.Uri) -> Unit,
    val importDemo: () -> Unit,
    val refresh: () -> Unit,
    val forgetExport: () -> Unit,
    val saveNas: (String, String, Boolean) -> Unit,
    val sync: () -> Unit,
    val wipe: () -> Unit,
    /** Year of birth and sex (null = unknown). */
    val saveProfile: (Int?, Boolean?) -> Unit = { _, _ -> },
)

@Composable
fun DataScreen(state: UiState, actions: DataActions, listState: LazyListState, bottomPadding: Dp) {
    val s = state.stats
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(actions.importUri) }
    var confirmWipe by remember { mutableStateOf(false) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = G.s4, end = G.s4, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(G.s3),
    ) {
        item { ScreenHeader("Daten", "Lokal auf dem Gerät · SQLite") }
        item {
            Totals(
                listOf(
                    Triple("Aktivitäten", s.activities.toString(), ""),
                    Triple("Nächte", s.nights.toString(), ""),
                    Triple("Messwerte", Fmt.num(s.samples / 1000.0), "k"),
                ),
            )
        }
        item {
            GCard {
                CardHead("Gadgetbridge-Import", "zuletzt ${Fmt.dateTime(s.lastImport)}")
                Text(
                    "In Gadgetbridge unter Einstellungen → Automatisierungen den Auto-Export (ZIP) aktivieren und hier " +
                        "die Exportdatei wählen. Gapmin merkt sich die Datei und übernimmt neue Daten automatisch, " +
                        "sobald du die App öffnest.",
                    style = T.sm, color = G.text3,
                )
                Spacer(Modifier.height(G.s4))
                ImportProgressBar(state.busy)
                if (state.watchedExport != null) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(G.rMd)).background(G.accentSoft).padding(G.s3),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(G.accent)
                        Spacer(Modifier.width(G.s3))
                        Column(Modifier.weight(1f)) {
                            Label("Automatisch", color = G.accent)
                            Text(state.watchedExport, style = T.sm, color = G.text1, maxLines = 1)
                        }
                        TextButton(onClick = actions.forgetExport) { Text("Vergessen", style = T.sm, color = G.text2) }
                    }
                    Spacer(Modifier.height(G.s3))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(G.s2)) {
                    PillButton(
                        if (state.watchedExport == null) "Export wählen" else "Andere Datei",
                        Modifier.weight(1f), primary = state.watchedExport == null, enabled = state.busy == null, icon = GIcons.Import,
                    ) { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")) }
                    PillButton("Demo-Daten", Modifier.weight(1f), enabled = state.busy == null, onClick = actions.importDemo)
                }
            }
        }
        state.watch?.let { w -> item { WatchCard(w) } }
        if (state.days.isNotEmpty() || state.profile.heightCm != null || state.profile.weightKg != null || state.profile.sleepGoalMin != null) {
            item { ProfileCard(state.profile, actions) }
        }
        item { NasCard(state, actions) }
        item {
            GCard {
                CardHead("Speicher")
                Text("Alle Daten liegen lokal auf diesem Gerät in einer SQLite-Datenbank.", style = T.sm, color = G.text3)
                Spacer(Modifier.height(G.s4))
                PillButton("App-Daten löschen", danger = true) { confirmWipe = true }
            }
        }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            containerColor = G.surfaceSolid,
            title = { Text("App-Daten löschen?", style = T.lg) },
            text = { Text("Dein Gadgetbridge-Export und der NAS bleiben unverändert.", style = T.sm) },
            confirmButton = {
                TextButton(onClick = { confirmWipe = false; actions.wipe() }) { Text("Löschen", color = G.bad, style = T.mdMedium) }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) { Text("Abbrechen", color = G.text2, style = T.md) }
            },
        )
    }
}

private const val WATCH_INFO =
    "Akkustand, wie die Uhr ihn bei jeder Synchronisierung an Gadgetbridge meldet. Verbrauch: Abfall seit dem letzten Laden " +
        "(Anstieg um mindestens 2 %) pro Tag, ab 12 h Messdauer. Restlaufzeit: aktueller Stand bei gleichem Verbrauch. " +
        "Aktivitäten mit GPS und Musik verbrauchen deutlich mehr."

@Composable
private fun WatchCard(w: WatchInfo) {
    GCard {
        CardHead(w.name ?: "Uhr", w.levelTs?.let { "Stand ${Fmt.dateTime(it)}" }, info = WATCH_INFO)
        Spacer(Modifier.height(G.s2))
        Row(Modifier.fillMaxWidth()) {
            StatCell("Akku", Fmt.num(w.level), "%", Modifier.weight(1f))
            StatCell("Verbrauch", w.drainPerDay?.let { Fmt.num(it, 1) } ?: "–", "%/Tag", Modifier.weight(1f))
            StatCell("Restlaufzeit", w.daysLeft?.let { Fmt.num(it, if (it < 10) 1 else 0) } ?: "–", "Tage", Modifier.weight(1f))
        }
        if (w.history.size >= 2) {
            Spacer(Modifier.height(G.s4))
            Label("Verlauf ${Fmt.dayShortTs(w.history.first().ts)} – heute")
            Spacer(Modifier.height(G.s2))
            // one value per hour (last of the hour), so long gaps between syncs keep their width
            val start = w.history.first().ts / 3600
            val end = w.history.last().ts / 3600
            val byHour = w.history.associate { it.ts / 3600 to it.value }
            val values = (start..end).map { byHour[it] }
            Sparkline(values.fillForward(), G.battery, Modifier.fillMaxWidth().height(56.dp), band = 0.0 to 100.0)
        }
    }
}

private fun List<Double?>.fillForward(): List<Double?> {
    var last: Double? = null
    return map { v -> (v ?: last).also { last = it } }
}

@Composable
private fun ProfileCard(p: Profile, actions: DataActions) {
    var year by rememberSaveable(p.birthYear) { mutableStateOf(p.birthYear?.toString() ?: "") }
    var male by rememberSaveable(p.male) { mutableStateOf(p.male) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = G.accent,
        unfocusedBorderColor = G.hairlineStrong,
        focusedTextColor = G.text1,
        unfocusedTextColor = G.text1,
        cursorColor = G.accent,
        focusedLabelColor = G.accent,
        unfocusedLabelColor = G.text3,
    )
    val parsed = year.trim().toIntOrNull()?.takeIf { it in 1900..java.time.LocalDate.now().year - 10 }
    val changed = parsed != p.birthYear || male != p.male
    GCard {
        CardHead(
            "Profil", if (p.manual) "Alter/Geschlecht von Hand" else "aus Gadgetbridge",
            "Größe, Gewicht und Schlafziel kommen aus Gadgetbridge. Geburtsjahr und Geschlecht braucht der Langlebigkeitsindex für das " +
                "VO2max-Perzentil (Normwerte der HUNT-Studie). Von Hand gesetzte Werte bleiben bei späteren Importen erhalten.",
        )
        Row(Modifier.fillMaxWidth()) {
            StatCell("Größe", Fmt.num(p.heightCm), "cm", Modifier.weight(1f))
            StatCell("Gewicht", Fmt.num(p.weightKg, 1), "kg", Modifier.weight(1f))
            StatCell("BMI", Fmt.num(p.bmi, 1), "", Modifier.weight(1f))
            StatCell("Schlafziel", p.sleepGoalMin?.let { Fmt.hm(it) } ?: "–", "h", Modifier.weight(1f))
        }
        Spacer(Modifier.height(G.s4))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                year, { v -> year = v.filter { it.isDigit() }.take(4) }, Modifier.weight(1f),
                label = { Text("Geburtsjahr") }, placeholder = { Text("1990") },
                singleLine = true, colors = colors, shape = RoundedCornerShape(G.rMd), textStyle = T.md,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Spacer(Modifier.width(G.s3))
            Segmented(listOf<Pair<Boolean?, String>>(true to "Mann", false to "Frau", null to "–"), male, { male = it }, Modifier.weight(1.4f))
        }
        Spacer(Modifier.height(G.s3))
        PillButton("Speichern", Modifier.fillMaxWidth(), primary = changed, enabled = changed && (parsed != null || year.isBlank())) {
            actions.saveProfile(parsed, male)
        }
    }
}

@Composable
fun ImportProgressBar(busy: ImportProgress?) {
    AnimatedVisibility(busy != null) {
        val p = busy ?: ImportProgress("", 1f)
        val f by animateFloatAsState(p.fraction, tween(G.T_BASE), label = "progress")
        Column(Modifier.padding(bottom = G.s4)) {
            Row {
                Text(p.step, style = T.sm, color = G.text1, modifier = Modifier.weight(1f))
                Text("${(p.fraction * 100).roundToInt()} %", style = T.sm, color = G.text3)
            }
            Spacer(Modifier.height(G.s2))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(G.surface3)) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(G.accent))
            }
        }
    }
}

@Composable
private fun NasCard(state: UiState, actions: DataActions) {
    var url by rememberSaveable(state.nasUrl) { mutableStateOf(state.nasUrl) }
    var token by rememberSaveable(state.nasToken) { mutableStateOf(state.nasToken) }
    var auto by rememberSaveable(state.autoSync) { mutableStateOf(state.autoSync) }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = G.accent,
        unfocusedBorderColor = G.hairlineStrong,
        focusedTextColor = G.text1,
        unfocusedTextColor = G.text1,
        cursorColor = G.accent,
        focusedLabelColor = G.accent,
        unfocusedLabelColor = G.text3,
        focusedPlaceholderColor = G.text3,
        unfocusedPlaceholderColor = G.text3,
    )
    LaunchedEffect(state.nasUrl, state.nasToken) {
        url = state.nasUrl
        token = state.nasToken
    }
    GCard {
        CardHead("NAS-Server", "zuletzt ${Fmt.dateTime(state.stats.lastSync)}")
        OutlinedTextField(
            url, { url = it }, Modifier.fillMaxWidth(),
            label = { Text("Adresse") }, placeholder = { Text("http://192.168.1.20:8085") },
            singleLine = true, colors = colors, shape = RoundedCornerShape(G.rMd), textStyle = T.md,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        Spacer(Modifier.height(G.s2))
        OutlinedTextField(
            token, { token = it }, Modifier.fillMaxWidth(),
            label = { Text("Token") }, placeholder = { Text("GAPMIN_TOKEN aus der .env") },
            singleLine = true, colors = colors, shape = RoundedCornerShape(G.rMd), textStyle = T.md,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Spacer(Modifier.height(G.s3))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Täglich um 8:45 synchronisieren", style = T.sm, color = G.text1)
                Text("im Hintergrund, wenn der NAS erreichbar ist (LAN, WireGuard)", style = T.sm, color = G.text3)
            }
            Switch(
                auto, { auto = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = G.onAccent, checkedTrackColor = G.accent,
                    uncheckedThumbColor = G.text3, uncheckedTrackColor = G.surface3, uncheckedBorderColor = G.hairlineStrong,
                ),
            )
        }
        Spacer(Modifier.height(G.s4))
        Row(horizontalArrangement = Arrangement.spacedBy(G.s2)) {
            PillButton("Speichern", Modifier.weight(1f)) { actions.saveNas(url, token, auto) }
            PillButton("Sync starten", Modifier.weight(1f), primary = true, enabled = state.nasUrl.isNotBlank(), icon = GIcons.Sync, onClick = actions.sync)
        }
    }
}
