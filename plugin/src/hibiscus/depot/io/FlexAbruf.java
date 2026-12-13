package hibiscus.depot.io;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Holt einen Bericht ueber den Flex Web Service von Interactive Brokers (Version 3). Das sind zwei Anfragen:
 * SendRequest (mit Token und Query-ID) liefert einen Referenzcode, GetStatement (mit Token und Referenzcode) liefert den
 * Bericht, sobald er fertig ist. Ist er es noch nicht, wird nach einer Pause erneut gefragt, hoechstens eine begrenzte
 * Zahl von Malen; IBKR erlaubt eine Anfrage pro Sekunde und zehn pro Minute je Token.
 *
 * Token und Query-ID stehen in den Adressen der Anfragen. Deshalb kommt keine Adresse je in eine Meldung, ein Protokoll
 * oder eine Ausnahme: Fehler werden in eigene Saetze uebersetzt. Es wird immer dieselbe feste Adresse von IBKR benutzt;
 * eine Weiterleitung auf eine andere Adresse wird nur innerhalb von interactivebrokers.com befolgt.
 *
 * Der Netzzugriff und das Warten sind austauschbar ({@link Verbindung}, {@link Pause}); damit laeuft der Test mit
 * erfundenen Antworten und ohne Wartezeit.
 */
public class FlexAbruf
{
  /** Basisadresse des Dienstes laut Dokumentation von Interactive Brokers. */
  public final static String BASIS = "https://ndcdyn.interactivebrokers.com/AccountManagement/FlexWebService";

  private final static Pattern TOKEN = Pattern.compile("[A-Za-z0-9_\\-]{8,128}");
  private final static Pattern QUERY = Pattern.compile("[0-9]{1,15}");
  private final static int MAX_BYTES = 20 * 1024 * 1024;
  private final static long ABSTAND_MS = 1100L;

  /** Holt den Inhalt einer Adresse (GET). Eine Ausnahme darf die Adresse nicht enthalten. */
  public interface Verbindung
  {
    String hole(String adresse) throws IOException;
  }

  /** Wartet. */
  public interface Pause
  {
    void warte(long ms) throws InterruptedException;
  }

  /** Die Antwort des Dienstes auf SendRequest, oder eine Fehlermeldung bei GetStatement. */
  static class Antwort
  {
    String status;
    String code;
    String text;
    String referenz;
  }

  private final Verbindung verbindung;
  private final Pause pause;
  private final int versuche;
  private final long wartenMs;

  /**
   * @param verbindung der Netzzugriff.
   * @param pause das Warten.
   * @param versuche wie oft hoechstens gefragt wird, wenn der Bericht noch nicht fertig ist (mindestens 1).
   * @param wartenMs Wartezeit vor jeder Frage nach dem Bericht in Millisekunden.
   */
  public FlexAbruf(Verbindung verbindung, Pause pause, int versuche, long wartenMs)
  {
    this.verbindung = verbindung;
    this.pause = pause;
    this.versuche = Math.max(1, versuche);
    this.wartenMs = wartenMs;
  }

  /** @return ein Abruf mit echtem Netzzugriff: bis zu sechs Fragen im Abstand von fuenf Sekunden. */
  public static FlexAbruf standard()
  {
    return new FlexAbruf(new HttpVerbindung(), new Pause()
    {
      public void warte(long ms) throws InterruptedException
      {
        Thread.sleep(ms);
      }
    }, 6, 5000L);
  }

  /**
   * @param token das Token des Flex Web Service.
   * @param queryId die Nummer der Flex-Query.
   * @return der Bericht als XML-Text.
   * @throws IOException mit einer Meldung fuer den Benutzer (ohne Token und ohne Adresse).
   */
  public String bericht(String token, String queryId) throws IOException
  {
    String t = token == null ? "" : token.trim();
    String q = queryId == null ? "" : queryId.trim();
    if (!TOKEN.matcher(t).matches())
      throw new IOException("Das Token fehlt oder sieht nicht richtig aus. Bitte genau so eintragen, wie IBKR es anzeigt.");
    if (!QUERY.matcher(q).matches())
      throw new IOException("Die Query-ID fehlt oder ist keine Zahl. Du findest sie in IBKR \u00fcber das Info-Symbol neben der Flex-Query.");

    String referenz = null;
    for (int i = 0; referenz == null; ++i)
    {
      Antwort a = antwort(this.verbindung.hole(BASIS + "/SendRequest?t=" + enc(t) + "&q=" + enc(q) + "&v=3"));
      if ("Success".equalsIgnoreCase(a.status) && a.referenz != null)
      {
        referenz = a.referenz;
      }
      else if (wiederholbar(a.code) && i + 1 < this.versuche)
      {
        warte();
      }
      else
      {
        throw new IOException(erklaere(a));
      }
    }

    for (int i = 0; i < this.versuche; ++i)
    {
      warte();
      String body = this.verbindung.hole(BASIS + "/GetStatement?t=" + enc(t) + "&q=" + enc(referenz) + "&v=3");
      Document doc = FlexLeser.dokument(body);
      String wurzel = doc.getDocumentElement().getTagName();
      if ("FlexQueryResponse".equals(wurzel))
        return body;
      if (!"FlexStatementResponse".equals(wurzel))
        throw new IOException("Die Antwort von Interactive Brokers hat ein unerwartetes Format.");
      Antwort a = antwort(doc);
      if (!wiederholbar(a.code))
        throw new IOException(erklaere(a));
    }
    throw new IOException("Interactive Brokers hat den Bericht noch nicht fertig. Bitte in ein paar Minuten noch einmal abrufen.");
  }

  private void warte() throws IOException
  {
    try
    {
      this.pause.warte(this.wartenMs);
    }
    catch (InterruptedException e)
    {
      Thread.currentThread().interrupt();
      throw new IOException("Abgebrochen.");
    }
  }

  private static Antwort antwort(String xml) throws IOException
  {
    Document doc = FlexLeser.dokument(xml);
    if (!"FlexStatementResponse".equals(doc.getDocumentElement().getTagName()))
      throw new IOException("Die Antwort von Interactive Brokers hat ein unerwartetes Format.");
    return antwort(doc);
  }

  private static Antwort antwort(Document doc)
  {
    Element e = doc.getDocumentElement();
    Antwort a = new Antwort();
    a.status = kind(e, "Status");
    a.code = kind(e, "ErrorCode");
    a.text = kind(e, "ErrorMessage");
    a.referenz = kind(e, "ReferenceCode");
    return a;
  }

  private static String kind(Element e, String name)
  {
    NodeList nl = e.getElementsByTagName(name);
    if (nl.getLength() == 0)
      return null;
    String s = nl.item(0).getTextContent();
    if (s == null)
      return null;
    s = s.trim();
    return s.length() == 0 ? null : s;
  }

  /** @return true bei Fehlern, die laut Dokumentation von IBKR nach kurzer Zeit verschwinden. */
  static boolean wiederholbar(String code)
  {
    if (code == null)
      return false;
    return code.equals("1001") || code.equals("1004") || code.equals("1005") || code.equals("1006") || code.equals("1007")
        || code.equals("1008") || code.equals("1009") || code.equals("1018") || code.equals("1019") || code.equals("1021");
  }

  /** @return eine Meldung fuer den Benutzer zu einer Fehlerantwort. */
  static String erklaere(Antwort a)
  {
    String c = a.code == null ? "" : a.code;
    if (c.equals("1012"))
      return "Das Token ist abgelaufen. Erzeuge in IBKR ein neues Token und trage es hier ein.";
    if (c.equals("1015"))
      return "IBKR kennt dieses Token nicht. Bitte pr\u00fcfen, ob es vollst\u00e4ndig kopiert wurde; ein neu erzeugtes Token macht das alte ung\u00fcltig.";
    if (c.equals("1013"))
      return "Das Token ist auf eine IP-Adresse beschr\u00e4nkt, die nicht zu diesem Rechner passt. In IBKR die Beschr\u00e4nkung entfernen oder anpassen.";
    if (c.equals("1014"))
      return "IBKR kennt diese Query-ID nicht oder die Flex-Query ist ung\u00fcltig. Bitte die Nummer pr\u00fcfen.";
    if (c.equals("1016"))
      return "IBKR meldet, dass das Konto ung\u00fcltig ist.";
    if (c.equals("1011"))
      return "Der Flex Web Service ist f\u00fcr dieses Konto nicht aktiv. In IBKR unter den Flex-Einstellungen aktivieren.";
    if (c.equals("1010"))
      return "IBKR unterst\u00fctzt nur noch Activity-Flex-Queries. Bitte eine Activity Flex Query anlegen.";
    if (c.equals("1003"))
      return "IBKR hat den Bericht nicht bereit. Bitte sp\u00e4ter noch einmal versuchen.";
    if (wiederholbar(c))
      return "IBKR ist gerade nicht bereit (Fehler " + c + "). Bitte in ein paar Minuten noch einmal versuchen. "
          + "Zu viele Anfragen hintereinander sperrt der Dienst kurz (h\u00f6chstens eine pro Sekunde, zehn pro Minute).";
    String t = a.text == null ? "" : a.text.replaceAll("[\\p{Cntrl}]", " ");
    if (t.length() > 200)
      t = t.substring(0, 200);
    return "IBKR meldet einen Fehler" + (c.length() > 0 ? " " + c : "") + (t.length() > 0 ? ": " + t : ".");
  }

  private static String enc(String s) throws IOException
  {
    return URLEncoder.encode(s, "UTF-8");
  }

  /** Netzzugriff mit HttpURLConnection: Pause zwischen den Anfragen, Zeitgrenzen, Weiterleitung nur innerhalb von IBKR. */
  static class HttpVerbindung implements Verbindung
  {
    private static long letzterAufruf = 0L;

    public String hole(String adresse) throws IOException
    {
      pausiere();
      String ziel = adresse;
      for (int sprung = 0; sprung < 3; ++sprung)
      {
        HttpURLConnection c = null;
        try
        {
          c = (HttpURLConnection) new URL(ziel).openConnection();
          c.setInstanceFollowRedirects(false);
          c.setConnectTimeout(15000);
          c.setReadTimeout(60000);
          c.setRequestProperty("User-Agent", "hibiscus-depot (Java)");
          c.setRequestProperty("Accept", "application/xml, text/xml");
          int code = c.getResponseCode();
          if (code >= 300 && code < 400)
          {
            String ort = c.getHeaderField("Location");
            URL neu = ort == null ? null : new URL(new URL(ziel), ort);
            if (neu == null || !"https".equals(neu.getProtocol()) || !(neu.getHost().equals("interactivebrokers.com")
                || neu.getHost().endsWith(".interactivebrokers.com")))
              throw new IOException("Interactive Brokers leitet auf eine unbekannte Adresse um. Die Anfrage wurde nicht fortgesetzt.");
            ziel = neu.toString();
            continue;
          }
          if (code >= 400)
            throw new IOException("Interactive Brokers antwortet mit HTTP-Fehler " + code + ".");
          return lies(c.getInputStream());
        }
        catch (IOException e)
        {
          // Die Meldung einer Netzwerk-Ausnahme kann die Adresse enthalten, also nur die Art des Fehlers weitergeben.
          if (e.getMessage() != null && (e.getMessage().startsWith("Interactive Brokers") || e.getMessage().startsWith("Antwort")))
            throw e;
          throw new IOException("Keine Verbindung zu Interactive Brokers m\u00f6glich (" + e.getClass().getSimpleName() + ").");
        }
        finally
        {
          if (c != null)
            c.disconnect();
        }
      }
      throw new IOException("Interactive Brokers leitet zu oft um. Die Anfrage wurde abgebrochen.");
    }

    private static synchronized void pausiere()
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
            throw new IOException("Antwort von Interactive Brokers zu gro\u00df.");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
      }
      finally
      {
        in.close();
      }
    }
  }
}
