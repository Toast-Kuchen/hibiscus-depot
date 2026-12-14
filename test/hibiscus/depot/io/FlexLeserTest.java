package hibiscus.depot.io;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;

import hibiscus.depot.model.FlexBericht;
import hibiscus.depot.model.Position;

/**
 * Test des Flex-Lesers mit erfundenen Berichten (erfundene Kontonummer, ISINs und Betraege).
 */
public class FlexLeserTest
{
  private static int fehler = 0;
  private final static SimpleDateFormat F = new SimpleDateFormat("yyyyMMdd");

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

  private static String nav(String konto, String tag, String waehrung, String total)
  {
    return "<EquitySummaryByReportDateInBase accountId=\"" + konto + "\" currency=\"" + waehrung + "\" reportDate=\"" + tag
        + "\" cash=\"1.00\" stock=\"2.00\" total=\"" + total + "\"/>";
  }

  private static String bericht(String inhalt)
  {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<FlexQueryResponse queryName=\"Beispiel\" type=\"AF\"><FlexStatements count=\"1\">"
        + inhalt + "</FlexStatements></FlexQueryResponse>";
  }

  private static String statement(String konto, String navs, String positionen)
  {
    return "<FlexStatement accountId=\"" + konto + "\" fromDate=\"20300304\" toDate=\"20300305\" period=\"LastBusinessDay\" "
        + "whenGenerated=\"20300306;010101\"><EquitySummaryInBase>" + navs + "</EquitySummaryInBase>"
        + "<OpenPositions>" + positionen + "</OpenPositions></FlexStatement>";
  }

  private static String pos(String art, String symbol, String beschreibung, String isin, String waehrung, String fx, String tag,
      String menge, String mark, String wert, String kosten, String mult, String detail)
  {
    return "<OpenPosition accountId=\"U0000000\" currency=\"" + waehrung + "\"" + (fx != null ? " fxRateToBase=\"" + fx + "\"" : "")
        + " assetCategory=\"" + art + "\" symbol=\"" + symbol + "\" description=\"" + beschreibung + "\" conid=\"1000\" isin=\"" + isin
        + "\" multiplier=\"" + mult + "\" reportDate=\"" + tag + "\" position=\"" + menge + "\" markPrice=\"" + mark
        + "\" positionValue=\"" + wert + "\"" + (kosten != null ? " costBasisPrice=\"" + kosten + "\"" : "")
        + " levelOfDetail=\"" + detail + "\"/>";
  }

  private static String fehlerBei(String xml)
  {
    try
    {
      FlexLeser.lies(xml);
      return null;
    }
    catch (IOException e)
    {
      return e.getMessage();
    }
  }

  public static void main(String[] args) throws Exception
  {
    String navs = nav("U0000000", "20300304", "EUR", "10000.00") + nav("U0000000", "20300305", "EUR", "10050.50");
    String positionen = pos("STK", "ZZA", "BEISPIEL WELT ETF", "XX0000000001", "EUR", "1", "20300305", "10", "100", "1000", "90", "1", "SUMMARY")
        + pos("STK", "ZZB", "BEISPIEL US ETF", "XX0000000002", "USD", "0.8", "20300305", "50", "100", "5000", "80", "1", "SUMMARY")
        + pos("OPT", "ZZC", "ZZC 17JAN30 50 P", "", "USD", "0.8", "20300305", "-2", "2.5", "-500", "3.0", "100", "SUMMARY");
    FlexBericht b = FlexLeser.lies(bericht(statement("U0000000", navs, positionen)));

    pruefe("zwei Berichtstage", b.getTage().size() == 2);
    FlexBericht.Tag t1 = b.getTage().get(0);
    FlexBericht.Tag t2 = b.getTage().get(1);
    pruefe("aelterer Tag zuerst, ohne Positionen", F.format(t1.getTag()).equals("20300304") && t1.getPositionen().size() == 0
        && d("10000.00").compareTo(t1.getNettovermoegen()) == 0 && "EUR".equals(t1.getWaehrung()));
    pruefe("juengster Tag", F.format(t2.getTag()).equals("20300305") && d("10050.50").compareTo(t2.getNettovermoegen()) == 0
        && b.neuester() == t2);
    pruefe("drei Positionen und eine Restzeile", t2.getPositionen().size() == 4);

    Position p1 = t2.getPositionen().get(0);
    pruefe("Euro-Position: Name, ISIN, Bestand, Wert", "BEISPIEL WELT ETF".equals(p1.getName()) && "XX0000000001".equals(p1.getIsin())
        && d("10").compareTo(p1.getStueck()) == 0 && d("1000").compareTo(p1.getWert()) == 0 && "EUR".equals(p1.getWertWaehrung()));
    pruefe("Euro-Position: Kurs und Einstandskurs", d("100").compareTo(p1.getKurs()) == 0 && "EUR".equals(p1.getKursEinheit())
        && d("90").compareTo(p1.getEinstandskurs()) == 0 && "EUR".equals(p1.getEinstandEinheit()) && "St\u00fcck".equals(p1.getBestandsart()));
    pruefe("Quelle und Stichtag", "Flex".equals(p1.getQuelle()) && F.format(p1.getStichtag()).equals("20300305"));

    pruefe("Klasse aus assetCategory: STK ohne subCategory bleibt offen (Aktie oder ETF), OPT = Optionen, Restzeile = Bargeld", p1.getKlasse() == null
        && t2.getPositionen().get(1).getKlasse() == null && "Optionen".equals(t2.getPositionen().get(2).getKlasse())
        && "Bargeld".equals(t2.getPositionen().get(3).getKlasse()));
    String mitCommon = bericht(statement("U0000000", navs, pos("STK", "ZZA", "BEISPIEL", "XX0000000001", "EUR", "1", "20300305", "10", "100", "1000", "90", "1", "SUMMARY")
        .replace(" assetCategory=\"STK\"", " assetCategory=\"STK\" subCategory=\"COMMON\"")));
    pruefe("subCategory COMMON macht aus STK Aktien", "Aktien".equals(FlexLeser.lies(mitCommon).neuester().getPositionen().get(0).getKlasse()));
    String ohneAttr = bericht(statement("U0000000", navs, pos("STK", "ZZA", "BEISPIEL", "XX0000000001", "EUR", "1", "20300305", "10", "100", "1000", "90", "1", "SUMMARY")
        .replace(" assetCategory=\"STK\"", "")));
    Position pOhne = FlexLeser.lies(ohneAttr).neuester().getPositionen().get(0);
    pruefe("ohne assetCategory im Bericht bleibt die Klasse leer (nichts geraten)", pOhne.getKlasse() == null);
    String mitSub = bericht(statement("U0000000", navs, pos("STK", "ZZA", "BEISPIEL", "XX0000000001", "EUR", "1", "20300305", "10", "100", "1000", "90", "1", "SUMMARY")
        .replace(" assetCategory=\"STK\"", " assetCategory=\"STK\" subCategory=\"ETF\"")));
    pruefe("subCategory ETF macht aus STK ETFs/Fonds", "ETFs/Fonds".equals(FlexLeser.lies(mitSub).neuester().getPositionen().get(0).getKlasse()));

    Position p2 = t2.getPositionen().get(1);
    pruefe("USD-Position in Euro umgerechnet (5000 mal 0,8)", d("4000").compareTo(p2.getWert()) == 0 && "EUR".equals(p2.getWertWaehrung()));
    pruefe("Kurs bleibt in USD", d("100").compareTo(p2.getKurs()) == 0 && "USD".equals(p2.getKursEinheit()));
    pruefe("Umrechnung steht bei der Position", p2.getKursArt().contains("IBKR-Kurs vom Berichtstag") && p2.getKursArt().contains("5000.00 USD")
        && p2.getKursArt().contains("1 USD = 0.8 EUR"));

    Position p3 = t2.getPositionen().get(2);
    pruefe("Option: keine ISIN, Short mit negativem Bestand und Wert", p3.getIsin() == null && d("-2").compareTo(p3.getStueck()) == 0
        && d("-400").compareTo(p3.getWert()) == 0);
    pruefe("Option: Einstandskurs je Kontrakt (3,0 mal 100)", d("300").compareTo(p3.getEinstandskurs()) == 0);
    pruefe("Option: Faktor steht bei der Position", p3.getKursArt().contains("Faktor 100"));

    pruefe("Kurs je Stueck in Euro fuer den Kursverlauf (Euro, USD mal 0,8, Option mal 0,8 ohne Faktor)", d("100").compareTo(p1.getKursEuro()) == 0
        && d("80").compareTo(p2.getKursEuro()) == 0 && d("2.0").compareTo(p3.getKursEuro()) == 0);

    Position rest = t2.getPositionen().get(3);
    pruefe("Restzeile: Nettovermoegen minus Positionen (10050,50 - 4600)", FlexLeser.REST_NAME.equals(rest.getName())
        && d("5450.50").compareTo(rest.getWert()) == 0 && "EUR".equals(rest.getWertWaehrung()) && rest.getIsin() == null);
    // Cash je Berichtstag aus der NAV-Zeile: cash plus Zins- und Dividendenabgrenzung; im Test-Bericht oben steht nur cash="1.00"
    pruefe("Cash je Tag: nur cash im Bericht, Abgrenzungen zaehlen 0", d("1.00").compareTo(t1.getBargeld()) == 0 && d("1.00").compareTo(t2.getBargeld()) == 0);
    String mitAbgrenzung = bericht(statement("U0000000",
        "<EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300304\" cash=\"1200.50\" stock=\"8000.00\" "
            + "interestAccruals=\"-3.25\" dividendAccruals=\"10.00\" total=\"9207.25\"/>", ""));
    FlexBericht.Tag tc = FlexLeser.lies(mitAbgrenzung).neuester();
    pruefe("Cash je Tag: cash plus Zinsabgrenzung plus Dividendenabgrenzung (1200,50 - 3,25 + 10,00)", d("1207.25").compareTo(tc.getBargeld()) == 0);
    String ohneCash = bericht(statement("U0000000",
        "<EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300304\" stock=\"8000.00\" total=\"9207.25\"/>", ""));
    pruefe("Cash je Tag: ohne Feld cash bleibt das Cash unbekannt (nichts geschaetzt)", FlexLeser.lies(ohneCash).neuester().getBargeld() == null);
    String zweiKonten = bericht(statement("U0000000",
        "<EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300304\" cash=\"100.00\" total=\"500.00\"/>", "")
        + statement("U0000001",
        "<EquitySummaryByReportDateInBase accountId=\"U0000001\" currency=\"EUR\" reportDate=\"20300304\" cash=\"50.50\" total=\"250.00\"/>", ""));
    FlexBericht.Tag tz = FlexLeser.lies(zweiKonten).neuester();
    pruefe("Cash je Tag: bei zwei Konten zusammengezaehlt (100,00 + 50,50)", d("150.50").compareTo(tz.getBargeld()) == 0 && d("750.00").compareTo(tz.getNettovermoegen()) == 0);
    String zweiKontenEinsOhne = bericht(statement("U0000000",
        "<EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300304\" cash=\"100.00\" total=\"500.00\"/>", "")
        + statement("U0000001",
        "<EquitySummaryByReportDateInBase accountId=\"U0000001\" currency=\"EUR\" reportDate=\"20300304\" total=\"250.00\"/>", ""));
    pruefe("Cash je Tag: fehlt cash bei einem von zwei Konten, ist der Tag unbekannt", FlexLeser.lies(zweiKontenEinsOhne).neuester().getBargeld() == null);
    String kaputt = bericht(statement("U0000000",
        "<EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300304\" cash=\"abc\" total=\"500.00\"/>", ""));
    pruefe("Cash je Tag: unlesbare Zahl bricht mit Meldung zum Feld ab", fehlerBei(kaputt) != null && fehlerBei(kaputt).contains("cash"));

    BigDecimal summe = BigDecimal.ZERO;
    for (Position p : t2.getPositionen())
      summe = summe.add(p.getWert());
    pruefe("Positionen und Rest ergeben das Nettovermoegen", summe.compareTo(t2.getNettovermoegen()) == 0);
    pruefe("keine Hinweise", b.getHinweise().size() == 0 && b.getKonten() == 1);

    // Keine Restzeile, wenn die Positionen das Nettovermoegen genau ergeben
    String genau = pos("STK", "ZZA", "BEISPIEL WELT ETF", "XX0000000001", "EUR", "1", "20300305", "10", "100", "1000", "90", "1", "SUMMARY");
    FlexBericht g = FlexLeser.lies(bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "1000.00"), genau)));
    pruefe("keine Restzeile bei genauer Summe", g.getTage().size() == 1 && g.getTage().get(0).getPositionen().size() == 1);

    // Anleihe: der Kurs steht in Prozent des Nennwerts, daraus gibt es keinen Kurs je Stueck
    String anleihe = pos("BOND", "ZZD", "BEISPIEL ANLEIHE", "XX0000000004", "EUR", "1", "20300305", "1000", "95", "950", "90", "1", "SUMMARY");
    FlexBericht ab = FlexLeser.lies(bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "950.00"), anleihe)));
    pruefe("Anleihe: kein Kurs je Stueck fuer den Kursverlauf", ab.getTage().get(0).getPositionen().get(0).getKursEuro() == null);

    // Nur Nettovermoegen
    FlexBericht nurNav = FlexLeser.lies(bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "123.45"), "")));
    pruefe("nur Nettovermoegen: ein Tag ohne Positionen", nurNav.getTage().size() == 1 && nurNav.getTage().get(0).getPositionen().size() == 0);

    // Einzellots werden uebergangen, wenn eine Zusammenfassung da ist
    String lots = positionen + pos("STK", "ZZA", "BEISPIEL WELT ETF", "XX0000000001", "EUR", "1", "20300305", "4", "100", "400", "90", "1", "LOT");
    FlexBericht mitLots = FlexLeser.lies(bericht(statement("U0000000", navs, lots)));
    pruefe("Lots zaehlen nicht doppelt", mitLots.neuester().getPositionen().size() == 4);
    String nurLots = pos("STK", "ZZA", "BEISPIEL WELT ETF", "XX0000000001", "EUR", "1", "20300305", "4", "100", "400", "90", "1", "LOT");
    String f1 = fehlerBei(bericht(statement("U0000000", navs, nurLots)));
    pruefe("nur Lots: Fehler mit Hinweis auf Summary", f1 != null && f1.contains("Summary"));

    // Zahl mit Komma als Dezimaltrenner
    String f2 = fehlerBei(bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "1.234,50"), "")));
    pruefe("Zahl im falschen Format: Fehler nennt das Feld", f2 != null && f2.contains("total"));

    // Datum im anderen Format
    String f3 = fehlerBei(bericht(statement("U0000000", nav("U0000000", "05.03.2030", "EUR", "10.00"), "")));
    pruefe("Datum im falschen Format: Fehler nennt yyyyMMdd", f3 != null && f3.contains("yyyyMMdd"));
    FlexBericht iso = FlexLeser.lies(bericht(statement("U0000000", nav("U0000000", "2030-03-05", "EUR", "10.00"), "")));
    pruefe("ISO-Datum wird gelesen", F.format(iso.getTage().get(0).getTag()).equals("20300305"));

    // Fehlende Abschnitte und Felder
    String f4 = fehlerBei(bericht(statement("U0000000", "", positionen)));
    pruefe("ohne Nettovermoegen: Fehler nennt den Abschnitt", f4 != null && f4.contains("EquitySummaryByReportDateInBase"));
    String f5 = fehlerBei(bericht(statement("U0000000", "<EquitySummaryByReportDateInBase currency=\"EUR\" reportDate=\"20300305\"/>", "")));
    pruefe("Feld total fehlt: Fehler nennt es", f5 != null && f5.contains("total"));
    String ohneFx = pos("STK", "ZZB", "BEISPIEL US ETF", "XX0000000002", "USD", null, "20300305", "50", "100", "5000", "80", "1", "SUMMARY");
    String f6 = fehlerBei(bericht(statement("U0000000", navs, ohneFx)));
    pruefe("USD ohne fxRateToBase: Fehler nennt das Feld", f6 != null && f6.contains("fxRateToBase"));
    String euroOhneFx = pos("STK", "ZZA", "BEISPIEL WELT ETF", "XX0000000001", "EUR", null, "20300305", "10", "100", "1000", "90", "1", "SUMMARY");
    FlexBericht e1 = FlexLeser.lies(bericht(statement("U0000000", navs, euroOhneFx)));
    pruefe("Euro ohne fxRateToBase: Kurs 1", d("1000").compareTo(e1.neuester().getPositionen().get(0).getWert()) == 0);

    // Positionen eines Tages ohne Nettovermoegen
    String andererTag = pos("STK", "ZZA", "BEISPIEL WELT ETF", "XX0000000001", "EUR", "1", "20300301", "10", "100", "1000", "90", "1", "SUMMARY");
    FlexBericht h = FlexLeser.lies(bericht(statement("U0000000", navs, andererTag)));
    pruefe("Positionen ohne Nettovermoegen: Hinweis, nicht uebernommen", h.getHinweise().size() == 1
        && h.getHinweise().get(0).contains("01.03.2030") && h.neuester().getPositionen().size() == 0);

    // Zwei Konten werden zusammengezaehlt, Tag doppelt fuer dasselbe Konto ist ein Fehler
    String zwei = "<FlexStatement accountId=\"U0000000\"><EquitySummaryInBase>" + nav("U0000000", "20300305", "EUR", "100.00")
        + "</EquitySummaryInBase></FlexStatement><FlexStatement accountId=\"U0000001\"><EquitySummaryInBase>"
        + nav("U0000001", "20300305", "EUR", "50.25") + "</EquitySummaryInBase></FlexStatement>";
    FlexBericht z = FlexLeser.lies(bericht(zwei));
    pruefe("zwei Konten: Summe und Hinweis", z.getTage().size() == 1 && d("150.25").compareTo(z.getTage().get(0).getNettovermoegen()) == 0
        && z.getKonten() == 2 && z.getHinweise().size() == 1);
    String doppelt = fehlerBei(bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "1.00") + nav("U0000000", "20300305", "EUR", "1.00"), "")));
    pruefe("derselbe Tag zweimal fuer ein Konto: Fehler", doppelt != null && doppelt.contains("mehrfach"));
    String mix = fehlerBei(bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "1.00") + nav("U0000000", "20300304", "USD", "1.00"), "")));
    pruefe("verschiedene Basiswaehrungen: Fehler", mix != null && mix.contains("Basisw"));

    // Kein Flex-Bericht, kein XML, gefaehrliches XML
    String f7 = fehlerBei("<FlexStatementResponse><Status>Fail</Status></FlexStatementResponse>");
    pruefe("falsches Wurzelelement: Fehler", f7 != null && f7.contains("kein Flex-Bericht"));
    String f8 = fehlerBei("Datum;Wert\n2030-03-05;1,00");
    pruefe("CSV statt XML: Fehler nennt das Format", f8 != null && f8.contains("XML"));
    pruefe("leere Antwort: Fehler", fehlerBei("   ") != null && fehlerBei(null) != null);
    String xxe = "<?xml version=\"1.0\"?><!DOCTYPE FlexQueryResponse [<!ENTITY x SYSTEM \"file:///etc/hostname\">]>"
        + "<FlexQueryResponse><FlexStatements><FlexStatement>&x;</FlexStatement></FlexStatements></FlexQueryResponse>";
    pruefe("DTD mit externer Entitaet wird abgelehnt", fehlerBei(xxe) != null);
    FlexBericht bom = FlexLeser.lies("\ufeff" + bericht(statement("U0000000", nav("U0000000", "20300305", "EUR", "10.00"), "")));
    pruefe("Bericht mit Byte-Order-Mark wird gelesen", bom.getTage().size() == 1);

    // Eine ungueltige ISIN wird nicht gespeichert
    String schlechteIsin = pos("STK", "ZZA", "BEISPIEL WELT ETF", "zu-lang-und-kein-isin", "EUR", "1", "20300305", "10", "100", "1000", "90", "1", "SUMMARY");
    FlexBericht si = FlexLeser.lies(bericht(statement("U0000000", navs, schlechteIsin)));
    pruefe("ungueltige ISIN bleibt leer", si.neuester().getPositionen().get(0).getIsin() == null);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in FlexLeserTest");
      System.exit(1);
    }
    System.out.println("FlexLeserTest: alles in Ordnung");
  }
}
