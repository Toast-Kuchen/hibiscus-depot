package hibiscus.depot.konto;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Die Quellen (Interactive Brokers, Trade Republic, Bitpanda, easyBank, Openbank, ING), die du nicht brauchst und im Plugin nicht mehr sehen
 * willst. Ausgeblendet wird nur die Anzeige: der Reiter auf der Seite Importe, die Zeile im Reiter Konten, das Depot in der Auswahl und in
 * den \u00dcbersichten. Es wird nichts gel\u00f6scht und nichts in Hibiscus ver\u00e4ndert; Einblenden bringt alles zur\u00fcck.
 * <p>
 * Ausblenden geht nur, wenn zur Quelle nichts gespeichert ist (siehe {@link #hindernis}). Dann kann auch das Cockpit sie nicht zeigen:
 * Es liest nur gespeicherte St\u00e4nde, und Konten aus Hibiscus l\u00e4sst es weg, wenn sie dort deaktiviert sind.
 * Die Klasse rechnet nur; wo die Namen liegen, sagt der {@link Speicher}.
 */
public final class AusgeblendeteQuellen
{
  /** Wo die Namen der ausgeblendeten Quellen abgelegt werden (in der Anwendung: die Einstellungen von Jameica, je Mandant). */
  public interface Speicher
  {
    /** @return die abgelegten Namen (Namen der Quellen); darf null sein. */
    String[] lesen();

    /** @param werte die Namen, die abgelegt werden sollen (ersetzt, was vorher dort lag). */
    void schreiben(String[] werte);
  }

  /** Was zu einer Quelle gespeichert ist; davon h\u00e4ngt ab, ob sie sich ausblenden l\u00e4sst. */
  public static final class Bestand
  {
    private final int staende;
    private final int positionen;
    private final int umsaetze;
    private final int buchungen;
    private final int zuordnungen;
    private final List<String> konten;

    /**
     * @param staende Zahl der gespeicherten St\u00e4nde des Depots der Quelle (0 ohne Depot).
     * @param positionen Zahl der gespeicherten Positionen.
     * @param umsaetze Zahl der importierten Ums\u00e4tze.
     * @param buchungen Zahl der gespeicherten Zeilen eines CSV-Exports.
     * @param zuordnungen Zahl der Zuordnungen von Salden zu Konten in Hibiscus (Reiter "Salden in Hibiscus").
     * @param konten die Namen der aktiven Konten in Hibiscus, die zur Quelle geh\u00f6ren (deaktivierte z\u00e4hlen nicht); darf null sein.
     */
    public Bestand(int staende, int positionen, int umsaetze, int buchungen, int zuordnungen, List<String> konten)
    {
      this.staende = staende;
      this.positionen = positionen;
      this.umsaetze = umsaetze;
      this.buchungen = buchungen;
      this.zuordnungen = zuordnungen;
      this.konten = konten != null ? konten : new ArrayList<String>();
    }

    /** @return einen Bestand, in dem nichts gespeichert ist. */
    public static Bestand leer()
    {
      return new Bestand(0, 0, 0, 0, 0, null);
    }

    boolean hatDaten()
    {
      return this.staende > 0 || this.positionen > 0 || this.umsaetze > 0 || this.buchungen > 0;
    }

    String beschreibung()
    {
      List<String> t = new ArrayList<String>();
      if (this.staende > 0)
        t.add(zahl(this.staende, "Stand", "St\u00e4nde"));
      if (this.positionen > 0)
        t.add(zahl(this.positionen, "Position", "Positionen"));
      if (this.umsaetze > 0)
        t.add(zahl(this.umsaetze, "Umsatz", "Ums\u00e4tze"));
      if (this.buchungen > 0)
        t.add(zahl(this.buchungen, "CSV-Zeile", "CSV-Zeilen"));
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < t.size(); i++)
      {
        if (i > 0)
          sb.append(i == t.size() - 1 ? " und " : ", ");
        sb.append(t.get(i));
      }
      return sb.toString();
    }

    private static String zahl(int n, String einzahl, String mehrzahl)
    {
      return n + " " + (n == 1 ? einzahl : mehrzahl);
    }
  }

  private final Speicher speicher;

  /** @param speicher wo die Namen abgelegt werden. */
  public AusgeblendeteQuellen(Speicher speicher)
  {
    this.speicher = speicher;
  }

  /** @return die Quellen, die ausgeblendet sind; Namen, die keine Quelle mehr benennen, z\u00e4hlen nicht. */
  public Set<Quelle> alle()
  {
    Set<Quelle> r = EnumSet.noneOf(Quelle.class);
    String[] werte = null;
    try
    {
      werte = this.speicher.lesen();
    }
    catch (RuntimeException e)
    {
      // Nicht lesbar: nichts ist ausgeblendet, es verschwindet also nichts.
    }
    if (werte == null)
      return r;
    for (String w : werte)
    {
      if (w == null)
        continue;
      for (Quelle q : Quelle.values())
      {
        if (q.name().equals(w.trim()))
          r.add(q);
      }
    }
    return r;
  }

  /**
   * @param q die Quelle.
   * @return true, wenn die Quelle ausgeblendet ist.
   */
  public boolean istAusgeblendet(Quelle q)
  {
    return alle().contains(q);
  }

  /** @return die Nummern der Platzhalter-Depots der ausgeblendeten Quellen (leer, wenn keine ein Depot hat). */
  public Set<Integer> depotNummern()
  {
    Set<Integer> r = new HashSet<Integer>();
    for (Quelle q : alle())
    {
      if (q.getDepotId() != null)
        r.add(q.getDepotId());
    }
    return r;
  }

  /**
   * Blendet eine Quelle aus.
   * @param q die Quelle.
   * @param bestand was zu ihr gespeichert ist.
   * @return null, wenn sie jetzt ausgeblendet ist; sonst der Grund, warum es nicht geht (dann bleibt alles, wie es war).
   */
  public String ausblenden(Quelle q, Bestand bestand)
  {
    String grund = hindernis(q, bestand);
    if (grund != null)
      return grund;
    Set<Quelle> neu = alle();
    neu.add(q);
    schreiben(neu);
    return null;
  }

  /**
   * Blendet eine Quelle wieder ein. Eine, die nicht ausgeblendet war, bleibt unver\u00e4ndert.
   * @param q die Quelle.
   */
  public void einblenden(Quelle q)
  {
    Set<Quelle> neu = alle();
    if (neu.remove(q))
      schreiben(neu);
  }

  /** Blendet alle Quellen wieder ein. */
  public void alleEinblenden()
  {
    if (!alle().isEmpty())
      schreiben(EnumSet.noneOf(Quelle.class));
  }

  private void schreiben(Set<Quelle> quellen)
  {
    String[] werte = new String[quellen.size()];
    int i = 0;
    for (Quelle q : quellen)
      werte[i++] = q.name();
    this.speicher.schreiben(werte);
  }

  /**
   * Sagt, ob eine Quelle sich ausblenden l\u00e4sst.
   * @param q die Quelle.
   * @param bestand was zu ihr gespeichert ist (null z\u00e4hlt wie leer).
   * @return null, wenn sie sich ausblenden l\u00e4sst; sonst der Grund, in ganzen S\u00e4tzen.
   */
  public static String hindernis(Quelle q, Bestand bestand)
  {
    Bestand b = bestand != null ? bestand : Bestand.leer();
    if (b.hatDaten())
    {
      return "Zu " + q.getAnzeige() + " sind schon Daten gespeichert (" + b.beschreibung() + "). Quellen mit Daten lassen sich noch nicht ausblenden, "
          + "denn das Cockpit w\u00fcrde sie sonst weiter zeigen. Es wird nichts gel\u00f6scht.";
    }
    if (b.zuordnungen > 0)
    {
      return "Zu " + q.getAnzeige() + " ist im Reiter \"Salden in Hibiscus\" ein Konto zugeordnet. L\u00f6se die Zuordnung dort zuerst, dann geht das Ausblenden.";
    }
    if (!b.konten.isEmpty())
    {
      String name = b.konten.size() == 1 ? "das Konto \"" + b.konten.get(0) + "\"" : "mehrere Konten (" + join(b.konten) + ")";
      return "In Hibiscus gibt es f\u00fcr " + q.getAnzeige() + " " + name + ". Dieses Plugin \u00e4ndert Hibiscus nicht, und das Cockpit w\u00fcrde es weiter zeigen. "
          + "Deaktiviere es zuerst in Hibiscus, dann l\u00e4sst sich die Quelle hier ausblenden.";
    }
    return null;
  }

  private static String join(List<String> namen)
  {
    StringBuilder sb = new StringBuilder();
    for (String n : namen)
    {
      if (sb.length() > 0)
        sb.append(", ");
      sb.append('"').append(n).append('"');
    }
    return sb.toString();
  }
}
