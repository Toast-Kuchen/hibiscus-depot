package hibiscus.depot.io;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import hibiscus.depot.io.AbrechnungLeser.Ergebnis;
import hibiscus.depot.io.TabellenLeser.Tabelle;
import hibiscus.depot.model.Umsatz;

/**
 * Test der Leser fuer xlsx und csv mit erfundenen Daten. Die xlsx wird im Test selbst gebaut,
 * im gleichen Aufbau wie ihn comdirect liefert (gemeinsame Zeichenketten, Zahlen als Zahlen, Datum als Text).
 */
public class AbrechnungLeserTest
{
  private static int fehler = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private static BigDecimal d(String s)
  {
    return new BigDecimal(s);
  }

  private static void teil(ZipOutputStream z, String name, String inhalt) throws Exception
  {
    z.putNextEntry(new ZipEntry(name));
    z.write(inhalt.getBytes("UTF-8"));
    z.closeEntry();
  }

  /** Baut eine kleine xlsx. Zellen mit fuehrendem "#" sind Zahlen, alle anderen gemeinsame Zeichenketten. */
  private static byte[] xlsx(String[][] zeilen) throws Exception
  {
    StringBuilder sst = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
    java.util.List<String> texte = new java.util.ArrayList<String>();
    StringBuilder sheet = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
    for (int r = 0; r < zeilen.length; ++r)
    {
      sheet.append("<row r=\"").append(r + 1).append("\">");
      for (int c = 0; c < zeilen[r].length; ++c)
      {
        String v = zeilen[r][c];
        if (v == null)
          continue; // leere Zelle fehlt, wie bei Excel
        String ref = String.valueOf((char) ('A' + c)) + (r + 1);
        if (v.startsWith("#"))
          sheet.append("<c r=\"").append(ref).append("\"><v>").append(v.substring(1)).append("</v></c>");
        else
        {
          int idx = texte.indexOf(v);
          if (idx < 0)
          {
            texte.add(v);
            idx = texte.size() - 1;
          }
          sheet.append("<c r=\"").append(ref).append("\" t=\"s\"><v>").append(idx).append("</v></c>");
        }
      }
      sheet.append("</row>");
    }
    sheet.append("</sheetData></worksheet>");
    for (String t : texte)
      sst.append("<si><t>").append(t.replace("&", "&amp;")).append("</t></si>");
    sst.append("</sst>");

    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    ZipOutputStream z = new ZipOutputStream(bos);
    teil(z, "[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>");
    teil(z, "xl/workbook.xml", "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
        + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>"
        + "<sheet name=\"Abrechnungsdaten\" r:id=\"rId3\" sheetId=\"1\"/></sheets></workbook>");
    teil(z, "xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
        + "<Relationship Id=\"rId3\" Type=\"x\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
    teil(z, "xl/sharedStrings.xml", sst.toString());
    teil(z, "xl/worksheets/sheet1.xml", sheet.toString());
    z.close();
    return bos.toByteArray();
  }

  private static final String[] KOPF = new String[] {"Abrechnungstag", "Datum Ausf\u00fchrung", "WKN", "ISIN", "Bezeichnung",
      "Gesch\u00e4ftsart", "St\u00fccke/Nom.", "Kurs", "W\u00e4hrung", "Kurswert EUR", "Ordernummer"};

  public static void main(String[] args) throws Exception
  {
    SimpleDateFormat tag = new SimpleDateFormat("yyyy-MM-dd");

    // ---- xlsx mit Sonderfaellen
    String[][] z = new String[][] {
        KOPF,
        {"03.08.2030", "03.08.2030", "AAA111", "XX0000000001", "BEISPIEL ETF A", "Kauf", "#12345.0", "#7.321", "EUR", "#-90380.75", "O1"},
        {"10.08.2030", "10.08.2030", "AAA111", "XX0000000001", "BEISPIEL ETF A", "Verkauf", "#100.0", "#6.2", "EUR", "#620.0", "O2"},
        {"10.08.2030", "10.08.2030", "AAA111", "XX0000000001", "BEISPIEL ETF A", "Verkauf", "#-0.375", "#6.2", "EUR", "#3.5", "O3"},
        {"24.11.2030", "24.11.2030", "BBB222", "XX0000000002", "BEISPIEL ANLEIHE", "Verkauf", "#4000.0", "#2.5", "EUR", "#100.0", "O4"},
        {"01.09.2030", "01.09.2030", "CCC333", "XX0000000003", "BEISPIEL ERTRAG", "Ertragsgutschrift", "#10.0", null, "EUR", "#5.0", "O5"},
        {null, null, null}
    };
    Tabelle t = TabellenLeser.liesXlsx(new ByteArrayInputStream(xlsx(z)));
    pruefe("xlsx: Zeilen gelesen", t.zeilen.size() == 7);
    pruefe("xlsx: nicht deutsch", !t.deutsch);
    pruefe("xlsx: Umlaut in Kopf", t.zeilen.get(0)[5].equals("Gesch\u00e4ftsart"));

    Ergebnis e = AbrechnungLeser.auswerten(t);
    pruefe("4 Umsaetze (Ertrag ignoriert)", e.umsaetze.size() == 4);
    pruefe("Hinweis zu ignorierter Zeile", e.hinweise.size() == 1 && e.hinweise.get(0).contains("Ertragsgutschrift"));
    Umsatz u0 = e.umsaetze.get(0);
    pruefe("Kauf positiv", u0.getAenderung().compareTo(d("12345")) == 0 && "Kauf".equals(u0.getArt()));
    pruefe("Tag", tag.format(u0.getTag()).equals("2030-08-03"));
    pruefe("Kurswert immer positiv", u0.getKurswert().compareTo(d("90380.75")) == 0);
    pruefe("Einheit EUR", "EUR".equals(u0.getKursEinheit()));
    pruefe("Verkauf negativ", e.umsaetze.get(1).getAenderung().compareTo(d("-100")) == 0);
    pruefe("Verkauf mit negativer Stueckzahl bleibt Abgang", e.umsaetze.get(2).getAenderung().compareTo(d("-0.375")) == 0);
    pruefe("Anleihe in Prozent erkannt", "%".equals(e.umsaetze.get(3).getKursEinheit()));
    pruefe("Ordernummer", "O4".equals(e.umsaetze.get(3).getOrdernummer()));
    pruefe("gleiche Daten gleicher Schluessel", e.umsaetze.get(0).schluessel().equals(AbrechnungLeser.auswerten(t).umsaetze.get(0).schluessel()));

    // ---- csv: Windows-1252, Semikolon, deutsche Zahlen, mit Tausenderpunkt
    String csv = "Abrechnungstag;Datum Ausf\u00fchrung;WKN;ISIN;Bezeichnung;Gesch\u00e4ftsart;St\u00fccke/Nom.;Kurs;W\u00e4hrung;Kurswert EUR;Ordernummer\r\n"
        + "03.08.2030;03.08.2030;AAA111;XX0000000001;BEISPIEL ETF A;Kauf;12.345;7,321;EUR;-90.380,75;O1\r\n"
        + "10.08.2030;10.08.2030;AAA111;XX0000000001;BEISPIEL ETF A;Verkauf;28,917;133,5;EUR;3.860,57;O2\r\n";
    Tabelle tc = TabellenLeser.liesCsv(csv.getBytes(Charset.forName("windows-1252")));
    pruefe("csv: deutsch", tc.deutsch);
    pruefe("csv: Umlaut in Kopf (Windows-1252)", tc.zeilen.get(0)[5].equals("Gesch\u00e4ftsart"));
    Ergebnis ec = AbrechnungLeser.auswerten(tc);
    pruefe("csv: 2 Umsaetze", ec.umsaetze.size() == 2);
    pruefe("csv: 12.345 sind zwoelftausenddreihundertfuenfundvierzig", ec.umsaetze.get(0).getAenderung().compareTo(d("12345")) == 0);
    pruefe("csv: 28,917 sind achtundzwanzig komma neun", ec.umsaetze.get(1).getAenderung().compareTo(d("-28.917")) == 0);
    pruefe("csv: Kurs", ec.umsaetze.get(0).getKurs().compareTo(d("7.321")) == 0);

    // csv als UTF-8 mit BOM
    Tabelle tu = TabellenLeser.liesCsv(("\ufeff" + csv).getBytes("UTF-8"));
    pruefe("csv UTF-8 mit BOM", AbrechnungLeser.auswerten(tu).umsaetze.size() == 2);

    // ---- Fehlerfaelle
    boolean fehlerGemeldet = false;
    try
    {
      AbrechnungLeser.auswerten(TabellenLeser.liesCsv("Name;Betrag\r\nA;1,00\r\n".getBytes("UTF-8")));
    }
    catch (java.io.IOException ex)
    {
      fehlerGemeldet = ex.getMessage().contains("keine Abrechnung");
    }
    pruefe("fremde Datei wird abgelehnt", fehlerGemeldet);

    // Spalten in anderer Reihenfolge und ohne Datum Ausfuehrung (dann gilt der Abrechnungstag)
    Tabelle anders = TabellenLeser.liesCsv(("Gesch\u00e4ftsart;ISIN;St\u00fccke/Nom.;Abrechnungstag;Kurs\r\nKauf;XX0000000009;1;02.01.2030;5,5\r\n").getBytes("windows-1252"));
    Ergebnis ea = AbrechnungLeser.auswerten(anders);
    pruefe("andere Reihenfolge", ea.umsaetze.size() == 1 && tag.format(ea.umsaetze.get(0).getTag()).equals("2030-01-02")
        && "EUR".equals(ea.umsaetze.get(0).getWaehrung()));

    // Kaputte Zeile wird gemeldet, nicht still verworfen
    Tabelle kaputt = TabellenLeser.liesCsv(("Datum Ausf\u00fchrung;ISIN;Gesch\u00e4ftsart;St\u00fccke/Nom.\r\nxx;XX0000000001;Kauf;1\r\n").getBytes("windows-1252"));
    Ergebnis ek = AbrechnungLeser.auswerten(kaputt);
    pruefe("kaputte Zeile gemeldet", ek.umsaetze.size() == 0 && ek.hinweise.size() == 1);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in AbrechnungLeserTest");
      System.exit(1);
    }
    System.out.println("AbrechnungLeserTest: alles in Ordnung");
  }
}
