package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.TreeSet;

/**
 * Rechnet die Reihen fuer die Liniendiagramme: die Entwicklung der Depots aus den gespeicherten Staenden und der
 * Kursverlauf eines Papiers aus den gespeicherten Kursen. Es wird nichts geschaetzt und nichts dazugedichtet:
 * Stand und Kurs sind die gespeicherten Werte an ihrem Tag.
 */
public class Verlauf
{
  /**
   * Die Punkte der Staende eines Depots in Euro, aufsteigend nach Tag. Staende ohne Summe oder in einer anderen
   * Waehrung fehlen.
   * @param staende die Staende.
   * @return die Punkte.
   */
  public static List<Punkt> staende(List<StandPunkt> staende)
  {
    List<Punkt> result = new ArrayList<Punkt>();
    for (StandPunkt s : sortiert(staende))
    {
      if (s.getSumme() != null && "EUR".equals(s.getWaehrung()))
        result.add(new Punkt(s.getTag(), s.getSumme()));
    }
    return result;
  }

  private static List<StandPunkt> sortiert(List<StandPunkt> staende)
  {
    List<StandPunkt> list = new ArrayList<StandPunkt>(staende);
    Collections.sort(list, new Comparator<StandPunkt>()
    {
      public int compare(StandPunkt a, StandPunkt b)
      {
        return a.getTag().compareTo(b.getTag());
      }
    });
    return list;
  }

  /**
   * Der Gesamtwert aller Depots an jedem Tag, an dem mindestens ein Depot einen Stand hat: Von jedem Depot zaehlt der
   * letzte Stand bis zu diesem Tag; ein Depot, das noch keinen Stand hatte, zaehlt noch nicht mit.
   * @param proDepot je Depot die Punkte (siehe {@link #staende(List)}).
   * @return die Punkte der Summe, aufsteigend nach Tag.
   */
  public static List<Punkt> gesamt(List<List<Punkt>> proDepot)
  {
    TreeSet<Date> tage = new TreeSet<Date>();
    for (List<Punkt> l : proDepot)
    {
      for (Punkt p : l)
        tage.add(p.getTag());
    }
    List<Punkt> result = new ArrayList<Punkt>();
    for (Date tag : tage)
    {
      BigDecimal summe = BigDecimal.ZERO;
      for (List<Punkt> l : proDepot)
      {
        Punkt letzter = null;
        for (Punkt p : l)
        {
          if (!p.getTag().after(tag) && (letzter == null || !p.getTag().before(letzter.getTag())))
            letzter = p;
        }
        if (letzter != null)
          summe = summe.add(letzter.getWert());
      }
      result.add(new Punkt(tag, summe));
    }
    return result;
  }

  /**
   * Die Punkte ab einem Tag (einschliesslich). Es wird nichts hinzugerechnet: Liegt kein Punkt genau auf dem Tag, beginnt die
   * Reihe am ersten Punkt danach.
   * @param punkte die Reihe, aufsteigend nach Tag.
   * @param von der erste Tag oder null fuer alle.
   * @return die Punkte im Zeitraum.
   */
  public static List<Punkt> ab(List<Punkt> punkte, Date von)
  {
    List<Punkt> result = new ArrayList<Punkt>();
    for (Punkt p : punkte)
    {
      if (von == null || !p.getTag().before(von))
        result.add(p);
    }
    return result;
  }

  /**
   * Macht eine Reihe mit nur einem Punkt sichtbar. Ein einzelner Punkt ergibt im Liniendiagramm von Hibiscus nichts Sichtbares
   * (ohne Symbole) und eine Zeitachse ueber Jahrzehnte. Deshalb wird er als kurze waagerechte Strecke gezeichnet: derselbe Wert am
   * Tag danach. Das ist nur zum Zeichnen; gespeichert und gerechnet wird mit dem einen Punkt, und der Titel des Diagramms sagt, dass
   * es erst einen Stand gibt. Reihen mit keinem oder mehreren Punkten bleiben, wie sie sind.
   * @param punkte die Reihe, aufsteigend nach Tag.
   * @return die Reihe zum Zeichnen (bei einem Punkt eine neue Liste mit zwei Punkten, sonst dieselbe Liste).
   */
  public static List<Punkt> sichtbar(List<Punkt> punkte)
  {
    if (punkte == null || punkte.size() != 1)
      return punkte;
    Punkt p = punkte.get(0);
    if (p == null || p.getTag() == null || p.getWert() == null)
      return punkte;
    java.util.Calendar c = java.util.Calendar.getInstance();
    c.setTime(p.getTag());
    c.add(java.util.Calendar.DAY_OF_MONTH, 1);
    List<Punkt> result = new ArrayList<Punkt>();
    result.add(p);
    result.add(new Punkt(c.getTime(), p.getWert(), p.getName()));
    return result;
  }

  /**
   * Die Aenderung vom ersten zum letzten Punkt einer Reihe in Prozent.
   * @param punkte die Reihe, aufsteigend nach Tag.
   * @return die Aenderung auf zwei Stellen gerundet oder null, wenn es weniger als zwei Punkte gibt oder der erste Wert nicht
   *         groesser null ist.
   */
  public static BigDecimal aenderung(List<Punkt> punkte)
  {
    if (punkte == null || punkte.size() < 2)
      return null;
    BigDecimal erster = punkte.get(0).getWert();
    BigDecimal letzter = punkte.get(punkte.size() - 1).getWert();
    if (erster == null || letzter == null || erster.signum() <= 0)
      return null;
    return letzter.subtract(erster).multiply(new BigDecimal(100)).divide(erster, 2, java.math.RoundingMode.HALF_UP);
  }

  /**
   * Rechnet eine Reihe auf Index 100 am ersten Punkt um, damit Papiere mit sehr verschiedenen Kursen in einem Diagramm
   * vergleichbar sind. Der erste Punkt mit einem Wert groesser null ist die Basis; Punkte davor entfallen.
   * @param punkte die Reihe, aufsteigend nach Tag.
   * @return die umgerechnete Reihe, leer wenn es keine Basis gibt.
   */
  public static List<Punkt> indexiert(List<Punkt> punkte)
  {
    List<Punkt> result = new ArrayList<Punkt>();
    BigDecimal basis = null;
    for (Punkt p : punkte)
    {
      if (p.getWert() == null)
        continue;
      if (basis == null)
      {
        if (p.getWert().signum() <= 0)
          continue;
        basis = p.getWert();
      }
      result.add(new Punkt(p.getTag(), p.getWert().multiply(new BigDecimal(100)).divide(basis, 2, java.math.RoundingMode.HALF_UP)));
    }
    return result;
  }

  /** Die gespeicherten Kurse eines Papiers in einer Einheit. */
  public static class Kursreihe
  {
    private final String einheit;
    private final List<Punkt> punkte;

    Kursreihe(String einheit, List<Punkt> punkte)
    {
      this.einheit = einheit;
      this.punkte = punkte;
    }

    /** @return die Einheit der Kurse, "EUR" oder "%". */
    public String getEinheit()
    {
      return this.einheit;
    }

    /** @return die Kurse, aufsteigend nach Tag. */
    public List<Punkt> getPunkte()
    {
      return this.punkte;
    }

    /** @return der Tag des letzten Kurses oder null. */
    public Date getLetzter()
    {
      return this.punkte.size() > 0 ? this.punkte.get(this.punkte.size() - 1).getTag() : null;
    }

    /** @return der Tag des ersten Kurses oder null. */
    public Date getErster()
    {
      return this.punkte.size() > 0 ? this.punkte.get(0).getTag() : null;
    }
  }

  /**
   * Die gespeicherten Kurse eines Papiers im gewaehlten Zeitraum. Der Zeitraum endet am letzten Kurs des Papiers. Gibt es
   * Kurse in mehreren Einheiten (zum Beispiel Euro und Prozent), zaehlt die Einheit des letzten Kurses; die anderen fehlen.
   * @param kurse alle gespeicherten Kurse (auch anderer Papiere).
   * @param isin die ISIN.
   * @param zeitraum der Zeitraum.
   * @return die Kursreihe, leer wenn es keine Kurse gibt.
   */
  public static Kursreihe kurse(Collection<Kurs> kurse, String isin, Zeitraum zeitraum)
  {
    return kurse(kurse, isin, zeitraum, null);
  }

  /**
   * Die gespeicherten Kurse eines Papiers ab einem festen Tag, damit mehrere Papiere im selben Zeitfenster stehen.
   * Sonst wie {@link #kurse(Collection, String, Zeitraum)}.
   * @param kurse alle gespeicherten Kurse (auch anderer Papiere).
   * @param isin die ISIN.
   * @param von der erste Tag oder null fuer alle.
   * @return die Kursreihe, leer wenn es keine Kurse gibt.
   */
  public static Kursreihe kurseAb(Collection<Kurs> kurse, String isin, Date von)
  {
    return kurse(kurse, isin, null, von);
  }

  /**
   * @param kurse alle gespeicherten Kurse.
   * @param isin die ISIN.
   * @return der Tag des letzten gespeicherten Kurses des Papiers oder null.
   */
  public static Date letzterTag(Collection<Kurs> kurse, String isin)
  {
    Date result = null;
    for (Kurs k : kurse)
    {
      if (isin != null && isin.equals(k.getIsin()) && k.getTag() != null && (result == null || k.getTag().after(result)))
        result = k.getTag();
    }
    return result;
  }

  private static Kursreihe kurse(Collection<Kurs> kurse, String isin, Zeitraum zeitraum, Date vonFest)
  {
    List<Kurs> mine = new ArrayList<Kurs>();
    for (Kurs k : kurse)
    {
      if (isin != null && isin.equals(k.getIsin()) && k.getTag() != null && k.getKurs() != null)
        mine.add(k);
    }
    Collections.sort(mine, new Comparator<Kurs>()
    {
      public int compare(Kurs a, Kurs b)
      {
        return a.getTag().compareTo(b.getTag());
      }
    });
    if (mine.size() == 0)
      return new Kursreihe(null, new ArrayList<Punkt>());
    String einheit = mine.get(mine.size() - 1).getEinheit();
    Date von = vonFest;
    if (von == null && zeitraum != null)
      von = zeitraum.von(mine.get(mine.size() - 1).getTag());
    List<Punkt> punkte = new ArrayList<Punkt>();
    for (Kurs k : mine)
    {
      boolean gleich = einheit == null ? k.getEinheit() == null : einheit.equals(k.getEinheit());
      if (!gleich)
        continue;
      if (von != null && k.getTag().before(von))
        continue;
      punkte.add(new Punkt(k.getTag(), k.getKurs()));
    }
    return new Kursreihe(einheit, punkte);
  }
}
