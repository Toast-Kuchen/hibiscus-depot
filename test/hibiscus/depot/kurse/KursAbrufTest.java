package hibiscus.depot.kurse;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import hibiscus.depot.model.Kurs;

/**
 * Test des Kursabrufs mit einer Attrappe als Kursquelle (erfundene Daten, kein Netzzugriff).
 */
public class KursAbrufTest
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

  /** Attrappe: Treffer je ISIN und Verlaeufe je Symbol; ein Symbol kann einen Fehler liefern. */
  private static class Attrappe implements Kursquelle
  {
    final Map<String, List<Treffer>> treffer = new HashMap<String, List<Treffer>>();
    final Map<String, Verlauf> verlaeufe = new HashMap<String, Verlauf>();
    final Map<String, String> fehlerJeSymbol = new HashMap<String, String>();
    /** Verlaeufe, die es nur bei langem Zeitraum gibt (alte Daten eines toten Symbols). */
    final Map<String, Verlauf> verlaeufeLang = new HashMap<String, Verlauf>();
    final List<String> abgefragt = new ArrayList<String>();
    final Map<String, List<Treffer>> wknTreffer = new HashMap<String, List<Treffer>>();
    String wknFehler = null;
    int wknAnfragen = 0;
    String sucheFehler = null;

    public String getName()
    {
      return "Test";
    }

    public List<Treffer> suche(String isin) throws IOException
    {
      if (this.sucheFehler != null)
        throw new IOException(this.sucheFehler);
      List<Treffer> l = this.treffer.get(isin);
      return l != null ? l : new ArrayList<Treffer>();
    }

    public List<Treffer> sucheWkn(String wkn) throws IOException
    {
      this.wknAnfragen++;
      if (this.wknFehler != null)
        throw new IOException(this.wknFehler);
      List<Treffer> l = this.wknTreffer.get(wkn);
      return l != null ? l : new ArrayList<Treffer>();
    }

    public Verlauf verlauf(String symbol, Date von, Date bis) throws IOException
    {
      this.abgefragt.add(symbol);
      String f = this.fehlerJeSymbol.get(symbol);
      if (f != null)
        throw new IOException(f);
      if (this.verlaeufeLang.containsKey(symbol) && bis.getTime() - von.getTime() > 400L * 86400000L)
        return this.verlaeufeLang.get(symbol);
      Verlauf v = this.verlaeufe.get(symbol);
      if (v == null)
        throw new IOException("unbekannt: " + symbol);
      return v;
    }
  }

  private static Kursquelle.Verlauf verlauf(String symbol, String waehrung, String... tageUndKurse) throws Exception
  {
    Kursquelle.Verlauf v = new Kursquelle.Verlauf();
    v.setSymbol(symbol);
    v.setWaehrung(waehrung);
    for (int i = 0; i + 1 < tageUndKurse.length; i += 2)
    {
      v.getTage().add(F.parse(tageUndKurse[i]));
      v.getKurse().add(new BigDecimal(tageUndKurse[i + 1]));
    }
    return v;
  }

  public static void main(String[] args) throws Exception
  {
    String ISIN = "XX0000000001";
    Date von = F.parse("2030-05-01"), bis = F.parse("2030-05-03");
    Attrappe q = new Attrappe();

    // 1) Suche per ISIN, erster Treffer ist in USD, zweiter in EUR
    List<Kursquelle.Treffer> tr = new ArrayList<Kursquelle.Treffer>();
    tr.add(new Kursquelle.Treffer("AAA", "US", "Beispiel"));
    tr.add(new Kursquelle.Treffer("AAA.DE", "Xetra", "Beispiel"));
    q.treffer.put(ISIN, tr);
    q.verlaeufe.put("AAA", verlauf("AAA", "USD", "2030-05-01", "9.0"));
    q.verlaeufe.put("AAA.DE", verlauf("AAA.DE", "EUR", "2030-05-01", "8.0", "2030-05-02", "8.5", "2030-05-03", "8.25"));
    KursAbruf.Ergebnis e = KursAbruf.hole(q, ISIN, null, von, bis);
    pruefe("USD-Treffer uebersprungen, EUR-Treffer genommen", e.isOk() && "AAA.DE".equals(e.getSymbol()) && e.getFehler() == null);
    pruefe("drei Kurse", e.getKurse().size() == 3);
    Kurs k0 = e.getKurse().get(0);
    pruefe("Kurs hat ISIN, Tag, Einheit, Quelle", ISIN.equals(k0.getIsin()) && F.format(k0.getTag()).equals("2030-05-01") && "EUR".equals(k0.getEinheit())
        && "Test".equals(k0.getQuelle()) && k0.getKurs().compareTo(new BigDecimal("8.0")) == 0);
    pruefe("letzter Kurs ist der juengste", F.format(e.letzter().getTag()).equals("2030-05-03") && e.letzter().getKurs().compareTo(new BigDecimal("8.25")) == 0);
    pruefe("beide Symbole wurden abgefragt", q.abgefragt.size() == 2 && "AAA".equals(q.abgefragt.get(0)));
    pruefe("ohne Typ der Quelle bleibt der Typ leer", e.getTyp() == null);
    Attrappe qt = new Attrappe();
    List<Kursquelle.Treffer> trt = new ArrayList<Kursquelle.Treffer>();
    trt.add(new Kursquelle.Treffer("TTT.DE", "Xetra", "Beispiel"));
    qt.treffer.put(ISIN, trt);
    Kursquelle.Verlauf vt = verlauf("TTT.DE", "EUR", "2030-05-01", "8.0", "2030-05-02", "8.5");
    vt.setTyp("EQUITY");
    qt.verlaeufe.put("TTT.DE", vt);
    pruefe("Typ der Quelle (EQUITY) kommt im Ergebnis an", "EQUITY".equals(KursAbruf.hole(qt, ISIN, null, von, bis).getTyp()));
    Attrappe qf = new Attrappe();
    List<Kursquelle.Treffer> trf = new ArrayList<Kursquelle.Treffer>();
    trf.add(new Kursquelle.Treffer("FFF", "US", "Beispiel"));
    qf.treffer.put(ISIN, trf);
    Kursquelle.Verlauf vf = verlauf("FFF", "USD", "2030-05-01", "9.0");
    vf.setTyp("CRYPTOCURRENCY");
    qf.verlaeufe.put("FFF", vf);
    qf.verlaeufe.put("EURUSD=X", verlauf("EURUSD=X", "USD", "2030-04-30", "2.0", "2030-05-01", "2.0", "2030-05-02", "2.0", "2030-05-03", "2.0"));
    KursAbruf.Ergebnis ef = KursAbruf.hole(qf, ISIN, null, von, bis);
    pruefe("Typ kommt auch bei umgerechneten Kursen an", ef.isOk() && "CRYPTOCURRENCY".equals(ef.getTyp()));

    // 2) nur Fremdwaehrung
    Attrappe q2 = new Attrappe();
    List<Kursquelle.Treffer> tr2 = new ArrayList<Kursquelle.Treffer>();
    tr2.add(new Kursquelle.Treffer("BBB", "US", "Beispiel"));
    q2.treffer.put(ISIN, tr2);
    q2.verlaeufe.put("BBB", verlauf("BBB", "USD", "2030-05-01", "9.0"));
    KursAbruf.Ergebnis e2 = KursAbruf.hole(q2, ISIN, null, von, bis);
    pruefe("Fremdwaehrung ohne Wechselkurs: Fehler nennt Waehrung und Wechselkurs-Symbol", !e2.isOk() && e2.getFehler().contains("USD")
        && e2.getFehler().contains("EURUSD=X") && e2.getFehler().contains("konnte nicht") && e2.getKurse().size() == 0);
    pruefe("ohne Erfolg kein letzter Kurs", e2.letzter() == null);

    // 2b) nur Fremdwaehrung mit Wechselkurs: Umrechnung Kurs durch Wechselkurs, Quelle nennt die Umrechnung
    Attrappe q2b = new Attrappe();
    List<Kursquelle.Treffer> tr2b = new ArrayList<Kursquelle.Treffer>();
    tr2b.add(new Kursquelle.Treffer("BBB", "US", "Beispiel"));
    q2b.treffer.put(ISIN, tr2b);
    q2b.verlaeufe.put("BBB", verlauf("BBB", "USD", "2030-05-01", "10.0", "2030-05-02", "11.0", "2030-05-03", "12.0"));
    // Der Wechselkurs fehlt am 2. Mai (Feiertag dort): es gilt der vom 1. Mai
    q2b.verlaeufe.put("EURUSD=X", verlauf("EURUSD=X", "USD", "2030-04-30", "2.0", "2030-05-01", "2.0", "2030-05-03", "4.0"));
    KursAbruf.Ergebnis e2b = KursAbruf.hole(q2b, ISIN, null, von, bis);
    pruefe("USD wird mit dem Wechselkurs des Tages in Euro umgerechnet", e2b.isOk() && "BBB".equals(e2b.getSymbol()) && e2b.getKurse().size() == 3
        && e2b.getKurse().get(0).getKurs().compareTo(new BigDecimal("5")) == 0 && e2b.getKurse().get(1).getKurs().compareTo(new BigDecimal("5.5")) == 0
        && e2b.getKurse().get(2).getKurs().compareTo(new BigDecimal("3")) == 0);
    pruefe("umgerechneter Kurs: Einheit Euro, Quelle nennt die Umrechnung", "EUR".equals(e2b.getKurse().get(0).getEinheit())
        && "Test (USD umgerechnet)".equals(e2b.getKurse().get(0).getQuelle()) && ISIN.equals(e2b.getKurse().get(0).getIsin()));
    pruefe("Wechselkurs wird mit Vorlauf vor dem ersten Tag geholt", q2b.abgefragt.contains("EURUSD=X"));

    // 2c) Euro-Kurs hat Vorrang vor Umrechnung; dann wird kein Wechselkurs geholt
    Attrappe q2c = new Attrappe();
    List<Kursquelle.Treffer> tr2c = new ArrayList<Kursquelle.Treffer>();
    tr2c.add(new Kursquelle.Treffer("CCC", "US", "Beispiel"));
    tr2c.add(new Kursquelle.Treffer("CCC.DE", "Xetra", "Beispiel"));
    q2c.treffer.put(ISIN, tr2c);
    q2c.verlaeufe.put("CCC", verlauf("CCC", "USD", "2030-05-01", "10.0"));
    q2c.verlaeufe.put("CCC.DE", verlauf("CCC.DE", "EUR", "2030-05-01", "8.0"));
    KursAbruf.Ergebnis e2c = KursAbruf.hole(q2c, ISIN, null, von, bis);
    pruefe("Euro-Kurs hat Vorrang vor Umrechnung", e2c.isOk() && "CCC.DE".equals(e2c.getSymbol()) && "Test".equals(e2c.getKurse().get(0).getQuelle())
        && !q2c.abgefragt.contains("EURUSD=X"));

    // 2d) Wechselkurs zu alt (mehr als sieben Tage vor dem Kurs): der Tag bleibt aus
    Attrappe q2d = new Attrappe();
    List<Kursquelle.Treffer> tr2d = new ArrayList<Kursquelle.Treffer>();
    tr2d.add(new Kursquelle.Treffer("DDD", "US", "Beispiel"));
    q2d.treffer.put(ISIN, tr2d);
    q2d.verlaeufe.put("DDD", verlauf("DDD", "USD", "2030-05-01", "10.0", "2030-05-03", "12.0"));
    q2d.verlaeufe.put("EURUSD=X", verlauf("EURUSD=X", "USD", "2030-04-20", "2.0", "2030-05-02", "4.0"));
    KursAbruf.Ergebnis e2d = KursAbruf.hole(q2d, ISIN, null, von, bis);
    pruefe("zu alter Wechselkurs: Tag bleibt aus", e2d.isOk() && e2d.getKurse().size() == 1 && F.format(e2d.getKurse().get(0).getTag()).equals("2030-05-03")
        && e2d.getKurse().get(0).getKurs().compareTo(new BigDecimal("3")) == 0);
    // 2e) Pence (GBp): durch 100 in Pfund, dann mit EURGBP=X in Euro: 900 Pence = 9 Pfund, bei 0,8 Pfund je Euro 11,25 Euro
    Attrappe q2e = new Attrappe();
    List<Kursquelle.Treffer> tr2e = new ArrayList<Kursquelle.Treffer>();
    tr2e.add(new Kursquelle.Treffer("EEE.L", "LSE", "Beispiel"));
    q2e.treffer.put(ISIN, tr2e);
    q2e.verlaeufe.put("EEE.L", verlauf("EEE.L", "GBp", "2030-05-01", "900"));
    q2e.verlaeufe.put("EURGBP=X", verlauf("EURGBP=X", "GBP", "2030-04-30", "0.8"));
    KursAbruf.Ergebnis e2e = KursAbruf.hole(q2e, ISIN, null, von, bis);
    pruefe("Pence (GBp): umgerechnet in Euro", e2e.isOk() && e2e.getKurse().size() == 1 && e2e.getKurse().get(0).getKurs().compareTo(new BigDecimal("11.25")) == 0
        && "EUR".equals(e2e.getKurse().get(0).getEinheit()) && "EEE.L".equals(e2e.getSymbol()));
    pruefe("Pence (GBp): Quelle nennt die Umrechnung", "Test (GBp umgerechnet)".equals(e2e.getKurse().get(0).getQuelle()));
    pruefe("Pence (GBp): Wechselkurs des Pfunds", q2e.abgefragt.contains("EURGBP=X") && !q2e.abgefragt.contains("EURGBp=X"));

    // 2f) GBX heisst dasselbe wie GBp; ein Kurs in Pfund (GBP) wird nur durch den Wechselkurs geteilt, nicht durch 100
    Attrappe q2f = new Attrappe();
    List<Kursquelle.Treffer> tr2f = new ArrayList<Kursquelle.Treffer>();
    tr2f.add(new Kursquelle.Treffer("FFF.L", "LSE", "Beispiel"));
    q2f.treffer.put(ISIN, tr2f);
    q2f.verlaeufe.put("FFF.L", verlauf("FFF.L", "GBX", "2030-05-01", "400"));
    q2f.verlaeufe.put("EURGBP=X", verlauf("EURGBP=X", "GBP", "2030-04-30", "0.8"));
    KursAbruf.Ergebnis e2f = KursAbruf.hole(q2f, ISIN, null, von, bis);
    pruefe("GBX wie GBp", e2f.isOk() && e2f.getKurse().get(0).getKurs().compareTo(new BigDecimal("5")) == 0);
    Attrappe q2g = new Attrappe();
    List<Kursquelle.Treffer> tr2g = new ArrayList<Kursquelle.Treffer>();
    tr2g.add(new Kursquelle.Treffer("GGG.L", "LSE", "Beispiel"));
    q2g.treffer.put(ISIN, tr2g);
    q2g.verlaeufe.put("GGG.L", verlauf("GGG.L", "GBP", "2030-05-01", "4.0"));
    q2g.verlaeufe.put("EURGBP=X", verlauf("EURGBP=X", "GBP", "2030-04-30", "0.8"));
    KursAbruf.Ergebnis e2g = KursAbruf.hole(q2g, ISIN, null, von, bis);
    pruefe("Pfund (GBP): nur Wechselkurs, kein Teilen durch 100", e2g.isOk() && e2g.getKurse().get(0).getKurs().compareTo(new BigDecimal("5")) == 0
        && "Test (GBP umgerechnet)".equals(e2g.getKurse().get(0).getQuelle()));

    // 2h) Pence ohne Wechselkurs: Fehlertext nennt das Symbol des Pfunds
    Attrappe q2h = new Attrappe();
    List<Kursquelle.Treffer> tr2h = new ArrayList<Kursquelle.Treffer>();
    tr2h.add(new Kursquelle.Treffer("HHH.L", "LSE", "Beispiel"));
    q2h.treffer.put(ISIN, tr2h);
    q2h.verlaeufe.put("HHH.L", verlauf("HHH.L", "GBp", "2030-05-01", "900"));
    KursAbruf.Ergebnis e2h = KursAbruf.hole(q2h, ISIN, null, von, bis);
    pruefe("Pence ohne Wechselkurs: Fehler nennt EURGBP=X", !e2h.isOk() && e2h.getFehler().contains("EURGBP=X"));

    // 3) kein Treffer
    KursAbruf.Ergebnis e3 = KursAbruf.hole(new Attrappe(), ISIN, null, von, bis);
    pruefe("kein Symbol gefunden", !e3.isOk() && e3.getFehler().contains("keine Symbole") && e3.getFehler().contains("von Hand"));

    // 4) Suche scheitert
    Attrappe q4 = new Attrappe();
    q4.sucheFehler = "Yahoo bremst";
    KursAbruf.Ergebnis e4 = KursAbruf.hole(q4, ISIN, null, von, bis);
    pruefe("Suchfehler wird weitergereicht", !e4.isOk() && "Yahoo bremst".equals(e4.getFehler()));

    // 5) Symbol vorgegeben: keine Suche, nur dieses Symbol
    Attrappe q5 = new Attrappe();
    q5.sucheFehler = "darf nicht gesucht werden";
    q5.verlaeufe.put("CCC.DE", verlauf("CCC.DE", "EUR", "2030-05-02", "3.5"));
    KursAbruf.Ergebnis e5 = KursAbruf.hole(q5, ISIN, " CCC.DE ", von, bis);
    pruefe("vorgegebenes Symbol ohne Suche", e5.isOk() && "CCC.DE".equals(e5.getSymbol()) && e5.getKurse().size() == 1 && q5.abgefragt.size() == 1);

    // 6) vorgegebenes Symbol liefert Fehler: kein Ausweichen auf Suche
    Attrappe q6 = new Attrappe();
    q6.fehlerJeSymbol.put("DDD.DE", "Yahoo antwortet mit Fehler 404");
    q6.treffer.put(ISIN, tr);
    KursAbruf.Ergebnis e6 = KursAbruf.hole(q6, ISIN, "DDD.DE", von, bis);
    pruefe("Fehler beim vorgegebenen Symbol", !e6.isOk() && e6.getFehler().contains("404") && q6.abgefragt.size() == 1);

    // 7) leerer Zeitraum
    Attrappe q7 = new Attrappe();
    q7.verlaeufe.put("EEE.DE", verlauf("EEE.DE", "EUR"));
    KursAbruf.Ergebnis e7 = KursAbruf.hole(q7, ISIN, "EEE.DE", von, bis);
    pruefe("keine Kurse im Zeitraum", !e7.isOk() && e7.getFehler().contains("keine Kurse"));

    // 8) hoechstens acht Kandidaten, doppelte Symbole nur einmal, Fehlertext nennt jeden Versuch
    Attrappe q8 = new Attrappe();
    List<Kursquelle.Treffer> viele = new ArrayList<Kursquelle.Treffer>();
    for (int i = 0; i < 10; ++i)
    {
      viele.add(new Kursquelle.Treffer("S" + i, "X", "n"));
      q8.fehlerJeSymbol.put("S" + i, "Fehler " + i);
    }
    viele.add(1, new Kursquelle.Treffer("S0", "Y", "doppelt"));
    q8.treffer.put(ISIN, viele);
    KursAbruf.Ergebnis e8 = KursAbruf.hole(q8, ISIN, null, von, bis);
    pruefe("nur acht Kandidaten werden probiert, Doppelte einmal", q8.abgefragt.size() == 8 && !e8.isOk());
    pruefe("Liste nennt jeden Versuch mit Grund", e8.getFehler().startsWith("Kein Euro-Kurs gefunden. Versucht: S0 (Fehler 0), S1 (Fehler 1)")
        && e8.getFehler().contains("S7 (Fehler 7)") && !e8.getFehler().contains("S8") && e8.getFehler().contains("von Hand"));

    // 8b) gemischte Gruende: Fremdwaehrung, keine Kurse im Zeitraum, tot seit langem, nie Daten
    Attrappe q8b = new Attrappe();
    List<Kursquelle.Treffer> gemischt = new ArrayList<Kursquelle.Treffer>();
    gemischt.add(new Kursquelle.Treffer("G1.L", "L", "n"));
    gemischt.add(new Kursquelle.Treffer("G2.SG", "SG", "n"));
    gemischt.add(new Kursquelle.Treffer("G3.F", "F", "n"));
    q8b.treffer.put(ISIN, gemischt);
    q8b.verlaeufe.put("G1.L", verlauf("G1.L", "USD", "2030-05-01", "9.0"));
    q8b.verlaeufe.put("G2.SG", verlauf("G2.SG", "EUR"));
    q8b.verlaeufeLang.put("G2.SG", verlauf("G2.SG", "EUR", "2029-03-04", "7.0", "2029-03-05", "7.1"));
    q8b.verlaeufe.put("G3.F", verlauf("G3.F", "EUR"));
    KursAbruf.Ergebnis e8b = KursAbruf.hole(q8b, ISIN, null, von, bis);
    pruefe("gemischte Gruende in der Liste", !e8b.isOk() && e8b.getFehler().contains("G1.L (USD)") && e8b.getFehler().contains("G2.SG (zuletzt 05.03.2029)")
        && e8b.getFehler().contains("G3.F (keine Kurse)"));
    // Einzelversuch mit altem Symbol nennt das letzte Datum im ganzen Satz
    Attrappe q8c = new Attrappe();
    q8c.verlaeufe.put("H1.SG", verlauf("H1.SG", "EUR"));
    q8c.verlaeufeLang.put("H1.SG", verlauf("H1.SG", "EUR", "2029-03-05", "7.1"));
    KursAbruf.Ergebnis e8c = KursAbruf.hole(q8c, ISIN, "H1.SG", von, bis);
    pruefe("Einzelversuch nennt letztes Datum", !e8c.isOk() && e8c.getFehler().contains("keine Kurse") && e8c.getFehler().contains("05.03.2029"));
    // Ein spaeterer Kandidat rettet den Abruf trotz fruehere Fehler
    Attrappe q8d = new Attrappe();
    List<Kursquelle.Treffer> rettung = new ArrayList<Kursquelle.Treffer>();
    rettung.add(new Kursquelle.Treffer("R1.SG", "SG", "n"));
    rettung.add(new Kursquelle.Treffer("R2.MI", "MI", "n"));
    q8d.treffer.put(ISIN, rettung);
    q8d.verlaeufe.put("R1.SG", verlauf("R1.SG", "EUR"));
    q8d.verlaeufe.put("R2.MI", verlauf("R2.MI", "EUR", "2030-05-02", "4.2"));
    KursAbruf.Ergebnis e8d = KursAbruf.hole(q8d, ISIN, null, von, bis);
    pruefe("spaeterer Kandidat liefert Kurse", e8d.isOk() && "R2.MI".equals(e8d.getSymbol()) && e8d.getFehler() == null);

    // 10) WKN-Vorschlaege: nur Euro-Symbole mit Kursen, nie gespeichert, Name zur Pruefung
    Attrappe q10 = new Attrappe();
    List<Kursquelle.Treffer> t10 = new ArrayList<Kursquelle.Treffer>();
    t10.add(new Kursquelle.Treffer("W1.SG", "SG", "n"));
    q10.treffer.put(ISIN, t10);
    q10.verlaeufe.put("W1.SG", verlauf("W1.SG", "EUR"));
    List<Kursquelle.Treffer> w10 = new ArrayList<Kursquelle.Treffer>();
    w10.add(new Kursquelle.Treffer("W1.SG", "SG", "schon probiert"));
    w10.add(new Kursquelle.Treffer("W2.DE", "XETRA", "Beispiel Fonds Euro"));
    w10.add(new Kursquelle.Treffer("W3.L", "LSE", "Beispiel Fonds Dollar"));
    w10.add(new Kursquelle.Treffer("W4.F", "FRA", "Beispiel ohne Daten"));
    q10.wknTreffer.put("A1B2C3", w10);
    q10.verlaeufe.put("W2.DE", verlauf("W2.DE", "EUR", "2030-05-02", "5.5"));
    q10.verlaeufe.put("W3.L", verlauf("W3.L", "USD", "2030-05-02", "6.5"));
    q10.verlaeufe.put("W4.F", verlauf("W4.F", "EUR"));
    KursAbruf.Ergebnis e10 = KursAbruf.hole(q10, ISIN, "A1B2C3", null, von, bis);
    pruefe("Vorschlag nennt Euro-Symbol mit Namen", !e10.isOk() && e10.getFehler().contains("Vorschlag aus der WKN-Suche") && e10.getFehler().contains("W2.DE (Beispiel Fonds Euro)"));
    pruefe("Dollar, leer und schon probiert sind kein Vorschlag", !e10.getFehler().contains("W3.L (Beispiel") && !e10.getFehler().contains("W4.F (Beispiel")
        && !e10.getFehler().contains("schon probiert"));
    pruefe("Vorschlag wird nicht gespeichert", e10.getKurse().size() == 0 && e10.getSymbol() == null);
    pruefe("Fehlertext hat Hinweis zum Pruefen", e10.getFehler().contains("bitte pr\u00fcfen"));

    // 10b) ohne WKN oder mit vorgegebenem Symbol keine WKN-Suche; Fehler der WKN-Suche stoert nicht
    KursAbruf.hole(q10, ISIN, null, null, von, bis);
    KursAbruf.hole(q10, ISIN, "A1B2C3", "W1.SG", von, bis);
    pruefe("ohne WKN und mit Symbol keine WKN-Suche", q10.wknAnfragen == 1);
    q10.wknFehler = "Yahoo antwortet mit Fehler 500";
    KursAbruf.Ergebnis e10b = KursAbruf.hole(q10, ISIN, "A1B2C3", null, von, bis);
    pruefe("Fehler der WKN-Suche wird ignoriert", !e10b.isOk() && !e10b.getFehler().contains("Vorschlag") && e10b.getFehler().contains("W1.SG"));
    // 10c) Yahoo kennt die ISIN gar nicht, die WKN-Suche hat einen Vorschlag
    Attrappe q10c = new Attrappe();
    q10c.wknTreffer.put("A1B2C3", w10.subList(1, 2));
    q10c.verlaeufe.put("W2.DE", verlauf("W2.DE", "EUR", "2030-05-02", "5.5"));
    KursAbruf.Ergebnis e10c = KursAbruf.hole(q10c, ISIN, "A1B2C3", null, von, bis);
    pruefe("keine ISIN-Treffer, aber WKN-Vorschlag", !e10c.isOk() && e10c.getFehler().startsWith("Yahoo kennt keine Symbole") && e10c.getFehler().contains("W2.DE")
        && e10c.getFehler().endsWith("von Hand eintragen."));

    // 9) Waehrung unbekannt (null) wird als EUR behandelt
    Attrappe q9 = new Attrappe();
    q9.verlaeufe.put("FFF.DE", verlauf("FFF.DE", null, "2030-05-01", "1.5"));
    pruefe("fehlende Waehrungsangabe ist erlaubt", KursAbruf.hole(q9, ISIN, "FFF.DE", von, bis).isOk());

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in KursAbrufTest");
      System.exit(1);
    }
    System.out.println("KursAbrufTest: alles in Ordnung");
  }
}
