package hibiscus.depot.io;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.List;

import hibiscus.depot.model.CsvBuchung;

/**
 * Test des Lesers fuer den Bericht "Trades" von Bitpanda mit erfundenen Daten (Kuerzel AAA und BBB, Datum 2030, Kennungen
 * ausgedacht). Echte Berichte gehoeren nicht in dieses Verzeichnis.
 */
public class BitpandaLeserTest
{
  /** Die beiden Kopfzeilen und die Spaltenzeile, wie der Bericht sie liefert: Die Spaltenzeile steht als Ganzes in Anfuehrungszeichen. */
  final static String KOPF = "Account opened at: 2030-01-01T10:00:00+01:00\n"
      + "Venue: Bitpanda\n"
      + "\"Transaction ID,Timestamp,\"\"Transaction Type\"\",In/Out,\"\"Amount Fiat\"\",Fiat,\"\"Amount Asset\"\",Asset,\"\"Asset market price\"\","
      + "\"\"Asset market price currency\"\",\"\"Asset class\"\",\"\"Product ID\"\",Fee,\"\"Fee asset\"\",\"\"Fee percent\"\",Spread,\"\"Spread Currency\"\",\"\"Tax Fiat\"\"\"\n";

  private static int fehler = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private static BigDecimal d(String s)
  {
    return new BigDecimal(s);
  }

  /**
   * Eine kleine erfundene Datei. Einzahlung, Kauf AAA, Umbuchung in das Staking (eine Zeile mit 18, eine mit 17 Feldern, wie im
   * Bericht), Belohnung AAA, zweite Einzahlung, Kauf BBB. Bargeld am Ende 50.00; AAA 0.603 mit Einstand 60.30; BBB 2 mit Einstand 40.00.
   */
  public static String beispiel()
  {
    StringBuilder sb = new StringBuilder(KOPF);
    sb.append("b-0001,2030-01-05T10:00:00+01:00,deposit,incoming,100.00,EUR,-,EUR,-,-,Fiat,-,0.00000000,EUR,-,-,-,0.00\n");
    sb.append("b-0002,2030-01-05T10:05:00+01:00,buy,outgoing,60.00,EUR,0.60000000,AAA,100.00,EUR,Cryptocurrency,1,0.90000000,EUR,1.49,-,-,0.00\n");
    sb.append("b-0003,2030-01-05T10:10:00+01:00,transfer,outgoing,59.10,EUR,0.60000000,AAA,98.50,EUR,Cryptocurrency,1,-,-,-,-,-,-\n");
    sb.append("b-0004,2030-01-05T10:10:00+01:00,transfer(stake),incoming,59.10,EUR,0.60000000,AAA,98.50,EUR,Cryptocurrency,1,-,-,-,-,-\n");
    sb.append("b-0005,2030-01-12T18:00:00+01:00,reward,incoming,0.30,EUR,0.00300000,AAA,100.00,EUR,Cryptocurrency,1,-,-,-,-,-\n");
    sb.append("b-0006,2030-02-05T10:00:00+01:00,deposit,incoming,50.00,EUR,-,EUR,-,-,Fiat,-,0.00000000,EUR,-,-,-,0.00\n");
    sb.append("b-0007,2030-02-05T10:05:00+01:00,buy,outgoing,40.00,EUR,2.00000000,BBB,20.00,EUR,Cryptocurrency,5,0.60000000,EUR,1.49,-,-,0.00\n");
    return sb.toString();
  }

  private static CsvBuchung finde(List<CsvBuchung> l, String id)
  {
    for (CsvBuchung b : l)
    {
      if (id.equals(b.getTransaktion()))
        return b;
    }
    return null;
  }

  private static boolean hinweis(CsvErgebnis e, String teil)
  {
    for (String h : e.hinweise)
    {
      if (h.contains(teil))
        return true;
    }
    return false;
  }

  public static void main(String[] args) throws Exception
  {
    SimpleDateFormat tag = new SimpleDateFormat("yyyy-MM-dd");

    CsvErgebnis e = BitpandaLeser.lies(beispiel());
    pruefe("7 Datenzeilen gelesen (Kopfzeilen und Spaltenzeile zaehlen nicht)", e.zeilen == 7);
    pruefe("5 Zeilen mit Wirkung (die zwei Umbuchungen nicht)", e.buchungen.size() == 5);
    pruefe("Umbuchungen werden gemeldet, ohne Mengen-Hinweis", hinweis(e, "2 Umbuchung") && !hinweis(e, "gehen nicht auf"));
    pruefe("sonst keine Hinweise", e.hinweise.size() == 1);

    CsvBuchung ein = finde(e.buchungen, "b-0001");
    pruefe("Einzahlung: Art, Betrag plus, kein Papier", ein != null && "DEPOSIT".equals(ein.getArt()) && d("100.00").compareTo(ein.getBetrag()) == 0
        && ein.getStueck() == null && ein.getSymbol() == null && ein.getName() == null && ein.getKlasse() == null);
    pruefe("Einzahlung: Tag", ein != null && "2030-01-05".equals(tag.format(ein.getTag())) && "2030-01-05T10:00:00".equals(ein.getZeit()));

    CsvBuchung kauf = finde(e.buchungen, "b-0002");
    pruefe("Kauf: Art, Menge, Betrag minus (Gebuehr steckt darin), keine eigene Gebuehr", kauf != null && "BUY".equals(kauf.getArt())
        && d("0.6").compareTo(kauf.getStueck()) == 0 && d("-60.00").compareTo(kauf.getBetrag()) == 0 && kauf.getGebuehr() == null);
    pruefe("Kauf: Kurs, Kuerzel, Klasse CRYPTO, Name ist das Kuerzel", kauf != null && d("100.00").compareTo(kauf.getKurs()) == 0
        && "AAA".equals(kauf.getSymbol()) && "CRYPTO".equals(kauf.getKlasse()) && "AAA".equals(kauf.getName()) && kauf.getSchluessel() == null);
    pruefe("Kauf: kein Einstand gesetzt (der Betrag gilt)", kauf != null && kauf.getEinstand() == null);

    CsvBuchung rw = finde(e.buchungen, "b-0005");
    pruefe("Belohnung: Menge plus, Einstand = Euro-Wert, kein Kurs, kein Geldfluss", rw != null && "REWARD".equals(rw.getArt())
        && d("0.003").compareTo(rw.getStueck()) == 0 && d("0.30").compareTo(rw.getEinstand()) == 0 && rw.getKurs() == null
        && rw.getBetrag() == null && rw.geldwirkung().signum() == 0);
    pruefe("Umbuchungen kommen nicht als Zeilen vor", finde(e.buchungen, "b-0003") == null && finde(e.buchungen, "b-0004") == null);

    // Bekannter Name
    String btc = KOPF + "x-1,2030-03-01T10:00:00+01:00,buy,outgoing,10.00,EUR,0.1,BTC,100.00,EUR,Cryptocurrency,1,0.1,EUR,1,-,-,0.00\n";
    CsvBuchung bb = BitpandaLeser.lies(btc).buchungen.get(0);
    pruefe("bekanntes Kuerzel bekommt seinen Namen", "Bitcoin".equals(bb.getName()) && "BTC".equals(bb.getSymbol()));

    // BOM, CRLF
    CsvErgebnis bom = BitpandaLeser.lies(("\ufeff" + beispiel().replace("\n", "\r\n")).getBytes("UTF-8"));
    pruefe("BOM und CRLF: dasselbe Ergebnis", bom.buchungen.size() == 5 && bom.zeilen == 7);

    // Die Spaltenzeile darf auch normal (nicht als Ganzes quotiert) stehen
    String normal = "Transaction ID,Timestamp,Transaction Type,In/Out,Amount Fiat,Fiat,Amount Asset,Asset,Asset market price,Asset market price currency,Asset class,Product ID,Fee,Fee asset,Fee percent,Spread,Spread Currency,Tax Fiat\n"
        + "n-1,2030-03-01T10:00:00+01:00,deposit,incoming,5.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n";
    pruefe("Spaltenzeile ohne Anfuehrungszeichen um die ganze Zeile geht auch", BitpandaLeser.lies(normal).buchungen.size() == 1);

    // Verkauf und Auszahlung (nach dem Muster, nicht an echten Daten geprueft)
    String sv = KOPF
        + "s-1,2030-03-01T10:00:00+01:00,sell,incoming,30.00,EUR,0.3,AAA,100.00,EUR,Cryptocurrency,1,0.5,EUR,1.49,-,-,0.00\n"
        + "s-2,2030-03-02T10:00:00+01:00,withdrawal,outgoing,20.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n";
    CsvErgebnis se = BitpandaLeser.lies(sv);
    CsvBuchung verk = finde(se.buchungen, "s-1");
    CsvBuchung ausz = finde(se.buchungen, "s-2");
    pruefe("Verkauf: Menge minus, Betrag plus", verk != null && "SELL".equals(verk.getArt()) && d("-0.3").compareTo(verk.getStueck()) == 0 && d("30.00").compareTo(verk.getBetrag()) == 0);
    pruefe("Auszahlung: Betrag minus, kein Papier", ausz != null && "WITHDRAWAL".equals(ausz.getArt()) && d("-20.00").compareTo(ausz.getBetrag()) == 0 && ausz.getStueck() == null);

    // Umbuchungen, die nicht aufgehen
    String schief = KOPF
        + "u-1,2030-03-01T10:00:00+01:00,transfer,outgoing,10.00,EUR,0.5,AAA,100.00,EUR,Cryptocurrency,1,-,-,-,-,-,-\n"
        + "u-2,2030-03-01T10:00:00+01:00,transfer(stake),incoming,10.00,EUR,0.4,AAA,100.00,EUR,Cryptocurrency,1,-,-,-,-,-\n";
    CsvErgebnis sch = BitpandaLeser.lies(schief);
    pruefe("Umbuchungen ohne Gleichstand: Hinweis, keine Zeile", hinweis(sch, "gehen nicht auf") && sch.buchungen.size() == 0);

    // Fremde Waehrung, unbekannte Art, kaputte Zahl, fehlende Menge, doppelte Kennung
    String misch = KOPF
        + "m-1,2030-03-01T10:00:00+01:00,deposit,incoming,10.00,CHF,-,CHF,-,-,Fiat,-,0,CHF,-,-,-,0.00\n"
        + "m-2,2030-03-01T10:00:00+01:00,convert,outgoing,10.00,EUR,0.1,AAA,100.00,EUR,Cryptocurrency,1,0,EUR,-,-,-,0.00\n"
        + "m-3,2030-03-01T10:00:00+01:00,buy,outgoing,abc,EUR,0.1,AAA,100.00,EUR,Cryptocurrency,1,0,EUR,-,-,-,0.00\n"
        + "m-4,2030-03-01T10:00:00+01:00,buy,outgoing,10.00,EUR,-,AAA,100.00,EUR,Cryptocurrency,1,0,EUR,-,-,-,0.00\n"
        + "m-5,2030-03-01T10:00:00+01:00,deposit,incoming,7.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n"
        + "m-5,2030-03-01T10:00:00+01:00,deposit,incoming,7.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n"
        + "m-6,,deposit,incoming,1.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n";
    CsvErgebnis mi = BitpandaLeser.lies(misch);
    pruefe("gemischt: nur die eine gute Zeile bleibt", mi.buchungen.size() == 1 && "m-5".equals(mi.buchungen.get(0).getTransaktion()));
    pruefe("gemischt: Hinweis zur Waehrung CHF", hinweis(mi, "CHF"));
    pruefe("gemischt: Hinweis zur unbekannten Art convert", hinweis(mi, "convert"));
    pruefe("gemischt: Hinweis zur Zahl in Zeile mit abc", hinweis(mi, "Amount Fiat"));
    pruefe("gemischt: Hinweis zur fehlenden Menge", hinweis(mi, "Menge"));
    pruefe("gemischt: Hinweis zur doppelten Kennung", hinweis(mi, "schon vorkam"));
    pruefe("gemischt: Hinweis zum fehlenden Datum", hinweis(mi, "Datum"));

    // Ohne Kennung: dieselbe Zeile ergibt dieselbe Ersatzkennung (zweiter Import erkennt sie)
    String ohneId = KOPF + ",2030-03-01T10:00:00+01:00,deposit,incoming,9.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n";
    pruefe("ohne Kennung: Ersatzkennung ist stabil", BitpandaLeser.lies(ohneId).buchungen.get(0).getTransaktion().equals(BitpandaLeser.lies(ohneId).buchungen.get(0).getTransaktion())
        && BitpandaLeser.lies(ohneId).buchungen.get(0).getTransaktion().length() > 0);

    // Windows-1252 statt UTF-8 darf nicht scheitern
    CsvErgebnis w = BitpandaLeser.lies((beispiel() + "w-1,2030-03-01T10:00:00+01:00,deposit,incoming,1.00,EUR,-,EUR,-,-,Fiat,-,0,EUR,-,-,-,0.00\n").replace("Venue: Bitpanda", "Venue: B\u00fcro").getBytes("windows-1252"));
    pruefe("Windows-1252 wird gelesen", w.buchungen.size() == 6);

    // Keine Bitpanda-Datei
    boolean fehl = false;
    try
    {
      BitpandaLeser.lies("datetime,date,type,amount\n2030-01-01,2030-01-01,BUY,1\n");
    }
    catch (IOException ex)
    {
      fehl = ex.getMessage().contains("Bitpanda");
    }
    pruefe("fremde Datei wird abgelehnt", fehl);
    pruefe("nur Kopf: keine Zeilen", BitpandaLeser.lies(KOPF).buchungen.size() == 0 && BitpandaLeser.lies(KOPF).zeilen == 0);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in BitpandaLeserTest");
      System.exit(1);
    }
    System.out.println("BitpandaLeserTest: alles in Ordnung");
  }
}
