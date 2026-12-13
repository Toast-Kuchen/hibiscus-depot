# Konzept: Depot-Plugin

Stand: 13.12.2026. Version 0.3 enthält den Probeabruf für comdirect. Was unter "Offene Entscheidungen" steht, ist noch nicht festgelegt.

## Ziele

1. **Aufstellung der Wertpapiere per Abruf:** Stückzahl, aktueller Kurs und Gesamtwert je Position.
2. **Prozentuale Aufschlüsselung** der Anteile (Tabelle, später Kreis- oder Balkendiagramm wie im Cockpit).
3. **Mehrere Banken**, jede als austauschbare Quelle: zuerst comdirect, danach Interactive Brokers, danach Trade Republic.
4. Der Depotwert fließt später als eigene Zeile in die Vermögensentwicklung des Cockpits ([hibiscus-auswertung](https://github.com/Toast-Kuchen/hibiscus-auswertung)).
5. Fokus: ETFs, wenige Depotbanken, ohne den Depot-Viewer.

## Entscheidungen (Martim, 13.12.2026)

- **Einstieg mit comdirect** (FinTS), dann Interactive Brokers (Flex Web Service), Trade Republic offen (keine offizielle Schnittstelle, zuerst Import oder manuell).
- **Keine Kosten:** nur kostenlose Quellen und Schnittstellen.
- **Keine KI im Plugin:** nur gewöhnlicher Code, keine KI-Anbindung.
- **Erst abstimmen, dann bauen.** Der Probeabruf ist der erste Schritt, bevor etwas gespeichert wird.

## Regeln

1. **Keine eigenen Buchungen.** Buchungen kommen ausschließlich aus den Umsätzen des Verrechnungskontos in Hibiscus. Das Depot-Plugin legt keine Umsätze an. (Der Depot-Viewer hat jede Order zusätzlich als Umsatz auf dem Depotkonto angelegt; das ist nach dem Code die wahrscheinliche Ursache der Doppelzählungen.)
2. **Im Depot nur Bestand und Tageskurse.** Der Depotwert ist Stückzahl mal Kurs je Stichtag.
3. **Nichts erfinden.** Fehlt ein Kurs, zeigt das Plugin den letzten bekannten Kurs mit Datum. Kein stilles Auffüllen. Der Probeabruf zeigt leere Felder leer.
4. **Echte Daten bleiben lokal.** Das Repository enthält nur Code und erfundene Beispieldaten. Zugangsdaten, Token und Query-IDs gehören nie ins Repository.

## Gemeinsames Positionsmodell

`hibiscus.depot.model.Position` (seit 0.3, noch ohne Speicherung): ISIN, WKN, Name, Bestand (mit Art: Stück oder Nennwert), Kurs mit Einheit (Währung oder "%"), Kurszeit, Kursart, Kurswert mit Währung, Depot, Stichtag, Quelle. Jede Bank liefert ihre Daten in dieses Modell. Danach rechnen Tabelle, Prozentanteile und Diagramm nur noch mit Positionen und wissen nichts von der Bank.

## Quellen (austauschbar)

Jede Quelle liefert Positionen, möglichst samt Kurs. Reihenfolge:

1. **comdirect per FinTS-Depotabfrage** (Geschäftsvorfall "WPDepotList", Depotaufstellung). Die Antwort enthält je Position ISIN, WKN, Name, Stückzahl und optional Kurs, Kurszeit, Kursart und Kurswert. Je Bank unterschiedlich gefüllt; ob comdirect den Kurs mitschickt, zeigt der Probeabruf.
2. **Interactive Brokers per Flex Web Service**, Einzelheiten in [IBKR-FLEX.md](IBKR-FLEX.md). Liefert Bestand, Marktpreis und Positionswert.
3. **Trade Republic:** Import (CSV) oder manuelle Eingabe, solange es keine offizielle Schnittstelle gibt.
4. **Kurs-Nachholer, falls eine Quelle keinen Kurs liefert:** Stooq (CSV-Download, kostenlos), Yahoo Finance (inoffiziell, kann ausfallen, nur für den persönlichen Gebrauch), EZB-Referenzkurse für Wechselkurse. Symbole aus der ISIN über OpenFIGI (kostenlos, ohne Schlüssel mit niedriger Abrufrate), gespeichert und von Hand korrigierbar.
5. **CSV-Import oder manuelle Eingabe** als Rückfall.

Die Quelle jedes gespeicherten Kurses wird mit abgelegt, damit nachvollziehbar bleibt, woher eine Zahl stammt.

## Einbindung in Hibiscus (FinTS)

- Der Abruf läuft als **Synchronisierungs-Auftrag der FinTS-Synchronisierung von Hibiscus** (`SynchronizeJobProvider`, `HBCISynchronizeJob`, `AbstractHBCIJob`). Damit gelten derselbe Bankzugang und dieselbe PIN- und TAN-Abfrage wie bei jedem anderen Abruf; das Plugin speichert und sieht keine Zugangsdaten.
- Der Auftrag ist **nicht** Teil von "Alle Konten abrufen", sondern wird nur gezielt aus der Depot-Ansicht gestartet.
- Jameica lädt Plugins in einen gemeinsamen Classloader. Hibiscus findet den Provider deshalb über seine Klassensuche von selbst, ohne Eingriff in Hibiscus.
- Das Depotkonto ist ein Konto in Hibiscus (Kontotyp Wertpapierdepot) oder ein beliebiges Online-Konto der Bank mit einer abweichenden Depotnummer.

## Bestand (Stückzahlen)

- **Phase 1 (Probeabruf):** Bestand wird nur angezeigt.
- **Danach:** Bestand wird per Abruf übernommen (comdirect, IBKR); manuelle Eingabe für Quellen ohne Abruf. Änderungen (Kauf, Verkauf, Sparplan) erscheinen durch den nächsten Abruf, nicht durch eigene Buchungen.
- **Historie:** Die bisherigen händischen Absolutwerte bleiben als Historie bis zu einem Stichtag stehen. Ab dem Stichtag rechnet das Plugin Stückzahl mal Kurs. So muss die Vergangenheit nicht neu erfasst werden.

## Datenhaltung (offene Entscheidung)

| Variante | Vorteil | Nachteil |
|---|---|---|
| Eigene Tabellen (Präfix `depot_`) in der Hibiscus-Datenbank | Ein Backup, pro Jameica-Umgebung automatisch getrennt | Schema-Änderungen brauchen eigene Update-Skripte |
| Eigene Datei-Datenbank im Plugin-Arbeitsordner | Unabhängig von Hibiscus | Eigenes Backup nötig, Umgebungen getrennt zu halten ist Handarbeit |

Tendenz: eigene Tabellen in der Hibiscus-Datenbank (wie es auch der Depot-Viewer macht, aber ohne Umsätze zu schreiben). Gespeichert wird erst nach dem Probeabruf und nach Abstimmung.

## Verbindung zum Cockpit (offene Entscheidung)

Das Cockpit braucht je Tag einen Depotwert. Möglichkeiten: das Cockpit liest die Depot-Tabellen direkt, oder das Depot-Plugin stellt einen kleinen Dienst bereit. Festlegen, sobald beide Seiten mit echten Daten laufen. Das Cockpit ignoriert Depotkonten und Umsätze mit dem Kommentar "Automatisch erzeugt von DepotViewer".

## Phasen

| Phase | Inhalt | Stand |
|---|---|---|
| 0 | Hülle: Menüpunkt, Platzhalteransicht, Build und Repository | erledigt (0.2) |
| 1 | **Probeabruf comdirect:** Knopf in der Depot-Ansicht, Bestand per FinTS holen und anzeigen, nichts speichern. Positionsmodell als Grundlage | **0.3** |
| 2 | Auswertung der Probe: welche Felder liefert comdirect? Danach Speicherung (Positionen, Kurse mit Quelle und Datum), Tabelle mit Stück, Kurs, Wert und Prozentanteil, Kreis- oder Balkendiagramm | geplant |
| 3 | Interactive Brokers: Flex Query, Token lokal, Abruf, Abbildung auf Positionen | vorbereitet (Anleitung) |
| 4 | Trade Republic: Import oder manuelle Eingabe | offen |
| 5 | Verlauf, Historie bis Stichtag, Kurs-Nachholer (Stooq, Yahoo, EZB), Einbindung ins Cockpit | geplant |

## Nicht-Ziele (vorerst)

Keine Orderausführung, keine Steuerberechnung (Vorabpauschale, Teilfreistellung), keine Kursprognosen, keine Umsatzerzeugung, keine KI-Anbindung.

## Offene Fragen an den Nutzer

1. Gibt es das comdirect-Depot schon als Konto in Hibiscus (Kontotyp Depot)? Sonst Depotnummer im Probeabruf eintragen.
2. Wo stehen die heutigen händischen Depotwerte (Buchungen oder Salden auf einem Depotkonto, oder woanders)?
3. Ab welchem Stichtag soll die Berechnung die händischen Werte ablösen?
4. Wie viele Wertpapiere sind es ungefähr, und gibt es Sparpläne?
5. Datenhaltung: Hibiscus-Datenbank (Tendenz) oder eigene Datei?
6. Plugin-Lizenz: vorläufig "GPL v2" (passt zu Hibiscus und HBCI4Java), noch nicht endgültig festgelegt.
