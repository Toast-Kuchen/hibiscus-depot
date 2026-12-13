# hibiscus-depot

Depot-Plugin für [Hibiscus](https://www.willuhn.de/products/hibiscus/) (Jameica): Positionen, Tageskurse und Depotwert, ohne Depot-Viewer.

Schwesterprojekt von [hibiscus-auswertung](https://github.com/Toast-Kuchen/hibiscus-auswertung) (Auswertungs-Cockpit). Der Depotwert soll später im Cockpit in der Vermögensentwicklung erscheinen.

## Stand

Version 0.13: **Stand von Hand, Tageskurve, Zeiträume, neue Verteilung.** Im Reiter *Gespeicherte Stände* lässt sich ein Stand von Hand eintragen (Tag und Summe in Euro, ohne Positionen); er ist als "Hand" markiert, ein echter Abruf am selben Tag geht vor, und nur Hand- und Nachtragstände lassen sich dort wieder löschen. Hand-Stände zählen nicht im Gesamtwert der Seite *Alle Depots*, wohl aber in den Diagrammen. Die Entwicklung eines Depots besteht jetzt aus den gespeicherten Ständen und dazwischen **Tageswerten**, die aus Bestand mal gespeichertem Kurs gerechnet sind (ab dem ersten Umsatz); Tage, an denen für ein Papier der gespeicherte Kurs fehlt, werden nicht gezeigt und nicht geschätzt, der Titel nennt ihre Zahl ("Kurse holen" mit dem Häkchen für verkaufte Papiere füllt sie). Jedes Diagramm hat eine **Zeitraum-Leiste** (1M, 3M, 6M, YTD, 1J, 5J, Max) und darunter eine Zeile wie "02.01.30 bis 30.06.30: +5,00 % Kursänderung" (beim Depot als Wertänderung einschließlich Käufe und Verkäufe). Die Fläche unter der Linie ist nur gefüllt, wenn genau eine Kurve im Diagramm steht; beim Vergleich mehrerer Papiere (Index 100) bleiben es einfache Linien. Die **Verteilung** ist neu geordnet: oben der Verlauf des Gesamtdepots, in der Mitte links die Torte und rechts die Liste mit Farbpunkten, unten der Kurs des angeklickten Papiers. Ein Klick auf eine Zeile oder eine Scheibe zeigt das Papier unten (die Scheibe rückt heraus), Häkchen vergleichen mehrere. Auf der Einstiegsseite steht neben der Depot-Tabelle eine **Torte der Depots**; ein Klick auf eine Scheibe öffnet das Depot. Außerdem legt das Plugin jetzt Indizes auf den Tabellen an, damit das Speichern vieler Kurse nicht langsam wird.

Version 0.12: **Diagramme neu geordnet.** Die Reiter Nach Depot, Entwicklung, Kursverlauf und Balken entfallen. Stattdessen gibt es den Reiter **Verteilung**: links die Torte und die Liste der Papiere (Farbfeld, Anteil mit Balken, Gewinn/Verlust in Prozent), rechts der Kursverlauf mit den Knöpfen 1 Monat bis Alles. Ein Häkchen oder ein Klick auf die Zeile blendet die Linie eines Papiers ein oder aus, ein Doppelklick zeigt nur dieses Papier, "Alle" und "Keine" setzen alle Häkchen. Ist genau ein Papier gewählt, steht sein Kurs in der eigenen Einheit da, mit dem Einstandskurs als Linie; bei mehreren liegt jede Linie am Anfang des Zeitraums auf 100. Die Farben von Torte, Liste und Linien stimmen überein. Auf der Einstiegsseite (**Alle Depots**, Reiter Depots) steht unter der Tabelle die Entwicklung jedes Depots als eigenes Diagramm untereinander, ganz oben die Summe aller Depots; in einem einzelnen Depot steht das Diagramm unter den gespeicherten Ständen. Ein Doppelklick auf eine Position (oder ein Papier in "Alle Depots") öffnet die Verteilung mit nur diesem Papier.

Version 0.11: **Mehrere Depots und Diagramme.** Oben steht ein Pull-Down "Ansicht": "Alle Depots" (der Einstieg) oder ein einzelnes Depot. "Alle Depots" zeigt den Gesamtwert, eine Zeile je Depot (mit Stand-Datum, Wert, Anteil und Hinweis), die Papiere aller Depots nach ISIN zusammengefasst, die Verteilung nach Papier und nach Depot sowie die Diagramme. Es zählt von jedem Depot der neueste gespeicherte Abruf; ein Depot ohne Stand, in fremder Währung oder mit älterem Stand (über 7 Tage) steht mit Hinweis da, und ein Depot ohne Stand oder in fremder Währung zählt nicht im Gesamtwert (nichts wird geschätzt oder umgerechnet). Für Interactive Brokers (Flex-Abfrage) und Trade Republic (manuell oder CSV) legt das Plugin einmalig Platzhalter an; sie sind noch ohne Import und lassen sich entfernen, solange keine Daten daran hängen. Neue Tabelle `hibdepot_depot`. Neue Reiter: **Entwicklung** (gespeicherte Stände in Euro als Linie je Depot, bei mehreren Depots mit Summe), **Kursverlauf** (gespeicherte Kurse eines Papiers mit Zeitraum 1 Monat bis Alles und dem Einstandskurs als Linie; mit "Alle Positionen" liegen alle Papiere in einem Diagramm, jede Linie am Anfang des Zeitraums auf 100 gesetzt) und **Balken** (Kurswert, Gewinn/Verlust, Gewinn in Prozent oder Anteil je Wertpapier). Doppelklick auf eine Position zeigt ihren Kursverlauf. Die Diagramme sind die von Hibiscus; Doppelklick auf einen Legendeneintrag blendet eine Linie aus oder ein. Depotnummer, Unterkonto, Saldo-Schalter und Diagnose stehen jetzt im Reiter **Import**.

Version 0.10: **Einstandskurs.** Der Depotabruf liest den Einstandskurs (durchschnittlicher Kaufkurs), den die Bank mitliefert, und speichert ihn je Position. Die Tabelle zeigt Einstandskurs, Einheit, Einstandswert, Gewinn/Verlust und Gewinn in Prozent; unter dem Gesamtwert steht die Summe, mit der Angabe, bei wie vielen Positionen die Bank einen Einstandskurs geliefert hat. Der Einstandswert ist Bestand mal Einstandskurs (bei Anleihen durch 100); bei unklarer Einheit (Prozent bei Stückbestand, Euro bei Nennwert, fremde Währung, keine Einheit) wird nichts berechnet. Ob die Bank das Feld liefert, zeigt die Statuszeile nach dem Abruf ("Einstandskurs bei x von n"). Neue Spalten in `hibdepot_position` (`einstand`, `einstand_einheit`), die das Plugin in vorhandenen Tabellen selbst ergänzt.

Version 0.9: **Gesamtsumme, Verteilung, Saldo, Kurse.** Über den Karteikarten steht jetzt der **Gesamtwert** in großer Schrift. Neue Karteikarte **Verteilung** mit einem Tortendiagramm (die größten Positionen einzeln, der Rest als "Weitere"). Nach jedem Abruf kann das Plugin den **Saldo des Depotkontos in Hibiscus** auf den Depotwert setzen (Kontrollkästchen unter dem Abrufknopf, standardmäßig an). Es setzt den Saldo nur, wenn die Summe vollständig ist (alle Positionen mit Kurs, Währung EUR). Neue Karteikarte **Kurse** mit **Kurstest** und **Kurse holen**: Tageskurse in Euro von Yahoo (inoffizielle Schnittstelle, nur für den privaten Gebrauch), gesucht wird per ISIN, das Symbol lässt sich von Hand eintragen. Nach draußen gehen nur ISIN oder Symbol und der Zeitraum. Von Hand eingetragene Kurse werden nie überschrieben. Die Rückrechnung nimmt einen gespeicherten Kurs bis sieben Tage vor dem Stichtag (z. B. Freitag für ein Wochenende) und kennzeichnet ihn mit Datum. Die Tabellen passen die Spaltenbreiten beim Anzeigen an den Inhalt an. Neue Tabelle: `hibdepot_symbol`. Fremdwährungskurse werden nicht umgerechnet und abgelehnt.

Korrekturen am Reiter **Kurse** (13.12.2026): Das Ergebnis je Papier bleibt nach "Kurse holen" stehen (Anzahl, Zeitraum, letzter Kurs). Geholt werden nur Papiere, die im neuesten echten Abruf stehen; verkaufte Papiere nur mit Häkchen und nur bis zum Verkaufstag (Spalte "Im Depot"). Neue editierbare Spalte **WKN** (vorbelegt aus Bestand oder Abrechnung, von Hand änderbar, gespeichert in `hibdepot_symbol` mit Quelle "WKN"). Findet Yahoo per ISIN keinen Euro-Kurs, probiert das Plugin bis zu acht Symbole und nennt im Ergebnis jeden Versuch mit Grund; zusätzlich nennt es Vorschläge aus einer WKN-Suche, die nie automatisch gespeichert werden. **Anleihen** (Kurs in Prozent, Bestand als Nennwert) werden nicht über Yahoo geholt; die Spalte Ergebnis sagt es. Die Rückrechnung nimmt bei einer Anleihe nur gespeicherte Kurse in Prozent und übergeht einen gespeicherten Eurokurs, damit Nennwert mal Eurokurs keinen viel zu hohen Wert ergibt.

Version 0.8: **Nachtrag.** Neue Karteikarte **Nachtrag** in der Depot-Ansicht. Sie liest die Abrechnungsdaten von comdirect (xlsx oder csv, Import mit Dateiauswahl, nur lokal, mehrfaches Importieren derselben Datei erzeugt keine Doppelten) und rechnet den Bestand vom letzten gespeicherten Abruf **rückwärts** auf die Monatsenden. Papiere, die inzwischen verkauft sind, werden für die Monatsenden mitgerechnet, in denen sie noch im Bestand waren. Die Vorschau zeigt je Stichtag und Position Bestand, Kurs und Kurswert. Der Kurs stammt, wenn nichts anderes bekannt ist, vom zeitlich nächsten Umsatz derselben Wertpapiernummer in der Abrechnung und ist als **Näherung** gekennzeichnet; in der Spalte Kurs lässt er sich von Hand überschreiben (wird gemerkt). Gespeichert wird als Stand mit Quelle "Nachtrag". Ein echter Abruf am selben Tag ersetzt einen Nachtrag, ein Nachtrag ersetzt nie einen echten Abruf. Nur Monatsenden ab dem ersten importierten Umsatz sind möglich, davor fehlen Umsätze. Fremdwährungsumsätze werden nicht umgerechnet und liefern keine Kursnäherung. Die Abrechnungen erzeugen **keine** Umsätze in Hibiscus. Neue Tabellen: `hibdepot_umsatz` und `hibdepot_kurs`. Die Liste der gespeicherten Stände hat eine Spalte Tag und sortiert danach.

Version 0.7: **Der Abruf wird jetzt gespeichert.** Der Knopf heißt **Abrufen und speichern**. Er holt den Bestand wie bisher per FinTS und legt ihn als *Stand* in der Hibiscus-Datenbank ab (eigene Tabellen `hibdepot_stand` und `hibdepot_position`, keine Umsätze). Ein zweiter Abruf am selben Tag ersetzt den Stand dieses Tages; ältere Tage bleiben erhalten. Liefert die Bank keine Position, wird nichts gespeichert. Die Ansicht zeigt die **Summe der Kurswerte** (nur bei einheitlicher Währung und vorhandenen Kurswerten), den **Anteil** jeder Position in Prozent mit kleinem Balken und eine zweite Karteikarte **Gespeicherte Stände**; ein Doppelklick dort lädt den Stand in die Positionstabelle. Beim Öffnen wird der neueste gespeicherte Stand gezeigt. Der Abruf läuft nur über den Knopf in dieser Ansicht, nicht über "Alle Konten abrufen". Ein fehlender Kurs wird nicht ersetzt: die Position erscheint ohne Kurswert und zählt in "Ohne Kurs".

Version 0.6: Weicht die Adresse des Hibiscus-Kontos von der ab, unter der die Bank das Depot führt (comdirect: neunstellige Nummer und Unterkonto "Depot", Hibiscus-Konto kürzer und ohne Unterkonto), nimmt der Probeabruf die Angabe aus der Kontenliste der Bank, sofern dort genau ein Eintrag den Depotabruf erlaubt. Die Statuszeile nennt dann die verwendete Adresse (Nummer verdeckt). Neues Feld **Unterkonto** für den Fall, dass man Depotnummer und Unterkonto von Hand setzen will.

Version 0.5: Neuer Knopf **Diagnose**. Er zeigt, welche Konten die Bank an Hibiscus gemeldet hat (Nummer und IBAN verdeckt bis auf führende Nullen und die letzten Stellen, dazu Länge, Unterkonto, Kontoart) und ob der Depotabruf (HKWPD) für das Konto erlaubt ist. Nach einem Fehler steht im Diagnosefeld, für welches Konto abgerufen wurde, und die Antwort der Bank in einer Zeile.

Version 0.4: Das Auswahlfeld zeigt nur Konten mit Kontoart Wertpapierdepot oder Fonds-Depot (wie der Depot-Viewer); fehlt so ein Konto, steht ein Hinweis da. Beim Start zeigt die Statuszeile, für welches Konto abgerufen wird (Art, Nummer verdeckt bis auf die letzten drei Stellen, Unterkonto). Ein als Giro- oder Sparkonto eingetragenes Konto wird nicht abgerufen, außer die Depotnummer ist eingetragen. Bei Bankmeldungen wie 9380 steht ein Hinweis dabei.

Version 0.3: **Probeabruf für comdirect.** Der Eintrag **Depot** im Navigationsbaum zeigt jetzt Auswahl des Depotkontos, einen Knopf **Probeabruf** und darunter die Ergebnistabelle. Der Abruf holt den Depotbestand per FinTS über den Bankzugang von Hibiscus (gleiche PIN- und TAN-Abfrage wie sonst) und zeigt ihn nur an. **Es wird nichts gespeichert, es entstehen keine Umsätze.** So sehen wir, welche Angaben die Bank liefert, vor allem, ob ein Kurs dabei ist.

Gebrauch: Plugin aktualisieren (Jameica, Plugin-Fenster, Reiter "Updates", Rückfrage zum fehlenden Herausgeber-Zertifikat bestätigen, Neustart), **Depot** öffnen, Depotkonto wählen, **Probeabruf**. Das Depot muss in Hibiscus als Konto mit Kontoart Wertpapierdepot oder Fonds-Depot eingetragen sein (Konto-Details, Eigenschaften). Gibt es das nicht, ein beliebiges Online-Konto der Bank wählen und die Depotnummer eintragen. Fortschritt und Meldungen der Bank stehen in der Statuszeile unten.

Konzept, Phasen und offene Fragen: [docs/KONZEPT.md](docs/KONZEPT.md). Vorbereitung für Interactive Brokers: [docs/IBKR-FLEX.md](docs/IBKR-FLEX.md).

## Grundregel

Buchungen kommen **nur** aus den Umsätzen des Verrechnungskontos. Das Depot erzeugt keine Buchungen und aktualisiert nur Bestand und Tageskurse. So wird nichts doppelt gezählt (das war das Problem mit dem Depot-Viewer).

## Installation

**Über das Repository** (empfohlen, ermöglicht Updates):
Im Jameica-Plugin-Fenster "Repositories bearbeiten…" → "Neues Repository hinzufügen…" und eintragen:

```
https://toast-kuchen.github.io/hibiscus-depot
```

Danach erscheint das Plugin unter "Verfügbare Plugins". Aktiv wird es nach einem Neustart von Jameica.

**Von Hand:** die ZIP unter `https://toast-kuchen.github.io/hibiscus-depot/hibiscus.depot/hibiscus.depot.zip` herunterladen und im Plugin-Fenster über "Plugin manuell installieren…" einspielen.

Diese Adressen funktionieren erst, wenn in den Repo-Einstellungen unter *Pages* als Quelle **GitHub Actions** gewählt ist (einmalig) und der erste Bau durchgelaufen ist.

## Updates

Wie bei hibiscus-auswertung: Jede Änderung auf `main` baut automatisch eine neue Version (`<Version>.<laufende Nummer>`) und veröffentlicht sie über GitHub Pages. Unsignierte Plugins installiert Jameica nach Rückfrage; für vollautomatische Updates kann das Plugin signiert werden (`tools/create-signing-key.sh`, Secret `PLUGIN_SIGNING_KEY`, Zertifikat in `signing/certificate.pem`). Einzelheiten stehen in der README von hibiscus-auswertung.

## Entwicklung

`tools/build-plugin.sh` baut Plugin und Repository nach `build/site`. Benötigt Java 17 und die Quellcode-Ordner von [jameica](https://github.com/willuhn/jameica) und [hibiscus](https://github.com/willuhn/hibiscus) (`JAMEICA_SRC`, `HIBISCUS_SRC`). Die GitHub-Aktion `.github/workflows/release.yml` führt die Tests aus (`tools/run-tests.sh`) und baut dasselbe bei jedem Push.

Aufbau:

- `plugin/plugin.xml` Plugin-Beschreibung
- `plugin/src/hibiscus/depot/` Java-Code (nur ASCII, Umlaute als `\uXXXX`), Pakete `model`, `store`, `kurse`, `io`, `gui`
- `docs/` Konzept und Vorbereitung Interactive Brokers
- `test/` Tests der Umwandlungslogik, der Auswertung und des Speichers (H2 im Speicher) mit erfundenen Daten (`tools/run-tests.sh`, braucht `JAMEICA_SRC` und `HIBISCUS_SRC`)
- `tools/` Build- und Hilfsskripte

## Hinweise

- Das Repository enthält nur Code, keine echten Konto- oder Depotdaten.
- Hibiscus und Jameica stammen von Olaf Willuhn und stehen unter eigenen Lizenzen. Die Lizenz dieses Plugins ist vorläufig als "GPL v2" in `plugin.xml` eingetragen und noch nicht endgültig festgelegt.
