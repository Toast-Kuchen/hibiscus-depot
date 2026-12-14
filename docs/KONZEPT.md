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
3. **Trade Republic:** Import des Transaktions-Exports (CSV), solange es keine offizielle Schnittstelle gibt; Einzelheiten in [TRADE-REPUBLIC.md](TRADE-REPUBLIC.md). Bestand und Bargeld werden aus den Zeilen gerechnet.
4. **Kurs-Nachholer, falls eine Quelle keinen Kurs liefert:** Stooq (CSV-Download, kostenlos), Yahoo Finance (inoffiziell, kann ausfallen, nur für den persönlichen Gebrauch), EZB-Referenzkurse für Wechselkurse. Symbole aus der ISIN über OpenFIGI (kostenlos, ohne Schlüssel mit niedriger Abrufrate), gespeichert und von Hand korrigierbar.
5. **CSV-Import oder manuelle Eingabe** als Rückfall.

Die Quelle jedes gespeicherten Kurses wird mit abgelegt, damit nachvollziehbar bleibt, woher eine Zahl stammt.

## Einbindung in Hibiscus (FinTS)

- Der Abruf läuft als **Synchronisierungs-Auftrag der FinTS-Synchronisierung von Hibiscus** (`SynchronizeJobProvider`, `HBCISynchronizeJob`, `AbstractHBCIJob`). Damit gelten derselbe Bankzugang und dieselbe PIN- und TAN-Abfrage wie bei jedem anderen Abruf; das Plugin speichert und sieht keine Zugangsdaten.
- Der Auftrag ist **nicht** Teil von "Alle Konten abrufen", sondern wird nur gezielt aus der Depot-Ansicht gestartet.
- Jameica lädt Plugins in einen gemeinsamen Classloader. Hibiscus findet den Provider deshalb über seine Klassensuche von selbst, ohne Eingriff in Hibiscus.
- Das Depotkonto ist ein Konto in Hibiscus (Kontotyp Wertpapierdepot) oder ein beliebiges Online-Konto der Bank mit einer abweichenden Depotnummer.

## Bestand (Stückzahlen)

- **Phase 1 (Probeabruf):** Bestand wurde nur angezeigt (0.3 bis 0.6).
- **Seit 0.7:** Der Abruf wird als Stand gespeichert.
- **Danach:** Bestand wird per Abruf übernommen (comdirect, IBKR); manuelle Eingabe für Quellen ohne Abruf. Änderungen (Kauf, Verkauf, Sparplan) erscheinen durch den nächsten Abruf, nicht durch eigene Buchungen.
- **Historie:** Die bisherigen händischen Absolutwerte bleiben als Historie bis zu einem Stichtag stehen (Martim: ab 1.8.2026 löst das Plugin sie ab). Ab dem Stichtag rechnet das Plugin Stückzahl mal Kurs. Der Bestand der Monatsenden ab dem Stichtag kommt aus der Rückrechnung (Abrechnungen), nicht aus Buchungen.

## Datenhaltung (entschieden, umgesetzt in 0.7)

Eigene Tabellen in der Hibiscus-Datenbank (Martim, 13.12.2026), mit Präfix `hibdepot_`. Ein Backup, pro Jameica-Umgebung automatisch getrennt, keine Umsätze.

- `hibdepot_stand`: ein Abruf je Konto und Kalendertag (`id`, `konto_id`, `tag`, `abgerufen`, `bank_zeit`, `quelle`, `waehrung`, `summe`, `anzahl`, `ohne_kurs`).
- `hibdepot_position`: die Positionen eines Stands (`stand_id`, `nr`, `isin`, `wkn`, `name`, `stueck`, `bestandsart`, `kurs`, `kurs_einheit`, `kurs_zeit`, `kurs_art`, `wert`, `waehrung`).
- `hibdepot_position.klasse` (seit 0.20): der Name der Anlageklasse, die beim Speichern feststand.
- `hibdepot_klasse` (seit 0.20): je Papier (Schlüssel: ISIN, sonst „WKN x“, sonst „Name x“, bei Kryptowerten das Kürzel) die Klasse mit Quelle „Manuell“ oder „Yahoo“. Reihenfolge beim Bestimmen der Klasse: von Hand, dann was die Quelle der Position liefert (Export, Flex), dann die gespeicherte Klasse (Quelle „Flex“, die ein Abruf je Papier merkt, vor „Yahoo“), dann feste Namen (Bargeldzeilen), dann Preis in Prozent oder Bestand als Nennwert (Anleihe), sonst „Nicht zugeordnet“. Namen werden nie ausgewertet.
- Das Anlegen läuft beim Öffnen der Ansicht (`create table if not exists`). Das SQL ist bewusst einfach gehalten (Zahlen als `decimal`, Daten als Text), damit es auf H2, MySQL und PostgreSQL läuft. Getestet sind die H2-Versionen von Jameica 2.12; MySQL und PostgreSQL sind nicht getestet.
- Ein zweiter Abruf am selben Tag ersetzt den früheren Stand (erst neu schreiben, dann den alten löschen). Ein Abruf ohne Positionen wird nicht gespeichert.
- Anteile werden nicht gespeichert, sondern beim Anzeigen berechnet.
- `hibdepot_umsatz`: importierte Käufe und Verkäufe aus den Abrechnungen (Bestandsänderung mit Vorzeichen, Kurs, Einheit "%" bei Anleihen, Ordernummer, Schlüssel gegen doppelten Import). Keine Buchungen.
- `hibdepot_kurs`: je ISIN und Tag ein Kurs mit Quelle (zunächst "Manuell"; später Kursquellen). Er hat bei der Rückrechnung Vorrang vor der Näherung.
- `hibdepot_symbol`: je ISIN und Kursquelle das Symbol, unter dem die Quelle das Papier führt (aus der Suche oder von Hand).
- Stände mit Quelle "Nachtrag" sind rückgerechnet. Ein Nachtrag ersetzt nie einen echten Abruf desselben Tages, ein echter Abruf ersetzt einen Nachtrag.

## Bargeld getrennt (Martim, 14.12.2026, umgesetzt in 0.25)

Das Bargeld verfälschte Torte, Verteilung und Kurven (bei Interactive Brokers mehr als 90 Prozent des Depots). Entschieden: Bargeld bleibt in jedem Diagramm des Depot-Plugins **ganz draußen** und lässt sich dafür im Cockpit einzeln an- und abwählen.

- **Speicherung:** `hibdepot_stand` hat die Spalte `bargeld` (Teil von `summe`; `summe` bleibt die Summe mit Bargeld, damit das alte Cockpit gleich rechnet). `null` heißt: nicht trennbar (Stand von Hand, Flex-Bericht nur mit Nettovermögen). Beim Start füllt `bargeldNachtragen()` alte Stände aus ihren Positionen nach (Zeilen mit fester Bargeld-Bezeichnung oder Klasse *Bargeld*, in der Währung des Stands); Stände ohne Positionen bleiben `null`. Nachtrag-Stände (rückgerechnet) haben nie Bargeldzeilen und bekommen 0.
- **Wertgröße der Diagramme:** `summe − bargeld` (`StandInfo.getSummeOhneBargeld()`). Im Verlauf entfallen Flex- und CSV-Stände ohne Angabe, sobald das Depot mindestens einen Stand mit Angabe hat; hat es keinen, bleiben alle. Stände von Bank (FinTS), von Hand und Nachträge zählen mit ihrer ganzen Summe.
- **Anzeige:** Positionsliste, Torte, Verteilung, Gewinn und Übersicht ohne Bargeld; neben der Summe der Zusatz mit dem Bargeld. „Bargeld“ ist keine wählbare Klasse mehr.
- **Cockpit ab 0.5:** liest `bargeld` (fehlt die Spalte, weil das Plugin älter ist, gilt alles als Depot) und legt je Depot mit Bargeld ein zweites Pseudo-Konto vom Typ `DEPOTBARGELD` an (Name „<Depot> Bargeld“, Kontonummern ab 2000000 bzw. 2500001 für Platzhalter). Depot plus Bargeld ergeben an jedem Tag die gespeicherte Summe.
- **Cash-Ansichten (Martim, 14.12.2026, 0.26):** Im Depot-Modul stehen in *Ansicht* drei Arten von Einträgen: „Wertpapiere aller Depots“, „Cash aller Depots“ und je Depot mit Cash „<Depot> Cash“ (`BargeldAnsicht`, Nummer `-1000000 - Depotnummer`, damit sie nie mit einem Depot zusammenfallen). Die Daten kommen nur aus `hibdepot_stand.bargeld`: `DepotSpeicher.depotsMitBargeld()` (Bargeld ungleich null), `bargeldVerlauf(depot)` (Euro, ohne Nachträge und Stände ohne Angabe, der spätere Stand eines Tages gilt), `bargeldStaende(depots)` (alle Stände, Nachtrag und „ohne Angabe“ mit Hinweis). `BargeldUebersicht` rechnet die Summe der Euro-Depots mit Angabe und den Anteil am Stand; Fremdwährung, „nicht trennbar“ und Stände älter als 7 Tage tragen einen Hinweis und zählen nicht (Fremdwährung, nicht trennbar) oder mit Hinweis (alt). Benennung in Plugin und Cockpit: „Cash“ (Cockpit-Gruppe „Depot-Cash“).
- **Offen:** Bargeld-Anker (echter Bargeldstand an einem Tag, weil der CSV-Import keinen Anfangsbestand kennt) ist nicht gebaut. Bei Trade Republic und Bitpanda stimmt das Bargeld nur, wenn der Export mit der Kontoeröffnung beginnt.

## Löschen (Martim, 14.12.2026, umgesetzt in 0.24)

- **Papier löschen** (Reiter *Positionen*, Reiter *Kurse*): entfernt das Papier aus **einem** Depot: seine Positionen in allen Ständen (Summe, Zahl der Positionen und der Papiere ohne Kurs werden angepasst; ein Stand, der danach keine Position mehr hat, entfällt), seine importierten Umsätze und seine CSV-Zeilen. Gefunden wird es über denselben Schlüssel wie bei den Klassen (ISIN, sonst „WKN x“, sonst „Name x“; Kryptowerte: Kürzel). Bei Trade Republic und Bitpanda werden danach Bestand und Bargeld aus den restlichen Zeilen neu gerechnet (bleiben keine Zeilen, entfallen die berechneten Stände). Das Bargeld ändert sich dadurch, weil die Geldwirkung der gelöschten Zeilen fehlt; die Rückfrage sagt das.
- **Depot leeren** (oben auf der Depot-Seite): löscht alle Stände mit Positionen (auch von Hand und Nachträge), alle Umsätze und alle CSV-Zeilen dieses Depots. Das Depot bleibt in der Liste.
- **Bleibt immer:** Kurse, Symbole und Klassen (sie hängen am Papier und werden depotübergreifend genutzt), Zugangsdaten (Wallet), Einstellungen, die Hibiscus-Konten. Das Cockpit liest die Tabellen und zeigt danach, was übrig ist.
- Es gibt kein Rückgängig. Die Rückfrage nennt die Zahlen; weder „Ja“ noch „Nein“ ist vorbelegt, Esc bricht ab. Technik: `DepotSpeicher.papierVorschau/papierLoeschen/depotVorschau/depotLeeren`, Oberfläche `gui/Loeschen`.

## Saldo des Depotkontos (Martim, 13.12.2026, umgesetzt in 0.9)

Der angezeigte Saldo des Depotkontos in der Hibiscus-Kontenübersicht war veraltet. Das Plugin setzt ihn nach jedem erfolgreichen Abruf auf die Summe des Stands (`Konto.setSaldo`, damit auch das Saldo-Datum). Das Cockpit rechnet seine Monatsendwerte vom aktuellen Kontosaldo rückwärts, deshalb ist der Wert dort wichtig.

- Nur bei vollständiger Summe: alle Positionen mit Kurs, Währung EUR. Sonst bleibt der Saldo unverändert und die Statuszeile sagt warum.
- Abschaltbar mit dem Kontrollkästchen unter dem Abrufknopf (wird gemerkt).
- Risiko 1: Die Saldo-Spalte alter, von Hand gebuchter Umsätze auf dem Depotkonto verschiebt sich, weil Hibiscus sie vom aktuellen Saldo rückwärts rechnet.
- Risiko 2: Ein normaler Hibiscus-Abruf des Kontos kann den Saldo wieder überschreiben. Das Plugin setzt ihn bei jedem eigenen Abruf neu.

## Verbindung zum Cockpit (offene Entscheidung; das Cockpit liest die Tabellen seit 0.4 direkt, ab 0.5 auch das Bargeld)

Das Cockpit braucht je Tag einen Depotwert. Möglichkeiten: das Cockpit liest die Depot-Tabellen direkt, oder das Depot-Plugin stellt einen kleinen Dienst bereit. Festlegen, sobald beide Seiten mit echten Daten laufen. Das Cockpit ignoriert Depotkonten und Umsätze mit dem Kommentar "Automatisch erzeugt von DepotViewer".

## Phasen

| Phase | Inhalt | Stand |
|---|---|---|
| 0 | Hülle: Menüpunkt, Platzhalteransicht, Build und Repository | erledigt (0.2) |
| 1 | **Probeabruf comdirect:** Knopf in der Depot-Ansicht, Bestand per FinTS holen und anzeigen, nichts speichern. Positionsmodell als Grundlage | erledigt (0.3 bis 0.6) |
| 2 | Speicherung (Positionen, Kurse mit Quelle und Datum), Tabelle mit Stück, Kurs, Wert und Prozentanteil mit Balken, Summe, Liste der Stände | **0.7** (Probe in 0.6 erfolgreich) |
| 2b | Nachtrag: Abrechnungen importieren (xlsx, csv), Bestand rückwärts auf Monatsenden rechnen, Kurse aus Abrechnung als Näherung oder von Hand | **0.8** |
| 3 | Interactive Brokers: Flex Query, Token lokal, Abruf, Abbildung auf Positionen | **0.14** (Nettovermögen und offene Positionen; Anleitung in IBKR-FLEX.md) |
| 4 | Trade Republic: Import des Transaktions-Exports (CSV), Bestand und Bargeld aus den Zeilen gerechnet | **0.19** (Verkäufe und seltene Zeilenarten nicht an echten Daten geprüft; siehe TRADE-REPUBLIC.md) |
| 4b | Bitpanda: Import des Handelsverlaufs (CSV) auf demselben Unterbau; Kryptowerte wie Wertpapiere, Schlüssel ist das Kürzel | **0.19** (Verkäufe, Auszahlungen und Krypto-Ein-/Auszahlungen nicht an echten Daten geprüft; siehe BITPANDA.md) |
| 5a | Gesamtsumme, Tortendiagramm, Saldo des Depotkontos in Hibiscus, Kursquelle Yahoo mit Kurstest (Tageskurse in EUR, Kurs bis 7 Tage vor dem Stichtag) | **0.9** |
| 5b | Einstandskurs aus dem Depotabruf (falls die Bank ihn liefert), Gewinn/Verlust | geplant (0.10) |
| 5c | Entwicklung des Gesamtdepots als Liniendiagramm, Kursdiagramm je Position mit Zeitraum, Drill-down | geplant (1.0) |
| 5d | Einbindung ins Cockpit (Zeile Depotwert) | offen |

## Nicht-Ziele (vorerst)

Keine Orderausführung, keine Steuerberechnung (Vorabpauschale, Teilfreistellung), keine Kursprognosen, keine Umsatzerzeugung, keine KI-Anbindung.

## Offene Fragen an den Nutzer

1. Wo stehen die heutigen händischen Depotwerte (Buchungen oder Salden auf einem Depotkonto, oder woanders)? Für den Cockpit-Schritt zu klären (der Stichtag ist 1.8.2026).
2. Yahoo als Kursquelle: Zugriff und Symbolzuordnung am echten Rechner prüfen (Kurstest in 0.9). Die Schnittstelle ist inoffiziell und nur für den privaten Gebrauch gedacht.
3. Plugin-Lizenz: vorläufig "GPL v2" (passt zu Hibiscus und HBCI4Java), noch nicht endgültig festgelegt.
