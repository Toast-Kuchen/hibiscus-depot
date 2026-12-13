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

  private Entwicklung(List<Punkt> punkte, int tageGerechnet, int tageOhneKurs, int tageNegativ)
  {
    this.punkte = punkte;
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
    List<Punkt> st = staende != null ? staende : new ArrayList<Punkt>();
    if (kurve == null)
      return new Entwicklung(new ArrayList<Punkt>(st), 0, 0, 0);
    return new Entwicklung(Tageskurve.mitStaenden(kurve.getPunkte(), st), kurve.getPunkte().size(), kurve.getTageOhneKurs(), kurve.getTageNegativ());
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
