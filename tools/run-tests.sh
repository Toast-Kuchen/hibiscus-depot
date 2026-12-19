#!/usr/bin/env bash
# Fuehrt die Tests aus, die ohne laufendes Jameica auskommen (reine Umwandlungslogik, erfundene Daten).
#
# Benoetigt:
#   HIBISCUS_SRC  Ordner mit dem Quellcode von https://github.com/willuhn/hibiscus (fuer die HBCI4Java-Bibliothek)
#   JAMEICA_SRC   Ordner mit dem Quellcode von https://github.com/willuhn/jameica (fuer die H2-Datenbank im Speichertest)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${HIBISCUS_SRC:?HIBISCUS_SRC fehlt}"
: "${JAMEICA_SRC:?JAMEICA_SRC fehlt}"

CP="$(find "$HIBISCUS_SRC/lib" -name 'hbci4j-core*.jar' | head -n 1)"
[ -n "$CP" ] || { echo "hbci4j-core*.jar nicht gefunden"; exit 1; }

H2="$(find "$JAMEICA_SRC/lib" -name 'h2-*.jar' | head -n 1)"
[ -n "$H2" ] || { echo "h2-*.jar nicht gefunden"; exit 1; }

# PDFBox (kommt in Hibiscus mit) fuer den PDF-Import der easybank-Kreditkarte
PDFBOX="$(find "$HIBISCUS_SRC/lib" \( -name 'pdfbox*.jar' -o -name 'fontbox*.jar' -o -name 'commons-logging*.jar' \) | tr '\n' ':')"
[ -n "$PDFBOX" ] || { echo "PDFBox in $HIBISCUS_SRC/lib nicht gefunden"; exit 1; }
if ! find "$HIBISCUS_SRC/lib" -name 'commons-logging*.jar' | grep -q .; then
  PDFBOX="$PDFBOX$(find "$JAMEICA_SRC/lib" -name 'commons-logging*.jar' | head -n 1 | tr '\n' ':')"
fi

OUT="$ROOT/build/test-classes"
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding ISO-8859-1 --release 11 -cp "$CP:$H2:$PDFBOX" -d "$OUT" \
  "$ROOT/plugin/src/hibiscus/depot/model/Position.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Umrechnung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/WaehrungsBetrag.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Unrealisiert.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Stillhalter.java" \
  "$ROOT/plugin/src/hibiscus/depot/gui/HilfeText.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/BestandAnzeige.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Anlageklasse.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Klassen.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Aufteilung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Auswertung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Umsatz.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Kurs.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Papier.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Depot.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/DepotStand.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Uebersicht.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Punkt.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Zeitraum.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/StandPunkt.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Verlauf.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Performance.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Betrag.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/SpiegelZuordnung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/SpiegelWerte.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Tageskurve.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Entwicklung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Rueckrechnung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/FlexBericht.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/CsvBuchung.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/CsvQuelle.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/CsvRechner.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/KursPlan.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/FlexLeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/FlexAbruf.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/CsvErgebnis.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/CsvLeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/TradeRepublicLeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/BitpandaLeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/CsvImport.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/TabellenLeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/AbrechnungLeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/ProbeErgebnis.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/DepotListMapper.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/Json.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/Kursquelle.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/YahooQuelle.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/KursAbruf.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/KursLauf.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/Kerzen.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/Nachricht.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/AllgemeineNachrichten.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/RssQuelle.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/WknAufloeser.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/OpenFigi.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/AnalyseDienst.java" \
  "$ROOT/plugin/src/hibiscus/depot/kurse/AnalyseSeite.java" \
  "$ROOT/plugin/src/hibiscus/depot/model/Kennung.java" \
  "$ROOT/plugin/src/hibiscus/depot/store/SqlZugriff.java" \
  "$ROOT/plugin/src/hibiscus/depot/store/StandInfo.java" \
  "$ROOT/plugin/src/hibiscus/depot/store/DepotSpeicher.java" \
  "$ROOT/plugin/src/hibiscus/depot/store/SpiegelEintrag.java" \
  "$ROOT/plugin/src/hibiscus/depot/store/Tabellen.java" \
  "$ROOT/test/hibiscus/depot/store/SpiegelTest.java" \
  "$ROOT/test/hibiscus/depot/store/TabellenTest.java" \
  "$ROOT/test/hibiscus/depot/io/DepotListMapperTest.java" \
  "$ROOT/test/hibiscus/depot/model/AuswertungTest.java" \
  "$ROOT/test/hibiscus/depot/model/RueckrechnungTest.java" \
  "$ROOT/test/hibiscus/depot/model/UebersichtTest.java" \
  "$ROOT/test/hibiscus/depot/model/VerlaufTest.java" \
  "$ROOT/test/hibiscus/depot/model/PerformanceTest.java" \
  "$ROOT/test/hibiscus/depot/model/TageskurveTest.java" \
  "$ROOT/test/hibiscus/depot/io/AbrechnungLeserTest.java" \
  "$ROOT/test/hibiscus/depot/io/JsonTest.java" \
  "$ROOT/test/hibiscus/depot/io/FlexLeserTest.java" \
  "$ROOT/test/hibiscus/depot/io/FlexAbrufTest.java" \
  "$ROOT/test/hibiscus/depot/io/TradeRepublicLeserTest.java" \
  "$ROOT/test/hibiscus/depot/io/BitpandaLeserTest.java" \
  "$ROOT/test/hibiscus/depot/model/CsvRechnerTest.java" \
  "$ROOT/test/hibiscus/depot/model/KlassenTest.java" \
  "$ROOT/test/hibiscus/depot/model/UmrechnungTest.java" \
  "$ROOT/test/hibiscus/depot/model/UnrealisiertTest.java" \
  "$ROOT/test/hibiscus/depot/model/StillhalterTest.java" \
  "$ROOT/test/hibiscus/depot/model/KursPlanTest.java" \
  "$ROOT/test/hibiscus/depot/kurse/YahooQuelleTest.java" \
  "$ROOT/test/hibiscus/depot/kurse/KursAbrufTest.java" \
  "$ROOT/test/hibiscus/depot/store/DepotSpeicherTest.java" \
  "$ROOT/test/hibiscus/depot/store/KursLaufTest.java" \
  "$ROOT/test/hibiscus/depot/store/AnalyseTest.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/Buchung.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/Auszug.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/Geld.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/AuszugFehler.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/AuszugParser.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/AuszugKette.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/PdfText.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/AuszugDatei.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/KontoInhalt.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/KontoPruefung.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/KontoSuche.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/AuszugRegister.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/Importplan.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/Quelle.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/QuellenBefund.java" \
  "$ROOT/plugin/src/hibiscus/depot/konto/AusgeblendeteQuellen.java" \
  "$ROOT/test/hibiscus/depot/konto/QuellenTest.java" \
  "$ROOT/test/hibiscus/depot/konto/AusgeblendeteQuellenTest.java" \
  "$ROOT/test/hibiscus/depot/konto/ImportTest.java" \
  "$ROOT/test/hibiscus/depot/konto/AuszugTest.java" \
  "$ROOT/test/hibiscus/depot/konto/KontoTest.java" \
  "$ROOT/test/hibiscus/depot/MenueVertragTest.java" \
  "$ROOT/test/hibiscus/depot/gui/HilfeTest.java" \
  "$ROOT/test/hibiscus/depot/gui/HilfeTextTest.java"

java -cp "$OUT:$CP:$H2" hibiscus.depot.io.DepotListMapperTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.AuswertungTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.store.DepotSpeicherTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.store.SpiegelTest
java -cp "$OUT:$CP:$H2:$PDFBOX" hibiscus.depot.store.TabellenTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.RueckrechnungTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.io.AbrechnungLeserTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.io.JsonTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.kurse.YahooQuelleTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.kurse.KursAbrufTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.KursPlanTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.store.KursLaufTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.store.AnalyseTest "$ROOT"
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.UebersichtTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.VerlaufTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.PerformanceTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.TageskurveTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.io.FlexLeserTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.io.FlexAbrufTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.io.TradeRepublicLeserTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.io.BitpandaLeserTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.CsvRechnerTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.KlassenTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.UmrechnungTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.UnrealisiertTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.model.StillhalterTest
java -cp "$OUT:$CP:$H2:$PDFBOX" hibiscus.depot.konto.AuszugTest
java -cp "$OUT:$CP:$H2:$PDFBOX" hibiscus.depot.konto.KontoTest
java -cp "$OUT:$CP:$H2:$PDFBOX" hibiscus.depot.konto.ImportTest
java -cp "$OUT:$CP:$H2:$PDFBOX" hibiscus.depot.konto.QuellenTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.konto.AusgeblendeteQuellenTest
java -cp "$OUT" hibiscus.depot.MenueVertragTest "$ROOT"
java -cp "$OUT" hibiscus.depot.gui.HilfeTextTest
java -cp "$OUT:$CP:$H2" hibiscus.depot.gui.HilfeTest "$ROOT/plugin/src/hibiscus/depot/gui" "$ROOT/plugin/resources/analyse/index.html"
