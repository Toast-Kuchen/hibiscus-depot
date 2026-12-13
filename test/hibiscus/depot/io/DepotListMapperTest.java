package hibiscus.depot.io;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import org.kapott.hbci.GV_Result.GVRWPDepotList.Entry;
import org.kapott.hbci.GV_Result.GVRWPDepotList.Entry.Gattung;
import org.kapott.hbci.structures.BigDecimalValue;
import org.kapott.hbci.structures.Konto;

import hibiscus.depot.model.Position;

/**
 * Prueft die Umwandlung der Depotaufstellung mit erfundenen Daten (keine echten Depotdaten).
 * Aufruf ueber tools/run-tests.sh.
 */
public class DepotListMapperTest
{
  private static int failures = 0;

  public static void main(String[] args)
  {
    Entry e = new Entry();
    e.depot = new Konto("DE", "10000000", "1234567");
    e.timestamp = new Date(1700000000000L);

    // 1. ETF mit Kurs, Kursdatum, Boerse und Kurswert
    Gattung etf = new Gattung();
    etf.isin = "XX0000000001";
    etf.wkn = "A0TEST";
    etf.name = "Beispiel-ETF Welt";
    etf.saldo_type = Entry.SALDO_TYPE_STCK;
    etf.saldo = new BigDecimalValue(new BigDecimal("12.5"), "");
    etf.price = new BigDecimalValue(new BigDecimal("100.1234"), "EUR");
    etf.pricetype = Gattung.PRICE_TYPE_VALUE;
    etf.pricequalifier = Gattung.PRICE_QUALIF_MRKT;
    etf.source = Gattung.SOURCE_LOC;
    etf.source_comment = "XETR";
    etf.timestamp_price = new Date(1699990000000L);
    etf.depotwert = new BigDecimalValue(new BigDecimal("1251.54"), "EUR");
    e.addEntry(etf);

    // 2. Position ohne Kurs und ohne Kurswert: darf nichts erfinden
    Gattung ohne = new Gattung();
    ohne.isin = "XX0000000002";
    ohne.name = "Beispiel-Fonds ohne Kurs";
    ohne.saldo_type = Entry.SALDO_TYPE_STCK;
    ohne.saldo = new BigDecimalValue(new BigDecimal("3"), "");
    e.addEntry(ohne);

    // 3. Anleihe: Nennwert, Kurs in Prozent
    Gattung bond = new Gattung();
    bond.isin = "XX0000000003";
    bond.name = "Beispiel-Anleihe";
    bond.saldo_type = Entry.SALDO_TYPE_WERT;
    bond.saldo = new BigDecimalValue(new BigDecimal("5000"), "");
    bond.price = new BigDecimalValue(new BigDecimal("98.5"), "%");
    bond.pricetype = Gattung.PRICE_TYPE_PRCT;
    bond.pricequalifier = Gattung.PRICE_QUALIF_HINT;
    bond.source = Gattung.SOURCE_THEOR;
    bond.curr = "EUR";
    bond.depotwert = new BigDecimalValue(new BigDecimal("4925"), "");
    bond.einstandspreis = new BigDecimalValue(new BigDecimal("99.25"), "%");
    e.addEntry(bond);

    etf.einstandspreis = new BigDecimalValue(new BigDecimal("90.5"), "EUR");

    List<Position> list = DepotListMapper.convert(e);
    check("drei Positionen", list.size() == 3);

    Position p = list.get(0);
    check("ISIN", "XX0000000001".equals(p.getIsin()));
    check("WKN", "A0TEST".equals(p.getWkn()));
    check("Name", "Beispiel-ETF Welt".equals(p.getName()));
    check("Stueck", new BigDecimal("12.5").compareTo(p.getStueck()) == 0);
    check("Bestandsart Stueck", "St\u00fcck".equals(p.getBestandsart()));
    check("Kurs", new BigDecimal("100.1234").compareTo(p.getKurs()) == 0);
    check("Kurs-Einheit EUR", "EUR".equals(p.getKursEinheit()));
    check("Kurszeit", p.getKursZeit() != null && p.getKursZeit().getTime() == 1699990000000L);
    check("Kursart", "Marktpreis, B\u00f6rse XETR".equals(p.getKursArt()));
    check("Kurswert", new BigDecimal("1251.54").compareTo(p.getWert()) == 0);
    check("Kurswert-Waehrung", "EUR".equals(p.getWertWaehrung()));
    check("Depot", "1234567".equals(p.getDepot()));
    check("Stichtag", p.getStichtag() != null && p.getStichtag().getTime() == 1700000000000L);
    check("Quelle", "FinTS".equals(p.getQuelle()));
    check("hatKurs", p.hatKurs());

    Position o = list.get(1);
    check("ohne Kurs: kein Kurs", o.getKurs() == null && !o.hatKurs());
    check("ohne Kurs: keine Einheit", o.getKursEinheit() == null);
    check("ohne Kurs: keine Kurszeit", o.getKursZeit() == null);
    check("ohne Kurs: kein Kurswert", o.getWert() == null && o.getWertWaehrung() == null);
    check("ohne Kurs: keine Kursart", o.getKursArt() == null);
    check("ohne Kurs: Stueck bleibt", new BigDecimal("3").compareTo(o.getStueck()) == 0);

    Position b = list.get(2);
    check("Anleihe: Nennwert", "Nennwert".equals(b.getBestandsart()));
    check("Anleihe: Kurs in Prozent", "%".equals(b.getKursEinheit()) && new BigDecimal("98.5").compareTo(b.getKurs()) == 0);
    check("Anleihe: Hinweispreis, theoretisch", "Hinweispreis, theoretischer Wert".equals(b.getKursArt()));
    check("Anleihe: Waehrung aus Depotwaehrung", "EUR".equals(b.getWertWaehrung()));

    check("Einstandskurs ETF in Euro", new BigDecimal("90.5").compareTo(p.getEinstandskurs()) == 0 && "EUR".equals(p.getEinstandEinheit()));
    check("Einstandskurs Anleihe in Prozent", new BigDecimal("99.25").compareTo(b.getEinstandskurs()) == 0 && "%".equals(b.getEinstandEinheit()));
    check("ohne Einstandskurs bleibt leer", o.getEinstandskurs() == null && o.getEinstandEinheit() == null);

    ProbeErgebnis r = ProbeErgebnis.ok(list);
    check("Ergebnis: eine Position ohne Kurs", r.getAnzahlOhneKurs() == 1 && r.isOk());
    check("Ergebnis: Fehler", !ProbeErgebnis.fehler("x").isOk() && "x".equals(ProbeErgebnis.fehler("x").getFehler()));
    check("Ergebnis: Abbruch", ProbeErgebnis.abgebrochen().isAbgebrochen() && !ProbeErgebnis.abgebrochen().isOk());

    if (failures > 0)
    {
      System.out.println(failures + " Pruefung(en) fehlgeschlagen");
      System.exit(1);
    }
    System.out.println("Alle Pruefungen bestanden");
  }

  private static void check(String name, boolean ok)
  {
    if (!ok)
    {
      failures++;
      System.out.println("FEHLER: " + name);
    }
  }
}
