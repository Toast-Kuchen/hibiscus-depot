package hibiscus.depot.gui;

/**
 * Eine Zeile der Tabelle auf der Karteikarte "Kurse": ein Papier mit Symbol und Ergebnis des letzten Abrufs.
 */
public class PapierZeile
{
  private String isin;
  private String name;
  private String symbol;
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
}
