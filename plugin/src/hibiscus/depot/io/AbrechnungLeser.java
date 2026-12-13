package hibiscus.depot.io;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import hibiscus.depot.io.TabellenLeser.Tabelle;
import hibiscus.depot.model.Umsatz;

/**
 * Liest die Abrechnungsdaten von comdirect (Export der Wertpapier-Abrechnungen als xlsx oder csv) in Umsaetze.
 * Die Spalten werden ueber ihre Ueberschriften gefunden, die Reihenfolge ist egal. Gebraucht werden:
 * Datum Ausfuehrung (ersatzweise Abrechnungstag), ISIN oder WKN, Bezeichnung, Geschaeftsart, Stuecke/Nom.,
 * Kurs, Waehrung, Kurswert EUR und Ordernummer. Alles andere wird ignoriert. Es werden nur Kaeufe und
 * Verkaeufe gelesen; andere Geschaeftsarten werden gezaehlt und gemeldet.
 */
public class AbrechnungLeser
{
  /**
   * Das Ergebnis eines Einlesens.
   */
  public static class Ergebnis
  {
    /** Die gelesenen Kaeufe und Verkaeufe in der Reihenfolge der Datei. */
    public final List<Umsatz> umsaetze = new ArrayList<Umsatz>();
    /** Meldungen, z.B. ueber ignorierte Zeilen. */
    public final List<String> hinweise = new ArrayList<String>();
  }

  /**
   * @param file die Datei (xlsx oder csv).
   * @return die Umsaetze.
   * @throws IOException wenn die Datei nicht gelesen werden kann oder keine Abrechnung ist.
   */
  public static Ergebnis lies(File file) throws IOException
  {
    return auswerten(TabellenLeser.lies(file));
  }

  /**
   * @param t die Tabelle.
   * @return die Umsaetze.
   * @throws IOException wenn die Tabelle keine Abrechnung ist.
   */
  public static Ergebnis auswerten(Tabelle t) throws IOException
  {
    int kopf = -1;
    Map<String, Integer> sp = null;
    for (int i = 0; i < t.zeilen.size() && i < 30; ++i)
    {
      Map<String, Integer> m = spalten(t.zeilen.get(i));
      if ((m.containsKey("isin") || m.containsKey("wkn")) && m.containsKey("geschaeftsart") && m.containsKey("stuecke"))
      {
        kopf = i;
        sp = m;
        break;
      }
    }
    if (sp == null)
      throw new IOException("Das ist keine Abrechnung von comdirect: Die Spalten ISIN, Gesch\u00e4ftsart und St\u00fccke fehlen.");

    Integer cDatum = sp.containsKey("datumausfuehrung") ? sp.get("datumausfuehrung") : sp.get("abrechnungstag");
    if (cDatum == null)
      throw new IOException("In der Abrechnung fehlt die Spalte Datum Ausf\u00fchrung.");

    Ergebnis erg = new Ergebnis();
    Map<String, Integer> ignoriert = new HashMap<String, Integer>();
    for (int i = kopf + 1; i < t.zeilen.size(); ++i)
    {
      String[] z = t.zeilen.get(i);
      String artText = feld(z, sp.get("geschaeftsart"));
      if (artText.length() == 0 && feld(z, cDatum).length() == 0)
        continue;

      String a = artText.toLowerCase();
      String art = a.startsWith("verkauf") ? "Verkauf" : (a.startsWith("kauf") ? "Kauf" : null);
      if (art == null)
      {
        Integer n = ignoriert.get(artText);
        ignoriert.put(artText, n == null ? 1 : n + 1);
        continue;
      }

      Date tag = datum(feld(z, cDatum));
      BigDecimal menge = zahl(feld(z, sp.get("stuecke")), t.deutsch);
      if (tag == null || menge == null)
      {
        erg.hinweise.add("Zeile " + (i + 1) + " \u00fcbersprungen: Datum oder St\u00fcckzahl fehlt oder ist nicht lesbar.");
        continue;
      }

      Umsatz u = new Umsatz();
      u.setTag(tag);
      u.setArt(art);
      u.setIsin(leer(feld(z, sp.get("isin"))));
      u.setWkn(leer(feld(z, sp.get("wkn"))));
      u.setName(leer(feld(z, sp.get("bezeichnung"))));
      if (u.getIsin() == null && u.getWkn() == null)
      {
        erg.hinweise.add("Zeile " + (i + 1) + " \u00fcbersprungen: weder ISIN noch WKN.");
        continue;
      }
      BigDecimal betrag = menge.abs();
      u.setAenderung(art.equals("Kauf") ? betrag : betrag.negate());
      u.setKurs(zahl(feld(z, sp.get("kurs")), t.deutsch));
      String w = leer(feld(z, sp.get("waehrung")));
      u.setWaehrung(w != null ? w : "EUR");
      BigDecimal kw = zahl(feld(z, sp.get("kurswert")), t.deutsch);
      u.setKurswert(kw != null ? kw.abs() : null);
      u.setOrdernummer(leer(feld(z, sp.get("ordernummer"))));
      u.setKursEinheit(einheit(u));
      erg.umsaetze.add(u);
    }
    for (Map.Entry<String, Integer> e : ignoriert.entrySet())
      erg.hinweise.add(e.getValue() + " Zeile(n) mit Gesch\u00e4ftsart \"" + e.getKey() + "\" ignoriert (nur Kauf und Verkauf werden gelesen).");
    return erg;
  }

  /**
   * Notiert das Papier in Prozent (Anleihe), steht der Kurswert im Verhaeltnis 1 zu 100 zu Stueck mal Kurs.
   */
  static String einheit(Umsatz u)
  {
    String w = u.getWaehrung() != null ? u.getWaehrung() : "EUR";
    if (u.getKurs() == null || u.getKurswert() == null || u.getKurs().signum() == 0 || u.getAenderung().signum() == 0)
      return w;
    BigDecimal voll = u.getKurs().multiply(u.getAenderung().abs());
    BigDecimal verhaeltnis = u.getKurswert().divide(voll, 6, RoundingMode.HALF_UP);
    if (verhaeltnis.compareTo(new BigDecimal("0.0095")) >= 0 && verhaeltnis.compareTo(new BigDecimal("0.0105")) <= 0)
      return "%";
    return w;
  }

  private static Map<String, Integer> spalten(String[] kopf)
  {
    Map<String, Integer> m = new HashMap<String, Integer>();
    for (int i = 0; i < kopf.length; ++i)
    {
      String n = normal(kopf[i]);
      String key = null;
      if (n.equals("isin"))
        key = "isin";
      else if (n.equals("wkn"))
        key = "wkn";
      else if (n.equals("bezeichnung"))
        key = "bezeichnung";
      else if (n.equals("geschaeftsart"))
        key = "geschaeftsart";
      else if (n.startsWith("stuecke"))
        key = "stuecke";
      else if (n.equals("kurs"))
        key = "kurs";
      else if (n.equals("waehrung"))
        key = "waehrung";
      else if (n.equals("kurswerteur"))
        key = "kurswert";
      else if (n.equals("ordernummer"))
        key = "ordernummer";
      else if (n.equals("datumausfuehrung"))
        key = "datumausfuehrung";
      else if (n.equals("abrechnungstag"))
        key = "abrechnungstag";
      if (key != null && !m.containsKey(key))
        m.put(key, i);
    }
    return m;
  }

  /** Kleinbuchstaben, Umlaute aufgeloest, nur Buchstaben und Ziffern. */
  static String normal(String s)
  {
    StringBuilder sb = new StringBuilder();
    for (char c : s.toLowerCase().toCharArray())
    {
      if (c == '\u00e4')
        sb.append("ae");
      else if (c == '\u00f6')
        sb.append("oe");
      else if (c == '\u00fc')
        sb.append("ue");
      else if (c == '\u00df')
        sb.append("ss");
      else if (Character.isLetterOrDigit(c))
        sb.append(c);
    }
    return sb.toString();
  }

  private static String feld(String[] z, Integer i)
  {
    if (i == null || i < 0 || i >= z.length || z[i] == null)
      return "";
    return z[i].trim();
  }

  private static String leer(String s)
  {
    return (s == null || s.trim().length() == 0) ? null : s.trim();
  }

  /**
   * Wandelt Text in eine Zahl.
   * @param s der Text.
   * @param deutsch true: Punkt ist Tausendertrenner und Komma Dezimalzeichen; false: Punkt ist Dezimalzeichen.
   * @return die Zahl oder null, wenn leer oder nicht lesbar.
   */
  static BigDecimal zahl(String s, boolean deutsch)
  {
    if (s == null)
      return null;
    s = s.trim();
    if (s.length() == 0)
      return null;
    try
    {
      if (deutsch)
        s = s.replace(".", "").replace(',', '.');
      return new BigDecimal(s);
    }
    catch (NumberFormatException e)
    {
      return null;
    }
  }

  /**
   * Liest ein Datum als tt.mm.jjjj, jjjj-mm-tt oder als Seriennummer von Excel.
   * @param s der Text.
   * @return das Datum ohne Uhrzeit oder null.
   */
  static Date datum(String s)
  {
    if (s == null)
      return null;
    s = s.trim();
    if (s.length() == 0)
      return null;
    String[] formate = new String[] {"dd.MM.yyyy", "yyyy-MM-dd"};
    for (String f : formate)
    {
      try
      {
        SimpleDateFormat df = new SimpleDateFormat(f);
        df.setLenient(false);
        String teil = s.length() > 10 ? s.substring(0, 10) : s;
        return df.parse(teil);
      }
      catch (ParseException e)
      {
        // naechstes Format
      }
    }
    try
    {
      double serial = Double.parseDouble(s);
      if (serial > 20000 && serial < 80000)
      {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(1899, Calendar.DECEMBER, 30);
        c.add(Calendar.DAY_OF_MONTH, (int) Math.floor(serial));
        return c.getTime();
      }
    }
    catch (NumberFormatException e)
    {
      // kein Datum
    }
    return null;
  }
}
