#!/usr/bin/env bash
# Erzeugt EIN Schluesselpaar zum Signieren der Plugins (hibiscus-auswertung und hibiscus-depot teilen es).
#   signing/private.key      GEHEIM: nie ins Repository, nie in den Chat. Inhalt als GitHub-Secret
#                            "PLUGIN_SIGNING_KEY" hinterlegen (in jedem der beiden Repositories).
#   signing/certificate.pem  oeffentlich: wird als signing/certificate.pem eingecheckt und im Repository veroeffentlicht.
# Benoetigt openssl (unter Windows in "Git Bash").
set -euo pipefail
export MSYS_NO_PATHCONV=1   # Git Bash darf "/CN=..." nicht in einen Windows-Pfad umschreiben
cd "$(dirname "$0")/.."
mkdir -p signing
[ -e signing/private.key ] && { echo "signing/private.key existiert schon - Abbruch."; exit 1; }
openssl req -x509 -newkey rsa:3072 -nodes -keyout signing/private.key -out signing/certificate.pem \
  -days 3650 -subj "/CN=Hibiscus-Plugins Signatur"
chmod 600 signing/private.key 2>/dev/null || true
echo
echo "Fertig. Der private Schluessel liegt in signing/private.key: sicher aufbewahren (Passwortmanager), niemals weitergeben."
echo "Fingerabdruck (SHA-256) - beim ersten Vertrauen in Jameica vergleichen:"
openssl x509 -in signing/certificate.pem -noout -fingerprint -sha256
echo "Gueltig bis:"
openssl x509 -in signing/certificate.pem -noout -enddate
