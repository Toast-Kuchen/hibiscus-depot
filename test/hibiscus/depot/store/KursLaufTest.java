package hibiscus.depot.store;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import hibiscus.depot.io.TradeRepublicLeser;
import hibiscus.depot.io.TradeRepublicLeserTest;
import hibiscus.depot.kurse.KursLauf;
import hibiscus.depot.kurse.Kursquelle;
import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.KursPlan;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Rueckrechnung;
import hibiscus.depot.model.Umsatz;

/**
 * Test von "Kurse aller Depots holen": Plan ueber ein FinTS-Depot und ein CSV-Depot (Trade Republic), Abruf mit einer Attrappe als Kursquelle,
 * Neubewertung der CSV-Depots und die gemeinsame Sperre. Erfundene Daten, kein Netzzugriff. Liegt im Paket des Speichers, weil er dessen
 * Test-Zugriff auf H2 benutzt.
 */
public class KursLaufTest
{
  private static int fehler = 0;
  private final static SimpleDateFormat F = new SimpleDateFormat("yyyy-MM-dd");
  private final static SimpleDateFormat FZ = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  /** Attrappe: Treffer je ISIN, Verlaeufe je Symbol, Fehler je Symbol; merkt sich jede Abfrage mit Zeitraum. */
  private static class Attrappe implements Kursquelle
  {
    final Map<String, List<Treffer>> treffer = new HashMap<String, List<Treffer>>();
    final Map<String, Verlauf> verlaeufe = new HashMap<String, Verlauf>();
    final Map<String, String> fehlerJeSymbol = new HashMap<String, String>();
    final List<String> abgefragt = new ArrayList<String>();
    final Map<String, Date[]> zeitraum = new HashMap<String, Date[]>();

    public String getName()
    {
      return "Test";
    }

    public List<Treffer> suche(String isin) throws IOException
    {
      List<Treffer> l = this.treffer.get(isin);
      return l != null ? l : new ArrayList<Treffer>();
    }

    public Verlauf verlauf(String symbol, Date von, Date bis) throws IOException
    {
      this.abgefragt.add(symbol);
      this.zeitraum.put(symbol, new Date[] {von, bis});
      String f = this.fehlerJeSymbol.get(symbol);
      if (f != null)
        throw new IOException(f);
      Verlauf v = this.verlaeufe.get(symbol);
      if (v == null)
        throw new IOException("unbekannt: " + symbol);
      return v;
    }

    void treffer(String isin, String symbol)
    {
      List<Treffer> l = new ArrayList<Treffer>();
      l.add(new Treffer(symbol, "Xetra", "Beispiel"));
      this.treffer.put(isin, l);
    }

    void verlauf(String symbol, String... tageUndKurse) throws Exception
    {
      Verlauf v = new Verlauf();
      v.setSymbol(symbol);
      v.setWaehrung("EUR");
      for (int i = 0; i + 1 < tageUndKurse.length; i += 2)
      {
        v.getTage().add(F.parse(tageUndKurse[i]));
        v.getKurse().add(new BigDecimal(tageUndKurse[i + 1]));
      }
      this.verlaeufe.put(symbol, v);
    }
  }

  private static Position pos(String isin, String name, String stueck, String kurs, String wert)
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setName(name);
    p.setStueck(new BigDecimal(stueck));
    p.setBestandsart("St\u00fcck");
    p.setKurs(new BigDecimal(kurs));
    p.setKursEinheit("EUR");
    p.setKursArt("Marktpreis, B\u00f6rse TEST");
    p.setWert(new BigDecimal(wert));
    p.setWertWaehrung("EUR");
    return p;
  }

  private static Umsatz verkauf(String tag, String isin, String name, String menge, String kurs, String order) throws Exception
  {
    Umsatz u = new Umsatz();
    u.setTag(F.parse(tag));
    u.setIsin(isin);
    u.setName(name);
    u.setArt("Verkauf");
    BigDecimal m = new BigDecimal(menge);
    u.setAenderung(m.negate());
    u.setKurs(new BigDecimal(kurs));
    u.setKursEinheit("EUR");
    u.setKurswert(m.multiply(new BigDecimal(kurs)));
    u.setWaehrung("EUR");
    u.setOrdernummer(order);
    return u;
  }

  /** @return ein Speicher mit einem FinTS-Depot (drei Papiere, eines davon verkauft) und dem CSV-Depot Trade Republic. */
  private static DepotSpeicher speicher(String name) throws Exception
  {
    Class.forName("org.h2.Driver");
    Connection conn = DriverManager.getConnection("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
    conn.setAutoCommit(false);
    DepotSpeicher s = new DepotSpeicher(new DepotSpeicherTest.Jdbc(conn));
    s.anlegen();
    s.depotAnlegen(new Depot(7, "Beispieldepot", "Beispielbank", Depot.QUELLE_FINTS, "EUR"));
    s.depotAnlegen(new Depot(Depot.ID_TRADE_REPUBLIC, "Trade Republic", "Trade Republic", Depot.QUELLE_CSV, "EUR"));
    s.depotAnlegen(new Depot(Depot.ID_BITPANDA, "Bitpanda", "Bitpanda", Depot.QUELLE_CSV, "EUR"));

    List<Position> a = new ArrayList<Position>();
    a.add(pos("XX0000000001", "Beispiel Aktie", "10", "20.00", "200.00"));
    a.add(pos("XX0000000002", "Beispiel Aktie B", "5", "10.00", "50.00"));
    a.add(pos("XX0000000003", "Beispiel Aktie C", "3", "10.00", "30.00"));
    s.speichern(7, FZ.parse("2030-01-20 10:00:00"), null, "FinTS", a);
    List<Position> b = new ArrayList<Position>();
    b.add(pos("XX0000000001", "Beispiel Aktie", "10", "21.00", "210.00"));
    b.add(pos("XX0000000002", "Beispiel Aktie B", "5", "11.00", "55.00"));
    s.speichern(7, FZ.parse("2030-01-25 10:00:00"), null, "FinTS", b);
    List<Umsatz> ums = new ArrayList<Umsatz>();
    ums.add(verkauf("2030-01-22", "XX0000000003", "Beispiel Aktie C", "3", "10", "V-1"));
    s.umsaetzeSpeichern(7, ums);

    s.csvBuchungenSpeichern(Depot.ID_TRADE_REPUBLIC, TradeRepublicLeser.lies(TradeRepublicLeserTest.beispiel()).buchungen);
    s.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, FZ.parse("2030-02-01 12:00:00"));
    return s;
  }

  public static void main(String[] args) throws Exception
  {
    Date heute = FZ.parse("2030-02-02 10:00:00");

    // 1) Plan ueber alle Depots: das Papier in beiden Depots einmal, die Kryptomuenze aus dem CSV-Depot, der Verkauf ausgelassen
    DepotSpeicher s = speicher("kurslauf1");
    KursPlan plan = KursLauf.plane(s, null, false, heute);
    List<KursPlan.Eintrag> arbeit = plan.getArbeit();
    pruefe("Plan: drei Papiere (A in beiden Depots einmal, B, die Muenze)", arbeit.size() == 3);
    pruefe("Plan: ein verkauftes Papier ausgelassen", plan.getAusgelassen() == 1 && plan.getAnleihen() == 0);
    KursPlan.Eintrag a = null, mue = null;
    for (KursPlan.Eintrag e : arbeit)
    {
      if (e.getIsin().equals("XX0000000001"))
        a = e;
      if (e.getIsin().equals("AAA"))
        mue = e;
    }
    pruefe("Plan: A beginnt sieben Tage vor dem ersten Umsatz des CSV-Depots", a != null && F.format(a.getVon()).equals("2029-12-26") && F.format(a.getBis()).equals("2030-02-02"));
    pruefe("Plan: die Muenze hat das vorbelegte Symbol", mue != null && "AAA-EUR".equals(mue.getSymbol()));
    pruefe("Plan: Bitpanda ohne Daten bleibt aussen vor", plan.getDepotsOhneAnfang() == 1);
    KursPlan planMit = KursLauf.plane(s, null, true, heute);
    pruefe("Plan mit Verkauften: vier Papiere, Verkauf bis zum Verkaufstag", planMit.getArbeit().size() == 4 && planMit.getAusgelassen() == 0);
    KursPlan planAb = KursLauf.plane(s, F.parse("2030-01-31"), false, heute);
    pruefe("Plan mit genanntem Datum: alle Anfaenge gleich", planAb.getArbeit().size() == 3 && planAb.getDepotsOhneAnfang() == 0
        && F.format(planAb.getArbeit().get(0).getVon()).equals("2030-01-24"));

    // 2) Abruf: A und die Muenze bekommen Kurse, B nicht; die Kurse und das gefundene Symbol werden gespeichert
    Attrappe q = new Attrappe();
    q.treffer("XX0000000001", "AAA.DE");
    q.verlauf("AAA.DE", "2030-01-30", "28.00", "2030-01-31", "30.00");
    q.verlauf("AAA-EUR", "2030-01-31", "150.00");
    final List<String> gesehen = new ArrayList<String>();
    KursLauf.Ergebnis erg = KursLauf.hole(s, q, plan, new KursLauf.Beobachter()
    {
      public void papier(int nr, int von, KursPlan.Eintrag eintrag, String ergebnis)
      {
        gesehen.add(nr + "/" + von + " " + eintrag.getIsin());
      }

      public boolean abbrechen()
      {
        return false;
      }
    });
    pruefe("Abruf: drei versucht, zwei mit Kursen, drei Kurse gespeichert (war: " + erg.versucht + "/" + erg.ok + "/" + erg.kurse + ")", erg.versucht == 3 && erg.ok == 2 && erg.kurse == 3);
    pruefe("Abruf: B ohne Kurs, nicht abgebrochen, keine Ausnahme", erg.ohneKurs.size() == 1 && erg.ohneKurs.get(0).equals("Beispiel Aktie B") && erg.abbruch == null
        && !erg.abgebrochen && erg.ausnahme == null);
    pruefe("Abruf: der Beobachter sah alle drei in Reihenfolge", gesehen.size() == 3 && gesehen.get(0).startsWith("1/3 ") && gesehen.get(2).startsWith("3/3 "));
    pruefe("Abruf: das gefundene Symbol von A ist gemerkt", "AAA.DE".equals(s.symbole("Yahoo").get("XX0000000001")));
    pruefe("Abruf: das vorbelegte Symbol der Muenze blieb", "AAA-EUR".equals(s.symbole("Yahoo").get("AAA")));
    pruefe("Abruf: Zeitraum von A wie geplant", F.format(q.zeitraum.get("AAA.DE")[0]).equals("2029-12-26") && F.format(q.zeitraum.get("AAA.DE")[1]).equals("2030-02-02"));
    Map<String, Kurs> kurse = s.kurse();
    Kurs k1 = kurse.get(Rueckrechnung.kursSchluessel("XX0000000001", F.parse("2030-01-31")));
    Kurs k0 = kurse.get(Rueckrechnung.kursSchluessel("XX0000000001", F.parse("2030-01-30")));
    Kurs k2 = kurse.get(Rueckrechnung.kursSchluessel("AAA", F.parse("2030-01-31")));
    pruefe("Abruf: Kurse stehen im Speicher", k1 != null && k1.getKurs().compareTo(new BigDecimal("30.00")) == 0 && k0 != null
        && k0.getKurs().compareTo(new BigDecimal("28.00")) == 0 && k2 != null && k2.getKurs().compareTo(new BigDecimal("150.00")) == 0
        && "Test".equals(k1.getQuelle()));

    // 3) Zusammenfassung
    String text = KursLauf.zusammenfassung(plan, erg, null);
    pruefe("Zusammenfassung nennt Papiere, Kurse, Ausgelassene und das Papier ohne Kurs (war: " + text + ")", text.contains("2 von 3 Papieren") && text.contains("3 neue Kurse")
        && text.contains("Verkaufte Papiere nicht geholt: 1") && text.contains("Ohne Kurse: Beispiel Aktie B") && text.contains("Reiter Kurse"));
    pruefe("Zusammenfassung nennt das Depot ohne Daten", text.contains("Depots ohne Stand und Umsatz: 1"));
    pruefe("Zusammenfassung ohne Ergebnis", KursLauf.zusammenfassung(plan, null, null).length() > 0);

    // 4) Neubewerten: das CSV-Depot bekommt mit den Kursen einen neuen Wert (Bargeld 854 + 6 mal 30 + 0,6 mal 150), das Depot der Bank bleibt
    BigDecimal bankVorher = s.neuesterAbruf(7).getSumme();
    KursLauf.Bewertung bew = KursLauf.bewerteNeu(s, FZ.parse("2030-02-02 10:05:00"));
    pruefe("Neubewertung: ein Depot bewertet (Bitpanda hat keine Zeilen), keine Fehler", bew.bewertet == 1 && bew.fehler.isEmpty());
    BigDecimal trSumme = s.neuesterAbruf(Depot.ID_TRADE_REPUBLIC).getSumme();
    pruefe("Neubewertung: Trade Republic hat die Summe 1124 (war: " + trSumme + ")", trSumme != null && trSumme.compareTo(new BigDecimal("1124.00")) == 0);
    pruefe("Neubewertung: der Stand des FinTS-Depots ist unveraendert", s.neuesterAbruf(7).getSumme().compareTo(bankVorher) == 0);
    String text2 = KursLauf.zusammenfassung(plan, erg, bew);
    pruefe("Zusammenfassung nennt die Neubewertung", text2.contains("CSV-Depots neu bewertet: 1"));

    // 5) Mit verkauften Papieren: der Verkauf wird nur bis zum Verkaufstag geholt
    Attrappe q5 = new Attrappe();
    q5.treffer("XX0000000001", "AAA.DE");
    q5.treffer("XX0000000003", "CCC.DE");
    q5.verlauf("AAA.DE", "2030-01-31", "30.00");
    q5.verlauf("AAA-EUR", "2030-01-31", "150.00");
    q5.verlauf("CCC.DE", "2030-01-21", "9.00");
    q5.verlaeufe.get("CCC.DE").setTyp("ETF");
    KursLauf.Ergebnis e5 = KursLauf.hole(s, q5, planMit, null);
    pruefe("Verkauftes Papier wird nur bis zum Verkaufstag geholt", q5.zeitraum.get("CCC.DE") != null && F.format(q5.zeitraum.get("CCC.DE")[1]).equals("2030-01-22")
        && F.format(q5.zeitraum.get("CCC.DE")[0]).equals("2030-01-13"));
    pruefe("Verkauftes Papier: vier versucht, drei mit Kursen", e5.versucht == 4 && e5.ok == 3);
    pruefe("Die Klasse, die die Quelle zum Symbol meldet, wird gemerkt", s.klassen().get("XX0000000003") != null
        && s.klassen().get("XX0000000003").getKlasse() == Anlageklasse.ETF);

    // 6) Die Quelle bremst: der Abruf endet beim ersten Papier, das daran scheitert
    Attrappe q6 = new Attrappe();
    q6.treffer("XX0000000001", "AAA.DE");
    q6.verlauf("AAA.DE", "2030-01-31", "30.00");
    q6.treffer("XX0000000002", "BBB.DE");
    q6.fehlerJeSymbol.put("BBB.DE", "Yahoo bremst: zu viele Anfragen (429)");
    q6.verlauf("AAA-EUR", "2030-01-31", "150.00");
    KursLauf.Ergebnis e6 = KursLauf.hole(s, q6, plan, null);
    pruefe("Bremst: der Abruf endet nach dem zweiten Papier, die Muenze kommt nicht mehr dran (war: " + e6.versucht + ")", e6.versucht == 2 && e6.abbruch != null
        && !q6.abgefragt.contains("AAA-EUR"));
    String text6 = KursLauf.zusammenfassung(plan, e6, null);
    pruefe("Bremst: die Zusammenfassung sagt es", text6.contains("bremst") && text6.contains("nach 2 von 3 Papieren"));

    // 7) Abbrechen: nach dem ersten Papier
    Attrappe q7 = new Attrappe();
    q7.treffer("XX0000000001", "AAA.DE");
    q7.verlauf("AAA.DE", "2030-01-31", "30.00");
    q7.verlauf("AAA-EUR", "2030-01-31", "150.00");
    final int[] gezaehlt = {0};
    KursLauf.Ergebnis e7 = KursLauf.hole(s, q7, plan, new KursLauf.Beobachter()
    {
      public void papier(int nr, int von, KursPlan.Eintrag eintrag, String ergebnis)
      {
        gezaehlt[0]++;
      }

      public boolean abbrechen()
      {
        return gezaehlt[0] >= 1;
      }
    });
    pruefe("Abbrechen: nur ein Papier geholt, als abgebrochen gemeldet", e7.versucht == 1 && e7.abgebrochen && KursLauf.zusammenfassung(plan, e7, null).startsWith("Abgebrochen"));

    // 8) Neubewerten ohne neue Kurse ist Sache des Aufrufers; ohne Zeilen im Export (leerer Speicher) bleibt es bei null Depots
    DepotSpeicher leer = new DepotSpeicher(new DepotSpeicherTest.Jdbc(DriverManager.getConnection("jdbc:h2:mem:kurslauf_leer;DB_CLOSE_DELAY=-1")));
    leer.anlegen();
    leer.depotAnlegen(new Depot(Depot.ID_TRADE_REPUBLIC, "Trade Republic", "Trade Republic", Depot.QUELLE_CSV, "EUR"));
    pruefe("Neubewertung ohne Zeilen im Export: nichts bewertet", KursLauf.bewerteNeu(leer, new Date()).bewertet == 0);
    KursPlan planLeer = KursLauf.plane(leer, null, false, heute);
    pruefe("Plan ohne Staende: keine Arbeit, der Satz nennt das Datum", planLeer.getArbeit().size() == 0 && planLeer.keineArbeit() != null && planLeer.keineArbeit().contains("Datum"));

    // 9) Die gemeinsame Sperre: nur ein Abruf zur Zeit
    pruefe("Sperre: anfangs frei", !KursLauf.istBelegt());
    pruefe("Sperre: der erste Abruf bekommt sie", KursLauf.belegen() && KursLauf.istBelegt());
    pruefe("Sperre: ein zweiter Abruf bekommt sie nicht", !KursLauf.belegen());
    KursLauf.freigeben();
    pruefe("Sperre: nach dem Freigeben wieder frei", !KursLauf.istBelegt() && KursLauf.belegen());
    KursLauf.freigeben();

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("KursLaufTest: alles in Ordnung");
  }
}
