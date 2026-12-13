package hibiscus.depot.model;

import java.util.Date;

/**
 * Ein Wertpapier eines Depots, wie es in gespeicherten Staenden oder importierten Umsaetzen vorkommt.
 */
public class Papier
{
  private String isin;
  private String name;
  private String wkn;
  private boolean imDepot = true;
  private Date letzterUmsatz;
  private boolean anleihe = false;

  public String getIsin()
  {
    return this.isin;
  }

  public void setIsin(String isin)
  {
    this.isin = isin;
  }

  /** @return die Bezeichnung; fehlt sie, die ISIN. */
  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  /** @return die WKN (von Hand eingetragen oder aus Bestand und Abrechnung) oder null. */
  public String getWkn()
  {
    return this.wkn;
  }

  public void setWkn(String wkn)
  {
    this.wkn = wkn;
  }

  /**
   * @return true, wenn das Papier im neuesten echten Abruf steht. Gibt es noch keinen echten Abruf, gilt jedes
   * Papier als im Depot.
   */
  public boolean isImDepot()
  {
    return this.imDepot;
  }

  public void setImDepot(boolean imDepot)
  {
    this.imDepot = imDepot;
  }

  /** @return der Tag des letzten importierten Umsatzes (bei verkauften Papieren der Verkaufstag) oder null. */
  public Date getLetzterUmsatz()
  {
    return this.letzterUmsatz;
  }

  public void setLetzterUmsatz(Date letzterUmsatz)
  {
    this.letzterUmsatz = letzterUmsatz;
  }

  /**
   * @return true, wenn das Papier in Prozent vom Nennwert notiert (Anleihe): ein Umsatz mit Kurs in Prozent oder ein
   * Bestand als Nennwert. Solche Papiere liefert Yahoo nicht; ein Euro-Kurs passt nicht zum Nennwert.
   */
  public boolean isAnleihe()
  {
    return this.anleihe;
  }

  public void setAnleihe(boolean anleihe)
  {
    this.anleihe = anleihe;
  }
}
