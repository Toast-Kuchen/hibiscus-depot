package hibiscus.depot.kurse;

import java.io.IOException;
import java.util.List;

/**
 * Ordnet einer WKN ein Papier zu (Bezeichnung und Boersenkuerzel), wenn die Kursquelle sie nicht kennt, etwa bei auslaendischen Papieren.
 * Der Aufloeser bekommt nur die WKN zu sehen, nie Bestaende oder Betraege.
 */
public interface WknAufloeser
{
  /**
   * @return der Name des Dienstes, wie er in Hinweisen steht.
   */
  public String getName();

  /**
   * @param wkn die WKN (sechs Zeichen).
   * @return die Zuordnungen, die wahrscheinlichste zuerst; leer, wenn der Dienst die WKN nicht kennt.
   * @throws IOException bei Netz- oder Dienstfehlern.
   */
  public List<Zuordnung> aufloesen(String wkn) throws IOException;

  /** Eine Zuordnung: ein Boersenkuerzel (Ticker) und die Bezeichnung des Papiers. */
  public static class Zuordnung
  {
    private final String ticker;
    private final String name;
    private final String boerse;

    public Zuordnung(String ticker, String name, String boerse)
    {
      this.ticker = ticker;
      this.name = name;
      this.boerse = boerse;
    }

    /** @return das Boersenkuerzel, zum Beispiel BSPC; kann null sein. */
    public String getTicker()
    {
      return this.ticker;
    }

    /** @return die Bezeichnung des Papiers laut Dienst; kann null sein. */
    public String getName()
    {
      return this.name;
    }

    /** @return der Boersenkuerzel-Code des Dienstes (zum Beispiel US); kann null sein. */
    public String getBoerse()
    {
      return this.boerse;
    }
  }
}
