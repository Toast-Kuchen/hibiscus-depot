package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Die Uebersicht ueber alle Depots: Gesamtwert, eine Zeile je Depot und die Papiere aller Depots nach ISIN
 * zusammengefasst. Es wird nichts geschaetzt und nichts still aufgefuellt: Ein Depot ohne Abruf, ohne Summe oder in
 * einer anderen Waehrung als Euro zaehlt nicht mit und bekommt einen Hinweis; ein Stand, der aelter als
 * {@link #VERALTET_TAGE} Tage ist, wird ebenfalls gekennzeichnet.
 */
public class Uebersicht
{
  /** Ein Abruf, der aelter ist als so viele Tage, bekommt einen Hinweis. */
  public final static int VERALTET_TAGE = 7;

  private final static long TAG_MS = 24L * 60L * 60L * 1000L;

  /** Eine Zeile der Depot-Tabelle. */
  public static class Zeile
  {
    private Depot depot;
    private String name;
    private String bank;
    private String quelle;
    private Date abgerufen;
    private BigDecimal wert;
    private String waehrung;
    private BigDecimal anteil;
    private int anzahl;
    private String hinweis;
    private boolean inSumme;

    public Depot getDepot()
    {
      return this.depot;
    }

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

    /** @return Zeitpunkt des Abrufs oder null. */
    public Date getAbgerufen()
    {
      return this.abgerufen;
    }

    /** @return die Summe der Kurswerte des Depots oder null. */
    public BigDecimal getWert()
    {
      return this.wert;
    }

    public String getWaehrung()
    {
      return this.waehrung;
    }

    /** @return Anteil am Gesamtwert in Prozent; nur bei Depots, die in der Summe stehen. */
    public BigDecimal getAnteil()
    {
      return this.anteil;
    }

    public int getAnzahl()
    {
      return this.anzahl;
    }

    /** @return ein Hinweis (fehlende Kurse, kein Abruf, andere Waehrung, alter Stand) oder null. */
    public String getHinweis()
    {
      return this.hinweis;
    }

    /** @return true, wenn das Depot im Gesamtwert enthalten ist. */
    public boolean isInSumme()
    {
      return this.inSumme;
    }
  }

  private final List<Zeile> zeilen = new ArrayList<Zeile>();
  private final List<Position> papiere = new ArrayList<Position>();
  private final List<Position> proDepot = new ArrayList<Position>();
  private final List<String> hinweise = new ArrayList<String>();
  private BigDecimal summe = null;
  private BigDecimal bargeld = null;
  private String waehrung = null;
  private Auswertung.GewinnSumme gewinn = null;
  private int inSumme = 0;

  private Uebersicht()
  {
  }

  /**
   * Berechnet die Uebersicht.
   * @param staende je Depot der neueste echte Abruf (auch ein Depot ohne Abruf gehoert in die Liste).
   * @param jetzt der Zeitpunkt, an dem die Uebersicht gilt, fuer die Pruefung auf alte Staende.
   * @return die Uebersicht.
   */
  public static Uebersicht berechne(List<DepotStand> staende, Date jetzt)
  {
    Uebersicht u = new Uebersicht();
    List<DepotStand> gezaehlt = new ArrayList<DepotStand>();

    for (DepotStand ds : staende)
    {
      Depot d = ds.getDepot();
      Zeile z = new Zeile();
      z.depot = d;
      z.name = d.getName() != null ? d.getName() : "Depot " + d.getId();
      z.bank = d.getBank();
      z.quelle = d.getQuelle();
      z.abgerufen = ds.getAbgerufen();
      z.anzahl = ds.getPositionen().size();
      List<String> teile = new ArrayList<String>();

      // Ein Stand zaehlt auch ohne Positionen, wenn er eine Summe hat (Flex-Bericht nur mit Nettovermoegen).
      if (ds.getAbgerufen() == null || (ds.getPositionen().size() == 0 && ds.getSumme() == null))
      {
        teile.add(d.isFinTS() || d.isFlex() ? "noch kein Abruf gespeichert" : (d.isCsv() ? "noch keine CSV-Datei importiert" : "Quelle noch nicht eingerichtet"));
      }
      else if (ds.getSumme() == null || ds.getWaehrung() == null)
      {
        z.wert = null;
        teile.add("keine Summe (Kurse fehlen oder die W\u00e4hrungen sind gemischt)");
      }
      else if (!"EUR".equals(ds.getWaehrung()))
      {
        z.wert = ds.getSumme();
        z.waehrung = ds.getWaehrung();
        teile.add("W\u00e4hrung " + ds.getWaehrung() + ", nicht im Gesamtwert (Umrechnung folgt)");
      }
      else
      {
        z.wert = ds.getSumme();
        z.waehrung = ds.getWaehrung();
        z.inSumme = true;
        // Ein Stand, der nur aus Bargeld besteht (Papiere 0), hat Positionen; sie stehen hier nur nicht mehr in der Liste.
        if (ds.getPositionen().size() == 0 && ds.getBargeld() == null)
          teile.add("nur Summe, ohne Positionen");
        if (ds.getOhneKurs() > 0)
          teile.add(ds.getOhneKurs() + " Position(en) ohne Kurs, nicht im Wert enthalten");
        gezaehlt.add(ds);
      }
      if (ds.getAbgerufen() != null && jetzt != null && jetzt.getTime() - ds.getAbgerufen().getTime() > VERALTET_TAGE * TAG_MS)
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

    // Gesamtwert und Anteile der Depots
    BigDecimal summe = BigDecimal.ZERO;
    for (DepotStand ds : gezaehlt)
      summe = summe.add(ds.getSumme());
    u.inSumme = gezaehlt.size();
    // Das Bargeld steht nicht im Gesamtwert; hier nur die Summe zur Anzeige daneben (Depots, bei denen es sich nicht trennen laesst, fehlen).
    for (DepotStand ds : gezaehlt)
    {
      if (ds.getBargeld() != null)
        u.bargeld = (u.bargeld == null ? BigDecimal.ZERO : u.bargeld).add(ds.getBargeld());
    }
    if (gezaehlt.size() > 0)
    {
      u.summe = summe;
      u.waehrung = "EUR";
      for (Zeile z : u.zeilen)
      {
        if (z.inSumme && summe.signum() > 0)
          z.anteil = z.wert.multiply(new BigDecimal(100)).divide(summe, 2, RoundingMode.HALF_UP);
        if (z.inSumme)
        {
          Position p = new Position();
          p.setName(z.name);
          p.setWert(z.wert);
          p.setWertWaehrung("EUR");
          u.proDepot.add(p);
        }
      }
      Auswertung.setzeAnteile(u.proDepot);
    }

    // Papiere nach ISIN zusammenfassen (nur Depots in der Summe)
    Map<String, Sammler> map = new LinkedHashMap<String, Sammler>();
    List<Position> alle = new ArrayList<Position>();
    for (DepotStand ds : gezaehlt)
    {
      Auswertung.setzeEinstand(ds.getPositionen());
      for (Position p : ds.getPositionen())
      {
        alle.add(p);
        String key = Klassen.schluessel(p);
        Sammler s = map.get(key);
        if (s == null)
        {
          s = new Sammler();
          map.put(key, s);
        }
        s.nimm(p, ds.getDepot().getName() != null ? ds.getDepot().getName() : "Depot " + ds.getDepot().getId());
      }
    }
    for (Sammler s : map.values())
      u.papiere.add(s.ergebnis());
    // Nach Anlageklasse (Bargeld, ETFs, Aktien ...), darin nach Kurswert absteigend.
    Klassen.sortiere(u.papiere);
    Auswertung.setzeAnteile(u.papiere);
    u.gewinn = Auswertung.gewinnSumme(alle);
    return u;
  }

  /** Sammelt die Zeilen eines Papiers aus mehreren Depots. */
  private static class Sammler
  {
    private final Position pos = new Position();
    private final Set<String> depots = new LinkedHashSet<String>();
    private final List<Position> teile = new ArrayList<Position>();
    private BigDecimal stueck = BigDecimal.ZERO;
    private boolean stueckOk = true;
    private BigDecimal wert = null;
    private boolean alleWert = true;
    private BigDecimal einstand = BigDecimal.ZERO;
    private boolean alleEinstand = true;
    private boolean erste = true;

    void nimm(Position p, String depot)
    {
      this.depots.add(depot);
      this.teile.add(p);
      if (this.erste)
      {
        this.pos.setIsin(p.getIsin());
        this.pos.setWkn(p.getWkn());
        this.pos.setName(p.getName());
        this.pos.setBestandsart(p.getBestandsart());
        this.pos.setKlasse(p.getKlasse());
        this.erste = false;
      }
      else
      {
        if (Klassen.klasseVon(this.pos).istUnbekannt() && !Klassen.klasseVon(p).istUnbekannt())
          this.pos.setKlasse(p.getKlasse());
        if (this.pos.getWkn() == null)
          this.pos.setWkn(p.getWkn());
        if (this.pos.getBestandsart() != null && p.getBestandsart() != null && !this.pos.getBestandsart().equals(p.getBestandsart()))
          this.stueckOk = false;
        if (this.pos.getBestandsart() == null)
          this.pos.setBestandsart(p.getBestandsart());
      }
      if (p.getStueck() == null)
        this.stueckOk = false;
      else
        this.stueck = this.stueck.add(p.getStueck());
      if (p.getWert() != null)
        this.wert = this.wert == null ? p.getWert() : this.wert.add(p.getWert());
      else
        this.alleWert = false;
      if (p.getEinstandswert() != null)
        this.einstand = this.einstand.add(p.getEinstandswert());
      else
        this.alleEinstand = false;
    }

    Position ergebnis()
    {
      StringBuilder sb = new StringBuilder();
      for (String d : this.depots)
      {
        if (sb.length() > 0)
          sb.append(", ");
        sb.append(d);
      }
      this.pos.setDepot(sb.toString());
      // Kurs und Wert in der Handelswaehrung und in Euro fuer die Anzeige; die zusammengefasste Position hat selbst keinen Kurs.
      this.pos.setUmrechnung(Umrechnung.zusammen(this.teile));
      this.pos.setKursZeit(Umrechnung.juengsteKursZeit(this.teile));
      // Anleihen sind in Prozent notiert; sind es in allen Depots Prozent, gilt der Kurs vom juengsten.
      Position prozent = null;
      boolean nurProzent = true;
      for (Position t : this.teile)
      {
        if (t.getKurs() == null)
          continue;
        if (!"%".equals(t.getKursEinheit()))
        {
          nurProzent = false;
          break;
        }
        if (prozent == null || (t.getKursZeit() != null && (prozent.getKursZeit() == null || t.getKursZeit().after(prozent.getKursZeit()))))
          prozent = t;
      }
      if (nurProzent && prozent != null)
      {
        this.pos.setKurs(prozent.getKurs());
        this.pos.setKursEinheit("%");
      }
      this.pos.setStueck(this.stueckOk ? this.stueck : null);
      if (!this.stueckOk)
        this.pos.setBestandsart(null);
      this.pos.setWert(this.wert);
      this.pos.setWertWaehrung(this.wert != null ? "EUR" : null);
      if (this.wert != null && !this.alleWert)
        this.pos.setKursArt("Kurs fehlt in mindestens einem Depot");
      if (this.alleEinstand)
      {
        this.pos.setEinstandswert(this.einstand);
        if (this.wert != null && this.alleWert && this.einstand.signum() > 0)
        {
          BigDecimal g = this.wert.subtract(this.einstand);
          this.pos.setGewinn(g);
          this.pos.setGewinnProzent(g.multiply(new BigDecimal(100)).divide(this.einstand, 2, RoundingMode.HALF_UP));
        }
      }
      return this.pos;
    }
  }

  /** @return eine Zeile je Depot, in der Reihenfolge der Eingabe. */
  public List<Zeile> getZeilen()
  {
    return this.zeilen;
  }

  /** @return die Papiere aller Depots in der Summe nach ISIN zusammengefasst, der groesste Wert zuerst, mit Anteilen. */
  public List<Position> getPapiere()
  {
    return this.papiere;
  }

  /** @return je Depot in der Summe eine Position mit dem Depotwert, fuer die Verteilung nach Depots. */
  public List<Position> getProDepot()
  {
    return this.proDepot;
  }

  /** @return Hinweise der Depots, die nicht oder nur teilweise zaehlen, je Eintrag "Depot: Hinweis". */
  public List<String> getHinweise()
  {
    return this.hinweise;
  }

  /** @return der Gesamtwert aller Depots in der Summe oder null, wenn kein Depot zaehlt. */
  public BigDecimal getSumme()
  {
    return this.summe;
  }

  /** @return das Bargeld der Depots in der Summe (nicht im Gesamtwert enthalten) oder null, wenn bei keinem Depot Bargeld bekannt ist. */
  public BigDecimal getBargeld()
  {
    return this.bargeld;
  }

  /** @return die Waehrung der Summe (EUR) oder null. */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  /** @return Einstandswert und Gewinn ueber alle Positionen mit Einstandskurs oder null. */
  public Auswertung.GewinnSumme getGewinn()
  {
    return this.gewinn;
  }

  /** @return Anzahl der Depots im Gesamtwert. */
  public int getAnzahlInSumme()
  {
    return this.inSumme;
  }
}
