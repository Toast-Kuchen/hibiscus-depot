package hibiscus.depot.model;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Der Plan fuer "Kurse aller Depots holen" auf der Uebersichtsseite: welche Papiere aller Depots bekommen Kurse, ab wann und bis wann.
 * Dieselben Regeln wie im Reiter Kurse eines Depots, nur ueber alle Depots zugleich:
 * <ul>
 * <li>Ein Papier steht einmal im Plan, auch wenn es in mehreren Depots liegt (Kurse und Symbole gelten je ISIN).</li>
 * <li>Anleihen werden nicht geholt (Yahoo hat keine Anleihekurse); gilt ein Papier in einem Depot als Anleihe, dann ganz.</li>
 * <li>Papiere im Depot werden bis heute geholt. Verkaufte Papiere nur mit dem Haekchen und nur bis zum Verkaufstag; liegt das Papier in einem
 * Depot noch, gilt es als im Depot.</li>
 * <li>Der Anfang ist das Datum, das der Benutzer nennt, sonst der fruehste Stand oder Umsatz des Depots, jeweils sieben Tage davor
 * (damit auch der erste Tag und ein Feiertag einen Kurs bekommen). Liegt ein Papier in mehreren Depots, gilt der fruehste Anfang.</li>
 * <li>Ein Depot ohne Stand und Umsatz und ohne genanntes Datum hat keinen Anfang und bleibt aussen vor.</li>
 * </ul>
 * Reine Rechnung ohne Oberflaeche und ohne Datenbank.
 */
public final class KursPlan
{
  /** So viele Tage vor dem Anfang beginnt der Abruf. */
  public final static int VORLAUF_TAGE = 7;

  /**
   * Ein Papier, dessen Kurse geholt werden.
   */
  public static final class Eintrag
  {
    private final String isin;
    private String name;
    private String wkn;
    private final String symbol;
    private Date von;
    private Date bis;
    private boolean imDepot;

    Eintrag(String isin, String symbol)
    {
      this.isin = isin;
      this.symbol = symbol;
    }

    /** @return die ISIN. */
    public String getIsin()
    {
      return this.isin;
    }

    /** @return die Bezeichnung; fehlt sie, die ISIN. */
    public String getName()
    {
      return this.name != null ? this.name : this.isin;
    }

    /** @return die WKN oder null. */
    public String getWkn()
    {
      return this.wkn;
    }

    /** @return das gemerkte Symbol der Kursquelle oder null (dann wird per ISIN gesucht). */
    public String getSymbol()
    {
      return this.symbol;
    }

    /** @return erster Tag des Abrufs. */
    public Date getVon()
    {
      return this.von;
    }

    /** @return letzter Tag des Abrufs. */
    public Date getBis()
    {
      return this.bis;
    }

    /** @return true, wenn das Papier in mindestens einem Depot noch liegt. */
    public boolean isImDepot()
    {
      return this.imDepot;
    }
  }

  /**
   * Die Papiere eines Depots und der Tag, ab dem seine Daten reichen.
   */
  public static final class DepotPapiere
  {
    private final int depotId;
    private final Date fruehesterTag;
    private final List<Papier> papiere;

    /**
     * @param depotId die Nummer des Depots.
     * @param fruehesterTag der Tag des fruehesten Standes oder Umsatzes oder null, wenn es nichts gibt.
     * @param papiere die Papiere des Depots (siehe DepotSpeicher.papiere).
     */
    public DepotPapiere(int depotId, Date fruehesterTag, List<Papier> papiere)
    {
      this.depotId = depotId;
      this.fruehesterTag = fruehesterTag;
      this.papiere = papiere;
    }

    public int getDepotId()
    {
      return this.depotId;
    }
  }

  /** Sammelt je ISIN, was die Depots zu einem Papier sagen. */
  private static final class Sammler
  {
    final String isin;
    String name;
    String wkn;
    boolean anleihe = false;
    boolean imDepot = false;
    Date vonAlle = null;
    Date vonVerkauf = null;
    Date bisVerkauf = null;

    Sammler(String isin)
    {
      this.isin = isin;
    }
  }

  private final List<Eintrag> arbeit = new ArrayList<Eintrag>();
  private int anleihen = 0;
  private int ausgelassen = 0;
  private int depotsOhneAnfang = 0;

  private KursPlan()
  {
  }

  /**
   * Plant den Abruf.
   * @param depots die Depots mit ihren Papieren.
   * @param symbole die gemerkten Symbole je ISIN (darf null sein).
   * @param ab der vom Benutzer genannte Anfang oder null (dann gilt je Depot der fruehste Stand oder Umsatz).
   * @param mitVerkauften true, wenn auch verkaufte Papiere (bis zum Verkaufstag) geholt werden sollen.
   * @param heute der heutige Tag; sein Beginn ist das Ende des Abrufs.
   * @return der Plan.
   */
  public static KursPlan plane(List<DepotPapiere> depots, Map<String, String> symbole, Date ab, boolean mitVerkauften, Date heute)
  {
    KursPlan plan = new KursPlan();
    Date bis = tagBeginn(heute);
    Map<String, Sammler> map = new LinkedHashMap<String, Sammler>();

    for (DepotPapiere d : depots)
    {
      Date start = ab != null ? ab : d.fruehesterTag;
      if (start == null)
      {
        plan.depotsOhneAnfang++;
        continue;
      }
      Date von = tageZurueck(tagBeginn(start), VORLAUF_TAGE);
      for (Papier p : d.papiere)
      {
        String isin = p.getIsin() == null ? "" : p.getIsin().trim();
        // Schluessel mit "~" sind Papiere ohne ISIN (zum Beispiel Optionen); die kennt keine Kursquelle.
        if (isin.length() == 0 || isin.startsWith("~"))
          continue;
        Sammler e = map.get(isin);
        if (e == null)
        {
          e = new Sammler(isin);
          map.put(isin, e);
        }
        e.anleihe |= p.isAnleihe();
        if (e.vonAlle == null || von.before(e.vonAlle))
          e.vonAlle = von;
        if (e.name == null && p.getName() != null && p.getName().trim().length() > 0)
          e.name = p.getName();
        if (e.wkn == null && p.getWkn() != null && p.getWkn().trim().length() > 0)
          e.wkn = p.getWkn().trim();
        if (p.isImDepot())
        {
          e.imDepot = true;
          continue;
        }
        // Verkauft: nur mit dem Haekchen und nur, wenn der Verkauf nicht vor dem Anfang liegt; geholt wird bis zum Verkaufstag.
        if (mitVerkauften && (p.getLetzterUmsatz() == null || !von.after(p.getLetzterUmsatz())))
        {
          Date bisPapier = p.getLetzterUmsatz() != null && p.getLetzterUmsatz().before(bis) ? p.getLetzterUmsatz() : bis;
          if (e.vonVerkauf == null || von.before(e.vonVerkauf))
            e.vonVerkauf = von;
          if (e.bisVerkauf == null || bisPapier.after(e.bisVerkauf))
            e.bisVerkauf = bisPapier;
        }
      }
    }

    // Je Papier entscheiden: Anleihe, im Depot (irgendeines), nur verkauft und gewuenscht, oder ausgelassen.
    for (Sammler e : map.values())
    {
      if (e.anleihe)
      {
        plan.anleihen++;
        continue;
      }
      Eintrag eintrag = new Eintrag(e.isin, symbole == null ? null : symbole.get(e.isin));
      eintrag.name = e.name;
      eintrag.wkn = e.wkn;
      if (e.imDepot)
      {
        // Kurse gelten je ISIN: Es wird ab dem fruehesten Anfang aller Depots geholt, die das Papier je hatten.
        eintrag.imDepot = true;
        eintrag.von = e.vonAlle;
        eintrag.bis = bis;
      }
      else if (e.vonVerkauf != null)
      {
        eintrag.von = e.vonVerkauf;
        eintrag.bis = e.bisVerkauf;
      }
      else
      {
        plan.ausgelassen++;
        continue;
      }
      plan.arbeit.add(eintrag);
    }
    Collections.sort(plan.arbeit, new Comparator<Eintrag>()
    {
      public int compare(Eintrag a, Eintrag b)
      {
        if (a.imDepot != b.imDepot)
          return a.imDepot ? -1 : 1;
        int c = a.getName().compareToIgnoreCase(b.getName());
        return c != 0 ? c : a.isin.compareTo(b.isin);
      }
    });
    return plan;
  }

  /** @return die Papiere, deren Kurse geholt werden: zuerst die im Depot, dann die verkauften, jeweils nach Bezeichnung. */
  public List<Eintrag> getArbeit()
  {
    return Collections.unmodifiableList(this.arbeit);
  }

  /** @return die Zahl der Anleihen, die nicht geholt werden. */
  public int getAnleihen()
  {
    return this.anleihen;
  }

  /** @return die Zahl der verkauften Papiere, die nicht geholt werden (kein Haekchen oder Verkauf vor dem Anfang). */
  public int getAusgelassen()
  {
    return this.ausgelassen;
  }

  /** @return die Zahl der Depots ohne Anfang (kein Stand, kein Umsatz, kein Datum genannt). */
  public int getDepotsOhneAnfang()
  {
    return this.depotsOhneAnfang;
  }

  /**
   * @return ein Satz, warum nichts zu holen ist; null, wenn es etwas zu holen gibt.
   */
  public String keineArbeit()
  {
    if (this.arbeit.size() > 0)
      return null;
    if (this.anleihen > 0)
      return "Es gibt keine Papiere, deren Kurse von Yahoo geholt werden k\u00f6nnen (Anleihen werden nicht geholt).";
    if (this.depotsOhneAnfang > 0)
      return "Es gibt noch keinen Stand und keinen Umsatz. Trage ein Datum bei \"Kurse holen ab\" ein.";
    return "Es gibt keine Papiere im Depot. Zuerst einen Abruf speichern.";
  }

  private static Date tagBeginn(Date d)
  {
    Calendar c = Calendar.getInstance();
    c.setTime(d);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    return c.getTime();
  }

  private static Date tageZurueck(Date d, int tage)
  {
    Calendar c = Calendar.getInstance();
    c.setTime(d);
    c.add(Calendar.DAY_OF_MONTH, -tage);
    return c.getTime();
  }
}
