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
