package hibiscus.depot.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Die Entwicklung eines Depots fuer die Diagramme: die gespeicherten Staende (Abrufe, Nachtraege, Staende von Hand) und dazwischen
 * die Tageswerte, die aus Bestand mal gespeichertem Kurs gerechnet sind (siehe {@link Tageskurve}). An einem Tag mit Stand gilt
 * der Stand. Tage, fuer die nicht jedes Papier einen gespeicherten Kurs hat, fehlen; es wird nichts geschaetzt.
 */
public class Entwicklung
{
  private final List<Punkt> punkte;
  private final int tageOhneKurs;
  private final int tageNegativ;
  private final int tageGerechnet;
  private final Aufteilung aufteilung;

  private Entwicklung(List<Punkt> punkte, int tageGerechnet, int tageOhneKurs, int tageNegativ, Aufteilung aufteilung)
  {
    this.punkte = punkte;
    this.aufteilung = aufteilung != null ? aufteilung : new Aufteilung();
    this.tageGerechnet = tageGerechnet;
    this.tageOhneKurs = tageOhneKurs;
    this.tageNegativ = tageNegativ;
  }

  /**
   * @param kurve die berechnete Tageskurve (darf null sein, dann gibt es nur die Staende).
   * @param staende die gespeicherten Staende in Euro (siehe {@link Verlauf#staende(List)}).
   * @return die Entwicklung.
   */
  public static Entwicklung aus(Tageskurve.Ergebnis kurve, List<Punkt> staende)
  {
    return aus(kurve, staende, null);
  }

  /**
   * @param kurve die berechnete Tageskurve (darf null sein, dann gibt es nur die Staende).
   * @param staende die gespeicherten Staende in Euro (siehe {@link Verlauf#staende(List)}).
   * @param standAufteilung die Aufteilung der gespeicherten Staende auf ihre Positionen (darf null sein). An einem Tag mit Stand
   *        gilt die Aufteilung des Standes, nicht die der Rechnung; hat der Stand keine Positionen, fehlt sie fuer den Tag.
   * @return die Entwicklung.
   */
  public static Entwicklung aus(Tageskurve.Ergebnis kurve, List<Punkt> staende, Aufteilung standAufteilung)
  {
    List<Punkt> st = staende != null ? staende : new ArrayList<Punkt>();
    Aufteilung a = new Aufteilung();
    if (kurve != null)
      a.uebernimmAlle(kurve.getAufteilung());
    for (Punkt p : st)
    {
      a.entferne(p.getTag());
      if (standAufteilung != null)
        a.uebernimm(standAufteilung, p.getTag());
    }
    if (kurve == null)
      return new Entwicklung(new ArrayList<Punkt>(st), 0, 0, 0, a);
    return new Entwicklung(Tageskurve.mitStaenden(kurve.getPunkte(), st), kurve.getPunkte().size(), kurve.getTageOhneKurs(), kurve.getTageNegativ(), a);
  }

  /** @return die Aufteilung der Tage auf die Papiere; fuer Tage ohne bekannte Positionen fehlt sie. */
  public Aufteilung getAufteilung()
  {
    return this.aufteilung;
  }

  /** Die Kurve ohne die Papiere, die nicht zaehlen. */
  public static final class Gefiltert
  {
    private final List<Punkt> punkte;
    private final int ohneAufteilung;

    Gefiltert(List<Punkt> punkte, int ohneAufteilung)
    {
      this.punkte = punkte;
      this.ohneAufteilung = ohneAufteilung;
    }

    /** @return die Punkte, aufsteigend nach Tag. */
    public List<Punkt> getPunkte()
    {
      return this.punkte;
    }

    /** @return wie viele Tage fehlen, weil ihre Positionen nicht bekannt sind (zum Beispiel ein Stand von Hand mit nur einer Summe). */
    public int getOhneAufteilung()
    {
      return this.ohneAufteilung;
    }
  }

  /**
   * Die Kurve des Gesamtwerts nur aus den Papieren, die zaehlen: je Tag die Summe ihrer Werte. Ein Tag, an dem die Positionen nicht
   * bekannt sind, steht nicht in der Kurve; er wird gezaehlt. Nichts wird geschaetzt.
   * @param zaehlt welche Papiere mitgerechnet werden.
   * @return die gefilterte Kurve.
   */
  public Gefiltert gefiltert(java.util.function.Predicate<Aufteilung.Teil> zaehlt)
  {
    List<Punkt> result = new ArrayList<Punkt>();
    int ohne = 0;
    for (Punkt p : this.punkte)
    {
      if (this.aufteilung.hat(p.getTag()))
        result.add(new Punkt(p.getTag(), this.aufteilung.summe(p.getTag(), zaehlt)));
      else
        ++ohne;
    }
    return new Gefiltert(result, ohne);
  }

  /** @return die Punkte, aufsteigend nach Tag. */
  public List<Punkt> getPunkte()
  {
    return this.punkte;
  }

  /** @return wie viele Tage aus Bestand und Kurs gerechnet wurden. */
  public int getTageGerechnet()
  {
    return this.tageGerechnet;
  }

  /** @return wie viele Tage fehlen, weil nicht jedes Papier einen gespeicherten Kurs hat. */
  public int getTageOhneKurs()
  {
    return this.tageOhneKurs;
  }

  /** @return wie viele Tage fehlen, weil die Rueckrechnung einen negativen Bestand ergab. */
  public int getTageNegativ()
  {
    return this.tageNegativ;
  }
}
