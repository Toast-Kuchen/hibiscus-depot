package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Ein Kurs eines Wertpapiers an einem Tag mit Angabe der Quelle, z.B. "Manuell". Dient dazu, Nachtraege
 * mit denselben Kursen wiederholen zu koennen.
 */
public class Kurs
{
  private String isin;
  private Date tag;
  private BigDecimal kurs;
  private String einheit;
  private String quelle;

  public String getIsin()
  {
    return this.isin;
  }

  public void setIsin(String isin)
  {
    this.isin = isin;
  }

  public Date getTag()
  {
    return this.tag;
  }

  public void setTag(Date tag)
  {
    this.tag = tag;
  }

  public BigDecimal getKurs()
  {
    return this.kurs;
  }

  public void setKurs(BigDecimal kurs)
  {
    this.kurs = kurs;
  }

  /**
   * @return "%" bei Anleihen, sonst die Waehrung.
   */
  public String getEinheit()
  {
    return this.einheit;
  }

  public void setEinheit(String einheit)
  {
    this.einheit = einheit;
  }

  public String getQuelle()
  {
    return this.quelle;
  }

  public void setQuelle(String quelle)
  {
    this.quelle = quelle;
  }
}
