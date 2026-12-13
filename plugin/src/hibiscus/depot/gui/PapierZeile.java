package hibiscus.depot.gui;

/**
 * Eine Zeile der Tabelle auf der Karteikarte "Kurse": ein Papier mit Symbol und Ergebnis des letzten Abrufs.
 */
public class PapierZeile
{
  private String isin;
  private String name;
  private String symbol;
  private String wkn;
  private String status;
  private boolean imDepot = true;
  private boolean anleihe = false;
  private java.util.Date letzterUmsatz;
  private String letzterKurs;
  private String ergebnis;

  public String getIsin()
  {
    return this.isin;
  }

  public void setIsin(String isin)
  {
    this.isin = isin;
  }

  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  public String getSymbol()
  {
    return this.symbol;
  }

  public void setSymbol(String symbol)
  {
    this.symbol = symbol;
  }

  public String getLetzterKurs()
  {
    return this.letzterKurs;
  }

  public void setLetzterKurs(String letzterKurs)
  {
    this.letzterKurs = letzterKurs;
  }

  public String getErgebnis()
  {
    return this.ergebnis;
  }

  public void setErgebnis(String ergebnis)
  {
    this.ergebnis = ergebnis;
  }

  public String getWkn()
  {
    return this.wkn;
  }

  public void setWkn(String wkn)
  {
    this.wkn = wkn;
  }

  /** @return "im Depot" oder "verkauft am TT.MM.JJJJ" (fuer die Tabelle). */
  public String getStatus()
  {
    return this.status;
  }

  public void setStatus(String status)
  {
    this.status = status;
  }

  public boolean isImDepot()
  {
    return this.imDepot;
  }

  public void setImDepot(boolean imDepot)
  {
    this.imDepot = imDepot;
  }

  /** @return der Tag des letzten Umsatzes (bei verkauften Papieren der Verkaufstag) oder null. */
  public java.util.Date getLetzterUmsatz()
  {
    return this.letzterUmsatz;
  }

  public void setLetzterUmsatz(java.util.Date letzterUmsatz)
  {
    this.letzterUmsatz = letzterUmsatz;
  }

  public boolean isAnleihe()
  {
    return this.anleihe;
  }

  public void setAnleihe(boolean anleihe)
  {
    this.anleihe = anleihe;
  }
}
