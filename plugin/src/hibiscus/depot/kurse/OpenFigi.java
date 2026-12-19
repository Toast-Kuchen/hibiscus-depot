package hibiscus.depot.kurse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import hibiscus.depot.io.Json;

/**
 * Ordnet einer WKN ueber OpenFIGI (offener Dienst von Bloomberg, Kennungsart ID_WERTPAPIER) Bezeichnung und Boersenkuerzel zu. Ohne
 * Schluessel und ohne Kosten; ohne Schluessel gelten 25 Anfragen je Minute und Rechneradresse. Es wird nur die WKN uebertragen.
 *
 * Das ist eine zweite Stufe fuer die Papiersuche: Yahoo kennt eine auslaendische WKN meist nicht, wohl aber das Boersenkuerzel oder den
 * Namen, den OpenFIGI dazu nennt. Der Lesecode ({@link #parse(String)}) ist vom Netzzugriff getrennt und wird mit erfundenen Antworten
 * getestet.
 */
public class OpenFigi implements WknAufloeser
{
  /** Name des Dienstes, so steht er in Hinweisen. */
  public final static String NAME = "OpenFIGI";

  private final static String ADRESSE = "https://api.openfigi.com/v3/mapping";
  private final static Pattern WKN = Pattern.compile("[A-Z0-9]{6}");
  private final static int MAX_BYTES = 2 * 1024 * 1024;
  /** So viele verschiedene Boersenkuerzel behaelt die Zuordnung hoechstens. */
  public final static int MAX_ZUORDNUNGEN = 6;

  /**
   * @see hibiscus.depot.kurse.WknAufloeser#getName()
   */
  public String getName()
  {
    return NAME;
  }

  /**
   * @see hibiscus.depot.kurse.WknAufloeser#aufloesen(java.lang.String)
   */
  public List<Zuordnung> aufloesen(String wkn) throws IOException
  {
    String w = wkn == null ? "" : wkn.trim().toUpperCase(java.util.Locale.ROOT);
    if (!WKN.matcher(w).matches())
      throw new IOException("Keine g\u00fcltige WKN: " + wkn);
    String body = "[{\"idType\":\"ID_WERTPAPIER\",\"idValue\":\"" + w + "\"}]";
    return parse(post(body));
  }

  /**
   * Liest die Antwort des Dienstes (eine Liste mit einem Eintrag je Anfrage; hier immer einer). Trefferlisten werden auf Aktien, Fonds und
   * andere Wertpapiere beschraenkt, die eine Bezeichnung oder ein Kuerzel haben; Kuerzel an US-Boersen kommen zuerst, weil sie bei Yahoo ohne
   * Endung stehen. Doppelte Kuerzel erscheinen einmal.
   * @param json die Antwort.
   * @return die Zuordnungen; leer, wenn der Dienst nichts gefunden hat.
   * @throws IOException wenn die Antwort nicht lesbar ist oder der Dienst einen Fehler meldet, der nicht "nichts gefunden" heisst.
   */
  public static List<Zuordnung> parse(String json) throws IOException
  {
    Object root;
    try
    {
      root = Json.parse(json);
    }
    catch (IllegalArgumentException e)
    {
      throw new IOException("Antwort von " + NAME + " nicht lesbar: " + e.getMessage());
    }
    Object eintrag = Json.pfad(root, Integer.valueOf(0));
    List<Zuordnung> result = new ArrayList<Zuordnung>();
    if (eintrag == null)
      return result;
    List<Object> data = Json.liste(Json.pfad(eintrag, "data"));
    if (data == null)
    {
      String fehler = Json.text(Json.pfad(eintrag, "error"));
      if (fehler != null && fehler.toLowerCase(java.util.Locale.ROOT).indexOf("no identifier") < 0)
        throw new IOException(NAME + " meldet: " + Nachricht.text(fehler, 200));
      return result;
    }
    List<Zuordnung> us = new ArrayList<Zuordnung>();
    List<Zuordnung> rest = new ArrayList<Zuordnung>();
    java.util.Set<String> gesehen = new java.util.HashSet<String>();
    String ersterName = null;
    for (Object d : data)
    {
      String ticker = Nachricht.text(Json.text(Json.pfad(d, "ticker")), 40);
      String name = Nachricht.text(Json.text(Json.pfad(d, "name")), 120);
      String boerse = Nachricht.text(Json.text(Json.pfad(d, "exchCode")), 10);
      if (ticker == null && name == null)
        continue;
      if (ersterName == null)
        ersterName = name;
      if (ticker == null || !gesehen.add(ticker.toUpperCase(java.util.Locale.ROOT)))
        continue;
      Zuordnung z = new Zuordnung(ticker, name != null ? name : ersterName, boerse);
      if (boerse != null && boerse.toUpperCase(java.util.Locale.ROOT).startsWith("U"))
        us.add(z);
      else
        rest.add(z);
    }
    result.addAll(us);
    result.addAll(rest);
    if (result.isEmpty() && ersterName != null)
      result.add(new Zuordnung(null, ersterName, null));
    while (result.size() > MAX_ZUORDNUNGEN)
      result.remove(result.size() - 1);
    return result;
  }

  private static String post(String body) throws IOException
  {
    HttpURLConnection c = (HttpURLConnection) new URL(ADRESSE).openConnection();
    try
    {
      c.setConnectTimeout(10000);
      c.setReadTimeout(20000);
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      c.setRequestProperty("Accept", "application/json");
      c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; hibiscus-depot)");
      OutputStream out = c.getOutputStream();
      try
      {
        out.write(body.getBytes(StandardCharsets.UTF_8));
      }
      finally
      {
        out.close();
      }
      int code = c.getResponseCode();
      InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
      String antwort = in == null ? "" : lies(in);
      if (code == 429)
        throw new IOException(NAME + " bremst (ohne Schl\u00fcssel nur 25 Anfragen je Minute). Bitte kurz warten.");
      if (code >= 400)
        throw new IOException(NAME + " antwortet mit Fehler " + code + ".");
      return antwort;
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
