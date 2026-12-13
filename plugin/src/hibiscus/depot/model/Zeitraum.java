package hibiscus.depot.model;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/**
 * Die Zeitraeume, die im Kursdiagramm waehlbar sind. Der Zeitraum endet am letzten vorhandenen Kurs, nicht heute:
 * So zeigt auch ein verkauftes Papier seinen letzten Monat.
 */
public enum Zeitraum
{
  MONAT("1 Monat", 1),
  QUARTAL("3 Monate", 3),
  HALBJAHR("6 Monate", 6),
  JAHR("1 Jahr", 12),
  ALLES("Alles", 0);

  private final String text;
  private final int monate;

  private Zeitraum(String text, int monate)
  {
    this.text = text;
    this.monate = monate;
  }

  /**
   * @param ende der letzte Tag des Zeitraums.
   * @return der erste Tag des Zeitraums, oder null bei {@link #ALLES} (kein Anfang).
   */
  public Date von(Date ende)
  {
    if (this.monate == 0 || ende == null)
      return null;
    LocalDate e = ende.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    return Date.from(e.minusMonths(this.monate).atStartOfDay(ZoneId.systemDefault()).toInstant());
  }

  /** @return die Beschriftung in der Auswahl. */
  public String getText()
  {
    return this.text;
  }

  /**
   * @see java.lang.Enum#toString()
   */
  public String toString()
  {
    return this.text;
  }
}
