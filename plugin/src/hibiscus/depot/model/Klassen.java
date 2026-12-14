package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bestimmt die Anlageklasse eines Papiers und sortiert und fasst Papiere nach Klassen. Die Reihenfolge der Quellen, von der
 * staerksten zur schwaechsten:
 * <ol>
 * <li>die Zuordnung von Hand (der Benutzer hat sie gewaehlt, sie gilt immer),</li>
 * <li>die Klasse, die der Leser oder der Rechner an der Position vermerkt hat (Export der Bank, Bericht von Interactive Brokers),</li>
 * <li>die gespeicherte automatische Zuordnung (aus den Zeilen des Exports, von Yahoo),</li>
 * <li>die Zeile fuer das Bargeld, an ihrem festen Namen erkannt, und ein Papier mit Kurs in Prozent (Anleihe),</li>
 * <li>sonst "Nicht zugeordnet". Aus dem Namen wird nichts geraten.</li>
 * </ol>
 */
public final class Klassen
{
  /** Name der Zeile, die Interactive Brokers fuer Bargeld und Abgrenzungen anlegt (siehe FlexLeser). */
  public final static String BARGELD_REST = "Bargeld und Abgrenzungen";

  /** Eine gespeicherte Zuordnung eines Papiers zu einer Klasse. */
  public static final class Zuordnung
  {
    private final Anlageklasse klasse;
    private final boolean manuell;

    public Zuordnung(Anlageklasse klasse, boolean manuell)
    {
      this.klasse = klasse;
      this.manuell = manuell;
    }

    public Anlageklasse getKlasse()
    {
      return this.klasse;
    }

    /** @return true, wenn der Benutzer die Klasse gewaehlt hat. */
    public boolean istManuell()
    {
      return this.manuell;
    }
  }

  private Klassen()
  {
  }

  /**
   * Der Schluessel, unter dem ein Papier ueber alle Depots zusammenlaeuft und unter dem seine Klasse gespeichert wird: die ISIN, sonst
   * "WKN " und die WKN, sonst "Name " und der Name.
   * @param p die Position.
   * @return der Schluessel.
   */
  public static String schluessel(Position p)
  {
    return schluessel(p.getIsin(), p.getWkn(), p.getName());
  }

  /**
   * Der Schluessel eines Papiers aus den einzelnen Angaben, wie ihn {@link #schluessel(Position)} bildet; fuer gespeicherte Zeilen, aus denen
   * keine Position gebaut wird.
   * @param isin die ISIN (bei Kryptowerten das Kuerzel) oder null.
   * @param wkn die WKN oder null.
   * @param name der Name oder null.
   * @return der Schluessel.
   */
  public static String schluessel(String isin, String wkn, String name)
  {
    if (isin != null && isin.trim().length() > 0)
      return isin.trim();
    if (wkn != null && wkn.trim().length() > 0)
      return "WKN " + wkn.trim();
    return "Name " + name;
  }

  /**
   * @param name die Bezeichnung einer Position.
   * @return true, wenn es die Zeile fuer das Bargeld ist (Trade Republic, Bitpanda, Interactive Brokers).
   */
  public static boolean istBargeldName(String name)
  {
    return name != null && (CsvQuelle.istBargeld(name) || BARGELD_REST.equals(name));
  }

  /**
   * @param p die Position.
   * @return true, wenn die Position das Bargeld ist: die Zeile mit einem der festen Namen (Trade Republic, Bitpanda, Interactive Brokers)
   *         oder eine Position, deren Klasse (vom Leser oder gespeichert) Bargeld ist. Das Bargeld ist kein Papier; es steht in keinem Diagramm.
   */
  public static boolean istBargeld(Position p)
  {
    return p != null && (istBargeldName(p.getName()) || Anlageklasse.BARGELD.getName().equals(p.getKlasse()));
  }

  /**
   * @param list die Positionen.
   * @return eine neue Liste ohne die Bargeld-Zeilen (siehe {@link #istBargeld(Position)}); die Reihenfolge bleibt.
   */
  public static List<Position> ohneBargeld(List<Position> list)
  {
    List<Position> result = new ArrayList<Position>();
    if (list == null)
      return result;
    for (Position p : list)
    {
      if (!istBargeld(p))
        result.add(p);
    }
    return result;
  }

  /**
   * Bestimmt die Klasse einer Position.
   * @param p die Position.
   * @param gespeichert die gespeicherten Zuordnungen je Schluessel (siehe {@link #schluessel(Position)}); darf null sein.
   * @return die Klasse, nie null.
   */
  public static Anlageklasse bestimme(Position p, Map<String, Zuordnung> gespeichert)
  {
    Zuordnung z = gespeichert != null ? gespeichert.get(schluessel(p)) : null;
    if (z != null && z.istManuell())
      return z.getKlasse();
    Anlageklasse a = Anlageklasse.ausName(p.getKlasse());
    if (a != null && !a.istUnbekannt())
      return a;
    if (z != null && !z.getKlasse().istUnbekannt())
      return z.getKlasse();
    if (istBargeldName(p.getName()))
      return Anlageklasse.BARGELD;
    if ("%".equals(p.getKursEinheit()) || "Nennwert".equals(p.getBestandsart()))
      return Anlageklasse.ANLEIHE;
    return Anlageklasse.UNBEKANNT;
  }

  /**
   * Setzt bei jeder Position die endgueltige Klasse (Name der Klasse).
   * @param list die Positionen.
   * @param gespeichert die gespeicherten Zuordnungen; darf null sein.
   */
  public static void setze(List<Position> list, Map<String, Zuordnung> gespeichert)
  {
    for (Position p : list)
      p.setKlasse(bestimme(p, gespeichert).getName());
  }

  /**
   * @param p die Position.
   * @return die Klasse der Position nach ihrem gesetzten Namen; "Nicht zugeordnet", wenn keine gesetzt ist.
   */
  public static Anlageklasse klasseVon(Position p)
  {
    Anlageklasse a = Anlageklasse.ausName(p.getKlasse());
    return a != null ? a : Anlageklasse.UNBEKANNT;
  }

  /**
   * Die Reihenfolge der Listen: erst nach Klasse (Bargeld, ETFs/Fonds, Aktien, Anleihen, Krypto, Optionsscheine, Optionen, Sonstiges,
   * Nicht zugeordnet), darin nach Kurswert absteigend, Positionen ohne Kurswert hinten, dann nach Name.
   * @return der Vergleich.
   */
  public static Comparator<Position> reihenfolge()
  {
    return new Comparator<Position>()
    {
      public int compare(Position a, Position b)
      {
        int c = klasseVon(a).compareTo(klasseVon(b));
        if (c != 0)
          return c;
        BigDecimal wa = a.getWert();
        BigDecimal wb = b.getWert();
        if (wa != null && wb != null)
        {
          c = wb.compareTo(wa);
          if (c != 0)
            return c;
        }
        else if (wa != null)
          return -1;
        else if (wb != null)
          return 1;
        return String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName()));
      }
    };
  }

  /**
   * Sortiert die Positionen in die Reihenfolge der Listen (siehe {@link #reihenfolge()}).
   * @param list die Positionen; ihre Klasse muss gesetzt sein (siehe {@link #setze(List, Map)}).
   */
  public static void sortiere(List<Position> list)
  {
    Collections.sort(list, reihenfolge());
  }

  /** Eine Klasse mit ihren Papieren und Summen. */
  public static final class Gruppe
  {
    private final Anlageklasse klasse;
    private final List<Position> papiere = new ArrayList<Position>();
    private final Position summe = new Position();

    Gruppe(Anlageklasse klasse)
    {
      this.klasse = klasse;
    }

    public Anlageklasse getKlasse()
    {
      return this.klasse;
    }

    public List<Position> getPapiere()
    {
      return this.papiere;
    }

    /**
     * @return eine Zeile mit dem Namen der Klasse, der Summe der Kurswerte, dem Anteil und dem Gewinn der Papiere mit Einstandskurs;
     *         wie eine Position zu behandeln.
     */
    public Position getSumme()
    {
      return this.summe;
    }
  }

  /**
   * Fasst die Papiere nach Klassen zusammen, in der Reihenfolge der Klassen; Klassen ohne Papier fehlen.
   * @param papiere die Positionen mit gesetzter Klasse; Einstandswert und Gewinn sollten berechnet sein (siehe
   *        {@link Auswertung#setzeEinstand(List)}), sonst bleibt der Gewinn der Klasse leer.
   * @return je Klasse eine Gruppe.
   */
  public static List<Gruppe> gruppiere(List<Position> papiere)
  {
    Map<Anlageklasse, Gruppe> m = new LinkedHashMap<Anlageklasse, Gruppe>();
    for (Anlageklasse k : Anlageklasse.values())
      m.put(k, new Gruppe(k));
    for (Position p : papiere)
      m.get(klasseVon(p)).papiere.add(p);
    List<Gruppe> result = new ArrayList<Gruppe>();
    List<Position> summen = new ArrayList<Position>();
    for (Gruppe g : m.values())
    {
      if (g.papiere.size() == 0)
        continue;
      Position s = g.summe;
      s.setName(g.klasse.getName());
      s.setKlasse(g.klasse.getName());
      String waehrung = Auswertung.waehrung(g.papiere);
      s.setWert(waehrung != null ? Auswertung.summe(g.papiere) : null);
      s.setWertWaehrung(waehrung);
      Auswertung.GewinnSumme gs = Auswertung.gewinnSumme(g.papiere);
      if (gs != null)
      {
        s.setEinstandswert(gs.einstandswert);
        s.setGewinn(gs.gewinn);
        s.setGewinnProzent(gs.gewinnProzent);
      }
      result.add(g);
      summen.add(s);
    }
    Auswertung.setzeAnteile(summen);
    return result;
  }
}
