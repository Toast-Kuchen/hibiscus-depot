package hibiscus.depot.konto;

import java.math.BigDecimal;

/**
 * Hilfen fuer Geldbetraege in Cent: Lesen der deutschen Schreibweise ("1.234,56", Vorzeichen hinten wie im Auszug) und Ausgabe.
 */
public final class Geld
{
  private Geld()
  {
  }

  /**
   * @param zahl Betrag in deutscher Schreibweise ohne Vorzeichen, zum Beispiel "1.234,56"
   * @param vorzeichen "+" oder "-"; null oder leer zaehlt als plus
   * @return der Betrag in Cent mit Vorzeichen
   * @throws NumberFormatException wenn der Text kein Betrag mit zwei Nachkommastellen ist
   */
  public static long cent(String zahl, String vorzeichen)
  {
    String z = zahl.trim();
    if (!z.matches("\\d{1,3}(\\.\\d{3})*,\\d\\d|\\d+,\\d\\d"))
      throw new NumberFormatException("Kein Betrag: " + zahl);
    long c = new BigDecimal(z.replace(".", "").replace(',', '.')).movePointRight(2).longValueExact();
    return "-".equals(vorzeichen == null ? "" : vorzeichen.trim()) ? -c : c;
  }

  /** @return der Betrag in Euro als Zahl mit zwei Nachkommastellen. */
  public static BigDecimal euro(long cent)
  {
    return BigDecimal.valueOf(cent, 2);
  }

  /** @return der Betrag fuer die Anzeige, zum Beispiel "-1.234,56 EUR". */
  public static String text(long cent)
  {
    return zahl(cent) + " EUR";
  }

  /** @return der Betrag ohne Waehrung, zum Beispiel "-1.234,56". */
  public static String zahl(long cent)
  {
    return new java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.GERMANY)).format(euro(cent));
  }
}
