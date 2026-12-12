# hibiscus-depot

Depot-Plugin für [Hibiscus](https://www.willuhn.de/products/hibiscus/) (Jameica): Positionen, Tageskurse und Depotwert, ohne Depot-Viewer.

Schwesterprojekt von [hibiscus-auswertung](https://github.com/Toast-Kuchen/hibiscus-auswertung) (Auswertungs-Cockpit). Der Depotwert soll später im Cockpit in der Vermögensentwicklung erscheinen.

## Stand

Version 0.2: **weiterhin nur die Hülle.** Das Plugin fügt im Navigationsbaum den Eintrag **Depot** (neu mit Kerzenchart-Icon) hinzu und zeigt eine Platzhalter-Ansicht. Es liest und schreibt keine Daten.

Konzept, Regeln und offene Fragen: [docs/KONZEPT.md](docs/KONZEPT.md).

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

Wie bei hibiscus-auswertung: Jede Änderung auf `main` baut automatisch eine neue Version (`0.1.<laufende Nummer>`) und veröffentlicht sie über GitHub Pages. Unsignierte Plugins installiert Jameica nach Rückfrage; für vollautomatische Updates kann das Plugin signiert werden (`tools/create-signing-key.sh`, Secret `PLUGIN_SIGNING_KEY`, Zertifikat in `signing/certificate.pem`). Einzelheiten stehen in der README von hibiscus-auswertung.

## Entwicklung

`tools/build-plugin.sh` baut Plugin und Repository nach `build/site`. Benötigt Java 17 und die Quellcode-Ordner von [jameica](https://github.com/willuhn/jameica) und [hibiscus](https://github.com/willuhn/hibiscus) (`JAMEICA_SRC`, `HIBISCUS_SRC`). Die GitHub-Aktion `.github/workflows/release.yml` macht dasselbe bei jedem Push.

Aufbau:

- `plugin/plugin.xml` Plugin-Beschreibung
- `plugin/src/hibiscus/depot/` Java-Code (nur ASCII, Umlaute als `\uXXXX`), Pakete `model`, `kurse`, `io`, `gui`
- `docs/` Konzept
- `tools/` Build- und Hilfsskripte

## Hinweise

- Das Repository enthält nur Code, keine echten Konto- oder Depotdaten.
- Hibiscus und Jameica stammen von Olaf Willuhn und stehen unter eigenen Lizenzen. Die Lizenz dieses Plugins ist vorläufig als "GPL v2" in `plugin.xml` eingetragen und noch nicht endgültig festgelegt.
