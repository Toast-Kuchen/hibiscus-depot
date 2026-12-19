package hibiscus.depot.model;

import java.math.BigDecimal;

/**
 * Der Bestand einer Position fuer die Anzeige, mit dem Kontraktfaktor einer Option: "-1 Kontrakt" sind bei Faktor 100 "-100 Stueck".
 * Vergleichbar nach dem Bestand (damit die Tabelle nach der Spalte sortieren kann); die Anzeige macht die Oberflaeche.
 */
public final class BestandAnzeige implements Comparable<BestandAnzeige>
{
  private final BigDecimal stueck;
  private final BigDecimal faktor;

  /**
   * @param stueck der Bestand wie gespeichert (bei Optionen Kontrakte).
   * @param faktor der Kontraktfaktor, 1 wenn keiner.
   */
  public BestandAnzeige(BigDecimal stueck, BigDecimal faktor)
  {
    this.stueck = stueck;
    this.faktor = faktor != null && faktor.signum() > 0 ? faktor : BigDecimal.ONE;
  }

  public BigDecimal getStueck()
  {
    return this.stueck;
  }

  public BigDecimal getFaktor()
  {
    return this.faktor;
  }

  /** @return true, wenn der Bestand in Kontrakten mit einem Faktor ungleich 1 steht. */
  public boolean hatFaktor()
  {
    return this.faktor.compareTo(BigDecimal.ONE) != 0;
  }

  /** @return die Stueckzahl: Bestand mal Faktor. */
  public BigDecimal getGesamt()
  {
    return this.stueck.multiply(this.faktor);
  }

  public int compareTo(BestandAnzeige o)
  {
    return getGesamt().compareTo(o.getGesamt());
  }

  public boolean equals(Object o)
  {
    return o instanceof BestandAnzeige && compareTo((BestandAnzeige) o) == 0 && this.stueck.compareTo(((BestandAnzeige) o).stueck) == 0;
  }

  public int hashCode()
  {
    return getGesamt().stripTrailingZeros().hashCode();
  }

  public String toString()
  {
    return this.stueck.toPlainString() + (hatFaktor() ? " x " + this.faktor.toPlainString() : "");
  }
}
