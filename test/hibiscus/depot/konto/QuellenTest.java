package hibiscus.depot.konto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Prueft die Suche nach dem Konto einer Quelle und das Urteil dazu (erfundene Namen, kein Hibiscus noetig). */
public class QuellenTest
{
  private static int fehler = 0;

  private static void pruefe(boolean ok, String text)
  {
    if (ok)
      System.out.println("ok   " + text);
    else
    {
      System.out.println("FEHL " + text);
      fehler++;
    }
  }

  private static KontoInhalt konto(String id, String name, String art, long anzahl)
  {
    return new KontoInhalt(id, name, "1", null, art, Long.valueOf(0L), anzahl, anzahl > 0 ? LocalDate.of(2030, 1, 2) : null,
        anzahl > 0 ? LocalDate.of(2030, 2, 3) : null);
  }

  private static QuellenBefund befund(Quelle q, List<KontoInhalt> konten)
  {
    return new QuellenBefund(q, konten);
  }

  public static void main(String[] args)
  {
    List<KontoInhalt> leer = new ArrayList<KontoInhalt>();
    for (QuellenBefund b : QuellenBefund.alle(leer))
    {
      pruefe(b.getKandidaten().isEmpty() && b.getKonto() == null, "ohne Konten nichts gefunden: " + b.getQuelle().getAnzeige());
      pruefe(b.isAnlegenMoeglich() == b.getQuelle().isAnlegbar(), "ohne Konten ist Anlegen moeglich ausser bei easyBank: " + b.getQuelle().getAnzeige());
    }
    pruefe(QuellenBefund.alle(leer).size() == Quelle.values().length, "ein Befund je Quelle");
    pruefe(!befund(Quelle.EASYBANK, leer).isAnlegenMoeglich(), "easyBank wird hier nie angelegt");

    List<KontoInhalt> konten = new ArrayList<KontoInhalt>();
    konten.add(konto("1", "Meine Karte Easy", "Kreditkartenkonto", 5));
    konten.add(konto("2", "TRADE REPUBLIC Testkonto", "Kontokorrent-/Girokonto", 0));
    konten.add(konto("3", "Trade Republic Depot", "Wertpapierdepot", 0));
    konten.add(konto("4", "Bitpanda alt", "Sparkonto", 3));
    konten.add(konto("5", "BitPanda neu", "Sparkonto", 1));
    konten.add(konto("6", "IB-Interactive Brokers", "Kontokorrent-/Girokonto", 7));
    konten.add(konto("7", "Girokonto Haus", "Kontokorrent-/Girokonto", 100));
    konten.add(konto("8", null, null, 0));

    QuellenBefund e = befund(Quelle.EASYBANK, konten);
    pruefe(e.getKonto() != null && e.getKonto().getId().equals("1"), "easyBank: Konto an \"easy\" erkannt, gross und klein egal");
    pruefe(!e.isAnlegenMoeglich(), "easyBank gefunden: Anlegen aus");

    QuellenBefund t = befund(Quelle.TRADE_REPUBLIC, konten);
    pruefe(t.getKandidaten().size() == 1 && t.getKonto().getId().equals("2"), "Trade Republic: nur das Konto, nicht das Wertpapierdepot");
    pruefe(!t.isAnlegenMoeglich(), "Trade Republic gefunden: Anlegen aus");
    pruefe(t.getUrteil().startsWith("Gefunden, noch leer"), "Trade Republic: Urteil leer");

    QuellenBefund b = befund(Quelle.BITPANDA, konten);
    pruefe(b.getKandidaten().size() == 2 && b.getKonto() == null, "Bitpanda: zwei Konten, keines wird geraten");
    pruefe(!b.isAnlegenMoeglich(), "Bitpanda mehrere: Anlegen aus");
    pruefe(b.getUrteil().contains("Mehrere") && b.getUrteil().contains("Bitpanda alt") && b.getUrteil().contains("BitPanda neu"), "Bitpanda: Urteil nennt beide");

    QuellenBefund i = befund(Quelle.INTERACTIVE_BROKERS, konten);
    pruefe(i.getKonto() != null && i.getKonto().getId().equals("6"), "Interactive Brokers: altes Konto IB-... gefunden");
    pruefe(i.getUrteil().contains("7 Ums"), "Interactive Brokers: Urteil nennt die Zahl der Umsaetze: " + i.getUrteil());

    // Zuordnung der Salden: gilt vor der Suche nach dem Namen
    List<KontoInhalt> paar = new ArrayList<KontoInhalt>();
    paar.add(konto("40", "Bitpanda Cash Test", "Kontokorrent-/Girokonto", 0));
    paar.add(konto("41", "Bitpanda Werte Test", "Sonstige (nicht zuordenbar)", 0));
    paar.add(konto("42", "Interactive Cash Test", "Kontokorrent-/Girokonto", 0));
    List<hibiscus.depot.model.SpiegelZuordnung> zu = new ArrayList<hibiscus.depot.model.SpiegelZuordnung>();
    pruefe(befund(Quelle.BITPANDA, paar).getKonto() == null && befund(Quelle.BITPANDA, paar).getKandidaten().size() == 2,
        "ohne Zuordnung bleiben bei Bitpanda zwei Konten uebrig (wie bisher)");

    zu.add(new hibiscus.depot.model.SpiegelZuordnung(hibiscus.depot.model.Depot.ID_BITPANDA, hibiscus.depot.model.SpiegelZuordnung.CASH, 40));
    zu.add(new hibiscus.depot.model.SpiegelZuordnung(hibiscus.depot.model.Depot.ID_BITPANDA, hibiscus.depot.model.SpiegelZuordnung.DEPOT, 41));
    QuellenBefund bz = new QuellenBefund(Quelle.BITPANDA, paar, zu);
    pruefe(bz.getKonto() != null && bz.getKonto().getId().equals("40"), "Bitpanda mit Zuordnung: das Cash-Konto, nicht das Depotwert-Konto");
    pruefe(bz.getUrteil().startsWith("Gefunden") && !bz.getUrteil().contains("Mehrere"), "Bitpanda mit Zuordnung: kein 'Mehrere passende Konten': " + bz.getUrteil());
    pruefe(!bz.isAnlegenMoeglich(), "Bitpanda mit Zuordnung: Anlegen aus");

    List<hibiscus.depot.model.SpiegelZuordnung> nurWert = new ArrayList<hibiscus.depot.model.SpiegelZuordnung>();
    nurWert.add(new hibiscus.depot.model.SpiegelZuordnung(hibiscus.depot.model.Depot.ID_BITPANDA, hibiscus.depot.model.SpiegelZuordnung.DEPOT, 41));
    QuellenBefund bw = new QuellenBefund(Quelle.BITPANDA, paar, nurWert);
    pruefe(bw.getKonto() != null && bw.getKonto().getId().equals("40"), "nur das Depotwert-Konto zugeordnet: das andere Konto bleibt uebrig");

    List<hibiscus.depot.model.SpiegelZuordnung> nurCash = new ArrayList<hibiscus.depot.model.SpiegelZuordnung>();
    nurCash.add(new hibiscus.depot.model.SpiegelZuordnung(hibiscus.depot.model.Depot.ID_BITPANDA, hibiscus.depot.model.SpiegelZuordnung.CASH, 41));
    QuellenBefund bc = new QuellenBefund(Quelle.BITPANDA, paar, nurCash);
    pruefe(bc.getKonto() != null && bc.getKonto().getId().equals("41") && bc.getUrteil().contains("laut Zuordnung"),
        "nur das Cash-Konto zugeordnet: es entscheidet bei mehreren Konten und das Urteil sagt es: " + bc.getUrteil());

    List<hibiscus.depot.model.SpiegelZuordnung> fremd = new ArrayList<hibiscus.depot.model.SpiegelZuordnung>();
    fremd.add(new hibiscus.depot.model.SpiegelZuordnung(hibiscus.depot.model.Depot.ID_IBKR, hibiscus.depot.model.SpiegelZuordnung.CASH, 40));
    pruefe(new QuellenBefund(Quelle.BITPANDA, paar, fremd).getKandidaten().size() == 2,
        "Cash-Zuordnung eines anderen Depots entscheidet nicht fuer Bitpanda");
    List<hibiscus.depot.model.SpiegelZuordnung> ausserhalb = new ArrayList<hibiscus.depot.model.SpiegelZuordnung>();
    ausserhalb.add(new hibiscus.depot.model.SpiegelZuordnung(hibiscus.depot.model.Depot.ID_BITPANDA, hibiscus.depot.model.SpiegelZuordnung.CASH, 99));
    pruefe(new QuellenBefund(Quelle.BITPANDA, paar, ausserhalb).getKandidaten().size() == 2,
        "zugeordnetes Konto nicht unter den Treffern: nichts wird geraten");

    List<KontoInhalt> nurWertKonto = new ArrayList<KontoInhalt>();
    nurWertKonto.add(konto("41", "Bitpanda Werte Test", "Sonstige (nicht zuordenbar)", 0));
    QuellenBefund kw = new QuellenBefund(Quelle.BITPANDA, nurWertKonto, nurWert);
    pruefe(kw.getKandidaten().isEmpty() && kw.isAnlegenMoeglich(), "gibt es nur das Depotwert-Konto, fehlt das Cash-Konto der Quelle");

    pruefe(QuellenBefund.alle(paar, zu).size() == Quelle.values().length, "alle(): ein Befund je Quelle auch mit Zuordnung");
    for (QuellenBefund x : QuellenBefund.alle(paar, zu))
      if (x.getQuelle() == Quelle.BITPANDA)
        pruefe(x.getKonto() != null && x.getKonto().getId().equals("40"), "alle(): Bitpanda mit Zuordnung ist das Cash-Konto");
      else if (x.getQuelle() == Quelle.INTERACTIVE_BROKERS)
        pruefe(x.getKonto() != null && x.getKonto().getId().equals("42"), "alle(): Interactive Brokers bleibt unberuehrt");

    // Openbank und ING
    pruefe(Quelle.values().length == 6, "sechs Quellen: easyBank, drei Broker, Openbank, ING");
    pruefe(befund(Quelle.OPENBANK, konten).isAnlegenMoeglich(), "Openbank ohne Konto: Anlegen moeglich");
    pruefe(befund(Quelle.ING, konten).isAnlegenMoeglich(), "ING ohne Konto: Anlegen moeglich (auch wenn ein Name 'ing' enthaelt)");

    List<KontoInhalt> banken = new ArrayList<KontoInhalt>();
    banken.add(konto("20", "Open Bank Tagesgeld", "Sparkonto", 4));
    banken.add(konto("21", "ING-DiBa Girokonto", "Kontokorrent-/Girokonto", 9));
    banken.add(konto("22", "Marketing Konto", "Kontokorrent-/Girokonto", 0));
    banken.add(konto("23", "Housing Sparing", "Sparkonto", 0));
    banken.add(konto("24", "Wohnung (Ing)", "Sparkonto", 0));
    QuellenBefund o = befund(Quelle.OPENBANK, banken);
    pruefe(o.getKonto() != null && o.getKonto().getId().equals("20"), "Openbank: 'Open Bank' mit Leerzeichen erkannt");
    pruefe(!o.isAnlegenMoeglich(), "Openbank gefunden: Anlegen aus");
    QuellenBefund g = befund(Quelle.ING, banken);
    pruefe(g.getKandidaten().size() == 2, "ING: nur ganze Woerter 'ING' zaehlen (nicht Marketing, Housing, Sparing): " + g.getKandidaten().size());
    pruefe(g.getUrteil().contains("ING-DiBa Girokonto") && g.getUrteil().contains("Wohnung (Ing)"), "ING: beide Treffer im Urteil");
    List<KontoInhalt> ingEins = new ArrayList<KontoInhalt>();
    ingEins.add(konto("25", "ING Extra-Konto", "Sparkonto", 0));
    pruefe(befund(Quelle.ING, ingEins).getKonto() != null, "ING: 'ING Extra-Konto' erkannt");
    List<KontoInhalt> ingDiba = new ArrayList<KontoInhalt>();
    ingDiba.add(konto("26", "IngDiba", "Sparkonto", 0));
    pruefe(befund(Quelle.ING, ingDiba).getKonto() != null, "ING: 'IngDiba' zusammengeschrieben erkannt");
    pruefe(befund(Quelle.ING, konten).getKandidaten().isEmpty(), "ING: in den anderen Konten kein Treffer");

    // Online-Konten zaehlen mit und werden als solche genannt
    List<KontoInhalt> online = new ArrayList<KontoInhalt>();
    online.add(new KontoInhalt("30", "ING Girokonto", "123", "XX00 0000 0000 0000 00", "Kontokorrent-/Girokonto", Long.valueOf(0L), 12L,
        LocalDate.of(2030, 1, 2), LocalDate.of(2030, 2, 3), false));
    QuellenBefund on = befund(Quelle.ING, online);
    pruefe(on.getKonto() != null && !on.getKonto().isOffline(), "ING: Online-Konto gefunden");
    pruefe(!on.isAnlegenMoeglich(), "ING mit Online-Konto: kein zweites Konto anbieten");
    pruefe(on.getUrteil().startsWith("Gefunden (Online-Konto)") && on.getUrteil().contains("12 Ums"), "Urteil nennt das Online-Konto: " + on.getUrteil());
    pruefe(konto("1", "x", null, 0).isOffline(), "ohne Angabe gilt ein Konto als Offline-Konto");

    List<KontoInhalt> nurDepot = new ArrayList<KontoInhalt>();
    nurDepot.add(konto("9", "Bitpanda Depot", "Fonds-Depot bei einer Kapitalanlagegesellschaft", 0));
    pruefe(befund(Quelle.BITPANDA, nurDepot).isAnlegenMoeglich(), "ein Depot zaehlt nicht als Konto: Anlegen moeglich");
    pruefe(befund(Quelle.BITPANDA, nurDepot).getUrteil().startsWith("Kein Konto gefunden"), "Urteil: kein Konto gefunden");

    List<KontoInhalt> eins = new ArrayList<KontoInhalt>();
    eins.add(konto("10", "Bitpanda", "Sparkonto", 1));
    pruefe(befund(Quelle.BITPANDA, eins).getUrteil().contains("1 Umsatz."), "Einzahl: 1 Umsatz");

    Set<String> belegt = new HashSet<String>();
    pruefe(Quelle.freieKontonummer(belegt).equals("9001"), "erste freie Kontonummer 9001");
    belegt.add("9001");
    belegt.add("9002");
    belegt.add("5");
    pruefe(Quelle.freieKontonummer(belegt).equals("9003"), "belegte Nummern werden uebersprungen");
    pruefe(Quelle.freieKontonummer(belegt).matches("\\d{1,16}"), "nur Ziffern, nicht zu lang");
    pruefe(Quelle.BLZ.matches("\\d{8}"), "Platzhalter-BLZ hat acht Ziffern");

    // Vorschlag fuer die Konten des Spiegels: Cash-Konten und Depot-Konten getrennt nach der Art
    pruefe(Quelle.TRADE_REPUBLIC.kandidaten(konten, true).size() == 1 && Quelle.TRADE_REPUBLIC.kandidaten(konten, true).get(0).getId().equals("3"),
        "Depot-Konto: nur das Wertpapierdepot der Quelle");
    pruefe(Quelle.TRADE_REPUBLIC.kandidaten(konten, false).size() == 1 && Quelle.TRADE_REPUBLIC.kandidaten(konten, false).get(0).getId().equals("2"),
        "Cash-Konto: das Depot gehoert nicht dazu");
    pruefe(Quelle.INTERACTIVE_BROKERS.kandidaten(konten, true).isEmpty(), "kein Wertpapierdepot der Quelle: kein Vorschlag");
    pruefe(Quelle.fuerDepot(hibiscus.depot.model.Depot.ID_IBKR) == Quelle.INTERACTIVE_BROKERS, "Depot -1 ist Interactive Brokers");
    pruefe(Quelle.fuerDepot(hibiscus.depot.model.Depot.ID_TRADE_REPUBLIC) == Quelle.TRADE_REPUBLIC, "Depot -2 ist Trade Republic");
    pruefe(Quelle.fuerDepot(hibiscus.depot.model.Depot.ID_BITPANDA) == Quelle.BITPANDA, "Depot -3 ist Bitpanda");
    pruefe(Quelle.fuerDepot(5) == null && Quelle.fuerDepot(-7) == null, "andere Depots gehoeren zu keiner Quelle");

    for (Quelle q : Quelle.values())
      pruefe(q.getAnzeige().length() <= 27, "Anzeigename passt als Kontoinhaber (hoechstens 27 Zeichen): " + q.getAnzeige());

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("QuellenTest: alles in Ordnung");
  }
}
