package hibiscus.depot.model;

import java.math.BigDecimal;

/**
 * Eine Zahl mit ihrer Waehrung, zum Beispiel 104,50 USD, fuer die Spalten in Original. Vergleichbar nach der Zahl (damit die
 * Tabelle nach der Spalte sortieren kann); die Anzeige macht die Oberflaeche.
 */
public final class WaehrungsBetrag implements Comparable<WaehrungsBetrag>
{
  private final BigDecimal zahl;
  private final String waehrung;

  /**
   * @param zahl die Zahl.
   * @param waehrung die Waehrung, zum Beispiel "USD".
   */
  public WaehrungsBetrag(BigDecimal zahl, String waehrung)
  {
    this.zahl = zahl;
    this.waehrung = waehrung;
  }

  public BigDecimal getZahl()
  {
    return this.zahl;
  }

  public String getWaehrung()
  {
    return this.waehrung;
  }

  public int compareTo(WaehrungsBetrag o)
  {
    return this.zahl.compareTo(o.zahl);
  }

  public boolean equals(Object o)
  {
    return o instanceof WaehrungsBetrag && this.zahl.compareTo(((WaehrungsBetrag) o).zahl) == 0 && this.waehrung.equals(((WaehrungsBetrag) o).waehrung);
  }

  public int hashCode()
  {
    return this.zahl.stripTrailingZeros().hashCode() * 31 + this.waehrung.hashCode();
  }

  public String toString()
  {
    return this.zahl.toPlainString() + " " + this.waehrung;
  }
}
