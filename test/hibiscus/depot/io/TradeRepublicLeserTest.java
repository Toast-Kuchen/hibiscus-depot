package hibiscus.depot.io;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.List;


import hibiscus.depot.model.CsvBuchung;

/**
 * Test des Lesers fuer den Transaktions-Export von Trade Republic mit erfundenen Daten (ISIN-Muster XX..., Kuerzel AAA,
 * Datum 2030, Namen und IBAN ausgedacht). Echte Exporte gehoeren nicht in dieses Verzeichnis.
 */
public class TradeRepublicLeserTest
{
  /** Kopfzeile wie im Export: 23 Spalten. */
  final static String KOPF = "datetime,date,account_type,category,type,asset_class,name,symbol,shares,price,amount,fee,tax,currency,"
      + "original_amount,original_currency,fx_rate,description,transaction_id,counterparty_name,counterparty_iban,payment_reference,mcc_code";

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

  /** Baut eine Zeile; leere Zeichenketten bleiben leere (aber quotierte) Felder. */
  public static String zeile(String zeit, String kategorie, String art, String klasse, String name, String symbol, String stueck, String kurs,
      String betrag, String gebuehr, String steuer, String waehrung, String beschreibung, String id, String gegenpartei, String iban)
  {
    String[] f = {zeit, zeit.length() >= 10 ? zeit.substring(0, 10) : zeit, "DEFAULT", kategorie, art, klasse, name, symbol, stueck, kurs, betrag, gebuehr, steuer, waehrung,
        "", "", "", beschreibung, id, gegenpartei, iban, "", ""};
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < f.length; ++i)
    {
      if (i > 0)
        sb.append(',');
      sb.append('"').append(f[i].replace("\"", "\"\"")).append('"');
    }
    return sb.toString();
  }

  /** Eine kleine erfundene Datei: Einzahlung, Kauf einer Aktie, Kauf eines Kryptowerts, Dividende, Einlieferung, Zinsen, Verkauf. */
  public static String beispiel()
  {
    StringBuilder sb = new StringBuilder(KOPF).append("\n");
    sb.append(zeile("2030-01-02T09:00:00.000Z", "CASH", "TRANSFER_INBOUND", "", "Erika Mustermann", "", "", "", "1000.00", "", "", "EUR",
        "Einzahlung", "t-0001", "Erika Mustermann", "XX00000000000000000000")).append("\n");
    sb.append(zeile("2030-01-03T09:00:00.000Z", "TRADING", "BUY", "STOCK", "Beispiel Aktie", "XX0000000001", "10", "20.00", "-200.00", "-1.00", "", "EUR",
        "Kauf", "t-0002", "", "")).append("\n");
    sb.append(zeile("2030-01-04T09:00:00.000Z", "TRADING", "BUY", "CRYPTO", "Beispielcoin", "AAA", "0.5", "100.00", "-50.00", "0.00", "", "EUR",
        "Savings plan execution XF000AAA0010", "t-0003", "", "")).append("\n");
    sb.append(zeile("2030-01-10T09:00:00.000Z", "CORPORATE_ACTION", "DIVIDEND", "STOCK", "Beispiel Aktie", "XX0000000001", "10", "", "5.00", "", "-1.00", "EUR",
        "Dividende", "t-0004", "", "")).append("\n");
    sb.append(zeile("2030-01-11T09:00:00.000Z", "TRADING", "FREE_RECEIPT", "CRYPTO", "Beispielcoin", "AAA", "0.1", "120.00", "", "", "", "EUR",
        "Einlieferung", "t-0005", "", "")).append("\n");
    sb.append(zeile("2030-01-12T09:00:00.000Z", "CASH", "INTEREST_PAYMENT", "", "", "", "", "", "2.50", "", "-0.50", "EUR",
        "Zinsen", "t-0006", "", "")).append("\n");
    sb.append(zeile("2030-01-15T09:00:00.000Z", "TRADING", "SELL", "STOCK", "Beispiel Aktie", "XX0000000001", "4", "25.00", "100.00", "-1.00", "", "EUR",
        "Verkauf", "t-0007", "", "")).append("\n");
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

  public static void main(String[] args) throws Exception
  {
    SimpleDateFormat tag = new SimpleDateFormat("yyyy-MM-dd");
    CsvErgebnis e = TradeRepublicLeser.lies(beispiel());
    pruefe("7 Zeilen gelesen", e.zeilen == 7 && e.buchungen.size() == 7);
    pruefe("keine Hinweise bei sauberer Datei: " + e.hinweise, e.hinweise.size() == 0);

    CsvBuchung ein = finde(e.buchungen, "t-0001");
    pruefe("Einzahlung: Betrag, kein Bestand", ein != null && d("1000.00").compareTo(ein.getBetrag()) == 0 && ein.getStueck() == null
        && "TRANSFER_INBOUND".equals(ein.getArt()) && "2030-01-02".equals(tag.format(ein.getTag())));
    pruefe("Einzahlung: Name der Gegenpartei wird nicht gespeichert", ein != null && ein.getName() == null && ein.getSymbol() == null);
    for (CsvBuchung b : e.buchungen)
    {
      String alles = b.getName() + "|" + b.getSymbol() + "|" + b.getSchluessel() + "|" + b.getKategorie() + "|" + b.getKlasse() + "|" + b.getTransaktion();
      pruefe("keine Gegenpartei und keine IBAN in " + b.getTransaktion(), !alles.contains("Mustermann") && !alles.contains("XX0000000000000"));
    }

    CsvBuchung kauf = finde(e.buchungen, "t-0002");
    pruefe("Kauf: Bestand plus 10, Kurs 20, Geld -201", kauf != null && d("10").compareTo(kauf.getStueck()) == 0 && d("20.00").compareTo(kauf.getKurs()) == 0
        && d("-201.00").compareTo(kauf.geldwirkung()) == 0 && "XX0000000001".equals(kauf.getSchluessel()) && "Beispiel Aktie".equals(kauf.getName()));
    CsvBuchung krypto = finde(e.buchungen, "t-0003");
    pruefe("Kryptokauf: Code der Bank aus der Beschreibung", krypto != null && "AAA".equals(krypto.getSymbol()) && "XF000AAA0010".equals(krypto.getSchluessel())
        && "CRYPTO".equals(krypto.getKlasse()));
    CsvBuchung div = finde(e.buchungen, "t-0004");
    pruefe("Dividende: Bestand unveraendert, Geld 4", div != null && div.getStueck() == null && d("4.00").compareTo(div.geldwirkung()) == 0);
    CsvBuchung frei = finde(e.buchungen, "t-0005");
    pruefe("Einlieferung: Bestand plus 0.1 zum Marktkurs, kein Geld", frei != null && d("0.1").compareTo(frei.getStueck()) == 0
        && d("120.00").compareTo(frei.getKurs()) == 0 && frei.geldwirkung().signum() == 0 && frei.getSchluessel() == null);
    CsvBuchung zins = finde(e.buchungen, "t-0006");
    pruefe("Zinsen: Geld 2", zins != null && d("2.00").compareTo(zins.geldwirkung()) == 0 && zins.getStueck() == null);
    CsvBuchung verk = finde(e.buchungen, "t-0007");
    pruefe("Verkauf: Bestand minus 4, Geld 99", verk != null && d("-4").compareTo(verk.getStueck()) == 0 && d("99.00").compareTo(verk.geldwirkung()) == 0);

    // Gleiche Datei mit Byte-Order-Mark, CRLF und Strichpunkt als Trenner
    CsvErgebnis bom = TradeRepublicLeser.lies(("\ufeff" + beispiel().replace("\n", "\r\n")).getBytes("UTF-8"));
    pruefe("BOM und CRLF", bom.buchungen.size() == 7 && bom.hinweise.size() == 0);
    String semi = beispiel().replace("\",\"", "\";\"");
    semi = semi.replace(KOPF, KOPF.replace(',', ';'));
    CsvErgebnis se = TradeRepublicLeser.lies(semi);
    pruefe("Strichpunkt als Trenner", se.buchungen.size() == 7);

    // Windows-1252 statt UTF-8
    String umlaut = beispiel().replace("Beispiel Aktie", "Beispiel-Aktie f\u00fcr \u00dcbung");
    CsvErgebnis w = TradeRepublicLeser.lies(umlaut.getBytes("windows-1252"));
    pruefe("windows-1252", w.buchungen.size() == 7 && "Beispiel-Aktie f\u00fcr \u00dcbung".equals(finde(w.buchungen, "t-0002").getName()));
    CsvErgebnis u8 = TradeRepublicLeser.lies(umlaut.getBytes("UTF-8"));
    pruefe("UTF-8 mit Umlauten", "Beispiel-Aktie f\u00fcr \u00dcbung".equals(finde(u8.buchungen, "t-0002").getName()));

    // Komma, Anfuehrungszeichen und Zeilenumbruch im Feld
    String kn = KOPF + "\n" + zeile("2030-02-01T09:00:00.000Z", "TRADING", "BUY", "STOCK", "Beispiel, \"Aktie\"\nzwei", "XX0000000002", "1", "10.00", "-10.00", "", "", "EUR",
        "Kauf", "t-0100", "", "") + "\n";
    CsvErgebnis k = TradeRepublicLeser.lies(kn);
    pruefe("Komma, Anfuehrungszeichen und Zeilenumbruch im Feld", k.buchungen.size() == 1 && "Beispiel, \"Aktie\"\nzwei".equals(k.buchungen.get(0).getName()));

    // Fremde Waehrung, kaputte Zahl, doppelte Kennung, unbekannte Art mit Stueckzahl, Kauf ohne Stueckzahl
    String misch = KOPF + "\n"
        + zeile("2030-02-01T09:00:00.000Z", "CASH", "TRANSFER_INBOUND", "", "", "", "", "", "10.00", "", "", "USD", "", "u-1", "", "") + "\n"
        + zeile("2030-02-02T09:00:00.000Z", "TRADING", "BUY", "STOCK", "Beispiel Aktie", "XX0000000001", "1", "10.00", "zehn", "", "", "EUR", "", "u-2", "", "") + "\n"
        + zeile("2030-02-03T09:00:00.000Z", "TRADING", "BUY", "STOCK", "Beispiel Aktie", "XX0000000001", "1", "10.00", "-10.00", "", "", "EUR", "", "u-3", "", "") + "\n"
        + zeile("2030-02-03T09:00:00.000Z", "TRADING", "BUY", "STOCK", "Beispiel Aktie", "XX0000000001", "1", "10.00", "-10.00", "", "", "EUR", "", "u-3", "", "") + "\n"
        + zeile("2030-02-04T09:00:00.000Z", "TRADING", "SPLIT", "STOCK", "Beispiel Aktie", "XX0000000001", "2", "", "", "", "", "EUR", "", "u-4", "", "") + "\n"
        + zeile("2030-02-05T09:00:00.000Z", "TRADING", "BUY", "STOCK", "Beispiel Aktie", "XX0000000001", "", "", "-5.00", "", "", "EUR", "", "u-5", "", "") + "\n"
        + zeile("", "TRADING", "BUY", "STOCK", "", "", "", "", "", "", "", "EUR", "", "u-6", "", "") + "\n"
        + "\n";
    CsvErgebnis m = TradeRepublicLeser.lies(misch);
    String h = String.valueOf(m.hinweise);
    pruefe("Mischdatei: gelesen sind u-3 und u-4 und u-5: " + m.buchungen.size() + " " + h, m.buchungen.size() == 3);
    pruefe("Hinweis fremde Waehrung", h.contains("USD") && h.contains("nicht \u00fcbernommen"));
    pruefe("Hinweis kaputte Zahl", h.contains("amount") && h.contains("keine Zahl"));
    pruefe("Hinweis doppelte Kennung", h.contains("schon vorkam"));
    pruefe("Hinweis unbekannte Art mit Stueckzahl", h.contains("SPLIT"));
    pruefe("Hinweis Kauf ohne Stueckzahl", h.contains("ohne St\u00fcckzahl"));
    pruefe("unbekannte Art laesst den Bestand unveraendert", finde(m.buchungen, "u-4").getStueck() == null);
    pruefe("Datum fehlt wird gemeldet", h.contains("Datum"));

    // Keine Datei von Trade Republic
    boolean abgelehnt = false;
    try
    {
      TradeRepublicLeser.lies("Name;Betrag\r\nA;1,00\r\n");
    }
    catch (IOException ex)
    {
      abgelehnt = ex.getMessage().contains("kein Transaktions-Export");
    }
    pruefe("fremde Datei wird abgelehnt", abgelehnt);

    // Nur die Kopfzeile
    CsvErgebnis leer = TradeRepublicLeser.lies(KOPF + "\n");
    pruefe("nur Kopfzeile", leer.buchungen.size() == 0 && leer.zeilen == 0);

    // Ohne Transaktionskennung entsteht eine eigene Kennung, die bei gleicher Zeile gleich bleibt
    String ohneId = KOPF + "\n" + zeile("2030-03-01T09:00:00.000Z", "CASH", "TRANSFER_INBOUND", "", "", "", "", "", "10.00", "", "", "EUR", "", "", "", "") + "\n";
    CsvErgebnis o1 = TradeRepublicLeser.lies(ohneId);
    CsvErgebnis o2 = TradeRepublicLeser.lies(ohneId);
    pruefe("Ersatzkennung stabil", o1.buchungen.size() == 1 && o1.buchungen.get(0).getTransaktion().length() > 0
        && o1.buchungen.get(0).getTransaktion().equals(o2.buchungen.get(0).getTransaktion()));

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in TradeRepublicLeserTest");
      System.exit(1);
    }
    System.out.println("TradeRepublicLeserTest: alles in Ordnung");
  }
}
