# easyBank-Kreditkarte per PDF-Kontoauszug (Depot ab 0.32)

Dieser Import stand bis Version 0.31 im Plugin „Banken und Depot-Cash“ (Bankimport 0.5 und 0.6). Er gehört zu den Importen und liegt deshalb im Depot-Plugin auf der Seite „Importe“ („Depot und Kontoimporte“ → „Importe“, Reiter „easyBank (PDF)“). „Banken und Depot-Cash“ zeigt nur das Cash an, auch das Cash der Karte (Saldo des Offline-Kontos).

## Lesen und Prüfen

Die Bank bietet monatlich einen PDF-Kontoauszug mit echtem Text. Das Plugin liest ihn mit dem PDF-Leser (PDFBox), den Hibiscus selbst mitbringt; es bringt keine eigene Kopie mit. Gelesen wird nur der Bereich zwischen "Alter Saldo vom" und "Neuer Saldo am"; der Abschnitt "Zahlplan" dahinter wiederholt Umsätze und bleibt draußen. Jede Zeile wird erkannt (Kartenbuchung mit Land und Kartennetz, Fremdwährung mit Originalbetrag und Kurs, Erstattung, Aufladung unter "Sonstige Umsätze"); was nicht erkannt wird, steht als Hinweis da. Sicherheitsnetz sind die Kontrollen: Alter Saldo plus Summe der Buchungen muss den Neuen Saldo ergeben, Kreditrahmen plus Neuer Saldo den Verfügungsrahmen, und mehrere Auszüge müssen lückenlos und überschneidungsfrei aneinander anschließen (Neuer Saldo gleich folgender Alter Saldo). Ein Auszug mit unstimmiger Kontrolle wird gezeigt, aber markiert.

Das Plugin sucht unter den Offline-Konten das passende (gleiche Kontonummer, Endung der IBAN oder "easy" im Namen) und bewertet jedes Konto: leer, schließt der Saldo an den Alten Saldo an, stehen die Umsätze vielleicht schon drin. Findet es keines, wird der Knopf "Konto anlegen" aktiv; er fragt nach und legt ein Kreditkartenkonto ohne IBAN an, mit Kontonummer und Bankleitzahl aus dem PDF. Nichts geschieht ohne Rückfrage, und die PDFs werden nur gelesen.

## Eintragen

Der Plan (`Importplan`) rechnet vor dem Schreiben alles durch und sperrt bei jedem Zweifel: nicht bestandene Kontrollen, unbekannte Zeilen, Lücken, Überschneidungen, ein Konto, dessen Saldo nicht an den Alten Saldo des ersten neuen Auszugs anschließt (ein leeres Konto darf Saldo 0,00 oder genau diesen Alten Saldo haben; ein fremder Saldo wird nicht überschrieben), oder ein schon eingetragener Auszug nach einem noch nicht eingetragenen. Schlüssel gegen Doppelbuchungen ist der Auszug als Ganzes (Konto plus Abrechnungszeitraum) in der Tabelle `hibdepot_auszug`; es gibt keine Referenznummern im PDF. Ein Umsatz bekommt: Datum = Belegdatum, Valuta = Buchungsdatum, Gegenkonto-Name = Händler mit Ort und Land, Verwendungszweck = Original und Kurs bei Fremdwährung (sonst Kartennetz oder "Gutschrift Überweisung"), Art = Kartenzahlung, Erstattung oder Aufladung, dazu den Saldo nach dem Umsatz. Vor dem Schreiben wird alles frisch aus Hibiscus gelesen und neu gerechnet; geschrieben wird in einer Transaktion (bei einem Fehler bleibt nichts zurück). Nach dem Schreiben wird der Kontosaldo frisch aus der Datenbank gelesen und muss der Neue Saldo des letzten Auszugs sein, sonst wird er darauf gestellt und das gemeldet. Die PDFs werden danach über die Kontoauszugs-Ablage von Hibiscus gespeichert (Format PDF, Jahr und Monat des Zeitraumsendes); ein Fehler dort macht das Eintragen nicht rückgängig. Kategorien vergibt das Plugin bisher nicht; vorhandene Muster in Hibiscus greifen über Name und Verwendungszweck.

## Altbestand und Update

- Wer mit Bankimport 0.6 schon Auszüge eingetragen hat, bekommt sie hier als „schon eingetragen“ angezeigt: Das Plugin liest zusätzlich die alte Tabelle `hibbankimport_auszug` (nur lesend, nie angelegt, nie verändert; fehlt sie, ist das kein Fehler).
- Reihenfolge: zuerst Depot 0.32, dann Bankimport 0.7. Bis dahin steht der Import in beiden Plugins. **Nach dem Update des Depots nur noch hier eintragen**: Der alte Bankimport kennt die Einträge des Depots nicht und würde denselben Auszug noch einmal eintragen.

## Dateien

`plugin/src/hibiscus/depot/konto/` (Rechnung ohne Oberfläche: Parser, Kontrollen, Kette, Kontosuche, Kontoprüfung, Plan, Register) und `plugin/src/hibiscus/depot/gui/` (EasybankView, EasybankPanel, KontoAnleger, OfflineKontenLeser, UmsatzSchreiber). Tests mit erfundenen Daten (Jahr 2030) in `test/hibiscus/depot/konto/`; die PDF-Prüfung baut ihre Muster-PDF im Test selbst. Keine echten Auszüge im Repository.

## Grenzen

- Es liest nur lokale PDF-Dateien. Kein Netz, keine Zugangsdaten.
- Keine KI im Plugin, keine Kosten.
- Die Oberfläche läuft nur in einem echten Jameica; die Logik hat Tests auf einer Speicher-Datenbank. `KontoAnleger` und `UmsatzSchreiber` sind nur gegen die Quellen von Hibiscus gebaut, nie gelaufen.
- Kategorien und eine Händler-Merkliste folgen später, **nicht in diesem Plugin**: Beschluss vom 14.12.2026, die Zuordnung der Kategorien liegt im Plugin „Banken und Depot-Cash“ (liest den Kategoriebaum von Hibiscus live, wie das Steuer-Plugin). Der Import schreibt die Buchungen ohne Kategorie.
