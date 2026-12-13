# Interactive Brokers: Flex Web Service

Stand: 13.12.2026. Vorbereitung für Phase 3. Im Plugin ist dazu noch nichts gebaut; hier steht, was eingerichtet werden muss und wie der spätere Abruf aussieht.

## Warum Flex

- Kostenlos, kein Zusatzprogramm, kein Login des Plugins: Das Plugin braucht nur einen **Token** und eine **Query-ID**, keine Zugangsdaten.
- Der Token lässt sich auf lesenden Berichtsabruf beschränken (er kann nichts handeln) und hat eine begrenzte Laufzeit, optional mit IP-Beschränkung.
- Liefert Bestand, Marktpreis und Positionswert aus der Abrechnung von Interactive Brokers.

Grenzen: Die Daten sind der Stand des letzten Berichtslaufs (kein Echtzeitkurs). IBKR begrenzt die Abrufe (laut Dokumentation 1 Anfrage pro Sekunde, höchstens 10 pro Minute und Token) und rät von häufigem Abfragen ab. Für ETF-Bestand und Tageswert reicht ein Abruf pro Tag.

## Einrichtung (macht Martim im Client Portal, 5 Minuten)

Die Menünamen können je nach Sprache und Version abweichen.

### 1. Flex Query anlegen

Client Portal, Bereich Berichte ("Performance & Reports"), **Flex Queries**, neue **Activity Flex Query**:

- **Abschnitt (Section):** `Open Positions`. Detailgrad: Summary (eine Zeile je Wertpapier).
- **Felder:**
  - Account ID
  - Currency
  - FX Rate To Base
  - Asset Class
  - Symbol
  - Description
  - Conid
  - ISIN
  - Listing Exchange
  - Report Date
  - Quantity
  - Mark Price
  - Position Value
- **Auslieferung (Delivery Configuration):** Format **XML**, Zeitraum "Last Business Day" (oder der jüngste verfügbare Geschäftstag), Datumsformat `yyyyMMdd`, Konten wie gewünscht.
- Speichern. Über das Info-Symbol neben der Abfrage die **Query-ID** (eine Zahl) notieren.

Hinweis: Die Anordnung der Felder ist egal. Mehr Felder schaden nicht, aber nur die oben genannten werden gebraucht.

### 2. Flex Web Service aktivieren und Token erzeugen

Im Client Portal in den Einstellungen zum **Flex Web Service**: Dienst aktivieren, **Token erzeugen**. Laufzeit zwischen 6 Stunden und 1 Jahr, optional auf die eigene IP beschränken. Der Token wird nur beim Erzeugen angezeigt; sofort notieren.

### 3. Wohin mit Token und Query-ID

- **Nie ins Repository, nie in einen Chat.** Token und Query-ID sind Zugriffsdaten auf die Berichte des Kontos.
- Später im Plugin lokal und geschützt ablegen (Kandidat: der verschlüsselte Speicher von Jameica; vor dem Bauen prüfen). Das Plugin zeigt den Token nie an.
- Läuft der Token ab, erscheint im Plugin eine klare Meldung; ein neuer Token ersetzt den alten.

## Ablauf des späteren Abrufs

Zwei einfache Web-Anfragen (HTTPS GET, Version 3), die das Plugin mit gewöhnlichem Java-Code macht:

1. **SendRequest** mit Token (`t`), Query-ID (`q`) und `v=3`. Die XML-Antwort enthält bei Erfolg einen **Referenzcode** (und die Adresse zum Abholen), sonst einen Fehlercode mit Text.
2. **GetStatement** mit demselben Token, dem Referenzcode als `q` und `v=3`. Antwort ist der Bericht als XML. Meldet IBKR, dass der Bericht noch in Arbeit ist, nach kurzer Pause erneut abrufen (innerhalb der Abruf-Grenzen, begrenzte Zahl von Versuchen).

Basisadresse laut aktueller IBKR-Dokumentation: `https://ndcdyn.interactivebrokers.com/AccountManagement/FlexWebService`. Ältere Adressen (`.../Universal/servlet/FlexStatementService.SendRequest`) sind in der Dokumentation ebenfalls zu finden; beim Bauen gegen die erste echte Antwort prüfen, welche gilt.

## Abbildung auf das Positionsmodell

| Flex-Feld (XML-Attribut, laut Dokumentation) | Position |
|---|---|
| `isin` | ISIN (fehlt bei manchen Instrumenten, dann bleibt es leer) |
| `symbol`, `conid` | Symbol, Kennung von IBKR (für spätere Zuordnung) |
| `description` | Name |
| `position` (Quantity) | Bestand (Stück) |
| `markPrice` | Kurs |
| `currency` | Einheit von Kurs und Wert |
| `positionValue` | Kurswert |
| `reportDate` | Stichtag und Kurszeit |
| `accountId` | Depot |
| `listingExchange` | Kursart ("Börse ...") |

Die genauen Attributnamen sind aus der Dokumentation und Beispielen übernommen und werden mit der **ersten echten Antwort** abgeglichen, bevor der Parser gebaut wird. Dafür genügt die XML-Antwort mit Kontonummern geschwärzt.

## Fremdwährung

Positionen in USD oder anderer Währung behalten ihre Währung. Eine Umrechnung in Euro kommt erst bei der Gesamtsumme und nur mit **EZB-Referenzkursen** (Tag und Kurs sichtbar). Das Feld `fxRateToBase` von IBKR bezieht sich auf die Basiswährung des IBKR-Kontos und wird nicht stillschweigend verwendet.

## Offen

- Beide Konten (comdirect, IBKR) in einer Summe: Währung der Gesamtanzeige festlegen.
- Mehrere IBKR-Konten oder Unterkonten: eine Query für alle oder je Konto eine.
- Ob eine zweite Query für Bestandsänderungen (Sparpläne, Käufe) nötig ist, oder ob der tägliche Bestand genügt.
- Token-Ablage im Plugin (Jameica-Speicher prüfen).
