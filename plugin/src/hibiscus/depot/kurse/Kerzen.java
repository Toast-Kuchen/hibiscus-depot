package hibiscus.depot.kurse;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Tageskerzen eines Symbols (Eroeffnung, Hoch, Tief, Schluss, Volumen je Handelstag), wie sie eine Kursquelle liefert.
 * Die Kerzen sind nur zur Anzeige gedacht; Bestaende oder Betraege des Benutzers kommen hier nie vor.
 */
public class Kerzen
{
  /** Eine Tageskerze. */
  public static class Kerze
  {
    private final String tag;
    private final BigDecimal offen;
    private final BigDecimal hoch;
    private final BigDecimal tief;
    private final BigDecimal schluss;
    private final long volumen;

    /**
     * @param tag der Handelstag (yyyy-MM-dd).
     * @param offen Eroeffnung.
     * @param hoch Tageshoch.
     * @param tief Tagestief.
     * @param schluss Schlusskurs.
     * @param volumen gehandelte Stuecke (0, wenn unbekannt).
     */
    public Kerze(String tag, BigDecimal offen, BigDecimal hoch, BigDecimal tief, BigDecimal schluss, long volumen)
    {
      this.tag = tag;
      this.offen = offen;
      this.hoch = hoch;
      this.tief = tief;
      this.schluss = schluss;
      this.volumen = volumen;
    }

    public String getTag()
    {
      return this.tag;
    }

    public BigDecimal getOffen()
    {
      return this.offen;
    }

    public BigDecimal getHoch()
    {
      return this.hoch;
    }

    public BigDecimal getTief()
    {
      return this.tief;
    }

    public BigDecimal getSchluss()
    {
      return this.schluss;
    }

    public long getVolumen()
    {
      return this.volumen;
    }
  }

  private String symbol;
  private String name;
  private String waehrung;
  private String boerse;
  private final List<Kerze> kerzen = new ArrayList<Kerze>();

  public String getSymbol()
  {
    return this.symbol;
  }

  public void setSymbol(String symbol)
  {
    this.symbol = symbol;
  }

  /** @return der Name des Papiers laut Quelle; kann fehlen. */
  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  public String getWaehrung()
  {
    return this.waehrung;
  }

  public void setWaehrung(String waehrung)
  {
    this.waehrung = waehrung;
  }

  /** @return die Boerse laut Quelle; kann fehlen. */
  public String getBoerse()
  {
    return this.boerse;
  }

  public void setBoerse(String boerse)
  {
    this.boerse = boerse;
  }

  /** @return die Kerzen, aufsteigend nach Tag. */
  public List<Kerze> getKerzen()
  {
    return this.kerzen;
  }
}
