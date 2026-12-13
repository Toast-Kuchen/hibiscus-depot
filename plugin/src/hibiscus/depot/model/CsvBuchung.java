package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Eine Zeile aus dem CSV-Export einer Bank (Trade Republic, Bitpanda), so weit das Plugin sie braucht: was sich am Bestand eines
 * Papiers und am Bargeld geaendert hat. Namen, Kontonummern und Verwendungszwecke von Gegenparteien werden nicht uebernommen.
 * Reines Datenobjekt; es entstehen keine Buchungen in Hibiscus.
 */
public class CsvBuchung
{
  /** Kennung der Zeile bei der Bank (zum Beispiel Spalte transaction_id); dient dazu, einen zweiten Import zu erkennen. */
  private String transaktion;
  /** Tag der Zeile laut Export. */
  private Date tag;
  /** Zeitpunkt wie im Export (ISO, sortierbar), Reihenfolge innerhalb eines Tages. */
  private String zeit;
  private String kategorie;
  private String art;
  private String klasse;
  private String name;
  /** Kuerzel laut Export: bei Aktien und Fonds die ISIN, bei Kryptowerten das Kuerzel (zum Beispiel AAA). */
  private String symbol;
  /** Schluessel des Papiers: ISIN, bei Kryptowerten der Code der Bank (XF...), sonst null. */
  private String schluessel;
  /** Aenderung des Bestands (positiv Zugang, negativ Abgang) oder null, wenn sich der Bestand nicht aendert. */
  private BigDecimal stueck;
  /** Kurs in Euro je Stueck oder null. */
  private BigDecimal kurs;
  /**
   * Einstandswert in Euro, wenn die Zeile den Bestand mehrt, ohne dass Geld fliesst und ohne dass ein verlaesslicher Kurs dabei steht
   * (zum Beispiel eine Belohnung: Wert beim Zufluss); sonst null.
   */
  private BigDecimal einstand;
  private BigDecimal betrag;
  private BigDecimal gebuehr;
  private BigDecimal steuer;

  public String getTransaktion()
  {
    return this.transaktion;
  }

  public void setTransaktion(String transaktion)
  {
    this.transaktion = transaktion;
  }

  public Date getTag()
  {
    return this.tag;
  }

  public void setTag(Date tag)
  {
    this.tag = tag;
  }

  public String getZeit()
  {
    return this.zeit;
  }

  public void setZeit(String zeit)
  {
    this.zeit = zeit;
  }

  /** @return die Kategorie laut Export (CASH, TRADING, DELIVERY). */
  public String getKategorie()
  {
    return this.kategorie;
  }

  public void setKategorie(String kategorie)
  {
    this.kategorie = kategorie;
  }

  /** @return die Art laut Export (BUY, SELL, DIVIDEND, TRANSFER_INBOUND, REWARD ...). */
  public String getArt()
  {
    return this.art;
  }

  public void setArt(String art)
  {
    this.art = art;
  }

  /** @return die Anlageklasse laut Export (STOCK, CRYPTO ...) oder leer. */
  public String getKlasse()
  {
    return this.klasse;
  }

  public void setKlasse(String klasse)
  {
    this.klasse = klasse;
  }

  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  public String getSymbol()
  {
    return this.symbol;
  }

  public void setSymbol(String symbol)
  {
    this.symbol = symbol;
  }

  /** @return ISIN oder Code der Bank, null wenn der Export keinen nennt (dann hilft das Kuerzel, siehe {@link CsvRechner}). */
  public String getSchluessel()
  {
    return this.schluessel;
  }

  public void setSchluessel(String schluessel)
  {
    this.schluessel = schluessel;
  }

  public BigDecimal getStueck()
  {
    return this.stueck;
  }

  public void setStueck(BigDecimal stueck)
  {
    this.stueck = stueck;
  }

  public BigDecimal getKurs()
  {
    return this.kurs;
  }

  public void setKurs(BigDecimal kurs)
  {
    this.kurs = kurs;
  }

  /** @return der Einstandswert in Euro oder null, siehe {@link #einstand}. */
  public BigDecimal getEinstand()
  {
    return this.einstand;
  }

  public void setEinstand(BigDecimal einstand)
  {
    this.einstand = einstand;
  }

  /** @return der Betrag der Zeile mit Vorzeichen (Kaeufe negativ, Zufluesse positiv); null, wenn der Export keinen nennt. */
  public BigDecimal getBetrag()
  {
    return this.betrag;
  }

  public void setBetrag(BigDecimal betrag)
  {
    this.betrag = betrag;
  }

  /** @return die Gebuehr mit Vorzeichen (negativ = bezahlt) oder null. */
  public BigDecimal getGebuehr()
  {
    return this.gebuehr;
  }

  public void setGebuehr(BigDecimal gebuehr)
  {
    this.gebuehr = gebuehr;
  }

  /** @return die Steuer mit Vorzeichen (negativ = abgezogen, positiv = erstattet) oder null. */
  public BigDecimal getSteuer()
  {
    return this.steuer;
  }

  public void setSteuer(BigDecimal steuer)
  {
    this.steuer = steuer;
  }

  /**
   * @return die Wirkung auf das Bargeld (Verrechnungskonto, Guthaben): Betrag plus Gebuehr plus Steuer (jeweils mit Vorzeichen).
   */
  public BigDecimal geldwirkung()
  {
    BigDecimal s = BigDecimal.ZERO;
    if (this.betrag != null)
      s = s.add(this.betrag);
    if (this.gebuehr != null)
      s = s.add(this.gebuehr);
    if (this.steuer != null)
      s = s.add(this.steuer);
    return s;
  }
}
