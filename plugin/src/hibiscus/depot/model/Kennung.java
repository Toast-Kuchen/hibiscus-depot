package hibiscus.depot.model;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Erkennt, was jemand in das Suchfeld der Analyse getippt hat: eine ISIN, eine WKN oder ein Symbol bzw. einen Namen. Reine Rechnung
 * ohne Netz und ohne Datenbank.
 *
 * ISIN: zwei Buchstaben, neun Buchstaben oder Ziffern, eine Pruefziffer. Die Pruefziffer wird nachgerechnet; eine ISIN mit falscher
 * Pruefziffer ist fast immer ein Tippfehler und wird deshalb nicht einfach gesucht.
 *
 * WKN: sechs Buchstaben oder Ziffern. Eine deutsche WKN ist der Kern einer deutschen ISIN (DE000 + WKN + Pruefziffer); daraus laesst
 * sich die ISIN berechnen. Fuer WKN auslaendischer Papiere stimmt das nicht, dort bleibt nur die Textsuche.
 */
public final class Kennung
{
  /** Was die Eingabe ist. */
  public enum Art
  {
    /** nichts eingegeben */
    LEER,
    /** eine gueltige ISIN */
    ISIN,
    /** sieht aus wie eine ISIN, die Pruefziffer stimmt aber nicht */
    ISIN_FALSCH,
    /** sechs Buchstaben oder Ziffern: WKN oder (selten) ein Symbol */
    WKN,
    /** alles andere: Symbol oder Name */
    TEXT
  }

  private final static Pattern ISIN_FORM = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");
  private final static Pattern WKN_FORM = Pattern.compile("[A-Z0-9]{6}");
  private final static int MAX_LAENGE = 60;

  private Kennung()
  {
  }

  /**
   * @param eingabe der getippte Text.
   * @return die Art; Leerzeichen am Rand und Gross-/Kleinschreibung spielen keine Rolle. Zu lange Eingaben gelten als LEER.
   */
  public static Art art(String eingabe)
  {
    String t = bereinige(eingabe);
    if (t.length() == 0 || t.length() > MAX_LAENGE)
      return Art.LEER;
    if (ISIN_FORM.matcher(t).matches())
      return isinGueltig(t) ? Art.ISIN : Art.ISIN_FALSCH;
    if (WKN_FORM.matcher(t).matches())
      return Art.WKN;
    return Art.TEXT;
  }

  /**
   * @param eingabe der getippte Text.
   * @return der Text ohne Rand-Leerzeichen; ISIN und WKN in Grossbuchstaben (sonst unveraendert).
   */
  public static String bereinige(String eingabe)
  {
    if (eingabe == null)
      return "";
    String t = eingabe.trim();
    String gross = t.toUpperCase(Locale.ROOT);
    if (ISIN_FORM.matcher(gross).matches() || WKN_FORM.matcher(gross).matches())
      return gross;
    return t;
  }

  /**
   * @param isin zwoelf Zeichen.
   * @return true, wenn die Form stimmt und die Pruefziffer (Luhn ueber die in Zahlen umgesetzten Zeichen) passt.
   */
  public static boolean isinGueltig(String isin)
  {
    if (isin == null || !ISIN_FORM.matcher(isin).matches())
      return false;
    return pruefziffer(isin.substring(0, 11)) == isin.charAt(11) - '0';
  }

  /**
   * @param wkn eine WKN (sechs Buchstaben oder Ziffern).
   * @return die deutsche ISIN DE000 + WKN + Pruefziffer; null, wenn es keine WKN ist.
   */
  public static String wknZuIsin(String wkn)
  {
    if (wkn == null)
      return null;
    String w = wkn.trim().toUpperCase(Locale.ROOT);
    if (!WKN_FORM.matcher(w).matches())
      return null;
    String rumpf = "DE000" + w;
    return rumpf + pruefziffer(rumpf);
  }

  /**
   * Pruefziffer nach ISO 6166: Buchstaben werden zu Zahlen von 10 (A) bis 35 (Z), aus allem entsteht eine Ziffernfolge; von rechts
   * wird jede zweite Ziffer verdoppelt (die rechteste zuerst, weil die Pruefziffer noch folgt), Quersummen addiert.
   * @param rumpf die ersten elf Zeichen der ISIN.
   * @return die Pruefziffer 0 bis 9.
   */
  static int pruefziffer(String rumpf)
  {
    StringBuilder ziffern = new StringBuilder();
    for (int i = 0; i < rumpf.length(); ++i)
    {
      char c = rumpf.charAt(i);
      if (c >= '0' && c <= '9')
        ziffern.append(c);
      else
        ziffern.append(c - 'A' + 10);
    }
    int summe = 0;
    boolean verdoppeln = true;
    for (int i = ziffern.length() - 1; i >= 0; --i)
    {
      int z = ziffern.charAt(i) - '0';
      if (verdoppeln)
      {
        z *= 2;
        if (z > 9)
          z -= 9;
      }
      summe += z;
      verdoppeln = !verdoppeln;
    }
    return (10 - summe % 10) % 10;
  }
}
