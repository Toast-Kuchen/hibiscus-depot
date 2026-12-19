package hibiscus.depot.model;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Test des Plans fuer "Kurse aller Depots holen" (erfundene Daten).
 */
public class KursPlanTest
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

  private static Papier papier(String isin, String name, boolean imDepot, String letzterUmsatz, boolean anleihe) throws Exception
  {
    Papier p = new Papier();
    p.setIsin(isin);
    p.setName(name);
    p.setImDepot(imDepot);
    p.setLetzterUmsatz(letzterUmsatz == null ? null : F.parse(letzterUmsatz));
    p.setAnleihe(anleihe);
    return p;
  }

  private static KursPlan.DepotPapiere depot(int id, String fruehester, Papier... papiere) throws Exception
  {
    List<Papier> l = new ArrayList<Papier>();
    for (Papier p : papiere)
      l.add(p);
    return new KursPlan.DepotPapiere(id, fruehester == null ? null : F.parse(fruehester), l);
  }

  private static List<KursPlan.DepotPapiere> liste(KursPlan.DepotPapiere... d)
  {
    List<KursPlan.DepotPapiere> l = new ArrayList<KursPlan.DepotPapiere>();
    for (KursPlan.DepotPapiere x : d)
      l.add(x);
    return l;
  }

  private static KursPlan.Eintrag finde(KursPlan plan, String isin)
  {
    for (KursPlan.Eintrag e : plan.getArbeit())
    {
      if (e.getIsin().equals(isin))
        return e;
    }
    return null;
  }

  private static String tag(Date d)
  {
    return F.format(d);
  }

  public static void main(String[] args) throws Exception
  {
    Date heute = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2030-06-15 12:30:00");

    // 1) Ein Papier in zwei Depots steht einmal im Plan, mit dem frueheren Anfang; Vorlauf sieben Tage
    KursPlan p1 = KursPlan.plane(liste(
        depot(1, "2030-02-10", papier("XX0000000001", "Beispiel Welt ETF", true, null, false)),
        depot(2, "2030-01-20", papier("XX0000000001", "Beispiel Welt ETF", true, null, false), papier("XX0000000002", "Beispiel Aktie", true, null, false))),
        null, null, false, heute);
    pruefe("zwei Papiere im Plan (eines davon doppelt)", p1.getArbeit().size() == 2 && p1.keineArbeit() == null);
    KursPlan.Eintrag e1 = finde(p1, "XX0000000001");
    pruefe("Anfang ist der fruehere, sieben Tage davor", e1 != null && tag(e1.getVon()).equals("2030-01-13"));
    pruefe("Ende ist heute (Beginn des Tages)", tag(e1.getBis()).equals("2030-06-15") && e1.getBis().equals(F.parse("2030-06-15")));
    pruefe("Anfang des zweiten Papiers nur aus seinem Depot", tag(finde(p1, "XX0000000002").getVon()).equals("2030-01-13"));
    pruefe("nichts ausgelassen, keine Anleihen, jedes Depot hat einen Anfang", p1.getAusgelassen() == 0 && p1.getAnleihen() == 0 && p1.getDepotsOhneAnfang() == 0);

    // 2) Das genannte Datum ersetzt den fruehesten Stand fuer alle Depots
    KursPlan p2 = KursPlan.plane(liste(depot(1, "2030-02-10", papier("XX0000000001", "A", true, null, false)),
        depot(2, null, papier("XX0000000002", "B", true, null, false))), null, F.parse("2030-04-01"), false, heute);
    pruefe("genanntes Datum gilt fuer beide Depots, auch fuer das ohne Stand", p2.getArbeit().size() == 2 && p2.getDepotsOhneAnfang() == 0
        && tag(finde(p2, "XX0000000001").getVon()).equals("2030-03-25") && tag(finde(p2, "XX0000000002").getVon()).equals("2030-03-25"));

    // 3) Depot ohne Stand und ohne Datum: ohne Anfang, bleibt aussen vor
    KursPlan p3 = KursPlan.plane(liste(depot(1, "2030-02-10", papier("XX0000000001", "A", true, null, false)),
        depot(2, null, papier("XX0000000002", "B", true, null, false))), null, null, false, heute);
    pruefe("Depot ohne Anfang zaehlt und bleibt aussen vor", p3.getArbeit().size() == 1 && p3.getDepotsOhneAnfang() == 1 && finde(p3, "XX0000000002") == null);
    KursPlan p3b = KursPlan.plane(liste(depot(2, null, papier("XX0000000002", "B", true, null, false))), null, null, false, heute);
    pruefe("nur Depots ohne Anfang: keine Arbeit, der Satz nennt das Datum", p3b.getArbeit().size() == 0 && p3b.keineArbeit() != null && p3b.keineArbeit().contains("Datum"));
    KursPlan p3c = KursPlan.plane(liste(), null, null, false, heute);
    pruefe("keine Depots: keine Arbeit", p3c.getArbeit().size() == 0 && p3c.keineArbeit() != null);

    // 4) Anleihen werden nicht geholt und einmal gezaehlt; Papiere ohne ISIN oder mit "~" auch nicht
    KursPlan p4 = KursPlan.plane(liste(
        depot(1, "2030-02-10", papier("XX0000000010", "Beispiel Anleihe", true, null, true), papier("XX0000000001", "Aktie", true, null, false),
            papier(null, "ohne ISIN", true, null, false), papier("", "leer", true, null, false), papier("~abc123", "Option ohne ISIN", true, null, false)),
        depot(2, "2030-02-10", papier("XX0000000010", "Beispiel Anleihe", true, null, true))), null, null, false, heute);
    pruefe("Anleihe, leere und synthetische ISIN nicht im Plan", p4.getArbeit().size() == 1 && finde(p4, "XX0000000001") != null);
    pruefe("Anleihe zaehlt einmal, auch wenn sie in zwei Depots liegt", p4.getAnleihen() == 1 && p4.getAusgelassen() == 0);
    KursPlan p4b = KursPlan.plane(liste(depot(1, "2030-02-10", papier("XX0000000010", "Anleihe", true, null, true))), null, null, false, heute);
    pruefe("nur Anleihen: Satz nennt Anleihen", p4b.getArbeit().size() == 0 && p4b.keineArbeit().contains("Anleihen"));

    // 5) Verkaufte Papiere: ohne Haekchen ausgelassen, mit Haekchen nur bis zum Verkaufstag
    KursPlan.DepotPapiere d5 = depot(1, "2030-02-10", papier("XX0000000001", "Im Depot", true, null, false),
        papier("XX0000000003", "Verkauft im Mai", false, "2030-05-20", false),
        papier("XX0000000004", "Verkauft vor dem Anfang", false, "2030-01-05", false),
        papier("XX0000000005", "Verkauft ohne Datum", false, null, false));
    KursPlan p5 = KursPlan.plane(liste(d5), null, null, false, heute);
    pruefe("ohne Haekchen nur das Papier im Depot, drei ausgelassen", p5.getArbeit().size() == 1 && p5.getAusgelassen() == 3);
    KursPlan p5m = KursPlan.plane(liste(d5), null, null, true, heute);
    pruefe("mit Haekchen: Verkauf nach dem Anfang und ohne Datum kommen mit, der vor dem Anfang nicht", p5m.getArbeit().size() == 3 && p5m.getAusgelassen() == 1
        && finde(p5m, "XX0000000004") == null);
    pruefe("verkauftes Papier: Ende ist der Verkaufstag", tag(finde(p5m, "XX0000000003").getBis()).equals("2030-05-20") && !finde(p5m, "XX0000000003").isImDepot());
    pruefe("verkauftes Papier ohne Datum: Ende ist heute", tag(finde(p5m, "XX0000000005").getBis()).equals("2030-06-15"));
    pruefe("Papier im Depot: Ende ist heute", tag(finde(p5m, "XX0000000001").getBis()).equals("2030-06-15") && finde(p5m, "XX0000000001").isImDepot());

    // 6) In einem Depot verkauft, im anderen noch da: gilt als im Depot, bis heute; frueher Anfang
    KursPlan p6 = KursPlan.plane(liste(
        depot(1, "2030-03-01", papier("XX0000000001", "Beispiel", false, "2030-04-10", false)),
        depot(2, "2030-05-01", papier("XX0000000001", "Beispiel", true, null, false))), null, null, false, heute);
    KursPlan.Eintrag e6 = finde(p6, "XX0000000001");
    pruefe("verkauft in einem, im Depot im anderen: im Plan, bis heute, frueher Anfang", e6 != null && e6.isImDepot() && tag(e6.getBis()).equals("2030-06-15")
        && tag(e6.getVon()).equals("2030-02-22") && p6.getAusgelassen() == 0);
    KursPlan p6b = KursPlan.plane(liste(
        depot(1, "2030-03-01", papier("XX0000000001", "Beispiel", false, "2030-04-10", false)),
        depot(2, "2030-03-01", papier("XX0000000001", "Beispiel", false, "2030-05-10", false))), null, null, true, heute);
    pruefe("in zwei Depots verkauft: spaeterer Verkaufstag ist das Ende", tag(finde(p6b, "XX0000000001").getBis()).equals("2030-05-10") && p6b.getArbeit().size() == 1);
    KursPlan p6c = KursPlan.plane(liste(
        depot(1, "2030-03-01", papier("XX0000000001", "Beispiel", false, "2030-04-10", false)),
        depot(2, "2030-03-01", papier("XX0000000001", "Beispiel", false, "2030-05-10", false))), null, null, false, heute);
    pruefe("zwei Depots, ohne Haekchen: ein verkauftes Papier, einmal ausgelassen", p6c.getArbeit().size() == 0 && p6c.getAusgelassen() == 1);

    // 7) Reihenfolge: zuerst im Depot, dann verkauft, jeweils nach Name ohne Beachtung der Gross-/Kleinschreibung
    KursPlan p7 = KursPlan.plane(liste(depot(1, "2030-02-10",
        papier("XX0000000021", "zeta Fonds", true, null, false), papier("XX0000000022", "Alpha Aktie", true, null, false),
        papier("XX0000000023", "Beta verkauft", false, "2030-05-01", false), papier("XX0000000024", "alpha verkauft", false, "2030-05-02", false),
        papier("XX0000000025", "Mitte ETF", true, null, false))), null, null, true, heute);
    String reihe = "";
    for (KursPlan.Eintrag e : p7.getArbeit())
      reihe += e.getIsin().substring(10) + " ";
    pruefe("Reihenfolge: im Depot nach Name, dann verkaufte nach Name (war: " + reihe + ")", reihe.equals("22 25 21 24 23 "));

    // 8) Symbol, WKN und Name kommen mit
    Map<String, String> symbole = new HashMap<String, String>();
    symbole.put("XX0000000001", "AAA.DE");
    Papier mitWkn = papier("XX0000000001", null, true, null, false);
    Papier mitWkn2 = papier("XX0000000001", "Beispiel Welt ETF", true, null, false);
    mitWkn2.setWkn(" A1B2C3 ");
    KursPlan p8 = KursPlan.plane(liste(depot(1, "2030-02-10", mitWkn), depot(2, "2030-02-10", mitWkn2), depot(3, "2030-02-10", papier("XX0000000002", null, true, null, false))),
        symbole, null, false, heute);
    KursPlan.Eintrag e8 = finde(p8, "XX0000000001");
    pruefe("Symbol aus der Liste, WKN getrimmt, Name aus dem ersten Depot, das einen hat", "AAA.DE".equals(e8.getSymbol()) && "A1B2C3".equals(e8.getWkn())
        && "Beispiel Welt ETF".equals(e8.getName()));
    pruefe("ohne Symbol: null; ohne Name: die ISIN", finde(p8, "XX0000000002").getSymbol() == null && "XX0000000002".equals(finde(p8, "XX0000000002").getName()));

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("KursPlanTest: alles in Ordnung");
  }
}
