package hibiscus.depot.kurse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Allgemeine Schlagzeilen aus oeffentlichen RSS-Feeds: Tagesschau, Handelsblatt, WirtschaftsWoche, FAZ, Spiegel, n-tv und t-online. Es werden
 * nur Titel, Zeit und Link gelesen, kein Text und keine Bilder; nichts wird gespeichert und kein Schluessel gebraucht. Die Adressen sind fest
 * eingebaut; Weiterleitungen werden nur zu den eigenen Rechnern dieser Dienste und nur ueber https befolgt. Beim Handelsblatt und bei der
 * WirtschaftsWoche zeigt der Feed je Artikel eine Zugangsart (Feld accessCategory); nur Artikel mit dem Wert NONE gelten als frei lesbar, alle
 * anderen (und Artikel ohne Angabe) werden ausgeblendet. Bei den anderen Quellen ist keine Zugangsart bekannt; dort wird nichts ausgeblendet.
 */
public class RssQuelle implements AllgemeineNachrichten
{
  public final static String TAGESSCHAU = "tagesschau";
  public final static String HANDELSBLATT = "handelsblatt";
  public final static String WIWO = "wiwo";
  public final static String FAZ = "faz";
  public final static String SPIEGEL = "spiegel";
  public final static String NTV = "ntv";
  public final static String TONLINE = "tonline";
  public final static String BBC = "bbc";
  public final static String GUARDIAN = "guardian";
  public final static String NPR = "npr";
  public final static String CNBC = "cnbc";

  /** Wie ein Feed geholt wird; fuer Tests austauschbar. */
  public interface Holer
  {
    public byte[] hole(String adresse) throws IOException;
  }

  private final static int MAX_BYTES = 4 * 1024 * 1024;
  private final static int MAX_EINTRAEGE = 100;
  private final static int MAX_WEITERLEITUNGEN = 3;

  /**
   * Kennung, Name, Adressen (durch Leerzeichen getrennt; mehrere Feeds einer Quelle werden zusammengelegt), "ja" wenn nur frei lesbare
   * Artikel gezeigt werden, Sprache ("de" oder "en"). Die Tagesschau liefert hier ihren Wirtschaftsteil, nicht die allgemeinen
   * Nachrichten. Die englischen Quellen kommen nach den deutschen (so zeigt sie auch die Seite).
   */
  private final static String[][] FEEDS = {
      {TAGESSCHAU, "Tagesschau", "https://www.tagesschau.de/wirtschaft/index~rss2.xml", "nein", "de"},
      {HANDELSBLATT, "Handelsblatt", "https://feeds.cms.handelsblatt.com/wirtschaft https://feeds.cms.handelsblatt.com/finanzen https://feeds.cms.handelsblatt.com/unternehmen", "ja", "de"},
      {WIWO, "WirtschaftsWoche", "https://feeds.cms.wiwo.de/rss/schlagzeilen", "ja", "de"},
      {FAZ, "FAZ", "https://www.faz.net/rss/aktuell/wirtschaft/ https://www.faz.net/rss/aktuell/finanzen/", "nein", "de"},
      {SPIEGEL, "Spiegel", "https://www.spiegel.de/wirtschaft/index.rss", "nein", "de"},
      {NTV, "n-tv", "https://www.n-tv.de/wirtschaft/rss", "nein", "de"},
      {TONLINE, "t-online", "https://www.t-online.de/finanzen/feed.rss", "nein", "de"},
      {BBC, "BBC", "https://feeds.bbci.co.uk/news/business/rss.xml", "nein", "en"},
      {GUARDIAN, "Guardian", "https://www.theguardian.com/uk/business/rss", "nein", "en"},
      {NPR, "NPR", "https://feeds.npr.org/1006/rss.xml", "nein", "en"},
      {CNBC, "CNBC", "https://www.cnbc.com/id/100003114/device/rss/rss.html https://www.cnbc.com/id/10000664/device/rss/rss.html", "nein", "en"}};
  private final static String[] ERLAUBTE_RECHNER = {"www.tagesschau.de", "feeds.cms.handelsblatt.com", "www.handelsblatt.com", "feeds.cms.wiwo.de", "www.wiwo.de",
      "www.faz.net", "www.spiegel.de", "www.n-tv.de", "www.t-online.de", "feeds.bbci.co.uk", "www.theguardian.com", "feeds.npr.org", "www.cnbc.com", "search.cnbc.com"};

  private final Holer holer;

  public RssQuelle()
  {
    this.holer = new Holer()
    {
      public byte[] hole(String adresse) throws IOException
      {
        return RssQuelle.holeHttp(adresse);
      }
    };
  }

  /**
   * @param holer holt die Feeds (fuer Tests).
   */
  public RssQuelle(Holer holer)
  {
    this.holer = holer;
  }

  private static String[] feed(String kennung)
  {
    if (kennung == null)
      return null;
    for (String[] f : FEEDS)
      if (f[0].equals(kennung))
        return f;
    return null;
  }

  /** @return die Sprache der Quelle, "de" oder "en"; null, wenn es die Kennung nicht gibt. */
  public static String sprache(String kennung)
  {
    String[] f = feed(kennung);
    return f == null ? null : f[4];
  }

  /** @return die Kennungen aller eingebauten Quellen in fester Reihenfolge (so, wie die Seite sie anbietet). */
  public static String[] kennungen()
  {
    String[] k = new String[FEEDS.length];
    for (int i = 0; i < FEEDS.length; ++i)
      k[i] = FEEDS[i][0];
    return k;
  }

  public boolean kennt(String kennung)
  {
    return feed(kennung) != null;
  }

  public String getName(String kennung)
  {
    String[] f = feed(kennung);
    return f == null ? null : f[1];
  }

  public List<Nachricht> holen(String kennung, String[] hinweis) throws IOException
  {
    String[] f = feed(kennung);
    if (f == null)
      throw new IOException("Diese Nachrichtenquelle gibt es nicht.");
    boolean nurFrei = "ja".equals(f[3]);
    String[] adressen = f[2].split(" ");
    List<Nachricht> alle = new ArrayList<Nachricht>();
    Set<String> gesehen = new HashSet<String>();
    int[] zaehler = new int[2];
    int fehlgeschlagen = 0;
    IOException letzter = null;
    for (String a : adressen)
    {
      List<Nachricht> l;
      try
      {
        l = lesen(this.holer.hole(a), f[1], nurFrei, zaehler);
      }
      catch (IOException e)
      {
        ++fehlgeschlagen;
        letzter = e;
        continue;
      }
      for (Nachricht n : l)
      {
        String sl = "l:" + n.getLink();
        String st = "t:" + n.getTitel().toLowerCase(Locale.ROOT);
        if (gesehen.contains(sl) || gesehen.contains(st))
          continue;
        gesehen.add(sl);
        gesehen.add(st);
        alle.add(n);
      }
    }
    if (fehlgeschlagen == adressen.length)
      throw letzter;
    sortiere(alle);
    while (alle.size() > MAX_EINTRAEGE)
      alle.remove(alle.size() - 1);
    if (hinweis != null && hinweis.length > 0)
    {
      String h = hinweisText(nurFrei, zaehler[1] > 0, zaehler[0]);
      if (fehlgeschlagen > 0)
        h = (h == null ? "" : h + " ") + fehlgeschlagen + " von " + adressen.length + " Feeds waren nicht erreichbar.";
      if (h != null)
        hinweis[0] = h;
    }
    return alle;
  }

  /** @return der Hinweis zu ausgeblendeten Bezahlartikeln, oder null, wenn es nichts zu sagen gibt. */
  private static String hinweisText(boolean nurFrei, boolean zugangGefunden, int ausgeblendet)
  {
    if (nurFrei && !zugangGefunden && ausgeblendet > 0)
      return "Der Feed nennt keine Zugangsart mehr; deshalb zeigt die Seite hier nichts.";
    if (ausgeblendet > 0)
      return ausgeblendet + " Artikel hinter der Bezahlschranke " + (ausgeblendet == 1 ? "wurde" : "wurden") + " ausgeblendet.";
    return null;
  }

  private static void sortiere(List<Nachricht> l)
  {
    Collections.sort(l, new Comparator<Nachricht>()
    {
      public int compare(Nachricht a, Nachricht b)
      {
        return Long.compare(b.getZeit(), a.getZeit());
      }
    });
  }

  /**
   * Liest die Schlagzeilen eines RSS-Feeds. Eintraege ohne Titel oder ohne brauchbaren Link werden ausgelassen, Titel bereinigt, doppelte
   * Meldungen (gleicher Link oder gleicher Titel) einmal gezeigt; der juengste Eintrag steht vorn, Eintraege ohne Zeitpunkt zuletzt.
   * @param xml der Feed.
   * @param quelle der Name, der als Herausgeber an jeder Meldung steht.
   * @param nurFrei true: nur Eintraege mit accessCategory NONE behalten.
   * @param hinweis Platz fuer einen Hinweis (Index 0), oder null.
   * @return die Schlagzeilen.
   * @throws IOException wenn der Feed nicht lesbar ist.
   */
  public static List<Nachricht> parse(byte[] xml, String quelle, boolean nurFrei, String[] hinweis) throws IOException
  {
    int[] zaehler = new int[2];
    List<Nachricht> result = lesen(xml, quelle, nurFrei, zaehler);
    if (hinweis != null && hinweis.length > 0)
    {
      String h = hinweisText(nurFrei, zaehler[1] > 0, zaehler[0]);
      if (h != null)
        hinweis[0] = h;
    }
    return result;
  }

  /**
   * Wie {@link #parse}, aber ohne Hinweistext: zaehlt die ausgeblendeten Artikel (Index 0) und merkt, ob der Feed eine Zugangsart nennt
   * (Index 1 wird 1), damit mehrere Feeds einer Quelle gemeinsam einen Hinweis bekommen.
   */
  private static List<Nachricht> lesen(byte[] xml, String quelle, boolean nurFrei, int[] zaehler) throws IOException
  {
    Document doc;
    try
    {
      DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
      f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      f.setXIncludeAware(false);
      f.setExpandEntityReferences(false);
      f.setNamespaceAware(false);
      DocumentBuilder b = f.newDocumentBuilder();
      b.setErrorHandler(new ErrorHandler()
      {
        public void warning(SAXParseException e)
        {
          // ignorieren
        }

        public void error(SAXParseException e)
        {
          // ignorieren; ein echter Fehler kommt als fatalError
        }

        public void fatalError(SAXParseException e) throws SAXException
        {
          throw e;
        }
      });
      doc = b.parse(new InputSource(new ByteArrayInputStream(xml)));
    }
    catch (ParserConfigurationException e)
    {
      throw new IOException("Der XML-Leser steht nicht zur Verf\u00fcgung.");
    }
    catch (SAXException e)
    {
      throw new IOException("Der Nachrichten-Feed ist nicht lesbar.");
    }
    NodeList items = doc.getElementsByTagName("item");
    List<Nachricht> result = new ArrayList<Nachricht>();
    Set<String> gesehen = new HashSet<String>();
    for (int i = 0; i < items.getLength() && i < MAX_EINTRAEGE * 3; ++i)
    {
      Element item = (Element) items.item(i);
      String zugang = zugang(item);
      if (zugang != null)
        zaehler[1] = 1;
      String titel = Nachricht.text(kind(item, "title"), Nachricht.MAX_TITEL);
      String link = Nachricht.linkPruefen(kind(item, "link"));
      if (titel == null || link == null)
        continue;
      if (nurFrei && (zugang == null || !zugang.equalsIgnoreCase("NONE")))
      {
        ++zaehler[0];
        continue;
      }
      String sl = "l:" + link;
      String st = "t:" + titel.toLowerCase(Locale.ROOT);
      if (gesehen.contains(sl) || gesehen.contains(st))
        continue;
      gesehen.add(sl);
      gesehen.add(st);
      result.add(new Nachricht(titel, quelle, zeit(kind(item, "pubDate")), link));
      if (result.size() >= MAX_EINTRAEGE)
        break;
    }
    sortiere(result);
    return result;
  }

  /** @return der Text des ersten direkten Kindelements mit diesem Namen, oder null. */
  private static String kind(Element e, String name)
  {
    for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling())
      if (n.getNodeType() == Node.ELEMENT_NODE && name.equals(n.getNodeName()))
        return n.getTextContent();
    return null;
  }

  /** @return der Wert von media:category label="accessCategory" oder null, wenn der Eintrag keine Angabe hat. */
  private static String zugang(Element item)
  {
    NodeList l = item.getElementsByTagName("media:category");
    for (int i = 0; i < l.getLength(); ++i)
    {
      Element c = (Element) l.item(i);
      if ("accessCategory".equals(c.getAttribute("label")))
      {
        String t = c.getTextContent();
        return t == null ? null : t.trim();
      }
    }
    return null;
  }

  private static long zeit(String s)
  {
    if (s == null)
      return 0L;
    try
    {
      return Math.max(0L, ZonedDateTime.parse(s.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond());
    }
    catch (DateTimeParseException e)
    {
      return 0L;
    }
  }

  /**
   * Prueft, ob diese Adresse abgerufen werden darf: nur https und nur die eigenen Rechner dieser Dienste.
   * @param u die Adresse.
   * @throws IOException wenn nicht.
   */
  public static void pruefeAdresse(URL u) throws IOException
  {
    if (u == null || !"https".equalsIgnoreCase(u.getProtocol()) || !erlaubt(u.getHost()))
      throw new IOException("Diese Adresse wird nicht abgerufen.");
  }

  private static boolean erlaubt(String rechner)
  {
    if (rechner == null)
      return false;
    for (String r : ERLAUBTE_RECHNER)
      if (r.equalsIgnoreCase(rechner))
        return true;
    return false;
  }

  private static byte[] holeHttp(String adresse) throws IOException
  {
    String a = adresse;
    for (int i = 0; i <= MAX_WEITERLEITUNGEN; ++i)
    {
      URL u = new URL(a);
      pruefeAdresse(u);
      HttpURLConnection c = (HttpURLConnection) u.openConnection();
      try
      {
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; hibiscus-depot)");
        c.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*");
        int code = c.getResponseCode();
        if (code >= 300 && code < 400)
        {
          String ziel = c.getHeaderField("Location");
          if (ziel == null)
            throw new IOException("Weiterleitung ohne Ziel.");
          a = new URL(u, ziel).toString();
          continue;
        }
        if (code == 429)
          throw new IOException("Der Nachrichtendienst bremst (zu viele Abfragen). Bitte sp\u00e4ter erneut versuchen.");
        if (code >= 400)
          throw new IOException("Der Nachrichtendienst antwortet mit Fehler " + code + ".");
        return lies(c.getInputStream());
      }
      finally
      {
        c.disconnect();
      }
    }
    throw new IOException("Zu viele Weiterleitungen.");
  }

  private static byte[] lies(InputStream in) throws IOException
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
      return out.toByteArray();
    }
    finally
    {
      in.close();
    }
  }
}
