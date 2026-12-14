package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Der Inhalt eines Flex-Berichts von Interactive Brokers, so weit das Plugin ihn braucht: je Berichtstag das
 * Nettovermoegen und, wenn die Abfrage sie liefert, die Positionen dieses Tages. Reines Datenobjekt, ohne Zugangsdaten.
 */
public class FlexBericht
{
  /** Ein Berichtstag. */
  public static class Tag
  {
    private final Date tag;
    private final BigDecimal nettovermoegen;
    private final String waehrung;
    private final List<Position> positionen = new ArrayList<Position>();
    private BigDecimal bargeld = null;

    public Tag(Date tag, BigDecimal nettovermoegen, String waehrung)
    {
      this.tag = tag;
      this.nettovermoegen = nettovermoegen;
      this.waehrung = waehrung;
    }

    /** @return der Berichtstag. */
    public Date getTag()
    {
      return this.tag;
    }

    /** @return das Nettovermoegen (Summe des Kontos) in der Basiswaehrung am Berichtstag. */
    public BigDecimal getNettovermoegen()
    {
      return this.nettovermoegen;
    }

    /** @return die Basiswaehrung des Kontos. */
    public String getWaehrung()
    {
      return this.waehrung;
    }

    /**
     * @return das Cash des Tages laut Nettovermoegen-Zeile des Berichts (Feld Cash plus Zins- und Dividendenabgrenzung) in der
     *         Basiswaehrung, oder null, wenn der Bericht das Feld Cash nicht liefert (bei mehreren Konten: wenn es bei einem fehlt).
     */
    public BigDecimal getBargeld()
    {
      return this.bargeld;
    }

    public void setBargeld(BigDecimal bargeld)
    {
      this.bargeld = bargeld;
    }

    /**
     * @return die Positionen des Tages, alle in der Basiswaehrung bewertet. Bleibt ein Rest zum Nettovermoegen
     *         (Bargeld, Zinsen, Abgrenzungen), steht er als letzte Zeile ohne ISIN darin; leer, wenn der Bericht fuer
     *         den Tag keine Positionen enthaelt.
     */
    public List<Position> getPositionen()
    {
      return this.positionen;
    }
  }

  private final List<Tag> tage = new ArrayList<Tag>();
  private final List<String> hinweise = new ArrayList<String>();
  private int konten = 1;

  /** @return die Berichtstage, der aelteste zuerst. */
  public List<Tag> getTage()
  {
    return this.tage;
  }

  /** @return Hinweise zum Lesen des Berichts (etwa nicht uebernommene Zeilen), leer wenn es keine gibt. */
  public List<String> getHinweise()
  {
    return this.hinweise;
  }

  /** @return Zahl der Konten, die der Bericht zusammenfasst. */
  public int getKonten()
  {
    return this.konten;
  }

  public void setKonten(int konten)
  {
    this.konten = konten;
  }

  /** @return der juengste Berichtstag oder null, wenn der Bericht keinen hat. */
  public Tag neuester()
  {
    return this.tage.size() == 0 ? null : this.tage.get(this.tage.size() - 1);
  }
}
