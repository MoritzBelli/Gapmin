package de.moritzbelli.gapmin.ui

/**
 * One or two sentences about what a metric is, shown behind the "i" of a trend (not how to read the chart).
 * Keyed by the metric label; metrics without an entry fall back to their `note`.
 */
private val ABOUT: Map<String, String> = mapOf(
    // health
    "Ruhepuls (Garmin)" to "Der niedrigste Puls in Ruhe, den die Uhr pro Tag bestimmt. Ein Anstieg über dein Mittel kann auf Ermüdung, Infekt oder Stress hinweisen.",
    "Puls Ø (24 h)" to "Durchschnittlicher Puls über den ganzen Tag inklusive Schlaf und Aktivitäten. Er steigt mit Training, Stress, Hitze und Krankheit.",
    "HRV nachts (RMSSD)" to "Die Herzratenvariabilität (RMSSD) misst, wie stark die Abstände zwischen Herzschlägen im Schlaf schwanken. Höhere Werte stehen für bessere Erholung, entscheidend ist der Verlauf gegenüber deinem Normal.",
    "Stress Ø" to "Garmins Stresswert (0–100) aus Puls und HRV, gemessen in Ruhe. Niedrig heißt entspannt, hoch zeigt körperliche oder mentale Anspannung.",
    "Anteil Ruhe" to "Anteil des Tages, den die Uhr als Ruhe einstuft (Stresswert 0–25). Mehr Ruhe bedeutet mehr Erholungszeit im Alltag.",
    "Body Battery max." to "Der höchste Body-Battery-Stand des Tages (0–100), Garmins Schätzung deiner Energiereserven aus HRV, Stress, Schlaf und Aktivität. Ein hoher Höchstwert spricht für gute Erholung.",
    "Schritte" to "Anzahl der Schritte pro Tag laut Uhr, ein Maß für deine Alltagsbewegung.",
    "Distanz" to "Zurückgelegte Strecke pro Tag über alle aufgezeichneten Aktivitäten, also Gehen, Laufen und mehr.",
    "Intensitätsminuten (7 Tage)" to "Minuten mit moderater oder intensiver Belastung in den letzten 7 Tagen, intensive Minuten zählen doppelt. Die WHO empfiehlt mindestens 150 Minuten pro Woche.",
    "Atemfrequenz Ø" to "Durchschnittliche Atemzüge pro Minute, vor allem in Ruhe und im Schlaf gemessen. Ein deutlicher Anstieg kann auf einen Infekt oder hohe Belastung hindeuten.",
    "Fitness (CTL)" to "Gleitender Durchschnitt deiner Trainingsbelastung (TRIMP) über etwa 42 Tage. Er steigt bei regelmäßigem Training und sinkt bei Pausen.",
    "ACWR" to "Verhältnis der Trainingslast der letzten 7 Tage zu der der letzten 28 Tage. Werte zwischen 0,8 und 1,3 gelten als ausgewogen, deutlich darüber steigt das Überlastungsrisiko.",
    "VO2max (Schätzung)" to "Aus Tempo und Puls deiner Läufe geschätzte maximale Sauerstoffaufnahme. Höher bedeutet bessere Ausdauerleistung.",
    // sleep
    "Gapmin-Schlafscore (GSS)" to "Gapmins eigener Schlafscore von 0 bis 100 aus Schlafdauer, Durchschlafen, Schlafphasen und nächtlicher Erholung (HRV, Puls). Er bewertet jede Nacht gegen Richtwerte aus Studien und dein eigenes Normal.",
    "Gesamtschlafzeit (TST)" to "Die tatsächlich geschlafene Zeit aus Leicht-, Tief- und REM-Schlaf, ohne Wachphasen. Erwachsene brauchen meist 7 bis 9 Stunden.",
    "Schlafmitte" to "Die Uhrzeit genau zwischen Einschlafen und Aufwachen. Sie zeigt, wie früh oder spät dein Schlaf liegt, und sollte möglichst gleich bleiben.",
    "Regelmäßigkeit (SD, 7 N.)" to "Wie stark Einschlaf- und Aufwachzeit in den letzten 7 Nächten schwanken, in Minuten. Weniger ist besser, unter 30 Minuten gilt als sehr regelmäßig.",
    "Schlafeffizienz (SE)" to "Anteil der Zeit im Bett, in der du tatsächlich schläfst. Ab 85 % gilt der Schlaf als gut.",
    "Wach nach Einschlafen (WASO)" to "Wachzeit zwischen dem ersten Einschlafen und dem letzten Aufwachen. Je kürzer, desto durchgängiger der Schlaf, bis etwa 20 Minuten ist normal.",
    "Tiefschlaf (N3)" to "Anteil des Tiefschlafs an der Schlafzeit, der Phase für körperliche Erholung. Typisch sind etwa 13 bis 23 %.",
    "REM-Schlaf" to "Anteil des REM-Schlafs an der Schlafzeit, wichtig für Gedächtnis und Verarbeitung des Erlebten. Typisch sind etwa 18 bis 26 %.",
    "Schlafpuls Ø" to "Durchschnittlicher Puls während des Schlafs. Niedrigere Werte sprechen meist für gute Erholung, erhöhte können auf späte Mahlzeiten, Alkohol, Stress oder einen Infekt hindeuten.",
    "Body-Battery-Ladung" to "Wie viele Body-Battery-Punkte du im Schlaf aufgeladen hast (Stand beim Aufwachen minus beim Einschlafen). Ein Garmin-Schätzwert dafür, wie erholsam die Nacht war.",
    "Sleep Regularity Index" to "Maß für die Regelmäßigkeit deines Schlafrhythmus über 7 Tage, von −100 bis 100. 100 bedeutet an jedem Tag identische Schlaf- und Wachzeiten.",
)

/** Text behind the "i" of a trend: the metric explained in one or two sentences, empty if there is none. */
internal fun metricAbout(def: MetricDef<*>): String = ABOUT[def.label] ?: def.note.orEmpty()
