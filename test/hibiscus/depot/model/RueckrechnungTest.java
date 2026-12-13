package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Test der Rueckrechnung mit erfundenen Daten.
 */
public class RueckrechnungTest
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

  private static Umsatz u(String tag, String isin, String wkn, String art, String menge, String kurs, String einheit) throws Exception
  {
    Umsatz u = new Umsatz();
    u.setTag(t(tag));
    u.setIsin(isin);
    u.setWkn(wkn);
    u.setName("Papier " + wkn);
    u.setArt(art);
    BigDecimal m = d(menge);
    u.setAenderung(art.equals("Kauf") ? m : m.negate());
    u.setKurs(d(kurs));
    u.setKursEinheit(einheit);
    u.setWaehrung("EUR");
    return u;
  }

  private static Position anker(String isin, String wkn, String stueck) throws Exception
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setWkn(wkn);
    p.setName("Papier " + wkn);
    p.setStueck(d(stueck));
    return p;
  }

  private static Position finde(List<Position> l, String wkn)
  {
    for (Position p : l)
    {
      if (wkn.equals(p.getWkn()))
        return p;
    }
    return null;
  }

  public static void main(String[] args) throws Exception
  {
    String A = "XX0000000001", B = "XX0000000002", C = "XX0000000003", D = "XX0000000004";
    Date ankerTag = t("2030-12-13");

    // Anker: A ohne ISIN (nur WKN), B mit ISIN
    List<Position> anker = new ArrayList<Position>();
    anker.add(anker(null, "WKNA", "3500"));
    anker.add(anker(B, "WKNB", "100.250"));

    List<Umsatz> ums = new ArrayList<Umsatz>();
    ums.add(u("2030-08-03", B, "WKNB", "Verkauf", "400", "150.0", "EUR"));
    ums.add(u("2030-08-11", A, "WKNA", "Kauf", "1000", "6.0", "EUR"));
    ums.add(u("2030-09-01", B, "WKNB", "Kauf", "0.250", "150.5", "EUR"));
    ums.add(u("2030-09-07", A, "WKNA", "Kauf", "500", "6.1", "EUR"));
    ums.add(u("2030-09-24", C, "WKNC", "Verkauf", "60", "98.0", "EUR"));
    ums.add(u("2030-10-02", A, "WKNA", "Kauf", "2000", "5.9", "EUR"));
    Umsatz anleihe = u("2030-11-24", D, "WKND", "Verkauf", "4000", "2.5", "%");
    ums.add(anleihe);
    ums.add(u("2030-12-20", A, "WKNA", "Kauf", "10", "6.5", "EUR")); // nach dem Anker: darf nicht zurueckgerechnet werden

    // ---- Monatsenden
    List<Date> me = Rueckrechnung.monatsenden(null, ankerTag, t("2030-08-03"));
    pruefe("vier Monatsenden", me.size() == 4 && F.format(me.get(0)).equals("2030-08-31") && F.format(me.get(3)).equals("2030-11-30"));
    pruefe("ab Mitte September", Rueckrechnung.monatsenden(t("2030-09-15"), ankerTag, t("2030-08-03")).size() == 3);
    pruefe("nicht vor dem ersten Umsatz", Rueckrechnung.monatsenden(t("2030-01-01"), ankerTag, t("2030-08-03")).size() == 4);
    pruefe("Anker-Monatsende zaehlt nicht", Rueckrechnung.monatsenden(null, t("2030-11-30"), t("2030-08-03")).size() == 3);
    pruefe("Schaltjahr", F.format(Rueckrechnung.monatsende(2032, 2)).equals("2032-02-29"));
    pruefe("ohne Umsaetze nichts", Rueckrechnung.monatsenden(null, ankerTag, null).size() == 0);

    // ---- 31.8.: A kauft nach, C und D sind noch drin
    Map<String, Kurs> kurse = new HashMap<String, Kurs>();
    Kurs kb = new Kurs();
    kb.setIsin(B);
    kb.setTag(t("2030-08-31"));
    kb.setKurs(d("149.5"));
    kb.setEinheit("EUR");
    kb.setQuelle("Manuell");
    kurse.put(Rueckrechnung.kursSchluessel(B, kb.getTag()), kb);

    List<String> hinweise = new ArrayList<String>();
    List<Position> aug = Rueckrechnung.berechne(anker, ankerTag, ums, t("2030-08-31"), kurse, hinweise);
    pruefe("31.8.: vier Positionen", aug.size() == 4);
    Position pa = finde(aug, "WKNA"), pb = finde(aug, "WKNB"), pc = finde(aug, "WKNC"), pd = finde(aug, "WKND");
    pruefe("31.8.: A 1000", pa != null && pa.getStueck().compareTo(d("1000")) == 0);
    pruefe("31.8.: A hat ISIN aus Umsatz", pa != null && A.equals(pa.getIsin()));
    pruefe("31.8.: B 100", pb != null && pb.getStueck().compareTo(d("100")) == 0);
    pruefe("31.8.: C war noch da", pc != null && pc.getStueck().compareTo(d("60")) == 0);
    pruefe("31.8.: D war noch da", pd != null && pd.getStueck().compareTo(d("4000")) == 0);
    pruefe("31.8.: Umsatz nach dem Anker nicht abgezogen", finde(Rueckrechnung.berechne(anker, ankerTag, ums, t("2030-11-30"), kurse, null), "WKNA")
        .getStueck().compareTo(d("3500")) == 0);

    // Kurse
    pruefe("A: Naeherung vom 07.09. (naechster Umsatz)", pa.getKurs().compareTo(d("6.1")) == 0 && pa.getKursArt().startsWith("N\u00e4herung")
        && pa.getKursArt().contains("07.09.2030"));
    pruefe("A: Wert 6100", pa.getWert().compareTo(d("6100.00")) == 0 && "EUR".equals(pa.getWertWaehrung()));
    pruefe("B: manueller Kurs hat Vorrang", pb.getKurs().compareTo(d("149.5")) == 0 && "Manuell".equals(pb.getKursArt())
        && pb.getWert().compareTo(d("14950.00")) == 0);
    pruefe("C: Naeherung", pc.getWert().compareTo(d("5880.00")) == 0);
    pruefe("D: Prozent, Nennwert", "%".equals(pd.getKursEinheit()) && "Nennwert".equals(pd.getBestandsart()));
    pruefe("D: Wert 100", pd.getWert().compareTo(d("100.00")) == 0);
    pruefe("Summe 27030", Auswertung.summe(aug).compareTo(d("27030.00")) == 0);
    pruefe("Stichtag und Quelle", t("2030-08-31").equals(pa.getStichtag()) && "Nachtrag".equals(pa.getQuelle()));

    // ---- 30.9.: C ist verkauft
    List<Position> sep = Rueckrechnung.berechne(anker, ankerTag, ums, t("2030-09-30"), kurse, hinweise);
    pruefe("30.9.: drei Positionen, C fehlt", sep.size() == 3 && finde(sep, "WKNC") == null);
    pruefe("30.9.: A 1500", finde(sep, "WKNA").getStueck().compareTo(d("1500")) == 0);
    pruefe("30.9.: B 100.25", finde(sep, "WKNB").getStueck().compareTo(d("100.25")) == 0);

    // ---- 30.11.: D ist verkauft
    List<Position> nov = Rueckrechnung.berechne(anker, ankerTag, ums, t("2030-11-30"), kurse, hinweise);
    pruefe("30.11.: zwei Positionen", nov.size() == 2);

    pruefe("keine Hinweise bei sauberen Daten", hinweise.size() == 0);

    // ---- Kurs ohne jede Grundlage: keine Naeherung, kein Wert
    List<Position> a2 = new ArrayList<Position>();
    a2.add(anker("XX0000000009", "WKNZ", "5"));
    List<Umsatz> keine = new ArrayList<Umsatz>();
    keine.add(u("2030-10-05", "XX0000000008", "WKNY", "Kauf", "1", "1.0", "EUR"));
    List<Position> ohne = Rueckrechnung.berechne(a2, ankerTag, keine, t("2030-11-30"), null, null);
    Position pz = finde(ohne, "WKNZ");
    pruefe("ohne Umsatz kein Kurs, kein Wert", pz != null && pz.getKurs() == null && pz.getWert() == null && "kein Kurs".equals(pz.getKursArt()));
    pruefe("ohne Kurs zaehlt als ohne Kurs", Auswertung.ohneKurs(ohne) == 1);

    // ---- Fremdwaehrung wird nicht umgerechnet
    List<Umsatz> usd = new ArrayList<Umsatz>();
    Umsatz uu = u("2030-10-05", "XX0000000009", "WKNZ", "Kauf", "5", "10.0", "USD");
    uu.setWaehrung("USD");
    usd.add(uu);
    pruefe("USD-Umsatz liefert keine Naeherung", finde(Rueckrechnung.berechne(a2, ankerTag, usd, t("2030-11-30"), null, null), "WKNZ").getKurs() == null);

    // ---- Unvollstaendige Umsaetze: negativer Bestand wird gemeldet und nicht angezeigt
    List<Position> a3 = new ArrayList<Position>();
    a3.add(anker("XX0000000007", "WKNX", "2"));
    List<Umsatz> u3 = new ArrayList<Umsatz>();
    u3.add(u("2030-10-05", "XX0000000007", "WKNX", "Kauf", "5", "1.0", "EUR"));
    List<String> h3 = new ArrayList<String>();
    List<Position> neg = Rueckrechnung.berechne(a3, ankerTag, u3, t("2030-09-30"), null, h3);
    pruefe("negativer Bestand wird nicht angezeigt", neg.size() == 0);
    pruefe("negativer Bestand wird gemeldet", h3.size() == 1 && h3.get(0).contains("negativ"));

    // ---- berechneWert
    Position w = new Position();
    w.setStueck(d("10"));
    w.setKurs(d("2.555"));
    w.setKursEinheit("EUR");
    Rueckrechnung.berechneWert(w);
    pruefe("Wert gerundet auf Cent", w.getWert().compareTo(d("25.55")) == 0);
    w.setKurs(null);
    Rueckrechnung.berechneWert(w);
    pruefe("ohne Kurs kein Wert", w.getWert() == null);

    // ---- Kurs vom Vortag (Wochenende) aus einer Kursquelle, mit Datum gekennzeichnet; zu alte Kurse zaehlen nicht
    List<Position> ankerE = new ArrayList<Position>();
    ankerE.add(anker(A, "WKNA", "10"));
    List<Umsatz> umsE = new ArrayList<Umsatz>();
    umsE.add(u("2030-10-01", A, "WKNA", "Kauf", "10", "50.0", "EUR"));
    Map<String, Kurs> ky = new HashMap<String, Kurs>();
    Kurs y1 = new Kurs();
    y1.setIsin(A);
    y1.setTag(t("2030-11-29"));
    y1.setKurs(d("55.5"));
    y1.setEinheit("EUR");
    y1.setQuelle("Yahoo");
    ky.put(Rueckrechnung.kursSchluessel(A, y1.getTag()), y1);
    Position sa = finde(Rueckrechnung.berechne(ankerE, ankerTag, umsE, t("2030-11-30"), ky, null), "WKNA");
    pruefe("Kurs vom Freitag fuer Samstag", sa.getKurs().compareTo(d("55.5")) == 0 && "Yahoo vom 29.11.2030".equals(sa.getKursArt()));
    pruefe("Kurs vom Freitag: Wert und Datum", sa.getWert().compareTo(d("555.00")) == 0 && F.format(sa.getKursZeit()).equals("2030-11-29"));
    Position se = finde(Rueckrechnung.berechne(ankerE, ankerTag, umsE, t("2030-11-29"), ky, null), "WKNA");
    pruefe("Kurs genau am Stichtag ohne Datumszusatz", "Yahoo".equals(se.getKursArt()) && se.getKurs().compareTo(d("55.5")) == 0);
    Kurs y2 = new Kurs();
    y2.setIsin(A);
    y2.setTag(t("2030-11-22"));
    y2.setKurs(d("54.0"));
    y2.setEinheit("EUR");
    y2.setQuelle("Yahoo");
    Map<String, Kurs> alt = new HashMap<String, Kurs>();
    alt.put(Rueckrechnung.kursSchluessel(A, y2.getTag()), y2);
    Position sz = finde(Rueckrechnung.berechne(ankerE, ankerTag, umsE, t("2030-11-30"), alt, null), "WKNA");
    pruefe("acht Tage alter Kurs zaehlt nicht, es bleibt die Naeherung", sz.getKurs().compareTo(d("50.0")) == 0 && sz.getKursArt().startsWith("N\u00e4herung"));

    // ---- Anleihe (Kurs in Prozent): ein gespeicherter Euro-Kurs wird uebergangen, ein Prozentkurs genommen
    final String BND = "XX00000000B1";
    List<Position> ankerB = new ArrayList<Position>();
    ankerB.add(anker(BND, "WKNB", "1000"));
    List<Umsatz> umsB = new ArrayList<Umsatz>();
    umsB.add(u("2030-10-01", BND, "WKNB", "Kauf", "1000", "98.0", "%"));
    Map<String, Kurs> kbnd = new HashMap<String, Kurs>();
    Kurs yb = new Kurs();
    yb.setIsin(BND);
    yb.setTag(t("2030-11-29"));
    yb.setKurs(d("8.5"));
    yb.setEinheit("EUR");
    yb.setQuelle("Yahoo");
    kbnd.put(Rueckrechnung.kursSchluessel(BND, yb.getTag()), yb);
    Position bz = finde(Rueckrechnung.berechne(ankerB, ankerTag, umsB, t("2030-11-29"), kbnd, null), "WKNB");
    pruefe("Anleihe: Euro-Kurs aus Yahoo wird uebergangen", bz.getKurs().compareTo(d("98.0")) == 0 && bz.getKursArt().startsWith("N\u00e4herung"));
    pruefe("Anleihe: Wert aus Nennwert und Prozentkurs", "%".equals(bz.getKursEinheit()) && bz.getWert().compareTo(d("980.00")) == 0);
    Kurs pbnd = new Kurs();
    pbnd.setIsin(BND);
    pbnd.setTag(t("2030-11-29"));
    pbnd.setKurs(d("99.5"));
    pbnd.setEinheit("%");
    pbnd.setQuelle("Manuell");
    kbnd.put(Rueckrechnung.kursSchluessel(BND, pbnd.getTag()), pbnd);
    Position bp = finde(Rueckrechnung.berechne(ankerB, ankerTag, umsB, t("2030-11-29"), kbnd, null), "WKNB");
    pruefe("Anleihe: gespeicherter Prozentkurs wird genommen", bp.getKurs().compareTo(d("99.5")) == 0 && "Manuell".equals(bp.getKursArt()));
    pruefe("Anleihe: Wert mit gespeichertem Prozentkurs", bp.getWert().compareTo(d("995.00")) == 0);
    // Anker mit Bestand als Nennwert, ohne Prozentkurs in den Umsaetzen: Euro-Kurs wird auch dann uebergangen
    List<Position> ankerN = new ArrayList<Position>();
    Position pn = anker(BND, "WKNB", "1000");
    pn.setBestandsart("Nennwert");
    ankerN.add(pn);
    List<Umsatz> umsN = new ArrayList<Umsatz>();
    umsN.add(u("2030-10-01", BND, "WKNB", "Kauf", "1000", "98.0", "EUR"));
    Map<String, Kurs> kn = new HashMap<String, Kurs>();
    kn.put(Rueckrechnung.kursSchluessel(BND, yb.getTag()), yb);
    Position bn = finde(Rueckrechnung.berechne(ankerN, ankerTag, umsN, t("2030-11-29"), kn, null), "WKNB");
    pruefe("Nennwert im Anker: Euro-Kurs wird uebergangen", bn.getKursArt().startsWith("N\u00e4herung"));

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in RueckrechnungTest");
      System.exit(1);
    }
    System.out.println("RueckrechnungTest: alles in Ordnung");
  }
}
