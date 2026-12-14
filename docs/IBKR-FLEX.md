# Interactive Brokers: Flex Web Service

Stand: 13.12.2026, gebaut in Version 0.14, Anleitung-Knopf seit 0.15, Reiter wie bei den anderen Depots seit 0.16 (Zugangsdaten und Anleitung liegen im Reiter „Zugang“). Das Plugin holt Nettovermögen und offene Positionen eines IBKR-Kontos über den Flex Web Service und speichert sie als Stände des Depots „Interactive Brokers“.

## Warum Flex

- Kostenlos, kein Zusatzprogramm, kein Login des Plugins: Das Plugin braucht nur ein **Token** und eine **Query-ID**, keine Zugangsdaten zum Konto.
- Das Token kann nur Berichte abrufen, nichts handeln. Es hat eine begrenzte Laufzeit (6 Stunden bis 1 Jahr) und lässt sich auf eine IP-Adresse beschränken.
- Die Daten sind der Stand des letzten Berichtslaufs (kein Echtzeitkurs). IBKR aktualisiert die Berichte einmal täglich nach Handelsschluss; **ein Abruf pro Tag genügt.** Erlaubt sind eine Anfrage pro Sekunde und zehn pro Minute je Token; das Plugin hält sich daran.

## Einrichtung (einmalig, am Rechner im Client Portal, etwa 10 Minuten)

Die Menünamen weichen je nach Sprache und Version ab; die englischen stehen in Klammern. Am Handy ist die Einrichtung der Flex-Abfrage möglich, das Token legt man besser am Rechner an, weil es dort direkt in das Plugin kopiert wird.

### 1. Flex-Abfrage anlegen

Berichte (Performance & Reports) → **Flex-Abfragen (Flex Queries)** → neue **Activity Flex Query**.

Abschnitte (Sections), beide ankreuzen:

1. **Nettovermögenswert (NAV) in der Basiswährung** (Net Asset Value in Base). Pflicht: Daraus kommt der Wert des Depots je Berichtstag. Felder: Konto-ID, Währung, Berichtsdatum (Report Date), **Gesamt (Total)**. Dazu für das Cash je Tag: **Cash**, **Zinsabgrenzungen (Interest Accruals)** und **Dividendenabgrenzungen (Dividend Accruals)**; sie sind nicht Pflicht. Am einfachsten alle Felder auswählen; fehlt ein nötiges Feld, nennt das Plugin es beim Abruf.
2. **Offene Positionen (Open Positions)**, Detailstufe **Zusammenfassung (Summary)**, nicht Lot. Ohne diesen Abschnitt speichert das Plugin nur das Nettovermögen. Felder:
   - Währung (Currency), **Wechselkurs zur Basiswährung (FX Rate To Base)**
   - Beschreibung (Description), Symbol, ISIN, Anlageklasse (Asset Class), **Unterkategorie (Sub-Category)**: Die Anlageklasse genügt für Optionen, Optionsscheine, Anleihen usw. Aktien und ETFs heißen bei IBKR beide `STK`; nur mit der Unterkategorie (zum Beispiel ETF, Common) trennt das Plugin sie. Fehlt sie, bleibt ein `STK`-Papier „Nicht zugeordnet“, bis Yahoo es beim *Kurse holen* einordnet oder du es von Hand zuordnest. Das Plugin merkt sich die Klasse je Papier, sie gilt dann auch für ältere Stände.
   - Berichtsdatum (Report Date), **Position** (Quantity), Marktpreis (Mark Price), **Positionswert (Position Value)**
   - Einstandskurs (Cost Basis Price), Multiplikator (Multiplier): für den Einstandskurs und für Optionen.
   - Detailstufe (Level Of Detail)

Auslieferung (Delivery Configuration): Format **XML**, Zeitraum **Letzter Geschäftstag (Last Business Day)**, Datumsformat **yyyyMMdd**. Alle Schalter für Zusatzzeilen („Nein“). Speichern; über das Info-Symbol (i) neben der Abfrage steht die **Query-ID** (eine Zahl).

### 2. Flex Web Service aktivieren, Token erzeugen

Einstellungen → **Flex Web Service**: Dienst aktivieren, **neues Token** erzeugen (Token-Laufzeit zum Beispiel ein Jahr; die Query bleibt bestehen, nur das Token läuft ab; eine IP-Beschränkung nur setzen, wenn die eigene Adresse fest ist). Das Token wird nur beim Erzeugen angezeigt; sofort kopieren. Ein neues Token macht das alte ungültig.

### 3. Im Plugin eintragen

Hibiscus → Depot → Ansicht „Interactive Brokers“ (oder Doppelklick auf die Zeile in „Alle Depots“). Im Reiter **Zugang** Token und Query-ID eintragen, **Zugangsdaten speichern**, dann **Abrufen und speichern** (der Knopf steht auch oben auf jeder Seite des Depots). Solange nichts eingerichtet ist, öffnet sich der Reiter Zugang mit einer kurzen Anleitung; danach ist sie mit dem Knopf **Anleitung** jederzeit ein- und ausblendbar.

Das Plugin legt das Depot „Interactive Brokers“ beim ersten Start selbst an. Ein Konto in Hibiscus braucht es nicht.

## Was das Plugin speichert

- **Ein Stand je Berichtstag.** Stichtag ist der Berichtstag, nicht der Tag des Abrufs. Mit „Letzter Geschäftstag“ liefert IBKR zwei Tage (den vorletzten und den letzten); der letzte bekommt die Positionen, der vorletzte nur das Nettovermögen. Ein Tag ohne Positionen ersetzt nie einen Stand mit Positionen.
- **Cash je Tag (ab 0.35).** Auch an Tagen ohne Positionen kennt das Plugin das Cash, wenn der Bericht die Felder liefert: Cash plus Zinsabgrenzung plus Dividendenabgrenzung (jeweils in der Basiswährung; eine fehlende Abgrenzung zählt 0). Fehlt das Feld Cash (bei mehreren Konten: bei einem von ihnen), bleibt das Cash des Tages unbekannt; es wird nichts geschätzt. Mit Positionen gilt weiter die Zeile „Bargeld und Abgrenzungen“, damit Positionen und Rest die Summe ergeben. **Nicht an einem echten Bericht geprüft:** Die Feldnamen `cash`, `interestAccruals` und `dividendAccruals` stammen aus der Beschreibung des Abschnitts in Programmen, die IBKR-Berichte lesen; ob dein Bericht sie genauso liefert, zeigt sich beim ersten Abruf mit 0.35 (Cash steht dann auch am vorletzten Tag).
- **Summe = Nettovermögen** laut Bericht, in der Basiswährung des Kontos. Der Stand zählt in „Alle Depots“ wie ein Abruf, auch ohne Positionen.
- **Positionen** je Wertpapier mit Bestand, Kurs (in der Währung des Papiers) und Kurswert in der Basiswährung. Dazu die Zeile **„Bargeld und Abgrenzungen“**: der Rest zwischen Nettovermögen und Positionen (Bargeld, Zinsen, Abgrenzungen), damit Positionen und Rest zusammen das Nettovermögen ergeben.
- **Fremdwährung:** Der Kurswert wird nur mit dem Kurs umgerechnet, den IBKR selbst im Bericht liefert (`fxRateToBase`, Kurs vom Berichtstag). Der Kurs und der ursprüngliche Betrag stehen in der Spalte Hinweis. Es gibt keine eigene Umrechnung und keine Schätzung. Der Gewinn je Position wird nur in der Basiswährung berechnet; für Positionen in Fremdwährung folgt er später.
- **Optionen:** Sie haben keine ISIN. Der Bestand ist die Zahl der Kontrakte (Short = negativ), der Kurswert enthält Multiplikator und Vorzeichen (ein verkauftes Optionsrecht senkt das Nettovermögen). Der Kurs ist der Preis je Aktie, im Hinweis steht der Faktor. Papiere ohne ISIN werden in „Alle Depots“ über die Bezeichnung zusammengefasst. In Torten und Verteilungen zählen nur positive Werte.

## Wo die Zugangsdaten liegen

Token und Query-ID liegen **verschlüsselt im Wallet von Jameica** auf diesem Rechner (Datei im Konfigurationsordner von Jameica). Sie stehen in keiner Datei des Plugins und des Projekts, werden nicht angezeigt und nicht protokolliert; das Token zeigt nur einmal IBKR selbst. Die Adresse der Anfrage enthält das Token. Deshalb kommt sie in keine Meldung und keinen Log-Eintrag; Fehler werden in eigene Sätze übersetzt. Das Plugin fragt nur dann bei IBKR an, wenn du **Abrufen und speichern** drückst, und nur bei `ndcdyn.interactivebrokers.com` (eine Weiterleitung wird nur innerhalb von interactivebrokers.com befolgt).

Zugangsdaten löschen: Knopf „Zugangsdaten löschen“ im Reiter Zugang. Gespeicherte Stände bleiben.

## Fehlermeldungen

| IBKR-Code | Bedeutung | Was tun |
|---|---|---|
| 1012 | Token abgelaufen | In IBKR neues Token erzeugen und eintragen |
| 1015 | Token unbekannt | Vollständig kopiert? Ein neues Token macht das alte ungültig |
| 1013 | IP-Beschränkung | Beschränkung des Tokens in IBKR ändern |
| 1014 | Query-ID unbekannt | Nummer prüfen |
| 1011 | Dienst nicht aktiv | Flex Web Service in IBKR aktivieren |
| 1018 | zu viele Anfragen | Kurz warten (eine pro Sekunde, zehn pro Minute) |
| 1001, 1004 bis 1009, 1019, 1021 | Bericht noch nicht fertig | Das Plugin fragt bis zu sechs Mal im Abstand von fünf Sekunden nach; sonst später noch einmal |

Meldungen des Plugins zum Bericht nennen das fehlende Feld oder den fehlenden Abschnitt mit dem englischen Namen aus dem XML (zum Beispiel `fxRateToBase`, `EquitySummaryByReportDateInBase`).

## Offen

- Tageswerte für einen längeren Zeitraum (Verlauf nachladen): Ob IBKR bei einem längeren Zeitraum eine Zeile je Tag liefert und wie weit zurück, ist noch nicht geprüft.
- Mehrere Konten: Sind in einem Bericht mehrere Konten mit derselben Basiswährung, werden sie zusammengezählt (mit Hinweis); verschiedene Basiswährungen werden abgelehnt.
- Bestandsänderungen (Käufe, Verkäufe, Dividenden) und Umrechnung ins Euro-Konto mit EZB-Kursen: nicht Teil von 0.14.
