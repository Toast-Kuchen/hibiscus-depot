package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Der neueste echte Abruf eines Depots mit seinen Positionen, als Eingabe fuer die {@link Uebersicht}.
 * Ein Depot ohne Abruf hat keine Positionen und kein Abrufdatum.
 */
public class DepotStand
{
  private Depot depot;
  private Date abgerufen;
  private String waehrung;
  private BigDecimal summe;
  private int ohneKurs;
  private BigDecimal bargeld;
  private List<Position> positionen = new ArrayList<Position>();

  public DepotStand(Depot depot)
  {
    this.depot = depot;
  }

  public Depot getDepot()
  {
    return this.depot;
  }

  /** @return Zeitpunkt des Abrufs oder null, wenn es keinen gibt. */
  public Date getAbgerufen()
  {
    return this.abgerufen;
  }

  public void setAbgerufen(Date abgerufen)
  {
    this.abgerufen = abgerufen;
  }

  /** @return die Waehrung der Summe oder null, wenn es keine gemeinsame Waehrung gibt. */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  public void setWaehrung(String waehrung)
  {
    this.waehrung = waehrung;
  }

  /** @return die Summe der Kurswerte oder null. */
  public BigDecimal getSumme()
  {
    return this.summe;
  }

  public void setSumme(BigDecimal summe)
  {
    this.summe = summe;
  }

  /** @return das Bargeld des Standes (nicht in der Summe und nicht unter den Positionen) oder null, wenn es sich nicht trennen laesst. */
  public BigDecimal getBargeld()
  {
    return this.bargeld;
  }

  public void setBargeld(BigDecimal bargeld)
  {
    this.bargeld = bargeld;
  }

  /** @return Anzahl der Positionen ohne Kurswert. */
  public int getOhneKurs()
  {
    return this.ohneKurs;
  }

  public void setOhneKurs(int ohneKurs)
  {
    this.ohneKurs = ohneKurs;
  }

  public List<Position> getPositionen()
  {
    return this.positionen;
  }

  public void setPositionen(List<Position> positionen)
  {
    this.positionen = positionen != null ? positionen : new ArrayList<Position>();
  }
}
