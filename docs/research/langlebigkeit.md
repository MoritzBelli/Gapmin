# Gapmin-Langlebigkeitsindex – Recherche und Konzept

Stand: 29.11.2026. Ziel: ein Gesamtindex 0–100, der die Kennzahlen der Forerunner 265 bündelt, die in großen Kohorten und
Metaanalysen die **Gesamtsterblichkeit** vorhersagen, gewichtet nach der Stärke dieser Evidenz. Dazu weitere Kennzahlen, die
sich aus den Daten berechnen lassen. Der Index ist kein Medizinprodukt, stellt keine Diagnosen und sagt keine Lebenserwartung
voraus. Er zeigt, wie viel des in Studien beobachteten Risikovorteils die eigenen Werte erreichen.

Abgrenzung zu den anderen Scores: Der Schlafscore (`schlaf-score.md`) bewertet eine Nacht, die Tagesform auf Heute die Erholung
eines Tages. Der Langlebigkeitsindex bewertet **Niveaus über Wochen** (28 Tage, Fitness 90 Tage) und ändert sich langsam.

---

## 1. Rechercheergebnisse

### 1.1 Kardiorespiratorische Fitness (VO2max)
- **Lang et al. 2024** (Übersicht über 26 Metaanalysen, 199 Kohorten, 20,9 Mio. Beobachtungen): Hohe gegenüber niedriger Fitness
  ging mit **HR 0,47** für die Gesamtsterblichkeit einher. Je 1 MET (3,5 ml/kg/min) mehr sank das Sterberisiko um 11–17 %.
  Fitness war über viele Erkrankungen hinweg ein starker und konsistenter Prädiktor.
- **Metaanalyse 2024 in *J Sport Health Sci*** (42 Studien, 35 Kohorten, 3,8 Mio.): RR **0,86 je MET** für die Gesamtsterblichkeit.
  Geschätzte Fitness sagte die Sterblichkeit ähnlich gut vorher wie gemessene.
- **Mandsager et al. 2018** (122 007 Laufbandtests, 8,4 Jahre): kein oberes Limit des Nutzens. Gruppen nach alters- und
  geschlechtsspezifischen Perzentilen; adjustierte HR gegenüber „Elite“ (≥ 97,7. Perzentil): niedrig (< 25.) **5,04**,
  unterdurchschnittlich (25.–49.) **2,59**, überdurchschnittlich (50.–74.) **1,84**, hoch (75.–97,6.) **1,29**.
- **Nes et al. 2014** (HUNT, 18 348 Männer und 18 764 Frauen, im Mittel 24 Jahre): Auch eine ohne Belastungstest geschätzte Fitness
  sagte Gesamt- und Herz-Kreislauf-Sterblichkeit vorher, bei Personen unter 60 Jahren.
- Die AHA empfiehlt, die Fitness in der Praxis als klinisches Vitalzeichen zu erfassen (Ross et al. 2016).
- **Referenzwerte (Loe et al. 2013, HUNT 3, 3 816 gesunde Norweger)**: VO2max mit 20–29 Jahren 54,4 ± 8,4 (Männer) und
  43,0 ± 7,7 ml/kg/min (Frauen), danach etwa **3,5 ml/kg/min weniger pro Jahrzehnt**. Daraus leitet sich auch das „Fitnessalter“
  ab (NTNU, Grundlage des Garmin-Fitnessalters).
- **Genauigkeit am Handgelenk**: Garmin-VO2max gegenüber Labor: MAPE 7 % (fēnix 6), 5,6 % nach einem und 1,1 % nach zwei Läufen
  (Forerunner 245), bei gut Trainierten Unterschätzung um 4–5 ml/kg/min (MAPE 7,9 %, Forerunner 245). Gapmins eigene Schätzung
  (ACSM + %HRR, `training.md` §1.6) ist ebenfalls eine Schätzung.

→ Stärkster einzelner Prädiktor. Bewertet wird das **Perzentil für Alter und Geschlecht**, über die Risikostufen nach Mandsager.

### 1.2 Schritte pro Tag
- **Ding et al. 2025** (Lancet Public Health; 57 Studien aus 35 Kohorten, 31 Studien in Metaanalysen, GRADE meist moderat):
  Gesamtsterblichkeit gegenüber 2 000 Schritten/Tag: 3 000 **0,77**, 5 000 **0,57**, 7 000 **0,53**, 10 000 **0,52**,
  12 000 **0,45**. Nicht linear, Knick bei etwa 5 000–7 000 Schritten.
- **Paluch et al. 2022** (15 Kohorten, Individualdaten): oberstes gegen unterstes Quartil **HR 0,47**; das Risiko sank bis
  6 000–8 000 (≥ 60 Jahre) bzw. 8 000–10 000 Schritte (< 60 Jahre).
- **Schritttempo**: Die Peak-30-Kadenz (Mittel der 30 schrittstärksten Minuten eines Tages) war in der UK Biobank (78 500 Personen)
  über die Schrittzahl hinaus mit niedrigerem Risiko verbunden (del Pozo Cruz et al. 2022). In NHANES verschwand der Zusammenhang
  nach Adjustierung für die Schrittzahl (Saint-Maurice et al. 2020). **≥ 100 Schritte/min** entsprechen moderater, ≥ 130 intensiver
  Belastung (CADENCE-Adults, Tudor-Locke et al. 2018/2019). Gesunde Erwachsene erreichen eine Peak-30-Kadenz über 70.

→ Schritte gehen in den Index ein (Kurve nach Ding 2025). Die Kadenz ist ein Zusatzwert, weil der Nutzen über die Schrittzahl hinaus
uneinheitlich belegt ist.

### 1.3 Moderate bis intensive Aktivität (Intensitätsminuten)
- **WHO 2020** (Bull et al.): 150–300 min/Woche moderat oder 75–150 min intensiv; Garmin zählt Intensitätsminuten als
  moderat + 2 × intensiv, wie die WHO-Äquivalenz.
- **Arem et al. 2015** (6 Kohorten, 661 137 Personen, 14 Jahre): gegenüber keiner Freizeitaktivität HR **0,80** unter dem Minimum,
  **0,69** bei 1–2 ×, **0,63** bei 2–3 ×, **0,61** bei 3–5 × des Minimums (Plateau). Kein Schaden bei 10 × und mehr.
- **Lee et al. 2022** (Circulation, 116 221 Personen, 30 Jahre): Gegenüber dem Erreichen der Empfehlung brachte das 2- bis 4-Fache
  2–4 % (intensiv) bzw. 3–13 % (moderat) weniger Sterblichkeit. Darüber kein weiterer Vorteil, aber auch kein Schaden.
- **Ekelund et al. 2019** (BMJ, 36 383 Personen mit Beschleunigungsmessung): MVPA oberstes gegen unterstes Quartil **HR 0,52**,
  größte Senkung (HR 0,39) bei etwa 24 min/Tag. Sitzzeit oberstes gegen unterstes Quartil HR 2,63, Anstieg vor allem über 9,5 h/Tag.
- **VILPA** (Stamatakis et al. 2022): kurze intensive Alltagsbewegung von 1–2 min senkte die Sterblichkeit fast linear. Dafür sind
  10-Sekunden-Epochen nötig, die Gadgetbridge nicht liefert.

→ Intensitätsminuten pro Woche (Kurve nach Arem 2015) gehen in den Index ein. Sitzzeit und VILPA werden **nicht** berechnet:
Gadgetbridge-Datensätze fassen oft 15 Minuten und mehr zusammen (`GADGETBRIDGE-DATEN.md`), Sitzen und kurze Spitzen lassen sich
daraus nicht zuverlässig erkennen.

### 1.4 Ruhepuls
- **Zhang et al. 2016** (CMAJ, 46 Studien, 1,25 Mio. Personen): je 10 bpm **RR 1,09** für die Gesamtsterblichkeit, linear ab
  45 bpm; über 80 bpm gegenüber der niedrigsten Kategorie RR 1,45. Unabhängig von klassischen Risikofaktoren.
- **Aune et al. 2017** (48 Studien): je 10 bpm RR 1,17.
- **Nauman et al. 2011** (JAMA, HUNT, 29 325 Personen): Ein Anstieg des Ruhepulses über 10 Jahre (< 70 auf > 85 bpm) ging mit fast
  doppeltem Risiko für Tod an ischämischer Herzkrankheit einher; ein Abfall brachte insgesamt keinen messbaren Vorteil.
- **Wearables**: Der Garmin-Ruhepuls stammt aus den niedrigsten Werten des Tages (auch im Schlaf) und liegt meist unter dem
  klinisch im Sitzen gemessenen Wert. In 92 457 Fitbit-Nutzern lag der Mittelwert bei 65 bpm (Quer et al. 2020).

→ Ruhepuls geht linear ein (45 bpm = 100, 90 bpm = 0). Wegen der tieferen Messung am Handgelenk fällt die Bewertung eher etwas zu günstig aus.

### 1.5 Herzfrequenzvariabilität
- **Jarczok et al. 2022** (32 Studien, 38 008 Personen): niedrige HRV sagte die Gesamtsterblichkeit über Alter, Geschlecht und
  Populationen hinweg vorher; unterstes Quartil der 5-Minuten-RMSSD gegen die übrigen **HR 1,56**.
- Die Evidenz stammt aus kurzen EKG-Messungen in Ruhe. Für die nächtliche Handgelenk-HRV der Uhr gibt es keine validierten
  Normwerte nach Alter und Geschlecht, eine Einordnung gegen die Studienquartile wäre geraten.

→ **Nicht im Index.** Die HRV bleibt Zusatzwert (geometrisches 28-Tage-Mittel) und wird in Trends gegen die eigene Baseline
gesteuert (`gesundheit.md` §2a). Über den Ruhepuls ist die autonome Lage teilweise abgebildet.

### 1.6 Pulserholung nach Belastung
- **Qiu et al. 2017** (JAHA, 9 Kohorten): langsame gegen schnelle Pulserholung HR 1,68 für die Gesamtsterblichkeit, je 10 bpm
  weniger Erholung HR 1,09. Gemessen wird nach einem standardisierten Belastungstest. Normale Läufe enden ohne festes Protokoll.

→ Nicht berechnet.

### 1.7 Schlaf: Regelmäßigkeit und Dauer
- **Windred et al. 2024** (Sleep, UK Biobank, 60 977 Personen, Beschleunigungsmessung, also **objektiv gemessene** Schlafdauer):
  - Sleep Regularity Index (SRI), Quintile mit Median 65,1 / 75,6 / 81,0 / 85,2 / 89,8: HR **1 / 0,80 / 0,75 / 0,72 / 0,70**
    (voll adjustiert).
  - Schlafdauer, Quintile mit Median 5,54 / 6,34 / 6,82 / 7,28 / 7,94 h: HR **1 / 0,82 / 0,83 / 0,76 / 0,76**.
  - Die Regelmäßigkeit sagte die Sterblichkeit besser vorher als die Dauer.
- **Cribb et al. 2023** (eLife, 88 975 Personen): SRI am 5. Perzentil gegenüber dem Median HR 1,53 (andere SRI-Berechnung, nicht
  direkt auf Gapmins Skala übertragbar).
- **Selbstberichtete Dauer** (Shen et al. 2016; Yin et al. 2017): Tiefpunkt bei 7 h, mit 10 h RR 1,37. Selbstauskünfte liegen aber im
  Mittel 0,8 h über der gemessenen Dauer (Lauderdale et al. 2008), und lange Schlafdauer ist oft Folge von Krankheit.
- Mindestens 7 h werden empfohlen (AASM/SRS, Watson et al. 2015; `schlaf-score.md` §1.2).

→ SRI und Schlafdauer gehen mit den Quintilen nach Windred ein. Über 9 h fällt die Bewertung bis 11 h auf 0 ab. Das ist eine
Designentscheidung in Anlehnung an die selbstberichteten Daten, nachgewiesen ist ein Schaden langer Schlafdauer nicht.

### 1.8 Ruhe-Aktivitäts-Rhythmus und nächtlicher Pulsabfall
- **Feng et al. 2023** (Lancet Healthy Longevity, 92 614 Personen): Eine schwach ausgeprägte Ruhe-Aktivitäts-Amplitude (unterstes
  Quintil der relativen Amplitude) ging mit HR 1,54 für die Gesamtsterblichkeit einher. Die Amplitude braucht Bewegungszählwerte;
  aus Schritten ist der Wert im Schlaf fast immer 0, die Kennzahl liefe in die Sättigung. Nicht berechnet, die Regelmäßigkeit (SRI)
  bildet einen Teil davon ab.
- **Ben-Dov et al. 2007** (3 957 Patienten mit Langzeit-Blutdruckmessung): „Non-dipping“ ist definiert als (Wach-HF − Schlaf-HF) /
  Wach-HF < 0,1. Nur der Pulsabfall zeigte über die Dezile einen klaren linearen Zusammenhang mit der Sterblichkeit (unterstes gegen
  oberstes Dezil HR 2,67). Klinische Kohorte, daher nur Zusatzwert.

### 1.9 Zusammengesetzte Scores
- **Life's Essential 8** der AHA (Lloyd-Jones et al. 2022): acht Komponenten von 0–100, gemittelt; darunter Bewegung und Schlafdauer.
  Wer 80 und mehr erreichte, hatte mit 50 Jahren eine geschätzte Lebenserwartung von 36,2 Jahren, unter 50 Punkten 27,3 Jahre
  (Ma et al. 2023). Gapmin übernimmt die Struktur (Teilscores 0–100, gewichtetes Mittel).
- **Gewichtete Lebensstil-Indizes** (Viallon et al. 2024): Gewichte nach der Stärke der Zusammenhänge führten zu stärkeren
  Assoziationen und besserer Trennschärfe als ungewichtete Summen. Gapmin gewichtet deshalb nach der Evidenz, nicht gleich.

---

## 2. Konzept: Gapmin-Langlebigkeitsindex (GLI)

### 2.1 Bewertung einer Kennzahl: Anteil des Risikovorteils
Jede Kennzahl hat eine **Risikokurve** L(x) = ln(HR) aus der Quelle oben (Stützstellen, dazwischen linear, außerhalb konstant).
Der Teilscore ist der erreichte Anteil der Risikodifferenz zwischen dem ungünstigsten und dem günstigsten Niveau der Kurve:

  `s = 100 · (L_max − L(x)) / (L_max − L_min)`

So folgt die Bewertung dem Verlauf der Studienergebnisse: Von 2 000 auf 5 000 Schritte gibt es viele Punkte, von 7 000 auf 10 000 nur
wenige, weil die Kurve dort flach ist.

| Kennzahl | Eingang | Stützstellen x → HR | Beispiele s |
|---|---|---|---|
| **VO2max** | Perzentil für Alter und Geschlecht | P12,5 → 5,04 · P37,5 → 2,59 · P62,5 → 1,84 · P86,35 → 1,29 · P98,85 → 1 (Mitten der Mandsager-Gruppen) | P25 = 21 · P50 = 52 · P75 = 74 · P90 = 89 |
| **Schritte** | Ø Schritte/Tag | 2 000 → 1 · 3 000 → 0,77 · 5 000 → 0,57 · 7 000 → 0,53 · 10 000 → 0,52 · 12 000 → 0,45 | 4 000 = 52 · 7 000 = 80 · 10 000 = 82 |
| **Intensitätsminuten** | min/Woche (moderat + 2 × intensiv) | 0 → 1 · 75 → 0,80 · 225 → 0,69 · 375 → 0,63 · 600 → 0,61 (Kategorienmitten nach Arem) | 150 = 60 · 300 = 84 · 450 = 96 |
| **Ruhepuls** | Median des Garmin-Ruhepulses | linear, RR 1,09 je 10 bpm, 45 → 90 bpm | 55 = 78 · 60 = 67 · 70 = 44 |
| **Schlafregelmäßigkeit** | Ø SRI (je Nacht über 7 Tage) | 65,1 → 1 · 75,6 → 0,80 · 81,0 → 0,75 · 85,2 → 0,72 · 89,8 → 0,70 | 70 = 29 · 81 = 81 · 85 = 92 |
| **Schlafdauer** | Ø Gesamtschlafzeit (h) | 5,54 → 1 · 6,34 und 6,82 → 0,825 · 7,28–9,0 → 0,76 · 11 → 1 | 6 h = 41 · 7 h = 80 · 8 h = 100 · 10 h = 50 |

- VO2max-Perzentil: Normalverteilung nach HUNT 3 mit Mittel 54,4 (Männer) bzw. 43,0 ml/kg/min (Frauen) bei 25 Jahren, minus
  0,35 je Lebensjahr, SD 8,4 bzw. 7,7. Die SD ist über alle Alter konstant angenommen, im Alter dürfte sie kleiner sein.
- Schlafdauer: Die Quintile 2 und 3 (HR 0,82 und 0,83) sind zu 0,825 gemittelt, damit die Kurve monoton fällt (isotonische Glättung).
- Quelle der VO2max: Garmin-Wert aus dem Connect-Export, wenn er höchstens 60 Tage alt ist (gegen Labor validiert), sonst Gapmins
  Schätzung (Median der letzten bis zu 8 Läufe aus 90 Tagen, mind. 3), sonst ein Garmin-Wert bis 365 Tage.

### 2.2 Gewichte
Kennzahlen, die dasselbe messen (Schritte und Intensitätsminuten, SRI und Dauer), bilden eine **Domäne**. Das Gewicht einer
Domäne ist proportional zum log-Hazard-Kontrast der stärksten Quelle darin. So zählen Aktivitätsmaße nicht doppelt.

| Domäne | Kontrast (Quelle) | ln HR | Gewicht | Kennzahlen (Anteil in der Domäne) |
|---|---|---:|---:|---|
| **Fitness** | hoch vs. niedrig, HR 0,47 (Lang 2024) | 0,755 | **34 %** | VO2max (100 %) |
| **Aktivität** | Q4 vs. Q1 Schritte, HR 0,47 (Paluch 2022) | 0,755 | **34 %** | Schritte (54 %), Intensitätsminuten (46 %) |
| **Herz** | Ruhepuls > 80 vs. niedrigste Kategorie, RR 1,45 (Zhang 2016) | 0,372 | **16 %** | Ruhepuls (100 %) |
| **Schlaf** | SRI Q5 vs. Q1, HR 0,70 (Windred 2024) | 0,357 | **16 %** | SRI (57 %), Dauer (43 %) |

- Domänengewichte: 0,755 / 0,755 / 0,372 / 0,357 von 2,239, auf ganze Prozent gerundet (Rest nach größtem Bruchteil).
- Anteile in der Domäne ebenfalls nach ln HR: Schritte 0,755 gegen MVPA 0,654 (Ekelund 2019, Q4 vs. Q1); SRI 0,357 gegen
  Dauer 0,274 (Windred 2024, Q5 vs. Q1).
- Die Kontraste sind nicht gegenseitig adjustiert. Fitness, Aktivität und Ruhepuls hängen zusammen; der Index ist deshalb keine
  Risikoschätzung, sondern eine gewichtete Einordnung. Absolute Aussagen („x % weniger Risiko“) leitet Gapmin daraus nicht ab.

### 2.3 Fenster und Mindestdaten
| Kennzahl | Fenster | Mindestens |
|---|---|---|
| Schritte, Intensitätsminuten | 28 vollständige Tage (heute zählt nicht), Tage mit Schritten und ≥ 10 h Tragezeit (ohne Minutenwerte: Garmin-Tageswert) | 14 Tage |
| Ruhepuls | 28 Tage, Median | 14 Tage |
| SRI | Mittel der Nacht-SRI der letzten 28 Tage | 3 Werte |
| Schlafdauer | Nächte der letzten 28 Tage | 10 Nächte |
| VO2max | siehe 2.1 | Alter und Geschlecht bekannt |

Alter und Geschlecht kommen aus Gadgetbridge (Tabelle `USER`) und lassen sich unter Daten ändern.

### 2.4 Gesamtwert und Einordnung
`GLI = Σ_d W_d · S_d / Σ W_d` über die Domänen mit Daten, `S_d = Σ a_k · s_k / Σ a_k` über die Kennzahlen mit Daten.
**Datenabdeckung** = Σ W_d · (Σ a_k mit Daten). Unter 50 % zeigt Gapmin keinen Index.

| Bereich | Einordnung |
|---|---|
| 85–100 | Sehr gut |
| 70–84 | Gut |
| 50–69 | Mittel |
| < 50 | Ausbaufähig |

Die Grenzen sind gesetzt, nicht validiert. Lesbar ist der Index so: „Meine Werte erreichen 72 % des Risikovorteils, den die Studien
zwischen ungünstigen und günstigen Niveaus fanden, gewichtet nach der Evidenz.“

### 2.5 Hebel
Für jede Kennzahl rechnet Gapmin den Index mit dem nächsten Zielwert neu und zeigt die drei größten Gewinne, z. B.
„Schritte 5 400 → 7 000/Tag: +3,1“. Ziele: nächste Stützstelle der Kurve (Schritte, Intensitätsminuten, SRI, Dauer), Ruhepuls −5 bpm,
VO2max +3,5 ml/kg/min (1 MET, Lang 2024).

### 2.6 Weitere Kennzahlen (nicht im Index)
| Kennzahl | Berechnung | Einordnung |
|---|---|---|
| **Fitnessalter** | Alter, in dem das HUNT-Mittel der eigenen VO2max entspricht: 25 + (54,4 − VO2max)/0,35 (Frauen 43,0) | Konzept der NTNU (Nes et al.), auch Grundlage des Garmin-Fitnessalters |
| **VO2max-Perzentil und Gruppe** | siehe 2.1 | Gruppen nach Mandsager 2018: niedrig, unterdurchschnittlich, überdurchschnittlich, hoch, Elite |
| **Peak-30-Kadenz** | Mittel der 30 schrittstärksten Minuten je Tag, Ø über 28 Tage (Tage mit ≥ 1 000 Schritten) | del Pozo Cruz 2022; gesunde Erwachsene > 70 Schritte/min |
| **Zügige Minuten** | Minuten mit ≥ 100 Schritten/min pro Tag | moderate Intensität (Tudor-Locke 2018/2019) |
| **Aktive Tage** | Tage mit ≥ 7 000 Schritten in den letzten 28 Tagen | Knick der Kurve nach Ding 2025 |
| **Ruhepuls-Verlauf** | Median 28 Tage gegen denselben Zeitraum ein Jahr (sonst 90 Tage) zuvor | Nauman 2011: Anstieg = Warnzeichen |
| **Nächtlicher Pulsabfall** | Ø (1 − Schlaf-HF / Tages-HF) der Nächte | < 10 % = „non-dipping“ (Ben-Dov 2007) |
| **HRV** | geometrisches Mittel der Nacht-HRV, 28 Tage | nur Verlauf, keine Norm (§ 1.5) |

Kadenz aus Gadgetbridge: Ein Datensatz kann die Schritte mehrerer Minuten enthalten. Gapmin verteilt sie gleichmäßig auf die
Minuten seit dem letzten gemessenen Datensatz (höchstens 15 Minuten, längere Lücken zählen nicht). Das glättet Spitzen,
die Peak-30-Kadenz fällt dadurch eher zu niedrig aus.

### 2.7 Darstellung
- **Heute**: Index als Ring direkt unter dem Tageswähler, vier Segmente in Domänenfarbe, Länge = Gewicht, Füllung = Domänenscore.
  Darunter die vier Domänen und der größte Hebel. Antippen öffnet die Detailansicht.
- **Detailansicht**: Ring, Einordnung, Abdeckung, Δ zu vor 28 und 90 Tagen; Verlauf (Index und Domänen); Herleitung je Domäne mit
  allen Eingangswerten, Teilscores, Formel und Quelle; Hebel; weitere Kennzahlen; Hinweis auf fehlendes Alter oder Geschlecht.
- **Trends**: Index als Messgröße der Langzeittrends.

### 2.8 Grenzen
- Alle Zusammenhänge sind Beobachtungsdaten. Sie zeigen Risikomarker, keine bewiesenen Ursachen. Kausal am besten gestützt sind
  Bewegung und Fitness.
- Die Kohorten waren im Mittel älter (UK Biobank etwa 62 Jahre). Für junge Erwachsene sind absolute Risiken klein, die Richtung
  der Zusammenhänge gilt aber über alle Altersgruppen.
- Rauchen, Blutdruck, Blutfette, Blutzucker, Ernährung und Gewicht fehlen. Sie gehören zu den wichtigsten Faktoren (Life's
  Essential 8), die Uhr misst sie nicht.
- Messfehler der Uhr (VO2max ± 5–8 %, Schlafphasen, Ruhepuls) gehen ungefiltert ein. Aussagekräftig sind Verläufe über Monate.

---

## 3. Quellen

- Lang JJ, Prince SA, Merucci K et al. Cardiorespiratory fitness is a strong and consistent predictor of morbidity and mortality among adults: an overview of meta-analyses representing over 20.9 million observations from 199 unique cohort studies. *Br J Sports Med* 2024;58(10):556–566. doi:10.1136/bjsports-2023-107849
- Comparison of objectively measured and estimated cardiorespiratory fitness to predict all-cause and cardiovascular disease mortality in adults: a systematic review and meta-analysis of 42 studies representing 35 cohorts and 3.8 million observations. *J Sport Health Sci* 2024. doi:10.1016/j.jshs.2024.100986
- Mandsager K, Harb S, Cremer P, Phelan D, Nissen SE, Jaber W. Association of cardiorespiratory fitness with long-term mortality among adults undergoing exercise treadmill testing. *JAMA Netw Open* 2018;1(6):e183605. doi:10.1001/jamanetworkopen.2018.3605
- Nes BM, Vatten LJ, Nauman J, Janszky I, Wisløff U. A simple nonexercise model of cardiorespiratory fitness predicts long-term mortality. *Med Sci Sports Exerc* 2014;46(6):1159–1165. doi:10.1249/MSS.0000000000000219
- Loe H, Rognmo Ø, Saltin B, Wisløff U. Aerobic capacity reference data in 3816 healthy men and women 20–90 years. *PLoS One* 2013;8(5):e64319. doi:10.1371/journal.pone.0064319
- Validierung Garmin-VO2max: fēnix 6 (MAPE 7,05 %), PubMed 39797066; Forerunner 245 und YoYo-IR2 (MAPE 5,58 % / 1,06 %), PMC11149075; Forerunner 245 bei hoch und moderat trainierten Ausdauersportlern, *Eur J Appl Physiol* 2025, doi:10.1007/s00421-025-05923-x
- Ding D et al. Daily steps and health outcomes in adults: a systematic review and dose-response meta-analysis. *Lancet Public Health* 2025;10(8):e668–e681. doi:10.1016/S2468-2667(25)00164-1
- Paluch AE et al. Daily steps and all-cause mortality: a meta-analysis of 15 international cohorts. *Lancet Public Health* 2022;7(3):e219–e228. doi:10.1016/S2468-2667(21)00302-9
- del Pozo Cruz B, Ahmadi MN, Lee IM, Stamatakis E. Prospective associations of daily step counts and intensity with cancer and cardiovascular disease incidence and mortality and all-cause mortality. *JAMA Intern Med* 2022;182(11):1139–1148. doi:10.1001/jamainternmed.2022.4000
- Saint-Maurice PF et al. Association of daily step count and step intensity with mortality among US adults. *JAMA* 2020;323(12):1151–1160. doi:10.1001/jama.2020.1382
- Tudor-Locke C et al. How fast is fast enough? Walking cadence (steps/min) as a practical estimate of intensity in adults: a narrative review. *Br J Sports Med* 2018;52(12):776–788. doi:10.1136/bjsports-2017-097628; Tudor-Locke C et al. Walking cadence (steps/min) and intensity in 21–40 year olds: CADENCE-adults. *Int J Behav Nutr Phys Act* 2019;16:8. doi:10.1186/s12966-019-0769-6
- Bull FC et al. World Health Organization 2020 guidelines on physical activity and sedentary behaviour. *Br J Sports Med* 2020;54:1451–1462. doi:10.1136/bjsports-2020-102955
- Arem H et al. Leisure time physical activity and mortality: a detailed pooled analysis of the dose-response relationship. *JAMA Intern Med* 2015;175(6):959–967. doi:10.1001/jamainternmed.2015.0533
- Lee DH et al. Long-term leisure-time physical activity intensity and all-cause and cause-specific mortality: a prospective cohort of US adults. *Circulation* 2022;146(7):523–534. PMC9378548
- Ekelund U et al. Dose-response associations between accelerometry measured physical activity and sedentary time and all cause mortality: systematic review and harmonised meta-analysis. *BMJ* 2019;366:l4570. doi:10.1136/bmj.l4570
- Stamatakis E et al. Association of wearable device-measured vigorous intermittent lifestyle physical activity with mortality. *Nat Med* 2022;28(12):2521–2529. doi:10.1038/s41591-022-02100-x
- Zhang D, Wang W, Li F. Resting heart rate and all-cause and cardiovascular mortality in the general population: a meta-analysis. *CMAJ* 2016;188(3):E53–E63. doi:10.1503/cmaj.150535
- Aune D et al. Resting heart rate and the risk of cardiovascular disease, total cancer, and all-cause mortality – a systematic review and dose-response meta-analysis of prospective studies. *Nutr Metab Cardiovasc Dis* 2017;27(6):504–517. PubMed 28552551
- Nauman J, Janszky I, Vatten LJ, Wisløff U. Temporal changes in resting heart rate and deaths from ischemic heart disease. *JAMA* 2011;306(23):2579–2587. doi:10.1001/jama.2011.1826
- Quer G et al. Inter- and intraindividual variability in daily resting heart rate and its associations with age, sex, sleep, BMI, and time of year: retrospective, longitudinal cohort study of 92,457 adults. *PLoS One* 2020;15(2):e0227709. PMC7001906
- Jarczok MN et al. Heart rate variability in the prediction of mortality: a systematic review and meta-analysis of healthy and patient populations. *Neurosci Biobehav Rev* 2022;143:104907. PubMed 36243195
- Qiu S et al. Heart rate recovery and risk of cardiovascular events and all-cause mortality: a meta-analysis of prospective cohort studies. *J Am Heart Assoc* 2017;6(5):e005505. doi:10.1161/JAHA.117.005505
- Windred DP, Burns AC, Lane JM, Saxena R, Rutter MK, Cain SW, Phillips AJK. Sleep regularity is a stronger predictor of mortality risk than sleep duration: a prospective cohort study. *Sleep* 2024;47(1):zsad253. doi:10.1093/sleep/zsad253
- Cribb L et al. Sleep regularity and mortality: a prospective analysis in the UK Biobank. *eLife* 2023;12:RP88359. doi:10.7554/eLife.88359
- Shen X, Wu Y, Zhang D. Nighttime sleep duration, 24-hour sleep duration and risk of all-cause mortality among adults: a meta-analysis of prospective cohort studies. *Sci Rep* 2016;6:21480. doi:10.1038/srep21480
- Yin J et al. Relationship of sleep duration with all-cause mortality and cardiovascular events: a systematic review and dose-response meta-analysis of prospective cohort studies. *J Am Heart Assoc* 2017;6(9):e005947. doi:10.1161/JAHA.117.005947
- Lauderdale DS, Knutson KL, Yan LL, Liu K, Rathouz PJ. Self-reported and measured sleep duration: how similar are they? *Epidemiology* 2008;19(6):838–845. doi:10.1097/EDE.0b013e318187a7b0
- Watson NF et al. Recommended amount of sleep for a healthy adult: AASM/SRS consensus. *Sleep* 2015;38(6):843–844. doi:10.5665/sleep.4716
- Feng H et al. Association between accelerometer-measured amplitude of rest–activity rhythm and future health risk: a prospective cohort study of the UK Biobank. *Lancet Healthy Longev* 2023. PubMed 37148892
- Ben-Dov IZ et al. Blunted heart rate dip during sleep and all-cause mortality. *Arch Intern Med* 2007;167(19):2116–2121. doi:10.1001/archinte.167.19.2116
- Lloyd-Jones DM et al. Life's Essential 8: updating and enhancing the American Heart Association's construct of cardiovascular health. *Circulation* 2022;146(5):e18–e43
- Ma H et al. Cardiovascular health and life expectancy among adults in the United States. *Circulation* 2023;147(15):1137–1146. doi:10.1161/CIRCULATIONAHA.122.062457
- Viallon V et al. On the use of the healthy lifestyle index to investigate specific disease outcomes. *Sci Rep* 2024;14:16330. doi:10.1038/s41598-024-66772-w
- Ross R et al. Importance of assessing cardiorespiratory fitness in clinical practice: a case for fitness as a clinical vital sign. *Circulation* 2016;134(24):e653–e699
