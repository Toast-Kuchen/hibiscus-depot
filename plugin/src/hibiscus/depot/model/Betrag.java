package hibiscus.depot.model;

import java.math.BigDecimal;

/**
 * Liest einen Betrag, den ein Mensch eingetippt hat: "94.780,83", "94780,83", "94 780,83 EUR", "94780.83".
 */
public class Betrag
{
  private Betrag()
  {
  }

  /**
   * @param text die Eingabe.
   * @return der Betrag oder null, wenn der Text leer oder keine Zahl ist.
   */
  public static BigDecimal lese(String text)
  {
    if (text == null)
      return null;
    String t = text.trim();
    t = t.replace("\u20ac", "").replace("EUR", "").replace("eur", "").replace("\u00a0", "").replace(" ", "").trim();
    if (t.length() == 0)
      return null;
    boolean minus = false;
    if (t.startsWith("-"))
    {
      minus = true;
      t = t.substring(1);
    }
    else if (t.startsWith("+"))
      t = t.substring(1);
    if (t.length() == 0 || !t.matches("[0-9.,']+"))
      return null;
    t = t.replace("'", "");

    int punkt = t.lastIndexOf('.');
    int komma = t.lastIndexOf(',');
    String zahl;
    if (punkt >= 0 && komma >= 0)
    {
      // das letzte Zeichen von beiden ist das Dezimalzeichen
      char dez = komma > punkt ? ',' : '.';
      char tau = dez == ',' ? '.' : ',';
      if (t.indexOf(dez) != t.lastIndexOf(dez))
        return null;
      zahl = t.replace(String.valueOf(tau), "").replace(dez, '.');
    }
    else if (komma >= 0)
    {
      if (t.indexOf(',') != komma)
        return null; // mehrere Kommas
      zahl = t.replace(',', '.');
    }
    else if (punkt >= 0)
    {
      if (t.matches("[0-9]{1,3}(\\.[0-9]{3})+"))
        zahl = t.replace(".", ""); // Tausenderpunkte, zum Beispiel 94.780
      else if (t.indexOf('.') == punkt)
        zahl = t;
      else
        return null;
    }
    else
      zahl = t;
    try
    {
      BigDecimal b = new BigDecimal(zahl);
      return minus ? b.negate() : b;
    }
    catch (NumberFormatException e)
    {
      return null;
    }
  }
}
