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
      pruefe(b.isAnlegenMoeglich() == b.getQuelle().isAnlegbar(), "ohne Konten ist Anlegen nur bei den Brokern moeglich: " + b.getQuelle().getAnzeige());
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
