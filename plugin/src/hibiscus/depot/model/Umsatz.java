package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Ein Wertpapier-Umsatz (Kauf oder Verkauf) aus einer Abrechnung der Bank. Er aendert nur den Bestand und
 * ist keine Buchung auf einem Konto: Es entsteht nichts in der Umsatzliste von Hibiscus.
 */
public class Umsatz
{
  private Date tag;
  private String isin;
  private String wkn;
  private String name;
  private String art;
  private BigDecimal aenderung;
  private BigDecimal kurs;
  private String kursEinheit;
  private BigDecimal kurswert;
  private String waehrung;
  private String ordernummer;

  /**
   * @return Tag der Ausfuehrung (ohne Uhrzeit).
   */
  public Date getTag()
  {
    return this.tag;
  }

  public void setTag(Date tag)
  {
    this.tag = tag;
  }

  public String getIsin()
  {
    return this.isin;
  }

  public void setIsin(String isin)
  {
    this.isin = isin;
  }

  public String getWkn()
  {
    return this.wkn;
  }

  public void setWkn(String wkn)
  {
    this.wkn = wkn;
  }

  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  /**
   * @return "Kauf" oder "Verkauf".
   */
  public String getArt()
  {
    return this.art;
  }

  public void setArt(String art)
  {
    this.art = art;
  }

  /**
   * @return Aenderung des Bestands: positiv beim Kauf, negativ beim Verkauf.
   */
  public BigDecimal getAenderung()
  {
    return this.aenderung;
  }

  public void setAenderung(BigDecimal aenderung)
  {
    this.aenderung = aenderung;
  }

  /**
   * @return Kurs der Ausfuehrung.
   */
  public BigDecimal getKurs()
  {
    return this.kurs;
  }

  public void setKurs(BigDecimal kurs)
  {
    this.kurs = kurs;
  }

  /**
   * @return "%" bei Anleihen, die in Prozent notieren, sonst die Waehrung des Kurses.
   */
  public String getKursEinheit()
  {
    return this.kursEinheit;
  }

  public void setKursEinheit(String kursEinheit)
  {
    this.kursEinheit = kursEinheit;
  }

  /**
   * @return Kurswert in EUR laut Abrechnung (ohne Entgelte), immer positiv.
   */
  public BigDecimal getKurswert()
  {
    return this.kurswert;
  }

  public void setKurswert(BigDecimal kurswert)
  {
    this.kurswert = kurswert;
  }

  /**
   * @return Waehrung des Kurses.
   */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  public void setWaehrung(String waehrung)
  {
    this.waehrung = waehrung;
  }

  public String getOrdernummer()
  {
    return this.ordernummer;
  }

  public void setOrdernummer(String ordernummer)
  {
    this.ordernummer = ordernummer;
  }

  /**
   * @return ein Schluessel, der denselben Umsatz bei einem zweiten Import wiedererkennt.
   */
  public String schluessel()
  {
    return (this.ordernummer != null ? this.ordernummer : "") + "|" + (this.isin != null ? this.isin : this.wkn) + "|"
        + (this.tag != null ? new java.text.SimpleDateFormat("yyyy-MM-dd").format(this.tag) : "") + "|"
        + (this.aenderung != null ? this.aenderung.stripTrailingZeros().toPlainString() : "") + "|"
        + (this.kurs != null ? this.kurs.stripTrailingZeros().toPlainString() : "");
  }
}
