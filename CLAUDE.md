# Hinweise für die Arbeit an Gapmin

- Vor Änderungen am Import oder an Tageswerten (Schritte, Distanz, Kalorien, Schlaf, Zeitstempel) zuerst
  `docs/GADGETBRIDGE-DATEN.md` lesen. Gadgetbridge speichert vieles als laufende Summen mit Eigenheiten, die schon mehrfach
  zu falschen Werten geführt haben. Neue Erkenntnisse dort ergänzen.
- Änderungen an der Zählung immer an einem echten Export prüfen und mit Gadgetbridges Anzeige und der Uhr vergleichen,
  nicht nur mit den Demo-Daten.
- Kern-Tests (`core/*Test.kt`) laufen ohne Android; ein Release erst auf ausdrücklichen Wunsch.
