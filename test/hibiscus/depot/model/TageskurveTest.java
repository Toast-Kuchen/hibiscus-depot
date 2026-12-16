package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Test der Tagesreihe und der Betragseingabe mit erfundenen Daten.
 */
public class TageskurveTest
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

  private static Date t(String s) throws Exception
  {
    return F.parse(s);
  }

  private static Umsatz u(String tag, String isin, String art, String menge, String kurs) throws Exception
  {
    Umsatz u = new Umsatz();
    u.setTag(t(tag));
    u.setIsin(isin);
    u.setWkn("W" + isin.substring(isin.length() - 3));
    u.setName("Papier " + isin);
    u.setArt(art);
    BigDecimal m = d(menge);
    u.setAenderung(art.equals("Kauf") ? m : m.negate());
    u.setKurs(d(kurs));
    u.setKursEinheit("EUR");
    u.setWaehrung("EUR");
    return u;
  }

  private static void kurs(Map<String, Kurs> m, String isin, String tag, String wert) throws Exception
  {
    Kurs k = new Kurs();
    k.setIsin(isin);
    k.setTag(t(tag));
    k.setKurs(d(wert));
    k.setEinheit("EUR");
    k.setQuelle("Test");
    m.put(Rueckrechnung.kursSchluessel(isin, k.getTag()), k);
  }

  private static Punkt am(List<Punkt> l, String tag) throws Exception
  {
    for (Punkt p : l)
    {
      if (F.format(p.getTag()).equals(tag))
        return p;
    }
    return null;
  }

  public static void main(String[] args) throws Exception
  {
    String A = "XX0000000AAA", B = "XX0000000BBB";

    // Anker am 2030-03-10: 100 Stueck A. Am 2030-03-05 wurden 40 von A gekauft (davor 60), B wurde am 2030-03-07 komplett verkauft.
    Position pa = new Position();
    pa.setIsin(A);
    pa.setWkn("WAAA");
    pa.setName("Papier A");
    pa.setStueck(d("100"));
    List<Position> anker = new ArrayList<Position>();
    anker.add(pa);

    List<Umsatz> ums = new ArrayList<Umsatz>();
    ums.add(u("2030-03-01", B, "Kauf", "10", "50"));
    ums.add(u("2030-03-02", A, "Kauf", "60", "10"));
    ums.add(u("2030-03-05", A, "Kauf", "40", "11"));
    ums.add(u("2030-03-07", B, "Verkauf", "10", "52"));

    Map<String, Kurs> kurse = new HashMap<String, Kurs>();
    // A hat an jedem Tag einen Kurs, ausser am 2030-03-09 und 2030-03-10 (Wochenende: letzter Kurs bis sieben Tage davor gilt)
    for (int tag = 1; tag <= 8; ++tag)
      kurs(kurse, A, "2030-03-0" + tag, "10." + tag);
    // B hat Kurse nur vom 2030-03-03 bis 2030-03-06 (am 2030-03-01 und -02 fehlt einer, und ist B im Bestand)
    kurs(kurse, B, "2030-03-03", "50");
    kurs(kurse, B, "2030-03-04", "51");
    kurs(kurse, B, "2030-03-05", "51.5");
    kurs(kurse, B, "2030-03-06", "52");
    kurs(kurse, B, "2030-03-07", "52.5");

    Tageskurve.Ergebnis e = Tageskurve.berechne(anker, t("2030-03-10"), ums, kurse, null);
    pruefe("zehn Tage geprueft", e.getTage() == 10);
    pruefe("1.3.: B im Bestand ohne Kurs, Tag fehlt", am(e.getPunkte(), "2030-03-01") == null);
    pruefe("2.3.: B ohne Kurs (kein Kurs vom Tag, auch keiner davor), Tag fehlt", am(e.getPunkte(), "2030-03-02") == null);
    pruefe("zwei Tage ohne Kurs gezaehlt", e.getTageOhneKurs() == 2);

    // 3.3.: A 60 mal 10.3 = 618, B 10 mal 50 = 500 -> 1118
    Punkt p3 = am(e.getPunkte(), "2030-03-03");
    pruefe("3.3. vorhanden", p3 != null);
    pruefe("3.3.: 618 + 500", p3 != null && p3.getWert().compareTo(d("1118.00")) == 0);

    // 5.3.: A 100 mal 10.5 = 1050, B 10 mal 51.5 = 515 -> 1565
    Punkt p5 = am(e.getPunkte(), "2030-03-05");
    pruefe("5.3.: A 100 Stueck nach dem Kauf", p5 != null && p5.getWert().compareTo(d("1565.00")) == 0);

    // 7.3.: B verkauft am 7.3. -> am 7.3. nicht mehr im Bestand; A 100 mal 10.7 = 1070
    Punkt p7 = am(e.getPunkte(), "2030-03-07");
    pruefe("7.3.: B ist verkauft", p7 != null && p7.getWert().compareTo(d("1070.00")) == 0);

    // 9.3. und 10.3.: letzter Kurs von A (8.3. = 10.8) gilt, A 100 mal 10.8 = 1080
    Punkt p9 = am(e.getPunkte(), "2030-03-09"), p10 = am(e.getPunkte(), "2030-03-10");
    pruefe("9.3.: Kurs vom Vortag", p9 != null && p9.getWert().compareTo(d("1080.00")) == 0);
    pruefe("10.3. (Ankertag)", p10 != null && p10.getWert().compareTo(d("1080.00")) == 0);
    pruefe("aufsteigend", e.getPunkte().get(0).getTag().before(e.getPunkte().get(e.getPunkte().size() - 1).getTag()));

    // ab-Datum
    // Die Aufteilung der berechneten Tage kennt den Bestand (Grundlage der Performance): am 2030-03-10 sind es 100 Stueck A
    boolean mengeDa = false;
    for (Aufteilung.Teil tt : e.getAufteilung().teile(t("2030-03-10")))
      if (A.equals(tt.getSchluessel()) && tt.getMenge() != null && tt.getMenge().compareTo(d("100")) == 0)
        mengeDa = true;
    pruefe("Aufteilung der berechneten Tage hat die Menge (100 Stueck A am 10.3.)", mengeDa);
    Tageskurve.Ergebnis ab = Tageskurve.berechne(anker, t("2030-03-10"), ums, kurse, t("2030-03-08"));
    pruefe("ab 8.3.: drei Tage", ab.getTage() == 3 && ab.getPunkte().size() == 3);
    // ein ab-Datum vor dem ersten Umsatz beginnt am ersten Umsatz
    pruefe("ab vor dem ersten Umsatz: beginnt am 1.3.", Tageskurve.berechne(anker, t("2030-03-10"), ums, kurse, t("2030-01-01")).getTage() == 10);

    // negativer Bestand (die Umsaetze passen nicht zum Anker): die Tage davor fehlen und werden gezaehlt
    List<Umsatz> luecke = new ArrayList<Umsatz>();
    luecke.add(u("2030-03-05", A, "Kauf", "1", "11"));
    luecke.add(u("2030-03-08", A, "Kauf", "200", "11")); // 200 gekauft, der Anker hat nur 100: davor waere der Bestand negativ
    Tageskurve.Ergebnis neg = Tageskurve.berechne(anker, t("2030-03-10"), luecke, kurse, null);
    pruefe("negativer Bestand: drei Tage gezaehlt", neg.getTageNegativ() == 3);
    pruefe("negativer Bestand: drei Punkte bleiben", neg.getPunkte().size() == 3);

    // leere Eingaben
    pruefe("ohne Umsaetze leer", Tageskurve.berechne(anker, t("2030-03-10"), new ArrayList<Umsatz>(), kurse, null).getPunkte().size() == 0);
    pruefe("ohne Anker leer", Tageskurve.berechne(null, null, null, null, null).getPunkte().size() == 0);

    // Staende ueber die Rechnung legen
    List<Punkt> staende = new ArrayList<Punkt>();
    staende.add(new Punkt(t("2030-03-05"), d("9999")));
    staende.add(new Punkt(t("2030-02-28"), d("500")));
    List<Punkt> mit = Tageskurve.mitStaenden(e.getPunkte(), staende);
    pruefe("Stand ersetzt Rechnung am selben Tag", am(mit, "2030-03-05").getWert().compareTo(d("9999")) == 0);
    pruefe("Stand ohne Rechnung kommt dazu, vorne", F.format(mit.get(0).getTag()).equals("2030-02-28"));
    pruefe("nach Tag sortiert und ohne Doppelte", mit.size() == e.getPunkte().size() + 1);

    // ---- Entwicklung (Staende und gerechnete Tage zusammen)
    Entwicklung en = Entwicklung.aus(e, staende);
    pruefe("Entwicklung: Punkte wie mitStaenden", en.getPunkte().size() == mit.size());
    pruefe("Entwicklung: gerechnete und fehlende Tage kommen von der Tageskurve",
        en.getTageGerechnet() == e.getPunkte().size() && en.getTageOhneKurs() == e.getTageOhneKurs() && en.getTageNegativ() == e.getTageNegativ());
    Entwicklung nurStaende = Entwicklung.aus(null, staende);
    pruefe("Entwicklung ohne Tageskurve: nur die Staende", nurStaende.getPunkte().size() == 2 && nurStaende.getTageGerechnet() == 0);
    Entwicklung leer = Entwicklung.aus(null, null);
    pruefe("Entwicklung ohne alles: leer", leer.getPunkte().size() == 0 && leer.getTageOhneKurs() == 0);

    // ---- Betrag
    pruefe("94.780,83", Betrag.lese("94.780,83").compareTo(d("94780.83")) == 0);
    pruefe("94780,83", Betrag.lese("94780,83").compareTo(d("94780.83")) == 0);
    pruefe("94780.83", Betrag.lese("94780.83").compareTo(d("94780.83")) == 0);
    pruefe("94,780.83 (englisch)", Betrag.lese("94,780.83").compareTo(d("94780.83")) == 0);
    pruefe("mit Leerzeichen und EUR", Betrag.lese(" 1 234,50 EUR ").compareTo(d("1234.50")) == 0);
    pruefe("mit Eurozeichen", Betrag.lese("1.234,5 \u20ac").compareTo(d("1234.5")) == 0);
    pruefe("Tausenderpunkt allein", Betrag.lese("94.780").compareTo(d("94780")) == 0);
    pruefe("Dezimalpunkt allein", Betrag.lese("0.5").compareTo(d("0.5")) == 0);
    pruefe("ganze Zahl", Betrag.lese("5000").compareTo(d("5000")) == 0);
    pruefe("negativ", Betrag.lese("-12,5").compareTo(d("-12.5")) == 0);
    pruefe("leer", Betrag.lese("  ") == null && Betrag.lese(null) == null);
    pruefe("Buchstaben", Betrag.lese("abc") == null && Betrag.lese("12a") == null);
    pruefe("mehrere Kommas", Betrag.lese("1,2,3") == null);
    pruefe("1.2.3", Betrag.lese("1.2.3") == null);
    pruefe("zwei Dezimalzeichen", Betrag.lese("1.2,3,4") == null);

    // ---- Zeitraum
    pruefe("Seit Jahresbeginn", F.format(Zeitraum.JAHRESBEGINN.von(t("2030-12-13"))).equals("2030-01-01"));
    pruefe("Seit Jahresbeginn am 1.1.", F.format(Zeitraum.JAHRESBEGINN.von(t("2030-01-01"))).equals("2030-01-01"));
    pruefe("5 Jahre", F.format(Zeitraum.FUENF_JAHRE.von(t("2030-12-13"))).equals("2025-12-13"));
    pruefe("Reihenfolge der Knoepfe", Zeitraum.values()[3] == Zeitraum.JAHRESBEGINN && Zeitraum.values()[5] == Zeitraum.FUENF_JAHRE
        && Zeitraum.values()[6] == Zeitraum.ALLES);

    System.out.println(fehler == 0 ? "TageskurveTest: alles in Ordnung" : "TageskurveTest: " + fehler + " Fehler");
    if (fehler > 0)
      System.exit(1);
  }
}
