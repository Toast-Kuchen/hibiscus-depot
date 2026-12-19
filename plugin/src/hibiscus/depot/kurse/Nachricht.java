package hibiscus.depot.kurse;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Eine Schlagzeile zu einem Papier, wie sie eine Kursquelle liefert: Titel, Name der Quelle der Meldung, Zeitpunkt und Link. Mehr gibt es
 * nicht, auch keinen Text der Meldung; wer sie lesen will, oeffnet den Link im Browser. Die Meldungen sind fremde Texte: Titel und Namen
 * werden bereinigt, Links nur angenommen, wenn sie eine einfache http- oder https-Adresse sind.
 */
public class Nachricht
{
  /** Laengster Titel, der angenommen wird; Laengeres wird gekuerzt. */
  public final static int MAX_TITEL = 300;
  /** Laengster Name der Quelle einer Meldung. */
  public final static int MAX_QUELLE = 80;
  /** Laengste Adresse, die angenommen wird. */
  public final static int MAX_LINK = 600;

  private final String titel;
  private final String quelle;
  private final long zeit;
  private final String link;

  /**
   * @param titel die Schlagzeile (schon bereinigt).
   * @param quelle wer die Meldung herausgibt, oder null.
   * @param zeit der Zeitpunkt der Meldung in Sekunden seit 1970 (UTC); 0, wenn unbekannt.
   * @param link die Adresse der Meldung (schon geprueft).
   */
  public Nachricht(String titel, String quelle, long zeit, String link)
  {
    this.titel = titel;
    this.quelle = quelle;
    this.zeit = zeit;
    this.link = link;
  }

  public String getTitel()
  {
    return this.titel;
  }

  public String getQuelle()
  {
    return this.quelle;
  }

  /** @return Sekunden seit 1970 (UTC) oder 0. */
  public long getZeit()
  {
    return this.zeit;
  }

  public String getLink()
  {
    return this.link;
  }

  /**
   * @param s ein fremder Text oder null.
   * @param max die hoechste Laenge.
   * @return der Text ohne Steuerzeichen, mit einfachen Leerzeichen, auf max Zeichen gekuerzt (mit Auslassungspunkten); null, wenn nichts uebrig bleibt.
   */
  public static String text(String s, int max)
  {
    if (s == null)
      return null;
    StringBuilder sb = new StringBuilder();
    boolean luecke = false;
    for (int i = 0; i < s.length(); ++i)
    {
      char c = s.charAt(i);
      if (c <= ' ' || c == 0x7f || (c >= 0x80 && c <= 0x9f) || c == '\u2028' || c == '\u2029' || c == '\u00a0' || c == '\u200b' || c == '\ufeff')
      {
        luecke = sb.length() > 0;
        continue;
      }
      if (luecke)
        sb.append(' ');
      luecke = false;
      sb.append(c);
    }
    if (sb.length() == 0)
      return null;
    if (sb.length() > max)
      return sb.substring(0, max - 1).trim() + "\u2026";
    return sb.toString();
  }

  /**
   * Prueft eine Adresse aus fremder Quelle.
   * @param link die Adresse oder null.
   * @return die Adresse, wenn sie eine einfache http- oder https-Adresse mit Rechnernamen ist (ohne Leer-, Steuer- oder Nicht-ASCII-Zeichen, ohne
   *         Benutzerangabe vor dem Rechnernamen, hoechstens {@link #MAX_LINK} Zeichen); sonst null.
   */
  public static String linkPruefen(String link)
  {
    if (link == null)
      return null;
    String s = link.trim();
    if (s.length() == 0 || s.length() > MAX_LINK)
      return null;
    for (int i = 0; i < s.length(); ++i)
    {
      char c = s.charAt(i);
      if (c <= ' ' || c >= 0x7f)
        return null;
    }
    try
    {
      URI u = new URI(s);
      String schema = u.getScheme();
      if (schema == null || !(schema.equalsIgnoreCase("http") || schema.equalsIgnoreCase("https")))
        return null;
      String host = u.getHost();
      if (host == null || host.length() == 0 || u.getUserInfo() != null)
        return null;
      return s;
    }
    catch (URISyntaxException e)
    {
      return null;
    }
  }
}
