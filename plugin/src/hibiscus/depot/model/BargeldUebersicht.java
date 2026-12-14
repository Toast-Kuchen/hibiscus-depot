package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Das Bargeld aller Depots: eine Zeile je Depot, das Bargeld hat, und die Summe. Es zaehlt von jedem Depot der neueste echte Abruf.
 * Nichts wird geschaetzt: Ein Depot, bei dem sich das Bargeld nicht von der Summe trennen laesst (Bericht nur mit dem Nettovermoegen),
 * oder dessen Stand nicht in Euro ist, steht mit Hinweis da und zaehlt nicht mit. Depots ohne Abruf und Depots, deren Bargeld 0 ist
 * (zum Beispiel ein Bankdepot, dessen Verrechnungskonto ein eigenes Konto ist), erscheinen nicht.
 */
public class BargeldUebersicht
{
  /** Ein Stand, der aelter ist als so viele Tage, bekommt einen Hinweis. */
  public final static int VERALTET_TAGE = Uebersicht.VERALTET_TAGE;

  private final static long TAG_MS = 24L * 60L * 60L * 1000L;

  /** Eine Zeile der Tabelle: das Bargeld eines Depots. */
  public static class Zeile
  {
    private Depot depot;
    private String name;
    private String bank;
    private String quelle;
    private Date abgerufen;
    private BigDecimal bargeld;
    private String waehrung;
    private BigDecimal anteil;
    private String hinweis;
    private boolean inSumme;

    public Depot getDepot()
    {
      return this.depot;
    }

    /** @return der Name des Depots. */
    public String getName()
    {
      return this.name;
    }

    public String getBank()
    {
      return this.bank;
    }

    public String getQuelle()
    {
      return this.quelle;
    }

    /** @return Zeitpunkt des Abrufs. */
    public Date getAbgerufen()
    {
      return this.abgerufen;
    }

    /** @return das Bargeld oder null, wenn es sich nicht trennen laesst. */
    public BigDecimal getBargeld()
    {
      return this.bargeld;
    }

    public String getWaehrung()
    {
      return this.waehrung;
    }

    /** @return Anteil an der Summe des Bargelds in Prozent; nur bei Zeilen, die in der Summe stehen. */
    public BigDecimal getAnteil()
    {
      return this.anteil;
    }

    /** @return ein Hinweis (nicht trennbar, andere Waehrung, alter Stand) oder null. */
    public String getHinweis()
    {
      return this.hinweis;
    }

    /** @return true, wenn die Zeile in der Summe enthalten ist. */
    public boolean isInSumme()
    {
      return this.inSumme;
    }
  }

  private final List<Zeile> zeilen = new ArrayList<Zeile>();
  private final List<String> hinweise = new ArrayList<String>();
  private BigDecimal summe = null;
  private int inSumme = 0;

  private BargeldUebersicht()
  {
  }

  /**
   * Berechnet die Uebersicht.
   * @param staende je Depot der neueste echte Abruf (siehe {@link DepotStand}).
   * @param jetzt der Zeitpunkt, an dem die Uebersicht gilt, fuer die Pruefung auf alte Staende.
   * @return die Uebersicht.
   */
  public static BargeldUebersicht berechne(List<DepotStand> staende, Date jetzt)
  {
    BargeldUebersicht u = new BargeldUebersicht();
    for (DepotStand ds : staende)
    {
      if (ds.getAbgerufen() == null)
        continue;
      if (ds.getBargeld() != null && ds.getBargeld().signum() == 0)
        continue;
      Depot d = ds.getDepot();
      Zeile z = new Zeile();
      z.depot = d;
      z.name = d.getName() != null ? d.getName() : "Depot " + d.getId();
      z.bank = d.getBank();
      z.quelle = d.getQuelle();
      z.abgerufen = ds.getAbgerufen();
      z.bargeld = ds.getBargeld();
      z.waehrung = ds.getWaehrung();
      List<String> teile = new ArrayList<String>();
      if (ds.getBargeld() == null)
        teile.add("das Bargeld l\u00e4sst sich nicht von der Summe trennen (Bericht nur mit der Summe)");
      else if (ds.getWaehrung() != null && !"EUR".equals(ds.getWaehrung()))
        teile.add("W\u00e4hrung " + ds.getWaehrung() + ", nicht in der Summe (Umrechnung folgt)");
      else
      {
        z.inSumme = true;
        u.summe = (u.summe == null ? BigDecimal.ZERO : u.summe).add(ds.getBargeld());
        ++u.inSumme;
      }
      if (jetzt != null && jetzt.getTime() - ds.getAbgerufen().getTime() > VERALTET_TAGE * TAG_MS)
        teile.add("Stand \u00e4lter als " + VERALTET_TAGE + " Tage");
      StringBuilder sb = new StringBuilder();
      for (String t : teile)
      {
        if (sb.length() > 0)
          sb.append("; ");
        sb.append(t);
      }
      z.hinweis = sb.length() > 0 ? sb.toString() : null;
      if (z.hinweis != null)
        u.hinweise.add(z.name + ": " + z.hinweis);
      u.zeilen.add(z);
    }
    if (u.summe != null && u.summe.signum() > 0)
    {
      for (Zeile z : u.zeilen)
      {
        if (z.inSumme)
          z.anteil = z.bargeld.multiply(new BigDecimal(100)).divide(u.summe, 2, RoundingMode.HALF_UP);
      }
    }
    return u;
  }

  /** @return je Depot mit Bargeld eine Zeile. */
  public List<Zeile> getZeilen()
  {
    return this.zeilen;
  }

  /** @return die Hinweise zu den Zeilen. */
  public List<String> getHinweise()
  {
    return this.hinweise;
  }

  /** @return die Summe des Bargelds in Euro; null, wenn kein Depot zaehlt. */
  public BigDecimal getSumme()
  {
    return this.summe;
  }

  /** @return wie viele Depots in der Summe stehen. */
  public int getAnzahlInSumme()
  {
    return this.inSumme;
  }
}
