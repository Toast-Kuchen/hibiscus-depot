# Bitpanda per CSV-Import

Stand: 13.12.2026, gebaut in Version 0.19. Das Depot „Bitpanda“ wird aus dem **Handelsverlauf** (CSV-Datei) von Bitpanda befüllt. Das Plugin verbindet sich nie mit Bitpanda; die Datei wird nur auf diesem Rechner gelesen. Alles andere (Reiter, Stände, Kurse, Verteilung) funktioniert wie beim Depot „Trade Republic“, siehe [TRADE-REPUBLIC.md](TRADE-REPUBLIC.md). Beide Depots teilen sich denselben Unterbau (`CsvQuelle`, `CsvLeser`, `CsvRechner`, Tabelle `hibdepot_csv_buchung` mit der Depotnummer in der Spalte `konto_id`).

## So geht es

1. Bei Bitpanda den Handelsverlauf als CSV exportieren (Transaktionen/Verlauf, Format CSV).
2. Im Plugin das Depot „Bitpanda“ wählen, Reiter *Import*, **CSV importieren …**, Datei wählen.
3. Das Plugin rechnet aus den Zeilen Bestand und Guthaben und speichert je Tag mit Buchungen einen Stand samt Positionen (seit 0.20 für jeden Tag, bisher nur für den neuesten). Derselbe oder ein überlappender Export lässt sich beliebig oft importieren; Zeilen mit bekannter Transaktionskennung werden nicht doppelt gespeichert.

## Das Dateiformat

Die Datei beginnt mit zwei Kopfzeilen (Konto eröffnet am …, Handelsplatz). Die dritte Zeile ist die Spaltenüberschrift; sie steht in der Datei **als ein einziges Feld in Anführungszeichen**, nicht als einzelne Spalten. Das Plugin trennt sie selbst wieder auf, sucht die Überschrift in den ersten zehn Zeilen und liest die Spalten nach ihrem Namen (englische Namen: `Transaction ID`, `Timestamp`, `Transaction Type`, `Amount Fiat`, `Fiat`, `Amount Asset`, `Asset`, `Asset market price`, `Asset class` und weitere). Datenzeilen haben je nach Art 17 oder 18 Felder; fehlende Felder am Ende werden als leer gelesen.

Ein erfundenes Beispiel (Werte frei erfunden, Kürzel `AAA` und `BBB`):

```
Account opened at: 2030-01-01 00:00:00
Venue: Bitpanda
"Transaction ID,Timestamp,""Transaction Type"",In/Out,Amount Fiat,Fiat,Amount Asset,Asset,..."
b-0001,2030-01-05T10:00:00Z,deposit,incoming,100.00,EUR,100.00,EUR,...,Fiat,...
b-0002,2030-01-05T10:05:00Z,buy,incoming,60.00,EUR,0.6,AAA,100,EUR,Cryptocurrency,...
```

## Was das Plugin aus den Zeilen macht

| Zeilenart | Wirkung |
|---|---|
| `deposit` (Euro) | Guthaben plus Betrag |
| `withdrawal` (Euro) | Guthaben minus Betrag |
| `buy` | Bestand plus Menge, Guthaben minus Betrag; Kurs aus dem Marktpreis der Zeile, sonst Betrag durch Menge |
| `sell` | Bestand minus Menge, Guthaben plus Betrag |
| `reward` | Bestand plus Menge; **kein** Guthaben, **kein** Kurs; der Euro-Wert der Zeile ist der Einstandswert |
| `transfer` (auch Staking) | ändert den Bestand nicht; wird nur gezählt und gemeldet |
| alles andere | wird nicht gewertet und mit Art und Anzahl gemeldet |

Kryptowerte sind **Papiere wie alle anderen**: Bestand, Kurs, Wert, Einstandskurs und Anteil an der Verteilung. Sie stehen in der Klasse *Krypto* (aus der Spalte `Asset class`) und tragen ihr Kürzel im Namen, zum Beispiel „Bitcoin (BTC)“.

## Annahmen, die du kennen solltest

- **Die Gebühr steckt im Betrag.** Bei einem Kauf ist `Amount Fiat` der **Gesamtbetrag samt Gebühr**; Menge mal Marktpreis ergibt genau diesen Betrag. Das Plugin zieht die Gebühr deshalb **nicht zusätzlich** ab. An der Musterdatei stimmt das: Einzahlungen und Käufe heben sich zu null auf.
- **Belohnungen** (Rewards, Staking-Erträge) zählen zum Einstandswert mit ihrem **Euro-Wert beim Zufluss**. Dieser Wert ist in der Datei auf Cent gerundet; der daraus gerechnete Kurs ist ungenau (kleine Mengen ergeben sogar glatte, falsche Kurse) und wird deshalb **nie als Kurs** benutzt. Ein Kurs entsteht nur aus Käufen oder aus dem Reiter *Kurse*.
- **Umbuchungen** (`transfer`, zum Beispiel in das Staking und zurück) sind Verschiebungen innerhalb von Bitpanda. Das Plugin prüft je Kürzel, ob eingehende und ausgehende Mengen gleich sind, und meldet es, wenn nicht.
- **Schlüssel einer Münze ist ihr Kürzel** in Großbuchstaben. Hat dieselbe Münze bei Trade Republic dasselbe Kürzel, läuft sie in „Alle Depots“ zu **einem Papier** zusammen (Stück addiert). Das gilt jetzt auch für Trade Republic, wo vorher der interne Code der Bank der Schlüssel war.
- **Kurse:** Ohne Kursabruf ist der Kurs der **letzte Kaufpreis** in der Datei, mit Datum in der Spalte *Hinweis*. Das kann Monate alt sein. Im Reiter *Kurse* ist für jede Münze das Yahoo-Symbol `KÜRZEL-EUR` vorbelegt (zum Beispiel `AAA-EUR`); ein bereits eingetragenes Symbol wird nie überschrieben. Ob Yahoo es kennt, zeigt der Kurstest.
- **Bitpandas eigene Kurs-Schnittstelle** ist keine Option: Die frühere Ticker-Adresse ohne Schlüssel ist abgekündigt, die neue braucht einen API-Schlüssel mit Handelsrecht. Ein solcher Schlüssel gehört weder in dieses Plugin noch in das Repository.
- **Nur Euro:** Zeilen in anderer Währung werden übersprungen und gemeldet.

## Was nicht geprüft ist

- **Geprüft** an einer echten Datei mit den Zeilenarten Einzahlung (Euro), Kauf, Belohnung und Umbuchung. Bestand, Guthaben und Einstand stimmen dort mit einer unabhängigen Rechnung überein.
- **Nicht an echten Daten geprüft:** `sell`, `withdrawal` und Ein- oder Auszahlungen von Kryptowerten. Sie sind nach demselben Muster eingebaut und mit erfundenen Daten getestet. Fällt dir bei einem Import eine falsche Zahl auf, stimmt vermutlich eine dieser Annahmen nicht.
- Die Oberfläche (Reiter, Import-Knopf, Texte) ist übersetzt und gebaut, aber nicht in einem laufenden Jameica ausprobiert.

## Regeln

- Echte Exporte, Beträge, Mengen und Transaktionskennungen gehören nicht in das Repository, nicht in Tests, Dokumente oder Commit-Texte. Tests und Beispiele nutzen erfundene Werte (Kürzel `AAA`, `BBB`, Daten 2030, Kennungen `b-000x`).
- Das Plugin enthält keine KI-Anbindung, nutzt nur kostenlose Quellen und speichert keine Zugangsdaten.
