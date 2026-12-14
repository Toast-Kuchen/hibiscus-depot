package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Test der Uebersicht ueber das Bargeld aller Depots, der Eintraege der Auswahl und der Zeilen der Staende-Tabelle (erfundene Daten).
 */
public class BargeldUebersichtTest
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

  private static DepotStand stand(Depot depot, String tag, String waehrung, String summe, String bargeld) throws Exception
  {
    DepotStand ds = new DepotStand(depot);
    if (tag != null)
      ds.setAbgerufen(F.parse(tag));
    ds.setWaehrung(waehrung);
    ds.setSumme(summe != null ? d(summe) : null);
    ds.setBargeld(bargeld != null ? d(bargeld) : null);
    return ds;
  }

  public static void main(String[] args) throws Exception
  {
    Date jetzt = F.parse("2030-06-10");
    Depot csv = new Depot(Depot.ID_TRADE_REPUBLIC, "Beispiel CSV", "Broker Eins", Depot.QUELLE_CSV, "EUR");
    Depot flex = new Depot(Depot.ID_IBKR, "Beispiel Flex", "Broker Zwei", Depot.QUELLE_FLEX, "EUR");
    Depot bank = new Depot(7, "Beispiel Bank", "Bank Drei", Depot.QUELLE_FINTS, "EUR");
    Depot nur = new Depot(8, "Beispiel Nettovermoegen", "Broker Vier", Depot.QUELLE_FLEX, "EUR");
    Depot dollar = new Depot(9, "Beispiel Dollar", "Broker Fuenf", Depot.QUELLE_FLEX, "USD");
    Depot leer = new Depot(10, "Beispiel Leer", "Broker Sechs", Depot.QUELLE_CSV, "EUR");
    Depot alt = new Depot(11, "Beispiel Alt", "Broker Sieben", Depot.QUELLE_CSV, "EUR");

    List<DepotStand> liste = new ArrayList<DepotStand>();
    liste.add(stand(csv, "2030-06-09", "EUR", "3200", "3000"));
    liste.add(stand(flex, "2030-06-09", "EUR", "1500", "1000"));
    liste.add(stand(bank, "2030-06-09", "EUR", "800", "0"));
    liste.add(stand(nur, "2030-06-09", "EUR", "900", null));
    liste.add(stand(dollar, "2030-06-09", "USD", "400", "50"));
    liste.add(stand(leer, null, null, null, null));
    BargeldUebersicht u = BargeldUebersicht.berechne(liste, jetzt);
    pruefe("Zeilen: Depots mit Bargeld, ohne Angabe und in Dollar; nicht die Bank mit 0 und nicht das ohne Abruf", u.getZeilen().size() == 4);
    pruefe("Summe der Euro-Depots mit Angabe: 4000, zwei Depots", gleich("4000", u.getSumme()) && u.getAnzahlInSumme() == 2);
    pruefe("Anteile 75 und 25 Prozent", gleich("75.00", u.getZeilen().get(0).getAnteil()) && gleich("25.00", u.getZeilen().get(1).getAnteil()));
    pruefe("das Depot ohne Angabe steht mit Hinweis und ohne Betrag da, nicht in der Summe", u.getZeilen().get(2).getBargeld() == null
        && u.getZeilen().get(2).getHinweis() != null && !u.getZeilen().get(2).isInSumme() && u.getZeilen().get(2).getAnteil() == null);
    pruefe("das Depot in Dollar zaehlt nicht mit, der Hinweis nennt die Waehrung", !u.getZeilen().get(3).isInSumme()
        && u.getZeilen().get(3).getHinweis() != null && u.getZeilen().get(3).getHinweis().contains("USD") && u.getZeilen().get(3).getAnteil() == null);
    pruefe("zwei Hinweise in der Liste (ohne Angabe, Dollar)", u.getHinweise().size() == 2);
    pruefe("die Zeile kennt ihr Depot", u.getZeilen().get(0).getDepot() == csv && "Beispiel CSV".equals(u.getZeilen().get(0).getName()));

    List<DepotStand> altListe = new ArrayList<DepotStand>();
    altListe.add(stand(alt, "2030-05-20", "EUR", "500", "400"));
    BargeldUebersicht ua = BargeldUebersicht.berechne(altListe, jetzt);
    pruefe("ein Stand aelter als sieben Tage bekommt einen Hinweis, zaehlt aber mit", ua.getZeilen().size() == 1 && ua.getZeilen().get(0).isInSumme()
        && ua.getZeilen().get(0).getHinweis() != null && ua.getZeilen().get(0).getHinweis().contains("7") && gleich("400", ua.getSumme()));

    List<DepotStand> minus = new ArrayList<DepotStand>();
    minus.add(stand(flex, "2030-06-09", "EUR", "100", "-50"));
    BargeldUebersicht um = BargeldUebersicht.berechne(minus, jetzt);
    pruefe("negatives Bargeld zaehlt mit, ohne Anteil", gleich("-50", um.getSumme()) && um.getZeilen().get(0).getAnteil() == null);

    BargeldUebersicht keins = BargeldUebersicht.berechne(new ArrayList<DepotStand>(), jetzt);
    pruefe("ohne Depots: keine Summe, keine Zeilen", keins.getSumme() == null && keins.getZeilen().size() == 0 && keins.getAnzahlInSumme() == 0);
    List<DepotStand> nullen = new ArrayList<DepotStand>();
    nullen.add(stand(bank, "2030-06-09", "EUR", "800", "0"));
    pruefe("nur Depots mit Bargeld 0: nichts zu zeigen", BargeldUebersicht.berechne(nullen, jetzt).getZeilen().size() == 0
        && BargeldUebersicht.berechne(nullen, jetzt).getSumme() == null);

    // Eintraege der Auswahl
    BargeldAnsicht alle = new BargeldAnsicht();
    BargeldAnsicht einzeln = new BargeldAnsicht(csv);
    pruefe("Eintrag fuer alle Depots", alle.istAlle() && alle.getDepot() == null && "Cash aller Depots".equals(alle.getName()) && "Cash aller Depots".equals(alle.toString()));
    pruefe("Eintrag je Depot heisst Depot plus Cash und kennt sein Depot", !einzeln.istAlle() && einzeln.getDepot() == csv && "Beispiel CSV Cash".equals(einzeln.getName()));
    pruefe("gleiche Eintraege sind gleich, verschiedene nicht", einzeln.equals(new BargeldAnsicht(csv)) && !einzeln.equals(new BargeldAnsicht(flex))
        && !einzeln.equals(alle) && alle.equals(new BargeldAnsicht()));
    pruefe("ein Eintrag trifft nie ein Depot (Nummern verschieden, auch bei den Platzhaltern mit negativer Nummer)", !einzeln.equals(csv) && !csv.equals(einzeln)
        && !alle.equals(new Depot(Integer.MIN_VALUE, "Wertpapiere aller Depots", "", "", "EUR")) && einzeln.getId() != csv.getId());
    boolean frei = true;
    java.util.Set<Integer> nummern = new java.util.HashSet<Integer>();
    int[] ids = { -3, -2, -1, 0, 1, 7, 12, 1000 };
    for (int id : ids)
      frei &= nummern.add(Integer.valueOf(id)) & nummern.add(Integer.valueOf(BargeldAnsicht.nummer(id)));
    pruefe("Nummern der Eintraege und der Depots sind alle verschieden", frei && !nummern.contains(Integer.valueOf(BargeldAnsicht.ID_ALLE)));
    pruefe("ohne Name des Depots steht Depot plus Nummer", "Depot 5 Cash".equals(new BargeldAnsicht(new Depot(5, null, null, null, "EUR")).getName()));

    // Zeile der Staende-Tabelle
    BargeldStand s1 = new BargeldStand("Beispiel CSV", "2030-06-09", F.parse("2030-06-09"), "CSV", "EUR", d("3200"), d("3000"));
    BargeldStand s2 = new BargeldStand("Beispiel Flex", "2030-06-08", null, "Flex", "EUR", d("900"), null);
    pruefe("Papiere sind Summe minus Bargeld, ohne Hinweis", gleich("200", s1.getPapiere()) && s1.getHinweis() == null);
    pruefe("ohne Angabe zum Bargeld: keine Papiere, Hinweis", s2.getPapiere() == null && s2.getBargeld() == null && s2.getHinweis() != null && gleich("900", s2.getSumme()));
    pruefe("ohne Summe keine Papiere", new BargeldStand("x", "2030-06-09", null, "CSV", "EUR", null, d("5")).getPapiere() == null);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in BargeldUebersichtTest");
      System.exit(1);
    }
    System.out.println("BargeldUebersichtTest: alles in Ordnung");
  }
}
