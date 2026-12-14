package hibiscus.depot.konto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ein easybank-Kontoauszug (Kreditkarte) eines Abrechnungszeitraums: Kopfdaten, Buchungen und die Kontrollen. Betr\u00e4ge in Cent.
 * Ein Auszug gilt als vollstaendig gelesen, wenn Alter Saldo plus alle Buchungen den Neuen Saldo ergeben und der offene
 * Verfuegungsrahmen zu Kreditrahmen und Saldo passt.
 */
public final class Auszug
{
  private final LocalDate von;
  private final LocalDate bis;
  private final LocalDate erstellt;
  private final String kontonummer;
  private final String blz;
  private final String inhaber;
  private final long alterSaldoCent;
  private final long neuerSaldoCent;
  private final Long kreditrahmenCent;
  private final Long verfuegungsrahmenCent;
  private final List<Buchung> buchungen;
  private final List<String> hinweise;
  private final List<String> pruefHinweise;

  Auszug(LocalDate von, LocalDate bis, LocalDate erstellt, String kontonummer, String blz, String inhaber, long alterSaldoCent,
      long neuerSaldoCent, Long kreditrahmenCent, Long verfuegungsrahmenCent, List<Buchung> buchungen, List<String> hinweise)
  {
    this.blz = blz;
    this.inhaber = inhaber;
    this.von = von;
    this.bis = bis;
    this.erstellt = erstellt;
    this.kontonummer = kontonummer;
    this.alterSaldoCent = alterSaldoCent;
    this.neuerSaldoCent = neuerSaldoCent;
    this.kreditrahmenCent = kreditrahmenCent;
    this.verfuegungsrahmenCent = verfuegungsrahmenCent;
    this.buchungen = Collections.unmodifiableList(new ArrayList<Buchung>(buchungen));
    this.hinweise = Collections.unmodifiableList(new ArrayList<String>(hinweise));
    this.pruefHinweise = Collections.unmodifiableList(pruefen());
  }

  private List<String> pruefen()
  {
    List<String> r = new ArrayList<String>();
    long summe = getSummeCent();
    if (this.alterSaldoCent + summe != this.neuerSaldoCent)
      r.add("Die Kontrollsumme stimmt nicht: Alter Saldo " + Geld.text(this.alterSaldoCent) + " plus Buchungen " + Geld.text(summe)
          + " ergibt " + Geld.text(this.alterSaldoCent + summe) + ", der Auszug nennt aber " + Geld.text(this.neuerSaldoCent)
          + " als Neuen Saldo. Es fehlt oder ueberzaehlt eine Buchung.");
    if (this.kreditrahmenCent != null && this.verfuegungsrahmenCent != null
        && this.kreditrahmenCent.longValue() + this.neuerSaldoCent != this.verfuegungsrahmenCent.longValue())
      r.add("Der offene Verfuegungsrahmen " + Geld.text(this.verfuegungsrahmenCent.longValue()) + " passt nicht zu Kreditrahmen "
          + Geld.text(this.kreditrahmenCent.longValue()) + " plus Neuem Saldo " + Geld.text(this.neuerSaldoCent) + ".");
    return r;
  }

  public LocalDate getVon()
  {
    return this.von;
  }

  public LocalDate getBis()
  {
    return this.bis;
  }

  /** @return das Datum des Auszugs ("vom 11. Oktober 2026") oder, wenn es fehlt, das Ende des Zeitraums. */
  public LocalDate getErstellt()
  {
    return this.erstellt;
  }

  public String getKontonummer()
  {
    return this.kontonummer;
  }

  /** @return die Bankleitzahl, abgeleitet aus der deutschen IBAN im Kopf (nur zum Anlegen des Offline-Kontos), oder null. */
  public String getBlz()
  {
    return this.blz;
  }

  /** @return der Name des Karteninhabers aus der Zeile "Hauptkarte/n, Name" oder null. */
  public String getInhaber()
  {
    return this.inhaber;
  }

  public long getAlterSaldoCent()
  {
    return this.alterSaldoCent;
  }

  public long getNeuerSaldoCent()
  {
    return this.neuerSaldoCent;
  }

  public Long getKreditrahmenCent()
  {
    return this.kreditrahmenCent;
  }

  public Long getVerfuegungsrahmenCent()
  {
    return this.verfuegungsrahmenCent;
  }

  public List<Buchung> getBuchungen()
  {
    return this.buchungen;
  }

  /** @return Zeilen im Buchungsbereich, die der Leser nicht kannte (leer, wenn alles erkannt wurde). */
  public List<String> getHinweise()
  {
    return this.hinweise;
  }

  /** @return die Summe aller Buchungen in Cent. */
  public long getSummeCent()
  {
    long s = 0;
    for (Buchung b : this.buchungen)
      s += b.getBetragCent();
    return s;
  }

  /** @return die Meldungen der Kontrollen; leer, wenn alles stimmt. */
  public List<String> getPruefHinweise()
  {
    return this.pruefHinweise;
  }

  /** @return true, wenn alle Kontrollen bestanden sind; nur dann wird geschrieben. */
  public boolean isGeprueft()
  {
    return this.pruefHinweise.isEmpty();
  }
}
