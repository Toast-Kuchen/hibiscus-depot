package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Test der Reihen fuer die Diagramme mit erfundenen Daten.
 */
public class VerlaufTest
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

  private static StandPunkt sp(String tag, String summe, String waehrung) throws Exception
  {
    return new StandPunkt(t(tag), summe != null ? d(summe) : null, waehrung);
  }

  private static Kurs kurs(String isin, String tag, String kurs, String einheit) throws Exception
  {
    Kurs k = new Kurs();
    k.setIsin(isin);
    k.setTag(t(tag));
    k.setKurs(d(kurs));
    k.setEinheit(einheit);
    k.setQuelle("Yahoo");
    return k;
  }

  public static void main(String[] args) throws Exception
  {
    // Staende: nur Euro mit Summe, nach Tag sortiert
    List<StandPunkt> a = new ArrayList<StandPunkt>();
    a.add(sp("2030-03-31", "1100.00", "EUR"));
    a.add(sp("2030-01-31", "1000.00", "EUR"));
    a.add(sp("2030-02-28", null, "EUR"));
    a.add(sp("2030-02-15", "50.00", "USD"));
    List<Punkt> pa = Verlauf.staende(a);
    pruefe("zwei Euro-Staende mit Summe", pa.size() == 2);
    pruefe("aufsteigend nach Tag", pa.get(0).getTag().equals(t("2030-01-31")) && pa.get(1).getTag().equals(t("2030-03-31")));

    // Gesamt: zwei Depots mit unterschiedlichen Tagen, letzter Stand gilt weiter
    List<StandPunkt> b = new ArrayList<StandPunkt>();
    b.add(sp("2030-02-28", "200.00", "EUR"));
    b.add(sp("2030-03-31", "250.00", "EUR"));
    List<List<Punkt>> beide = new ArrayList<List<Punkt>>();
    beide.add(pa);
    beide.add(Verlauf.staende(b));
    List<Punkt> g = Verlauf.gesamt(beide);
    pruefe("drei Tage", g.size() == 3);
    pruefe("31.1.: nur Depot A, 1000", g.get(0).getTag().equals(t("2030-01-31")) && d("1000.00").compareTo(g.get(0).getWert()) == 0);
    pruefe("28.2.: A gilt weiter, B kommt dazu, 1200", d("1200.00").compareTo(g.get(1).getWert()) == 0);
    pruefe("31.3.: beide neu, 1350", d("1350.00").compareTo(g.get(2).getWert()) == 0);
    pruefe("keine Depots: keine Punkte", Verlauf.gesamt(new ArrayList<List<Punkt>>()).size() == 0);

    // Kurse: Zeitraum endet am letzten Kurs
    List<Kurs> alle = new ArrayList<Kurs>();
    alle.add(kurs("XX0000000201", "2030-01-10", "10.0", "EUR"));
    alle.add(kurs("XX0000000201", "2030-02-10", "11.0", "EUR"));
    alle.add(kurs("XX0000000201", "2030-03-10", "12.0", "EUR"));
    alle.add(kurs("XX0000000201", "2030-03-31", "13.0", "EUR"));
    alle.add(kurs("XX0000000202", "2030-03-31", "99.0", "EUR"));
    Verlauf.Kursreihe r = Verlauf.kurse(alle, "XX0000000201", Zeitraum.ALLES);
    pruefe("alle vier Kurse des Papiers", r.getPunkte().size() == 4 && "EUR".equals(r.getEinheit()));
    pruefe("erster und letzter Tag", r.getErster().equals(t("2030-01-10")) && r.getLetzter().equals(t("2030-03-31")));
    pruefe("ein Monat: ab 28.2. also zwei Kurse", Verlauf.kurse(alle, "XX0000000201", Zeitraum.MONAT).getPunkte().size() == 2);
    pruefe("drei Monate: ab 31.12. also alle", Verlauf.kurse(alle, "XX0000000201", Zeitraum.QUARTAL).getPunkte().size() == 4);
    pruefe("Zeitraum Monat beginnt einen Monat vor dem letzten Kurs", Zeitraum.MONAT.von(t("2030-03-31")).equals(t("2030-02-28")));
    pruefe("Alles hat keinen Anfang", Zeitraum.ALLES.von(t("2030-03-31")) == null);

    // Index 100 am ersten Kurs des Zeitraums
    List<Punkt> idx = Verlauf.indexiert(Verlauf.kurse(alle, "XX0000000201", Zeitraum.ALLES).getPunkte());
    pruefe("Index: vier Punkte", idx.size() == 4);
    pruefe("Index: Start 100", d("100.00").compareTo(idx.get(0).getWert()) == 0);
    pruefe("Index: 13 von 10 sind 130", d("130.00").compareTo(idx.get(3).getWert()) == 0);
    List<Punkt> mitNull = new ArrayList<Punkt>();
    mitNull.add(new Punkt(t("2030-01-01"), d("0")));
    mitNull.add(new Punkt(t("2030-01-02"), d("4")));
    mitNull.add(new Punkt(t("2030-01-03"), d("5")));
    List<Punkt> idx2 = Verlauf.indexiert(mitNull);
    pruefe("Index: Nullkurs am Anfang entfaellt", idx2.size() == 2 && d("100.00").compareTo(idx2.get(0).getWert()) == 0 && d("125.00").compareTo(idx2.get(1).getWert()) == 0);
    pruefe("Index: leere Reihe bleibt leer", Verlauf.indexiert(new ArrayList<Punkt>()).size() == 0);

    // Festes Zeitfenster und letzter Tag
    pruefe("ab 10.3.: zwei Kurse", Verlauf.kurseAb(alle, "XX0000000201", t("2030-03-10")).getPunkte().size() == 2);
    pruefe("ab null: alle", Verlauf.kurseAb(alle, "XX0000000201", null).getPunkte().size() == 4);
    pruefe("letzter Tag", Verlauf.letzterTag(alle, "XX0000000201").equals(t("2030-03-31")) && Verlauf.letzterTag(alle, "XX0000000299") == null);

    // Unbekanntes Papier, gemischte Einheiten
    Verlauf.Kursreihe leer = Verlauf.kurse(alle, "XX0000000299", Zeitraum.JAHR);
    pruefe("unbekanntes Papier: leer", leer.getPunkte().size() == 0 && leer.getLetzter() == null && leer.getEinheit() == null);
    List<Kurs> gemischt = new ArrayList<Kurs>();
    gemischt.add(kurs("XX0000000203", "2030-01-10", "98.0", "%"));
    gemischt.add(kurs("XX0000000203", "2030-02-10", "8.0", "EUR"));
    Verlauf.Kursreihe m = Verlauf.kurse(gemischt, "XX0000000203", Zeitraum.ALLES);
    pruefe("gemischte Einheiten: es zaehlt die des letzten Kurses", m.getPunkte().size() == 1 && "EUR".equals(m.getEinheit()));

    // Zeitraum-Filter und Aenderung in Prozent (erfundene Reihe)
    List<Punkt> reihe = new ArrayList<Punkt>();
    reihe.add(new Punkt(t("2030-01-10"), d("200.00")));
    reihe.add(new Punkt(t("2030-02-10"), d("220.00")));
    reihe.add(new Punkt(t("2030-03-10"), d("190.00")));
    reihe.add(new Punkt(t("2030-04-10"), d("210.00")));
    pruefe("ab null: alle Punkte", Verlauf.ab(reihe, null).size() == 4);
    pruefe("ab 10.2.: der Tag selbst zaehlt mit", Verlauf.ab(reihe, t("2030-02-10")).size() == 3);
    pruefe("ab 11.2.: beginnt am naechsten Punkt", Verlauf.ab(reihe, t("2030-02-11")).size() == 2
        && Verlauf.ab(reihe, t("2030-02-11")).get(0).getTag().equals(t("2030-03-10")));
    pruefe("ab nach dem letzten Punkt: leer", Verlauf.ab(reihe, t("2030-05-01")).size() == 0);
    pruefe("Aenderung ueber alles: +5 Prozent", d("5.00").compareTo(Verlauf.aenderung(reihe)) == 0);
    pruefe("Aenderung ab 10.2.: -4,55 Prozent", d("-4.55").compareTo(Verlauf.aenderung(Verlauf.ab(reihe, t("2030-02-10")))) == 0);
    pruefe("Aenderung: ein Punkt gibt null", Verlauf.aenderung(Verlauf.ab(reihe, t("2030-04-01"))) == null);
    pruefe("Aenderung: leere Reihe gibt null", Verlauf.aenderung(new ArrayList<Punkt>()) == null);
    List<Punkt> nullStart = new ArrayList<Punkt>();
    nullStart.add(new Punkt(t("2030-01-10"), d("0")));
    nullStart.add(new Punkt(t("2030-01-11"), d("5")));
    pruefe("Aenderung: Start null gibt null", Verlauf.aenderung(nullStart) == null);

    // Ein einzelner Punkt wird zum Zeichnen eine kurze Strecke (derselbe Wert am Tag danach); sonst bleibt die Reihe unveraendert
    List<Punkt> einer = new ArrayList<Punkt>();
    einer.add(new Punkt(t("2030-01-31"), d("123.45"), "Beispiel"));
    List<Punkt> sicht = Verlauf.sichtbar(einer);
    pruefe("sichtbar: aus einem Punkt werden zwei", sicht.size() == 2 && sicht != einer && einer.size() == 1);
    pruefe("sichtbar: erster Punkt unveraendert, zweiter am Tag danach mit gleichem Wert", sicht.get(0) == einer.get(0)
        && sicht.get(1).getTag().equals(t("2030-02-01")) && d("123.45").compareTo(sicht.get(1).getWert()) == 0 && "Beispiel".equals(sicht.get(1).getName()));
    List<Punkt> keiner = new ArrayList<Punkt>();
    pruefe("sichtbar: leere Reihe bleibt dieselbe", Verlauf.sichtbar(keiner) == keiner && Verlauf.sichtbar(null) == null);
    List<Punkt> zwei = new ArrayList<Punkt>();
    zwei.add(new Punkt(t("2030-01-10"), d("1")));
    zwei.add(new Punkt(t("2030-01-11"), d("2")));
    pruefe("sichtbar: zwei Punkte bleiben dieselbe Liste", Verlauf.sichtbar(zwei) == zwei);
    List<Punkt> ohneWert = new ArrayList<Punkt>();
    ohneWert.add(new Punkt(t("2030-01-10"), null));
    pruefe("sichtbar: Punkt ohne Wert wird nicht erfunden", Verlauf.sichtbar(ohneWert) == ohneWert);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in VerlaufTest");
      System.exit(1);
    }
    System.out.println("VerlaufTest: alles in Ordnung");
  }
}
