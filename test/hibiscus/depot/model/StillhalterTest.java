package hibiscus.depot.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import hibiscus.depot.io.FlexLeser;

/**
 * Test der Stillhalter-Information (verkaufte Optionen, Strike, Put oder Call, Verfall, gebundenes Kapital), mit erfundenen Daten.
 * Ein Teil der Positionen kommt aus einem erfundenen Flex-Bericht, damit Beschreibung, Faktor und Wechselkurs so ankommen wie im Betrieb.
 */
public class StillhalterTest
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

  private static boolean gleich(String soll, BigDecimal ist)
  {
    return ist != null && new BigDecimal(soll).compareTo(ist) == 0;
  }

  private static String pos(String art, String beschreibung, String waehrung, String fx, String menge, String mark, String wert, String mult)
  {
    return "<OpenPosition accountId=\"U0000000\" currency=\"" + waehrung + "\" fxRateToBase=\"" + fx + "\" assetCategory=\"" + art
        + "\" symbol=\"ABC   301220P00100000\" description=\"" + beschreibung + "\" conid=\"1000\" multiplier=\"" + mult
        + "\" reportDate=\"20300305\" position=\"" + menge + "\" markPrice=\"" + mark + "\" positionValue=\"" + wert + "\" levelOfDetail=\"SUMMARY\"/>";
  }

  private static List<Position> bericht(String... positionen) throws Exception
  {
    StringBuilder sb = new StringBuilder();
    for (String p : positionen)
      sb.append(p);
    String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><FlexQueryResponse queryName=\"Beispiel\" type=\"AF\"><FlexStatements count=\"1\">"
        + "<FlexStatement accountId=\"U0000000\" fromDate=\"20300304\" toDate=\"20300305\" period=\"LastBusinessDay\" whenGenerated=\"20300306;010101\">"
        + "<EquitySummaryInBase><EquitySummaryByReportDateInBase accountId=\"U0000000\" currency=\"EUR\" reportDate=\"20300305\" cash=\"1.00\" stock=\"2.00\" total=\"10050.50\"/></EquitySummaryInBase>"
        + "<OpenPositions>" + sb + "</OpenPositions></FlexStatement></FlexStatements></FlexQueryResponse>";
    return FlexLeser.lies(xml).neuester().getPositionen();
  }

  /** Eine Position ohne Flex-Bericht, nur mit Name, Bestand und, wenn angegeben, Klasse und Hinweistext. */
  private static Position direkt(String name, String stueck, String klasse, String kursArt)
  {
    Position p = new Position();
    p.setName(name);
    p.setStueck(new BigDecimal(stueck));
    p.setKlasse(klasse);
    p.setKursArt(kursArt);
    return p;
  }

  public static void main(String[] args) throws Exception
  {
    // 1) Aus einem Flex-Bericht: verkaufter Put in Dollar, verkaufter Call, gekaufter Put, eine Aktie
    List<Position> ps = bericht(
        pos("OPT", "ABC 20DEC30 100 P", "USD", "0.92916", "-2", "1.5", "-300", "100"),
        pos("OPT", "ABC 20DEC30 110 C", "USD", "0.92916", "-1", "2", "-200", "100"),
        pos("OPT", "XYZ 19JUN30 50 P", "USD", "0.92916", "3", "1", "300", "100"),
        pos("STK", "ABC INC", "USD", "0.92916", "-5", "10", "-50", "1"));
    List<Stillhalter.Eintrag> l = Stillhalter.sammeln(ps);
    pruefe("Bericht: nur die zwei verkauften Optionen (nicht der gekaufte Put, nicht die Aktie)", l.size() == 2);
    Stillhalter.Eintrag put = l.get(0);
    pruefe("Put: Basiswert, Art, Strike, Verfall, Kontrakte, Faktor, Waehrung", "ABC".equals(put.getBasiswert()) && put.isPut() && gleich("100", put.getStrike()) && LocalDate.of(2030, 12, 20).equals(put.getVerfall())
        && gleich("2", put.getKontrakte()) && gleich("100", put.getFaktor()) && "USD".equals(put.getWaehrung()));
    pruefe("Put: Volumen = Strike mal Faktor mal Kontrakte = 20000 USD, in Euro mit dem Wechselkurs des Berichts (18583,20)", gleich("20000", put.getVolumen()) && gleich("18583.20", put.getVolumenEuro()));
    pruefe("Call: erkannt als Call mit Strike 110, steht hinter dem Put (gleicher Verfall, hoeherer Strike)", !l.get(1).isPut() && gleich("110", l.get(1).getStrike()));
    pruefe("Summe: nur Puts zaehlen, der Call nicht", gleich("18583.20", Stillhalter.summePutsEuro(l)) && Stillhalter.ohneEuro(l) == 0);

    // 2) In Euro: Wechselkurs 1
    List<Stillhalter.Eintrag> le = Stillhalter.sammeln(bericht(pos("OPT", "ABC 20DEC30 12.5 P", "EUR", "1", "-4", "0.1", "-40", "100")));
    pruefe("Euro-Option: Strike mit Dezimalpunkt, Volumen 5000 EUR", le.size() == 1 && gleich("12.5", le.get(0).getStrike()) && gleich("5000", le.get(0).getVolumenEuro()) && "EUR".equals(le.get(0).getWaehrung()));

    // 3) Schreibweisen der Beschreibung
    Stillhalter.Eintrag a = Stillhalter.von(direkt("ABC 20DEC30 12,5 P", "-1", null, "Faktor 100"));
    pruefe("Strike mit Komma", a != null && gleich("12.5", a.getStrike()) && gleich("1250", a.getVolumen()));
    a = Stillhalter.von(direkt("ABC 20DEC2030 100 P", "-1", "Optionen", "Faktor 100"));
    pruefe("Jahr vierstellig, Klasse Optionen", a != null && LocalDate.of(2030, 12, 20).equals(a.getVerfall()));
    a = Stillhalter.von(direkt("BRK B 5JAN31 450 C", "-1", null, "Faktor 100"));
    pruefe("Basiswert mit Leerzeichen, Tag einstellig, Call, Verfall im naechsten Jahr", a != null && "BRK B".equals(a.getBasiswert()) && !a.isPut() && LocalDate.of(2031, 1, 5).equals(a.getVerfall()));
    a = Stillhalter.von(direkt("ABC 20dec30 100 p (Weekly)", "-1", null, "Faktor 100"));
    pruefe("Klein geschrieben, mit Zusatz dahinter", a != null && a.isPut() && LocalDate.of(2030, 12, 20).equals(a.getVerfall()));
    a = Stillhalter.von(direkt("ABC 20DEC30 100 P [ABC   301220P00100000 100]", "-3", null, null));
    pruefe("Mit Optionskuerzel dahinter: Faktor 100 daraus, auch ohne Hinweistext", a != null && gleich("100", a.getFaktor()) && gleich("30000", a.getVolumen()) && a.getVolumenEuro() == null);
    a = Stillhalter.von(direkt("ABC 20DEC30 100 P [ABC   301220P00100000 100]", "-3", null, "Faktor 10"));
    pruefe("Der Faktor aus dem Hinweistext des Imports gilt vor dem im Kuerzel", a != null && gleich("10", a.getFaktor()));
    a = Stillhalter.von(direkt("ABC   301220P00100000", "-1", "Optionen", "Faktor 100"));
    pruefe("Nur das Optionskuerzel (Symbol statt Beschreibung): Basiswert, Put, Strike 100, Verfall", a != null && "ABC".equals(a.getBasiswert()) && a.isPut() && gleich("100", a.getStrike()) && LocalDate.of(2030, 12, 20).equals(a.getVerfall()));
    a = Stillhalter.von(direkt("ABC301220C00012500", "-1", null, "Faktor 100"));
    pruefe("Kuerzel ohne Leerzeichen, Call, Strike 12,5", a != null && "ABC".equals(a.getBasiswert()) && !a.isPut() && gleich("12.5", a.getStrike()));
    a = Stillhalter.von(direkt("ABC 20DEC30 100 P", "-1", null, null));
    pruefe("Ohne bekannten Faktor: Eintrag da, Volumen leer (es wird nichts geschaetzt)", a != null && a.getFaktor() == null && a.getVolumen() == null && a.getVolumenEuro() == null);

    // 4) Was kein Eintrag ist
    pruefe("gekaufte Option: kein Eintrag", Stillhalter.von(direkt("ABC 20DEC30 100 P", "2", null, "Faktor 100")) == null && Stillhalter.von(direkt("ABC 20DEC30 100 P", "0", null, "Faktor 100")) == null);
    pruefe("andere Klasse als Option: kein Eintrag", Stillhalter.von(direkt("ABC 20DEC30 100 P", "-1", "Aktien", "Faktor 100")) == null);
    String[] unlesbar = {"ABC 31FEB30 100 P", "ABC 20XXX30 100 P", "ABC 20DEC30 0 P", "ABC 20DEC30 100 X", "ABC 20DEC30 100 PUT", "ABC AG", "", "   ", "20DEC30 100 P", "ABC 20DEC30 abc P", "ABC 20DEC30 -5 P",
        "ABC 20DEC30 100"};
    int abgelehnt = 0;
    for (String u : unlesbar)
    {
      if (Stillhalter.von(direkt(u, "-1", null, "Faktor 100")) == null)
        ++abgelehnt;
    }
    pruefe("unlesbare Beschreibungen ergeben keinen Eintrag (" + abgelehnt + " von " + unlesbar.length + ")", abgelehnt == unlesbar.length);
    Position ohneName = new Position();
    ohneName.setStueck(new BigDecimal("-1"));
    Position ohneStueck = new Position();
    ohneStueck.setName("ABC 20DEC30 100 P");
    pruefe("fehlender Name, fehlender Bestand, null: kein Eintrag, kein Absturz", Stillhalter.von(ohneName) == null && Stillhalter.von(ohneStueck) == null && Stillhalter.von(null) == null
        && Stillhalter.sammeln(null).isEmpty() && Stillhalter.sammeln(new ArrayList<Position>()).isEmpty());
    StringBuilder lang = new StringBuilder();
    for (int i = 0; i < 80; ++i)
      lang.append('X');
    a = Stillhalter.von(direkt(lang + " 20DEC30 100 P", "-1", null, "Faktor 100"));
    pruefe("sehr langer Basiswert wird gekuerzt", a != null && a.getBasiswert().length() == 40);

    // 5) Reihenfolge, Summen, ohne Euro
    List<Position> mix = new ArrayList<Position>();
    mix.add(direkt("ZZZ 20JAN31 10 P", "-1", null, "Faktor 100"));
    mix.add(direkt("AAA 20DEC30 200 P", "-1", null, "Faktor 100"));
    mix.add(direkt("AAA 20DEC30 100 C", "-1", null, "Faktor 100"));
    mix.add(direkt("AAA 20DEC30 100 P", "-1", null, "Faktor 100"));
    mix.add(direkt("BBB 20DEC30 5 P", "-1", null, null));
    mix.add(direkt("AAB 20FEB31 10 P", "-1", null, "Faktor 100"));
    List<Stillhalter.Eintrag> sm = Stillhalter.sammeln(mix);
    StringBuilder reihe = new StringBuilder();
    for (Stillhalter.Eintrag e : sm)
      reihe.append(e.getBasiswert()).append(e.getStrike().toPlainString()).append(e.isPut() ? "P" : "C").append(' ');
    pruefe("Reihenfolge: Verfall, dann Basiswert, dann Strike, bei gleichem Strike erst der Put (" + reihe + ")", "AAA100P AAA100C AAA200P BBB5P ZZZ10P AAB10P ".equals(reihe.toString()));
    pruefe("ohne Wechselkurs kein Euro-Volumen: alle sechs ohne Euro, davon fuenf Puts gezaehlt", Stillhalter.ohneEuro(sm) == 5 && gleich("0", Stillhalter.summePutsEuro(sm)));

    if (fehler > 0)
    {
      System.out.println(fehler + " Pruefung(en) fehlgeschlagen");
      System.exit(1);
    }
    System.out.println("StillhalterTest: alles in Ordnung");
  }
}
