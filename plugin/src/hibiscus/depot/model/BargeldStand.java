package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Eine Zeile der Tabelle "Gespeicherte Staende" in der Ansicht des Bargelds: ein Stand eines Depots mit seinem Bargeld, dem Teil der
 * Summe in Papieren und der Summe mit Bargeld. Ein Stand ohne Angabe zum Bargeld (von Hand, Bericht nur mit der Summe) hat kein Bargeld
 * und keinen Wert der Papiere, nur die Summe.
 */
public class BargeldStand
{
  private final String depot;
  private final String tag;
  private final Date abgerufen;
  private final String quelle;
  private final String waehrung;
  private final BigDecimal summe;
  private final BigDecimal bargeld;

  /**
   * @param depot der Name des Depots.
   * @param tag der Tag des Standes (JJJJ-MM-TT).
   * @param abgerufen der Zeitpunkt des Abrufs oder der Berechnung.
   * @param quelle die Quelle des Standes.
   * @param waehrung die Waehrung des Standes.
   * @param summe die Summe mit Bargeld.
   * @param bargeld das Bargeld darin oder null, wenn es sich nicht trennen laesst.
   */
  public BargeldStand(String depot, String tag, Date abgerufen, String quelle, String waehrung, BigDecimal summe, BigDecimal bargeld)
  {
    this.depot = depot;
    this.tag = tag;
    this.abgerufen = abgerufen;
    this.quelle = quelle;
    this.waehrung = waehrung;
    this.summe = summe;
    this.bargeld = bargeld;
  }

  public String getDepot()
  {
    return this.depot;
  }

  public String getTag()
  {
    return this.tag;
  }

  public Date getAbgerufen()
  {
    return this.abgerufen;
  }

  public String getQuelle()
  {
    return this.quelle;
  }

  public String getWaehrung()
  {
    return this.waehrung;
  }

  /** @return die Summe mit Bargeld oder null. */
  public BigDecimal getSumme()
  {
    return this.summe;
  }

  /** @return das Bargeld oder null, wenn es sich nicht trennen laesst. */
  public BigDecimal getBargeld()
  {
    return this.bargeld;
  }

  /** @return der Teil der Summe in Papieren (Summe minus Bargeld) oder null, wenn eines von beiden fehlt. */
  public BigDecimal getPapiere()
  {
    return this.summe != null && this.bargeld != null ? this.summe.subtract(this.bargeld) : null;
  }

  /** @return ein Hinweis, wenn der Stand kein Bargeld ausweist, sonst null. */
  public String getHinweis()
  {
    return this.bargeld == null ? "nicht getrennt (nur die Summe bekannt)" : null;
  }
}
