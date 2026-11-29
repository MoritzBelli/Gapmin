# Gadgetbridge-Daten (Garmin): wie sie wirklich vorliegen

Wie Daten einer Garmin-Uhr (Forerunner 265, Gadgetbridge 2026.11) im Gadgetbridge-Export liegen und wie Gapmin sie lesen muss.
Alles hier wurde an einem echten Export geprüft (27.–29.11.2026) und mit Gadgetbridges Quellcode abgeglichen
(`FitImporter`, `AbstractSampleProvider.convertCumulativeSteps`, `ActivityAnalysis`, `GarminActivitySampleProvider`).
**Vor jeder Änderung am Import hier nachlesen und neue Erkenntnisse ergänzen.**

## Aufbau des Exports

ZIP mit `database/Gadgetbridge` (SQLite) und `files/<MAC>/…` mit den Original-FIT-Dateien der Uhr:
`MONITOR/` (Tageswerte), `SLEEP/`, `HRV_STATUS/`, `METRICS/`, `ACTIVITY/`, `CHANGELOG/`. Gadgetbridge behält die Dateien,
der Export enthält also die ganze Historie. Wer nur die nackte SQLite-Datei importiert, hat keine FIT-Dateien.

## Zeitstempel

- UTC. Sekunden oder Millisekunden **je nach Tabelle** (z. B. `GARMIN_ACTIVITY_SAMPLE` s, `GARMIN_SLEEP_STATS_SAMPLE` ms).
  Gapmin erkennt das pro Tabelle am Maximalwert.
- Ein Wert **schließt sein Intervall ab** (Garmin stempelt das Ende). Der Wert um 00:00:00 gehört zum Vortag. Gadgetbridge
  rechnet dafür mit `ts − 1` (`sameDay`), Gapmin gruppiert Minutenwerte genauso.
- Die Zeitstempel kommen von der Uhr. Ist deren Uhrzeit falsch, sind alle Daten verschoben. Am 27.–29.11.2026 lief die Uhr
  eine Stunde vor (Zeitzone 0, UTC +1 h falsch) bis zum GPS-Abgleich am 29.11. gegen 08:30. Gapmin korrigiert das bewusst nicht.
- Die FIT-Datei `monitoring_info` enthält `local_timestamp`: daraus ergibt sich der Zeitzonen-Offset der Uhr.

## Schritte, Distanz, aktive Kalorien (`GARMIN_ACTIVITY_SAMPLE`)

**Die größte Fehlerquelle.** Spalten `STEPS`, `DISTANCE_CM`, `ACTIVE_CALORIES`:

- Es sind **laufende Tagessummen**, keine Minutenwerte. Gadgetbridge rechnet erst beim Lesen in Zuwächse um.
- `FitImporter` summiert die Zähler **pro Aktivitätstyp** (Gehen, Laufen, generisch, …) **innerhalb einer FIT-Datei**. Jede neue
  Datei beginnt leer: Fehlt darin ein Typ, sinkt die Summe. Der Wert wird auf jede Zeile wiederholt, bis sich etwas ändert.
- `-1` = nicht gemessen. Gadgetbridge füllt Lücken zwischen Datensätzen mit `-1`-Zeilen pro Minute.
- Die Uhr schreibt nicht jede Minute: Ein Sprung kann die Schritte von 15 Minuten und mehr enthalten (1 430 → 2 825).
- Der Zähler startet um **Mitternacht der Uhr** neu, nicht um Mitternacht des Telefons (bei falscher Uhrzeit z. B. um 01:00).

**So zählt Gadgetbridge (und Gapmin, `core/Cumulative.kt`):** Zuwachs = Wert − vorheriger gemessener Wert. Ist der Wert
niedriger (Neustart oder fehlender Typ), zählt er **0**. Mitternacht spielt keine Rolle. Nur Zuwächse > 0 werden summiert.
Ergebnis gleich Gadgetbridge: 18 388 (28.11.) und 3 919 (29.11.).

Was schiefging und nicht wieder passieren darf:

| Versuch | Folge |
|---|---|
| Rohwerte als Minutenwerte summiert | Zehntausende Schritte zu viel |
| Pro Zeile auf 0–400 Schritte begrenzt | Gehen fiel weg (861 statt 3 865), weil Zeilen mehrere Minuten enthalten |
| Niedrigeren Wert überspringen, bis der alte Stand wieder erreicht ist | Großteil des Tages fehlte (6 992 statt 18 388) |
| Um lokale Mitternacht neu anfangen (`Wert` statt `Wert − vorher`) | Vortag doppelt (22 000 statt 3 800), weil die Uhr später neu startet |
| Plausibilitätsfilter pro Minute | wirft echte Sprünge nach langen Datensatz-Lücken weg |

**Distanz:** Die Gadgetbridge-Summe ist unbrauchbar, weil das Distanzfeld nur in wenigen Datensätzen vorkommt und ganze
Typen verloren gehen (10,0 statt 15,3 km). Gapmin liest die Distanz deshalb aus den `MONITOR`-FIT-Dateien
(`core/Monitor.kt`): Jeder Aktivitätstyp wird einzeln über alle Dateien verfolgt. Ein niedrigerer Wert am selben Uhr-Tag ist ein
älterer Datensatz (Dateien überlappen), ein neuer Uhr-Tag startet bei 0. Die Uhr schreibt die Distanz nur alle paar Stunden,
oft als Datensatz genau um Mitternacht. Ohne FIT-Dateien bleibt die Gadgetbridge-Summe.

FIT `monitoring` (global 55): 253 timestamp, 26 timestamp_16 (relativ zum letzten vollen Zeitstempel), 5 activity_type
(sonst untere 5 Bit von Feld 24), 3 cycles (Gehen/Laufen: Schritte), 2 distance (cm), 19 active_calories (kcal),
31/32 ascent/descent (mm). Typen: 0 generisch, 1 Laufen, 6 Gehen, 8 sitzend.

## Schlaf

- `GARMIN_SLEEP_STAGE_SAMPLE`: Zeitstempel = **Ende** der Phase (Gadgetbridge: `RangeMap UPPER_BOUND`). Codes: 0 nicht messbar,
  1 wach, 2 leicht, 3 tief, 4 REM. Die erste Phase beginnt beim Schlafstart-Ereignis.
- `GARMIN_EVENT_SAMPLE`: `EVENT = 74` (sleep), `EVENT_TYPE` 0 = Start, 1 = Ende. Andere Ereignisse (41, 54, 78) sind unbekannt
  und werden nicht genutzt.
- `GARMIN_SLEEP_STATS_SAMPLE` (Zeitstempel ms, beim Aufwachen): `SLEEP_SCORE` und Garmins Teilwerte (0–100: Dauer, Qualität,
  Erholung, Tief, Leicht, REM, Wachzeit, Unterbrechungen, Unruhe), `AWAKENINGS_COUNT`, `AVERAGE_STRESS_DURING_SLEEP`.
- `GARMIN_SLEEP_RESTLESS_MOMENTS_SAMPLE`: Anzahl unruhiger Momente pro Nacht.
- „Wach“ der Uhr = Wachzeit zwischen Einschlafen und letztem Aufwachen (WASO), nicht alle Wachminuten im Bett.
  Garmin zählt Aufwachphasen erst ab einigen Minuten (Gapmins „> 5 min“ stimmt mit Garmin überein).

## Weitere Tabellen

| Tabelle | Inhalt | Hinweise |
|---|---|---|
| `GARMIN_STRESS_SAMPLE` | Stress 0–100 | nur gültige Werte, keine −1/−2 |
| `GARMIN_BODY_ENERGY_SAMPLE` | Body Battery 0–100 | |
| `GARMIN_RESPIRATORY_RATE_SAMPLE` | Atemfrequenz /min | REAL |
| `GARMIN_HRV_VALUE_SAMPLE` | HRV-Einzelwerte nachts (ms) | |
| `GARMIN_HRV_SUMMARY_SAMPLE` | Nachtmittel, 7-Tage-Ø, Baseline, Status | Baseline erst nach einigen Wochen |
| `GARMIN_HEART_RATE_RESTING_SAMPLE` | Ruhepuls | mehrfach pro Tag aktualisiert, letzter Wert gilt |
| `GARMIN_INTENSITY_MINUTES_SAMPLE` | moderat/intensiv | Zuwächse pro Datensatz, summieren |
| `GARMIN_SPO2_SAMPLE` | SpO2 | leer, wenn Pulsoximetrie aus ist |
| `GARMIN_RESTING_METABOLIC_RATE_SAMPLE` | Grundumsatz kcal/Tag | auch `GENERIC_METRIC_SAMPLE` Typ 11 |
| `GENERIC_METRIC_SAMPLE` | Typ 24 Aufstieg, 25 Abstieg (m, laufende Tagessumme der Uhr) | Neustart am Uhr-Tag: niedrigerer Wert = neuer Tag. Typ 23 unklar (vermutl. Schlafbedarf in min), nicht genutzt |
| `BATTERY_LEVEL` | Akku % | `BATTERY_INDEX` 0 = Uhr |
| `USER_ATTRIBUTES` | Größe, Gewicht, Schritt- und Schlafziel | neueste Zeile nach `VALID_FROM_UTC` |

## Prüfen

Mit einem echten Export: Tageswerte aus der Rohtabelle nach der Gadgetbridge-Regel berechnen und mit Gadgetbridges Anzeige
und der Uhr vergleichen. Die FIT-Dateien lassen sich mit Python `fitparse` lesen. Das ist die Wahrheit der Uhr (Tag nach Uhrzeit
der Uhr). Tests: `FixesTest.countsLikeGadgetbridge` (echter Ausschnitt) und
`distanceFollowsEveryActivityTypeOfTheMonitoringFiles`.
