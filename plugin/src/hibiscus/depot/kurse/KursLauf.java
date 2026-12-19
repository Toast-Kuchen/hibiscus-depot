package hibiscus.depot.kurse;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.CsvQuelle;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.KursPlan;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Holt die Kurse aller Papiere aller Depots in einem Zug (Knopf "Kurse aller Depots holen" auf der Uebersichtsseite). Der Ablauf je Papier ist
 * der aus dem Reiter Kurse: {@link KursAbruf#hole}, dann Symbol, Klasse und Kurse speichern (von Hand eingegebene Kurse bleiben). Danach werden
 * die CSV-Depots (Trade Republic, Bitpanda) neu bewertet, weil ihr Wert aus den gespeicherten Kursen entsteht; die Staende der Bank (FinTS, Flex)
 * aendern sich nicht.
 * <p>
 * Es darf immer nur ein Kursabruf laufen, gleich wo er gestartet wurde: {@link #belegen()} und {@link #freigeben()}.
 * Diese Klasse kennt keine Oberflaeche und schreibt kein Protokoll; Ausnahmen stehen im Ergebnis.
 */
public final class KursLauf
{
  private final static AtomicBoolean BELEGT = new AtomicBoolean(false);

  private KursLauf()
  {
  }

  /**
   * Meldet an, dass ein Kursabruf beginnt.
   * @return true, wenn der Abruf laufen darf; false, wenn schon einer laeuft (dann nichts tun und nicht freigeben).
   */
  public static boolean belegen()
  {
    return BELEGT.compareAndSet(false, true);
  }

  /** Meldet an, dass der Kursabruf, der belegt hat, zu Ende ist. */
  public static void freigeben()
  {
    BELEGT.set(false);
  }

  /** @return true, wenn gerade ein Kursabruf laeuft. */
  public static boolean istBelegt()
  {
    return BELEGT.get();
  }

  /**
   * Der Blick der Oberflaeche auf einen laufenden Abruf.
   */
  public interface Beobachter
  {
    /**
     * Wird nach jedem Papier aufgerufen (im Hintergrund-Thread).
     * @param nr die laufende Nummer, ab 1.
     * @param von die Zahl der Papiere im Plan.
     * @param eintrag das Papier.
     * @param ergebnis der Text fuer die Liste: "OK ..." oder "Fehler ...".
     */
    void papier(int nr, int von, KursPlan.Eintrag eintrag, String ergebnis);

    /** @return true, wenn der Abruf nach dem aktuellen Papier enden soll. */
    boolean abbrechen();
  }

  /**
   * Das Ergebnis eines Abrufs.
   */
  public static final class Ergebnis
  {
    /** Zahl der Papiere, die abgefragt wurden. */
    public int versucht = 0;
    /** Zahl der Papiere mit Kursen. */
    public int ok = 0;
    /** Zahl der gespeicherten Kurse. */
    public int kurse = 0;
    /** Bezeichnungen der Papiere, die keine Kurse bekamen. */
    public final List<String> ohneKurs = new ArrayList<String>();
    /** Der Grund, wenn die Quelle bremst und der Abruf deshalb endete; sonst null. */
    public String abbruch = null;
    /** true, wenn der Benutzer abgebrochen hat. */
    public boolean abgebrochen = false;
    /** Die letzte Ausnahme (fuer das Protokoll) oder null. */
    public Exception ausnahme = null;
  }

  /**
   * Das Ergebnis der Neubewertung der CSV-Depots.
   */
  public static final class Bewertung
  {
    /** Zahl der neu bewerteten Depots. */
    public int bewertet = 0;
    /** Meldungen der Depots, die sich nicht bewerten liessen. */
    public final List<String> fehler = new ArrayList<String>();
  }

  /**
   * Liest die Papiere aller sichtbaren Depots und plant den Abruf.
   * @param speicher der Speicher.
   * @param ab der Anfang, den der Benutzer genannt hat, oder null.
   * @param mitVerkauften true, wenn verkaufte Papiere bis zum Verkaufstag mitkommen sollen.
   * @param heute der heutige Tag.
   * @return der Plan.
   * @throws Exception
   */
  public static KursPlan plane(DepotSpeicher speicher, Date ab, boolean mitVerkauften, Date heute) throws Exception
  {
    List<KursPlan.DepotPapiere> liste = new ArrayList<KursPlan.DepotPapiere>();
    for (Depot d : speicher.depots())
      liste.add(new KursPlan.DepotPapiere(d.getId(), speicher.fruehesterTag(d.getId()), speicher.papiere(d.getId())));
    return KursPlan.plane(liste, speicher.symbole(YahooQuelle.NAME), ab, mitVerkauften, heute);
  }

  /**
   * Holt die Kurse und speichert sie. Laeuft im Hintergrund-Thread des Aufrufers und braucht vorher {@link #belegen()}.
   * Endet ein Papier mit "bremst" (zu viele Abfragen), hoert der Abruf auf.
   * @param speicher der Speicher.
   * @param quelle die Kursquelle.
   * @param plan der Plan.
   * @param beobachter wer mitlesen will, darf null sein.
   * @return das Ergebnis.
   */
  public static Ergebnis hole(DepotSpeicher speicher, Kursquelle quelle, KursPlan plan, Beobachter beobachter)
  {
    Ergebnis r = new Ergebnis();
    List<KursPlan.Eintrag> arbeit = plan.getArbeit();
    for (int i = 0; i < arbeit.size(); ++i)
    {
      if (beobachter != null && beobachter.abbrechen())
      {
        r.abgebrochen = true;
        break;
      }
      KursPlan.Eintrag e = arbeit.get(i);
      r.versucht++;
      String text;
      boolean bremst = false;
      try
      {
        KursAbruf.Ergebnis erg = KursAbruf.hole(quelle, e.getIsin(), e.getWkn(), e.getSymbol(), e.getVon(), e.getBis());
        if (erg.isOk())
        {
          r.ok++;
          if (erg.getSymbol() != null && !erg.getSymbol().equals(e.getSymbol()))
            speicher.symbolSpeichern(e.getIsin(), YahooQuelle.NAME, erg.getSymbol());
          // Die Klasse, die die Quelle zum Symbol meldet, merken (eine Zuordnung von Hand bleibt unberuehrt).
          Anlageklasse yk = Anlageklasse.ausYahoo(erg.getTyp());
          if (yk != null)
            speicher.klasseAutomatischSpeichern(e.getIsin(), yk);
          int n = speicher.kurseSpeichern(erg.getKurse());
          r.kurse += n;
          Kurs l = erg.letzter();
          text = "OK: " + n + " Kurse gespeichert, letzter Kurs " + l.getKurs().stripTrailingZeros().toPlainString() + " " + l.getEinheit();
        }
        else
        {
          text = "Fehler: " + erg.getFehler();
          r.ohneKurs.add(e.getName());
          if (erg.getFehler() != null && erg.getFehler().indexOf("bremst") >= 0)
          {
            r.abbruch = erg.getFehler();
            bremst = true;
          }
        }
      }
      catch (Exception ex)
      {
        r.ausnahme = ex;
        r.ohneKurs.add(e.getName());
        text = "Fehler: " + ex.getMessage();
      }
      if (beobachter != null)
        beobachter.papier(i + 1, arbeit.size(), e, text);
      if (bremst)
        break;
    }
    return r;
  }

  /**
   * Der Satz fuer die Statuszeile nach dem Abruf: wie viele Papiere Kurse bekamen, wie viele Kurse gespeichert wurden, was ausgelassen wurde und
   * welche Papiere ohne Kurs blieben.
   * @param plan der Plan.
   * @param erg das Ergebnis des Abrufs, darf null sein.
   * @param bew das Ergebnis der Neubewertung, darf null sein.
   * @return der Text.
   */
  public static String zusammenfassung(KursPlan plan, Ergebnis erg, Bewertung bew)
  {
    StringBuilder sb = new StringBuilder();
    if (erg == null)
      return "Es wurden keine Kurse geholt.";
    int gesamt = plan.getArbeit().size();
    if (erg.abgebrochen)
      sb.append("Abgebrochen: ");
    sb.append(erg.ok).append(" von ").append(erg.versucht).append(erg.versucht == 1 ? " Papier" : " Papieren").append(" mit Kursen, ");
    sb.append(erg.kurse).append(erg.kurse == 1 ? " neuer Kurs" : " neue Kurse").append(" gespeichert.");
    if (erg.abbruch != null)
      sb.append(" Yahoo bremst, der Abruf wurde nach ").append(erg.versucht).append(" von ").append(gesamt).append(" Papieren beendet; bitte sp\u00e4ter nochmal.");
    if (plan.getAusgelassen() > 0)
      sb.append(" Verkaufte Papiere nicht geholt: ").append(plan.getAusgelassen()).append(".");
    if (plan.getAnleihen() > 0)
      sb.append(" Anleihen nicht geholt: ").append(plan.getAnleihen()).append(".");
    if (plan.getDepotsOhneAnfang() > 0)
      sb.append(" Depots ohne Stand und Umsatz: ").append(plan.getDepotsOhneAnfang()).append(" (Datum bei \"Kurse holen ab\" eintragen).");
    if (bew != null && bew.bewertet > 0)
      sb.append(" CSV-Depots neu bewertet: ").append(bew.bewertet).append(".");
    if (bew != null && !bew.fehler.isEmpty())
      sb.append(" Neu bewerten fehlgeschlagen: ").append(bew.fehler.get(0)).append(".");
    if (!erg.ohneKurs.isEmpty())
    {
      sb.append(" Ohne Kurse: ");
      int n = Math.min(5, erg.ohneKurs.size());
      for (int i = 0; i < n; ++i)
      {
        if (i > 0)
          sb.append(", ");
        sb.append(erg.ohneKurs.get(i));
      }
      if (erg.ohneKurs.size() > n)
        sb.append(" und ").append(erg.ohneKurs.size() - n).append(" weitere");
      sb.append(". Das Symbol l\u00e4sst sich im Reiter Kurse des Depots von Hand eintragen.");
    }
    return sb.toString();
  }

  /**
   * Bewertet die CSV-Depots (Trade Republic, Bitpanda) mit den gespeicherten Kursen neu, wie der Knopf "Neu bewerten" im Reiter Import. Depots ohne
   * gespeicherte Zeilen des Exports bleiben unberuehrt. Ein Fehler bei einem Depot hindert die anderen nicht.
   * @param speicher der Speicher.
   * @param jetzt der Zeitpunkt der Rechnung.
   * @return was geschehen ist.
   * @throws Exception wenn die Depots nicht gelesen werden koennen.
   */
  public static Bewertung bewerteNeu(DepotSpeicher speicher, Date jetzt) throws Exception
  {
    Bewertung b = new Bewertung();
    for (Depot d : speicher.depots())
    {
      if (CsvQuelle.fuer(d.getId()) == null)
        continue;
      try
      {
        if (speicher.csvBuchungen(d.getId()).size() == 0)
          continue;
        speicher.csvNeuBewerten(d.getId(), jetzt);
        b.bewertet++;
      }
      catch (Exception e)
      {
        b.fehler.add(d.getName() + ": " + e.getMessage());
      }
    }
    return b;
  }
}
