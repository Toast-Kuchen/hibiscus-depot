package hibiscus.depot.store;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.SpiegelWerte;
import hibiscus.depot.model.SpiegelZuordnung;

/**
 * Prueft die Werte, die in die Konten von Hibiscus geschrieben werden (Cash und Depotwert), die Zuordnung der Konten und das Eintragen.
 * Erfundene Daten, H2 im Speicher, ein Ersatz fuer Hibiscus.
 */
public class SpiegelTest
{
  private static int fehler = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private static boolean gleich(String soll, BigDecimal ist)
  {
    return ist != null && new BigDecimal(soll).compareTo(ist) == 0;
  }

  /** Ein Ersatz fuer die Konten von Hibiscus: merkt sich die gesetzten Salden. */
  private static class Falsch implements SpiegelEintrag.Konten
  {
    final Map<Integer, String> namen = new HashMap<Integer, String>();
    final Map<Integer, String> waehrungen = new HashMap<Integer, String>();
    final Map<Integer, BigDecimal> salden = new HashMap<Integer, BigDecimal>();
    int schreibzugriffe = 0;

    public String name(int kontoId)
    {
      return this.namen.get(Integer.valueOf(kontoId));
    }

    public String waehrung(int kontoId)
    {
      return this.waehrungen.get(Integer.valueOf(kontoId));
    }

    public void setzeSaldo(int kontoId, BigDecimal wert)
    {
      this.schreibzugriffe++;
      this.salden.put(Integer.valueOf(kontoId), wert);
    }
  }

  private static Position pos(String isin, String name, String stueck, String kurs, String wert)
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setName(name);
    p.setStueck(new BigDecimal(stueck));
    p.setBestandsart("St\u00fcck");
    if (kurs != null)
    {
      p.setKurs(new BigDecimal(kurs));
      p.setKursEinheit("EUR");
    }
    if (wert != null)
      p.setWert(new BigDecimal(wert));
    p.setWertWaehrung(wert != null ? "EUR" : null);
    return p;
  }

  private static Position bargeld(String wert)
  {
    Position p = new Position();
    p.setName("Bargeld und Abgrenzungen");
    p.setWert(new BigDecimal(wert));
    p.setWertWaehrung("EUR");
    return p;
  }

  public static void main(String[] args) throws Exception
  {
    // ---- reine Rechnung
    SpiegelWerte ok = SpiegelWerte.berechne(true, "EUR", new BigDecimal("1250.505"), new BigDecimal("250.505"), 0);
    pruefe("Cash auf zwei Stellen gerundet (halbe Cent nach oben)", gleich("250.51", ok.getCash()) && ok.getCash().scale() == 2);
    pruefe("Depotwert ist Summe minus Cash", gleich("1000.00", ok.getDepot()) && ok.getDepot().scale() == 2);
    pruefe("vollstaendig: keine Hinweise", ok.getCashHinweis() == null && ok.getDepotHinweis() == null);
    pruefe("wert(art) liefert die Werte der Art", ok.wert(SpiegelZuordnung.CASH) == ok.getCash() && ok.wert(SpiegelZuordnung.DEPOT) == ok.getDepot());

    SpiegelWerte ohneStand = SpiegelWerte.berechne(false, null, null, null, 0);
    pruefe("ohne Stand nichts, mit Hinweis", ohneStand.getCash() == null && ohneStand.getDepot() == null && ohneStand.getCashHinweis() != null
        && ohneStand.getDepotHinweis() != null);
    SpiegelWerte ohneSumme = SpiegelWerte.berechne(true, "EUR", null, new BigDecimal("5"), 0);
    pruefe("ohne Summe nichts", ohneSumme.getCash() == null && ohneSumme.getDepot() == null);
    SpiegelWerte usd = SpiegelWerte.berechne(true, "USD", new BigDecimal("1000"), new BigDecimal("100"), 0);
    pruefe("Dollar wird nicht umgerechnet: nichts", usd.getCash() == null && usd.getDepot() == null && usd.getCashHinweis().contains("Euro"));
    SpiegelWerte gemischt = SpiegelWerte.berechne(true, null, new BigDecimal("1000"), new BigDecimal("100"), 0);
    pruefe("gemischte Waehrung: nichts", gemischt.getCash() == null && gemischt.getDepot() == null);
    SpiegelWerte unklar = SpiegelWerte.berechne(true, "EUR", new BigDecimal("1000"), null, 0);
    pruefe("Cash nicht trennbar: weder Cash noch Depotwert (nichts geschaetzt)", unklar.getCash() == null && unklar.getDepot() == null
        && unklar.getCashHinweis().contains("trennt"));
    SpiegelWerte kurse = SpiegelWerte.berechne(true, "EUR", new BigDecimal("1000"), new BigDecimal("100"), 2);
    pruefe("fehlende Kurse: Cash ja, Depotwert nein", gleich("100.00", kurse.getCash()) && kurse.getDepot() == null
        && kurse.getDepotHinweis().contains("2 Papiere"));
    SpiegelWerte einKurs = SpiegelWerte.berechne(true, "EUR", new BigDecimal("1000"), new BigDecimal("100"), 1);
    pruefe("ein Papier ohne Kurs: Einzahl im Hinweis", einKurs.getDepotHinweis().contains("1 Papier fehlt"));
    SpiegelWerte minus = SpiegelWerte.berechne(true, "EUR", new BigDecimal("900"), new BigDecimal("-100"), 0);
    pruefe("Cash im Minus bleibt Minus, Depotwert dann Summe plus Minusbetrag", gleich("-100.00", minus.getCash()) && gleich("1000.00", minus.getDepot()));
    SpiegelWerte null0 = SpiegelWerte.berechne(true, "EUR", new BigDecimal("1000"), BigDecimal.ZERO, 0);
    pruefe("Cash 0 ist ein Wert (nicht unbekannt)", gleich("0", null0.getCash()) && gleich("1000", null0.getDepot()));

    // ---- Zuordnung im Speicher
    Class.forName("org.h2.Driver");
    Connection conn = DriverManager.getConnection("jdbc:h2:mem:spiegeltest;DB_CLOSE_DELAY=-1");
    conn.setAutoCommit(false);
    DepotSpeicher s = new DepotSpeicher(new DepotSpeicherTest.Jdbc(conn));
    s.anlegen();
    s.anlegen(); // darf nicht scheitern
    pruefe("zu Beginn keine Zuordnung", s.spiegel().isEmpty());

    s.depotAnlegen(new Depot(-1, "Beispiel Broker", "Beispiel", Depot.QUELLE_FLEX, "EUR"));
    s.depotAnlegen(new Depot(-2, "Beispiel Sparbank", "Beispiel", Depot.QUELLE_CSV, "EUR"));
    s.depotAnlegen(new Depot(-3, "Beispiel Leer", "Beispiel", Depot.QUELLE_CSV, "EUR"));

    s.spiegelSetzen(-1, SpiegelZuordnung.CASH, 11);
    s.spiegelSetzen(-1, SpiegelZuordnung.DEPOT, 12);
    pruefe("zwei Zuordnungen gespeichert", s.spiegel().size() == 2);
    boolean ersetzt = false;
    s.spiegelSetzen(-1, SpiegelZuordnung.CASH, 13);
    for (SpiegelZuordnung z : s.spiegel())
      if (z.getDepotId() == -1 && z.isCash())
        ersetzt = z.getKontoId() == 13;
    pruefe("neue Zuordnung derselben Art ersetzt die alte", ersetzt && s.spiegel().size() == 2);
    s.spiegelSetzen(-1, SpiegelZuordnung.CASH, 13); // dasselbe noch einmal: kein Fehler
    pruefe("dieselbe Zuordnung noch einmal bleibt eine", s.spiegel().size() == 2);

    boolean abgelehnt = false;
    try
    {
      s.spiegelSetzen(-2, SpiegelZuordnung.CASH, 12);
    }
    catch (Exception e)
    {
      abgelehnt = true;
    }
    pruefe("ein Konto, das schon vergeben ist, wird abgelehnt", abgelehnt && s.spiegel().size() == 2);
    boolean selbeDepotAndereArt = false;
    try
    {
      s.spiegelSetzen(-1, SpiegelZuordnung.DEPOT, 13);
    }
    catch (Exception e)
    {
      selbeDepotAndereArt = true;
    }
    pruefe("dasselbe Konto fuer Cash und Depotwert desselben Depots wird abgelehnt", selbeDepotAndereArt);
    boolean artFalsch = false;
    try
    {
      s.spiegelSetzen(-1, "XYZ", 99);
    }
    catch (IllegalArgumentException e)
    {
      artFalsch = true;
    }
    pruefe("unbekannte Art wird abgelehnt", artFalsch);

    s.spiegelEntfernen(-1, SpiegelZuordnung.DEPOT);
    pruefe("Zuordnung entfernt", s.spiegel().size() == 1 && s.spiegel().get(0).isCash());
    s.spiegelSetzen(-1, SpiegelZuordnung.DEPOT, 12);

    // ---- Eintragen
    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    List<Position> broker = new ArrayList<Position>();
    broker.add(pos("XX0000000001", "Beispiel Papier", "10", "100", "1000.00"));
    broker.add(bargeld("250.505"));
    s.speichern(-1, f.parse("2030-03-04 10:00:00"), null, "Flex", broker);
    // ein Nachtrag mit anderen Zahlen darf nicht zaehlen (nur der echte Abruf)
    List<Position> nachtrag = new ArrayList<Position>();
    nachtrag.add(pos("XX0000000001", "Beispiel Papier", "10", "999", "9990.00"));
    s.speichernNachtrag(-1, f.parse("2030-03-10 00:00:00"), nachtrag);

    Falsch hib = new Falsch();
    hib.namen.put(Integer.valueOf(13), "Beispiel Cash");
    hib.namen.put(Integer.valueOf(12), "Beispiel Depot");
    SpiegelEintrag.Ergebnis erg = SpiegelEintrag.eintragen(s, hib);
    pruefe("Cash geschrieben: 250,51", gleich("250.51", hib.salden.get(Integer.valueOf(13))));
    pruefe("Depotwert geschrieben: 1000,00 (der Nachtrag zaehlt nicht)", gleich("1000.00", hib.salden.get(Integer.valueOf(12))));
    pruefe("zwei geschrieben, keines verweigert", erg.getGeschrieben() == 2 && erg.getNichtGeschrieben() == 0);
    pruefe("Zeilen nennen Depot, Konto, Betrag und Stand", erg.text().contains("Beispiel Broker, Cash: Saldo von \"Beispiel Cash\" auf 250,51 EUR gesetzt (Stand vom 04.03.2030)")
        && erg.text().contains("Beispiel Broker, Depotwert: Saldo von \"Beispiel Depot\" auf 1.000,00 EUR gesetzt"));
    pruefe("kurze Meldung", "2 Salden gesetzt.".equals(erg.kurz()));

    // Konto fehlt in Hibiscus, Konto in Dollar, Depot ohne Stand
    s.spiegelSetzen(-2, SpiegelZuordnung.CASH, 21);
    s.spiegelSetzen(-3, SpiegelZuordnung.CASH, 31);
    hib.namen.put(Integer.valueOf(31), "Beispiel Leer Cash");
    hib.namen.remove(Integer.valueOf(13));
    List<Position> sparbank = new ArrayList<Position>();
    sparbank.add(pos("XX0000000002", "Beispiel Fonds", "5", "20", "100.00"));
    sparbank.add(bargeld("5"));
    s.speichern(-2, f.parse("2030-03-04 11:00:00"), null, "CSV", sparbank);
    hib.salden.clear();
    erg = SpiegelEintrag.eintragen(s, hib);
    pruefe("ein Konto, das es nicht mehr gibt, bekommt nichts und wird genannt", !hib.salden.containsKey(Integer.valueOf(13))
        && erg.text().contains("Beispiel Broker, Cash: nicht geschrieben. Das zugeordnete Konto gibt es in Hibiscus nicht mehr"));
    pruefe("die anderen Konten werden trotzdem geschrieben", gleich("1000.00", hib.salden.get(Integer.valueOf(12))));
    pruefe("Depot ohne Stand: nichts geschrieben, Hinweis", !hib.salden.containsKey(Integer.valueOf(31))
        && erg.text().contains("Beispiel Leer, Cash: nicht geschrieben. Es ist noch kein Abruf oder Import gespeichert."));
    pruefe("Konto 21 gibt es nicht in Hibiscus: nichts", !hib.salden.containsKey(Integer.valueOf(21)));
    pruefe("Zaehler: 1 geschrieben, 3 nicht", erg.getGeschrieben() == 1 && erg.getNichtGeschrieben() == 3);
    pruefe("kurze Meldung nennt die Verweigerten", erg.kurz().contains("1 Saldo gesetzt") && erg.kurz().contains("3 nicht"));

    hib.namen.put(Integer.valueOf(21), "Beispiel Sparbank Cash");
    hib.waehrungen.put(Integer.valueOf(21), "USD");
    hib.salden.clear();
    erg = SpiegelEintrag.eintragen(s, hib);
    pruefe("Konto in anderer Waehrung bekommt nichts", !hib.salden.containsKey(Integer.valueOf(21)) && erg.text().contains("f\u00fchrt die W\u00e4hrung USD"));
    hib.waehrungen.put(Integer.valueOf(21), "eur");
    hib.salden.clear();
    erg = SpiegelEintrag.eintragen(s, hib);
    pruefe("Waehrung eur (klein) gilt als Euro", gleich("5.00", hib.salden.get(Integer.valueOf(21))));

    // ohne Zuordnung nichts
    Falsch leer = new Falsch();
    Connection conn2 = DriverManager.getConnection("jdbc:h2:mem:spiegeltest2;DB_CLOSE_DELAY=-1");
    conn2.setAutoCommit(false);
    DepotSpeicher s2 = new DepotSpeicher(new DepotSpeicherTest.Jdbc(conn2));
    s2.anlegen();
    SpiegelEintrag.Ergebnis e2 = SpiegelEintrag.eintragen(s2, leer);
    pruefe("ohne Zuordnung wird nichts geschrieben und nichts gemeldet", leer.schreibzugriffe == 0 && e2.getZeilen().isEmpty()
        && "Keine Konten zugeordnet.".equals(e2.kurz()));

    // Depot loeschen nimmt die Zuordnung mit (ein Depot ohne Daten)
    s.depotAnlegen(new Depot(-9, "Beispiel Neu", "Beispiel", Depot.QUELLE_CSV, "EUR"));
    s.spiegelSetzen(-9, SpiegelZuordnung.CASH, 91);
    s.depotLoeschen(-9);
    boolean weg = true;
    for (SpiegelZuordnung z : s.spiegel())
      if (z.getDepotId() == -9)
        weg = false;
    pruefe("Depot geloescht: seine Zuordnung ist weg", weg);
    s.spiegelSetzen(-3, SpiegelZuordnung.DEPOT, 91); // das Konto 91 ist wieder frei

    conn2.close();
    conn.close();
    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in SpiegelTest");
      System.exit(1);
    }
    System.out.println("SpiegelTest: alles in Ordnung");
  }
}
