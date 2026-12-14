package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Test der Uebersicht ueber alle Depots mit erfundenen Daten.
 */
public class UebersichtTest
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

  private static Position pos(String isin, String name, String stueck, String wert, String einstandskurs)
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setName(name);
    p.setStueck(d(stueck));
    p.setBestandsart("St\u00fcck");
    if (wert != null)
    {
      p.setWert(d(wert));
      p.setWertWaehrung("EUR");
    }
    if (einstandskurs != null)
    {
      p.setEinstandskurs(d(einstandskurs));
      p.setEinstandEinheit("EUR");
    }
    return p;
  }

  private static DepotStand stand(Depot depot, String tag, String waehrung, String summe, int ohneKurs, Position... ps) throws Exception
  {
    DepotStand ds = new DepotStand(depot);
    if (tag != null)
      ds.setAbgerufen(F.parse(tag));
    ds.setWaehrung(waehrung);
    ds.setSumme(summe != null ? d(summe) : null);
    ds.setOhneKurs(ohneKurs);
    List<Position> list = new ArrayList<Position>();
    for (Position p : ps)
      list.add(p);
    ds.setPositionen(list);
    return ds;
  }

  public static void main(String[] args) throws Exception
  {
    Date jetzt = F.parse("2030-03-20");
    List<DepotStand> in = new ArrayList<DepotStand>();

    Depot a = new Depot(11, "Depot Alpha", "Bank Alpha", Depot.QUELLE_FINTS, "EUR");
    in.add(stand(a, "2030-03-19", "EUR", "1000.00", 0,
        pos("XX0000000101", "Beispiel Welt ETF", "10", "600.00", "50"),
        pos("XX0000000102", "Beispiel Aktie", "5", "400.00", null)));

    Depot b = new Depot(Depot.ID_IBKR, "Depot Beta", "Bank Beta", Depot.QUELLE_FLEX, "USD");
    Position usd = pos("XX0000000103", "Beispiel US-Aktie", "2", "300.00", null);
    usd.setWertWaehrung("USD");
    in.add(stand(b, "2030-03-19", "USD", "300.00", 0, usd));

    Depot c = new Depot(Depot.ID_TRADE_REPUBLIC, "Depot Gamma", "Bank Gamma", Depot.QUELLE_MANUELL, "EUR");
    in.add(stand(c, null, null, null, 0));

    Depot dd = new Depot(12, "Depot Delta", "Bank Delta", Depot.QUELLE_FINTS, "EUR");
    in.add(stand(dd, "2030-03-01", "EUR", "200.00", 1,
        pos("XX0000000101", "Beispiel Welt ETF", "4", "200.00", "37.5"),
        pos("XX0000000104", "Beispiel ohne Kurs", "3", null, null)));

    Depot e = new Depot(13, "Depot Epsilon", "Bank Epsilon", Depot.QUELLE_FINTS, "EUR");
    in.add(stand(e, null, null, null, 0));

    Uebersicht u = Uebersicht.berechne(in, jetzt);

    pruefe("fuenf Zeilen", u.getZeilen().size() == 5);
    pruefe("Gesamtwert 1200", u.getSumme() != null && d("1200.00").compareTo(u.getSumme()) == 0 && "EUR".equals(u.getWaehrung()));
    pruefe("zwei Depots in der Summe", u.getAnzahlInSumme() == 2);

    Uebersicht.Zeile za = u.getZeilen().get(0);
    pruefe("Alpha: in Summe, Anteil 83,33", za.isInSumme() && d("83.33").compareTo(za.getAnteil()) == 0 && za.getHinweis() == null);
    Uebersicht.Zeile zb = u.getZeilen().get(1);
    pruefe("Beta: nicht in Summe wegen Waehrung", !zb.isInSumme() && zb.getAnteil() == null && zb.getHinweis().contains("USD")
        && d("300.00").compareTo(zb.getWert()) == 0);
    Uebersicht.Zeile zc = u.getZeilen().get(2);
    pruefe("Gamma: kein Abruf, Quelle nicht eingerichtet", !zc.isInSumme() && zc.getWert() == null && zc.getHinweis().contains("nicht eingerichtet"));
    Uebersicht.Zeile zd = u.getZeilen().get(3);
    pruefe("Delta: in Summe, Anteil 16,67", zd.isInSumme() && d("16.67").compareTo(zd.getAnteil()) == 0);
    pruefe("Delta: Hinweis ohne Kurs und alter Stand", zd.getHinweis().contains("ohne Kurs") && zd.getHinweis().contains("\u00e4lter als"));
    Uebersicht.Zeile ze = u.getZeilen().get(4);
    pruefe("Epsilon (FinTS): noch kein Abruf", !ze.isInSumme() && ze.getHinweis().contains("noch kein Abruf"));
    pruefe("Hinweise fuer vier Depots", u.getHinweise().size() == 4);

    // Papiere nach ISIN
    List<Position> pap = u.getPapiere();
    pruefe("drei Papiere (ETF zusammengefasst)", pap.size() == 3);
    Position etf = pap.get(0);
    pruefe("ETF zuerst, Bestand 14, Wert 800", "XX0000000101".equals(etf.getIsin()) && d("14").compareTo(etf.getStueck()) == 0
        && d("800.00").compareTo(etf.getWert()) == 0);
    pruefe("ETF in beiden Depots", "Depot Alpha, Depot Delta".equals(etf.getDepot()));
    pruefe("ETF Anteil 66,67", d("66.67").compareTo(etf.getAnteil()) == 0);
    pruefe("ETF Einstandswert 650, Gewinn 150 (23,08 %)", d("650.00").compareTo(etf.getEinstandswert()) == 0
        && d("150.00").compareTo(etf.getGewinn()) == 0 && d("23.08").compareTo(etf.getGewinnProzent()) == 0);
    Position aktie = pap.get(1);
    pruefe("Aktie als zweites, Anteil 33,33, kein Einstand", "XX0000000102".equals(aktie.getIsin()) && d("33.33").compareTo(aktie.getAnteil()) == 0
        && aktie.getEinstandswert() == null && aktie.getGewinn() == null);
    Position ohne = pap.get(2);
    pruefe("Papier ohne Kurs zuletzt, ohne Wert", "XX0000000104".equals(ohne.getIsin()) && ohne.getWert() == null && ohne.getAnteil() == null);
    pruefe("US-Papier aus dem USD-Depot fehlt", !"XX0000000103".equals(pap.get(0).getIsin()) && !"XX0000000103".equals(pap.get(1).getIsin())
        && !"XX0000000103".equals(pap.get(2).getIsin()));

    // Gewinn gesamt: nur die beiden ETF-Zeilen haben Einstandskurs
    Auswertung.GewinnSumme g = u.getGewinn();
    pruefe("Gewinn gesamt ueber zwei Positionen von vier", g != null && g.anzahl == 2 && g.von == 4);
    pruefe("Einstandswert 650, Gewinn 150", g != null && d("650.00").compareTo(g.einstandswert) == 0 && d("150.00").compareTo(g.gewinn) == 0);

    // Verteilung nach Depots
    pruefe("zwei Positionen fuer die Depot-Verteilung", u.getProDepot().size() == 2);
    pruefe("Depot-Verteilung Alpha 83,33", d("83.33").compareTo(u.getProDepot().get(0).getAnteil()) == 0);

    // Papier mit teilweise fehlendem Kurs wird gekennzeichnet
    List<DepotStand> in2 = new ArrayList<DepotStand>();
    in2.add(stand(a, "2030-03-19", "EUR", "600.00", 0, pos("XX0000000101", "Beispiel Welt ETF", "10", "600.00", null)));
    in2.add(stand(dd, "2030-03-19", "EUR", null, 1, pos("XX0000000101", "Beispiel Welt ETF", "4", null, null)));
    Uebersicht u2 = Uebersicht.berechne(in2, jetzt);
    pruefe("Depot ohne Summe: nicht in Summe, Hinweis", u2.getAnzahlInSumme() == 1 && !u2.getZeilen().get(1).isInSumme()
        && u2.getZeilen().get(1).getHinweis().contains("keine Summe"));
    pruefe("nur das Depot in der Summe liefert Papiere", u2.getPapiere().size() == 1 && d("10").compareTo(u2.getPapiere().get(0).getStueck()) == 0);

    // Kein Depot zaehlt: keine Summe
    List<DepotStand> in3 = new ArrayList<DepotStand>();
    in3.add(stand(c, null, null, null, 0));
    Uebersicht u3 = Uebersicht.berechne(in3, jetzt);
    pruefe("ohne Depot in der Summe: keine Summe, keine Papiere", u3.getSumme() == null && u3.getWaehrung() == null
        && u3.getPapiere().size() == 0 && u3.getGewinn() == null && u3.getProDepot().size() == 0);

    // Keine Depots
    Uebersicht u4 = Uebersicht.berechne(new ArrayList<DepotStand>(), jetzt);
    pruefe("keine Depots: leer", u4.getZeilen().size() == 0 && u4.getSumme() == null);

    // Unterschiedliche Bestandsart: Bestand wird nicht addiert
    List<DepotStand> in5 = new ArrayList<DepotStand>();
    Position anl1 = pos("XX0000000105", "Beispiel Anleihe", "1000", "980.00", null);
    anl1.setBestandsart("Nennwert");
    in5.add(stand(a, "2030-03-19", "EUR", "980.00", 0, anl1));
    in5.add(stand(dd, "2030-03-19", "EUR", "10.00", 0, pos("XX0000000105", "Beispiel Anleihe", "1", "10.00", null)));
    Uebersicht u5 = Uebersicht.berechne(in5, jetzt);
    pruefe("verschiedene Bestandsarten: kein Bestand, Wert 990", u5.getPapiere().size() == 1 && u5.getPapiere().get(0).getStueck() == null
        && d("990.00").compareTo(u5.getPapiere().get(0).getWert()) == 0);

    // Flex-Depot (Interactive Brokers): ein Stand nur mit Nettovermoegen zaehlt mit, ohne Stand zaehlt es nicht
    Depot fx = new Depot(Depot.ID_IBKR, "Interactive Brokers", "Interactive Brokers", Depot.QUELLE_FLEX, "EUR");
    List<DepotStand> in6 = new ArrayList<DepotStand>();
    in6.add(stand(a, "2030-03-19", "EUR", "1000.00", 0, pos("XX0000000101", "Beispiel Welt ETF", "10", "1000.00", null)));
    in6.add(stand(fx, "2030-03-19", "EUR", "3000.00", 0));
    Uebersicht u6 = Uebersicht.berechne(in6, jetzt);
    pruefe("Flex nur mit Summe: zaehlt mit, Gesamtwert 4000", u6.getZeilen().get(1).isInSumme() && u6.getSumme() != null
        && d("4000.00").compareTo(u6.getSumme()) == 0 && u6.getAnzahlInSumme() == 2);
    pruefe("Flex nur mit Summe: Anteil 75 und Hinweis", d("75.00").compareTo(u6.getZeilen().get(1).getAnteil()) == 0
        && u6.getZeilen().get(1).getHinweis().contains("ohne Positionen"));
    pruefe("Flex nur mit Summe: keine Papiere aus diesem Depot", u6.getPapiere().size() == 1);
    List<DepotStand> in7 = new ArrayList<DepotStand>();
    in7.add(stand(fx, null, null, null, 0));
    Uebersicht u7 = Uebersicht.berechne(in7, jetzt);
    pruefe("Flex ohne Abruf: noch kein Abruf, zaehlt nicht", !u7.getZeilen().get(0).isInSumme() && u7.getZeilen().get(0).getHinweis().contains("noch kein Abruf")
        && u7.getSumme() == null);
    // Ein FinTS-Stand mit Positionen ohne Summe (gemischte Waehrung) bleibt "keine Summe", nicht "noch kein Abruf"
    List<DepotStand> in8 = new ArrayList<DepotStand>();
    in8.add(stand(a, "2030-03-19", null, null, 0, pos("XX0000000101", "Beispiel Welt ETF", "10", "1000.00", null)));
    pruefe("Positionen ohne Summe: Hinweis keine Summe", !Uebersicht.berechne(in8, jetzt).getZeilen().get(0).isInSumme()
        && Uebersicht.berechne(in8, jetzt).getZeilen().get(0).getHinweis().contains("keine Summe"));

    pruefe("ohne Angabe zum Bargeld: keine Bargeld-Summe", u6.getBargeld() == null);

    // Bargeld: steht nicht im Gesamtwert; die Summe der Depots in der Summe wird daneben gezeigt
    List<DepotStand> in9 = new ArrayList<DepotStand>();
    DepotStand b1 = stand(new Depot(21, "Depot Eta", "Bank Eta", Depot.QUELLE_CSV, "EUR"), "2030-03-19", "EUR", "800.00", 0,
        pos("XX0000000101", "Beispiel Welt ETF", "10", "800.00", null));
    b1.setBargeld(d("200.00"));
    DepotStand b2 = stand(new Depot(22, "Depot Theta", "Bank Theta", Depot.QUELLE_FLEX, "EUR"), "2030-03-19", "EUR", "500.00", 0);
    DepotStand b3 = stand(new Depot(23, "Depot Iota", "Bank Iota", Depot.QUELLE_CSV, "EUR"), "2030-03-19", "EUR", "100.00", 0,
        pos("XX0000000101", "Beispiel Welt ETF", "1", "100.00", null));
    b3.setBargeld(d("-30.00"));
    DepotStand b4 = stand(new Depot(24, "Depot Kappa", "Bank Kappa", Depot.QUELLE_CSV, "USD"), "2030-03-19", "USD", "50.00", 0,
        pos("XX0000000101", "Beispiel Welt ETF", "1", "50.00", null));
    b4.setBargeld(d("10.00"));
    in9.add(b1);
    in9.add(b2);
    in9.add(b3);
    in9.add(b4);
    Uebersicht u9 = Uebersicht.berechne(in9, jetzt);
    pruefe("Bargeld: Gesamtwert ist die Summe ohne Bargeld (800 + 500 + 100)", u9.getSumme() != null && d("1400.00").compareTo(u9.getSumme()) == 0 && u9.getAnzahlInSumme() == 3);
    pruefe("Bargeld: Summe daneben 170, ein Depot ohne Angabe und eines in Fremdwaehrung zaehlen nicht", u9.getBargeld() != null && d("170.00").compareTo(u9.getBargeld()) == 0);
    pruefe("Bargeld: ein Depot ohne Positionen und ohne Angabe zum Bargeld hat den Hinweis, nur Summe", u9.getZeilen().get(1).getHinweis() != null
        && u9.getZeilen().get(1).getHinweis().contains("ohne Positionen"));
    DepotStand b5 = stand(new Depot(25, "Depot Lambda", "Bank Lambda", Depot.QUELLE_CSV, "EUR"), "2030-03-19", "EUR", "0.00", 0);
    b5.setBargeld(d("100.00"));
    Uebersicht u10 = Uebersicht.berechne(java.util.Arrays.asList(b5), jetzt);
    pruefe("Bargeld: ein Depot nur mit Bargeld zaehlt mit 0 und hat keinen Hinweis 'ohne Positionen'", u10.getZeilen().get(0).isInSumme()
        && u10.getZeilen().get(0).getWert().signum() == 0 && u10.getZeilen().get(0).getHinweis() == null);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in UebersichtTest");
      System.exit(1);
    }
    System.out.println("UebersichtTest: alles in Ordnung");
  }
}
