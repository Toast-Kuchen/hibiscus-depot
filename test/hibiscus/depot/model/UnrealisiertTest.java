package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.List;

import hibiscus.depot.io.FlexLeser;

/**
 * Test der Rechnung "nicht realisierter Gewinn" (gekaufte und verkaufte Positionen, Handelswaehrung, Euro, Prozent) und des Bestands
 * mit Kontraktfaktor, mit erfundenen Daten. Die Positionen stammen aus einem erfundenen Flex-Bericht, damit der Hinweistext des Imports
 * und das Lesen von Faktor und Wechselkurs zusammenpassen.
 */
public class UnrealisiertTest
{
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

  private static boolean gleich(String soll, BigDecimal ist)
  {
    return ist != null && d(soll).compareTo(ist) == 0;
  }

  /** Eine Position eines erfundenen Flex-Berichts, mit Einstandskurs je Stueck (bei Optionen je Aktie), wenn angegeben. */
  private static String pos(String art, String symbol, String waehrung, String fx, String menge, String mark, String wert, String mult, String kosten)
  {
    return "<OpenPosition accountId=\"U0000000\" currency=\"" + waehrung + "\" fxRateToBase=\"" + fx + "\" assetCategory=\"" + art
        + "\" symbol=\"" + symbol + "\" description=\"BEISPIEL " + symbol + "\" conid=\"1000\" multiplier=\"" + mult
        + "\" reportDate=\"20300305\" position=\"" + menge + "\" markPrice=\"" + mark + "\" positionValue=\"" + wert + "\""
        + (kosten != null ? " costBasisPrice=\"" + kosten + "\"" : "") + " levelOfDetail=\"SUMMARY\"/>";
  }

  private static Position eine(String positionXml) throws Exception
  {
    String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><FlexQueryResponse queryName=\"Beispiel\" type=\"AF\"><FlexStatements count=\"1\">"
        + "<FlexStatement accountId=\"U0000000\" fromDate=\"20300304\" toDate=\"20300305\" period=\"LastBusinessDay\" whenGenerated=\"20300306;010101\">"
        + "<EquitySummaryInBase><EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300305\" cash=\"1.00\" stock=\"2.00\" total=\"10050.50\"/></EquitySummaryInBase>"
        + "<OpenPositions>" + positionXml + "</OpenPositions></FlexStatement></FlexStatements></FlexQueryResponse>";
    List<Position> ps = FlexLeser.lies(xml).neuester().getPositionen();
    return ps.get(0);
  }

  public static void main(String[] args) throws Exception
  {
    // 1. Gekauft in Dollar: 50 Stueck zu 104,5 (Wert 5225 USD), Einstand 100 je Stueck = 5000 USD, Wechselkurs 0,92916
    Position kauf = eine(pos("STK", "ZZB", "USD", "0.92916", "50", "104.5", "5225", "1", "100"));
    Unrealisiert k = kauf.getUnrealisiert();
    pruefe("gekauft USD: Angaben da", k != null && !k.istVerkauft() && "USD".equals(k.getWaehrung()));
    pruefe("gekauft USD: Basis 5000", k != null && gleich("5000", k.getBasis()));
    pruefe("gekauft USD: Gewinn 225 USD", k != null && gleich("225", k.getGewinn()));
    pruefe("gekauft USD: 4,50 Prozent", k != null && gleich("4.50", k.getProzent()));
    pruefe("gekauft USD: Gewinn in Euro 225 mal 0,92916 = 209,06", k != null && gleich("209.06", k.getGewinnEuro()));
    pruefe("gekauft USD: Anzeige in Original gibt es (USD)", kauf.getUnrealOriginal() != null && "USD".equals(kauf.getUnrealOriginal().getWaehrung())
        && gleich("225", kauf.getUnrealOriginal().getZahl()) && gleich("209.06", kauf.getUnrealEuro()) && gleich("4.50", kauf.getUnrealProzent()));

    // 2. Gekauft mit Verlust
    Position minus = eine(pos("STK", "ZZB", "USD", "0.92916", "50", "104.5", "5225", "1", "110"));
    pruefe("gekauft mit Verlust: -275 USD und -4,76 Prozent (275 durch 5500, gerundet)", minus.getUnrealisiert() != null
        && gleich("-275", minus.getUnrealisiert().getGewinn()) && gleich("-5.00", minus.getUnrealisiert().getProzent()));

    // 3. Verkaufte Option: 2 Kontrakte, Praemie 4,0 je Aktie (also 400 je Kontrakt, 800 erhalten), Rueckkauf 2,5 je Aktie (500)
    Position opt = eine(pos("OPT", "ZZC", "USD", "0.8", "-2", "2.5", "-500", "100", "4.0"));
    Unrealisiert o = opt.getUnrealisiert();
    pruefe("Option verkauft: als verkauft erkannt", o != null && o.istVerkauft());
    pruefe("Option verkauft: Basis ist die erhaltene Praemie 800 (immer positiv)", o != null && gleich("800", o.getBasis()));
    pruefe("Option verkauft: Gewinn 800 minus 500 = 300 USD, positiv", o != null && gleich("300", o.getGewinn()));
    pruefe("Option verkauft: 37,50 Prozent der Praemie behalten", o != null && gleich("37.50", o.getProzent()));
    pruefe("Option verkauft: Gewinn in Euro 300 mal 0,8 = 240", o != null && gleich("240", o.getGewinnEuro()));
    pruefe("Option verkauft: der Wert der Position bleibt negativ (Rueckkaufwert)", gleich("-400", opt.getWert()));
    pruefe("Option: Faktor 100 aus dem Hinweistext, Bestand -2 sind -200 Stueck", gleich("100", Unrealisiert.faktor(opt))
        && opt.getBestandAnzeige().hatFaktor() && gleich("-200", opt.getBestandAnzeige().getGesamt()) && gleich("-2", opt.getBestandAnzeige().getStueck()));

    // 4. Das Vorzeichen des Einstandskurses spielt keine Rolle (der Bericht kann ihn bei Verkauften negativ liefern)
    Position negativ = eine(pos("OPT", "ZZC", "USD", "0.8", "-2", "2.5", "-500", "100", "-4.0"));
    pruefe("Einstandskurs mit anderem Vorzeichen: dasselbe Ergebnis", negativ.getUnrealisiert() != null && gleich("300", negativ.getUnrealisiert().getGewinn())
        && gleich("800", negativ.getUnrealisiert().getBasis()) && gleich("37.50", negativ.getUnrealisiert().getProzent()));

    // 5. Verkaufte Option im Verlust: Rueckkauf teurer als die Praemie
    Position verlust = eine(pos("OPT", "ZZC", "USD", "0.8", "-2", "2.5", "-500", "100", "1.0"));
    pruefe("Option verkauft im Verlust: Praemie 200, Rueckkauf 500: -300 USD und -150 Prozent", verlust.getUnrealisiert() != null
        && gleich("-300", verlust.getUnrealisiert().getGewinn()) && gleich("-150.00", verlust.getUnrealisiert().getProzent())
        && gleich("-240", verlust.getUnrealisiert().getGewinnEuro()));

    // 6. Option fast wertlos: fast die ganze Praemie behalten
    Position fast = eine(pos("OPT", "ZZC", "USD", "0.8", "-1", "0.1", "-10", "100", "1.0"));
    pruefe("Option fast wertlos: 90 USD Gewinn, 90 Prozent", fast.getUnrealisiert() != null && gleich("90", fast.getUnrealisiert().getGewinn())
        && gleich("90.00", fast.getUnrealisiert().getProzent()));

    // 7. Euro-Papier: Gewinn in Euro, keine Spalte in Original
    Position eur = eine(pos("STK", "ZZA", "EUR", "1", "10", "100", "1000", "1", "90"));
    pruefe("Euro-Papier: Gewinn 100 Euro, 11,11 Prozent, Wechselkurs 1", eur.getUnrealisiert() != null && gleich("100", eur.getUnrealEuro())
        && gleich("11.11", eur.getUnrealProzent()) && eur.getUnrealOriginal() == null && gleich("1", Umrechnung.von(eur).getWechselkurs()));

    // 8. Ohne Einstandskurs im Bericht: keine Angaben (nichts geschaetzt)
    Position ohne = eine(pos("STK", "ZZB", "USD", "0.92916", "50", "104.5", "5225", "1", null));
    pruefe("ohne Einstandskurs: keine Angaben", ohne.getUnrealisiert() == null && ohne.getUnrealEuro() == null && ohne.getUnrealOriginal() == null
        && ohne.getUnrealProzent() == null);

    // 9. Einstand 0: keine Basis, keine Prozent
    Position null0 = eine(pos("STK", "ZZB", "USD", "0.92916", "50", "104.5", "5225", "1", "0"));
    pruefe("Einstandskurs 0: keine Angaben", null0.getUnrealisiert() == null);

    // 10. Von Hand gebaute Positionen: Waehrung des Einstands passt nicht, Wert unbekannt, Widerspruch zum Bestand, Nennwert, Prozent
    Position a = hand("10", "104.5", "USD", "4854.86", "EUR", "IBKR-Berichtspreis, 5225.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.92916 EUR)", "100", "EUR", "Stueck");
    pruefe("Einstand in anderer Waehrung als der Kurs: keine Angaben", a.getUnrealisiert() == null);
    Position b = hand("10", "104.5", "USD", "4854.86", "EUR", null, "100", "USD", "Stueck");
    pruefe("Wert in Handelswaehrung unbekannt (kein Hinweistext): keine Angaben", b.getUnrealisiert() == null);
    Position c = hand("-1", "2.5", "USD", "400", "EUR", "IBKR-Berichtspreis, Faktor 100, 500.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.8 EUR)", "400", "USD", "Stueck");
    pruefe("verkauft, aber positiver Wert (500 USD): widerspricht dem Bestand: keine Angaben", c.getUnrealisiert() == null);
    Position e = hand("1", "2.5", "USD", "-400", "EUR", "IBKR-Berichtspreis, Faktor 100, -500.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.8 EUR)", "400", "USD", "Stueck");
    pruefe("gekauft, aber negativer Wert: widerspricht dem Bestand: keine Angaben", e.getUnrealisiert() == null);
    Position f = hand("10", "98.5", "%", "985", "EUR", null, "95", "%", "Nennwert");
    pruefe("Anleihe in Prozent (Nennwert): keine Angaben", f.getUnrealisiert() == null);
    Position f2 = hand("10", "104.5", "USD", "4854.86", "EUR", "IBKR-Berichtspreis, 5225.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.92916 EUR)", "100", "USD", "Nennwert");
    pruefe("Bestand als Nennwert (auch mit Waehrung): keine Angaben", f2.getUnrealisiert() == null);
    // Gegenprobe: dieselbe Position mit Stueckbestand rechnet (damit die beiden Faelle oben nicht aus anderem Grund leer sind)
    Position a2 = hand("10", "104.5", "USD", "4854.86", "EUR", "IBKR-Berichtspreis, 5225.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.92916 EUR)", "100", "USD", "Stueck");
    pruefe("Gegenprobe: gleiche Position mit Stueckbestand und passender Einstandswaehrung rechnet 4225 USD", a2.getUnrealisiert() != null
        && gleich("4225", a2.getUnrealisiert().getGewinn()));
    Position c2 = hand("-1", "2.5", "USD", "-400", "EUR", "IBKR-Berichtspreis, Faktor 100, -500.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.8 EUR)", "400", "USD", "Stueck");
    pruefe("Gegenprobe: verkauft mit negativem Wert rechnet -100 USD", c2.getUnrealisiert() != null && gleich("-100", c2.getUnrealisiert().getGewinn()));
    Position g = hand("0", "104.5", "USD", "0", "EUR", "IBKR-Berichtspreis, 0.00 USD zum IBKR-Kurs vom Berichtstag (1 USD = 0.92916 EUR)", "100", "USD", "Stueck");
    pruefe("Bestand 0: keine Angaben", g.getUnrealisiert() == null);
    pruefe("keine Position: keine Angaben", Unrealisiert.von(null) == null && Unrealisiert.faktor(null).compareTo(BigDecimal.ONE) == 0);

    // 11. Faktor aus dem Hinweistext
    pruefe("Faktor: Text ohne Faktor gibt 1", gleich("1", Unrealisiert.faktor(kauf)));
    Position h = hand("-1", "2.5", "USD", "-400", "EUR", "IBKR-Berichtspreis, Faktor 0, -500.00 USD", "400", "USD", "Stueck");
    pruefe("Faktor: 0 ist kein Faktor, es bleibt 1", gleich("1", Unrealisiert.faktor(h)));
    Position i = hand("-1", "2.5", "USD", "-400", "EUR", "IBKR-Berichtspreis, Faktor 1000, -500.00 USD", "400", "USD", "Stueck");
    pruefe("Faktor: 1000 wird gelesen", gleich("1000", Unrealisiert.faktor(i)));

    // 12. Bestand: Vergleich nach der Stueckzahl, nicht nach den Kontrakten
    BestandAnzeige x = new BestandAnzeige(d("-1"), d("100"));
    BestandAnzeige y = new BestandAnzeige(d("-50"), BigDecimal.ONE);
    pruefe("Bestand: -1 Kontrakt (-100 Stueck) ist kleiner als -50 Stueck", x.compareTo(y) < 0 && y.compareTo(x) > 0);
    pruefe("Bestand: ohne Faktor kein Zusatz, mit Faktor ja", !y.hatFaktor() && x.hatFaktor() && gleich("-100", x.getGesamt()));
    pruefe("Bestand: Faktor 0 oder keiner gilt als 1", new BestandAnzeige(d("5"), null).getFaktor().compareTo(BigDecimal.ONE) == 0
        && new BestandAnzeige(d("5"), BigDecimal.ZERO).getFaktor().compareTo(BigDecimal.ONE) == 0);
    pruefe("Bestand: ohne Bestand keine Anzeige", new Position().getBestandAnzeige() == null);

    // 13. Wechselkurs
    pruefe("Wechselkurs: USD aus dem Hinweistext", gleich("0.92916", Umrechnung.von(kauf).getWechselkurs()));
    Position ohneFx = hand("10", "104.5", "USD", "4854.86", "EUR", null, "100", "USD", "Stueck");
    pruefe("Wechselkurs: ohne Hinweistext unbekannt", Umrechnung.von(ohneFx).getWechselkurs() == null);

    if (fehler == 0)
      System.out.println("UnrealisiertTest: alles in Ordnung");
    else
    {
      System.out.println("UnrealisiertTest: " + fehler + " Fehler");
      System.exit(1);
    }
  }

  /** Eine Position von Hand: Bestand, Kurs, Kurseinheit, Wert (Euro), Wertwaehrung, Hinweistext, Einstandskurs, Einstandseinheit, Bestandsart. */
  private static Position hand(String stueck, String kurs, String einheit, String wert, String wertWaehrung, String art, String einstand, String einstandEinheit,
      String bestandsart)
  {
    Position p = new Position();
    p.setIsin("XX0000000009");
    p.setName("Beispiel");
    p.setStueck(d(stueck));
    p.setBestandsart(bestandsart);
    p.setKurs(d(kurs));
    p.setKursEinheit(einheit);
    p.setWert(d(wert));
    p.setWertWaehrung(wertWaehrung);
    p.setKursArt(art);
    p.setEinstandskurs(d(einstand));
    p.setEinstandEinheit(einstandEinheit);
    return p;
  }
}
