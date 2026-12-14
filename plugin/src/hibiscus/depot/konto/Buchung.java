package hibiscus.depot.konto;

import java.time.LocalDate;

/**
 * Eine Buchung aus einem easybank-Kontoauszug (Kreditkarte). Betraege stehen in Cent (negativ = Belastung). Unveraenderlich bis auf die
 * Zusatzangaben, die der Leser aus den Folgezeilen nachtraegt.
 */
public final class Buchung
{
  /** Die Gruppe im Auszug: Umsatz mit der Karte oder "Sonstige Umsaetze" (zum Beispiel die Aufladung vom Girokonto). */
  public enum Gruppe
  {
    KARTE, SONSTIGE
  }

  private final LocalDate beleg;
  private final LocalDate valuta;
  private final String beschreibung;
  private final String karte;
  private final String land;
  private final long betragCent;
  private final Gruppe gruppe;
  private final int nummer;
  private String originalWaehrung;
  private Long originalCent;
  private String kurs;
  private String zusatz;

  /**
   * @param beleg Tag der Zahlung (Belegdatum)
   * @param valuta Buchungs- und Valutadatum der Bank
   * @param beschreibung Haendler mit Ort und Land, Leerzeichen zusammengefasst
   * @param karte Kartennetzwerk ("Visa") oder null
   * @param land zweistelliger Laendercode am Ende der Beschreibung oder null
   * @param betragCent Betrag in Cent, Belastung negativ
   * @param gruppe Gruppe im Auszug
   * @param nummer laufende Nummer im Auszug (ab 1)
   */
  public Buchung(LocalDate beleg, LocalDate valuta, String beschreibung, String karte, String land, long betragCent, Gruppe gruppe, int nummer)
  {
    this.beleg = beleg;
    this.valuta = valuta;
    this.beschreibung = beschreibung;
    this.karte = karte;
    this.land = land;
    this.betragCent = betragCent;
    this.gruppe = gruppe;
    this.nummer = nummer;
  }

  public LocalDate getBeleg()
  {
    return this.beleg;
  }

  public LocalDate getValuta()
  {
    return this.valuta;
  }

  public String getBeschreibung()
  {
    return this.beschreibung;
  }

  public String getKarte()
  {
    return this.karte;
  }

  public String getLand()
  {
    return this.land;
  }

  public long getBetragCent()
  {
    return this.betragCent;
  }

  public Gruppe getGruppe()
  {
    return this.gruppe;
  }

  /** @return die laufende Nummer im Auszug (ab 1); haelt zwei gleiche Buchungen eines Tages auseinander. */
  public int getNummer()
  {
    return this.nummer;
  }

  /** @return die Fremdwaehrung ("CHF") oder null. */
  public String getOriginalWaehrung()
  {
    return this.originalWaehrung;
  }

  /** @return der Originalbetrag in Cent der Fremdwaehrung (Vorzeichen wie im Auszug, meist positiv) oder null. */
  public Long getOriginalCent()
  {
    return this.originalCent;
  }

  /** @return der Wechselkurs als Text, so wie im Auszug ("0,938"), oder null. */
  public String getKurs()
  {
    return this.kurs;
  }

  /** @return eine Zusatzzeile wie "Gutschrift Ueberweisung" oder null. */
  public String getZusatz()
  {
    return this.zusatz;
  }

  void setOriginal(String waehrung, long cent)
  {
    this.originalWaehrung = waehrung;
    this.originalCent = Long.valueOf(cent);
  }

  void setKurs(String kurs)
  {
    this.kurs = kurs;
  }

  void setZusatz(String zusatz)
  {
    this.zusatz = zusatz;
  }

  /** @return true, wenn der Betrag in einer anderen Waehrung als Euro angefallen ist. */
  public boolean isFremdwaehrung()
  {
    return this.originalWaehrung != null && !"EUR".equals(this.originalWaehrung);
  }

  /** @return true bei einer Gutschrift (Plus), also Erstattung oder Aufladung. */
  public boolean isGutschrift()
  {
    return this.betragCent > 0;
  }

  /** @return true, wenn es die Aufladung vom eigenen Girokonto sein kann: Gruppe "Sonstige Umsaetze" und Plus. */
  public boolean isAufladung()
  {
    return this.gruppe == Gruppe.SONSTIGE && this.betragCent > 0;
  }
}
