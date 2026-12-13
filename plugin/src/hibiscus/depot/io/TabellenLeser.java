package hibiscus.depot.io;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;

/**
 * Liest eine Tabelle aus einer xlsx- oder csv-Datei, ohne Zusatzbibliothek. Alle Zellen werden als Text
 * geliefert. Bei xlsx stehen Zahlen so, wie die Datei sie speichert (Punkt als Dezimalzeichen); bei csv gilt
 * das deutsche Zahlenformat (Komma als Dezimalzeichen, Punkt als Tausendertrenner), siehe {@link Tabelle#deutsch}.
 */
public class TabellenLeser
{
  /** Obergrenze fuer entpackte Teile einer xlsx-Datei, als Schutz vor boesartig gepackten Dateien. */
  private final static int MAX_BYTES = 64 * 1024 * 1024;

  /**
   * Ergebnis: die Zeilen und die Angabe, wie Zahlen geschrieben sind.
   */
  public static class Tabelle
  {
    /** Die Zeilen, jede als Feld von Zellen; leere Zellen sind "". */
    public final List<String[]> zeilen = new ArrayList<String[]>();
    /** true, wenn Zahlen im deutschen Format stehen (csv), false bei Punkt als Dezimalzeichen (xlsx). */
    public boolean deutsch;
  }

  /**
   * Liest eine Datei und erkennt das Format am Inhalt (xlsx ist ein ZIP-Archiv).
   * @param file die Datei.
   * @return die Tabelle.
   * @throws IOException
   */
  public static Tabelle lies(File file) throws IOException
  {
    byte[] data = Files.readAllBytes(file.toPath());
    if (data.length > 4 && data[0] == 'P' && data[1] == 'K')
      return liesXlsx(new ByteArrayInputStream(data));
    return liesCsv(data);
  }

  /**
   * Liest eine csv-Datei. Der Zeichensatz wird erkannt: gueltiges UTF-8, sonst Windows-1252.
   * Trenner ist das Semikolon (Ausnahme: Tabulator, wenn kein Semikolon vorkommt).
   * @param data der Inhalt der Datei.
   * @return die Tabelle.
   */
  public static Tabelle liesCsv(byte[] data)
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

    char sep = (text.indexOf(';') >= 0 || text.indexOf('\t') < 0) ? ';' : '\t';
    Tabelle t = new Tabelle();
    t.deutsch = true;
    for (String line : text.split("\r\n|\n|\r"))
    {
      if (line.trim().length() == 0)
        continue;
      t.zeilen.add(teile(line, sep));
    }
    return t;
  }

  /**
   * Teilt eine Zeile am Trenner. Felder in Anfuehrungszeichen duerfen den Trenner enthalten.
   */
  static String[] teile(String line, char sep)
  {
    List<String> felder = new ArrayList<String>();
    StringBuilder sb = new StringBuilder();
    boolean quote = false;
    for (int i = 0; i < line.length(); ++i)
    {
      char c = line.charAt(i);
      if (c == '"')
      {
        if (quote && i + 1 < line.length() && line.charAt(i + 1) == '"')
        {
          sb.append('"');
          ++i;
        }
        else
          quote = !quote;
      }
      else if (c == sep && !quote)
      {
        felder.add(sb.toString().trim());
        sb.setLength(0);
      }
      else
        sb.append(c);
    }
    felder.add(sb.toString().trim());
    return felder.toArray(new String[0]);
  }

  /**
   * Liest das erste Blatt einer xlsx-Datei.
   * @param in der Inhalt der Datei.
   * @return die Tabelle.
   * @throws IOException
   */
  public static Tabelle liesXlsx(InputStream in) throws IOException
  {
    Map<String, byte[]> teile = new HashMap<String, byte[]>();
    ZipInputStream zip = new ZipInputStream(in);
    try
    {
      ZipEntry e;
      int gesamt = 0;
      while ((e = zip.getNextEntry()) != null)
      {
        String name = e.getName();
        if (!(name.equals("xl/workbook.xml") || name.equals("xl/_rels/workbook.xml.rels") || name.equals("xl/sharedStrings.xml")
            || name.startsWith("xl/worksheets/")))
          continue;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = zip.read(buf)) > 0)
        {
          gesamt += n;
          if (gesamt > MAX_BYTES)
            throw new IOException("Die Datei ist zu gross.");
          bos.write(buf, 0, n);
        }
        teile.put(name, bos.toByteArray());
      }
    }
    finally
    {
      zip.close();
    }

    String sheet = ersteTabelle(teile);
    byte[] sheetData = teile.get(sheet);
    if (sheetData == null)
      throw new IOException("Kein Tabellenblatt in der Datei gefunden.");

    List<String> shared = new ArrayList<String>();
    if (teile.get("xl/sharedStrings.xml") != null)
      shared = sharedStrings(teile.get("xl/sharedStrings.xml"));

    Tabelle t = new Tabelle();
    t.deutsch = false;
    try
    {
      XMLStreamReader r = reader(sheetData);
      List<String> row = null;
      String typ = null;
      int col = -1;
      StringBuilder wert = null;
      boolean inV = false, inT = false;
      while (r.hasNext())
      {
        int ev = r.next();
        if (ev == XMLStreamConstants.START_ELEMENT)
        {
          String n = r.getLocalName();
          if (n.equals("row"))
            row = new ArrayList<String>();
          else if (n.equals("c") && row != null)
          {
            typ = r.getAttributeValue(null, "t");
            col = spalte(r.getAttributeValue(null, "r"), row.size());
            while (row.size() < col)
              row.add("");
            wert = new StringBuilder();
          }
          else if (n.equals("v"))
            inV = true;
          else if (n.equals("t") && typ != null && typ.equals("inlineStr"))
            inT = true;
        }
        else if (ev == XMLStreamConstants.CHARACTERS)
        {
          if ((inV || inT) && wert != null)
            wert.append(r.getText());
        }
        else if (ev == XMLStreamConstants.END_ELEMENT)
        {
          String n = r.getLocalName();
          if (n.equals("v"))
            inV = false;
          else if (n.equals("t"))
            inT = false;
          else if (n.equals("c") && row != null && wert != null)
          {
            String s = wert.toString();
            if ("s".equals(typ))
            {
              int idx = Integer.parseInt(s.trim());
              s = (idx >= 0 && idx < shared.size()) ? shared.get(idx) : "";
            }
            row.add(s.trim());
            wert = null;
          }
          else if (n.equals("row") && row != null)
          {
            t.zeilen.add(row.toArray(new String[0]));
            row = null;
          }
        }
      }
      r.close();
    }
    catch (javax.xml.stream.XMLStreamException e)
    {
      throw new IOException("Die Tabelle konnte nicht gelesen werden: " + e.getMessage());
    }
    return t;
  }

  private static XMLStreamReader reader(byte[] data) throws javax.xml.stream.XMLStreamException
  {
    XMLInputFactory f = XMLInputFactory.newInstance();
    f.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
    f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
    return f.createXMLStreamReader(new ByteArrayInputStream(data));
  }

  /**
   * Findet das erste Blatt: Reihenfolge in workbook.xml, Ziel ueber die Beziehungen; sonst sheet1.xml.
   */
  private static String ersteTabelle(Map<String, byte[]> teile) throws IOException
  {
    try
    {
      byte[] wb = teile.get("xl/workbook.xml");
      byte[] rels = teile.get("xl/_rels/workbook.xml.rels");
      if (wb != null && rels != null)
      {
        String rid = null;
        XMLStreamReader r = reader(wb);
        while (r.hasNext())
        {
          if (r.next() == XMLStreamConstants.START_ELEMENT && r.getLocalName().equals("sheet"))
          {
            for (int i = 0; i < r.getAttributeCount(); ++i)
            {
              if (r.getAttributeLocalName(i).equals("id"))
                rid = r.getAttributeValue(i);
            }
            break;
          }
        }
        r.close();
        if (rid != null)
        {
          r = reader(rels);
          while (r.hasNext())
          {
            if (r.next() == XMLStreamConstants.START_ELEMENT && r.getLocalName().equals("Relationship")
                && rid.equals(r.getAttributeValue(null, "Id")))
            {
              String target = r.getAttributeValue(null, "Target");
              r.close();
              if (target != null)
              {
                target = target.startsWith("/") ? target.substring(1) : "xl/" + target;
                if (teile.containsKey(target))
                  return target;
              }
              break;
            }
          }
        }
      }
    }
    catch (javax.xml.stream.XMLStreamException e)
    {
      // Weiter mit dem Standardnamen.
    }
    return "xl/worksheets/sheet1.xml";
  }

  private static List<String> sharedStrings(byte[] data) throws IOException
  {
    List<String> list = new ArrayList<String>();
    try
    {
      XMLStreamReader r = reader(data);
      StringBuilder sb = null;
      boolean inT = false;
      while (r.hasNext())
      {
        int ev = r.next();
        if (ev == XMLStreamConstants.START_ELEMENT)
        {
          if (r.getLocalName().equals("si"))
            sb = new StringBuilder();
          else if (r.getLocalName().equals("t"))
            inT = true;
        }
        else if (ev == XMLStreamConstants.CHARACTERS && inT && sb != null)
          sb.append(r.getText());
        else if (ev == XMLStreamConstants.END_ELEMENT)
        {
          if (r.getLocalName().equals("t"))
            inT = false;
          else if (r.getLocalName().equals("si") && sb != null)
          {
            list.add(sb.toString());
            sb = null;
          }
        }
      }
      r.close();
    }
    catch (javax.xml.stream.XMLStreamException e)
    {
      throw new IOException("Die Tabelle konnte nicht gelesen werden: " + e.getMessage());
    }
    return list;
  }

  /**
   * "C5" ergibt die Spaltennummer 2 (ab 0). Fehlt die Angabe, gilt die naechste freie Spalte.
   */
  private static int spalte(String ref, int naechste)
  {
    if (ref == null)
      return naechste;
    int n = 0;
    boolean any = false;
    for (int i = 0; i < ref.length(); ++i)
    {
      char c = ref.charAt(i);
      if (c >= 'A' && c <= 'Z')
      {
        n = n * 26 + (c - 'A' + 1);
        any = true;
      }
      else
        break;
    }
    return any ? n - 1 : naechste;
  }
}
