package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Eine Position (Wertpapier mit Bestand) in einem Depot.
 * Das ist das gemeinsame Modell fuer alle Quellen (FinTS-Abruf, Flex-Abruf von Interactive Brokers,
 * spaeter Import oder manuelle Eingabe). Reines Datenobjekt: Es wird nirgends gespeichert und
 * erzeugt keine Buchungen.
 */
public class Position
{
  private String isin;
  private String wkn;
  private String name;

  /** Bestand: Stueckzahl (oder Nennwert, siehe {@link #getBestandsart()}). */
  private BigDecimal stueck;
  private String bestandsart;

  /** Kurs je Einheit; die Einheit ist eine Waehrung oder "%" (Anleihen). */
  private BigDecimal kurs;
  private String kursEinheit;
  private Date kursZeit;
  /** Kurs je Stueck in Euro, wenn die Quelle ihn in Euro umgerechnet liefert (Interactive Brokers); wird nicht gespeichert. */
  private BigDecimal kursEuro;
  /** Fuer zusammengefasste Positionen von aussen gesetzt (nicht gespeichert); sonst rechnet {@link #getUmrechnung()} aus der Position selbst. */
  private Umrechnung umrechnung;
  private boolean umrechnungGesetzt = false;
  /** Herkunft des Kurses laut Quelle, z.B. "Marktpreis, B\u00f6rse XETR". */
  private String kursArt;

  /** Kurswert der Position (Stueck mal Kurs) laut Quelle. */
  private BigDecimal wert;
  private String wertWaehrung;

  /** Bezeichnung des Depots, aus dem die Position stammt (z.B. die Depotnummer). */
  private String depot;
  /** Stichtag der Aufstellung laut Quelle. */
  private Date stichtag;
  /** Woher die Zeile stammt (z.B. "FinTS"). */
  private String quelle;

  /** Anteil am Gesamtwert in Prozent; wird erst von {@link Auswertung} gesetzt, nicht von der Quelle. */
  private BigDecimal anteil;

  /** Einstandskurs (durchschnittlicher Kaufkurs) je Einheit laut Quelle; die Einheit ist eine Waehrung oder "%". */
  private BigDecimal einstandskurs;
  private String einstandEinheit;

  /**
   * Die Anlageklasse (Name aus {@link Anlageklasse#getName()}): vom Leser oder vom Rechner gesetzt, wenn die Quelle sie nennt; beim
   * Laden aus dem Speicher die endgueltige Klasse (siehe {@link Klassen}). null heisst: noch nicht bestimmt.
   */
  private String klasse;

  /** Einstandswert, Gewinn und Gewinn in Prozent; werden erst von {@link Auswertung} berechnet, nicht von der Quelle. */
  private BigDecimal einstandswert;
  private BigDecimal gewinn;
  private BigDecimal gewinnProzent;

  /**
   * @return true, wenn die Quelle einen Kurs geliefert hat.
   */
  public boolean hatKurs()
  {
    return this.kurs != null;
  }

  /** @return der Name der Anlageklasse oder null, wenn sie noch nicht bestimmt ist. */
  public String getKlasse()
  {
    return this.klasse;
  }

  public void setKlasse(String klasse)
  {
    this.klasse = klasse;
  }

  public String getIsin()
  {
    return this.isin;
  }

  public void setIsin(String isin)
  {
    this.isin = isin;
  }

  public String getWkn()
  {
    return this.wkn;
  }

  public void setWkn(String wkn)
  {
    this.wkn = wkn;
  }

  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  public BigDecimal getStueck()
  {
    return this.stueck;
  }

  public void setStueck(BigDecimal stueck)
  {
    this.stueck = stueck;
  }

  public String getBestandsart()
  {
    return this.bestandsart;
  }

  public void setBestandsart(String bestandsart)
  {
    this.bestandsart = bestandsart;
  }

  public BigDecimal getKurs()
  {
    return this.kurs;
  }

  public void setKurs(BigDecimal kurs)
  {
    this.kurs = kurs;
  }

  public String getKursEinheit()
  {
    return this.kursEinheit;
  }

  public void setKursEinheit(String kursEinheit)
  {
    this.kursEinheit = kursEinheit;
  }

  public Date getKursZeit()
  {
    return this.kursZeit;
  }

  public void setKursZeit(Date kursZeit)
  {
    this.kursZeit = kursZeit;
  }

  public String getKursArt()
  {
    return this.kursArt;
  }

  public void setKursArt(String kursArt)
  {
    this.kursArt = kursArt;
  }

  public BigDecimal getWert()
  {
    return this.wert;
  }

  public void setWert(BigDecimal wert)
  {
    this.wert = wert;
  }

  /** @return der Kurs je Stueck in Euro oder null; nur aus einem frischen Bericht, nicht aus der Datenbank. */
  public BigDecimal getKursEuro()
  {
    return this.kursEuro;
  }

  public void setKursEuro(BigDecimal kursEuro)
  {
    this.kursEuro = kursEuro;
  }

  /**
   * @return Kurs und Wert in der Handelswaehrung und in Euro fuer die Anzeige (siehe {@link Umrechnung}); null, wenn die Position keinen
   *         Kurs in einer Waehrung hat. Eine zusammengefasste Position (Papier ueber mehrere Depots) traegt die Angaben, die ihr
   *         {@link #setUmrechnung(Umrechnung)} gegeben hat.
   */
  public Umrechnung getUmrechnung()
  {
    return this.umrechnungGesetzt ? this.umrechnung : Umrechnung.von(this);
  }

  /** Legt die Angaben fest (fuer zusammengefasste Positionen, die keinen eigenen Kurs haben); null heisst: keine. */
  public void setUmrechnung(Umrechnung umrechnung)
  {
    this.umrechnung = umrechnung;
    this.umrechnungGesetzt = true;
  }

  /** @return der Kurs je Stueck in Euro (Kurs mal Wechselkurs) oder null. */
  public BigDecimal getKursInEuro()
  {
    Umrechnung u = getUmrechnung();
    return u != null ? u.getKursEuro() : null;
  }

  /**
   * @return der Kurs je Stueck so, wie er notiert ist, aber nur wenn das nicht Euro ist: in der Handelswaehrung bei Fremdwaehrung
   *         (zum Beispiel 104,50 USD) und in Prozent bei Anleihen (98,50 %); sonst null.
   */
  public WaehrungsBetrag getKursOriginal()
  {
    if (this.kurs != null && "%".equals(this.kursEinheit))
      return new WaehrungsBetrag(this.kurs, "%");
    Umrechnung u = getUmrechnung();
    return u != null && u.istFremd() && u.getKurs() != null ? new WaehrungsBetrag(u.getKurs(), u.getWaehrung()) : null;
  }

  /** @return der Wert der Position in der Handelswaehrung, aber nur bei Fremdwaehrung und wenn er bekannt ist (sonst null). */
  public WaehrungsBetrag getWertOriginal()
  {
    Umrechnung u = getUmrechnung();
    return u != null && u.istFremd() && u.getWert() != null ? new WaehrungsBetrag(u.getWert(), u.getWaehrung()) : null;
  }

  /**
   * @return der nicht realisierte Gewinn dieser Position (siehe {@link Unrealisiert}); null, wenn er sich nicht sicher rechnen laesst
   *         (zum Beispiel ohne Einstandskurs im Bericht).
   */
  public Unrealisiert getUnrealisiert()
  {
    return Unrealisiert.von(this);
  }

  /** @return der nicht realisierte Gewinn in Euro (Wechselkurs des Berichtstags) oder null. */
  public BigDecimal getUnrealEuro()
  {
    Unrealisiert u = getUnrealisiert();
    return u != null ? u.getGewinnEuro() : null;
  }

  /** @return der nicht realisierte Gewinn in der Handelswaehrung, aber nur bei Fremdwaehrung (sonst null, er steht dann in Euro). */
  public WaehrungsBetrag getUnrealOriginal()
  {
    Unrealisiert u = getUnrealisiert();
    return u != null && !Umrechnung.EURO.equals(u.getWaehrung()) ? new WaehrungsBetrag(u.getGewinn(), u.getWaehrung()) : null;
  }

  /** @return der nicht realisierte Gewinn in Prozent des Einstands (bei verkauften Optionen der Praemie) oder null. */
  public BigDecimal getUnrealProzent()
  {
    Unrealisiert u = getUnrealisiert();
    return u != null ? u.getProzent() : null;
  }

  /** @return der Bestand mit dem Kontraktfaktor (bei Optionen "-1 = -100 Stueck"); null ohne Bestand. */
  public BestandAnzeige getBestandAnzeige()
  {
    return this.stueck != null ? new BestandAnzeige(this.stueck, Unrealisiert.faktor(this)) : null;
  }

  public String getWertWaehrung()
  {
    return this.wertWaehrung;
  }

  public void setWertWaehrung(String wertWaehrung)
  {
    this.wertWaehrung = wertWaehrung;
  }

  public String getDepot()
  {
    return this.depot;
  }

  public void setDepot(String depot)
  {
    this.depot = depot;
  }

  public Date getStichtag()
  {
    return this.stichtag;
  }

  public void setStichtag(Date stichtag)
  {
    this.stichtag = stichtag;
  }

  public String getQuelle()
  {
    return this.quelle;
  }

  public void setQuelle(String quelle)
  {
    this.quelle = quelle;
  }

  /**
   * @return Anteil am Gesamtwert in Prozent oder null, wenn er nicht berechnet werden konnte.
   */
  public BigDecimal getAnteil()
  {
    return this.anteil;
  }

  /**
   * @param anteil Anteil am Gesamtwert in Prozent.
   */
  public void setAnteil(BigDecimal anteil)
  {
    this.anteil = anteil;
  }

  /** @return der Einstandskurs laut Quelle oder null, wenn die Quelle keinen liefert. */
  public BigDecimal getEinstandskurs()
  {
    return this.einstandskurs;
  }

  public void setEinstandskurs(BigDecimal einstandskurs)
  {
    this.einstandskurs = einstandskurs;
  }

  /** @return die Einheit des Einstandskurses: eine Waehrung, "%" oder null, wenn die Quelle keine nennt. */
  public String getEinstandEinheit()
  {
    return this.einstandEinheit;
  }

  public void setEinstandEinheit(String einstandEinheit)
  {
    this.einstandEinheit = einstandEinheit;
  }

  /** @return Einstandswert der Position (Bestand mal Einstandskurs) oder null, wenn er nicht sicher berechnet werden konnte. */
  public BigDecimal getEinstandswert()
  {
    return this.einstandswert;
  }

  public void setEinstandswert(BigDecimal einstandswert)
  {
    this.einstandswert = einstandswert;
  }

  /** @return Kurswert minus Einstandswert oder null. */
  public BigDecimal getGewinn()
  {
    return this.gewinn;
  }

  public void setGewinn(BigDecimal gewinn)
  {
    this.gewinn = gewinn;
  }

  /** @return Gewinn in Prozent des Einstandswerts oder null. */
  public BigDecimal getGewinnProzent()
  {
    return this.gewinnProzent;
  }

  public void setGewinnProzent(BigDecimal gewinnProzent)
  {
    this.gewinnProzent = gewinnProzent;
  }
}
