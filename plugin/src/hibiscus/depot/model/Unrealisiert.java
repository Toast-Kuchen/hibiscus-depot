package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Der nicht realisierte Gewinn oder Verlust einer offenen Position (Interactive Brokers) fuer die Anzeige, in der Handelswaehrung
 * und in Euro, dazu in Prozent. Reine Rechnung ohne Oberflaeche.
 * <p>
 * Gerechnet wird vorzeichenfrei, damit gekaufte und verkaufte Positionen (Stillhalter) mit derselben Regel gehen:
 * <ul>
 * <li>Basis ist der Betrag von Bestand mal Einstandskurs (bei einer verkauften Option die erhaltene Praemie, Einstandskurs je
 * Kontrakt, siehe FlexLeser).</li>
 * <li>Gekauft (Bestand groesser 0): Gewinn = Wert minus Basis.</li>
 * <li>Verkauft (Bestand kleiner 0): Gewinn = Basis minus Betrag des Wertes, also erhaltene Praemie minus aktueller Rueckkaufwert.
 * Der Wert der Position bleibt dabei negativ (Verbindlichkeit), nur der Gewinn wird positiv gezeigt.</li>
 * <li>Prozent = Gewinn durch Basis mal 100, bei Verkauften also der Anteil der Praemie, den man behalten wuerde.</li>
 * </ul>
 * Es wird nichts geschaetzt: fehlt der Einstandskurs, passt seine Waehrung nicht zur Handelswaehrung des Kurses, ist der Wert in der
 * Handelswaehrung unbekannt, ist die Basis null oder widerspricht das Vorzeichen des Wertes dem Bestand, gibt es keine Angaben.
 * Gebuehren stecken im Einstandskurs des Berichts; die Zahlen koennen deshalb um Kleinigkeiten von denen der Bank abweichen.
 */
public final class Unrealisiert
{
  /** Der Kontraktfaktor, den der IBKR-Import in den Hinweistext schreibt (siehe FlexLeser), zum Beispiel "Faktor 100". */
  private final static Pattern FAKTOR = Pattern.compile("Faktor (\\d+(?:\\.\\d+)?)");

  private final boolean verkauft;
  private final String waehrung;
  private final BigDecimal basis;
  private final BigDecimal gewinn;
  private final BigDecimal gewinnEuro;
  private final BigDecimal prozent;

  private Unrealisiert(boolean verkauft, String waehrung, BigDecimal basis, BigDecimal gewinn, BigDecimal gewinnEuro, BigDecimal prozent)
  {
    this.verkauft = verkauft;
    this.waehrung = waehrung;
    this.basis = basis;
    this.gewinn = gewinn;
    this.gewinnEuro = gewinnEuro;
    this.prozent = prozent;
  }

  /** @return true bei einer verkauften Position (Bestand kleiner 0, Stillhalter). */
  public boolean istVerkauft()
  {
    return this.verkauft;
  }

  /** @return die Handelswaehrung, in der gerechnet ist, zum Beispiel "USD" (bei Euro-Papieren "EUR"). */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  /** @return der Einstand, bei einer verkauften Position die erhaltene Praemie; immer positiv, in der Handelswaehrung. */
  public BigDecimal getBasis()
  {
    return this.basis;
  }

  /** @return der Gewinn (positiv) oder Verlust (negativ) in der Handelswaehrung, zwei Nachkommastellen. */
  public BigDecimal getGewinn()
  {
    return this.gewinn;
  }

  /** @return der Gewinn in Euro (zum Wechselkurs des Berichtstags), zwei Nachkommastellen; null, wenn der Wechselkurs nicht bekannt ist. */
  public BigDecimal getGewinnEuro()
  {
    return this.gewinnEuro;
  }

  /** @return der Gewinn in Prozent der Basis, zwei Nachkommastellen. */
  public BigDecimal getProzent()
  {
    return this.prozent;
  }

  /**
   * @param p die Position.
   * @return der Kontraktfaktor aus dem Hinweistext des Imports ("Faktor 100"); 1, wenn keiner dasteht oder der Text nicht lesbar ist.
   */
  public static BigDecimal faktor(Position p)
  {
    BigDecimal f = faktorAngegeben(p);
    return f != null ? f : BigDecimal.ONE;
  }

  /**
   * @param p die Position.
   * @return der Kontraktfaktor aus dem Hinweistext des Imports ("Faktor 100"); null, wenn keiner dasteht (dann ist nicht bekannt, ob
   *         der Bericht ihn nicht nannte oder er 1 ist).
   */
  public static BigDecimal faktorAngegeben(Position p)
  {
    if (p == null || p.getKursArt() == null)
      return null;
    Matcher m = FAKTOR.matcher(p.getKursArt());
    if (!m.find())
      return null;
    BigDecimal f = new BigDecimal(m.group(1));
    return f.signum() > 0 ? f : null;
  }

  /**
   * Rechnet den nicht realisierten Gewinn einer Position.
   * @param p die Position.
   * @return die Angaben; null, wenn sie sich nicht sicher rechnen lassen (siehe Klassenbeschreibung).
   */
  public static Unrealisiert von(Position p)
  {
    if (p == null || p.getEinstandskurs() == null || p.getStueck() == null || p.getEinstandEinheit() == null)
      return null;
    if ("Nennwert".equalsIgnoreCase(p.getBestandsart()) || p.getStueck().signum() == 0)
      return null;
    Umrechnung u = Umrechnung.von(p);
    if (u == null || u.getWert() == null)
      return null;
    // Einstandskurs und Kurs muessen dieselbe Waehrung haben (zum Beispiel beide USD); "%" oder eine andere Waehrung: keine Angaben.
    if (!u.getWaehrung().equals(p.getEinstandEinheit().trim().toUpperCase()))
      return null;

    BigDecimal basis = p.getStueck().multiply(p.getEinstandskurs()).abs();
    if (basis.signum() == 0)
      return null;
    BigDecimal wert = u.getWert();
    boolean verkauft = p.getStueck().signum() < 0;
    BigDecimal gewinn;
    if (verkauft)
    {
      // Der Wert einer verkauften Position ist negativ (Rueckkaufwert); ein positiver Wert widerspricht dem Bestand.
      if (wert.signum() > 0)
        return null;
      gewinn = basis.subtract(wert.abs());
    }
    else
    {
      if (wert.signum() < 0)
        return null;
      gewinn = wert.subtract(basis);
    }
    BigDecimal prozent = gewinn.multiply(new BigDecimal(100)).divide(basis, 2, RoundingMode.HALF_UP);
    BigDecimal euro = u.getWechselkurs() != null ? gewinn.multiply(u.getWechselkurs()).setScale(2, RoundingMode.HALF_UP) : null;
    return new Unrealisiert(verkauft, u.getWaehrung(), basis.setScale(2, RoundingMode.HALF_UP), gewinn.setScale(2, RoundingMode.HALF_UP), euro,
        prozent);
  }
}
