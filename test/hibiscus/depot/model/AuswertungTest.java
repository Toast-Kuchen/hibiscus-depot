package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Test der Auswertung mit erfundenen Daten.
 */
public class AuswertungTest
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

  private static Position pos(String name, String wert, String waehrung)
  {
    Position p = new Position();
    p.setName(name);
    if (wert != null)
      p.setWert(new BigDecimal(wert));
    p.setWertWaehrung(waehrung);
    return p;
  }

  public static void main(String[] args)
  {
    // Drei Positionen in EUR: 100, 300, 600 -> 10, 30, 60 Prozent
    List<Position> a = new ArrayList<Position>();
    a.add(pos("A", "100.00", "EUR"));
    a.add(pos("B", "300.00", "EUR"));
    a.add(pos("C", "600.00", "EUR"));
    pruefe("Summe 1000", new BigDecimal("1000.00").compareTo(Auswertung.summe(a)) == 0);
    pruefe("Waehrung EUR", "EUR".equals(Auswertung.waehrung(a)));
    Auswertung.setzeAnteile(a);
    pruefe("Anteil A 10", new BigDecimal("10.00").compareTo(a.get(0).getAnteil()) == 0);
    pruefe("Anteil B 30", new BigDecimal("30.00").compareTo(a.get(1).getAnteil()) == 0);
    pruefe("Anteil C 60", new BigDecimal("60.00").compareTo(a.get(2).getAnteil()) == 0);

    // Drittel: Rundung auf zwei Stellen
    List<Position> b = new ArrayList<Position>();
    b.add(pos("X", "1.00", "EUR"));
    b.add(pos("Y", "1.00", "EUR"));
    b.add(pos("Z", "1.00", "EUR"));
    Auswertung.setzeAnteile(b);
    pruefe("Drittel 33,33", new BigDecimal("33.33").compareTo(b.get(0).getAnteil()) == 0);

    // Position ohne Kurswert: zaehlt nicht mit, hat keinen Anteil
    List<Position> c = new ArrayList<Position>();
    c.add(pos("P", "200.00", "EUR"));
    c.add(pos("Q", null, null));
    Auswertung.setzeAnteile(c);
    pruefe("ohne Kurs: Anzahl 1", Auswertung.ohneKurs(c) == 1);
    pruefe("ohne Kurs: Summe 200", new BigDecimal("200.00").compareTo(Auswertung.summe(c)) == 0);
    pruefe("ohne Kurs: Anteil P 100", new BigDecimal("100.00").compareTo(c.get(0).getAnteil()) == 0);
    pruefe("ohne Kurs: Anteil Q leer", c.get(1).getAnteil() == null);

    // Gemischte Waehrungen: keine Summe, keine Anteile
    List<Position> d = new ArrayList<Position>();
    d.add(pos("E", "100.00", "EUR"));
    d.add(pos("F", "100.00", "USD"));
    Auswertung.setzeAnteile(d);
    pruefe("gemischt: keine Summe", Auswertung.summe(d) == null);
    pruefe("gemischt: keine Waehrung", Auswertung.waehrung(d) == null);
    pruefe("gemischt: kein Anteil", d.get(0).getAnteil() == null && d.get(1).getAnteil() == null);

    // Einstandswert und Gewinn
    List<Position> g = new ArrayList<Position>();
    Position g1 = pos("Aktie", "1100.00", "EUR");
    g1.setStueck(new BigDecimal("10"));
    g1.setBestandsart("St\u00fcck");
    g1.setEinstandskurs(new BigDecimal("90.0"));
    g1.setEinstandEinheit("EUR");
    g.add(g1);
    Position g2 = pos("Anleihe", "4925.00", "EUR");
    g2.setStueck(new BigDecimal("5000"));
    g2.setBestandsart("Nennwert");
    g2.setEinstandskurs(new BigDecimal("99.0"));
    g2.setEinstandEinheit("%");
    g.add(g2);
    Position g3 = pos("Ohne Einstand", "50.00", "EUR");
    g3.setStueck(new BigDecimal("1"));
    g3.setBestandsart("St\u00fcck");
    g.add(g3);
    Auswertung.setzeEinstand(g);
    pruefe("Einstandswert Aktie 900", new BigDecimal("900.00").compareTo(g1.getEinstandswert()) == 0);
    pruefe("Gewinn Aktie 200", new BigDecimal("200.00").compareTo(g1.getGewinn()) == 0);
    pruefe("Gewinn Aktie 22,22 Prozent", new BigDecimal("22.22").compareTo(g1.getGewinnProzent()) == 0);
    pruefe("Einstandswert Anleihe 4950 (Nennwert mal Prozent durch 100)", new BigDecimal("4950.00").compareTo(g2.getEinstandswert()) == 0);
    pruefe("Verlust Anleihe -25", new BigDecimal("-25.00").compareTo(g2.getGewinn()) == 0);
    pruefe("Verlust Anleihe -0,51 Prozent", new BigDecimal("-0.51").compareTo(g2.getGewinnProzent()) == 0);
    pruefe("ohne Einstandskurs: nichts", g3.getEinstandswert() == null && g3.getGewinn() == null && g3.getGewinnProzent() == null);
    pruefe("zwei von drei mit Einstandskurs", Auswertung.mitEinstandskurs(g) == 2);
    Auswertung.GewinnSumme gs = Auswertung.gewinnSumme(g);
    pruefe("Summe ueber zwei Positionen", gs != null && gs.anzahl == 2 && gs.von == 3);
    pruefe("Summe Einstandswert 5850", gs != null && new BigDecimal("5850.00").compareTo(gs.einstandswert) == 0);
    pruefe("Summe Gewinn 175", gs != null && new BigDecimal("175.00").compareTo(gs.gewinn) == 0);
    pruefe("Summe Gewinn in Prozent", gs != null && new BigDecimal("2.99").compareTo(gs.gewinnProzent) == 0);

    // Unklare Einheiten: es wird nichts geraten
    List<Position> u = new ArrayList<Position>();
    Position u1 = pos("Stueck mit Prozent", "100.00", "EUR");
    u1.setStueck(new BigDecimal("2"));
    u1.setBestandsart("St\u00fcck");
    u1.setEinstandskurs(new BigDecimal("40"));
    u1.setEinstandEinheit("%");
    u.add(u1);
    Position u2 = pos("Nennwert mit Euro", "100.00", "EUR");
    u2.setStueck(new BigDecimal("100"));
    u2.setBestandsart("Nennwert");
    u2.setEinstandskurs(new BigDecimal("0.9"));
    u2.setEinstandEinheit("EUR");
    u.add(u2);
    Position u3 = pos("Fremde Waehrung", "100.00", "EUR");
    u3.setStueck(new BigDecimal("2"));
    u3.setBestandsart("St\u00fcck");
    u3.setEinstandskurs(new BigDecimal("40"));
    u3.setEinstandEinheit("USD");
    u.add(u3);
    Position u4 = pos("Ohne Einheit", "100.00", "EUR");
    u4.setStueck(new BigDecimal("2"));
    u4.setBestandsart("St\u00fcck");
    u4.setEinstandskurs(new BigDecimal("40"));
    u.add(u4);
    Auswertung.setzeEinstand(u);
    pruefe("unklar: Prozent bei Stueckbestand", u1.getEinstandswert() == null && u1.getGewinn() == null);
    pruefe("unklar: Euro bei Nennwert", u2.getEinstandswert() == null && u2.getGewinn() == null);
    pruefe("unklar: andere Waehrung", u3.getEinstandswert() == null && u3.getGewinn() == null);
    pruefe("unklar: ohne Einheit", u4.getEinstandswert() == null && u4.getGewinn() == null);
    pruefe("unklar: keine Summe", Auswertung.gewinnSumme(u) == null);
    pruefe("unklar: Einstandskurs trotzdem gezaehlt", Auswertung.mitEinstandskurs(u) == 4);

    // Ohne Kurswert: Einstandswert ja, Gewinn nein
    Position k1 = pos("Ohne Kurs", null, null);
    k1.setStueck(new BigDecimal("3"));
    k1.setBestandsart("St\u00fcck");
    k1.setEinstandskurs(new BigDecimal("10"));
    k1.setEinstandEinheit("EUR");
    List<Position> kl = new ArrayList<Position>();
    kl.add(k1);
    Auswertung.setzeEinstand(kl);
    pruefe("ohne Kurswert: Einstandswert 30, kein Gewinn", new BigDecimal("30.00").compareTo(k1.getEinstandswert()) == 0 && k1.getGewinn() == null);

    // Bargeld: nur die Bargeld-Zeilen in der Waehrung des Standes
    List<Position> mitBar = new ArrayList<Position>();
    mitBar.add(pos("Papier", "100", "EUR"));
    mitBar.add(pos(CsvQuelle.TRADE_REPUBLIC.getBargeldName(), "40.50", "EUR"));
    mitBar.add(pos("Bargeld und Abgrenzungen", "9.50", "EUR"));
    mitBar.add(pos("Bargeld und Abgrenzungen", "1000", "USD"));
    mitBar.add(pos("Bargeld und Abgrenzungen", null, "EUR"));
    pruefe("Bargeld: Summe der Bargeld-Zeilen in Euro, Papier, Fremdwaehrung und Zeile ohne Wert zaehlen nicht",
        new BigDecimal("50.00").compareTo(Auswertung.bargeld(mitBar, "EUR")) == 0 && new BigDecimal("50.00").compareTo(Auswertung.bargeld(mitBar, null)) == 0);
    pruefe("Bargeld: in USD zaehlt nur die Zeile in USD", new BigDecimal("1000").compareTo(Auswertung.bargeld(mitBar, "USD")) == 0);
    pruefe("Bargeld: ohne Bargeld-Zeile ist es 0, null ergibt 0", Auswertung.bargeld(a, "EUR").signum() == 0 && Auswertung.bargeld(null, "EUR").signum() == 0);

    // Leere Liste
    List<Position> e = new ArrayList<Position>();
    pruefe("leer: keine Summe", Auswertung.summe(e) == null);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in AuswertungTest");
      System.exit(1);
    }
    System.out.println("AuswertungTest: alles in Ordnung");
  }
}
