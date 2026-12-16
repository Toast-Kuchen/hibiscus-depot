package hibiscus.depot.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Wie sich der Wert eines Depots an einem Tag auf die Papiere verteilt (in Euro), mit der Anlageklasse jedes Papiers. Damit laesst sich
 * die Kurve des Gesamtwerts ohne einzelne Papiere oder Klassen zeichnen. Es gibt sie nur fuer Tage, an denen die Positionen bekannt sind
 * (gespeicherte Staende mit Positionen, berechnete Tageswerte); fuer einen Stand von Hand, der nur eine Summe hat, gibt es keine.
 */
public class Aufteilung
{
  /** Der Wert eines Papiers an einem Tag. */
  public static final class Teil
  {
    private final String schluessel;
    private final Anlageklasse klasse;
    private final BigDecimal wert;
    private final BigDecimal menge;

    public Teil(String schluessel, Anlageklasse klasse, BigDecimal wert)
    {
      this(schluessel, klasse, wert, null);
    }

    /**
     * @param schluessel der Schluessel des Papiers.
     * @param klasse die Klasse.
     * @param wert der Wert in Euro.
     * @param menge der Bestand (Stueck oder Nennwert) oder null, wenn er nicht bekannt oder nicht verlaesslich ist (zum Beispiel
     *        bei einem Kurs, der nur aus der Abrechnung genaehert ist). Ohne Menge zaehlt das Papier nicht in der Performance.
     */
    public Teil(String schluessel, Anlageklasse klasse, BigDecimal wert, BigDecimal menge)
    {
      this.schluessel = schluessel;
      this.klasse = klasse != null ? klasse : Anlageklasse.UNBEKANNT;
      this.wert = wert;
      this.menge = menge;
    }

    /** @return der Bestand (Stueck oder Nennwert) oder null, wenn er nicht bekannt oder nicht verlaesslich ist. */
    public BigDecimal getMenge()
    {
      return this.menge;
    }

    /** @return der Schluessel des Papiers (siehe {@link Klassen#schluessel(Position)}). */
    public String getSchluessel()
    {
      return this.schluessel;
    }

    public Anlageklasse getKlasse()
    {
      return this.klasse;
    }

    /** @return der Wert in Euro. */
    public BigDecimal getWert()
    {
      return this.wert;
    }
  }

  private final TreeMap<LocalDate, Map<String, Teil>> tage = new TreeMap<LocalDate, Map<String, Teil>>();

  private static LocalDate lokal(Date d)
  {
    return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
  }

  /**
   * Nimmt den Wert eines Papiers an einem Tag auf. Dasselbe Papier am selben Tag wird addiert.
   * @param tag der Tag.
   * @param schluessel der Schluessel des Papiers.
   * @param klasse die Klasse des Papiers.
   * @param wert der Wert in Euro.
   */
  public void add(Date tag, String schluessel, Anlageklasse klasse, BigDecimal wert)
  {
    add(tag, schluessel, klasse, wert, null);
  }

  /**
   * Nimmt den Wert und den Bestand eines Papiers an einem Tag auf. Dasselbe Papier am selben Tag wird addiert; ist die Menge
   * einer der beiden Teile unbekannt, ist sie es danach auch.
   * @param tag der Tag.
   * @param schluessel der Schluessel des Papiers.
   * @param klasse die Klasse des Papiers.
   * @param wert der Wert in Euro.
   * @param menge der Bestand oder null, wenn er nicht bekannt oder nicht verlaesslich ist.
   */
  public void add(Date tag, String schluessel, Anlageklasse klasse, BigDecimal wert, BigDecimal menge)
  {
    if (tag == null || schluessel == null || wert == null)
      return;
    LocalDate t = lokal(tag);
    Map<String, Teil> m = this.tage.get(t);
    if (m == null)
    {
      m = new java.util.LinkedHashMap<String, Teil>();
      this.tage.put(t, m);
    }
    Teil alt = m.get(schluessel);
    BigDecimal summeMenge = alt == null ? menge : (alt.menge != null && menge != null ? alt.menge.add(menge) : null);
    m.put(schluessel, alt == null ? new Teil(schluessel, klasse, wert, menge) : new Teil(schluessel, alt.klasse, alt.wert.add(wert), summeMenge));
  }

  /**
   * Nimmt einen Tag als vorhanden auf, auch wenn er keine Papiere hat (ein leeres Depot ist 0 wert, nicht unbekannt).
   * @param tag der Tag.
   */
  public void leererTag(Date tag)
  {
    LocalDate t = lokal(tag);
    if (!this.tage.containsKey(t))
      this.tage.put(t, new java.util.LinkedHashMap<String, Teil>());
  }

  /**
   * @param tag der Tag.
   * @return true, wenn fuer den Tag die Aufteilung bekannt ist.
   */
  public boolean hat(Date tag)
  {
    return tag != null && this.tage.containsKey(lokal(tag));
  }

  /** @return die Zahl der Tage mit Aufteilung. */
  public int anzahlTage()
  {
    return this.tage.size();
  }

  /**
   * @param tag der Tag.
   * @return die Teile des Tages (leer, wenn es keine gibt).
   */
  public List<Teil> teile(Date tag)
  {
    Map<String, Teil> m = tag != null ? this.tage.get(lokal(tag)) : null;
    return m != null ? new ArrayList<Teil>(m.values()) : new ArrayList<Teil>();
  }

  /**
   * Die Summe der Teile eines Tages, die zaehlen.
   * @param tag der Tag.
   * @param zaehlt welche Teile mitgerechnet werden.
   * @return die Summe; 0, wenn nichts zaehlt oder der Tag fehlt.
   */
  public BigDecimal summe(Date tag, Predicate<Teil> zaehlt)
  {
    BigDecimal s = BigDecimal.ZERO;
    for (Teil t : teile(tag))
    {
      if (zaehlt == null || zaehlt.test(t))
        s = s.add(t.wert);
    }
    return s;
  }

  /**
   * Nimmt die Aufteilung eines Tages aus einer anderen Aufteilung ueber; was fuer den Tag schon da war, wird ersetzt.
   * @param quelle die andere Aufteilung.
   * @param tag der Tag.
   */
  public void uebernimm(Aufteilung quelle, Date tag)
  {
    if (!quelle.hat(tag))
      return;
    this.tage.put(lokal(tag), new java.util.LinkedHashMap<String, Teil>());
    for (Teil t : quelle.teile(tag))
      add(tag, t.schluessel, t.klasse, t.wert, t.menge);
    leererTag(tag);
  }

  /**
   * Nimmt die Aufteilung der Tage einer anderen Aufteilung ueber.
   * @param quelle die andere Aufteilung.
   */
  public void uebernimmAlle(Aufteilung quelle)
  {
    for (Map.Entry<LocalDate, Map<String, Teil>> e : quelle.tage.entrySet())
    {
      Date tag = Date.from(e.getKey().atStartOfDay(ZoneId.systemDefault()).toInstant());
      uebernimm(quelle, tag);
    }
  }

  /**
   * Entfernt die Aufteilung eines Tages.
   * @param tag der Tag.
   */
  public void entferne(Date tag)
  {
    if (tag != null)
      this.tage.remove(lokal(tag));
  }
}
