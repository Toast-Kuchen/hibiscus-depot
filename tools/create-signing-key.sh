#!/usr/bin/env bash
# Erzeugt ein Schluesselpaar zum Signieren des Plugins (nur noetig fuer vollautomatische Updates).
#   signing/private.key      GEHEIM, nie ins Repo! Inhalt als GitHub-Secret "PLUGIN_SIGNING_KEY" hinterlegen.
#   signing/certificate.pem  oeffentlich, wird ins Repo eingecheckt und im Repository veroeffentlicht.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p signing
[ -e signing/private.key ] && { echo "signing/private.key existiert schon - Abbruch."; exit 1; }
openssl req -x509 -newkey rsa:3072 -nodes -keyout signing/private.key -out signing/certificate.pem \
  -days 3650 -subj "/CN=Hibiscus-Depot Plugin-Signatur"
echo
echo "Fingerabdruck (SHA-256) - beim ersten Hinzufuegen des Repositorys in Jameica vergleichen:"
openssl x509 -in signing/certificate.pem -noout -fingerprint -sha256
