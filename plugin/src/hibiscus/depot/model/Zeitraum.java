package hibiscus.depot.model;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/**
 * Die Zeitraeume, die in den Diagrammen waehlbar sind ("Seit Jahresbeginn" beginnt am 1. Januar des Jahres des Endes). Der Zeitraum endet am letzten vorhandenen Kurs, nicht heute:
 * So zeigt auch ein verkauftes Papier seinen letzten Monat.
 */
public enum Zeitraum
{
  MONAT("1 Monat", "1M", 1),
  QUARTAL("3 Monate", "3M", 3),
  HALBJAHR("6 Monate", "6M", 6),
  JAHRESBEGINN("Seit Jahresbeginn", "YTD", -1),
  JAHR("1 Jahr", "1J", 12),
  FUENF_JAHRE("5 Jahre", "5J", 60),
  ALLES("Alles", "Max", 0);

  private final String text;
  private final String kurz;
  private final int monate;

  private Zeitraum(String text, String kurz, int monate)
  {
    this.text = text;
    this.kurz = kurz;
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
    if (this.monate < 0)
      return Date.from(e.withDayOfYear(1).atStartOfDay(ZoneId.systemDefault()).toInstant());
    return Date.from(e.minusMonths(this.monate).atStartOfDay(ZoneId.systemDefault()).toInstant());
  }

  /** @return die Beschriftung in der Auswahl. */
  public String getText()
  {
    return this.text;
  }

  /** @return die kurze Beschriftung fuer die Knoepfe (1M, 3M, 6M, YTD, 1J, 5J, Max). */
  public String getKurz()
  {
    return this.kurz;
  }

  /**
   * @see java.lang.Enum#toString()
   */
  public String toString()
  {
    return this.text;
  }
}
