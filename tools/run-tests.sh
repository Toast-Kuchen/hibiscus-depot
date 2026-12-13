#!/usr/bin/env bash
# Fuehrt die Tests aus, die ohne laufendes Jameica auskommen (reine Umwandlungslogik, erfundene Daten).
#
# Benoetigt:
#   HIBISCUS_SRC  Ordner mit dem Quellcode von https://github.com/willuhn/hibiscus (fuer die HBCI4Java-Bibliothek)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${HIBISCUS_SRC:?HIBISCUS_SRC fehlt}"

CP="$(find "$HIBISCUS_SRC/lib" -name 'hbci4j-core*.jar' | head -n 1)"
[ -n "$CP" ] || { echo "hbci4j-core*.jar nicht gefunden"; exit 1; }

OUT="$ROOT/build/test-classes"
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding ISO-8859-1 --release 11 -cp "$CP" -d "$OUT" \
  "$ROOT/plugin/src/hibiscus/depot/model/Position.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/ProbeErgebnis.java" \
  "$ROOT/plugin/src/hibiscus/depot/io/DepotListMapper.java" \
  "$ROOT/test/hibiscus/depot/io/DepotListMapperTest.java"

java -cp "$OUT:$CP" hibiscus.depot.io.DepotListMapperTest
