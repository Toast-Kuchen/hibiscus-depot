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
import hibiscus.depot.kurse.Nachricht;
import hibiscus.depot.kurse.OpenFigi;
import hibiscus.depot.kurse.RssQuelle;
import hibiscus.depot.kurse.WknAufloeser;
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
    List<Nachricht> nachrichten = null;
    String nachrichtenFehler = null;

    public String getName()
    {
      return "Test";
    }

    public List<Nachricht> nachrichten(String symbol) throws IOException
    {
      this.log.add("news:" + symbol);
      if (this.nachrichtenFehler != null)
        throw new IOException(this.nachrichtenFehler);
      return this.nachrichten != null ? this.nachrichten : new ArrayList<Nachricht>();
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

  /** Attrappe fuer den WKN-Dienst: festgelegte Zuordnungen, zaehlt jede Frage. */
  private static class FigiAttrappe implements WknAufloeser
  {
    final List<String> log = new ArrayList<String>();
    final Map<String, List<Zuordnung>> nachWkn = new HashMap<String, List<Zuordnung>>();
    String fehler = null;

    public String getName()
    {
      return "Figi-Test";
    }

    public List<Zuordnung> aufloesen(String wkn) throws IOException
    {
      this.log.add("figi:" + wkn);
      if (this.fehler != null)
        throw new IOException(this.fehler);
      List<Zuordnung> l = this.nachWkn.get(wkn);
      return l != null ? l : new ArrayList<Zuordnung>();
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
    Object s3 = lies(d2.sucheAntwort(13, "AU0000XVGZA3"));
    pruefe("Suche ISIN ohne Treffer: ok, keine Treffer, mit Hinweis", Boolean.TRUE.equals(Json.pfad(s3, "ok")) && Json.liste(Json.pfad(s3, "treffer")).isEmpty()
        && Json.text(Json.pfad(s3, "hinweis")).contains("kennt diese ISIN nicht"));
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
      pruefe("Seite: die echte Vorlage fragt Nachrichten und Links ueber die Bruecke und zeigt Titel nur als Text", echt.contains("anfrage('news'") && echt.contains("anfrage('oeffne'") && echt.contains("id=\"newsLaden\"")
          && echt.contains("b.textContent = x.titel;") && !echt.contains("innerHTML = x.titel"));
      RssQuelle rqS = new RssQuelle();
      int quellenOk = 0;
      java.util.regex.Matcher mNews = java.util.regex.Pattern.compile("NEWS_ELEMENTE = \\[([^\\]]*)\\]").matcher(echt);
      String newsEl = mNews.find() ? mNews.group(1) : "";
      for (String qk : RssQuelle.kennungen())
      {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b" + qk + ": \\{ name: '" + java.util.regex.Pattern.quote(rqS.getName(qk)) + "', box: '(\\w+)', lang: '(\\w+)' \\}").matcher(echt);
        if (m.find() && echt.contains("id=\"" + m.group(1) + "\" checked") && newsEl.contains("'" + m.group(1) + "'") && m.group(2).equals(RssQuelle.sprache(qk)))
          ++quellenOk;
      }
      int boxen = 0;
      for (int pos = echt.indexOf("box: '"); pos >= 0; pos = echt.indexOf("box: '", pos + 1))
        ++boxen;
      pruefe("Seite und Dienst kennen dieselben Quellen: jede hat in der Seite Namen, Kaestchen (zu Beginn angehakt) und Eintrag in der Sperrliste (" + quellenOk + " von " + RssQuelle.kennungen().length + ", " + boxen + " Eintraege)",
          quellenOk == RssQuelle.kennungen().length && boxen == RssQuelle.kennungen().length && quellenOk == 11);
      pruefe("Seite: Sprachwahl Deutsch (zu Beginn angehakt) und Englisch (zu Beginn nicht), Quellen nach Sprache ein- und ausgeblendet, gemerkt samt Sprachliste",
          echt.contains("id=\"sprDe\" checked") && echt.contains("id=\"sprEn\" title=") && !echt.contains("id=\"sprEn\" checked") && newsEl.contains("'sprDe'") && newsEl.contains("'sprEn'")
          && echt.contains("function zeigeQuellenNachSprache()") && echt.contains("parentNode.hidden = !s[ALLG[k].lang]") && echt.contains("sprachen: sprachenListe()") && echt.contains("setzeSprachen(z.sprachen);")
          && echt.contains(".newsopt label[hidden] { display:none; }") && echt.contains("Bitte mindestens eine Sprache ankreuzen."));
      pruefe("Seite: der ADX/DMI-Knopf wechselt zwischen 21 und 14 und nennt in der Beschriftung, was der naechste Klick einstellt", echt.contains("P.adx.n = P.adx.n === 21 ? 14 : 21;") && echt.contains("'ADX/DMI auf ' + ziel")
          && echt.contains("id=\"adx21\"") && echt.contains("ADX/DMI auf 21</button>"));
      // Zuklappen: Kaestchen je Fenster, Streifen, Merken
      java.util.regex.Matcher mFenster = java.util.regex.Pattern.compile("FENSTER_IDS = \\[([^\\]]*)\\]").matcher(echt);
      String fensterIds = mFenster.find() ? mFenster.group(1).replace("'", "").replace(" ", "") : "";
      java.util.regex.Matcher mListe = java.util.regex.Pattern.compile("function paneListe\\(\\) \\{([^}]*)\\}").matcher(echt);
      String paneKopf = mListe.find() ? mListe.group(1) : "";
      boolean paneGleich = !paneKopf.isEmpty();
      for (String pid : new String[] { "price", "vol", "adx", "dmi", "rsi", "macd" })
        paneGleich &= paneKopf.contains("'" + pid + "'") && fensterIds.contains(pid);
      pruefe("Seite: jedes Fenster ist zuklappbar (Kennungen der gemerkten Fenster = Fensterliste der Seite) und der Zustand wird gemerkt und bereinigt", paneGleich && "price,vol,adx,dmi,rsi,macd".equals(fensterIds)
          && echt.contains(", zu: zu, groesse: GR }) }))") && echt.contains("zu = bereinigeZu(z.zu);") && echt.contains("if (q[id] === true) out[id] = true;"));
      pruefe("Seite: Kaestchen mit Hinweistexten, zugeklappt nur ein Streifen von 24 Pixeln, Standard klappt alles auf",
          echt.contains("'Fenster aufklappen'") && echt.contains("'Fenster zuklappen'") && echt.contains("var ZU_H = 24,") && echt.contains("P = kopie(STANDARD); zu = {};")
              && echt.contains("Zugeklappte Fenster werden wieder aufgeklappt, und die Gr\u00f6\u00dfe der Diagramme ist wieder die Standardgr\u00f6\u00dfe.") && echt.contains("GR = { w: 0, f: 1 }; rechne();") && echt.contains("if (p.zu) return;   // zugeklappt: keine Punkte und Marken"));
      pruefe("Seite: Gr\u00f6\u00dfe von Hand (Griff, Breite und H\u00f6henfaktor, Grenzen, Bildpunktschutz, merken und bereinigen, Zur\u00fccksetzen)",
          echt.contains("var GR = { w: 0, f: 1 };") && echt.contains("var MAX_PIXEL = 25e6;") && echt.contains("function griffBei(x, y)") && echt.contains("function bereinigeGroesse(q)") && echt.contains("q.w >= 420 && q.w <= 4000") && echt.contains("q.f >= 0.5 && q.f <= 3")
              && echt.contains("GR = bereinigeGroesse(z.groesse);") && echt.contains("GR = bereinigeGroesse(d.GR);") && echt.contains("id=\"groesseNeu\"") && echt.contains("function groesseZurueck()") && echt.contains(".wrap.breit { max-width:none; }")
              && echt.contains("w * h * dpr0 * dpr0 > MAX_PIXEL") && echt.contains("if (griffBei(x, y)) { groesseZurueck(); return; }"));
      pruefe("Seite: Lineal (Knopf, Umschalt-Ziehen, Zeichnen mit Kasten, Esc, Klick l\u00f6scht, Messung h\u00e4ngt an Kerzen und Werten, Papierwechsel l\u00f6scht)",
          echt.contains("id=\"linealKnopf\"") && echt.contains("function zeichneLineal()") && echt.contains("(linealAn || ev.shiftKey)") && echt.contains("ev.key !== 'Escape'") && echt.contains("if (!z.bewegt) lin = null;")
              && echt.contains("lin = { pane: pe.id, i0: i, v0: wertAn(pe, y), i1: i, v1: wertAn(pe, y) };") && echt.contains("yV = {}; lin = null; }") && echt.contains("zeichneLineal();\n    zeichneFadenkreuz();"));
      pruefe("Seite: die Vorlage ist die Seite ohne Startwert (Prototyp-Zweig bleibt erhalten)", new String(Files.readAllBytes(html.toPath()), StandardCharsets.UTF_8).contains("var START = /*ANALYSE_START*/null;"));
    }


    // 9) Nachrichten: Bereinigen, Lesen der Yahoo-Antwort, Antworten des Dienstes, Links
    pruefe("Nachricht.text: Steuerzeichen und Leerraum werden zu einem Leerzeichen", "Hallo Welt !".equals(Nachricht.text("  Hallo\n\t Welt \u0000 ! ", 50)) && "a b".equals(Nachricht.text("a\u2028b", 50)));
    pruefe("Nachricht.text: nichts uebrig bleibt null", Nachricht.text(null, 10) == null && Nachricht.text("  \n\t ", 10) == null && Nachricht.text("\u0000\u0001", 10) == null);
    StringBuilder lang = new StringBuilder();
    for (int i = 0; i < 400; ++i)
      lang.append((char) ('a' + i % 26));
    String gekuerzt = Nachricht.text(lang.toString(), Nachricht.MAX_TITEL);
    pruefe("Nachricht.text: Laengeres wird auf 300 Zeichen mit Auslassungspunkten gekuerzt", gekuerzt.length() == 300 && gekuerzt.endsWith("\u2026") && gekuerzt.startsWith("abcdef"));
    String[] gut = {"https://finance.yahoo.com/news/abc-123.html", "http://x.example/a?b=c&d=e", "HTTPS://Example.com/x", "https://example.com:8443/a%20b#teil"};
    for (String gl : gut)
      pruefe("linkPruefen: angenommen " + gl, gl.equals(Nachricht.linkPruefen(gl)));
    StringBuilder zuLang = new StringBuilder("https://example.com/");
    while (zuLang.length() <= Nachricht.MAX_LINK)
      zuLang.append('a');
    String[] schlecht = {"javascript:alert(1)", "file:///etc/passwd", "ftp://x.example/a", "//example.com/x", "https://user:pw@example.com/", "https://exa mple.com", "https://example.com/\u00e4",
        "https:///nohost", "", "   ", "https://example.com/a\nb", "https://example.com/a\"b", "https://example.com/<b>", "data:text/html,<b>x</b>", "mailto:a@example.com", "https://", "example.com/ohne-schema", zuLang.toString()};
    for (String sl : schlecht)
      pruefe("linkPruefen: abgelehnt \"" + (sl.length() > 40 ? sl.substring(0, 40) : sl).replace("\n", "\\n") + "\"", Nachricht.linkPruefen(sl) == null);
    pruefe("linkPruefen: null wird abgelehnt", Nachricht.linkPruefen(null) == null);

    String yahooNews = "{\"quotes\":[],\"news\":["
        + "{\"uuid\":\"1\",\"title\":\"Neuere Meldung\",\"publisher\":\"Beispiel-Agentur\",\"link\":\"https://news.example/a\",\"providerPublishTime\":1700003600,\"type\":\"STORY\"},"
        + "{\"uuid\":\"2\",\"title\":\"  \u00c4ltere   Meldung\\n mit Umbruch \",\"publisher\":\"Muster\",\"link\":\"https://news.example/b\",\"providerPublishTime\":1700000000},"
        + "{\"uuid\":\"3\",\"title\":\"Ohne Link\",\"publisher\":\"X\",\"providerPublishTime\":1700001000},"
        + "{\"uuid\":\"4\",\"title\":\"Boeser Link\",\"link\":\"javascript:alert(1)\",\"providerPublishTime\":1700002000},"
        + "{\"uuid\":\"5\",\"title\":\"Doppelt gleicher Link\",\"link\":\"https://news.example/a\",\"providerPublishTime\":1700003000},"
        + "{\"uuid\":\"6\",\"title\":\"neuere meldung\",\"link\":\"https://news.example/c\",\"providerPublishTime\":1700003100},"
        + "{\"uuid\":\"7\",\"title\":\"Ohne Zeit\",\"link\":\"https://news.example/d\"},"
        + "{\"uuid\":\"8\",\"link\":\"https://news.example/e\",\"title\":\"\",\"providerPublishTime\":1700001100}]}";
    List<Nachricht> pn = YahooQuelle.parseNachrichten(yahooNews);
    pruefe("Yahoo-Nachrichten: unbrauchbare und doppelte Eintraege entfallen, juengster zuerst, ohne Zeit zuletzt", pn.size() == 3 && pn.get(0).getTitel().equals("Neuere Meldung") && pn.get(1).getLink().equals("https://news.example/b")
        && pn.get(2).getTitel().equals("Ohne Zeit") && pn.get(2).getZeit() == 0L);
    pruefe("Yahoo-Nachrichten: Titel bereinigt, Quelle und Zeit gelesen", pn.get(1).getTitel().equals("\u00c4ltere Meldung mit Umbruch") && "Muster".equals(pn.get(1).getQuelle()) && pn.get(0).getZeit() == 1700003600L
        && "Beispiel-Agentur".equals(pn.get(0).getQuelle()) && pn.get(2).getQuelle() == null);
    String nadr = YahooQuelle.nachrichtenAdresse(" ABC.DE ");
    pruefe("Yahoo-Nachrichten: Sprache und Region en-US und US (mit de-DE und DE kamen nur allgemeine Meldungen, keine zum Papier)",
        nadr.contains("lang=en-US") && nadr.contains("region=US") && !nadr.contains("de-DE") && !nadr.contains("region=DE"));
    pruefe("Yahoo-Nachrichten: nur Meldungen (keine Kurse), Zahl wie im Dienst, Symbol bereinigt am Ende", nadr.contains("quotesCount=0")
        && nadr.contains("newsCount=" + AnalyseDienst.MAX_NACHRICHTEN + "&") && nadr.endsWith("&q=ABC.DE"));
    pruefe("Yahoo-Nachrichten: Sonderzeichen im Symbol werden kodiert", YahooQuelle.nachrichtenAdresse("A&B=1").endsWith("&q=A%26B%3D1"));
    pruefe("Yahoo-Nachrichten: ohne Feld news oder mit falschem Feld ist die Liste leer", YahooQuelle.parseNachrichten("{\"quotes\":[]}").isEmpty() && YahooQuelle.parseNachrichten("{\"news\":\"x\"}").isEmpty()
        && YahooQuelle.parseNachrichten("{\"news\":[]}").isEmpty());
    boolean kaputtGelesen = false;
    try
    {
      YahooQuelle.parseNachrichten("{nicht json");
    }
    catch (IOException e)
    {
      kaputtGelesen = true;
    }
    pruefe("Yahoo-Nachrichten: unlesbare Antwort ist ein Fehler", kaputtGelesen);
    boolean symbolAbgewiesen = false;
    try
    {
      new YahooQuelle().nachrichten("a b; x");
    }
    catch (IOException e)
    {
      symbolAbgewiesen = e.getMessage().contains("Symbol");
    }
    pruefe("Yahoo-Nachrichten: ungueltiges Symbol wird vor dem Netz abgewiesen", symbolAbgewiesen);

    Attrappe q3 = new Attrappe();
    AnalyseDienst d4 = new AnalyseDienst(speicher("analyse6"), q3);
    List<Nachricht> meldungen = new ArrayList<Nachricht>();
    meldungen.add(new Nachricht("Boeser Link", "X", 1700000000L, "javascript:alert(1)"));
    meldungen.add(new Nachricht("Titel \"mit\" Anf\u00fchrung \\ und <b>Tag</b>", "Agentur \"A\"", 1700009999L, "https://news.example/sonder?x=1&y=%222%22"));
    meldungen.add(new Nachricht("   ", "Y", 1700000001L, "https://news.example/leer"));
    for (int i = 0; i < 12; ++i)
      meldungen.add(new Nachricht("Meldung " + i, "Quelle " + i, 1700000000L + i, "https://news.example/m" + i));
    meldungen.add(new Nachricht("Negative Zeit", null, -5L, "https://news.example/neg"));
    q3.nachrichten = meldungen;
    Date jetztN = FZ.parse("2030-02-06 12:00:00");
    Object n1 = lies(d4.nachrichtenAntwort(21, " tst.de ", jetztN));
    List<Object> nl = Json.liste(Json.pfad(n1, "nachrichten"));
    pruefe("Nachrichten: ok, Symbol in Grossbuchstaben, Quelle, Abrufzeit", Boolean.TRUE.equals(Json.pfad(n1, "ok")) && "TST.DE".equals(Json.text(Json.pfad(n1, "symbol"))) && "Test".equals(Json.text(Json.pfad(n1, "quelle")))
        && Json.zahl(Json.pfad(n1, "abruf")).longValue() == jetztN.getTime() / 1000L && Json.zahl(Json.pfad(n1, "id")).intValue() == 21 && q3.log.get(q3.log.size() - 1).equals("news:TST.DE"));
    pruefe("Nachrichten: hoechstens zehn, ungueltige Links und leere Titel zaehlen nicht mit", nl.size() == 10 && AnalyseDienst.MAX_NACHRICHTEN == 10 && Json.text(Json.pfad(nl.get(0), "titel")).startsWith("Titel \"mit\"")
        && Json.text(Json.pfad(nl.get(1), "titel")).equals("Meldung 0"));
    pruefe("Nachrichten: Sonderzeichen in Titel, Quelle und Link kommen unbeschadet an", Json.text(Json.pfad(nl.get(0), "titel")).equals("Titel \"mit\" Anf\u00fchrung \\ und <b>Tag</b>") && Json.text(Json.pfad(nl.get(0), "quelle")).equals("Agentur \"A\"")
        && Json.text(Json.pfad(nl.get(0), "link")).equals("https://news.example/sonder?x=1&y=%222%22") && Json.zahl(Json.pfad(nl.get(0), "t")).longValue() == 1700009999L);
    pruefe("Links: genau die gelieferten sind erlaubt", d4.linkErlaubt("https://news.example/m0") && d4.linkErlaubt("https://news.example/sonder?x=1&y=%222%22") && d4.linkErlaubt("https://news.example/m7"));
    pruefe("Links: nicht gelieferte, fremde, gefaehrliche und leere Adressen sind nicht erlaubt", !d4.linkErlaubt("https://news.example/m11") && !d4.linkErlaubt("https://evil.example/") && !d4.linkErlaubt("javascript:alert(1)")
        && !d4.linkErlaubt("") && !d4.linkErlaubt(null) && !d4.linkErlaubt("https://news.example/m0 ") && !d4.linkErlaubt("HTTPS://news.example/m0"));
    List<Nachricht> nurNeg = new ArrayList<Nachricht>();
    nurNeg.add(new Nachricht("Negative Zeit", null, -5L, "https://news.example/neg"));
    q3.nachrichten = nurNeg;
    Object n2 = lies(d4.nachrichtenAntwort(22, "TST.DE", jetztN));
    pruefe("Nachrichten: negative Zeit wird 0, fehlende Quelle bleibt leer", Json.zahl(Json.pfad(n2, "nachrichten", 0, "t")).longValue() == 0L && "".equals(Json.text(Json.pfad(n2, "nachrichten", 0, "quelle"))));
    q3.nachrichten = new ArrayList<Nachricht>();
    Object n3 = lies(d4.nachrichtenAntwort(23, "TST.DE", jetztN));
    pruefe("Nachrichten: keine Meldungen ist ok mit leerer Liste", Boolean.TRUE.equals(Json.pfad(n3, "ok")) && Json.liste(Json.pfad(n3, "nachrichten")).isEmpty());
    q3.nachrichtenFehler = "Yahoo bremst (zu viele Abfragen).";
    Object n4 = lies(d4.nachrichtenAntwort(24, "TST.DE", jetztN));
    pruefe("Nachrichten: Fehler der Quelle wird gemeldet", Boolean.FALSE.equals(Json.pfad(n4, "ok")) && Json.text(Json.pfad(n4, "fehler")).contains("bremst"));
    q3.nachrichtenFehler = null;
    int vorN = q3.log.size();
    Object n5 = lies(d4.nachrichtenAntwort(25, "a b; x", jetztN));
    Object n6 = lies(d4.nachrichtenAntwort(26, null, jetztN));
    pruefe("Nachrichten: ungueltiges Symbol wird abgewiesen, ohne die Quelle zu fragen", Boolean.FALSE.equals(Json.pfad(n5, "ok")) && Boolean.FALSE.equals(Json.pfad(n6, "ok")) && q3.log.size() == vorN);
    AnalyseDienst d5 = new AnalyseDienst(speicher("analyse7"), new Kursquelle()
    {
      public String getName()
      {
        return "Ohne";
      }

      public List<Treffer> suche(String isin) throws IOException
      {
        return new ArrayList<Treffer>();
      }

      public Verlauf verlauf(String symbol, Date von, Date bis) throws IOException
      {
        throw new IOException("nicht benutzt");
      }
    });
    Object n7 = lies(d5.nachrichtenAntwort(27, "TST.DE", jetztN));
    pruefe("Nachrichten: Quelle ohne Nachrichten meldet das als Fehler", Boolean.FALSE.equals(Json.pfad(n7, "ok")) && Json.text(Json.pfad(n7, "fehler")).contains("keine Nachrichten"));
    // Merkgrenze: nach mehr als 300 gelieferten Links sind die aeltesten vergessen, die neuesten nicht
    Attrappe q3b = new Attrappe();
    AnalyseDienst d6 = new AnalyseDienst(speicher("analyse8"), q3b);
    for (int blattNr = 0; blattNr < 32; ++blattNr)
    {
      List<Nachricht> blatt = new ArrayList<Nachricht>();
      for (int i = 0; i < 10; ++i)
        blatt.add(new Nachricht("Meldung " + blattNr + "-" + i, null, 1700000000L, "https://news.example/s" + blattNr + "-" + i));
      q3b.nachrichten = blatt;
      d6.nachrichtenAntwort(100 + blattNr, "TST.DE", jetztN);
    }
    pruefe("Links: der Dienst merkt sich hoechstens 300, die juengsten bleiben", !d6.linkErlaubt("https://news.example/s0-0") && !d6.linkErlaubt("https://news.example/s1-9") && d6.linkErlaubt("https://news.example/s2-0")
        && d6.linkErlaubt("https://news.example/s31-9"));

    // 10) WKN ueber einen Dienst (OpenFIGI): zweite Stufe, wenn Yahoo die WKN nicht kennt
    List<Kursquelle.Treffer> apple = new ArrayList<Kursquelle.Treffer>();
    apple.add(new Kursquelle.Treffer("BSPC", "NASDAQ", "Beispiel Computer Inc."));
    apple.add(new Kursquelle.Treffer("BSP.DE", "XETRA", "Beispiel Computer Inc."));
    Attrappe q4 = new Attrappe();
    FigiAttrappe f4 = new FigiAttrappe();
    List<WknAufloeser.Zuordnung> zu = new ArrayList<WknAufloeser.Zuordnung>();
    zu.add(new WknAufloeser.Zuordnung("BSPC", "BEISPIEL COMPUTER INC", "US"));
    zu.add(new WknAufloeser.Zuordnung("BSP", "BEISPIEL COMPUTER INC", "GR"));
    f4.nachWkn.put("Q7Z123", zu);
    q4.nachText.put("BSPC", apple);
    AnalyseDienst d7 = new AnalyseDienst(speicher("analyse9"), q4, f4);
    Object w1 = lies(d7.sucheAntwort(31, "Q7Z123"));
    pruefe("WKN-Dienst: erst Yahoo (ISIN, WKN), dann der Dienst, dann Yahoo mit dem Kuerzel", Boolean.TRUE.equals(Json.pfad(w1, "ok")) && q4.log.size() == 3 && q4.log.get(0).startsWith("isin:DE000Q7Z123") && q4.log.get(1).equals("wkn:Q7Z123")
        && q4.log.get(2).equals("text:BSPC") && f4.log.size() == 1 && f4.log.get(0).equals("figi:Q7Z123"));
    pruefe("WKN-Dienst: Treffer von Yahoo und Hinweis mit Dienst, Bezeichnung und Suchwort", Json.liste(Json.pfad(w1, "treffer")).size() == 2 && "BSPC".equals(Json.text(Json.pfad(w1, "treffer", 0, "symbol")))
        && Json.text(Json.pfad(w1, "hinweis")).contains("Figi-Test") && Json.text(Json.pfad(w1, "hinweis")).contains("BEISPIEL COMPUTER INC") && Json.text(Json.pfad(w1, "hinweis")).contains("\u201eBSPC\u201c"));
    q4.log.clear();
    f4.log.clear();
    q4.nachText.clear();
    q4.nachText.put("BEISPIEL COMPUTER INC", apple);
    Object w2 = lies(d7.sucheAntwort(32, "Q7Z123"));
    pruefe("WKN-Dienst: ohne Treffer zu den Kuerzeln zuletzt die Bezeichnung", Json.liste(Json.pfad(w2, "treffer")).size() == 2 && q4.log.get(2).equals("text:BSPC") && q4.log.get(3).equals("text:BSP")
        && q4.log.get(4).equals("text:BEISPIEL COMPUTER INC") && q4.log.size() == 5);
    q4.log.clear();
    q4.nachText.clear();
    Object w3 = lies(d7.sucheAntwort(33, "Q7Z123"));
    pruefe("WKN-Dienst: Dienst kennt die WKN, Yahoo findet nichts: ok ohne Treffer, Hinweis sagt es", Boolean.TRUE.equals(Json.pfad(w3, "ok")) && Json.liste(Json.pfad(w3, "treffer")).isEmpty()
        && Json.text(Json.pfad(w3, "hinweis")).contains("findet dazu nichts") && Json.text(Json.pfad(w3, "hinweis")).contains("BEISPIEL COMPUTER INC"));
    f4.log.clear();
    q4.log.clear();
    Object w4 = lies(d7.sucheAntwort(34, "123456"));
    pruefe("WKN-Dienst: Dienst kennt die WKN nicht: ok ohne Treffer, keine weitere Frage an Yahoo", Boolean.TRUE.equals(Json.pfad(w4, "ok")) && Json.liste(Json.pfad(w4, "treffer")).isEmpty()
        && Json.text(Json.pfad(w4, "hinweis")).contains("kennt diese WKN nicht") && q4.log.size() == 2 && f4.log.size() == 1);
    f4.fehler = "OpenFIGI bremst (ohne Schl\u00fcssel nur 25 Anfragen je Minute).";
    Object w5 = lies(d7.sucheAntwort(35, "123456"));
    pruefe("WKN-Dienst: Fehler des Dienstes ist nur ein Hinweis, nicht der Fehler der Suche", Boolean.TRUE.equals(Json.pfad(w5, "ok")) && Json.liste(Json.pfad(w5, "treffer")).isEmpty()
        && Json.text(Json.pfad(w5, "hinweis")).contains("konnte nicht gefragt werden") && Json.text(Json.pfad(w5, "hinweis")).contains("bremst"));
    f4.fehler = null;
    List<WknAufloeser.Zuordnung> zuKaputt = new ArrayList<WknAufloeser.Zuordnung>();
    zuKaputt.add(new WknAufloeser.Zuordnung("kaputtX", "NAME", "US"));
    f4.nachWkn.put("999999", zuKaputt);
    Object w6 = lies(d7.sucheAntwort(36, "999999"));
    pruefe("WKN-Dienst: Fehler von Yahoo in der zweiten Stufe ist nur ein Hinweis", Boolean.TRUE.equals(Json.pfad(w6, "ok")) && Json.liste(Json.pfad(w6, "treffer")).isEmpty()
        && Json.text(Json.pfad(w6, "hinweis")).contains("Test konnte nicht gefragt werden") && Json.text(Json.pfad(w6, "hinweis")).contains("bremst"));
    f4.log.clear();
    lies(d7.sucheAntwort(37, "ABCDEF"));
    lies(d7.sucheAntwort(38, "US0378331005"));
    lies(d7.sucheAntwort(39, "Beispiel AG"));
    pruefe("WKN-Dienst: nur eine echte WKN mit Ziffer wird dem Dienst gestellt, nicht Namen, ISIN oder Woerter aus sechs Buchstaben", f4.log.isEmpty());
    List<Kursquelle.Treffer> gefunden = new ArrayList<Kursquelle.Treffer>();
    gefunden.add(new Kursquelle.Treffer("X.DE", "XETRA", "X"));
    Attrappe q5 = new Attrappe();
    q5.nachWkn.put("A1B2C3", gefunden);
    FigiAttrappe f5 = new FigiAttrappe();
    lies(new AnalyseDienst(speicher("analyse10"), q5, f5).sucheAntwort(40, "a1b2c3"));
    pruefe("WKN-Dienst: findet Yahoo die WKN selbst, wird der Dienst nicht gefragt", f5.log.isEmpty());
    List<WknAufloeser.Zuordnung> zuLang2 = new ArrayList<WknAufloeser.Zuordnung>();
    String langerName = "EIN SEHR LANGER ERFUNDENER FIRMENNAME MIT VIELEN WOERTERN UND ZUSAETZEN HOLDING GROUP";
    zuLang2.add(new WknAufloeser.Zuordnung(null, langerName, null));
    f4.nachWkn.put("777777", zuLang2);
    q4.log.clear();
    lies(d7.sucheAntwort(41, "777777"));
    String frage = q4.log.get(q4.log.size() - 1);
    pruefe("WKN-Dienst: ein langer Name wird auf hoechstens 60 Zeichen an einer Wortgrenze gekuerzt", frage.startsWith("text:EIN SEHR LANGER") && frage.length() - 5 <= 60 && langerName.startsWith(frage.substring(5)) && !frage.endsWith(" ")
        && langerName.charAt(frage.length() - 5) == ' ');

    // Die Ansicht oeffnet einen Link erst, nachdem der Dienst ihn freigegeben hat (die Ansicht selbst laeuft nur in Jameica und ist hier nicht startbar)
    File ansicht = new File(root, "plugin/src/hibiscus/depot/gui/AnalyseView.java");
    pruefe("Ansicht: die Quelle liegt im Plugin", ansicht.isFile());
    if (ansicht.isFile())
    {
      String av = new String(Files.readAllBytes(ansicht.toPath()), StandardCharsets.ISO_8859_1);
      int frei = av.indexOf("d.linkErlaubt(url)");
      int oeffnen = av.indexOf("Program.launch(url)");
      pruefe("Ansicht: ein Link wird nur nach der Freigabe durch den Dienst im Browser geoeffnet, und nur an einer Stelle", frei > 0 && oeffnen > frei && av.indexOf("Program.launch") == oeffnen && av.indexOf("Program.launch", oeffnen + 1) < 0);
      pruefe("Ansicht: nutzt fuer die WKN-Suche den OpenFIGI-Dienst", av.contains("new AnalyseDienst(speicher, new YahooQuelle(), new OpenFigi(), new RssQuelle())"));
    }

    // 11) OpenFIGI: Lesen der Antwort (erfundene Antworten)
    List<WknAufloeser.Zuordnung> o1 = OpenFigi.parse("[{\"data\":[{\"figi\":\"BBG000000001\",\"name\":\"BEISPIEL COMPUTER INC\",\"ticker\":\"BSP\",\"exchCode\":\"GR\",\"marketSector\":\"Equity\"},"
        + "{\"figi\":\"BBG000000002\",\"name\":\"BEISPIEL COMPUTER INC\",\"ticker\":\"BSPC\",\"exchCode\":\"US\",\"marketSector\":\"Equity\"},"
        + "{\"name\":\"BEISPIEL COMPUTER INC\",\"ticker\":\"bsp\",\"exchCode\":\"GF\"},{\"name\":\"BEISPIEL COMPUTER INC\",\"ticker\":\"BSPC\",\"exchCode\":\"UW\"}]}]");
    pruefe("OpenFIGI: Kuerzel an US-Boersen zuerst, doppelte Kuerzel einmal", o1.size() == 2 && "BSPC".equals(o1.get(0).getTicker()) && "BSP".equals(o1.get(1).getTicker()) && "US".equals(o1.get(0).getBoerse())
        && "BEISPIEL COMPUTER INC".equals(o1.get(0).getName()));
    pruefe("OpenFIGI: nichts gefunden (warning, error mit No identifier, leere Liste) ist eine leere Antwort", OpenFigi.parse("[{\"warning\":\"No identifier found.\"}]").isEmpty()
        && OpenFigi.parse("[{\"error\":\"No identifier found.\"}]").isEmpty() && OpenFigi.parse("[]").isEmpty() && OpenFigi.parse("[{\"data\":[]}]").isEmpty());
    boolean figiFehler = false;
    try
    {
      OpenFigi.parse("[{\"error\":\"Invalid idType\"}]");
    }
    catch (IOException e)
    {
      figiFehler = e.getMessage().contains("Invalid idType");
    }
    boolean figiKaputt = false;
    try
    {
      OpenFigi.parse("<html>Bad gateway</html>");
    }
    catch (IOException e)
    {
      figiKaputt = true;
    }
    pruefe("OpenFIGI: ein Fehler des Dienstes und eine unlesbare Antwort sind Fehler", figiFehler && figiKaputt);
    List<WknAufloeser.Zuordnung> o2 = OpenFigi.parse("[{\"data\":[{\"name\":\"NUR NAME AG\"}]}]");
    pruefe("OpenFIGI: nur eine Bezeichnung ohne Kuerzel ergibt eine Zuordnung ohne Kuerzel", o2.size() == 1 && o2.get(0).getTicker() == null && "NUR NAME AG".equals(o2.get(0).getName()));
    StringBuilder viele2 = new StringBuilder("[{\"data\":[");
    for (int i = 0; i < 12; ++i)
      viele2.append(i > 0 ? "," : "").append("{\"name\":\"N\",\"ticker\":\"T").append(i).append("\",\"exchCode\":\"X").append(i).append("\"}");
    viele2.append("]}]");
    pruefe("OpenFIGI: hoechstens sechs Zuordnungen", OpenFigi.parse(viele2.toString()).size() == OpenFigi.MAX_ZUORDNUNGEN);
    boolean figiWkn = false;
    try
    {
      new OpenFigi().aufloesen("ab c");
    }
    catch (IOException e)
    {
      figiWkn = e.getMessage().contains("WKN");
    }
    boolean figiWkn2 = false;
    try
    {
      new OpenFigi().aufloesen("A1B2C3D");
    }
    catch (IOException e)
    {
      figiWkn2 = e.getMessage().contains("WKN");
    }
    pruefe("OpenFIGI: eine ungueltige WKN wird vor dem Netz abgewiesen", figiWkn && figiWkn2);

    // 12) Allgemeine Schlagzeilen aus RSS-Feeds (erfundene Feeds, kein Netz)
    String kopf = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\" xmlns:media=\"http://search.yahoo.com/mrss/\"><channel><title>Erfundener Feed</title>";
    String feedA = kopf
        + "<item><title>Erste Meldung &amp; mehr</title><link>https://news.example/a1</link><pubDate>Fri, 20 Dec 2030 10:00:00 +0100</pubDate></item>"
        + "<item><title>Zweite Meldung</title><link>https://news.example/a2</link><pubDate>Fri, 20 Dec 2030 12:00:00 +0100</pubDate></item>"
        + "<item><title>Meldung ohne Zeit</title><link>https://news.example/a3</link></item>"
        + "<item><title>Zweite Meldung</title><link>https://news.example/a2-anders</link><pubDate>Fri, 20 Dec 2030 12:30:00 +0100</pubDate></item>"
        + "<item><title>Dritte Meldung</title><link>https://news.example/a2</link><pubDate>Fri, 20 Dec 2030 12:40:00 +0100</pubDate></item>"
        + "<item><title>Boeser Link</title><link>javascript:alert(1)</link><pubDate>Fri, 20 Dec 2030 13:00:00 +0100</pubDate></item>"
        + "<item><title>   </title><link>https://news.example/a5</link></item>"
        + "<item><title>Ohne Link</title></item>"
        + "<item><title>Kaputtes Datum</title><link>https://news.example/a6</link><pubDate>gestern Abend</pubDate></item>"
        + "<item><title>Titel mit &lt;b&gt;Tag&lt;/b&gt;</title><link>https://news.example/a7</link><pubDate>Fri, 20 Dec 2030 09:00:00 GMT</pubDate></item>"
        + "</channel></rss>";
    String[] hinwA = new String[] {""};
    List<Nachricht> ra = RssQuelle.parse(feedA.getBytes(StandardCharsets.UTF_8), "Test-Quelle", false, hinwA);
    StringBuilder titelA = new StringBuilder();
    for (Nachricht x : ra)
      titelA.append(x.getTitel()).append('|');
    pruefe("Feed: Eintraege ohne Titel, ohne Link oder mit gefaehrlichem Link fehlen, doppelte (gleicher Titel, gleicher Link) einmal (" + titelA + ")", ra.size() == 5 && titelA.indexOf("Boeser") < 0 && titelA.indexOf("Ohne Link") < 0
        && titelA.indexOf("Dritte") < 0 && titelA.indexOf("Zweite Meldung|") == titelA.lastIndexOf("Zweite Meldung|"));
    pruefe("Feed: juengster zuerst, Eintraege ohne brauchbare Zeit zuletzt", "Zweite Meldung".equals(ra.get(0).getTitel()) && "Erste Meldung & mehr".equals(ra.get(1).getTitel()) && ra.get(0).getZeit() > ra.get(1).getZeit()
        && ra.get(ra.size() - 1).getZeit() == 0L && ra.get(ra.size() - 2).getZeit() == 0L);
    pruefe("Feed: Zeit mit Zeitzone richtig in Sekunden (12:00 +0100 = 11:00 UTC)", ra.get(0).getZeit() == LocalDate.of(2030, 12, 20).atStartOfDay().toEpochSecond(ZoneOffset.UTC) + 11 * 3600L);
    pruefe("Feed: Herausgeber ist der uebergebene Name, Markup im Titel bleibt Text, Hinweis leer", "Test-Quelle".equals(ra.get(0).getQuelle()) && titelA.indexOf("Titel mit <b>Tag</b>") >= 0 && "".equals(hinwA[0]));

    String hb = kopf
        + "<item><title>Frei eins</title><link>https://hb.example/1</link><pubDate>Fri, 20 Dec 2030 10:00:00 +0100</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>"
        + "<item><title>Bezahlt eins</title><link>https://hb.example/2</link><pubDate>Fri, 20 Dec 2030 11:00:00 +0100</pubDate><media:category label=\"accessCategory\">H_PLUS</media:category></item>"
        + "<item><title>Frei zwei</title><link>https://hb.example/3</link><pubDate>Fri, 20 Dec 2030 09:00:00 +0100</pubDate><media:category label=\"anderes\">H_PLUS</media:category><media:category label=\"accessCategory\"> none </media:category></item>"
        + "<item><title>Ohne Angabe</title><link>https://hb.example/4</link><pubDate>Fri, 20 Dec 2030 08:00:00 +0100</pubDate></item>"
        + "<item><title>Leerer Wert</title><link>https://hb.example/5</link><media:category label=\"accessCategory\"></media:category></item>"
        + "</channel></rss>";
    String[] hinwB = new String[] {""};
    List<Nachricht> rb = RssQuelle.parse(hb.getBytes(StandardCharsets.UTF_8), "Handelsblatt", true, hinwB);
    pruefe("Handelsblatt-Feed: nur Eintraege mit Zugangsart NONE (Gross-/Kleinschreibung und Leerzeichen egal), Bezahlte, Fremdwerte und Eintraege ohne Angabe fehlen", rb.size() == 2 && "Frei eins".equals(rb.get(0).getTitel()) && "Frei zwei".equals(rb.get(1).getTitel()));
    pruefe("Handelsblatt-Feed: Hinweis nennt die Zahl der ausgeblendeten Artikel (3, Mehrzahl)", "3 Artikel hinter der Bezahlschranke wurden ausgeblendet.".equals(hinwB[0]));
    String hb2 = kopf + "<item><title>Bezahlt</title><link>https://hb.example/9</link><media:category label=\"accessCategory\">H_PLUS</media:category></item></channel></rss>";
    String[] hinwB2 = new String[] {""};
    pruefe("Handelsblatt-Feed: ein ausgeblendeter Artikel (Einzahl), Liste leer", RssQuelle.parse(hb2.getBytes(StandardCharsets.UTF_8), "Handelsblatt", true, hinwB2).isEmpty()
        && "1 Artikel hinter der Bezahlschranke wurde ausgeblendet.".equals(hinwB2[0]));
    String hb3 = kopf + "<item><title>Alt</title><link>https://hb.example/10</link></item><item><title>Alt zwei</title><link>https://hb.example/11</link></item></channel></rss>";
    String[] hinwB3 = new String[] {""};
    pruefe("Handelsblatt-Feed ohne jede Zugangsart (Feed hat das Feld aufgegeben): nichts wird gezeigt und der Hinweis sagt warum", RssQuelle.parse(hb3.getBytes(StandardCharsets.UTF_8), "Handelsblatt", true, hinwB3).isEmpty()
        && hinwB3[0].contains("keine Zugangsart"));
    String[] hinwB4 = new String[] {""};
    pruefe("Feed ohne Filter (Tagesschau): die Zugangsart wird nicht beachtet, nichts wird ausgeblendet", RssQuelle.parse(hb.getBytes(StandardCharsets.UTF_8), "Tagesschau", false, hinwB4).size() == 5 && "".equals(hinwB4[0]));

    String bombe = "<?xml version=\"1.0\"?><!DOCTYPE rss [<!ENTITY a \"aaaaaaaaaa\"><!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]><rss><channel><item><title>&b;</title><link>https://news.example/x</link></item></channel></rss>";
    String xxe = "<?xml version=\"1.0\"?><!DOCTYPE rss [<!ENTITY e SYSTEM \"file:///etc/hostname\">]><rss><channel><item><title>&e;</title><link>https://news.example/x</link></item></channel></rss>";
    int abgewiesen = 0;
    for (String boese : new String[] {bombe, xxe, "<html><body>Bad gateway", "", "{\"json\":true}", "<rss><channel><item><title>offen"})
    {
      try
      {
        RssQuelle.parse(boese.getBytes(StandardCharsets.UTF_8), "X", false, null);
      }
      catch (IOException e)
      {
        ++abgewiesen;
      }
    }
    pruefe("Feed: Dokumenttyp-Angaben (Entitaeten, externe Dateien), Nicht-XML und abgebrochene Feeds sind Fehler (" + abgewiesen + " von 6)", abgewiesen == 6);
    StringBuilder gross = new StringBuilder(kopf);
    for (int i = 0; i < 150; ++i)
      gross.append("<item><title>Meldung ").append(i).append("</title><link>https://news.example/g").append(i).append("</link><pubDate>Fri, 20 Dec 2030 10:00:00 +0100</pubDate></item>");
    gross.append("</channel></rss>");
    pruefe("Feed: hoechstens 100 Eintraege", RssQuelle.parse(gross.toString().getBytes(StandardCharsets.UTF_8), "X", false, null).size() == 100);

    final List<String> geholt = new ArrayList<String>();
    final String leerFeed = kopf + "</channel></rss>";
    final String[] antwortFeed = new String[] {feedA};
    final String[] antwortTages = new String[] {null};
    final String[] antwortFin = new String[] {leerFeed};
    final String[] antwortUnt = new String[] {leerFeed};
    final List<String> kaputt = new ArrayList<String>();
    RssQuelle rq = new RssQuelle(new RssQuelle.Holer()
    {
      public byte[] hole(String adresse) throws IOException
      {
        geholt.add(adresse);
        for (String k : kaputt)
          if (adresse.contains(k))
            throw new IOException("Der Nachrichtendienst antwortet mit Fehler 503.");
        if (antwortFeed[0] == null)
          throw new IOException("Der Nachrichtendienst antwortet mit Fehler 503.");
        String x = adresse.endsWith("/finanzen") ? antwortFin[0] : adresse.endsWith("/unternehmen") ? antwortUnt[0] : adresse.contains("tagesschau") && antwortTages[0] != null ? antwortTages[0] : antwortFeed[0];
        return x.getBytes(StandardCharsets.UTF_8);
      }
    });
    pruefe("RSS-Quelle: kennt Tagesschau und Handelsblatt, mit Namen, aber keine unbekannte", rq.kennt("tagesschau") && rq.kennt("handelsblatt") && !rq.kennt("zeit") && !rq.kennt("") && !rq.kennt(null) && !rq.kennt("TAGESSCHAU")
        && "Tagesschau".equals(rq.getName("tagesschau")) && "Handelsblatt".equals(rq.getName("handelsblatt")) && rq.getName("zeit") == null);
    pruefe("RSS-Quelle: kennt genau elf Quellen in fester Reihenfolge (sieben deutsche, dann vier englische), jede mit ihrem Namen",
        java.util.Arrays.equals(RssQuelle.kennungen(), new String[] {"tagesschau", "handelsblatt", "wiwo", "faz", "spiegel", "ntv", "tonline", "bbc", "guardian", "npr", "cnbc"})
        && "WirtschaftsWoche".equals(rq.getName("wiwo")) && "FAZ".equals(rq.getName("faz")) && "Spiegel".equals(rq.getName("spiegel")) && "n-tv".equals(rq.getName("ntv")) && "t-online".equals(rq.getName("tonline"))
        && rq.kennt("wiwo") && rq.kennt("faz") && rq.kennt("spiegel") && rq.kennt("ntv") && rq.kennt("tonline") && !rq.kennt("FAZ") && !rq.kennt("n-tv") && !rq.kennt("t-online"));
    rq.holen("tagesschau", new String[] {""});
    rq.holen("handelsblatt", new String[] {""});
    pruefe("RSS-Quelle: ruft feste https-Adressen der Dienste ab, nie etwas anderes (Tagesschau Wirtschaft; Handelsblatt Wirtschaft, Finanzen, Unternehmen)", geholt.size() == 4 && "https://www.tagesschau.de/wirtschaft/index~rss2.xml".equals(geholt.get(0))
        && "https://feeds.cms.handelsblatt.com/wirtschaft".equals(geholt.get(1)) && "https://feeds.cms.handelsblatt.com/finanzen".equals(geholt.get(2)) && "https://feeds.cms.handelsblatt.com/unternehmen".equals(geholt.get(3)));
    boolean unbekannt = false;
    try
    {
      rq.holen("http://evil.example/feed", new String[] {""});
    }
    catch (IOException e)
    {
      unbekannt = geholt.size() == 4;
    }
    pruefe("RSS-Quelle: eine fremde Kennung oder Adresse wird abgewiesen, ohne etwas abzurufen", unbekannt);

    final StringBuilder wirt90 = new StringBuilder(kopf), fin30 = new StringBuilder(kopf);
    for (int i = 0; i < 90; ++i)
      wirt90.append("<item><title>Wirt ").append(i).append("</title><link>https://hb.example/w").append(i).append("</link><pubDate>")
          .append(String.format("Fri, 20 Dec 2030 %02d:%02d:00 +0100", 1 + i / 60, i % 60)).append("</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>");
    for (int i = 0; i < 30; ++i)
      fin30.append("<item><title>Fin ").append(i).append("</title><link>https://hb.example/f").append(i).append("</link><pubDate>")
          .append(String.format("Fri, 20 Dec 2030 12:%02d:00 +0100", i)).append("</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>");
    wirt90.append("</channel></rss>");
    fin30.append("</channel></rss>");
    RssQuelle rq2 = new RssQuelle(new RssQuelle.Holer()
    {
      public byte[] hole(String adresse) throws IOException
      {
        String x = adresse.endsWith("/finanzen") ? fin30.toString() : adresse.endsWith("/wirtschaft") ? wirt90.toString() : leerFeed;
        return x.getBytes(StandardCharsets.UTF_8);
      }
    });
    List<Nachricht> r100 = rq2.holen("handelsblatt", new String[] {""});
    int finZahl = 0;
    boolean absteigend = true;
    for (int i = 0; i < r100.size(); ++i)
    {
      if (r100.get(i).getTitel().startsWith("Fin "))
        ++finZahl;
      if (i > 0 && r100.get(i - 1).getZeit() < r100.get(i).getZeit())
        absteigend = false;
    }
    pruefe("RSS-Quelle mit mehreren Feeds: zusammengelegt, juengste zuerst, hoechstens 100 und beim Kuerzen fallen die aeltesten weg (alle 30 neuen bleiben, " + finZahl + " gefunden)", r100.size() == 100 && finZahl == 30 && absteigend
        && "Fin 29".equals(r100.get(0).getTitel()));

    final List<String> geholtN = new ArrayList<String>();
    RssQuelle rqN = new RssQuelle(new RssQuelle.Holer()
    {
      public byte[] hole(String adresse) throws IOException
      {
        geholtN.add(adresse);
        return hb.getBytes(StandardCharsets.UTF_8);
      }
    });
    String[] hwN = new String[] {""};
    List<Nachricht> nw = rqN.holen("wiwo", hwN);
    List<Nachricht> nf = rqN.holen("faz", new String[] {""});
    List<Nachricht> ns = rqN.holen("spiegel", new String[] {""});
    List<Nachricht> nn = rqN.holen("ntv", new String[] {""});
    List<Nachricht> nt = rqN.holen("tonline", new String[] {""});
    pruefe("Weitere Quellen: genau diese festen https-Adressen (WirtschaftsWoche; FAZ Wirtschaft und Finanzen; Spiegel Wirtschaft; n-tv Wirtschaft; t-online Finanzen)", geholtN.size() == 6
        && "https://feeds.cms.wiwo.de/rss/schlagzeilen".equals(geholtN.get(0)) && "https://www.faz.net/rss/aktuell/wirtschaft/".equals(geholtN.get(1)) && "https://www.faz.net/rss/aktuell/finanzen/".equals(geholtN.get(2))
        && "https://www.spiegel.de/wirtschaft/index.rss".equals(geholtN.get(3)) && "https://www.n-tv.de/wirtschaft/rss".equals(geholtN.get(4)) && "https://www.t-online.de/finanzen/feed.rss".equals(geholtN.get(5)));
    int erlaubtN = 0;
    for (String adrN : geholtN)
    {
      try
      {
        RssQuelle.pruefeAdresse(new java.net.URL(adrN));
        ++erlaubtN;
      }
      catch (IOException e)
      {
        // wird unten gemeldet
      }
    }
    pruefe("Weitere Quellen: jede dieser Adressen darf abgerufen werden (" + erlaubtN + " von 6)", erlaubtN == 6);
    pruefe("WirtschaftsWoche: wie das Handelsblatt nur frei lesbare Artikel (2 von 5), Herausgeber WirtschaftsWoche, Hinweis auf die 3 ausgeblendeten",
        nw.size() == 2 && "WirtschaftsWoche".equals(nw.get(0).getQuelle()) && "Frei eins".equals(nw.get(0).getTitel()) && "Frei zwei".equals(nw.get(1).getTitel()) && "3 Artikel hinter der Bezahlschranke wurden ausgeblendet.".equals(hwN[0]));
    pruefe("FAZ, Spiegel, n-tv und t-online: keine Zugangsart bekannt, deshalb wird nichts ausgeblendet (je 5 von 5, zwei FAZ-Feeds mit gleichem Inhalt einmal), jede mit ihrem Herausgeber",
        nf.size() == 5 && "FAZ".equals(nf.get(0).getQuelle()) && ns.size() == 5 && "Spiegel".equals(ns.get(0).getQuelle()) && nn.size() == 5 && "n-tv".equals(nn.get(0).getQuelle())
        && nt.size() == 5 && "t-online".equals(nt.get(0).getQuelle()));

    int adrOk = 0, adrNein = 0;
    for (String ok : new String[] {"https://www.tagesschau.de/index~rss2.xml", "https://feeds.cms.handelsblatt.com/wirtschaft", "HTTPS://WWW.TAGESSCHAU.DE/x", "https://www.handelsblatt.com/feed",
        "https://www.faz.net/rss/aktuell/wirtschaft/", "https://www.spiegel.de/wirtschaft/index.rss", "https://www.n-tv.de/wirtschaft/rss", "https://www.t-online.de/finanzen/feed.rss",
        "https://feeds.cms.wiwo.de/rss/schlagzeilen", "https://www.wiwo.de/contentexport/feed/rss/schlagzeilen"})
    {
      try
      {
        RssQuelle.pruefeAdresse(new java.net.URL(ok));
        ++adrOk;
      }
      catch (IOException e)
      {
        // wird unten gemeldet
      }
    }
    for (String nein : new String[] {"http://www.tagesschau.de/index~rss2.xml", "https://evil.example/feed", "https://www.tagesschau.de.evil.example/feed", "https://www.tagesschau.de@evil.example/feed",
        "https://evil.example/www.tagesschau.de", "https://tagesschau.de/feed", "file:///etc/passwd", "ftp://www.tagesschau.de/feed", "https://feeds.cms.handelsblatt.com.evil.example/",
        "https://faz.net/rss/aktuell/", "https://www.faz.net.evil.example/", "http://www.spiegel.de/wirtschaft/index.rss", "https://www.n-tv.de.evil.example/", "https://evil.example/www.t-online.de",
        "https://t-online.de/finanzen/feed.rss", "https://www.wiwo.de.evil.example/", "https://spiegel.de/wirtschaft/index.rss"})
    {
      try
      {
        RssQuelle.pruefeAdresse(new java.net.URL(nein));
      }
      catch (IOException e)
      {
        ++adrNein;
      }
    }
    pruefe("Adressen: nur https zu den eigenen Rechnern der Dienste (" + adrOk + " von 10 erlaubt, " + adrNein + " von 17 abgewiesen, auch Tricks mit Unterdomaene und Benutzerangabe)", adrOk == 10 && adrNein == 17);

    // Englische Quellen und Sprache
    final List<String> geholtE = new ArrayList<String>();
    RssQuelle rqE = new RssQuelle(new RssQuelle.Holer()
    {
      public byte[] hole(String adresse) throws IOException
      {
        geholtE.add(adresse);
        return hb.getBytes(StandardCharsets.UTF_8);
      }
    });
    List<Nachricht> eb = rqE.holen("bbc", new String[] {""});
    List<Nachricht> eg = rqE.holen("guardian", new String[] {""});
    List<Nachricht> ep = rqE.holen("npr", new String[] {""});
    List<Nachricht> ec = rqE.holen("cnbc", new String[] {""});
    pruefe("Englische Quellen: genau diese festen https-Adressen (BBC Business; Guardian Business; NPR Business; CNBC Top News und Finance)", geholtE.size() == 5
        && "https://feeds.bbci.co.uk/news/business/rss.xml".equals(geholtE.get(0)) && "https://www.theguardian.com/uk/business/rss".equals(geholtE.get(1)) && "https://feeds.npr.org/1006/rss.xml".equals(geholtE.get(2))
        && "https://www.cnbc.com/id/100003114/device/rss/rss.html".equals(geholtE.get(3)) && "https://www.cnbc.com/id/10000664/device/rss/rss.html".equals(geholtE.get(4)));
    int erlaubtE = 0;
    for (String adrE : geholtE)
    {
      try
      {
        RssQuelle.pruefeAdresse(new java.net.URL(adrE));
        ++erlaubtE;
      }
      catch (IOException e)
      {
        // wird unten gemeldet
      }
    }
    pruefe("Englische Quellen: jede dieser Adressen darf abgerufen werden (" + erlaubtE + " von 5)", erlaubtE == 5);
    int abgewiesenE = 0;
    for (String nein : new String[] {"http://feeds.bbci.co.uk/news/business/rss.xml", "https://bbci.co.uk/news/business/rss.xml", "https://feeds.bbci.co.uk.evil.example/", "https://www.theguardian.com.evil.example/uk/business/rss",
        "https://theguardian.com/uk/business/rss", "https://evil.example/feeds.npr.org", "https://feeds.npr.org@evil.example/1006/rss.xml", "https://cnbc.com/id/100003114/device/rss/rss.html", "https://www.cnbc.com.evil.example/",
        "https://www.bbc.co.uk/news", "ftp://feeds.npr.org/1006/rss.xml"})
    {
      try
      {
        RssQuelle.pruefeAdresse(new java.net.URL(nein));
      }
      catch (IOException e)
      {
        ++abgewiesenE;
      }
    }
    pruefe("Englische Quellen: nur https zu den eigenen Rechnern der Dienste (" + abgewiesenE + " von 11 abgewiesen, auch Tricks mit Unterdomaene und Benutzerangabe)", abgewiesenE == 11);
    pruefe("Englische Quellen: keine Zugangsart bekannt, deshalb wird nichts ausgeblendet (je 5 von 5, zwei CNBC-Feeds mit gleichem Inhalt einmal), jede mit ihrem Herausgeber",
        eb.size() == 5 && "BBC".equals(eb.get(0).getQuelle()) && eg.size() == 5 && "Guardian".equals(eg.get(0).getQuelle()) && ep.size() == 5 && "NPR".equals(ep.get(0).getQuelle())
        && ec.size() == 5 && "CNBC".equals(ec.get(0).getQuelle()));
    int deK = 0, enK = 0;
    for (String qk : RssQuelle.kennungen())
    {
      if ("de".equals(RssQuelle.sprache(qk)))
        ++deK;
      else if ("en".equals(RssQuelle.sprache(qk)))
        ++enK;
    }
    pruefe("Sprache der Quellen: sieben deutsche, vier englische, die englischen stehen zuletzt; unbekannte Kennung und null haben keine",
        deK == 7 && enK == 4 && "de".equals(RssQuelle.sprache("tonline")) && "en".equals(RssQuelle.sprache("bbc")) && "en".equals(RssQuelle.sprache("cnbc")) && RssQuelle.sprache("zeit") == null && RssQuelle.sprache(null) == null
        && "en".equals(RssQuelle.sprache(RssQuelle.kennungen()[10])) && "de".equals(RssQuelle.sprache(RssQuelle.kennungen()[6])));
    AnalyseDienst dE = new AnalyseDienst(speicher("analyse11e"), new Attrappe(), null, rqE);
    Date jetztE = FZ.parse("2030-12-20 14:00:00");
    Object raE = lies(dE.allgemeineAntwort(61, "bbc,guardian,npr,cnbc", jetztE));
    pruefe("Dienst: vier englische Quellen zusammen: ok, Kennungen und Namen in Anfragereihenfolge", Boolean.TRUE.equals(Json.pfad(raE, "ok")) && "bbc,guardian,npr,cnbc".equals(Json.text(Json.pfad(raE, "kennung")))
        && "BBC, Guardian, NPR, CNBC".equals(Json.text(Json.pfad(raE, "quelle"))));
    Object raG = lies(dE.allgemeineAntwort(62, "tagesschau,handelsblatt,wiwo,faz,spiegel,ntv,tonline,bbc,guardian,npr,cnbc", jetztE));
    pruefe("Dienst: alle elf Quellen in einer Anfrage sind erlaubt (Obergrenze " + AnalyseDienst.MAX_QUELLEN + ")", Boolean.TRUE.equals(Json.pfad(raG, "ok")) && AnalyseDienst.MAX_QUELLEN >= 11
        && Json.text(Json.pfad(raG, "quelle")).endsWith("BBC, Guardian, NPR, CNBC"));
    AnalyseDienst dr = new AnalyseDienst(speicher("analyse11"), new Attrappe(), null, rq);
    Date jetztR = FZ.parse("2030-12-20 14:00:00");
    Object ra1 = lies(dr.allgemeineAntwort(31, "tagesschau", jetztR));
    List<Object> rl = Json.liste(Json.pfad(ra1, "nachrichten"));
    pruefe("Allgemeine Antwort: ok, Nummer, Kennung, Quelle, Abrufzeit, Hinweis leer, Zahl vor dem Filter, kein Filter", Boolean.TRUE.equals(Json.pfad(ra1, "ok")) && Json.zahl(Json.pfad(ra1, "id")).intValue() == 31 && "tagesschau".equals(Json.text(Json.pfad(ra1, "kennung")))
        && "Tagesschau".equals(Json.text(Json.pfad(ra1, "quelle"))) && Json.zahl(Json.pfad(ra1, "abruf")).longValue() == jetztR.getTime() / 1000L && "".equals(Json.text(Json.pfad(ra1, "hinweis"))) && rl.size() == 5
        && Json.zahl(Json.pfad(ra1, "gesamt")).intValue() == 5 && "".equals(Json.text(Json.pfad(ra1, "filter")))
        && "Zweite Meldung".equals(Json.text(Json.pfad(rl.get(0), "titel"))) && "https://news.example/a2".equals(Json.text(Json.pfad(rl.get(0), "link"))));
    pruefe("Allgemeine Antwort: die gelieferten Links sind freigegeben, andere nicht", dr.linkErlaubt("https://news.example/a1") && dr.linkErlaubt("https://news.example/a7") && !dr.linkErlaubt("https://news.example/a2-anders")
        && !dr.linkErlaubt("javascript:alert(1)") && !dr.linkErlaubt("https://evil.example/"));
    antwortFeed[0] = hb;
    Object ra2 = lies(dr.allgemeineAntwort(32, "handelsblatt", jetztR));
    pruefe("Allgemeine Antwort Handelsblatt: nur freie Artikel, Hinweis auf die ausgeblendeten, deren Links nicht freigegeben", Json.liste(Json.pfad(ra2, "nachrichten")).size() == 2 && Json.text(Json.pfad(ra2, "hinweis")).contains("3 Artikel")
        && dr.linkErlaubt("https://hb.example/1") && !dr.linkErlaubt("https://hb.example/2") && !dr.linkErlaubt("https://hb.example/4"));
    Object ra3 = lies(dr.allgemeineAntwort(33, "zeit", jetztR));
    Object ra4 = lies(dr.allgemeineAntwort(34, null, jetztR));
    pruefe("Allgemeine Antwort: unbekannte Quelle ist ein Fehler mit Nummer", Boolean.FALSE.equals(Json.pfad(ra3, "ok")) && Json.zahl(Json.pfad(ra3, "id")).intValue() == 33 && Json.text(Json.pfad(ra3, "fehler")).contains("gibt es nicht") && Boolean.FALSE.equals(Json.pfad(ra4, "ok")));
    antwortFeed[0] = null;
    Object ra5 = lies(dr.allgemeineAntwort(35, "tagesschau", jetztR));
    pruefe("Allgemeine Antwort: Fehler des Dienstes kommt als Fehlertext an", Boolean.FALSE.equals(Json.pfad(ra5, "ok")) && Json.text(Json.pfad(ra5, "fehler")).contains("503"));
    Object ra6 = lies(new AnalyseDienst(speicher("analyse12"), new Attrappe()).allgemeineAntwort(36, "tagesschau", jetztR));
    pruefe("Allgemeine Antwort: ohne eingebaute Quelle ist es ein Fehler, kein Absturz", Boolean.FALSE.equals(Json.pfad(ra6, "ok")));

    // Mehrere Quellen zusammen, Stichwortfilter, Teilausfaelle
    String hbB = kopf
        + "<item><title>Anderer Titel, gleicher Link</title><link>https://hb.example/3</link><pubDate>Fri, 20 Dec 2030 14:30:00 +0100</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>"
        + "<item><title>Frei neu</title><link>https://hb.example/20</link><pubDate>Fri, 20 Dec 2030 13:30:00 +0100</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>"
        + "<item><title>Frei eins</title><link>https://hb.example/21</link><pubDate>Fri, 20 Dec 2030 10:00:00 +0100</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>"
        + "<item><title>Frei zwei</title><link>https://hb.example/1</link><pubDate>Fri, 20 Dec 2030 09:00:00 +0100</pubDate><media:category label=\"accessCategory\">NONE</media:category></item>"
        + "<item><title>Bezahlt zwei</title><link>https://hb.example/22</link><media:category label=\"accessCategory\">H_PLUS</media:category></item>"
        + "<item><title>Bezahlt drei</title><link>https://hb.example/23</link><media:category label=\"accessCategory\">H_PLUS</media:category></item>"
        + "</channel></rss>";
    antwortFeed[0] = hb;
    antwortFin[0] = hbB;
    Object rm = lies(dr.allgemeineAntwort(40, "handelsblatt", jetztR));
    List<Object> rml = Json.liste(Json.pfad(rm, "nachrichten"));
    pruefe("Handelsblatt aus drei Feeds: zusammengelegt, doppelte (gleicher Link oder Titel) einmal, juengste zuerst, Bezahlartikel aller Feeds gezaehlt", Boolean.TRUE.equals(Json.pfad(rm, "ok")) && rml.size() == 3
        && "Frei neu".equals(Json.text(Json.pfad(rml.get(0), "titel"))) && "Frei eins".equals(Json.text(Json.pfad(rml.get(1), "titel"))) && "Frei zwei".equals(Json.text(Json.pfad(rml.get(2), "titel")))
        && Json.text(Json.pfad(rm, "hinweis")).equals("5 Artikel hinter der Bezahlschranke wurden ausgeblendet.") && dr.linkErlaubt("https://hb.example/20") && !dr.linkErlaubt("https://hb.example/21") && !dr.linkErlaubt("https://hb.example/22"));
    antwortFin[0] = leerFeed;

    antwortTages[0] = feedA;
    Object rz = lies(dr.allgemeineAntwort(41, "tagesschau,handelsblatt", jetztR));
    List<Object> rzl = Json.liste(Json.pfad(rz, "nachrichten"));
    pruefe("Zwei Quellen zusammen: Kennungen und Namen in Anfragereihenfolge, sieben Meldungen, juengste zuerst, jede mit ihrem Herausgeber",
        Boolean.TRUE.equals(Json.pfad(rz, "ok")) && "tagesschau,handelsblatt".equals(Json.text(Json.pfad(rz, "kennung"))) && "Tagesschau, Handelsblatt".equals(Json.text(Json.pfad(rz, "quelle")))
        && rzl.size() == 7 && Json.zahl(Json.pfad(rz, "gesamt")).intValue() == 7 && "Zweite Meldung".equals(Json.text(Json.pfad(rzl.get(0), "titel"))) && "Tagesschau".equals(Json.text(Json.pfad(rzl.get(0), "quelle")))
        && "Frei eins".equals(Json.text(Json.pfad(rzl.get(3), "titel"))) && "Handelsblatt".equals(Json.text(Json.pfad(rzl.get(3), "quelle"))) && "Frei zwei".equals(Json.text(Json.pfad(rzl.get(4), "titel")))
        && zeitenAbsteigend(rzl)
        && "Handelsblatt: 3 Artikel hinter der Bezahlschranke wurden ausgeblendet.".equals(Json.text(Json.pfad(rz, "hinweis"))));
    Object rd = lies(dr.allgemeineAntwort(42, "tagesschau, tagesschau ,tagesschau", jetztR));
    pruefe("Doppelt genannte Quelle zaehlt einmal", Boolean.TRUE.equals(Json.pfad(rd, "ok")) && "tagesschau".equals(Json.text(Json.pfad(rd, "kennung"))) && Json.liste(Json.pfad(rd, "nachrichten")).size() == 5);
    int schlechtQ = 0;
    for (String kq : new String[] {"tagesschau,zeit", "", ",", "tagesschau,", "x,y,z", "tagesschau,handelsblatt,tagesschau,zeit", null})
    {
      Object rk = lies(dr.allgemeineAntwort(43, kq, jetztR));
      if (Boolean.FALSE.equals(Json.pfad(rk, "ok")) && Json.text(Json.pfad(rk, "fehler")).contains("gibt es nicht"))
        ++schlechtQ;
    }
    pruefe("Quellenliste: eine unbekannte oder leere Kennung macht die ganze Anfrage zum Fehler (" + schlechtQ + " von 7)", schlechtQ == 7);
    Object rs = lies(dr.allgemeineAntwort(56, "tagesschau,handelsblatt,wiwo,faz,spiegel,ntv,tonline", jetztR));
    List<Object> rsl = Json.liste(Json.pfad(rs, "nachrichten"));
    pruefe("Alle sieben Quellen zusammen: Kennungen und Namen in Anfragereihenfolge, 29 Meldungen (5+2+2+5+5+5+5), juengste zuerst, Hinweise nur bei den beiden mit Zugangsart",
        Boolean.TRUE.equals(Json.pfad(rs, "ok")) && "tagesschau,handelsblatt,wiwo,faz,spiegel,ntv,tonline".equals(Json.text(Json.pfad(rs, "kennung")))
        && "Tagesschau, Handelsblatt, WirtschaftsWoche, FAZ, Spiegel, n-tv, t-online".equals(Json.text(Json.pfad(rs, "quelle"))) && rsl.size() == 29 && Json.zahl(Json.pfad(rs, "gesamt")).intValue() == 29 && zeitenAbsteigend(rsl)
        && "Handelsblatt: 3 Artikel hinter der Bezahlschranke wurden ausgeblendet. WirtschaftsWoche: 3 Artikel hinter der Bezahlschranke wurden ausgeblendet.".equals(Json.text(Json.pfad(rs, "hinweis"))));

    Object rf1 = lies(dr.allgemeineAntwort(44, "tagesschau,handelsblatt", "frei", jetztR));
    List<Object> rf1l = Json.liste(Json.pfad(rf1, "nachrichten"));
    pruefe("Stichwort: nur Titel mit dem Wort (Gross-/Kleinschreibung egal), Zahl vor dem Filter bleibt, Filtertext kommt zurueck", rf1l.size() == 2 && Json.zahl(Json.pfad(rf1, "gesamt")).intValue() == 7
        && "frei".equals(Json.text(Json.pfad(rf1, "filter"))) && Json.text(Json.pfad(rf1l.get(0), "titel")).startsWith("Frei"));
    Object rf2 = lies(dr.allgemeineAntwort(45, "tagesschau,handelsblatt", " FREI , zweite ,, x,frei", jetztR));
    pruefe("Stichworte mit Komma: Titel mit einem von ihnen; zu kurze und doppelte fallen weg", Json.liste(Json.pfad(rf2, "nachrichten")).size() == 3 && "FREI, zweite".equals(Json.text(Json.pfad(rf2, "filter"))));
    Object rf2b = lies(dr.allgemeineAntwort(53, "tagesschau,handelsblatt", "frei,eins", jetztR));
    List<Object> rf2bl = Json.liste(Json.pfad(rf2b, "nachrichten"));
    java.util.Set<String> linksB = new java.util.HashSet<String>();
    for (Object o : rf2bl)
      linksB.add(Json.text(Json.pfad(o, "titel")));
    pruefe("Stichworte: ein Titel, der zu mehreren passt, steht nur einmal da (" + rf2bl.size() + " Meldungen)", rf2bl.size() >= rf1l.size() && linksB.size() == rf2bl.size());
    Object rf3 = lies(dr.allgemeineAntwort(46, "tagesschau,handelsblatt", "gibtesnicht", jetztR));
    pruefe("Stichwort ohne Treffer: ok, leere Liste, Zahl der geprueften Meldungen steht da", Boolean.TRUE.equals(Json.pfad(rf3, "ok")) && Json.liste(Json.pfad(rf3, "nachrichten")).isEmpty() && Json.zahl(Json.pfad(rf3, "gesamt")).intValue() == 7);
    Object rf4 = lies(dr.allgemeineAntwort(47, "tagesschau,handelsblatt", "a", jetztR));
    Object rf5 = lies(dr.allgemeineAntwort(48, "tagesschau,handelsblatt", "  ", jetztR));
    Object rf6 = lies(dr.allgemeineAntwort(49, "tagesschau,handelsblatt", " , ,", jetztR));
    pruefe("Stichwort: ein zu kurzes ist ein Fehler, ein leeres bedeutet keinen Filter", Boolean.FALSE.equals(Json.pfad(rf4, "ok")) && Json.text(Json.pfad(rf4, "fehler")).contains("zu kurz") && Boolean.TRUE.equals(Json.pfad(rf5, "ok"))
        && Json.liste(Json.pfad(rf5, "nachrichten")).size() == 7 && Boolean.FALSE.equals(Json.pfad(rf6, "ok")));
    StringBuilder vieleW = new StringBuilder("a1,b2,c3,d4,e5,zweite,f6,g7");
    Object rf7 = lies(dr.allgemeineAntwort(50, "tagesschau,handelsblatt", vieleW.toString(), jetztR));
    pruefe("Stichworte: hoechstens fuenf werden beachtet (das sechste, 'zweite', wirkt nicht)", Boolean.TRUE.equals(Json.pfad(rf7, "ok")) && Json.liste(Json.pfad(rf7, "nachrichten")).isEmpty()
        && "a1, b2, c3, d4, e5".equals(Json.text(Json.pfad(rf7, "filter"))));
    Object rf8 = lies(dr.allgemeineAntwort(51, "tagesschau,handelsblatt", "a1,b2,c3,d4,zweite,f6", jetztR));
    pruefe("Stichworte: das fuenfte zaehlt noch", Boolean.TRUE.equals(Json.pfad(rf8, "ok")) && Json.liste(Json.pfad(rf8, "nachrichten")).size() == 1);

    StringBuilder sechzig = new StringBuilder(kopf);
    for (int i = 0; i < 60; ++i)
      sechzig.append("<item><title>Wirtschaft ").append(i).append("</title><link>https://news.example/w").append(i).append("</link><pubDate>Fri, 20 Dec 2030 ").append(10 + i / 6).append(':').append(10 + (i % 6) * 5).append(":00 +0100</pubDate></item>");
    sechzig.append("</channel></rss>");
    antwortTages[0] = sechzig.toString();
    Object rg = lies(dr.allgemeineAntwort(51, "tagesschau", jetztR));
    Object rg2 = lies(dr.allgemeineAntwort(52, "tagesschau", "Wirtschaft 2", jetztR));
    pruefe("Obergrenze: hoechstens vierzig Meldungen, die Zahl vor dem Kuerzen steht in gesamt; der Filter wirkt vor dem Kuerzen (11 Treffer, einer davon unter den aelteren)", Json.liste(Json.pfad(rg, "nachrichten")).size() == AnalyseDienst.MAX_ALLGEMEIN && AnalyseDienst.MAX_ALLGEMEIN == 40
        && Json.zahl(Json.pfad(rg, "gesamt")).intValue() == 60 && Json.liste(Json.pfad(rg2, "nachrichten")).size() == 11);
    antwortTages[0] = feedA;

    kaputt.add("tagesschau");
    Object rt = lies(dr.allgemeineAntwort(53, "tagesschau,handelsblatt", jetztR));
    pruefe("Eine von zwei Quellen faellt aus: die andere zeigt ihre Meldungen, der Hinweis nennt Quelle und Fehler",
        Boolean.TRUE.equals(Json.pfad(rt, "ok")) && Json.liste(Json.pfad(rt, "nachrichten")).size() == 2 && "Handelsblatt".equals(Json.text(Json.pfad(rt, "quelle")))
        && Json.text(Json.pfad(rt, "hinweis")).startsWith("Tagesschau: Der Nachrichtendienst antwortet mit Fehler 503.") && Json.text(Json.pfad(rt, "hinweis")).contains("Handelsblatt: 3 Artikel"));
    kaputt.add("handelsblatt");
    Object ru = lies(dr.allgemeineAntwort(54, "tagesschau,handelsblatt", jetztR));
    Object rv = lies(dr.allgemeineAntwort(55, "tagesschau", jetztR));
    pruefe("Alle gewaehlten Quellen fallen aus: Fehler (bei mehreren mit Hinweis, bei einer mit dem Fehler selbst)", Boolean.FALSE.equals(Json.pfad(ru, "ok")) && Json.text(Json.pfad(ru, "fehler")).contains("Keine Quelle war erreichbar") && Json.text(Json.pfad(ru, "fehler")).contains("503")
        && Boolean.FALSE.equals(Json.pfad(rv, "ok")) && Json.text(Json.pfad(rv, "fehler")).startsWith("Der Nachrichtendienst antwortet"));
    kaputt.clear();
    kaputt.add("/finanzen");
    String[] hinwT = new String[] {""};
    List<Nachricht> rtl = rq.holen("handelsblatt", hinwT);
    pruefe("Handelsblatt: faellt einer der drei Feeds aus, zeigen die anderen ihre Meldungen und der Hinweis sagt es", rtl.size() == 2 && hinwT[0].contains("3 Artikel hinter der Bezahlschranke") && hinwT[0].endsWith("1 von 3 Feeds waren nicht erreichbar."));
    kaputt.add("/wirtschaft");
    kaputt.add("/unternehmen");
    boolean allesKaputt = false;
    try
    {
      rq.holen("handelsblatt", new String[] {""});
    }
    catch (IOException e)
    {
      allesKaputt = e.getMessage().contains("503");
    }
    pruefe("Handelsblatt: fallen alle drei Feeds aus, ist es ein Fehler", allesKaputt);
    kaputt.clear();
    antwortFeed[0] = hb;
    File ansicht2 = new File(root, "plugin/src/hibiscus/depot/gui/AnalyseView.java");
    if (ansicht2.isFile())
    {
      String av2 = new String(Files.readAllBytes(ansicht2.toPath()), StandardCharsets.ISO_8859_1);
      int ia = av2.indexOf("\"allgemein\"");
      pruefe("Ansicht: die Anfrage 'allgemein' reicht nur Kennungen und Stichworte an den Dienst weiter und nutzt die eingebaute RSS-Quelle", ia > 0 && av2.indexOf("d.allgemeineAntwort(id, kennung, filter") > ia && av2.contains("new RssQuelle()"));
    }

    if (fehler > 0)
    {
      System.out.println(fehler + " Pruefung(en) fehlgeschlagen");
      System.exit(1);
    }
    System.out.println("AnalyseTest: alle Pruefungen bestanden.");
  }

  /** @return true, wenn die Zeiten (Feld t) der Meldungen nie steigen. */
  private static boolean zeitenAbsteigend(List<Object> l)
  {
    long vorher = Long.MAX_VALUE;
    for (Object o : l)
    {
      long t = Json.zahl(Json.pfad(o, "t")).longValue();
      if (t > vorher)
        return false;
      vorher = t;
    }
    return true;
  }

  private static boolean doppeltAnlegen(DepotSpeicher s) throws Exception
  {
    s.anlegen();
    return s.kerzenStand("TST.DE") != null && s.kerzen("TST.DE", 100).getKerzen().size() == 4;
  }
}
