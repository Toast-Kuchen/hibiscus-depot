package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Einfache Auswertungen ueber eine Liste von Positionen: Summe, Anteile, Anzahl ohne Kurs.
 * Es wird nichts geschaetzt: Eine Position ohne Kurswert zaehlt nicht mit, und gemischte Waehrungen
 * werden nicht zusammengezaehlt (dann gibt es keine Summe und keine Anteile).
 */
public class Auswertung
{
  /**
   * Liefert die gemeinsame Waehrung aller Positionen mit Kurswert.
   * @param list die Positionen.
   * @return die Waehrung, oder null wenn keine Position einen Kurswert hat oder die Waehrungen gemischt sind.
   */
  public static String waehrung(List<Position> list)
  {
    String w = null;
    for (Position p : list)
    {
      if (p.getWert() == null)
        continue;
      String c = p.getWertWaehrung();
      if (c == null || c.trim().length() == 0)
        return null;
      if (w == null)
        w = c;
      else if (!w.equals(c))
        return null;
    }
    return w;
  }

  /**
   * Summiert die Kurswerte.
   * @param list die Positionen.
   * @return die Summe, oder null wenn es keine gemeinsame Waehrung gibt (siehe {@link #waehrung(List)}).
   */
  public static BigDecimal summe(List<Position> list)
  {
    if (waehrung(list) == null)
      return null;
    BigDecimal sum = BigDecimal.ZERO;
    for (Position p : list)
    {
      if (p.getWert() != null)
        sum = sum.add(p.getWert());
    }
    return sum;
  }

  /**
   * @param list die Positionen.
   * @return Anzahl der Positionen ohne Kurswert.
   */
  public static int ohneKurs(List<Position> list)
  {
    int n = 0;
    for (Position p : list)
    {
      if (p.getWert() == null)
        ++n;
    }
    return n;
  }

  /**
   * Setzt bei jeder Position mit Kurswert den Anteil am Gesamtwert in Prozent (zwei Nachkommastellen).
   * Ohne gueltige Summe (keine gemeinsame Waehrung, Summe null oder kleiner gleich 0) bleiben alle Anteile leer.
   * @param list die Positionen.
   */
  public static void setzeAnteile(List<Position> list)
  {
    BigDecimal sum = summe(list);
    for (Position p : list)
    {
      if (sum == null || sum.signum() <= 0 || p.getWert() == null)
        p.setAnteil(null);
      else
        p.setAnteil(p.getWert().multiply(new BigDecimal(100)).divide(sum, 2, RoundingMode.HALF_UP));
    }
  }
}
