package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kurs und Wert eines Papiers in seiner Handelswaehrung und in Euro, fuer die Anzeige (zwei Spalten: Euro und Original).
 * <p>
 * Gespeichert sind der Kurs in der Handelswaehrung ({@link Position#getKurs()}, Einheit in {@link Position#getKursEinheit()}) und
 * der Wert in Euro ({@link Position#getWert()}). Der Wert in der Handelswaehrung und der Wechselkurs stehen im Hinweistext
 * ({@link Position#getKursArt()}), den der Import von Interactive Brokers schreibt, zum Beispiel
 * "IBKR-Berichtspreis, 5318.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.92916 EUR)". Dieser Text wird hier gelesen; das gilt
 * damit auch fuer aeltere gespeicherte Staende. Was nicht zusammenpasst (Waehrungen, Wert mal Wechselkurs ungleich Wert in Euro),
 * bleibt leer, es wird nichts geschaetzt. Kurs in Euro ist Kurs mal Wechselkurs (je Stueck, bei Optionen je Aktie, nicht je Kontrakt).
 * Reine Rechnung ohne Oberflaeche.
 */
public final class Umrechnung
{
  /** Die Waehrung, in die Werte umgerechnet werden. */
  public final static String EURO = "EUR";

  /** Die Angabe, die der IBKR-Import in den Hinweistext schreibt (siehe FlexLeser). */
  private final static Pattern HINWEIS = Pattern.compile("(-?\\d+(?:\\.\\d+)?) ([A-Z]{3}) zum IBKR-Kurs vom Berichtstag \\(1 ([A-Z]{3}) = (\\d+(?:\\.\\d+)?) ([A-Z]{3})\\)");
  private final static Pattern WAEHRUNG = Pattern.compile("[A-Z]{3}");

  private final String waehrung;
  private final BigDecimal kurs;
  private final BigDecimal kursEuro;
  private final BigDecimal wert;
  private final BigDecimal fx;

  private Umrechnung(String waehrung, BigDecimal kurs, BigDecimal kursEuro, BigDecimal wert, BigDecimal fx)
  {
    this.waehrung = waehrung;
    this.kurs = kurs;
    this.kursEuro = kursEuro;
    this.wert = wert;
    this.fx = fx;
  }

  /** @return der Wechselkurs des Berichtstags (1 Einheit der Handelswaehrung in Euro); 1 bei Euro-Papieren; null, wenn er nicht bekannt ist. */
  public BigDecimal getWechselkurs()
  {
    return this.fx;
  }

  /** @return die Handelswaehrung des Kurses, zum Beispiel "USD" (bei Euro-Papieren "EUR"). */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  /** @return true, wenn die Handelswaehrung nicht der Euro ist. */
  public boolean istFremd()
  {
    return !EURO.equals(this.waehrung);
  }

  /** @return der Kurs je Stueck in der Handelswaehrung. */
  public BigDecimal getKurs()
  {
    return this.kurs;
  }

  /** @return der Kurs je Stueck in Euro (Kurs mal Wechselkurs); null, wenn der Wechselkurs nicht bekannt ist. */
  public BigDecimal getKursEuro()
  {
    return this.kursEuro;
  }

  /** @return der Wert der Position in der Handelswaehrung; null, wenn er nicht bekannt ist. */
  public BigDecimal getWert()
  {
    return this.wert;
  }

  /**
   * Liest Kurs und Wert in der Handelswaehrung aus einer Position.
   * @param p die Position.
   * @return die Angaben; null, wenn die Position keinen Kurs in einer Waehrung hat (kein Kurs, Kurs in Prozent bei Anleihen).
   */
  public static Umrechnung von(Position p)
  {
    if (p == null || p.getKurs() == null || p.getKursEinheit() == null)
      return null;
    String einheit = p.getKursEinheit().trim().toUpperCase();
    if (!WAEHRUNG.matcher(einheit).matches())
      return null;
    if (EURO.equals(einheit))
      return new Umrechnung(EURO, p.getKurs(), p.getKurs(), EURO.equals(p.getWertWaehrung()) ? p.getWert() : null, BigDecimal.ONE);

    // Fremdwaehrung: Wert und Wechselkurs stehen im Hinweistext.
    if (p.getKursArt() != null)
    {
      Matcher m = HINWEIS.matcher(p.getKursArt());
      if (m.find() && m.group(2).equals(einheit) && m.group(3).equals(einheit) && m.group(5).equals(p.getWertWaehrung()) && EURO.equals(m.group(5))
          && p.getWert() != null)
      {
        BigDecimal wertFremd = new BigDecimal(m.group(1));
        BigDecimal fx = new BigDecimal(m.group(4));
        if (fx.signum() > 0 && passt(wertFremd.multiply(fx), p.getWert()))
          return new Umrechnung(einheit, p.getKurs(), p.getKurs().multiply(fx).setScale(6, RoundingMode.HALF_UP), wertFremd, fx);
      }
    }
    return new Umrechnung(einheit, p.getKurs(), null, null, null);
  }

  /** Wert mal Wechselkurs muss den Wert in Euro treffen (der Wert in der Waehrung ist auf Cent gerundet). */
  private static boolean passt(BigDecimal gerechnet, BigDecimal wert)
  {
    BigDecimal toleranz = wert.abs().multiply(new BigDecimal("0.001")).add(new BigDecimal("0.05"));
    return gerechnet.subtract(wert).abs().compareTo(toleranz) <= 0;
  }

  /**
   * Fasst die Angaben eines Papiers aus mehreren Depots zusammen: Kurs und Waehrung vom Depot mit dem juengsten Kurs, der Wert
   * ist die Summe, sobald er in allen Depots bekannt ist.
   * @param teile die Positionen des Papiers in den Depots.
   * @return die Angaben; null, wenn keine Position einen Kurs in einer Waehrung hat oder die Waehrungen nicht gleich sind.
   */
  public static Umrechnung zusammen(List<Position> teile)
  {
    List<Umrechnung> liste = new ArrayList<Umrechnung>();
    Umrechnung neueste = null;
    Date neuesteZeit = null;
    boolean alleMit = true;
    for (Position p : teile)
    {
      Umrechnung u = von(p);
      if (u == null)
      {
        alleMit = false;
        continue;
      }
      if (neueste != null && !neueste.waehrung.equals(u.waehrung))
        return null;
      liste.add(u);
      Date z = p.getKursZeit();
      if (neueste == null || (z != null && (neuesteZeit == null || z.after(neuesteZeit))))
      {
        neueste = u;
        neuesteZeit = z;
      }
    }
    if (neueste == null)
      return null;
    BigDecimal summe = BigDecimal.ZERO;
    boolean wertDa = alleMit;
    for (Umrechnung u : liste)
    {
      if (u.wert == null)
        wertDa = false;
      else
        summe = summe.add(u.wert);
    }
    return new Umrechnung(neueste.waehrung, neueste.kurs, neueste.kursEuro, wertDa ? summe : null, neueste.fx);
  }

  /**
   * @param teile die Positionen eines Papiers.
   * @return der juengste Kurszeitpunkt unter den Positionen mit Kurs; null, wenn keine einen hat.
   */
  public static Date juengsteKursZeit(List<Position> teile)
  {
    Date z = null;
    for (Position p : teile)
    {
      if (p.getKurs() != null && p.getKursZeit() != null && (z == null || p.getKursZeit().after(z)))
        z = p.getKursZeit();
    }
    return z;
  }
}
