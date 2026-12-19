# Gapmin Design System (v3, „Antwort. Beleg. Tiefe.“)

**v3 (0.5)** baut auf v2 auf und ordnet jede Ansicht in drei Ebenen:
1. **Antwort** – Urteil in einem Satz und vier Kennzahlen (Heute: Tagesform mit 2×2-Kacheln, direkt nach den Tagesspuren).
2. **Beleg** – genau ein Diagramm mit einer Zeitachse und einem Cursor (Heute: „Tagesspuren“ statt vier Einzelkarten, nach dem Langlebigkeitsindex als erster Block des Tages).
3. **Tiefe** – Statistik, Methodik, alle Kennzahlen nur per Antippen (Schlaf/Trends: „Auffällig“ oben, „Alle Kennzahlen“ eingeklappt).

### Farbe in drei Rollen (v3)
- **Identität:** eine Farbe pro Messgröße – Puls `#F0587A`, Stress `#CF9010`, Body Battery `#00A5A0`, Schritte/Aktivität `#3A86F0`,
  HRV `#9887EF`, Schlaf `#6A4CE2`. Die vier Tageskanäle sind paarweise auf Farbsehschwäche geprüft (ΔE ≥ 8,6). Schlafphasen
  Tief `#6A4CE2`, Leicht `#338CED`, REM `#D96BC4`, Wach `#BF8E2F` (Phase = Farbe und Höhe).
- **Menge:** ein Farbton von schwach bis satt (`G.mix`): Stress-Kategorien, HF-Zonen Z1–Z5 als Puls-Rampe, Strecken-Heatmaps in der
  Lauftyp- bzw. Pulsfarbe. Kein Regenbogen. Divergierend nur mit grauer Mitte (Form: Fitness ↔ Ermüdung).
- **Wertung:** reserviert (gut `#0AAC23`, Achtung `#FBB315`, ernst `#F18A59`, kritisch `#DC3C3D`) und nur als `StatusPill`
  (Symbol + Wort). Nie als Schriftfarbe einer Zahl oder eines Urteils, nie als Linie. Abweichungen innerhalb ±1 SD bleiben neutral
  (`zStatus`).
- `text2` 72 %, `text3` 58 % Tinte (≥ 4,5 : 1). Der Akzent nur für aktiv, Fokus, Haupt-Knopf und den Jetzt-Strich.

### Schrift (v3)
Zahl (Inter Light), Text (Inter), Instrument (JetBrains Mono). Mono nur für Abschnittstitel (Großbuchstaben), Achsen (10 sp) und
Statistik; kleine Namen (Kacheln, Tabellen) sind `T.name` (Inter 12, nicht versal). Meta-Zeilen ergänzen den Titel.

### Diagramme (v3)
1. Eine Zeitachse pro Seite. 2. Eine y-Achse pro Diagramm (Rate und Summe nie gemischt). 3. Lücken bleiben Lücken.
4. Schöne Ticks, höchstens drei Hilfslinien. 5. Direkt beschriften bis vier Reihen. 6. Bezug: Normalbereich als graues Band,
heute als Punkt mit Ring. 7. Glow nur an der Hauptlinie. 8. Einzeichnen beim ersten Erscheinen, keine Dauer-Animation.

Konzept mit Mockups: Projekt-Dokument `claude/design-konzept-v3.md`. Die folgenden v2-Abschnitte gelten weiter, soweit v3 nichts anderes sagt.

---

## v2-Grundlage („Instrument“)

Modern, minimalistisch, hell (v4), wissenschaftlich. Die Daten sind der Inhalt, die Oberfläche tritt zurück.
v2 (0.4): rahmenlose Flächen, Monospace als „Instrumentenschicht“ für Beschriftungen, Achsen und Statistik, Bildschirmtitel,
gestaffelte Einblendungen, zählende Kennzahlen, ein 24-Stunden-Chronogramm als Startbild.
Alle Werte stehen in der App in [`ui/Theme.kt`](../android/app/src/main/java/de/moritzbelli/gapmin/ui/Theme.kt) (`G` für Farben, Abstände, Radien, Bewegung, `T` für Schrift), in der Web-Version als CSS-Variablen in [`web/src/styles/tokens.css`](../web/src/styles/tokens.css). Neue Komponenten verwenden **nur** diese Tokens, keine freien Hex-Werte, Abstände oder Zeiten.

## Prinzipien

1. **Daten zuerst.** Farbe ist für Daten reserviert. Die Oberfläche selbst ist schwarz, weiß und grau.
2. **Eine Akzentfarbe.** `--accent` (Tiefes Petrol `#003333`) nur für Marke, Fokus und aktive Auswahl. Nie für Diagramme.
3. **Ruhe durch Weglassen.** Keine Rahmen um Karten, keine Schatten-Stapel, keine Verläufe auf Flächen, keine Icons ohne Funktion. Gruppen entstehen durch eine leicht hellere Fläche (`panel`) und Abstand. Glow gibt es nur an Datenlinien.
4. **Große Zahlen, leichte Schrift.** Kennzahlen sind das Gestaltungselement: groß, `--fw-light`, tabellarische Ziffern, Einheit klein und gedimmt.
5. **Bewegung erklärt.** Animation zeigt, woher etwas kommt (Kachel → Detail), nie Dekoration. Weich, kurz, abschaltbar (`prefers-reduced-motion`).
6. **Eine Ebene tief.** Bereiche oben (mobil unten), Inhalt, Detail als Overlay. Kein Menü im Menü. Alles per Tastatur bedienbar.
7. **Erklärungen nur auf Wunsch.** Auf den Karten stehen Daten, keine Legenden, Methodik oder Fußnoten. Alles, was erklärt statt misst, liegt hinter einem „i“ (`InfoButton`/`InfoPanel`, `CardHead(info = …)`) und klappt erst beim Antippen auf.
8. **Maximale Auswertung, minimale Fläche.** Jede Ansicht zeigt eine Hauptzahl und darunter verdichtete Nebenwerte. Mehr Tiefe kommt durch Antippen, nicht durch mehr Elemente.
9. **Zwei Schriftschichten.** Inter trägt Werte und Text, JetBrains Mono (ohne Ligaturen) trägt alles, was misst oder beschriftet: Abschnittstitel in Großbuchstaben, Achsen, n/Ø/SD, Δ und z. So liest sich jede Karte wie ein Messinstrument.
10. **Einordnung statt Superscore für den Tag.** Die Tagesbereitschaft (HRV, Schlaf, Belastung, Ruhepuls) wird nicht zu einer Zahl verrechnet; die Tagesform fasst sie nur mit offenen Regeln in Worte. Die einzige Gesamtzahl ist der **Langlebigkeitsindex**: Er bewertet 28-Tage-Niveaus entlang veröffentlichter Mortalitätskurven, mit evidenzbasierten Gewichten und vollständiger Herleitung ([Recherche](research/langlebigkeit.md)).

## Farben

| Rolle | Token | Verwendung |
|---|---|---|
| Hintergrund | `--bg` `#F3F5F5` | Leichtes Off-White; Karten sind weiß (`#FFFFFF`), Tönungen aus Tinte `#0B1F1F` statt Weiß-Alpha |
| Flächen | `panel`, `--surface-1/2/3` | `panel` (3,4 %) für Karten und Kacheln ohne Rahmen; 3 / 5 / 8 % = Ebene 1 / Spur / aktiv |
| Linien | `--hairline`, `--hairline-strong` | 1-px-Trenner und Konturen |
| Text | `--text-1/2/3` | Werte / Sekundär / Labels und Einheiten |
| Akzent | `--accent` | Fokus, aktiver Zustand, Marke |
| Lauftypen | `--run-*` | gedämpfte Kategoriefarben, auf Weiß lesbar (v4: keine Neonfarben mehr) |
| Glow | `--glow-strength` | Halo unter Datenlinien (0,45, Hover 0,85) |
| HF-Zonen | `--zone-1 … --zone-5` | sequentiell kühl → heiß |
| Messgrößen | `heart`, `hrvColor`, `battery`, `activity`, `oxygen`, `breath`, `sleepColor` | eine Farbe pro physiologischer Größe (Punkt, Linie, Band) |
| Stresskategorien | `stressRest/Low/Med/High` | Garmin-Bereiche 0–25 / 26–50 / 51–75 / 76–100 |
| Trends | `--good`, `--bad`, `--neutral`, `caution` | Veränderungen gegenüber Baseline; `caution` für Bereiche ohne Wertung (z. B. ACWR 1,3–1,5, HRV über Normal) |
| Trainingslast | `fitness`, `fatigue`, `form` | CTL, ATL, TSB |

Regel für Kategoriefarben: Sie erscheinen als kleiner Punkt (6 px) oder als leuchtende Datenlinie (Linie + weichgezeichneter Halo), nie als Fläche oder Textfarbe. So leuchten die Daten auf einer sonst schwarz-grauen Oberfläche.

## Typografie

Inter für Werte und Text, JetBrains Mono NL für die Instrumentenschicht, tabellarische Ziffern überall.

| Stil (`T.`) | Schrift | Größe | Einsatz |
|---|---|---|---|
| `hero` | Inter Light | 64 (Karten 44–52) | Schlafscore, Body Battery, ACWR, SRI, VO2max |
| `title` | Inter Light | 30 | Bildschirmtitel (`ScreenHeader`) |
| `xxl` / `xl` | Inter Light | 30 / 24 (Kacheln 20–26) | Kennzahlen |
| `lg` | Inter Medium | 20 | Einordnung („Gut“, „Pyramidal“) |
| `md` / `sm` | Inter | 15 / 13 | Fließtext, Bedienelemente |
| `label` | Mono Medium | 10, Laufweite 0,08 em, GROSS | Abschnittstitel, Wertbeschriftungen |
| `stat` | Mono | 11 | Statistik, Meta-Zeilen, Δ und z |
| `axis` | Mono | 9 | Diagrammachsen |

Zahlen: Einheit als `ValueUnit` klein und gedimmt. Formatierung immer `de-DE` (Komma, `5:37 /km`, `1:02:55`), siehe `core/Format.kt`.

## Raster, Form

- Abstände im 4-px-Raster: `--s-1` (4) bis `--s-8` (64).
- Radien: `--r-sm` 10 (Fokus), `--r-md` 16, `--r-lg` 24 (Kacheln, Overlays), `--r-full` (Pillen).
- Inhaltsbreite max. `--content-max` 1320 px. App: 2 Spalten (breitere Geräte mehr), Navigation als schwebende Pille unten, Inhalte randlos unter Status- und Navigationsleiste.

## Bewegung

| Token | Dauer | Einsatz |
|---|---|---|
| `T_FAST` | 120 ms | Druck, Ausblenden |
| `T_BASE` | 220 ms | Zustandswechsel, Farben |
| `T_SLOW` | 420 ms | Overlay, Aufklappen, Einblenden |
| `T_DRAW` | 900 ms | Linien zeichnen sich ein, Zahlen zählen hoch |
| `T_HERO` | 1400 ms | Chronogramm-Sweep, Score-Ring, Skalenmarker |

- Standardkurve `easeOut`, Positionswechsel `easeInOut`; Navigation und Segmented Control gleiten mit einer weichen Feder (Dämpfung ≈ 0,8).
- **Gestaffeltes Einblenden** (`Modifier.reveal`): Abschnitte erscheinen von unten mit 45 ms Versatz (max. 8 Stufen), nur beim ersten Erscheinen, nicht beim Zurückscrollen.
- **Zählende Zahlen** (`CountUp`): Kennzahlen zählen beim ersten Erscheinen hoch und gleiten bei neuen Werten.
- Kacheln der Galerie erscheinen gestaffelt (30 ms pro Kachel, max. 12). Balken der Tag- und Nachtleiste wachsen von unten.
- Kachel → Detail per Shared Element: Die Strecke „fliegt“ von der Kachel ins Detail und zurück.
- Strecken, Linien, Balken und Ringe zeichnen sich beim ersten Erscheinen ein. Dauerhafte Animation nur am Jetzt-Zeiger des Chronogramms (eigene, kleine Zeichenebene).

## Komponenten

- **Segmented Control** (`.segmented`): einzige Form für exklusive Auswahl (Bereiche, Sortierung, Zeitraum).
- **Chip** (`.chip`): Filter, mit 6-px-Datenpunkt; aktiv = `--surface-3`.
- **Kachel** (`.tile`): Visual oben (Neon-Strecke in Typfarbe), Datum, Hauptzahl, Trenner, drei Nebenwerte. Hover: Fläche heller, Glow stärker.
- **Typ-Tag** (`.type-tag`): Punkt + Label, ohne Rahmen.
- **Detail-Overlay**: Visual links, Zahlen rechts; mobil als Bottom-Sheet. Esc schließt, ← → blättert.
- **Bildschirmtitel** (`ScreenHeader`, `ui/Kit.kt`): Titel in `T.title`, darunter eine Mono-Metazeile (Datum, Kalenderwoche, Stand). Rechts nur der runde Aktualisieren-Knopf (`RefreshButton`): Symbol dreht sich, ein Ring füllt sich mit dem Fortschritt, kein Text. Nichts weiter im Kopf.
- **Navigation** (`NavPill`): schwebende Pille, inaktive Bereiche nur als Symbol, der aktive wächst auf Symbol + Name (Federanimation). Heute, Läufe, Schlaf, Trends, Daten (nur Symbol).
- **Heute**: Tagesleiste, Langlebigkeitsindex (`LongevityHero`: Ring mit vier Segmenten in Domänenfarbe, Länge = Gewicht, Füllung = Domänenscore; Einordnung als Pille, die vier Domänen, größter Hebel; Antippen öffnet `LongevityScreen` mit Verlauf, Hebeln und der Herleitung; die neun nicht gewerteten Kennzahlen stehen dort je Bereich unter „Zusätzlich · nicht im Index“: Fitnessalter und VO2max-Perzentil bei Fitness, Peak-30-Kadenz, zügige Minuten und aktive Tage bei Aktivität, Ruhepuls-Verlauf und HRV bei Herz, nächtlicher Pulsabfall mit Anteil Non-Dipping-Nächte bei Schlaf), 24-h-Chronogramm (`DayDial`) als Zusammenfassung mit vier breiten Ringen (Puls, Stress, Body Battery, Schritte), Ablesezeile unter dem Kreis (Werte nur an der Cursor-Uhrzeit, heute ohne Cursor: jetzt), Tagesform (`DayForm`: Urteil in einem Wort, eine Zeile mit den Auffälligkeiten, vier Chips HRV · Schlaf · Belastung · Ruhepuls; Antippen öffnet den Bereich), Einzeldiagramme des Tages (`DayCharts`: Puls mit Min–Max-Fläche und Ruhepuls, Stress-Balken nach Kategorie mit Anteilen, Body Battery, Schritte pro Stunde mit kumulierter Linie gegen 8 000) auf gemeinsamer 24-h-Achse, Schlaf der Nacht, Läufe des Tages. Ein Ablese-Cursor gilt für Kreis und alle Diagramme. Außer dem Index keine Langzeitwerte auf Heute, die stehen in Trends.
- **Chronogramm** (`DayDial`): Mitternacht oben, im Uhrzeigersinn; Ringe von außen: Puls (radiale Balken), Stress (Kategorie-Bögen), Body Battery (Polarlinie), Schritte. Die Mitte bleibt leer, damit die Ringe Platz haben. Antippen liest die Uhrzeit ab, kurz halten (160 ms) und ziehen fährt den Tag ab, ohne dass die Seite scrollt; volle Stunden geben ein leichtes Haptik-Signal.
- **Läufe**: Segmented Control Galerie | Analyse. Analyse: Form (CTL/ATL/TSB), Belastung (ACWR auf `RangeGauge`), Intensität (3 Zonen, PI, 5 Zonen), aerobe Leistung, Bestzeiten & Prognose, Umfang. Methodik: `docs/research/training.md`.
- **Bausteine** (`ui/Kit.kt`, `ui/Charts.kt`): `ShareBar` + `ShareLegend` (Anteile), `RangeGauge` (Wert auf Skala mit Bereichen), `Sparkline`, `StatRows`/`StatTable` (Mono-Statistik), `Delta` (▲▼ in Evidenzfarbe), `TimeChart` (Zeitreihen, Tippen/Ziehen liest alle Reihen ab), `BarChart` (Wochen, Splits).
- **Info-Button** (`InfoButton`, `InfoPanel`, `ui/Components.kt`): 18-px-„i“ mit 32-px-Touchfläche rechts im Kartenkopf oder neben dem Namen einer Messwert-Zeile. Offen: gefüllt, darunter eine Fläche (`surface-2`) mit dem Erklärtext. Nie mehr als ein Absatz je Thema, Absätze durch Leerzeile getrennt.
- **Messwert-Zeile** (`MetricRow`, `ui/Metrics.kt`): Name, Wert mit Einheit, z-Balken (−3 bis +3 SD, ±1 SD hell), Δ und z zur Baseline (28 vorherige Werte). Baseline-Mittel ± SD, Referenzwerte und Hinweise stehen hinter dem „i“. Antippen der Zeile klappt Verlauf (90 Werte) und Statistik auf (n, Median, IQR, Min–Max, SD, CV, OLS-Trend, r). Methodik: `docs/research/gesundheit.md`.
- **Langzeittrends** (`TrendsCard`, `ui/Trends.kt`): Messgröße per Chip, Zeitraum per Segmented Control (1 W, 1 M, 3 M, 6 M, 1 J, Alles; die anderen Verläufe – Kennzahl-Verlauf, HRV-Steuerung, Langlebigkeit, VO2max – bieten ebenfalls 1 W). Das Diagramm aggregiert je nach Fensterlänge, damit auf dem Handy nie mehr als etwa 15–50 Marken nebeneinander stehen: bis 2 Wochen Tageswerte, bis 3 Monate Wochenmittel mit ±1-SD-Band und Tagespunkten, bis 1 Jahr Wochenmittel mit Min–Max-Strichen, darüber Monatsmittel. Vier Datumsmarken auf der Zeitachse, Tippen/Ziehen liest den Wert des Abschnitts ab (ohne Berührung: der neueste). Unter dem Diagramm zeigt die **Minimap** (`WindowNavigator`) die ganze Historie als Monatsmittel und das Fenster darin; Tippen oder Ziehen verschiebt das Fenster, „Jetzt“ springt zurück. Darunter Kennzahlen, ab 8 Werten mit Trend und 95 %-KI (kein Blockvergleich mehr). Die Ausgleichsgerade wird am Plotrand beschnitten. Das „i“ erklärt in 1–2 Sätzen die Messgröße (`MetricAbout.kt`), nicht das Diagramm. Text insgesamt um `TEXT_SCALE` (1,12) vergrößert (`Theme.kt`).
- **Tageswähler** (`DayStrip`): Balken pro Tag/Nacht, neuester rechts.

## Datenvisualisierung (für kommende Ansichten)

- Linien 1,5 px in Daten- oder Typfarbe mit Halo, keine Füllungen außer sehr leichtem Verlauf unter Flächenkurven (max. 12 %).
- Keine Achsenrahmen; höchstens 3–4 horizontale Hairlines, Beschriftung `--fs-label` in `--text-3`.
- Hover/Touch: Fadenkreuz + Werte-Tooltip, alle Reihen am gleichen Zeitpunkt.
- Baselines (z. B. HRV-Normalbereich) als gedimmtes Band hinter der Linie.
- Trends immer mit Bezug: Wert, Differenz zur Baseline (`--good`/`--bad`), Zeitraum.
- Langzeitverläufe: gleitender bzw. Wochen-/Monatsmittel als Hauptlinie, Tageswerte als Punkte in `--text-3` nur bei kurzen Fenstern (≤ 120 Tage), sonst Min–Max-Striche je Abschnitt. Immer mit Minimap, sobald die Historie länger ist als das Fenster.


## v4: helles Design (19.12.2026)
Native App (`ui/Theme.kt`): helle Oberfläche, Akzent `#003333`, Text in Tinte `#0B1F1F`, Karten weiß auf `#F3F5F5`, Statusleiste und Navigationsleiste hell. Die Datenfarben sind gedämpft und halten auf Weiß etwa 3 : 1; Halos um Linien sind schwächer. Die Hypsometrie-Rampe der Strecken läuft von hellem Grau-Petrol zu `#003333`. Das App-Icon ist petrolfarben (`scripts/make_icons.py`). Die Web-App (`web/src/styles/tokens.css`) ist noch dunkel und nicht angepasst; die Abschnitte oben, die von „dunkel“ ausgehen, gelten dort weiter.
