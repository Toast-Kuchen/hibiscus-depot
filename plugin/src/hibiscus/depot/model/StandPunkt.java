package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Ein gespeicherter Stand eines Depots, soweit er fuer das Diagramm gebraucht wird: Tag, Summe, Waehrung.
 */
public class StandPunkt
{
  private final Date tag;
  private final BigDecimal summe;
  private final String waehrung;

  public StandPunkt(Date tag, BigDecimal summe, String waehrung)
  {
    this.tag = tag;
    this.summe = summe;
    this.waehrung = waehrung;
  }

  public Date getTag()
  {
    return this.tag;
  }

  /** @return die Summe der Kurswerte oder null, wenn der Stand keine hat. */
  public BigDecimal getSumme()
  {
    return this.summe;
  }

  public String getWaehrung()
  {
    return this.waehrung;
  }
}
