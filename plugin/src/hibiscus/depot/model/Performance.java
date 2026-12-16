package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Die Performance der Depots: nur die Kursveraenderung der gehaltenen Papiere, ohne dass Kaeufe, Verkaeufe oder neu
 * hinzugekommene Depots als Gewinn zaehlen. Das ist keine steuerliche oder bankenuebliche Rendite, sondern ein Vergleich der
 * Kursentwicklung.
 * <p>
 * Rechnung je Depot: Zwischen zwei aufeinanderfolgenden Tagen A und B der Reihe zaehlen nur Papiere, die an beiden Tagen mit
 * bekanntem Bestand im Depot sind. Ihr Bestand von A wird mit dem Kurs von B (Wert von B geteilt durch Bestand von B) neu
 * bewertet und durch den Wert von A geteilt. Dieser Faktor wird Tag fuer Tag zu einem Index verkettet (Start 100). Eine Aenderung
 * des Bestands zwischen A und B (Kauf, Teilverkauf) aendert den Faktor nicht, ein Papier, das nur an einem der beiden Tage da ist,
 * zaehlt in diesem Schritt nicht. Tage ohne ein einziges Papier mit bekanntem Bestand stehen nicht in der Reihe.
 * <p>
 * Grenzen: Aktiensplits und aehnliche Kapitalmassnahmen werden nicht erkannt (der Bestand vervielfacht sich, der Kurs sinkt: das
 * ergaebe einen falschen Verlust). Dividenden, Zinsen und Bargeld zaehlen nicht. Nichts wird geschaetzt.
 */
public final class Performance
{
  private final static MathContext MC = new MathContext(20, RoundingMode.HALF_UP);
  private final static BigDecimal HUNDERT = BigDecimal.valueOf(100);

  private Performance()
  {
  }

  private static boolean brauchbar(Aufteilung.Teil t)
  {
    BigDecimal m = t.getMenge();
    BigDecimal w = t.getWert();
    return m != null && w != null && m.signum() != 0 && w.signum() != 0 && m.signum() == w.signum();
  }

  private static boolean brauchbar(Aufteilung a, Date tag)
  {
    for (Aufteilung.Teil t : a.teile(tag))
    {
      if (brauchbar(t))
        return true;
    }
    return false;
  }

  /**
   * Der Faktor, um den sich die Papiere, die an beiden Tagen da sind, zwischen den Tagen veraendert haben.
   * @param a die Aufteilung.
   * @param von der fruehere Tag.
   * @param bis der spaetere Tag.
   * @return der Faktor; 1, wenn es keine gemeinsamen Papiere gibt oder der Wert von A nicht groesser null ist.
   */
  static BigDecimal faktor(Aufteilung a, Date von, Date bis)
  {
    Map<String, Aufteilung.Teil> spaeter = new HashMap<String, Aufteilung.Teil>();
    for (Aufteilung.Teil t : a.teile(bis))
      spaeter.put(t.getSchluessel(), t);
    BigDecimal zaehler = BigDecimal.ZERO;
    BigDecimal nenner = BigDecimal.ZERO;
    for (Aufteilung.Teil ta : a.teile(von))
    {
      if (!brauchbar(ta))
        continue;
      Aufteilung.Teil tb = spaeter.get(ta.getSchluessel());
      if (tb == null || !brauchbar(tb))
        continue;
      BigDecimal kursB = tb.getWert().divide(tb.getMenge(), MC);
      zaehler = zaehler.add(ta.getMenge().multiply(kursB, MC), MC);
      nenner = nenner.add(ta.getWert(), MC);
    }
    if (nenner.signum() <= 0 || zaehler.signum() <= 0)
      return BigDecimal.ONE;
    return zaehler.divide(nenner, MC);
  }

  /**
   * Der Index eines Depots, Start 100 am ersten Tag mit brauchbaren Positionen.
   * @param tage die Tage der Entwicklung des Depots (Punkte, aufsteigend nach Tag).
   * @param a die Aufteilung der Tage auf die Papiere mit Bestand.
   * @return die Index-Reihe, aufsteigend nach Tag; leer, wenn es keinen Tag mit brauchbaren Positionen gibt.
   */
  public static List<Punkt> index(List<Punkt> tage, Aufteilung a)
  {
    List<Punkt> r = new ArrayList<Punkt>();
    if (tage == null || a == null)
      return r;
    BigDecimal idx = HUNDERT;
    Date vorher = null;
    for (Punkt p : tage)
    {
      Date tag = p.getTag();
      if (!a.hat(tag) || !brauchbar(a, tag))
        continue;
      if (vorher != null)
        idx = idx.multiply(faktor(a, vorher, tag), MC);
      r.add(new Punkt(tag, idx));
      vorher = tag;
    }
    return r;
  }

  private static BigDecimal wertBis(List<Punkt> reihe, Date tag)
  {
    BigDecimal w = null;
    for (Punkt p : reihe)
    {
      if (p.getTag().after(tag))
        break;
      w = p.getWert();
    }
    return w;
  }

  /**
   * Der Index aller Depots zusammen, Start 100 am ersten Tag, an dem irgendein Depot einen Index hat. Zwischen zwei Tagen der
   * gemeinsamen Tageliste zaehlt die Veraenderung jedes Depots, das schon einen Index hat, gewichtet mit seinem letzten
   * bekannten Wert am frueheren Tag; ein Depot ohne neuen Punkt veraendert sich nicht (letzter bekannter Wert), ein Depot, das
   * erst an diesem Tag beginnt, zaehlt erst ab dem naechsten Schritt.
   * @param indizes je Depot die Index-Reihe (siehe {@link #index(List, Aufteilung)}).
   * @param werte je Depot die Wertreihe in Euro (die Punkte der Entwicklung), in derselben Reihenfolge.
   * @return die Index-Reihe, aufsteigend nach Tag; leer, wenn kein Depot einen Index hat.
   */
  public static List<Punkt> gesamt(List<List<Punkt>> indizes, List<List<Punkt>> werte)
  {
    List<Punkt> r = new ArrayList<Punkt>();
    TreeSet<Date> tage = new TreeSet<Date>();
    for (List<Punkt> reihe : indizes)
      for (Punkt p : reihe)
        tage.add(p.getTag());
    BigDecimal g = HUNDERT;
    Date vorher = null;
    for (Date t : tage)
    {
      if (vorher != null)
      {
        BigDecimal zaehler = BigDecimal.ZERO;
        BigDecimal nenner = BigDecimal.ZERO;
        for (int d = 0; d < indizes.size(); ++d)
        {
          BigDecimal iA = wertBis(indizes.get(d), vorher);
          if (iA == null || iA.signum() <= 0)
            continue;
          BigDecimal iB = wertBis(indizes.get(d), t);
          BigDecimal vA = d < werte.size() ? wertBis(werte.get(d), vorher) : null;
          if (iB == null || vA == null || vA.signum() <= 0)
            continue;
          zaehler = zaehler.add(vA.multiply(iB.divide(iA, MC), MC), MC);
          nenner = nenner.add(vA, MC);
        }
        if (nenner.signum() > 0)
          g = g.multiply(zaehler.divide(nenner, MC), MC);
      }
      r.add(new Punkt(t, g));
      vorher = t;
    }
    return r;
  }

  /**
   * Die Index-Reihe ab einem Tag in Prozent seit dem ersten Punkt ab diesem Tag (der erste Punkt ist 0).
   * @param index die Index-Reihe.
   * @param von der erste Tag oder null fuer alle.
   * @return die Prozentwerte (vier Stellen), aufsteigend nach Tag; leer, wenn es ab dem Tag keinen Punkt gibt.
   */
  public static List<Punkt> prozent(List<Punkt> index, Date von)
  {
    List<Punkt> teil = Verlauf.ab(index, von);
    List<Punkt> r = new ArrayList<Punkt>();
    if (teil.isEmpty())
      return r;
    BigDecimal basis = teil.get(0).getWert();
    if (basis == null || basis.signum() <= 0)
      return r;
    for (Punkt p : teil)
      r.add(new Punkt(p.getTag(), p.getWert().divide(basis, MC).subtract(BigDecimal.ONE).multiply(HUNDERT).setScale(4, RoundingMode.HALF_UP)));
    return r;
  }

  /**
   * @param prozent eine Reihe aus {@link #prozent(List, Date)}.
   * @return die Veraenderung vom ersten zum letzten Punkt (der letzte Wert) oder null, wenn es weniger als zwei Punkte gibt.
   */
  public static BigDecimal veraenderung(List<Punkt> prozent)
  {
    if (prozent == null || prozent.size() < 2)
      return null;
    return prozent.get(prozent.size() - 1).getWert().setScale(2, RoundingMode.HALF_UP);
  }
}
