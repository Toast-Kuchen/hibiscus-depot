# Trade Republic: Import der Transaktionen (CSV)

Stand: 13.12.2026, gebaut in Version 0.19. Das Depot „Trade Republic“ wird aus dem **Transaktions-Export** (CSV-Datei) von Trade Republic befüllt. Trade Republic bietet keine Schnittstelle für Programme an; das Plugin verbindet sich nie mit Trade Republic. Die Datei wird nur auf diesem Rechner gelesen.

## Ablauf

1. Transaktionen aus der App oder dem Web-Konto von Trade Republic als CSV exportieren. Den genauen Menüweg nennt dieses Dokument bewusst nicht; er ändert sich bei Trade Republic ohne Vorwarnung. Beim ersten Mal den **ganzen Zeitraum seit Kontoeröffnung** exportieren (siehe „Grenzen“), später genügt der Zeitraum seit dem letzten Import.
2. Hibiscus → Depot → Ansicht „Trade Republic“ → **CSV importieren …** (der Knopf steht oben auf der Seite und im Reiter *Import*).
3. Optional: Im Reiter *Kurse* den Kurstest und **Kurse holen** ausführen. Danach bewertet das Plugin den Bestand automatisch mit den neuesten Kursen neu. Der Knopf **Neu bewerten** im Reiter *Import* macht dasselbe von Hand.

Mehrfach importieren ist unschädlich: Eine Zeile mit einer Transaktionskennung (Spalte `transaction_id`), die schon gespeichert ist, wird übersprungen. Überlappende Zeiträume sind also kein Problem.

## Reiter

Wie bei den anderen Depots: *Positionen*, *Verteilung*, *Gespeicherte Stände* und *Kurse*, dazu *Import* (statt *Nachtrag*/*Import* der Bankdepots und *Zugang* bei Interactive Brokers). Einen *Nachtrag* gibt es nicht, weil die Historie schon in den Zeilen des Exports steckt.

## Was aus der Datei wird

Der Export ist eine **Liste von Buchungen**, keine Aufstellung des Bestands. Das Plugin rechnet daraus:

| Zeilenart (`type`) | Wirkung |
|---|---|
| `BUY`, `FREE_RECEIPT` (Einlieferung) | Bestand des Papiers plus Stückzahl |
| `SELL` | Bestand minus Stückzahl, der Einstandswert sinkt im Verhältnis |
| alle Arten | Bargeld plus (Betrag + Gebühr + Steuer), jeweils mit Vorzeichen |
| `DIVIDEND` | nur Bargeld; die Stückzahl in der Zeile ist der Bestand am Zahltag und ändert nichts |
| andere Art mit Stückzahl | Bestand unverändert, nur Bargeld; das Plugin meldet die Zeilen beim Import |

- **Bargeld** steht als eigene Zeile „Verrechnungskonto (Bargeld)“ in den Positionen (ohne ISIN), damit der Gesamtwert mit dem Depotwert in der App vergleichbar ist. Es wird **gerechnet**, nicht aus der Datei gelesen.
- **Papiere** sind über die ISIN gekennzeichnet. Bei Kryptowerten steht im Export nur das Kürzel; der interne Code der Bank (beginnt mit `XF`) steht in der Beschreibung von Kaufzeilen. **Schlüssel eines Kryptowerts ist sein Kürzel in Großbuchstaben** (so läuft dieselbe Münze bei Trade Republic und Bitpanda in „Alle Depots“ zu einem Papier zusammen, siehe [BITPANDA.md](BITPANDA.md)). Der Code der Bank wird gespeichert und nur dann Schlüssel, wenn eine Zeile gar kein Kürzel hat. Es werden keine Codes erfunden.
- **Anlageklasse:** aus der Spalte `asset_class` des Exports: `STOCK` = Aktien, `CRYPTO` = Krypto (weitere Werte wie `FUND`, `BOND` und `DERIVATIVE` sind eingebaut, aber nicht an echten Daten geprüft). Ist die Spalte leer oder unbekannt, bleibt das Papier „Nicht zugeordnet“, bis du es im Reiter *Verteilung* von Hand zuordnest oder Yahoo beim Kurse holen den Typ nennt. Das Verrechnungskonto ist *Bargeld*.
- **Gespeicherte Stände:** je Tag mit Buchungen ein Stand (Summe aus Papieren und Bargeld) und ein Stand für heute; **seit 0.20 enthält jeder Tag seine Positionen** (bis 0.19 nur der neueste; ältere Stände füllen sich beim nächsten Import oder Neubewerten), damit sich der Gesamtverlauf nach Papier und Klasse aufteilen lässt. Ein früherer Tag, an dem ein Papier im Bestand keinen Kurs hat oder ein Bestand negativ wäre, wird nicht gespeichert. Das Plugin ersetzt dabei nur Stände mit der Quelle „CSV“; Stände von Hand und Nachträge an anderen Tagen bleiben.
- **Kurs eines Papiers an einem Tag:** der jüngere von (a) dem letzten Kurs aus einer Zeile des Exports (Kauf, Verkauf, Einlieferung) bis zu diesem Tag und (b) dem letzten gespeicherten Kurs (Yahoo oder von Hand) bis zu diesem Tag; bei gleichem Tag gilt der gespeicherte. Die Herkunft und das Datum stehen in der Spalte *Hinweis*. Kurse in anderer Einheit als Euro werden nicht benutzt. Nichts wird geschätzt: Ohne Kurs steht das Papier ohne Wert in der Aufstellung und zählt nicht in die Summe.
- **Einstandskurs:** gleitender Durchschnitt der Käufe samt Gebühren (Einlieferungen zum Marktkurs der Zeile), in Euro.
- **Kryptowerte bei Yahoo:** Beim Neubewerten legt das Plugin für jeden Kryptowert, für den noch kein Yahoo-Symbol gespeichert ist, das Symbol `KÜRZEL-EUR` an (zum Beispiel `AAA-EUR`). Ein eingetragenes Symbol wird nie überschrieben. Ob Yahoo ein Symbol kennt, zeigt der Kurstest.

## Was gespeichert wird

Tabelle `hibdepot_csv_buchung` in der Hibiscus-Datenbank (gemeinsam mit Bitpanda; die Spalte `konto_id` trennt die Depots): Transaktionskennung, Tag und Zeit, Kategorie, Art, Anlageklasse, Bezeichnung und Kürzel des Papiers (nur bei Zeilen zu einem Papier), Schlüssel, Stückzahl-Änderung, Kurs, Betrag, Gebühr, Steuer. **Nicht gespeichert** werden Namen und IBAN von Gegenparteien (bei Ein- und Auszahlungen), Beschreibungen und Verwendungszwecke. Das Plugin legt keine Umsätze in Hibiscus an.

## Grenzen und was nicht geprüft ist

- **Beginnt die Datei nicht mit der Kontoeröffnung,** fehlt, was davor war. Dann stimmen Bestand und Bargeld nicht. Das Plugin merkt es nur, wenn dadurch ein Bestand oder das Bargeld **negativ** würde, und meldet es dann.
- **Nur Euro:** Zeilen in anderer Währung werden beim Import übersprungen und gemeldet; es wird nichts umgerechnet.
- **Geprüft** ist das Plugin an einer Musterdatei von Trade Republic mit den Zeilenarten Einzahlung, Kauf (Aktie, Kryptowert), Einlieferung, Dividende, Zinsen, Steuerausgleich und Prämie. Der Bestand und das Bargeld stimmen dort mit einer unabhängigen Rechnung überein. **Nicht an echten Daten geprüft** sind `SELL` und alle anderen Arten (Verkäufe, Teilausführungen, Aktiensplits, Spin-offs, Auszahlungen, Kartenzahlungen): Sie sind nach dem gleichen Muster eingebaut und mit erfundenen Daten getestet, aber nicht mit einem echten Export. Fällt dir bei einem Import eine falsche Zahl auf, stimmt vermutlich eine dieser Annahmen nicht.
- **Das Bargeld** stimmt nur, wenn alle Zeilen des Kontos in der Datei stehen und keine Zeilenart etwas anderes bucht, als die Spalten `amount`, `fee` und `tax` sagen. Ob es mit dem Verrechnungskonto in der App übereinstimmt, solltest du beim ersten Import einmal vergleichen.
- **Kurse** aus dem Export sind Handelspreise des letzten Kaufs oder der Einlieferung und können alt sein; der Reiter *Positionen* nennt das Datum. Aktuelle Kurse kommen nur über den Reiter *Kurse* (Yahoo, inoffiziell).
- **Dezimalstellen:** Stückzahlen sind in den Positionen auf sechs Nachkommastellen gespeichert, die Zeilen selbst auf zehn.

## Regeln

- Echte Exporte, Beträge, Stückzahlen, ISIN und Kürzel gehören nicht in das Repository, nicht in Tests, Dokumente oder Commit-Texte. Tests und Beispiele nutzen erfundene Werte (ISIN-Muster `XX…`, Kürzel `AAA`, Daten 2030).
- Das Plugin enthält keine KI-Anbindung und nutzt nur kostenlose Quellen.
