package hibiscus.depot.konto;

import java.time.LocalDate;

/**
 * Was in einem Offline-Konto von Hibiscus steht: Bezeichnung, Nummern, Saldo und die Umsaetze nach Anzahl und Zeitraum. Reine Daten, damit
 * die Pruefung gegen die PDF-Auszuege ohne Hibiscus getestet werden kann.
 */
public final class KontoInhalt
{
  private final String id;
  private final String name;
  private final String kontonummer;
  private final String iban;
  private final String art;
  private final Long saldoCent;
  private final long anzahl;
  private final LocalDate erster;
  private final LocalDate letzter;
  private final boolean offline;

  /**
   * @param id die Nummer des Kontos in Hibiscus.
   * @param name die Bezeichnung.
   * @param kontonummer die Kontonummer oder null.
   * @param iban die IBAN oder null (ein Offline-Konto fuer den Import soll keine haben).
   * @param art die Kontoart oder null.
   * @param saldoCent der Saldo in Cent oder null.
   * @param anzahl die Zahl der Umsaetze im Konto.
   * @param erster der Tag des aeltesten Umsatzes oder null.
   * @param letzter der Tag des juengsten Umsatzes oder null.
   */
  public KontoInhalt(String id, String name, String kontonummer, String iban, String art, Long saldoCent, long anzahl, LocalDate erster,
      LocalDate letzter)
  {
    this(id, name, kontonummer, iban, art, saldoCent, anzahl, erster, letzter, true);
  }

  /**
   * Wie oben, mit der Angabe, ob es ein Offline-Konto ist. Der Reiter "Konten" sucht auch unter den Online-Konten, damit er fuer eine Bank,
   * bei der es schon ein Online-Konto gibt, kein zweites Konto anbietet.
   *
   * @param offline true bei einem Offline-Konto, false bei einem Online-Konto.
   */
  public KontoInhalt(String id, String name, String kontonummer, String iban, String art, Long saldoCent, long anzahl, LocalDate erster,
      LocalDate letzter, boolean offline)
  {
    this.id = id;
    this.name = name;
    this.kontonummer = kontonummer;
    this.iban = iban;
    this.art = art;
    this.saldoCent = saldoCent;
    this.anzahl = anzahl;
    this.erster = erster;
    this.letzter = letzter;
    this.offline = offline;
  }

  public String getId()
  {
    return this.id;
  }

  public String getName()
  {
    return this.name;
  }

  public String getKontonummer()
  {
    return this.kontonummer;
  }

  public String getIban()
  {
    return this.iban;
  }

  public String getArt()
  {
    return this.art;
  }

  public Long getSaldoCent()
  {
    return this.saldoCent;
  }

  public long getAnzahl()
  {
    return this.anzahl;
  }

  public LocalDate getErster()
  {
    return this.erster;
  }

  public LocalDate getLetzter()
  {
    return this.letzter;
  }

  /** @return true bei einem Offline-Konto, false bei einem Online-Konto. */
  public boolean isOffline()
  {
    return this.offline;
  }
}
