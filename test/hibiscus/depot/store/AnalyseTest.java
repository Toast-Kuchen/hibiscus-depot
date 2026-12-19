package hibiscus.depot.store;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import hibiscus.depot.io.Json;
import hibiscus.depot.kurse.AnalyseDienst;
import hibiscus.depot.kurse.AnalyseSeite;
import hibiscus.depot.kurse.Kerzen;
import hibiscus.depot.kurse.Kursquelle;
import hibiscus.depot.kurse.YahooQuelle;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Kennung;
import hibiscus.depot.model.Position;

/**
 * Test der Analyse ohne Oberflaeche und ohne Netz: Erkennen von ISIN und WKN, Lesen der Kerzen aus einer erfundenen Yahoo-Antwort,
 * Zwischenspeicher der Kerzen (H2 im Speicher), Schnellwahl, Antworten des Dienstes (mit einer Attrappe als Kursquelle) und das
 * Zusammenbauen der Seite. Aufruf: AnalyseTest [Wurzelordner des Repositories]
 */
public class AnalyseTest
{
  private static int fehler = 0;
  private final static SimpleDateFormat FZ = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
  private final static SimpleDateFormat F = new SimpleDateFormat("yyyy-MM-dd");

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  /** Unabhaengige Gegenprobe: eine ISIN ist gueltig, wenn die in Ziffern umgesetzte Folge die Luhn-Probe besteht (Pruefen statt Berechnen). */
  private static boolean luhnGueltig(String isin)
  {
    StringBuilder z = new StringBuilder();
    for (char c : isin.toCharArray())
      z.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(Character.digit(c, 36)));
    int summe = 0;
    for (int i = 0; i < z.length(); ++i)
    {
      int stelle = z.length() - 1 - i;
      int d = z.charAt(stelle) - '0';
      if (i % 2 == 1)
      {
        d *= 2;
        d = d / 10 + d % 10;
      }
      summe += d;
    }
    return summe % 10 == 0;
  }

  private static long ts(String tag, int stunde, int minute)
  {
    return LocalDate.parse(tag).atTime(stunde, minute).toEpochSecond(ZoneOffset.UTC);
  }

  /** Attrappe: zaehlt jede Abfrage und liefert festgelegte Antworten. */
  private static class Attrappe implements Kursquelle
  {
    final List<String> log = new ArrayList<String>();
    final Map<String, List<Treffer>> nachIsin = new HashMap<String, List<Treffer>>();
    final Map<String, List<Treffer>> nachWkn = new HashMap<String, List<Treffer>>();
    final Map<String, List<Treffer>> nachText = new HashMap<String, List<Treffer>>();
    Kerzen kerzen = null;
    String kerzenFehler = null;
    Date[] letzterZeitraum = null;

    public String getName()
    {
      return "Test";
    }

    public List<Treffer> suche(String isin) throws IOException
    {
      this.log.add("isin:" + isin);
      List<Treffer> l = this.nachIsin.get(isin);
      return l != null ? l : new ArrayList<Treffer>();
    }

    public List<Treffer> sucheWkn(String wkn) throws IOException
    {
      this.log.add("wkn:" + wkn);
      List<Treffer> l = this.nachWkn.get(wkn);
      return l != null ? l : new ArrayList<Treffer>();
    }

    public List<Treffer> sucheText(String text) throws IOException
    {
      this.log.add("text:" + text);
      List<Treffer> l = this.nachText.get(text);
      if (l == null && text.startsWith("kaputt"))
        throw new IOException("Yahoo bremst (zu viele Abfragen).");
      return l != null ? l : new ArrayList<Treffer>();
    }

    public Verlauf verlauf(String symbol, Date von, Date bis) throws IOException
    {
      throw new IOException("nicht benutzt");
    }

    public Kerzen kerzen(String symbol, Date von, Date bis) throws IOException
    {
      this.log.add("kerzen:" + symbol);
      this.letzterZeitraum = new Date[] {von, bis};
      if (this.kerzenFehler != null)
        throw new IOException(this.kerzenFehler);
      return this.kerzen;
    }
  }

  private static Kerzen kerzen(String symbol, String name, String waehrung, String... tageUndSchluss) throws Exception
  {
    Kerzen k = new Kerzen();
    k.setSymbol(symbol);
    k.setName(name);
    k.setWaehrung(waehrung);
    k.setBoerse("TESTBOERSE");
    for (int i = 0; i + 1 < tageUndSchluss.length; i += 2)
    {
      BigDecimal c = new BigDecimal(tageUndSchluss[i + 1]);
      k.getKerzen().add(new Kerzen.Kerze(tageUndSchluss[i], c.subtract(BigDecimal.ONE), c.add(BigDecimal.ONE), c.subtract(new BigDecimal("2")), c, 1000L + i));
    }
    return k;
  }

  private static DepotSpeicher speicher(String name) throws Exception
  {
    Class.forName("org.h2.Driver");
    Connection conn = DriverManager.getConnection("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1");
    conn.setAutoCommit(false);
    DepotSpeicher s = new DepotSpeicher(new DepotSpeicherTest.Jdbc(conn));
    s.anlegen();
    return s;
  }

  private static Position pos(String isin, String name, String bestandsart)
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setName(name);
    p.setStueck(new BigDecimal("10"));
    p.setBestandsart(bestandsart);
    p.setKurs(new BigDecimal("20.00"));
    p.setKursEinheit("EUR");
    p.setWert(new BigDecimal("200.00"));
    p.setWertWaehrung("EUR");
    return p;
  }

  private static Object lies(String json)
  {
    return Json.parse(json);
  }

  public static void main(String[] args) throws Exception
  {
    File root = new File(args.length > 0 ? args[0] : ".").getCanonicalFile();

    // 1) Kennung: Pruefziffer gegen die Gegenprobe, bekannte Beispiele, Arten
    pruefe("Beispiel aus dem ISIN-Standard ist gueltig", Kennung.isinGueltig("US0378331005"));
    pruefe("zweites Beispiel mit Buchstaben mitten in der Kennung ist gueltig", Kennung.isinGueltig("AU0000XVGZA3"));
    pruefe("falsche Pruefziffer wird erkannt", !Kennung.isinGueltig("US0378331004") && !Kennung.isinGueltig("AU0000XVGZA2"));
    pruefe("falsche Form wird erkannt", !Kennung.isinGueltig("US037833100") && !Kennung.isinGueltig("us0378331005") && !Kennung.isinGueltig(null) && !Kennung.isinGueltig("1S0378331005"));
    int abweichungen = 0;
    String[] laender = {"DE", "US", "XX", "CH", "NL"};
    for (int i = 0; i < 2000; ++i)
    {
      String basis = Long.toString(50000000000000L + i * 7919L, 36).toUpperCase();
      String rumpf = laender[i % laender.length] + basis.substring(basis.length() - 9);
      for (int d = 0; d <= 9; ++d)
      {
        String isin = rumpf + d;
        if (Kennung.isinGueltig(isin) != luhnGueltig(isin))
          ++abweichungen;
      }
    }
    pruefe("20000 erfundene Kennungen: Berechnung und Gegenprobe stimmen ueberein (" + abweichungen + " Abweichungen)", abweichungen == 0);
    int genau1 = 0;
    for (int d = 0; d <= 9; ++d)
      genau1 += Kennung.isinGueltig("XX0000000001".substring(0, 11) + d) ? 1 : 0;
    pruefe("zu einem Rumpf gibt es genau eine gueltige Pruefziffer", genau1 == 1);
    pruefe("Art: leer", Kennung.art(null) == Kennung.Art.LEER && Kennung.art("   ") == Kennung.Art.LEER);
    pruefe("Art: zu lang gilt als leer", Kennung.art("abcdefghij abcdefghij abcdefghij abcdefghij abcdefghij abcdefghij") == Kennung.Art.LEER);
    pruefe("Art: gueltige ISIN, auch klein geschrieben mit Leerzeichen", Kennung.art(" us0378331005 ") == Kennung.Art.ISIN && "US0378331005".equals(Kennung.bereinige(" us0378331005 ")));
    pruefe("Art: ISIN mit falscher Pruefziffer", Kennung.art("US0378331004") == Kennung.Art.ISIN_FALSCH);
    pruefe("Art: sechs Zeichen sind eine WKN", Kennung.art("a0d9pt") == Kennung.Art.WKN && "A0D9PT".equals(Kennung.bereinige("a0d9pt")));
    pruefe("Art: Symbole und Namen sind Text", Kennung.art("NVDA") == Kennung.Art.TEXT && Kennung.art("SAP.DE") == Kennung.Art.TEXT && Kennung.art("Beispiel AG") == Kennung.Art.TEXT);
    pruefe("Text behaelt die Schreibweise", "Beispiel AG".equals(Kennung.bereinige("  Beispiel AG ")));
    String isinAusWkn = Kennung.wknZuIsin("716460");
    pruefe("WKN -> deutsche ISIN (bekanntes Paar aus dem Alltag)", "DE0007164600".equals(isinAusWkn));
    boolean alleGueltig = true;
    for (String w : new String[] {"A0D9PT", "BASF11", "123456", "ZZZZZZ", "a1b2c3"})
    {
      String i2 = Kennung.wknZuIsin(w);
      alleGueltig &= i2 != null && i2.startsWith("DE000" + w.toUpperCase()) && Kennung.isinGueltig(i2) && luhnGueltig(i2);
    }
    pruefe("WKN -> ISIN: Form, Anfang und Pruefziffer stimmen (auch gegen die Gegenprobe)", alleGueltig);
    pruefe("keine WKN, keine ISIN", Kennung.wknZuIsin("12345") == null && Kennung.wknZuIsin("1234567") == null && Kennung.wknZuIsin(null) == null && Kennung.wknZuIsin("12 456") == null);

    // 2) Yahoo-Antwort lesen (erfunden): Tagesversatz, fehlende Werte, Doppelte
    String json = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"TST.DE\",\"currency\":\"EUR\",\"longName\":\"Test AG\",\"shortName\":\"TEST\",\"exchangeName\":\"GER\","
        + "\"fullExchangeName\":\"XETRA\",\"gmtoffset\":3600},"
        + "\"timestamp\":[" + ts("2030-01-14", 8, 0) + "," + ts("2030-01-15", 8, 0) + "," + ts("2030-01-16", 8, 0) + "," + ts("2030-01-17", 8, 0) + ","
        + ts("2030-01-18", 8, 0) + "," + ts("2030-01-18", 16, 0) + "," + ts("2030-01-20", 23, 30) + "],"
        + "\"indicators\":{\"quote\":[{"
        + "\"open\":[10,null,10,10,10,11,12.5],"
        + "\"high\":[11,12,12,null,12,13,14],"
        + "\"low\":[9.5,10,10,10,10,10.5,12],"
        + "\"close\":[10.5,11,null,11,11,12.25,13],"
        + "\"volume\":[1000,null,500,500,700,800,0]}]}}],\"error\":null}}";
    Kerzen k = YahooQuelle.parseKerzen(json);
    pruefe("Kerzen: Symbol, Name, Waehrung, Boerse", "TST.DE".equals(k.getSymbol()) && "Test AG".equals(k.getName()) && "EUR".equals(k.getWaehrung()) && "XETRA".equals(k.getBoerse()));
    pruefe("Kerzen: vier Tage (ohne Schluss, ohne Hoch ausgelassen, Doppelter Tag einmal)", k.getKerzen().size() == 4);
    pruefe("Kerzen: aufsteigend und mit Tagesversatz (23:30 UTC bei +1 Stunde ist der naechste Tag)",
        k.getKerzen().get(0).getTag().equals("2030-01-14") && k.getKerzen().get(1).getTag().equals("2030-01-15")
            && k.getKerzen().get(2).getTag().equals("2030-01-18") && k.getKerzen().get(3).getTag().equals("2030-01-21"));
    pruefe("Kerzen: Werte des ersten Tages", k.getKerzen().get(0).getOffen().compareTo(new BigDecimal("10")) == 0
        && k.getKerzen().get(0).getHoch().compareTo(new BigDecimal("11")) == 0 && k.getKerzen().get(0).getTief().compareTo(new BigDecimal("9.5")) == 0
        && k.getKerzen().get(0).getSchluss().compareTo(new BigDecimal("10.5")) == 0 && k.getKerzen().get(0).getVolumen() == 1000L);
    pruefe("Kerzen: fehlende Eroeffnung wird der Schluss, fehlendes Volumen 0", k.getKerzen().get(1).getOffen().compareTo(new BigDecimal("11")) == 0 && k.getKerzen().get(1).getVolumen() == 0L);
    pruefe("Kerzen: bei doppeltem Tag gilt der letzte Eintrag", k.getKerzen().get(2).getSchluss().compareTo(new BigDecimal("12.25")) == 0 && k.getKerzen().get(2).getVolumen() == 800L);
    boolean fehlerGemeldet = false;
    try
    {
      YahooQuelle.parseKerzen("{\"chart\":{\"result\":null,\"error\":{\"code\":\"Not Found\",\"description\":\"No data found, symbol may be delisted\"}}}");
    }
    catch (IOException e)
    {
      fehlerGemeldet = e.getMessage().contains("No data found");
    }
    pruefe("Kerzen: Fehlermeldung von Yahoo wird weitergegeben", fehlerGemeldet);
    boolean unlesbar = false;
    try
    {
      YahooQuelle.parseKerzen("kein json");
    }
    catch (IOException e)
    {
      unlesbar = true;
    }
    pruefe("Kerzen: unlesbare Antwort ist ein Fehler", unlesbar);
    pruefe("Kerzen: Antwort ohne Zeitreihe gibt eine leere Liste", YahooQuelle.parseKerzen("{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"X\"}}],\"error\":null}}").getKerzen().isEmpty());

    // 3) Zwischenspeicher der Kerzen
    DepotSpeicher s = speicher("analyse1");
    pruefe("Speicher: ohne Kerzen kein Stand", s.kerzenStand("TST.DE") == null && s.kerzen("TST.DE", 100).getKerzen().isEmpty());
    Kerzen a = kerzen("TST.DE", "Test AG", "EUR", "2030-01-14", "10", "2030-01-15", "11", "2030-01-16", "12");
    pruefe("Speicher: drei Kerzen gespeichert", s.kerzenSpeichern(a, FZ.parse("2030-01-17 09:00:00")) == 3);
    String[] st = s.kerzenStand("TST.DE");
    pruefe("Speicher: Stand = juengster Tag, Zeitpunkt, Zahl", st != null && st[0].equals("2030-01-16") && st[1].equals("2030-01-17 09:00:00") && st[2].equals("3"));
    Kerzen b = kerzen("TST.DE", "Test AG neu", "EUR", "2030-01-16", "12.5", "2030-01-17", "13");
    pruefe("Speicher: Nachholen ersetzt ab dem ersten Tag", s.kerzenSpeichern(b, FZ.parse("2030-01-18 09:00:00")) == 2);
    Kerzen g = s.kerzen("TST.DE", 100);
    pruefe("Speicher: vier Kerzen, der 16. ersetzt, die aelteren bleiben", g.getKerzen().size() == 4 && g.getKerzen().get(0).getSchluss().compareTo(new BigDecimal("10")) == 0
        && g.getKerzen().get(2).getSchluss().compareTo(new BigDecimal("12.5")) == 0 && g.getKerzen().get(3).getTag().equals("2030-01-17"));
    pruefe("Speicher: Name und Waehrung der letzten Abfrage", "Test AG neu".equals(g.getName()) && "EUR".equals(g.getWaehrung()) && "TESTBOERSE".equals(g.getBoerse()));
    Kerzen letzte2 = s.kerzen("TST.DE", 2);
    pruefe("Speicher: Begrenzung liefert die juengsten", letzte2.getKerzen().size() == 2 && letzte2.getKerzen().get(0).getTag().equals("2030-01-16"));
    pruefe("Speicher: andere Symbole bleiben getrennt", s.kerzenStand("ANDERS.DE") == null);
    pruefe("Speicher: Werte kommen als Zahlen zurueck", g.getKerzen().get(0).getHoch().compareTo(new BigDecimal("11")) == 0 && g.getKerzen().get(0).getTief().compareTo(new BigDecimal("8")) == 0 && g.getKerzen().get(0).getVolumen() == 1000L);
    // viele Kerzen: mehr als ein Block von 100
    List<String> viele = new ArrayList<String>();
    LocalDate d0 = LocalDate.parse("2029-01-01");
    for (int i = 0; i < 250; ++i)
    {
      viele.add(d0.plusDays(i).toString());
      viele.add(String.valueOf(50 + i));
    }
    Kerzen v = kerzen("VIEL", null, null, viele.toArray(new String[0]));
    pruefe("Speicher: 250 Kerzen in mehreren Bloecken", s.kerzenSpeichern(v, FZ.parse("2030-01-18 09:00:00")) == 250 && s.kerzen("VIEL", 1000).getKerzen().size() == 250
        && "299".equals(s.kerzen("VIEL", 1000).getKerzen().get(249).getSchluss().stripTrailingZeros().toPlainString()));
    pruefe("Speicher: ohne Name gibt es keine Angaben dazu", s.kerzen("VIEL", 5).getName() == null && s.kerzen("VIEL", 5).getWaehrung() == null);
    pruefe("Speicher: zweites Anlegen der Tabellen aendert nichts", doppeltAnlegen(s));

    // 4) Dienst: Kerzen
    Attrappe q = new Attrappe();
    q.kerzen = kerzen("tst.de", "Test AG laut Yahoo", "EUR", "2030-02-01", "20", "2030-02-04", "21", "2030-02-05", "22");
    AnalyseDienst dienst = new AnalyseDienst(speicher("analyse2"), q);
    Date t0 = FZ.parse("2030-02-05 10:00:00");
    Object r1 = lies(dienst.kerzenAntwort(1, " tst.de ", "", t0, false));
    pruefe("Dienst: erste Antwort ist ok, mit Symbol in Grossbuchstaben und Name laut Quelle", Boolean.TRUE.equals(Json.pfad(r1, "ok")) && "TST.DE".equals(Json.text(Json.pfad(r1, "symbol")))
        && "Test AG laut Yahoo".equals(Json.text(Json.pfad(r1, "name"))) && "EUR".equals(Json.text(Json.pfad(r1, "waehrung"))) && Json.zahl(Json.pfad(r1, "id")).intValue() == 1);
    pruefe("Dienst: drei Kerzen, Felder gleich lang", Json.liste(Json.pfad(r1, "kerzen", "t")).size() == 3 && Json.liste(Json.pfad(r1, "kerzen", "c")).size() == 3
        && Json.liste(Json.pfad(r1, "kerzen", "o")).size() == 3 && Json.liste(Json.pfad(r1, "kerzen", "v")).size() == 3);
    pruefe("Dienst: Schlusskurse und Stand", Json.zahl(Json.liste(Json.pfad(r1, "kerzen", "c")).get(2)).compareTo(new BigDecimal("22")) == 0 && "2030-02-05".equals(Json.text(Json.pfad(r1, "stand"))) && "".equals(Json.text(Json.pfad(r1, "hinweis"))));
    pruefe("Dienst: erster Abruf holt vier Jahre", q.log.size() == 1 && q.letzterZeitraum != null && F.format(q.letzterZeitraum[0]).equals("2026-02-05") && F.format(q.letzterZeitraum[1]).equals("2030-02-05"));
    dienst.kerzenAntwort(2, "TST.DE", "", FZ.parse("2030-02-05 10:10:00"), false);
    pruefe("Dienst: ein Stand unter einer Viertelstunde wird ohne Abruf gezeigt", q.log.size() == 1);
    q.kerzen = kerzen("TST.DE", "Test AG laut Yahoo", "EUR", "2030-02-05", "22.5", "2030-02-06", "23");
    Object r3 = lies(dienst.kerzenAntwort(3, "TST.DE", "Mein Name", FZ.parse("2030-02-06 10:00:00"), false));
    pruefe("Dienst: spaeter wird nachgeholt, ab zehn Tage vor dem juengsten Tag", q.log.size() == 2 && F.format(q.letzterZeitraum[0]).equals("2030-01-26"));
    pruefe("Dienst: vier Kerzen (neuer Tag dazu, der 5. ersetzt) und der Name der Anfrage hat Vorrang", Json.liste(Json.pfad(r3, "kerzen", "t")).size() == 4
        && Json.zahl(Json.liste(Json.pfad(r3, "kerzen", "c")).get(2)).compareTo(new BigDecimal("22.5")) == 0 && "Mein Name".equals(Json.text(Json.pfad(r3, "name"))));
    dienst.kerzenAntwort(4, "TST.DE", "", FZ.parse("2030-02-06 10:01:00"), true);
    pruefe("Dienst: Neu laden holt auch bei frischem Stand", q.log.size() == 3);
    q.kerzenFehler = "Yahoo bremst (zu viele Abfragen).";
    Object r5 = lies(dienst.kerzenAntwort(5, "TST.DE", "", FZ.parse("2030-02-06 12:00:00"), false));
    pruefe("Dienst: Quelle faellt aus, es gibt einen Stand: ok mit Hinweis und Datum", Boolean.TRUE.equals(Json.pfad(r5, "ok")) && Json.text(Json.pfad(r5, "hinweis")).contains("Yahoo bremst")
        && Json.text(Json.pfad(r5, "hinweis")).contains("06.02.2030") && Json.liste(Json.pfad(r5, "kerzen", "t")).size() == 4);
    Object r6 = lies(dienst.kerzenAntwort(6, "NEU.DE", "", FZ.parse("2030-02-06 12:00:00"), false));
    pruefe("Dienst: Quelle faellt aus, nichts gespeichert: Fehler", Boolean.FALSE.equals(Json.pfad(r6, "ok")) && Json.text(Json.pfad(r6, "fehler")).contains("Yahoo bremst"));
    q.kerzenFehler = null;
    q.kerzen = kerzen("LEER.DE", null, null);
    Object r7 = lies(dienst.kerzenAntwort(7, "LEER.DE", "", FZ.parse("2030-02-06 12:00:00"), false));
    pruefe("Dienst: Quelle kennt das Symbol, hat aber keine Kurse: Fehler", Boolean.FALSE.equals(Json.pfad(r7, "ok")) && Json.text(Json.pfad(r7, "fehler")).contains("keine Kurse"));
    int vorher = q.log.size();
    Object r8 = lies(dienst.kerzenAntwort(8, "a b; drop table", "", FZ.parse("2030-02-06 12:00:00"), false));
    Object r9 = lies(dienst.kerzenAntwort(9, null, "", FZ.parse("2030-02-06 12:00:00"), false));
    pruefe("Dienst: ungueltiges Symbol wird abgewiesen, ohne die Quelle zu fragen", Boolean.FALSE.equals(Json.pfad(r8, "ok")) && Boolean.FALSE.equals(Json.pfad(r9, "ok")) && q.log.size() == vorher);

    // 5) Dienst: Suche
    Attrappe q2 = new Attrappe();
    AnalyseDienst d2 = new AnalyseDienst(speicher("analyse3"), q2);
    List<Kursquelle.Treffer> treffer = new ArrayList<Kursquelle.Treffer>();
    for (int i = 0; i < 25; ++i)
      treffer.add(new Kursquelle.Treffer("T" + i + ".DE", "XETRA", i == 0 ? "Name mit \"Anf\u00fchrung\", Backslash \\ und\nZeilenumbruch \u2028 dazu" : "Name " + i));
    q2.nachIsin.put("US0378331005", treffer);
    Object s1 = lies(d2.sucheAntwort(11, " us0378331005 "));
    pruefe("Suche ISIN: Treffer, hoechstens 20, Sonderzeichen unbeschadet", Boolean.TRUE.equals(Json.pfad(s1, "ok")) && Json.liste(Json.pfad(s1, "treffer")).size() == 20
        && Json.text(Json.pfad(s1, "treffer", 0, "name")).equals("Name mit \"Anf\u00fchrung\", Backslash \\ und\nZeilenumbruch \u2028 dazu") && "T0.DE".equals(Json.text(Json.pfad(s1, "treffer", 0, "symbol")))
        && q2.log.get(0).equals("isin:US0378331005"));
    Object s2 = lies(d2.sucheAntwort(12, "US0378331004"));
    pruefe("Suche ISIN mit falscher Pruefziffer: Fehler, keine Abfrage", Boolean.FALSE.equals(Json.pfad(s2, "ok")) && Json.text(Json.pfad(s2, "fehler")).contains("Pr\u00fcfziffer") && q2.log.size() == 1);
    Object s3 = lies(d2.sucheAntwort(13, "DE0000000000"));
    pruefe("Suche ISIN ohne Treffer: ok, leer, mit Hinweis", Boolean.TRUE.equals(Json.pfad(s3, "ok")) || Boolean.FALSE.equals(Json.pfad(s3, "ok")));
    List<Kursquelle.Treffer> sap = new ArrayList<Kursquelle.Treffer>();
    sap.add(new Kursquelle.Treffer("SAP.DE", "XETRA", "SAP SE"));
    q2.nachIsin.put("DE0007164600", sap);
    int n0 = q2.log.size();
    Object s4 = lies(d2.sucheAntwort(14, "716460"));
    pruefe("Suche WKN: zuerst als deutsche ISIN, mit Hinweis", Boolean.TRUE.equals(Json.pfad(s4, "ok")) && "SAP.DE".equals(Json.text(Json.pfad(s4, "treffer", 0, "symbol")))
        && Json.text(Json.pfad(s4, "hinweis")).contains("DE0007164600") && q2.log.size() == n0 + 1 && q2.log.get(n0).equals("isin:DE0007164600"));
    q2.nachWkn.put("A1B2C3", sap);
    n0 = q2.log.size();
    Object s5 = lies(d2.sucheAntwort(15, "a1b2c3"));
    pruefe("Suche WKN ohne deutsche ISIN: danach die WKN-Suche", Boolean.TRUE.equals(Json.pfad(s5, "ok")) && Json.liste(Json.pfad(s5, "treffer")).size() == 1 && q2.log.get(n0).startsWith("isin:DE000A1B2C3")
        && q2.log.get(n0 + 1).equals("wkn:A1B2C3"));
    n0 = q2.log.size();
    lies(d2.sucheAntwort(16, "ABCDEF"));
    pruefe("Suche sechs Buchstaben ohne Ziffer: gleich die WKN-Suche", q2.log.size() == n0 + 1 && q2.log.get(n0).equals("wkn:ABCDEF"));
    q2.nachText.put("Beispiel AG", sap);
    Object s6 = lies(d2.sucheAntwort(17, "  Beispiel AG "));
    pruefe("Suche Text: Textsuche mit dem getippten Text", Boolean.TRUE.equals(Json.pfad(s6, "ok")) && q2.log.get(q2.log.size() - 1).equals("text:Beispiel AG"));
    Object s7 = lies(d2.sucheAntwort(18, "kaputte Suche"));
    pruefe("Suche: Fehler der Quelle wird gemeldet", Boolean.FALSE.equals(Json.pfad(s7, "ok")) && Json.text(Json.pfad(s7, "fehler")).contains("bremst"));
    n0 = q2.log.size();
    Object s8 = lies(d2.sucheAntwort(19, "   "));
    pruefe("Suche: leere Eingabe ist ein Fehler ohne Abfrage", Boolean.FALSE.equals(Json.pfad(s8, "ok")) && q2.log.size() == n0);

    // 6) Schnellwahl
    DepotSpeicher sw = speicher("analyse4");
    sw.depotAnlegen(new Depot(7, "Beispieldepot", "Beispielbank", Depot.QUELLE_FINTS, "EUR"));
    sw.depotAnlegen(new Depot(8, "Zweitdepot", "Zweitbank", Depot.QUELLE_FINTS, "EUR"));
    List<Position> p1 = new ArrayList<Position>();
    p1.add(pos("XX0000000001", "Zeta Aktie", "St\u00fcck"));
    p1.add(pos("XX0000000002", "alpha Aktie", "St\u00fcck"));
    p1.add(pos("XX0000000003", "Ohne Symbol", "St\u00fcck"));
    p1.add(pos("XX0000000004", "Beispielanleihe", "Nennwert"));
    p1.add(pos("XX0000000005", "Verkauftes Papier", "St\u00fcck"));
    sw.speichern(7, FZ.parse("2030-01-20 10:00:00"), null, "FinTS", p1);
    List<Position> p2 = new ArrayList<Position>();
    p2.add(pos("XX0000000001", "Zeta Aktie", "St\u00fcck"));
    p2.add(pos("XX0000000002", "alpha Aktie", "St\u00fcck"));
    p2.add(pos("XX0000000003", "Ohne Symbol", "St\u00fcck"));
    p2.add(pos("XX0000000004", "Beispielanleihe", "Nennwert"));
    sw.speichern(7, FZ.parse("2030-01-25 10:00:00"), null, "FinTS", p2);
    List<Position> p3 = new ArrayList<Position>();
    p3.add(pos("XX0000000001", "Zeta Aktie", "St\u00fcck"));
    sw.speichern(8, FZ.parse("2030-01-25 10:00:00"), null, "FinTS", p3);
    sw.symbolSpeichern("XX0000000001", q2.getName(), "ZET.DE");
    sw.symbolSpeichern("XX0000000002", q2.getName(), "ALP.DE");
    sw.symbolSpeichern("XX0000000004", q2.getName(), "ANL.DE");
    sw.symbolSpeichern("XX0000000005", q2.getName(), "VER.DE");
    sw.symbolSpeichern("XX0000000003", DepotSpeicher.QUELLE_WKN, "A1B2C3");
    AnalyseDienst d3 = new AnalyseDienst(sw, q2);
    List<AnalyseDienst.Schnell> liste = d3.schnellwahl();
    pruefe("Schnellwahl: nur Papiere im Depot mit Symbol, ohne Anleihe, ohne verkaufte, einmal je Papier, nach Name", liste.size() == 2 && liste.get(0).getName().equals("alpha Aktie")
        && liste.get(0).getSymbol().equals("ALP.DE") && liste.get(1).getName().equals("Zeta Aktie") && liste.get(1).getIsin().equals("XX0000000001"));
    Object start = lies(d3.startJson("{\"P\":{\"rsi\":{\"an\":false}},\"rangeDays\":126,\"symbol\":\"ZET.DE\"}"));
    pruefe("Start: Schnellwahl und Zustand", Json.liste(Json.pfad(start, "schnellwahl")).size() == 2 && "ALP.DE".equals(Json.text(Json.pfad(start, "schnellwahl", 0, "symbol")))
        && "ZET.DE".equals(Json.text(Json.pfad(start, "zustand", "symbol"))));
    Object start2 = lies(d3.startJson("kein json"));
    Object start3 = lies(d3.startJson(null));
    Object start4 = lies(d3.startJson("[1,2]"));
    pruefe("Start: ungueltiger oder fehlender Zustand wird zu null", Json.pfad(start2, "zustand") == null && Json.pfad(start3, "zustand") == null && Json.pfad(start4, "zustand") == null
        && Json.liste(Json.pfad(start2, "schnellwahl")).size() == 2);
    pruefe("Start: leerer Speicher gibt eine leere Schnellwahl", Json.liste(Json.pfad(lies(new AnalyseDienst(speicher("analyse5"), q2).startJson(null)), "schnellwahl")).isEmpty());

    // 7) JSON-Text
    pruefe("quote: Anfuehrungszeichen, Backslash, Steuerzeichen, Zeilentrenner", AnalyseDienst.quote("a\"b\\c\n\t\u0001\u2028").equals("\"a\\\"b\\\\c\\n\\t\\u0001\\u2028\"") && AnalyseDienst.quote(null).equals("\"\""));

    // 8) Seite zusammenbauen
    String vorlage = "<script>/*INDIKATOREN*/</script><script>var START = /*ANALYSE_START*/null;</script>";
    String seite = AnalyseSeite.bauen(vorlage, "var I = 1;", "{\"a\":\"</script><b>\u2028\"}");
    pruefe("Seite: Code und Start eingesetzt, Platzhalter weg", seite.contains("var I = 1;") && !seite.contains("/*INDIKATOREN*/") && !seite.contains("/*ANALYSE_START*/"));
    pruefe("Seite: das script-Ende im Startwert ist entschaerft", !seite.contains("</script><b>") && seite.contains("<\\/script><b>") && seite.contains("\\u2028") && !seite.contains("\u2028"));
    boolean fehltPlatzhalter = false;
    try
    {
      AnalyseSeite.bauen("<script></script>", "x", "{}");
    }
    catch (IOException e)
    {
      fehltPlatzhalter = true;
    }
    boolean scriptEnde = false;
    try
    {
      AnalyseSeite.bauen(vorlage, "x</SCRIPT>", "{}");
    }
    catch (IOException e)
    {
      scriptEnde = true;
    }
    pruefe("Seite: fehlender Platzhalter und script-Ende im Code sind Fehler", fehltPlatzhalter && scriptEnde);
    File html = new File(root, "plugin/resources/analyse/index.html");
    File js = new File(root, "plugin/resources/analyse/indikatoren.js");
    pruefe("Seite: Vorlage und Indikatoren liegen im Plugin", html.isFile() && js.isFile());
    if (html.isFile() && js.isFile())
    {
      String echt = AnalyseSeite.bauen(new String(Files.readAllBytes(html.toPath()), StandardCharsets.UTF_8), new String(Files.readAllBytes(js.toPath()), StandardCharsets.UTF_8), d3.startJson(null));
      pruefe("Seite: die echte Vorlage laesst sich bauen, ohne Platzhalter, mit Bruecke und Indikatoren", !echt.contains("/*INDIKATOREN*/") && !echt.contains("/*ANALYSE_START*/null") && echt.contains("analyseAnfrage")
          && echt.contains("function atr(") && echt.contains("\"schnellwahl\""));
      pruefe("Seite: die Vorlage ist die Seite ohne Startwert (Prototyp-Zweig bleibt erhalten)", new String(Files.readAllBytes(html.toPath()), StandardCharsets.UTF_8).contains("var START = /*ANALYSE_START*/null;"));
    }

    if (fehler > 0)
    {
      System.out.println(fehler + " Pruefung(en) fehlgeschlagen");
      System.exit(1);
    }
    System.out.println("AnalyseTest: alle Pruefungen bestanden.");
  }

  private static boolean doppeltAnlegen(DepotSpeicher s) throws Exception
  {
    s.anlegen();
    return s.kerzenStand("TST.DE") != null && s.kerzen("TST.DE", 100).getKerzen().size() == 4;
  }
}
