package hibiscus.depot.io;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Files;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Gemeinsame Bausteine der Leser fuer CSV-Dateien von Banken: Datei einlesen und dekodieren, csv-Text in Zeilen und Felder teilen,
 * Zahlen und Tage lesen. Die Regeln einer Bank (Spalten, Arten von Zeilen) stehen im Leser dieser Bank.
 */
final class CsvLeser
{
  /** Obergrenze fuer die Dateigroesse, als Schutz vor falschen Dateien. */
  private final static long MAX_BYTES = 64L * 1024 * 1024;

  private CsvLeser()
  {
  }

  /**
   * @param file die Datei.
   * @param bank Name der Bank fuer die Fehlermeldung.
   * @return der Inhalt der Datei.
   * @throws IOException wenn die Datei nicht gelesen werden kann oder zu gross ist.
   */
  static byte[] lade(File file, String bank) throws IOException
  {
    if (file.length() > MAX_BYTES)
      throw new IOException("Die Datei ist zu gro\u00df f\u00fcr einen Export von " + bank + ".");
    return Files.readAllBytes(file.toPath());
  }

  /**
   * @param data der Inhalt der Datei (UTF-8, sonst Windows-1252), eine Bytefolge am Anfang (BOM) wird entfernt.
   * @return der Text.
   */
  static String dekodiere(byte[] data)
  {
    String text;
    try
    {
      text = Charset.forName("UTF-8").newDecoder().onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
    }
    catch (CharacterCodingException e)
    {
      text = new String(data, Charset.forName("windows-1252"));
    }
    if (text.length() > 0 && text.charAt(0) == '\ufeff')
      text = text.substring(1);
    return text;
  }

  static String feld(String[] z, Integer i)
  {
    if (i == null || i < 0 || i >= z.length || z[i] == null)
      return "";
    return z[i].trim();
  }

  static String leer(String s)
  {
    return (s == null || s.trim().length() == 0) ? null : s.trim();
  }

  static boolean leer(String[] z)
  {
    for (String s : z)
    {
      if (s != null && s.trim().length() > 0)
        return false;
    }
    return true;
  }

  /**
   * @param s der Text einer Zahl mit Dezimalpunkt.
   * @param spalte Name der Spalte fuer die Fehlermeldung.
   * @return die Zahl oder null, wenn der Text leer ist.
   * @throws NumberFormatException wenn der Text keine Zahl ist.
   */
  static BigDecimal zahl(String s, String spalte)
  {
    if (s == null || s.trim().length() == 0)
      return null;
    try
    {
      return new BigDecimal(s.trim());
    }
    catch (NumberFormatException e)
    {
      throw new NumberFormatException("Die Spalte " + spalte + " enth\u00e4lt keine Zahl.");
    }
  }

  /**
   * @param datum Text, der mit einem Tag der Form JJJJ-MM-TT beginnt, oder leer.
   * @param zeit Ersatz, wenn das Datum leer ist.
   * @return der Tag oder null, wenn keiner lesbar ist.
   */
  static Date tag(String datum, String zeit)
  {
    String s = datum.length() >= 10 ? datum.substring(0, 10) : (zeit.length() >= 10 ? zeit.substring(0, 10) : "");
    if (s.length() == 0)
      return null;
    try
    {
      SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd");
      df.setLenient(false);
      return df.parse(s);
    }
    catch (ParseException e)
    {
      return null;
    }
  }

  /**
   * Teilt csv-Text in Zeilen und Felder. Felder in Anfuehrungszeichen duerfen den Trenner und Zeilenumbrueche enthalten;
   * zwei Anfuehrungszeichen hintereinander stehen fuer eines.
   * @param text der Text.
   * @param sep der Trenner.
   * @return die Zeilen.
   */
  static List<String[]> teile(String text, char sep)
  {
    List<String[]> zeilen = new ArrayList<String[]>();
    List<String> felder = new ArrayList<String>();
    StringBuilder sb = new StringBuilder();
    boolean quote = false;
    boolean fuellt = false;
    for (int i = 0; i < text.length(); ++i)
    {
      char c = text.charAt(i);
      if (quote)
      {
        if (c == '"')
        {
          if (i + 1 < text.length() && text.charAt(i + 1) == '"')
          {
            sb.append('"');
            ++i;
          }
          else
            quote = false;
        }
        else
          sb.append(c);
        continue;
      }
      if (c == '"')
      {
        quote = true;
        fuellt = true;
      }
      else if (c == sep)
      {
        felder.add(sb.toString());
        sb.setLength(0);
        fuellt = true;
      }
      else if (c == '\n' || c == '\r')
      {
        if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n')
          ++i;
        if (fuellt || sb.length() > 0)
        {
          felder.add(sb.toString());
          zeilen.add(felder.toArray(new String[felder.size()]));
        }
        felder = new ArrayList<String>();
        sb.setLength(0);
        fuellt = false;
      }
      else
      {
        sb.append(c);
        fuellt = true;
      }
    }
    if (fuellt || sb.length() > 0)
    {
      felder.add(sb.toString());
      zeilen.add(felder.toArray(new String[felder.size()]));
    }
    return zeilen;
  }
}
