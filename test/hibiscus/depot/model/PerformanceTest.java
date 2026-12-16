package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * Test der Performance-Rechnung mit erfundenen Daten (Jahr 2030, Kuerzel AAA bis DDD).
 */
public class PerformanceTest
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

  private static Date t(String s) throws Exception
  {
    return F.parse(s);
  }

  private static BigDecimal d(String s)
  {
    return new BigDecimal(s);
  }

  private static boolean nah(BigDecimal ist, double soll)
  {
    return ist != null && Math.abs(ist.doubleValue() - soll) < 0.0001;
  }

  private static void teil(Aufteilung a, String tag, String key, String wert, String menge) throws Exception
  {
    a.add(t(tag), key, Anlageklasse.AKTIE, d(wert), menge == null ? null : d(menge));
  }

  private static List<Punkt> tage(String... tage) throws Exception
  {
    List<Punkt> r = new ArrayList<Punkt>();
    for (String s : tage)
      r.add(new Punkt(t(s), BigDecimal.ONE));
    return r;
  }

  public static void main(String[] args) throws Exception
  {
    // Ein Depot: Kurs, Kauf, Verkauf, neues Papier
    Aufteilung a = new Aufteilung();
    teil(a, "2030-01-02", "AAA", "1000", "10");   // Kurs 100
    teil(a, "2030-01-02", "BBB", "500", "5");     // Kurs 100
    teil(a, "2030-01-03", "AAA", "1100", "10");   // Kurs 110
    teil(a, "2030-01-03", "BBB", "500", "5");
    teil(a, "2030-01-04", "AAA", "2400", "20");   // Kauf von 10 Stueck, Kurs 120
    teil(a, "2030-01-04", "BBB", "500", "5");
    teil(a, "2030-01-05", "AAA", "2400", "20");   // BBB verkauft, CCC neu, AAA unveraendert 120
    teil(a, "2030-01-05", "CCC", "300", "1");
    teil(a, "2030-01-06", "AAA", "2640", "20");   // Kurs 132
    teil(a, "2030-01-06", "CCC", "330", "1");
    List<Punkt> idx = Performance.index(tage("2030-01-02", "2030-01-03", "2030-01-04", "2030-01-05", "2030-01-06"), a);
    pruefe("fuenf Punkte", idx.size() == 5);
    pruefe("Start 100", nah(idx.get(0).getWert(), 100));
    pruefe("Tag 2: (10*110 + 5*100) / 1500 = 1,06667", nah(idx.get(1).getWert(), 106.6667));
    // Tag 3: Kauf zaehlt nicht: (10*120 + 5*100) / (1100 + 500) = 1,0625
    pruefe("Kauf von 10 Stueck zaehlt nicht als Gewinn: " + idx.get(2).getWert(), nah(idx.get(2).getWert(), 106.6667 * 1.0625));
    // Tag 4: nur AAA an beiden Tagen, Kurs gleich: Faktor 1
    pruefe("Verkauf und neues Papier zaehlen nicht: " + idx.get(3).getWert(), nah(idx.get(3).getWert(), idx.get(2).getWert().doubleValue()));
    // Tag 5: (20*132 + 1*330) / (2400 + 300) = 1,1
    pruefe("zwei Papiere, Kurse steigen um zehn Prozent: " + idx.get(4).getWert(), nah(idx.get(4).getWert(), idx.get(3).getWert().doubleValue() * 1.1));

    // Papier ohne Menge (genaeherter Kurs) zaehlt nicht
    Aufteilung b = new Aufteilung();
    teil(b, "2030-02-01", "AAA", "1000", "10");
    teil(b, "2030-02-01", "DDD", "500", null);
    teil(b, "2030-02-02", "AAA", "1000", "10");
    teil(b, "2030-02-02", "DDD", "900", null);   // springt, aber ohne verlaessliche Menge
    List<Punkt> ib = Performance.index(tage("2030-02-01", "2030-02-02"), b);
    pruefe("Papier ohne Menge aendert den Index nicht: " + ib.get(1).getWert(), nah(ib.get(1).getWert(), 100));

    // Tag ohne brauchbare Positionen steht nicht in der Reihe, die Kette laeuft ueber ihn hinweg
    Aufteilung c = new Aufteilung();
    teil(c, "2030-03-01", "AAA", "1000", "10");
    teil(c, "2030-03-02", "DDD", "500", null);
    teil(c, "2030-03-03", "AAA", "1200", "10");
    List<Punkt> ic = Performance.index(tage("2030-03-01", "2030-03-02", "2030-03-03"), c);
    pruefe("Tag ohne brauchbare Positionen fehlt, es bleiben zwei Punkte: " + ic.size(), ic.size() == 2);
    pruefe("Kette ueber den fehlenden Tag: +20 Prozent", nah(ic.get(1).getWert(), 120));
    pruefe("Tag ohne Aufteilung fehlt auch", Performance.index(tage("2030-04-01"), new Aufteilung()).isEmpty());
    pruefe("ohne Daten leer", Performance.index(null, a).isEmpty() && Performance.index(tage("2030-01-02"), null).isEmpty());

    // Leerverkauf (Option mit negativem Bestand und Wert)
    Aufteilung s = new Aufteilung();
    teil(s, "2030-05-01", "AAA", "1000", "10");
    teil(s, "2030-05-01", "OPT", "-100", "-2");  // Kurs 50
    teil(s, "2030-05-02", "AAA", "1000", "10");  // Kurs 100
    teil(s, "2030-05-02", "OPT", "-50", "-2");   // Kurs 25: der Verkaeufer gewinnt
    List<Punkt> is = Performance.index(tage("2030-05-01", "2030-05-02"), s);
    pruefe("Leerverkauf: (1000 - 50) / (1000 - 100) = 1,0556: " + is.get(1).getWert(), nah(is.get(1).getWert(), 105.5556));

    // Gleiches Papier zweimal am Tag wird addiert (Menge und Wert)
    Aufteilung z = new Aufteilung();
    teil(z, "2030-06-01", "AAA", "600", "6");
    teil(z, "2030-06-01", "AAA", "400", "4");
    teil(z, "2030-06-02", "AAA", "1100", "10");
    List<Punkt> iz = Performance.index(tage("2030-06-01", "2030-06-02"), z);
    pruefe("doppelte Zeile: +10 Prozent: " + iz.get(1).getWert(), nah(iz.get(1).getWert(), 110));
    Aufteilung z2 = new Aufteilung();
    teil(z2, "2030-06-01", "AAA", "600", "6");
    teil(z2, "2030-06-01", "AAA", "400", null);
    pruefe("doppelte Zeile mit unbekannter Menge: Menge bleibt unbekannt", z2.teile(t("2030-06-01")).get(0).getMenge() == null);

    // Gesamt: Depot 1 ab Tag 1, Depot 2 ab Tag 2
    List<Punkt> i1 = Arrays.asList(new Punkt(t("2030-07-01"), d("100")), new Punkt(t("2030-07-02"), d("110")), new Punkt(t("2030-07-03"), d("121")));
    List<Punkt> w1 = Arrays.asList(new Punkt(t("2030-07-01"), d("1000")), new Punkt(t("2030-07-02"), d("1100")), new Punkt(t("2030-07-03"), d("1210")));
    List<Punkt> i2 = Arrays.asList(new Punkt(t("2030-07-02"), d("100")), new Punkt(t("2030-07-03"), d("90")));
    List<Punkt> w2 = Arrays.asList(new Punkt(t("2030-07-02"), d("500")), new Punkt(t("2030-07-03"), d("450")));
    List<List<Punkt>> indizes = new ArrayList<List<Punkt>>();
    indizes.add(i1);
    indizes.add(i2);
    List<List<Punkt>> werte = new ArrayList<List<Punkt>>();
    werte.add(w1);
    werte.add(w2);
    List<Punkt> g = Performance.gesamt(indizes, werte);
    pruefe("Gesamt: drei Tage", g.size() == 3);
    pruefe("Gesamt Start 100", nah(g.get(0).getWert(), 100));
    pruefe("Gesamt Tag 2: nur Depot 1 (+10 Prozent), Depot 2 beginnt erst: " + g.get(1).getWert(), nah(g.get(1).getWert(), 110));
    // Tag 3: (1100*1,1 + 500*0,9) / 1600 = 1,0375
    pruefe("Gesamt Tag 3: gewichtet nach Wert: " + g.get(2).getWert(), nah(g.get(2).getWert(), 110 * 1.0375));
    pruefe("Gesamt ohne Depots leer", Performance.gesamt(new ArrayList<List<Punkt>>(), new ArrayList<List<Punkt>>()).isEmpty());

    // Depot ohne neuen Punkt: unveraendert (letzter bekannter Wert)
    List<Punkt> i3 = Arrays.asList(new Punkt(t("2030-07-01"), d("100")));
    List<Punkt> w3 = Arrays.asList(new Punkt(t("2030-07-01"), d("1000")));
    List<List<Punkt>> ind3 = new ArrayList<List<Punkt>>();
    ind3.add(i3);
    ind3.add(i2);
    List<List<Punkt>> wer3 = new ArrayList<List<Punkt>>();
    wer3.add(w3);
    wer3.add(w2);
    List<Punkt> g3 = Performance.gesamt(ind3, wer3);
    // Tag 3: Depot 1 bleibt (Faktor 1, Wert 1000), Depot 2 -10 Prozent (Wert 500): (1000 + 450) / 1500
    pruefe("Depot ohne neuen Punkt bleibt, wie es war: " + g3.get(2).getWert(), nah(g3.get(2).getWert(), 100 * (1450.0 / 1500.0)));

    // Prozent seit Beginn des Zeitraums
    List<Punkt> p1 = Performance.prozent(i1, null);
    pruefe("Prozent: 0, 10, 21", p1.size() == 3 && nah(p1.get(0).getWert(), 0) && nah(p1.get(1).getWert(), 10) && nah(p1.get(2).getWert(), 21));
    List<Punkt> p2 = Performance.prozent(i1, t("2030-07-02"));
    pruefe("Prozent ab Tag 2: 0, 10", p2.size() == 2 && nah(p2.get(0).getWert(), 0) && nah(p2.get(1).getWert(), 10));
    pruefe("Veraenderung 10,00", Performance.veraenderung(p2).compareTo(d("10.00")) == 0);
    pruefe("Veraenderung braucht zwei Punkte", Performance.veraenderung(Performance.prozent(i3, null)) == null);
    pruefe("Prozent ohne Punkt ab dem Tag: leer", Performance.prozent(i1, t("2031-01-01")).isEmpty());

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("PerformanceTest: alles in Ordnung");
  }
}
