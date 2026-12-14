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
   * Die Summe der Bargeld-Zeilen (siehe {@link Klassen#istBargeld(Position)}) in einer Waehrung. Eine Zeile in einer anderen Waehrung oder
   * ohne Wert zaehlt nicht.
   * @param list die Positionen.
   * @param waehrung die Waehrung, in der gesummt wird (die des Standes); null nimmt die Zeilen ohne Waehrungsangabe und die Euro-Zeilen.
   * @return die Summe, 0, wenn es keine Bargeld-Zeile gibt.
   */
  public static BigDecimal bargeld(List<Position> list, String waehrung)
  {
    BigDecimal sum = BigDecimal.ZERO;
    if (list == null)
      return sum;
    String soll = waehrung != null ? waehrung.trim() : "EUR";
    for (Position p : list)
    {
      if (!Klassen.istBargeld(p) || p.getWert() == null)
        continue;
      String w = p.getWertWaehrung();
      if (w == null || w.trim().length() == 0 || soll.equals(w.trim()))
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

  /**
   * Der Einstandswert einer Position: Bestand mal Einstandskurs, bei Anleihen (Bestand als Nennwert, Einstandskurs in
   * Prozent) durch 100. Eine Kombination, deren Bedeutung nicht sicher ist, ergibt keinen Wert: Prozent bei einem
   * Stueckbestand, ein Waehrungsbetrag bei einem Nennwert, oder eine Waehrung, die nicht zur Waehrung des Kurswerts
   * passt. Es wird nichts geraten.
   * @param p die Position.
   * @return der Einstandswert (zwei Nachkommastellen) oder null.
   */
  public static BigDecimal einstandswert(Position p)
  {
    if (p.getEinstandskurs() == null || p.getStueck() == null || p.getEinstandEinheit() == null)
      return null;
    String e = p.getEinstandEinheit().trim();
    boolean nennwert = "Nennwert".equalsIgnoreCase(p.getBestandsart());
    BigDecimal w = p.getStueck().multiply(p.getEinstandskurs());
    if ("%".equals(e))
    {
      if (!nennwert)
        return null;
      w = w.divide(new BigDecimal(100));
    }
    else
    {
      if (nennwert || e.length() == 0)
        return null;
      String wc = p.getWertWaehrung();
      if (wc != null && wc.trim().length() > 0 && !wc.trim().equals(e))
        return null;
    }
    return w.setScale(2, RoundingMode.HALF_UP);
  }

  /**
   * Setzt bei jeder Position Einstandswert, Gewinn und Gewinn in Prozent, soweit sie sicher berechenbar sind.
   * Der Gewinn braucht einen Kurswert in derselben Waehrung wie der Einstandswert und einen Einstandswert groesser 0.
   * @param list die Positionen.
   */
  public static void setzeEinstand(List<Position> list)
  {
    for (Position p : list)
    {
      BigDecimal ew = einstandswert(p);
      p.setEinstandswert(ew);
      p.setGewinn(null);
      p.setGewinnProzent(null);
      if (ew == null || ew.signum() <= 0 || p.getWert() == null)
        continue;
      // Waehrung des Einstandswerts: die des Einstandskurses, bei Prozent die des Kurswerts.
      String ec = "%".equals(p.getEinstandEinheit().trim()) ? p.getWertWaehrung() : p.getEinstandEinheit().trim();
      String wc = p.getWertWaehrung();
      if (ec == null || wc == null || !ec.trim().equals(wc.trim()))
        continue;
      BigDecimal g = p.getWert().subtract(ew);
      p.setGewinn(g);
      p.setGewinnProzent(g.multiply(new BigDecimal(100)).divide(ew, 2, RoundingMode.HALF_UP));
    }
  }

  /** Summe ueber die Positionen, bei denen Einstandswert und Kurswert bekannt sind. */
  public static final class GewinnSumme
  {
    public final int anzahl;
    public final int von;
    public final BigDecimal einstandswert;
    public final BigDecimal wert;
    public final BigDecimal gewinn;
    public final BigDecimal gewinnProzent;
    public final String waehrung;

    GewinnSumme(int anzahl, int von, BigDecimal einstandswert, BigDecimal wert, String waehrung)
    {
      this.anzahl = anzahl;
      this.von = von;
      this.einstandswert = einstandswert;
      this.wert = wert;
      this.gewinn = wert.subtract(einstandswert);
      this.gewinnProzent = einstandswert.signum() > 0
          ? this.gewinn.multiply(new BigDecimal(100)).divide(einstandswert, 2, RoundingMode.HALF_UP) : null;
      this.waehrung = waehrung;
    }
  }

  /**
   * Summiert Einstandswert, Kurswert und Gewinn der Positionen, deren Gewinn berechnet ist (siehe
   * {@link #setzeEinstand(List)}, muss vorher laufen). Positionen ohne Einstandskurs zaehlen nicht mit; deshalb
   * nennt das Ergebnis, bei wie vielen von allen Positionen es gilt.
   * @param list die Positionen.
   * @return die Summe oder null, wenn keine Position einen Gewinn hat oder die Waehrungen gemischt sind.
   */
  public static GewinnSumme gewinnSumme(List<Position> list)
  {
    BigDecimal e = BigDecimal.ZERO;
    BigDecimal w = BigDecimal.ZERO;
    String waehrung = null;
    int n = 0;
    for (Position p : list)
    {
      if (p.getGewinn() == null || p.getEinstandswert() == null || p.getWert() == null)
        continue;
      String c = p.getWertWaehrung().trim();
      if (waehrung == null)
        waehrung = c;
      else if (!waehrung.equals(c))
        return null;
      e = e.add(p.getEinstandswert());
      w = w.add(p.getWert());
      ++n;
    }
    return n == 0 ? null : new GewinnSumme(n, list.size(), e, w, waehrung);
  }

  /**
   * @param list die Positionen.
   * @return Anzahl der Positionen, fuer die die Quelle einen Einstandskurs geliefert hat.
   */
  public static int mitEinstandskurs(List<Position> list)
  {
    int n = 0;
    for (Position p : list)
    {
      if (p.getEinstandskurs() != null)
        ++n;
    }
    return n;
  }
}
