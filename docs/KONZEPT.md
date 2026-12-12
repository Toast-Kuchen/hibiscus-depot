# Konzept: Depot-Plugin

Stand: Entwurf, Hülle angelegt. Alles unter "Offene Entscheidungen" ist noch nicht festgelegt.

## Ziele

- Depotwert und Depotverlauf in Hibiscus anzeigen, ohne den Depot-Viewer.
- Fokus: ETFs, wenige Depotbanken.
- Der Depotwert fließt als eigene Zeile in die Vermögensentwicklung des Cockpits ([hibiscus-auswertung](https://github.com/Toast-Kuchen/hibiscus-auswertung)).

## Regeln

1. **Keine eigenen Buchungen.** Buchungen kommen ausschließlich aus den Umsätzen des Verrechnungskontos in Hibiscus. Das Depot-Plugin legt keine Umsätze an. (Der Depot-Viewer hat jede Order zusätzlich als Umsatz auf dem Depotkonto angelegt; das ist nach dem Code die wahrscheinliche Ursache der Doppelzählungen.)
2. **Im Depot nur Bestand und Tageskurse.** Der Depotwert ist Stückzahl mal Kurs je Stichtag.
3. **Nichts erfinden.** Fehlt ein Kurs, zeigt das Plugin den letzten bekannten Kurs mit Datum. Kein stilles Auffüllen.
4. **Echte Daten bleiben lokal.** Das Repository enthält nur Code und erfundene Beispieldaten.

## Wertpapiere

Pro Wertpapier: ISIN (Pflicht), WKN (optional), Name, Währung und eine Liste von Handelsplätzen mit **Symbol je Kursquelle** (z. B. ein Börsensymbol für Xetra). Die ISIN allein reicht für viele Kursquellen nicht, deshalb werden die Symbole mitgeführt.

Symbole aus der ISIN: über OpenFIGI (kostenlos, ohne Schlüssel mit niedriger Abrufrate). Das Ergebnis wird gespeichert und von Hand korrigierbar gemacht.

## Kursquellen (austauschbar)

Jede Quelle liefert zu einem Wertpapier den Tageskurs. Vorgesehene Reihenfolge:

1. **FinTS-Depotabfrage:** Der Kurs kommt zusammen mit dem Bestand (HBCI4Java liefert ISIN, WKN, Name, Kurs, Stückzahl und Depotwert). Je Bank unterschiedlich unterstützt.
2. **Stooq (CSV-Download):** kostenlos, einfaches Format. Noch nicht getestet.
3. **Yahoo Finance (Chart-Schnittstelle):** inoffiziell, kann ohne Vorwarnung ausfallen oder gesperrt werden; nur für den persönlichen Gebrauch.
4. **CSV-Import oder manuelle Eingabe** als Rückfall.

Die Quelle jedes gespeicherten Kurses wird mit abgelegt, damit nachvollziehbar bleibt, woher eine Zahl stammt.

## Bestand (Stückzahlen)

- **Phase 1:** von Hand erfassen (ISIN, Stückzahl, Stichtag). Änderungen (Kauf, Verkauf, Sparplan) werden als neuer Stichtag eingetragen.
- **Phase 2:** Übernahme per FinTS-Bestandsabruf für Banken, die ihn anbieten.
- **Historie:** Die bisherigen händischen Absolutwerte bleiben als Historie bis zu einem Stichtag stehen. Ab dem Stichtag rechnet das Plugin Stückzahl mal Kurs. So muss die Vergangenheit nicht neu erfasst werden.

## Datenhaltung (offene Entscheidung)

| Variante | Vorteil | Nachteil |
|---|---|---|
| Eigene Tabellen (Präfix `depot_`) in der Hibiscus-Datenbank | Ein Backup, pro Jameica-Umgebung automatisch getrennt | Schema-Änderungen brauchen eigene Update-Skripte |
| Eigene Datei-Datenbank im Plugin-Arbeitsordner | Unabhängig von Hibiscus | Eigenes Backup nötig, Umgebungen getrennt zu halten ist Handarbeit |

Tendenz: eigene Tabellen in der Hibiscus-Datenbank (wie es auch der Depot-Viewer macht, aber ohne Umsätze zu schreiben).

## Verbindung zum Cockpit (offene Entscheidung)

Das Cockpit braucht je Tag einen Depotwert. Möglichkeiten: das Cockpit liest die Depot-Tabellen direkt, oder das Depot-Plugin stellt einen kleinen Dienst bereit. Festlegen, sobald beide Seiten mit echten Daten laufen.

## Phasen

| Phase | Inhalt |
|---|---|
| 0 | Hülle: Menüpunkt, Platzhalteransicht, Build und Repository (erledigt) |
| 1 | Wertpapiere und Positionen von Hand, Kurse über Stooq/Yahoo, Depotwert heute |
| 2 | Verlauf, Historie bis Stichtag, Einbindung ins Cockpit |
| 3 | FinTS-Bestandsabruf für die Depotbanken, die es können |

## Nicht-Ziele (vorerst)

Keine Orderausführung, keine Steuerberechnung (Vorabpauschale, Teilfreistellung), keine Kursprognosen, keine Umsatzerzeugung.

## Offene Fragen an den Nutzer

1. Welche Depotbanken sind betroffen, und ist dort ein FinTS-Depotabruf in Hibiscus eingerichtet?
2. Wo stehen die heutigen händischen Depotwerte (Buchungen oder Salden auf einem Depotkonto, oder woanders)?
3. Ab welchem Stichtag soll die Berechnung die händischen Werte ablösen?
4. Wie viele Wertpapiere sind es ungefähr, und gibt es Sparpläne?
