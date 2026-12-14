package hibiscus.depot.store;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Kopfdaten eines gespeicherten Standes (ein Abruf eines Depots).
 */
public class StandInfo
{
  private String id;
  private int kontoId;
  private String tag;
  private Date abgerufen;
  private Date bankZeit;
  private String quelle;
  private String waehrung;
  private BigDecimal summe;
  private int anzahl;
  private int ohneKurs;
  private BigDecimal bargeld;

  /** @return die Kennung des Standes. */
  public String getId()
  {
    return this.id;
  }

  void setId(String id)
  {
    this.id = id;
  }

  /** @return die ID des Hibiscus-Kontos. */
  public int getKontoId()
  {
    return this.kontoId;
  }

  void setKontoId(int kontoId)
  {
    this.kontoId = kontoId;
  }

  /** @return der Kalendertag des Abrufs, Form yyyy-MM-dd. */
  public String getTag()
  {
    return this.tag;
  }

  void setTag(String tag)
  {
    this.tag = tag;
  }

  /** @return Zeitpunkt des Abrufs nach der Uhr des Rechners. */
  public Date getAbgerufen()
  {
    return this.abgerufen;
  }

  void setAbgerufen(Date abgerufen)
  {
    this.abgerufen = abgerufen;
  }

  /** @return Zeitpunkt der Aufstellung laut Bank, kann null sein. */
  public Date getBankZeit()
  {
    return this.bankZeit;
  }

  void setBankZeit(Date bankZeit)
  {
    this.bankZeit = bankZeit;
  }

  /** @return die Quelle, z.B. "FinTS". */
  public String getQuelle()
  {
    return this.quelle;
  }

  void setQuelle(String quelle)
  {
    this.quelle = quelle;
  }

  /** @return die gemeinsame Waehrung der Kurswerte, null bei gemischten Waehrungen oder ohne Kurswerte. */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  void setWaehrung(String waehrung)
  {
    this.waehrung = waehrung;
  }

  /** @return die Summe der Kurswerte, null wenn es keine gibt. */
  public BigDecimal getSumme()
  {
    return this.summe;
  }

  void setSumme(BigDecimal summe)
  {
    this.summe = summe;
  }

  /** @return Anzahl der Positionen. */
  public int getAnzahl()
  {
    return this.anzahl;
  }

  void setAnzahl(int anzahl)
  {
    this.anzahl = anzahl;
  }

  /**
   * @return der Teil der Summe, der Bargeld ist (Verrechnungskonto, Guthaben, Bargeld und Abgrenzungen), in der Waehrung des Standes;
   *         null, wenn der Stand nur eine Summe hat und sich das Bargeld nicht trennen laesst (Stand von Hand, alter Bericht).
   */
  public BigDecimal getBargeld()
  {
    return this.bargeld;
  }

  void setBargeld(BigDecimal bargeld)
  {
    this.bargeld = bargeld;
  }

  /**
   * @return die Summe ohne das Bargeld; ohne Angabe zum Bargeld die ganze Summe; null, wenn es keine Summe gibt.
   */
  public BigDecimal getSummeOhneBargeld()
  {
    if (this.summe == null)
      return null;
    return this.bargeld != null ? this.summe.subtract(this.bargeld) : this.summe;
  }

  /** @return Anzahl der Positionen ohne Kurswert. */
  public int getOhneKurs()
  {
    return this.ohneKurs;
  }

  void setOhneKurs(int ohneKurs)
  {
    this.ohneKurs = ohneKurs;
  }
}
