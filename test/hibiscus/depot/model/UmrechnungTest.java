package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import hibiscus.depot.io.FlexLeser;

/**
 * Test der Anzeige-Rechnung (Kurs und Wert in Euro und in der Handelswaehrung) mit erfundenen Daten. Die Positionen stammen
 * zum Teil aus einem erfundenen Flex-Bericht, damit der Hinweistext, den der Import schreibt, und das Lesen dieses Textes
 * zusammenpassen (aendert sich der eine, faellt der Test).
 */
public class UmrechnungTest
{
  private static int fehler = 0;
  private final static SimpleDateFormat F = new SimpleDateFormat("yyyy-MM-dd");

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

  private static boolean gleich(String soll, BigDecimal ist)
  {
    return ist != null && d(soll).compareTo(ist) == 0;
  }

  private static String pos(String art, String symbol, String isin, String waehrung, String fx, String menge, String mark, String wert, String mult)
  {
    return "<OpenPosition accountId=\"U0000000\" currency=\"" + waehrung + "\" fxRateToBase=\"" + fx + "\" assetCategory=\"" + art
        + "\" symbol=\"" + symbol + "\" description=\"BEISPIEL " + symbol + "\" conid=\"1000\" isin=\"" + isin + "\" multiplier=\"" + mult
        + "\" reportDate=\"20300305\" position=\"" + menge + "\" markPrice=\"" + mark + "\" positionValue=\"" + wert + "\" levelOfDetail=\"SUMMARY\"/>";
  }

  private static Position bilde(String kurs, String einheit, String wert, String waehrung, String art, String tag) throws Exception
  {
    Position p = new Position();
    p.setIsin("XX0000000009");
    p.setName("Beispiel");
    p.setStueck(d("10"));
    p.setKurs(kurs != null ? d(kurs) : null);
    p.setKursEinheit(einheit);
    p.setWert(wert != null ? d(wert) : null);
    p.setWertWaehrung(waehrung);
    p.setKursArt(art);
    if (tag != null)
      p.setKursZeit(F.parse(tag));
    return p;
  }

  private static DepotStand stand(Depot depot, String tag, Position... ps) throws Exception
  {
    DepotStand ds = new DepotStand(depot);
    ds.setAbgerufen(F.parse(tag));
    ds.setWaehrung("EUR");
    BigDecimal summe = BigDecimal.ZERO;
    for (Position q : ps)
      summe = summe.add(q.getWert());
    ds.setSumme(summe);
    ds.setOhneKurs(0);
    ds.setPositionen(new ArrayList<Position>(Arrays.asList(ps)));
    return ds;
  }

  public static void main(String[] args) throws Exception
  {
    // Aus einem erfundenen Flex-Bericht: Euro-Aktie, US-Aktie, verkaufte Option (Faktor 100)
    String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><FlexQueryResponse queryName=\"Beispiel\" type=\"AF\"><FlexStatements count=\"1\">"
        + "<FlexStatement accountId=\"U0000000\" fromDate=\"20300304\" toDate=\"20300305\" period=\"LastBusinessDay\" whenGenerated=\"20300306;010101\">"
        + "<EquitySummaryInBase><EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300305\" cash=\"1.00\" stock=\"2.00\" total=\"10050.50\"/></EquitySummaryInBase>"
        + "<OpenPositions>"
        + pos("STK", "ZZA", "XX0000000001", "EUR", "1", "10", "100", "1000", "1")
        + pos("STK", "ZZB", "XX0000000002", "USD", "0.92916", "50", "104.5", "5225", "1")
        + pos("OPT", "ZZC", "", "USD", "0.8", "-2", "2.5", "-500", "100")
        + "</OpenPositions></FlexStatement></FlexStatements></FlexQueryResponse>";
    List<Position> ps = FlexLeser.lies(xml).neuester().getPositionen();
    Position eur = ps.get(0);
    Position usd = ps.get(1);
    Position opt = ps.get(2);

    Umrechnung ue = eur.getUmrechnung();
    pruefe("Euro-Papier: keine Fremdwaehrung, Kurs und Wert wie gespeichert", ue != null && !ue.istFremd() && gleich("100", ue.getKursEuro())
        && gleich("1000", ue.getWert()));
    pruefe("Euro-Papier: keine Spalten in Original", eur.getKursOriginal() == null && eur.getWertOriginal() == null
        && gleich("100", eur.getKursInEuro()));

    pruefe("USD-Papier: Waehrung USD", usd.getKursOriginal() != null && "USD".equals(usd.getKursOriginal().getWaehrung()) && "USD".equals(usd.getWertOriginal().getWaehrung()));
    pruefe("USD-Papier: Kurs original 104,5 USD", gleich("104.5", usd.getKursOriginal().getZahl()));
    pruefe("USD-Papier: Kurs in Euro 104,5 mal 0,92916 = 97,10 (gerundet)", usd.getKursInEuro() != null
        && usd.getKursInEuro().setScale(2, java.math.RoundingMode.HALF_UP).compareTo(d("97.10")) == 0);
    pruefe("USD-Papier: Wert original 5225,00 USD aus dem Hinweistext", gleich("5225", usd.getWertOriginal().getZahl()));
    pruefe("USD-Papier: Wert in Euro bleibt der gespeicherte (5225 mal 0,92916)", gleich("4854.861", usd.getWert()));

    pruefe("Option: Waehrung USD, Kurs je Aktie 2,5 USD, Wert original -500", "USD".equals(opt.getKursOriginal().getWaehrung()) && gleich("2.5", opt.getKursOriginal().getZahl())
        && gleich("-500", opt.getWertOriginal().getZahl()));
    pruefe("Option: Kurs in Euro je Aktie 2,0 (nicht Wert durch Bestand, das waere mit Faktor 100 falsch)", gleich("2.0", opt.getKursInEuro()));

    // Gespeichert und wieder gelesen: dieselben Texte (nur der Hinweistext zaehlt)
    Position kopie = bilde("104.5", "USD", usd.getWert().toPlainString(), "EUR", usd.getKursArt(), "2030-03-05");
    pruefe("aus der Datenbank gelesene Position (ohne kursEuro) ergibt dieselben Zahlen", gleich("5225", kopie.getWertOriginal().getZahl())
        && gleich(usd.getKursInEuro().toPlainString(), kopie.getKursInEuro()));

    // Anleihe: Kurs in Prozent, keine Umrechnung
    Position anleihe = bilde("98.5", "%", "985", "EUR", null, null);
    pruefe("Anleihe in Prozent: keine Umrechnung, kein Kurs in Euro, der Kurs steht in Prozent", anleihe.getUmrechnung() == null && anleihe.getKursInEuro() == null
        && anleihe.getKursOriginal() != null && "%".equals(anleihe.getKursOriginal().getWaehrung()) && gleich("98.5", anleihe.getKursOriginal().getZahl())
        && anleihe.getWertOriginal() == null);
    pruefe("ohne Kurs: keine Angaben", bilde(null, null, "985", "EUR", null, null).getUmrechnung() == null);
    pruefe("ohne Einheit: keine Angaben", bilde("98.5", null, "985", "EUR", null, null).getUmrechnung() == null);

    // Fremdwaehrung ohne oder mit unpassendem Hinweis: Kurs original ja, Euro und Wert original leer (nichts geschaetzt)
    Position ohneText = bilde("104.5", "USD", "4854.86", "EUR", null, null);
    pruefe("USD ohne Hinweistext: nur der Kurs in USD", ohneText.getKursOriginal() != null && "USD".equals(ohneText.getKursOriginal().getWaehrung()) && gleich("104.5", ohneText.getKursOriginal().getZahl())
        && ohneText.getKursInEuro() == null && ohneText.getWertOriginal() == null);
    Position andereWaehrung = bilde("104.5", "USD", "4854.86", "EUR",
        "IBKR-Berichtspreis, 5225.00 CHF zum IBKR-Kurs vom Berichtstag (1 CHF = 0.92916 EUR)", null);
    pruefe("Hinweis in anderer Waehrung als der Kurs: nichts uebernommen", andereWaehrung.getKursInEuro() == null && andereWaehrung.getWertOriginal() == null);
    Position falscherWert = bilde("104.5", "USD", "100.00", "EUR", usd.getKursArt(), null);
    pruefe("Wert mal Wechselkurs trifft den Euro-Wert nicht: nichts uebernommen", falscherWert.getKursInEuro() == null && falscherWert.getWertOriginal() == null
        && falscherWert.getKursOriginal() != null);
    Position wertInUsd = bilde("104.5", "USD", "4854.86", "USD", usd.getKursArt(), null);
    pruefe("Wert nicht in Euro gespeichert: nichts uebernommen", wertInUsd.getKursInEuro() == null && wertInUsd.getWertOriginal() == null);
    Position ohneWert = bilde("104.5", "USD", null, null, usd.getKursArt(), null);
    pruefe("ohne Wert in Euro: nichts uebernommen", ohneWert.getKursInEuro() == null && ohneWert.getWertOriginal() == null);
    Position kaputt = bilde("104.5", "USD", "4854.86", "EUR", "IBKR-Berichtspreis, abc USD zum IBKR-Kurs vom Berichtstag (1 USD = 0 EUR)", null);
    pruefe("unlesbarer Hinweis und Wechselkurs null: nichts uebernommen, kein Absturz", kaputt.getKursInEuro() == null && kaputt.getWertOriginal() == null);
    Position nullFx = bilde("104.5", "USD", "0.00", "EUR", "IBKR-Berichtspreis, 0.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0 EUR)", null);
    pruefe("Wechselkurs 0: nichts uebernommen", nullFx.getKursInEuro() == null);
    pruefe("keine Position: keine Angaben", Umrechnung.von(null) == null);

    // Zusammenfassen ueber mehrere Depots
    Position a = bilde("104.5", "USD", "4854.86", "EUR", usd.getKursArt(), "2030-03-05");
    Position b = bilde("105.0", "USD", "973.80", "EUR",
        "IBKR-Berichtspreis, 1050.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.9274 EUR)", "2030-03-07");
    Umrechnung z = Umrechnung.zusammen(Arrays.asList(a, b));
    pruefe("zusammen: Kurs vom juengsten Depot (105,0), Waehrung USD", z != null && "USD".equals(z.getWaehrung()) && gleich("105.0", z.getKurs()));
    pruefe("zusammen: Kurs in Euro vom juengsten Depot (105,0 mal 0,9274)", z != null && z.getKursEuro() != null
        && z.getKursEuro().setScale(2, java.math.RoundingMode.HALF_UP).compareTo(d("97.38")) == 0);
    pruefe("zusammen: Wert original ist die Summe (5225 + 1050)", z != null && gleich("6275", z.getWert()));
    pruefe("zusammen: juengste Kurszeit", F.format(Umrechnung.juengsteKursZeit(Arrays.asList(a, b))).equals("2030-03-07"));

    Position c = bilde("104.5", "USD", "4854.86", "EUR", null, "2030-03-05");
    Umrechnung z2 = Umrechnung.zusammen(Arrays.asList(a, c));
    pruefe("zusammen: fehlt der Wert in USD bei einem Depot, bleibt die Summe leer (keine halbe Summe)", z2 != null && z2.getWert() == null && gleich("104.5", z2.getKurs()));

    Position e = bilde("90.0", "EUR", "900", "EUR", null, "2030-03-06");
    pruefe("zusammen: verschiedene Waehrungen (USD und EUR): keine Angaben", Umrechnung.zusammen(Arrays.asList(a, e)) == null);

    Position e2 = bilde("91.0", "EUR", "910", "EUR", null, "2030-03-07");
    Umrechnung z3 = Umrechnung.zusammen(Arrays.asList(e, e2));
    pruefe("zusammen: zweimal Euro: Kurs vom juengeren, Wert 1810, keine Fremdwaehrung", z3 != null && !z3.istFremd() && gleich("91.0", z3.getKursEuro())
        && gleich("1810", z3.getWert()));

    Position ohneKurs = bilde(null, null, "500", "EUR", null, null);
    Umrechnung z4 = Umrechnung.zusammen(Arrays.asList(e, ohneKurs));
    pruefe("zusammen: ein Depot ohne Kurs: Kurs vom anderen, Wert leer", z4 != null && gleich("90.0", z4.getKursEuro()) && z4.getWert() == null);
    pruefe("zusammen: niemand hat einen Kurs: keine Angaben", Umrechnung.zusammen(Arrays.asList(ohneKurs)) == null
        && Umrechnung.zusammen(new ArrayList<Position>()) == null && Umrechnung.juengsteKursZeit(Arrays.asList(ohneKurs)) == null);

    // Zusammengefasste Position aus der Uebersicht
    Position agg = new Position();
    agg.setUmrechnung(Umrechnung.zusammen(Arrays.asList(a, b)));
    pruefe("zusammengefasste Position traegt die gesetzten Angaben", agg.getWertOriginal() != null && "USD".equals(agg.getWertOriginal().getWaehrung()) && gleich("6275", agg.getWertOriginal().getZahl()));
    Position leer = new Position();
    leer.setUmrechnung(null);
    pruefe("gesetzt auf keine Angaben heisst: keine (auch wenn die Position selbst einen Kurs haette)", leer.getUmrechnung() == null);

    // Papiere ueber mehrere Depots in der Uebersicht
    Depot d1 = new Depot(21, "Depot Eins", "Bank Eins", Depot.QUELLE_FLEX, "EUR");
    Depot d2 = new Depot(22, "Depot Zwei", "Bank Zwei", Depot.QUELLE_FINTS, "EUR");
    Position u1 = bilde("104.5", "USD", usd.getWert().toPlainString(), "EUR", usd.getKursArt(), "2030-03-05");
    u1.setIsin("XX0000000002");
    Position u2 = bilde("100.0", "EUR", "800", "EUR", null, "2030-03-06");
    u2.setIsin("XX0000000001");
    Position b1 = bilde("98.5", "%", "985", "EUR", null, "2030-03-04");
    b1.setIsin("XX0000000005");
    Position b2 = bilde("98.7", "%", "987", "EUR", null, "2030-03-06");
    b2.setIsin("XX0000000005");
    Position eur1 = bilde("101.0", "EUR", "1010", "EUR", null, "2030-03-05");
    eur1.setIsin("XX0000000001");
    List<DepotStand> staende = new ArrayList<DepotStand>();
    staende.add(stand(d1, "2030-03-06", u1, eur1, b1));
    staende.add(stand(d2, "2030-03-06", u2, b2));
    Uebersicht ueb = Uebersicht.berechne(staende, F.parse("2030-03-07"));
    Position aggUsd = null, aggEur = null, aggAnleihe = null;
    for (Position q : ueb.getPapiere())
    {
      if ("XX0000000002".equals(q.getIsin()))
        aggUsd = q;
      else if ("XX0000000001".equals(q.getIsin()))
        aggEur = q;
      else if ("XX0000000005".equals(q.getIsin()))
        aggAnleihe = q;
    }
    pruefe("Uebersicht: USD-Papier traegt Kurs und Wert in USD", aggUsd != null && aggUsd.getKursOriginal() != null && aggUsd.getWertOriginal() != null
        && gleich("5225", aggUsd.getWertOriginal().getZahl()) && aggUsd.getKursInEuro() != null);
    pruefe("Uebersicht: Euro-Papier in zwei Depots: Kurs vom juengeren Depot (100), Wert 1810, nichts in Original", aggEur != null
        && gleich("100.0", aggEur.getKursInEuro()) && aggEur.getKursOriginal() == null && aggEur.getWertOriginal() == null && gleich("1810", aggEur.getWert()));
    pruefe("Uebersicht: Kurszeit ist die juengste (2030-03-06)", aggEur != null && F.format(aggEur.getKursZeit()).equals("2030-03-06"));
    pruefe("Uebersicht: Anleihe in zwei Depots: Kurs in Prozent vom juengeren Depot (98,7)", aggAnleihe != null && aggAnleihe.getKursOriginal() != null
        && "%".equals(aggAnleihe.getKursOriginal().getWaehrung()) && gleich("98.7", aggAnleihe.getKursOriginal().getZahl()) && aggAnleihe.getKursInEuro() == null);

    if (fehler == 0)
      System.out.println("UmrechnungTest: alles in Ordnung");
    else
    {
      System.out.println("UmrechnungTest: " + fehler + " Fehler");
      System.exit(1);
    }
  }
}
