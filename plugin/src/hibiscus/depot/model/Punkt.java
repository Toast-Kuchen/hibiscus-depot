package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Ein Punkt einer Linie in einem Diagramm: ein Tag und ein Wert. Die Diagramme von Hibiscus lesen ihn ueber die
 * Eigenschaften {@link #getTag()} und {@link #getWert()}; {@link #getName()} ist die Beschriftung bei Balken.
 */
public class Punkt
{
  private final Date tag;
  private final BigDecimal wert;
  private final String name;

  public Punkt(Date tag, BigDecimal wert)
  {
    this(tag, wert, null);
  }

  public Punkt(Date tag, BigDecimal wert, String name)
  {
    this.tag = tag;
    this.wert = wert;
    this.name = name;
  }

  public Date getTag()
  {
    return this.tag;
  }

  public BigDecimal getWert()
  {
    return this.wert;
  }

  public String getName()
  {
    return this.name;
  }
}
