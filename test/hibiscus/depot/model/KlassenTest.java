package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import hibiscus.depot.io.FlexLeser;

/**
 * Test der Anlageklassen: Zuordnung aus den Quellen, Vorrang der Zuordnung von Hand, Sortierung, Summen je Klasse und die
 * Aufteilung der Kurve auf die Papiere. Alle Daten sind erfunden.
 */
public class KlassenTest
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

  private static Position pos(String isin, String name, String wert, String klasse)
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setName(name);
    p.setWert(wert != null ? d(wert) : null);
    p.setWertWaehrung(wert != null ? "EUR" : null);
    p.setKlasse(klasse);
    return p;
  }

  private static List<String> namen(List<Position> l)
  {
    List<String> r = new ArrayList<String>();
    for (Position p : l)
      r.add(p.getName());
    return r;
  }

  public static void main(String[] args) throws Exception
  {
    // ---- Die Klassen und ihre Reihenfolge
    Anlageklasse[] alle = Anlageklasse.values();
    pruefe("neun Klassen", alle.length == 9);
    pruefe("Bargeld zuerst, Nicht zugeordnet zuletzt", alle[0] == Anlageklasse.BARGELD && alle[8] == Anlageklasse.UNBEKANNT && Anlageklasse.UNBEKANNT.istUnbekannt());
    StringBuilder reihe = new StringBuilder();
    for (Anlageklasse k : alle)
      reihe.append(k.getName()).append('|');
    pruefe("Reihenfolge: " + reihe, "Bargeld|ETFs/Fonds|Aktien|Anleihen|Krypto|Optionsscheine|Optionen|Sonstiges|Nicht zugeordnet|".equals(reihe.toString()));
    boolean rund = true;
    for (Anlageklasse k : alle)
      rund &= Anlageklasse.ausName(k.getName()) == k && Anlageklasse.ausName(k.getName().toUpperCase()) == k;
    pruefe("jede Klasse ist ueber ihren Namen wiederzufinden", rund);
    pruefe("unbekannter Name ergibt null", Anlageklasse.ausName("Pfandbriefe") == null && Anlageklasse.ausName(null) == null);

    // ---- aus den Angaben der Quellen
    pruefe("TR STOCK = Aktien", Anlageklasse.ausQuelle("STOCK", null) == Anlageklasse.AKTIE);
    pruefe("TR FUND = ETFs/Fonds", Anlageklasse.ausQuelle("FUND", null) == Anlageklasse.ETF);
    pruefe("TR CRYPTO = Krypto", Anlageklasse.ausQuelle("CRYPTO", null) == Anlageklasse.KRYPTO);
    pruefe("TR BOND = Anleihen", Anlageklasse.ausQuelle("BOND", null) == Anlageklasse.ANLEIHE);
    pruefe("TR DERIVATIVE = Optionsscheine", Anlageklasse.ausQuelle("DERIVATIVE", null) == Anlageklasse.OPTIONSSCHEIN);
    pruefe("Flex STK ohne Unterart ist weder Aktie noch ETF (nichts raten)", Anlageklasse.ausQuelle("STK", null) == null && Anlageklasse.ausQuelle("STK", "") == null
        && Anlageklasse.ausQuelle("STK", "Unbekanntes") == null);
    pruefe("Flex STK mit Unterart Common, ADR, Preferred, REIT = Aktien", Anlageklasse.ausQuelle("STK", "COMMON") == Anlageklasse.AKTIE
        && Anlageklasse.ausQuelle("STK", "Common") == Anlageklasse.AKTIE && Anlageklasse.ausQuelle("STK", "ADR") == Anlageklasse.AKTIE
        && Anlageklasse.ausQuelle("STK", "PREFERRED") == Anlageklasse.AKTIE && Anlageklasse.ausQuelle("STK", "REIT") == Anlageklasse.AKTIE);
    pruefe("Flex STK mit Unterart ETF = ETFs/Fonds", Anlageklasse.ausQuelle("STK", "ETF") == Anlageklasse.ETF);
    pruefe("Flex OPT = Optionen, WAR = Optionsscheine, BOND = Anleihen", Anlageklasse.ausQuelle("OPT", null) == Anlageklasse.OPTION
        && Anlageklasse.ausQuelle("WAR", null) == Anlageklasse.OPTIONSSCHEIN && Anlageklasse.ausQuelle("BOND", null) == Anlageklasse.ANLEIHE);
    pruefe("Flex FUT = Sonstiges, CASH = Bargeld", Anlageklasse.ausQuelle("FUT", null) == Anlageklasse.SONSTIGES && Anlageklasse.ausQuelle("CASH", null) == Anlageklasse.BARGELD);
    pruefe("Bitpanda Cryptocurrency und Fiat", Anlageklasse.ausQuelle("Cryptocurrency", null) == Anlageklasse.KRYPTO && Anlageklasse.ausQuelle("fiat", null) == Anlageklasse.BARGELD);
    pruefe("Unbekanntes ergibt keine Klasse (wird nicht geraten)", Anlageklasse.ausQuelle("XYZ", null) == null && Anlageklasse.ausQuelle("", null) == null
        && Anlageklasse.ausQuelle(null, null) == null);
    pruefe("Yahoo EQUITY, ETF, MUTUALFUND, CRYPTOCURRENCY, OPTION", Anlageklasse.ausYahoo("EQUITY") == Anlageklasse.AKTIE && Anlageklasse.ausYahoo("ETF") == Anlageklasse.ETF
        && Anlageklasse.ausYahoo("mutualfund") == Anlageklasse.ETF && Anlageklasse.ausYahoo("CRYPTOCURRENCY") == Anlageklasse.KRYPTO
        && Anlageklasse.ausYahoo("OPTION") == Anlageklasse.OPTION);
    pruefe("Yahoo INDEX, CURRENCY, null: keine Klasse", Anlageklasse.ausYahoo("INDEX") == null && Anlageklasse.ausYahoo("CURRENCY") == null && Anlageklasse.ausYahoo(null) == null);

    // ---- Schluessel und Bargeld
    Position mitIsin = pos("DE0000000001", "A", "1", null);
    Position mitWkn = pos(null, "B", "1", null);
    mitWkn.setWkn("123456");
    Position nurName = pos(null, "C", "1", null);
    pruefe("Schluessel: ISIN, WKN, Name", "DE0000000001".equals(Klassen.schluessel(mitIsin)) && "WKN 123456".equals(Klassen.schluessel(mitWkn))
        && "Name C".equals(Klassen.schluessel(nurName)));
    pruefe("Name der Restzeile von IBKR stimmt mit dem des Lesers ueberein", Klassen.BARGELD_REST.equals(FlexLeser.REST_NAME));
    pruefe("Bargeldzeilen von TR, Bitpanda, IBKR werden erkannt", Klassen.istBargeldName(CsvQuelle.TRADE_REPUBLIC.getBargeldName())
        && Klassen.istBargeldName(CsvQuelle.BITPANDA.getBargeldName()) && Klassen.istBargeldName(FlexLeser.REST_NAME) && !Klassen.istBargeldName("Bargeldfonds X")
        && !Klassen.istBargeldName(null));
    Position barTr = pos(null, CsvQuelle.TRADE_REPUBLIC.getBargeldName(), "5", null);
    Position barKlasse = pos(null, "Irgendein Konto", "7", Anlageklasse.BARGELD.getName());
    List<Position> gemischt = new ArrayList<Position>();
    gemischt.add(mitIsin);
    gemischt.add(barTr);
    gemischt.add(barKlasse);
    gemischt.add(nurName);
    List<Position> ohneBar = Klassen.ohneBargeld(gemischt);
    pruefe("Bargeld: erkannt am Namen und an der Klasse des Lesers, ein Papier nicht", Klassen.istBargeld(barTr) && Klassen.istBargeld(barKlasse)
        && !Klassen.istBargeld(mitIsin) && !Klassen.istBargeld(nurName) && !Klassen.istBargeld(null));
    pruefe("Bargeld: ohneBargeld laesst die Papiere in ihrer Reihenfolge, die Eingabe bleibt, null ergibt leer",
        ohneBar.size() == 2 && ohneBar.get(0) == mitIsin && ohneBar.get(1) == nurName && gemischt.size() == 4 && Klassen.ohneBargeld(null).size() == 0);

    // ---- Vorrang: von Hand > Quelle > gespeicherte Automatik > Bargeld/Anleihe > nicht zugeordnet
    Map<String, Klassen.Zuordnung> gespeichert = new HashMap<String, Klassen.Zuordnung>();
    Position p = pos("DE0000000001", "Papier", "10", Anlageklasse.AKTIE.getName());
    pruefe("Klasse der Quelle gilt", Klassen.bestimme(p, null) == Anlageklasse.AKTIE);
    gespeichert.put("DE0000000001", new Klassen.Zuordnung(Anlageklasse.ETF, false));
    pruefe("gespeicherte Automatik schlaegt die Klasse der Quelle nicht", Klassen.bestimme(p, gespeichert) == Anlageklasse.AKTIE);
    p.setKlasse(null);
    pruefe("ohne Klasse der Quelle gilt die gespeicherte Automatik", Klassen.bestimme(p, gespeichert) == Anlageklasse.ETF);
    p.setKlasse(Anlageklasse.AKTIE.getName());
    gespeichert.put("DE0000000001", new Klassen.Zuordnung(Anlageklasse.KRYPTO, true));
    pruefe("von Hand gewaehlt schlaegt die Klasse der Quelle", Klassen.bestimme(p, gespeichert) == Anlageklasse.KRYPTO);
    Position geld = pos(null, CsvQuelle.TRADE_REPUBLIC.getBargeldName(), "5", null);
    pruefe("Bargeldzeile ohne Klasse ist Bargeld", Klassen.bestimme(geld, null) == Anlageklasse.BARGELD);
    Position anleihe = pos("DE0000000002", "Anleihe", "5", null);
    anleihe.setKursEinheit("%");
    pruefe("Kurs in Prozent ohne Klasse ist eine Anleihe", Klassen.bestimme(anleihe, null) == Anlageklasse.ANLEIHE);
    Position nennwert = pos("DE0000000003", "Anleihe 2", "5", null);
    nennwert.setBestandsart("Nennwert");
    pruefe("Bestand als Nennwert ohne Klasse ist eine Anleihe", Klassen.bestimme(nennwert, null) == Anlageklasse.ANLEIHE);
    Position nichts = pos("DE0000000004", "Aktien Fonds Bitcoin ETF Zertifikat", "5", null);
    pruefe("der Name allein ergibt keine Klasse", Klassen.bestimme(nichts, null) == Anlageklasse.UNBEKANNT);
    Position quelleUnbekannt = pos("DE0000000005", "X", "5", Anlageklasse.UNBEKANNT.getName());
    gespeichert.put("DE0000000005", new Klassen.Zuordnung(Anlageklasse.AKTIE, false));
    pruefe("\"Nicht zugeordnet\" der Quelle laesst der gespeicherten Automatik den Vorrang", Klassen.bestimme(quelleUnbekannt, gespeichert) == Anlageklasse.AKTIE);

    List<Position> liste = new ArrayList<Position>();
    liste.add(p);
    liste.add(geld);
    Klassen.setze(liste, gespeichert);
    pruefe("setze schreibt den Namen der Klasse in die Position", Anlageklasse.KRYPTO.getName().equals(p.getKlasse())
        && Anlageklasse.BARGELD.getName().equals(geld.getKlasse()));
    pruefe("klasseVon ohne Klasse ist Nicht zugeordnet", Klassen.klasseVon(pos("X", "X", "1", null)) == Anlageklasse.UNBEKANNT);

    // ---- Sortierung: erst Klasse, darin Wert absteigend, ohne Wert hinten, dann Name
    List<Position> s = new ArrayList<Position>();
    s.add(pos("I1", "Aktie klein", "10", "Aktien"));
    s.add(pos("I2", "Krypto", "500", "Krypto"));
    s.add(pos("I3", "Aktie gross", "300", "Aktien"));
    s.add(pos("I4", "Bargeld", "50", "Bargeld"));
    s.add(pos("I5", "Fonds", "20", "ETFs/Fonds"));
    s.add(pos("I6", "Rest", "900", null));
    s.add(pos("I7", "Aktie ohne Wert", null, "Aktien"));
    s.add(pos("I8", "Anleihe", "70", "Anleihen"));
    s.add(pos("I9", "Aktie A ohne Wert", null, "Aktien"));
    Klassen.sortiere(s);
    String erwartet = "[Bargeld, Fonds, Aktie gross, Aktie klein, Aktie A ohne Wert, Aktie ohne Wert, Anleihe, Krypto, Rest]";
    pruefe("Sortierung: " + namen(s), erwartet.equals(namen(s).toString()));

    // ---- Gruppen mit Summen
    List<Position> g = new ArrayList<Position>();
    Position a1 = pos("I1", "A1", "300", "Aktien");
    a1.setEinstandswert(d("200"));
    a1.setGewinn(d("100"));
    Position a2 = pos("I2", "A2", "100", "Aktien");
    a2.setEinstandswert(d("100"));
    a2.setGewinn(d("0"));
    Position a3 = pos("I3", "A3", "100", "Aktien");
    Position k1 = pos("I4", "K1", "500", "Krypto");
    g.add(a1);
    g.add(a2);
    g.add(a3);
    g.add(k1);
    List<Klassen.Gruppe> gr = Klassen.gruppiere(g);
    pruefe("zwei Gruppen, nur Klassen mit Papieren", gr.size() == 2 && gr.get(0).getKlasse() == Anlageklasse.AKTIE && gr.get(1).getKlasse() == Anlageklasse.KRYPTO);
    Position as = gr.get(0).getSumme();
    pruefe("Summe der Aktien 500, 3 Papiere", d("500").compareTo(as.getWert()) == 0 && gr.get(0).getPapiere().size() == 3 && "EUR".equals(as.getWertWaehrung()));
    pruefe("Anteil der Aktien 50 %, Krypto 50 %", d("50.00").compareTo(as.getAnteil()) == 0 && d("50.00").compareTo(gr.get(1).getSumme().getAnteil()) == 0);
    pruefe("Gewinn nur ueber Papiere mit Einstandskurs: 100 von 300 = 33,33 %", as.getGewinn() != null && d("100").compareTo(as.getGewinn()) == 0
        && d("33.33").compareTo(as.getGewinnProzent()) == 0);
    pruefe("Klasse ohne Einstandskurs hat keinen Gewinn", gr.get(1).getSumme().getGewinn() == null && gr.get(1).getSumme().getGewinnProzent() == null);

    // ---- Uebersicht ueber alle Depots: Klasse bleibt beim Zusammenfassen
    Depot d1 = new Depot();
    d1.setId(1);
    d1.setName("Eins");
    Depot d2 = new Depot();
    d2.setId(2);
    d2.setName("Zwei");
    DepotStand s1 = new DepotStand(d1);
    s1.setWaehrung("EUR");
    s1.setSumme(d("100"));
    s1.setAbgerufen(t("2030-03-01"));
    s1.setPositionen(new ArrayList<Position>());
    Position u1 = pos("DE0000000009", "Gemeinsam", "60", null);
    u1.setStueck(d("1"));
    s1.getPositionen().add(u1);
    Position u1b = pos("DE0000000008", "Krypto 1", "40", "Krypto");
    u1b.setStueck(d("1"));
    s1.getPositionen().add(u1b);
    DepotStand s2 = new DepotStand(d2);
    s2.setWaehrung("EUR");
    s2.setSumme(d("200"));
    s2.setAbgerufen(t("2030-03-01"));
    s2.setPositionen(new ArrayList<Position>());
    Position u2 = pos("DE0000000009", "Gemeinsam", "200", "Aktien");
    u2.setStueck(d("2"));
    s2.getPositionen().add(u2);
    List<DepotStand> staende = new ArrayList<DepotStand>();
    staende.add(s1);
    staende.add(s2);
    Uebersicht u = Uebersicht.berechne(staende, t("2030-03-02"));
    List<Position> pap = u.getPapiere();
    pruefe("Uebersicht: zwei Papiere, Aktien vor Krypto trotz kleinerem Wert: " + namen(pap), pap.size() == 2 && "Gemeinsam".equals(pap.get(0).getName())
        && "Krypto 1".equals(pap.get(1).getName()));
    pruefe("Uebersicht: das Papier in zwei Depots hat die bekannte Klasse (nicht die leere des ersten Depots)", Anlageklasse.AKTIE.getName().equals(pap.get(0).getKlasse())
        && d("260").compareTo(pap.get(0).getWert()) == 0);

    // ---- Aufteilung und gefilterte Kurve
    Aufteilung au = new Aufteilung();
    au.add(t("2030-03-01"), "AAA", Anlageklasse.AKTIE, d("100"));
    au.add(t("2030-03-01"), "BBB", Anlageklasse.KRYPTO, d("50"));
    au.add(t("2030-03-01"), "GELD", Anlageklasse.BARGELD, d("25"));
    au.add(t("2030-03-02"), "AAA", Anlageklasse.AKTIE, d("110"));
    au.add(t("2030-03-02"), "AAA", Anlageklasse.AKTIE, d("1"));
    au.leererTag(t("2030-03-04"));
    pruefe("Aufteilung: Tage", au.hat(t("2030-03-01")) && au.hat(t("2030-03-04")) && !au.hat(t("2030-03-03")) && au.anzahlTage() == 3);
    pruefe("Aufteilung: Summe aller Teile am ersten Tag 175", d("175").compareTo(au.summe(t("2030-03-01"), null)) == 0);
    pruefe("Aufteilung: dasselbe Papier am selben Tag wird addiert", d("111").compareTo(au.summe(t("2030-03-02"), null)) == 0 && au.teile(t("2030-03-02")).size() == 1);
    pruefe("Aufteilung: leerer Tag ist 0, nicht unbekannt", au.hat(t("2030-03-04")) && au.summe(t("2030-03-04"), null).signum() == 0);

    List<Punkt> staendeP = new ArrayList<Punkt>();
    staendeP.add(new Punkt(t("2030-03-01"), d("175")));
    staendeP.add(new Punkt(t("2030-03-02"), d("111")));
    staendeP.add(new Punkt(t("2030-03-03"), d("999")));
    Entwicklung ent = Entwicklung.aus(null, staendeP, au);
    pruefe("Entwicklung: Punkte unveraendert", ent.getPunkte().size() == 3 && d("999").compareTo(ent.getPunkte().get(2).getWert()) == 0);
    Predicate<Aufteilung.Teil> alleSichtbar = new Predicate<Aufteilung.Teil>()
    {
      public boolean test(Aufteilung.Teil x)
      {
        return true;
      }
    };
    Entwicklung.Gefiltert alles = ent.gefiltert(alleSichtbar);
    pruefe("alle sichtbar: dieselben Summen wie die Staende (wo Positionen bekannt sind)", alles.getPunkte().size() == 2
        && d("175").compareTo(alles.getPunkte().get(0).getWert()) == 0 && d("111").compareTo(alles.getPunkte().get(1).getWert()) == 0);
    pruefe("ein Stand ohne Positionen (Stand von Hand) faellt heraus und wird gezaehlt", alles.getOhneAufteilung() == 1);
    Entwicklung.Gefiltert ohneGeld = ent.gefiltert(new Predicate<Aufteilung.Teil>()
    {
      public boolean test(Aufteilung.Teil x)
      {
        return x.getKlasse() != Anlageklasse.BARGELD;
      }
    });
    pruefe("ohne Bargeld: 150 und 111", ohneGeld.getPunkte().size() == 2 && d("150").compareTo(ohneGeld.getPunkte().get(0).getWert()) == 0
        && d("111").compareTo(ohneGeld.getPunkte().get(1).getWert()) == 0);
    Entwicklung.Gefiltert nurKrypto = ent.gefiltert(new Predicate<Aufteilung.Teil>()
    {
      public boolean test(Aufteilung.Teil x)
      {
        return "BBB".equals(x.getSchluessel());
      }
    });
    pruefe("nur BBB: 50 und 0 (am zweiten Tag nicht im Bestand)", nurKrypto.getPunkte().size() == 2 && d("50").compareTo(nurKrypto.getPunkte().get(0).getWert()) == 0
        && nurKrypto.getPunkte().get(1).getWert().signum() == 0);
    Entwicklung.Gefiltert nichts2 = ent.gefiltert(new Predicate<Aufteilung.Teil>()
    {
      public boolean test(Aufteilung.Teil x)
      {
        return false;
      }
    });
    pruefe("nichts angekreuzt: 0 an den Tagen mit Positionen", nichts2.getPunkte().size() == 2 && nichts2.getPunkte().get(0).getWert().signum() == 0);

    // ---- Aufteilung aus der berechneten Tageskurve, ein Stand ersetzt die Rechnung an seinem Tag
    String A = "XX0000000AAA", B = "XX0000000BBB";
    Position pa = new Position();
    pa.setIsin(A);
    pa.setName("Papier A");
    pa.setStueck(d("100"));
    pa.setKlasse(Anlageklasse.AKTIE.getName());
    List<Position> anker = new ArrayList<Position>();
    anker.add(pa);
    List<Umsatz> ums = new ArrayList<Umsatz>();
    ums.add(umsatz("2030-03-01", B, "Kauf", "10", "50"));
    ums.add(umsatz("2030-03-02", A, "Kauf", "100", "10"));
    ums.add(umsatz("2030-03-04", B, "Verkauf", "10", "52"));
    Map<String, Kurs> kurse = new HashMap<String, Kurs>();
    for (int tag = 1; tag <= 5; ++tag)
    {
      kurs(kurse, A, "2030-03-0" + tag, "10");
      kurs(kurse, B, "2030-03-0" + tag, "50");
    }
    Tageskurve.Ergebnis erg = Tageskurve.berechne(anker, t("2030-03-05"), ums, kurse, null);
    Aufteilung ta = erg.getAufteilung();
    pruefe("Tageskurve: Aufteilung am 3.3. mit A (100 mal 10) und B (10 mal 50)", ta.hat(t("2030-03-03")) && d("1500").compareTo(ta.summe(t("2030-03-03"), null)) == 0);
    boolean aKlasse = false;
    boolean bKlasse = false;
    for (Aufteilung.Teil x : ta.teile(t("2030-03-03")))
    {
      if (A.equals(x.getSchluessel()))
        aKlasse = x.getKlasse() == Anlageklasse.AKTIE;
      if (B.equals(x.getSchluessel()))
        bKlasse = x.getKlasse() == Anlageklasse.UNBEKANNT;
    }
    pruefe("Tageskurve: A hat die Klasse des Ankers, das verkaufte B ist nicht zugeordnet", aKlasse && bKlasse);
    pruefe("Tageskurve: die Summe der Aufteilung ist der Punkt der Kurve", d("1500").compareTo(punktAm(erg.getPunkte(), "2030-03-03").getWert()) == 0);
    Aufteilung standAu = new Aufteilung();
    standAu.add(t("2030-03-03"), A, Anlageklasse.AKTIE, d("1200"));
    List<Punkt> st = new ArrayList<Punkt>();
    st.add(new Punkt(t("2030-03-03"), d("1200")));
    Entwicklung kombi = Entwicklung.aus(erg, st, standAu);
    pruefe("Entwicklung: am Tag des Standes gilt dessen Aufteilung", d("1200").compareTo(kombi.getAufteilung().summe(t("2030-03-03"), null)) == 0);
    pruefe("Entwicklung: an den anderen Tagen die der Rechnung (2.3.: 1500, 5.3.: 1000)", d("1500").compareTo(kombi.getAufteilung().summe(t("2030-03-02"), null)) == 0
        && d("1000").compareTo(kombi.getAufteilung().summe(t("2030-03-05"), null)) == 0);
    Entwicklung ohneStandAu = Entwicklung.aus(erg, st, null);
    pruefe("Stand ohne Positionen ersetzt die Aufteilung der Rechnung nicht durch eine falsche: der Tag fehlt in der gefilterten Kurve",
        !ohneStandAu.getAufteilung().hat(t("2030-03-03")) && ohneStandAu.gefiltert(alleSichtbar).getOhneAufteilung() == 1);

    if (fehler == 0)
      System.out.println("KlassenTest: alles in Ordnung");
    else
    {
      System.out.println(fehler + " Fehler in KlassenTest");
      System.exit(1);
    }
  }

  private static Umsatz umsatz(String tag, String isin, String art, String menge, String kurs) throws Exception
  {
    Umsatz u = new Umsatz();
    u.setTag(t(tag));
    u.setIsin(isin);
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

  private static Punkt punktAm(List<Punkt> l, String tag) throws Exception
  {
    for (Punkt p : l)
    {
      if (F.format(p.getTag()).equals(tag))
        return p;
    }
    return new Punkt(t(tag), BigDecimal.ZERO);
  }
}
