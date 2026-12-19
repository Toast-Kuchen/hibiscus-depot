package hibiscus.depot.kurse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import hibiscus.depot.io.Json;

/**
 * Kursquelle Yahoo Finance. Das ist keine offizielle Schnittstelle: Yahoo kann sie jederzeit aendern oder
 * sperren, und die Nutzungsbedingungen erlauben sie nur fuer den privaten Gebrauch. Deshalb ist sie nur eine
 * optionale zweite Quelle; der Kurstest im Plugin zeigt, ob sie funktioniert.
 *
 * Es werden nur ISIN (Suche) und Symbol, Zeitraum (Verlauf) uebertragen, nie Bestaende oder Betraege.
 * Der Lesecode ({@link #parseSuche(String)}, {@link #parseVerlauf(String)}) ist vom Netzzugriff getrennt
 * und wird mit erfundenen Antworten getestet.
 */
public class YahooQuelle implements Kursquelle
{
  /** Name der Quelle, so steht er bei den gespeicherten Kursen. */
  public final static String NAME = "Yahoo";

  private final static String SUCHE = "https://query2.finance.yahoo.com/v1/finance/search?quotesCount=20&newsCount=0&lang=en-US&region=US&q=";
  private final static String NACHRICHTEN = "https://query2.finance.yahoo.com/v1/finance/search?quotesCount=0&newsCount=" + AnalyseDienst.MAX_NACHRICHTEN
      + "&lang=en-US&region=US&q=";
  private final static String CHART ="https://query1.finance.yahoo.com/v8/finance/chart/";
  private final static Pattern ISIN = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");
  private final static Pattern WKN = Pattern.compile("[A-Za-z0-9]{6}");
  private final static Pattern SYMBOL = Pattern.compile("[A-Za-z0-9.^=\\-]{1,24}");
  private final static int MAX_BYTES = 8 * 1024 * 1024;
  private final static long ABSTAND_MS = 400L;

  private static long letzterAufruf = 0L;

  /**
   * @see hibiscus.depot.kurse.Kursquelle#getName()
   */
  public String getName()
  {
    return NAME;
  }

  /**
   * @see hibiscus.depot.kurse.Kursquelle#suche(java.lang.String)
   */
  public List<Treffer> suche(String isin) throws IOException
  {
    if (isin == null || !ISIN.matcher(isin.trim()).matches())
      throw new IOException("Keine g\u00fcltige ISIN: " + isin);
    return parseSuche(hole(SUCHE + URLEncoder.encode(isin.trim(), "UTF-8")));
  }

  /**
   * @see hibiscus.depot.kurse.Kursquelle#sucheWkn(java.lang.String)
   */
  public List<Treffer> sucheWkn(String wkn) throws IOException
  {
    if (wkn == null || !WKN.matcher(wkn.trim()).matches())
      throw new IOException("Keine g\u00fcltige WKN: " + wkn);
    return parseSuche(hole(SUCHE + URLEncoder.encode(wkn.trim().toUpperCase(), "UTF-8")));
  }

  /**
   * @see hibiscus.depot.kurse.Kursquelle#verlauf(java.lang.String, java.util.Date, java.util.Date)
   */
  public Verlauf verlauf(String symbol, Date von, Date bis) throws IOException
  {
    if (symbol == null || !SYMBOL.matcher(symbol.trim()).matches())
      throw new IOException("Kein g\u00fcltiges Symbol: " + symbol);
    long p1 = von.getTime() / 1000L - 86400L;
    long p2 = bis.getTime() / 1000L + 2L * 86400L;
    String url = CHART + URLEncoder.encode(symbol.trim(), "UTF-8") + "?interval=1d&period1=" + p1 + "&period2=" + p2;
    Verlauf v = parseVerlauf(hole(url));
    if (v.getSymbol() == null)
      v.setSymbol(symbol.trim());
    return v;
  }

  /**
   * @see hibiscus.depot.kurse.Kursquelle#sucheText(java.lang.String)
   */
  public List<Treffer> sucheText(String text) throws IOException
  {
    if (text == null || text.trim().length() == 0 || text.trim().length() > 60)
      throw new IOException("Kein g\u00fcltiger Suchtext.");
    return parseSuche(hole(SUCHE + URLEncoder.encode(text.trim(), "UTF-8")));
  }

  /**
   * @see hibiscus.depot.kurse.Kursquelle#kerzen(java.lang.String, java.util.Date, java.util.Date)
   */
  public Kerzen kerzen(String symbol, Date von, Date bis) throws IOException
  {
    if (symbol == null || !SYMBOL.matcher(symbol.trim()).matches())
      throw new IOException("Kein g\u00fcltiges Symbol: " + symbol);
    long p1 = von.getTime() / 1000L - 86400L;
    long p2 = bis.getTime() / 1000L + 2L * 86400L;
    String url = CHART + URLEncoder.encode(symbol.trim(), "UTF-8") + "?interval=1d&period1=" + p1 + "&period2=" + p2;
    Kerzen k = parseKerzen(hole(url));
    if (k.getSymbol() == null)
      k.setSymbol(symbol.trim());
    return k;
  }

  /**
   * @see hibiscus.depot.kurse.Kursquelle#nachrichten(java.lang.String)
   */
  public List<Nachricht> nachrichten(String symbol) throws IOException
  {
    if (symbol == null || !SYMBOL.matcher(symbol.trim()).matches())
      throw new IOException("Kein g\u00fcltiges Symbol: " + symbol);
    return parseNachrichten(hole(nachrichtenAdresse(symbol)));
  }

  /**
   * Adresse der Anfrage nach den Schlagzeilen zu einem Symbol. Gefragt wird mit Sprache und Region en-US und US:
   * Mit de-DE und DE kamen bei Martims Test (19.12.2026, Depot Lauf 61) zu Pfizer und Realty Income nur allgemeine
   * Meldungen und keine zum Papier; mit en-US und US kamen sie vorher. Das Symbol muss vorher geprueft sein.
   * @param symbol das Symbol.
   * @return die Adresse.
   * @throws IOException wenn das Symbol nicht kodiert werden kann.
   */
  public static String nachrichtenAdresse(String symbol) throws IOException
  {
    return NACHRICHTEN + URLEncoder.encode(symbol.trim(), "UTF-8");
  }

  /**
   * Liest die Schlagzeilen aus der Antwort der Suche. Eintraege ohne Titel oder ohne brauchbaren Link werden ausgelassen, Titel und Namen
   * bereinigt, doppelte Meldungen (gleicher Link oder gleicher Titel) einmal gezeigt; der juengste Eintrag steht vorn, Eintraege ohne
   * Zeitpunkt zuletzt.
   * @param json die Antwort.
   * @return die Schlagzeilen.
   * @throws IOException wenn die Antwort nicht lesbar ist.
   */
  public static List<Nachricht> parseNachrichten(String json) throws IOException
  {
    Object root;
    try
    {
      root = Json.parse(json);
    }
    catch (IllegalArgumentException e)
    {
      throw new IOException("Antwort der Suche nicht lesbar: " + e.getMessage());
    }
    List<Nachricht> result = new ArrayList<Nachricht>();
    List<Object> news = Json.liste(Json.pfad(root, "news"));
    if (news == null)
      return result;
    java.util.Set<String> gesehen = new java.util.HashSet<String>();
    for (Object n : news)
    {
      String titel = Nachricht.text(Json.text(Json.pfad(n, "title")), Nachricht.MAX_TITEL);
      String link = Nachricht.linkPruefen(Json.text(Json.pfad(n, "link")));
      if (titel == null || link == null)
        continue;
      String schluesselLink = "l:" + link;
      String schluesselTitel = "t:" + titel.toLowerCase(java.util.Locale.ROOT);
      if (gesehen.contains(schluesselLink) || gesehen.contains(schluesselTitel))
        continue;
      gesehen.add(schluesselLink);
      gesehen.add(schluesselTitel);
      BigDecimal t = Json.zahl(Json.pfad(n, "providerPublishTime"));
      long zeit = t != null && t.signum() > 0 ? t.longValue() : 0L;
      result.add(new Nachricht(titel, Nachricht.text(Json.text(Json.pfad(n, "publisher")), Nachricht.MAX_QUELLE), zeit, link));
    }
    Collections.sort(result, new Comparator<Nachricht>()
    {
      public int compare(Nachricht a, Nachricht b)
      {
        return Long.compare(b.getZeit(), a.getZeit());
      }
    });
    return result;
  }

  /**
   * Liest die Antwort des Kursverlaufs als Tageskerzen. Tage ohne Schlusskurs, Hoch oder Tief werden ausgelassen; fehlt nur die
   * Eroeffnung, gilt der Schlusskurs; fehlt das Volumen, ist es 0. Kommt ein Tag doppelt vor, gilt der letzte Eintrag.
   * @param json die Antwort.
   * @return die Kerzen, aufsteigend nach Tag.
   * @throws IOException wenn die Antwort nicht lesbar ist oder Yahoo einen Fehler meldet.
   */
  public static Kerzen parseKerzen(String json) throws IOException
  {
    Object root;
    try
    {
      root = Json.parse(json);
    }
    catch (IllegalArgumentException e)
    {
      throw new IOException("Antwort nicht lesbar: " + e.getMessage());
    }
    Object fehler = Json.pfad(root, "chart", "error");
    if (fehler != null)
    {
      String d = Json.text(Json.pfad(fehler, "description"));
      throw new IOException("Yahoo meldet: " + (d != null ? d : "Fehler"));
    }
    Object res = Json.pfad(root, "chart", "result", Integer.valueOf(0));
    if (res == null)
      throw new IOException("Yahoo hat keine Daten geliefert.");

    Kerzen k = new Kerzen();
    k.setSymbol(Json.text(Json.pfad(res, "meta", "symbol")));
    k.setWaehrung(Json.text(Json.pfad(res, "meta", "currency")));
    String name = Json.text(Json.pfad(res, "meta", "longName"));
    if (name == null)
      name = Json.text(Json.pfad(res, "meta", "shortName"));
    k.setName(name);
    String boerse = Json.text(Json.pfad(res, "meta", "fullExchangeName"));
    if (boerse == null)
      boerse = Json.text(Json.pfad(res, "meta", "exchangeName"));
    k.setBoerse(boerse);
    BigDecimal offset = Json.zahl(Json.pfad(res, "meta", "gmtoffset"));
    long gmt = offset != null ? offset.longValue() : 0L;

    List<Object> ts = Json.liste(Json.pfad(res, "timestamp"));
    Object q = Json.pfad(res, "indicators", "quote", Integer.valueOf(0));
    List<Object> op = Json.liste(Json.pfad(q, "open"));
    List<Object> hi = Json.liste(Json.pfad(q, "high"));
    List<Object> lo = Json.liste(Json.pfad(q, "low"));
    List<Object> cl = Json.liste(Json.pfad(q, "close"));
    List<Object> vo = Json.liste(Json.pfad(q, "volume"));
    if (ts == null || hi == null || lo == null || cl == null)
      return k;

    Map<Long, Kerzen.Kerze> tage = new LinkedHashMap<Long, Kerzen.Kerze>();
    int n = Math.min(Math.min(ts.size(), cl.size()), Math.min(hi.size(), lo.size()));
    for (int i = 0; i < n; ++i)
    {
      BigDecimal t = Json.zahl(ts.get(i));
      BigDecimal c = Json.zahl(cl.get(i));
      BigDecimal h = Json.zahl(hi.get(i));
      BigDecimal l = Json.zahl(lo.get(i));
      if (t == null || c == null || h == null || l == null || c.signum() <= 0 || h.signum() <= 0 || l.signum() <= 0)
        continue;
      BigDecimal o = (op != null && i < op.size()) ? Json.zahl(op.get(i)) : null;
      if (o == null || o.signum() <= 0)
        o = c;
      BigDecimal v = (vo != null && i < vo.size()) ? Json.zahl(vo.get(i)) : null;
      long epochTag = Math.floorDiv(t.longValue() + gmt, 86400L);
      String tag = LocalDate.ofEpochDay(epochTag).toString();
      tage.put(Long.valueOf(epochTag), new Kerzen.Kerze(tag, o, h, l, c, v == null || v.signum() < 0 ? 0L : v.longValue()));
    }
    List<Long> sortiert = new ArrayList<Long>(tage.keySet());
    Collections.sort(sortiert);
    for (Long tag : sortiert)
      k.getKerzen().add(tage.get(tag));
    return k;
  }

  /**
   * Liest die Antwort der Suche. Deutsche Boersen (Xetra .DE, Frankfurt .F, andere deutsche Plaetze) kommen zuerst.
   * @param json die Antwort.
   * @return die Treffer, der wahrscheinlichste zuerst.
   * @throws IOException wenn die Antwort nicht lesbar ist.
   */
  public static List<Treffer> parseSuche(String json) throws IOException
  {
    Object root;
    try
    {
      root = Json.parse(json);
    }
    catch (IllegalArgumentException e)
    {
      throw new IOException("Antwort der Suche nicht lesbar: " + e.getMessage());
    }
    List<Object> quotes = Json.liste(Json.pfad(root, "quotes"));
    List<Treffer> result = new ArrayList<Treffer>();
    if (quotes == null)
      return result;
    for (Object q : quotes)
    {
      String symbol = Json.text(Json.pfad(q, "symbol"));
      if (symbol == null || symbol.trim().length() == 0)
        continue;
      String name = Json.text(Json.pfad(q, "longname"));
      if (name == null)
        name = Json.text(Json.pfad(q, "shortname"));
      String boerse = Json.text(Json.pfad(q, "exchDisp"));
      if (boerse == null)
        boerse = Json.text(Json.pfad(q, "exchange"));
      result.add(new Treffer(symbol.trim(), boerse, name));
    }
    Collections.sort(result, new Comparator<Treffer>()
    {
      public int compare(Treffer a, Treffer b)
      {
        return Integer.compare(rang(a.getSymbol()), rang(b.getSymbol()));
      }
    });
    return result;
  }

  /** Euro-Boersen ausserhalb Deutschlands. */
  private final static String[] EURO = {".MI", ".PA", ".AS", ".BR", ".MC", ".VI", ".HE", ".LS", ".IR", ".AT", ".MA"};
  /** Kleinere deutsche Plaetze: Yahoo fuehrt dort oft keine oder nur alte Kurse. */
  private final static String[] DEUTSCH = {".SG", ".BE", ".MU", ".DU", ".HM", ".HA"};
  /** Plaetze, an denen fast nie in Euro notiert wird. */
  private final static String[] FREMD = {".SW", ".TO", ".V", ".AX", ".HK", ".T", ".SI"};

  private static boolean endetMit(String s, String[] endungen)
  {
    for (String e : endungen)
    {
      if (s.endsWith(e))
        return true;
    }
    return false;
  }

  /**
   * Reihenfolge der Versuche: Xetra, Frankfurt, andere Euro-Boersen, kleinere deutsche Plaetze, Rest, zuletzt Plaetze
   * ohne Euro-Notierung. Welche Notierung wirklich in Euro ist, entscheidet erst die Waehrung der Kursantwort.
   */
  static int rang(String symbol)
  {
    String s = symbol.toUpperCase();
    if (s.endsWith(".DE"))
      return 0;
    if (s.endsWith(".F"))
      return 1;
    if (endetMit(s, EURO))
      return 2;
    if (endetMit(s, DEUTSCH))
      return 3;
    if (s.indexOf('.') < 0 || endetMit(s, FREMD))
      return 8;
    return 5;
  }

  /**
   * Liest die Antwort des Kursverlaufs. Tage ohne Schlusskurs werden ausgelassen; kommt ein Tag doppelt vor,
   * gilt der letzte Eintrag.
   * @param json die Antwort.
   * @return der Verlauf, aufsteigend nach Tag.
   * @throws IOException wenn die Antwort nicht lesbar ist oder Yahoo einen Fehler meldet.
   */
  public static Verlauf parseVerlauf(String json) throws IOException
  {
    Object root;
    try
    {
      root = Json.parse(json);
    }
    catch (IllegalArgumentException e)
    {
      throw new IOException("Antwort nicht lesbar: " + e.getMessage());
    }
    Object fehler = Json.pfad(root, "chart", "error");
    if (fehler != null)
    {
      String d = Json.text(Json.pfad(fehler, "description"));
      throw new IOException("Yahoo meldet: " + (d != null ? d : "Fehler"));
    }
    Object res = Json.pfad(root, "chart", "result", Integer.valueOf(0));
    if (res == null)
      throw new IOException("Yahoo hat keine Daten geliefert.");

    Verlauf v = new Verlauf();
    v.setSymbol(Json.text(Json.pfad(res, "meta", "symbol")));
    v.setWaehrung(Json.text(Json.pfad(res, "meta", "currency")));
    v.setTyp(Json.text(Json.pfad(res, "meta", "instrumentType")));
    BigDecimal offset = Json.zahl(Json.pfad(res, "meta", "gmtoffset"));
    long gmt = offset != null ? offset.longValue() : 0L;

    List<Object> ts = Json.liste(Json.pfad(res, "timestamp"));
    List<Object> cl = Json.liste(Json.pfad(res, "indicators", "quote", Integer.valueOf(0), "close"));
    if (ts == null || cl == null)
      return v;

    Map<Long, BigDecimal> tage = new LinkedHashMap<Long, BigDecimal>();
    int n = Math.min(ts.size(), cl.size());
    for (int i = 0; i < n; ++i)
    {
      BigDecimal t = Json.zahl(ts.get(i));
      BigDecimal c = Json.zahl(cl.get(i));
      if (t == null || c == null || c.signum() <= 0)
        continue;
      long epochTag = Math.floorDiv(t.longValue() + gmt, 86400L);
      tage.put(Long.valueOf(epochTag), c);
    }
    List<Long> sortiert = new ArrayList<Long>(tage.keySet());
    Collections.sort(sortiert);
    for (Long tag : sortiert)
    {
      v.getTage().add(Date.from(LocalDate.ofEpochDay(tag.longValue()).atStartOfDay(ZoneId.systemDefault()).toInstant()));
      v.getKurse().add(tage.get(tag));
    }
    return v;
  }

  private static synchronized void pause()
  {
    long warte = letzterAufruf + ABSTAND_MS - System.currentTimeMillis();
    if (warte > 0)
    {
      try
      {
        Thread.sleep(warte);
      }
      catch (InterruptedException e)
      {
        Thread.currentThread().interrupt();
      }
    }
    letzterAufruf = System.currentTimeMillis();
  }

  private static String hole(String adresse) throws IOException
  {
    pause();
    HttpURLConnection c = (HttpURLConnection) new URL(adresse).openConnection();
    try
    {
      c.setConnectTimeout(10000);
      c.setReadTimeout(20000);
      c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; hibiscus-depot)");
      c.setRequestProperty("Accept", "application/json");
      int code = c.getResponseCode();
      InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
      String body = in == null ? "" : lies(in);
      if (code == 429)
        throw new IOException("Yahoo bremst (zu viele Abfragen). Bitte sp\u00e4ter erneut versuchen.");
      if (code >= 400)
      {
        String d = null;
        try
        {
          d = Json.text(Json.pfad(Json.parse(body), "chart", "error", "description"));
        }
        catch (RuntimeException ignore)
        {
          // keine lesbare Fehlerantwort
        }
        throw new IOException("Yahoo antwortet mit Fehler " + code + (d != null ? ": " + d : "."));
      }
      return body;
    }
    finally
    {
      c.disconnect();
    }
  }

  private static String lies(InputStream in) throws IOException
  {
    try
    {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) > 0)
      {
        out.write(buf, 0, n);
        if (out.size() > MAX_BYTES)
          throw new IOException("Antwort zu gro\u00df.");
      }
      return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
    finally
    {
      in.close();
    }
  }
}
