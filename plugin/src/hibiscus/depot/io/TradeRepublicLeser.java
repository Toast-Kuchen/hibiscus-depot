package hibiscus.depot.io;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import hibiscus.depot.model.CsvBuchung;

/**
 * Liest den Transaktions-Export von Trade Republic (csv, Komma als Trenner, Dezimalpunkt, Felder in Anfuehrungszeichen).
 * Die Spalten werden ueber ihre Ueberschriften gefunden; gebraucht werden type, amount und ein Datum (date oder datetime),
 * dazu bei Kaeufen und Verkaeufen shares, price, symbol, name und asset_class sowie transaction_id. Alles andere, vor allem
 * Namen, Kontonummern und Verwendungszwecke von Gegenparteien, wird nicht gelesen und nicht gespeichert.
 *
 * Was bekannt ist (an einer Musterdatei und an der Struktur geprueft): BUY und FREE_RECEIPT erhoehen den Bestand, SELL
 * verringert ihn (SELL ist an der Musterdatei nicht geprueft: sie enthaelt keinen Verkauf); bei DIVIDEND nennt die Spalte
 * shares nur den Bestand am Zahltag. Jede Zeile wirkt mit Betrag, Gebuehr und Steuer (jeweils mit Vorzeichen) auf das Bargeld; das gilt auch
 * fuer Arten, die das Plugin nicht kennt (Ueberweisungen, Zinsen, Dividenden, Kartenzahlungen). Eine unbekannte Art mit
 * Stueckzahl aendert den Bestand nicht und wird gemeldet. Zeilen in einer anderen Waehrung als Euro werden nicht
 * uebernommen und gemeldet; es wird nichts umgerechnet.
 */
public class TradeRepublicLeser
{
  private final static Pattern ISIN = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");
  private final static Pattern ISIN_IM_TEXT = Pattern.compile("\\b([A-Z]{2}[A-Z0-9]{9}[0-9])\\b");

  /**
   * @param file die Datei.
   * @return der Inhalt.
   * @throws IOException wenn die Datei nicht gelesen werden kann oder kein Export von Trade Republic ist.
   */
  public static CsvErgebnis lies(File file) throws IOException
  {
    return lies(CsvLeser.lade(file, "Trade Republic"));
  }

  /**
   * @param data der Inhalt der Datei (UTF-8, sonst Windows-1252).
   * @return der Inhalt.
   * @throws IOException wenn die Daten kein Export von Trade Republic sind.
   */
  public static CsvErgebnis lies(byte[] data) throws IOException
  {
    return lies(CsvLeser.dekodiere(data));
  }

  /**
   * @param text der Inhalt der Datei.
   * @return der Inhalt.
   * @throws IOException wenn der Text kein Export von Trade Republic ist.
   */
  public static CsvErgebnis lies(String text) throws IOException
  {
    int ende = text.indexOf('\n');
    String kopfzeile = ende >= 0 ? text.substring(0, ende) : text;
    char sep = (kopfzeile.indexOf(';') >= 0 && kopfzeile.indexOf(',') < 0) ? ';' : ',';
    List<String[]> zeilen = CsvLeser.teile(text, sep);

    int kopf = -1;
    Map<String, Integer> sp = new HashMap<String, Integer>();
    for (int i = 0; i < zeilen.size() && i < 5; ++i)
    {
      Map<String, Integer> m = spalten(zeilen.get(i));
      if (m.containsKey("type") && m.containsKey("amount") && (m.containsKey("date") || m.containsKey("datetime")))
      {
        kopf = i;
        sp = m;
        break;
      }
    }
    if (kopf < 0)
      throw new IOException("Das ist kein Transaktions-Export von Trade Republic: Die Spalten type, amount und date fehlen in der Kopfzeile.");

    CsvErgebnis erg = new CsvErgebnis();
    Map<String, Integer> fremdeWaehrung = new LinkedHashMap<String, Integer>();
    Map<String, Integer> unbekannt = new LinkedHashMap<String, Integer>();
    Set<String> gesehen = new HashSet<String>();
    int doppelt = 0;
    int ohneBestand = 0;
    for (int i = kopf + 1; i < zeilen.size(); ++i)
    {
      String[] z = zeilen.get(i);
      if (CsvLeser.leer(z))
        continue;
      erg.zeilen++;
      int nr = i + 1;

      String zeit = CsvLeser.feld(z, sp.get("datetime"));
      Date tag = CsvLeser.tag(CsvLeser.feld(z, sp.get("date")), zeit);
      if (tag == null)
      {
        erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Das Datum fehlt oder ist nicht lesbar.");
        continue;
      }
      String art = CsvLeser.feld(z, sp.get("type")).toUpperCase(Locale.ROOT);
      if (art.length() == 0)
      {
        erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Die Art (type) fehlt.");
        continue;
      }
      String waehrung = CsvLeser.feld(z, sp.get("currency")).toUpperCase(Locale.ROOT);
      if (waehrung.length() > 0 && !"EUR".equals(waehrung))
      {
        Integer n = fremdeWaehrung.get(waehrung);
        fremdeWaehrung.put(waehrung, n == null ? 1 : n + 1);
        continue;
      }

      BigDecimal betrag, gebuehr, steuer, anzahl, kurs;
      try
      {
        betrag = CsvLeser.zahl(CsvLeser.feld(z, sp.get("amount")), "amount");
        gebuehr = CsvLeser.zahl(CsvLeser.feld(z, sp.get("fee")), "fee");
        steuer = CsvLeser.zahl(CsvLeser.feld(z, sp.get("tax")), "tax");
        anzahl = CsvLeser.zahl(CsvLeser.feld(z, sp.get("shares")), "shares");
        kurs = CsvLeser.zahl(CsvLeser.feld(z, sp.get("price")), "price");
      }
      catch (NumberFormatException e)
      {
        erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: " + e.getMessage());
        continue;
      }

      CsvBuchung b = new CsvBuchung();
      b.setTag(tag);
      b.setZeit(zeit.length() > 0 ? zeit : new SimpleDateFormat("yyyy-MM-dd").format(tag));
      b.setKategorie(CsvLeser.leer(CsvLeser.feld(z, sp.get("category"))));
      b.setArt(art);
      String klasse = CsvLeser.feld(z, sp.get("asset_class")).toUpperCase(Locale.ROOT);
      b.setKlasse(klasse.length() > 0 ? klasse : null);
      b.setBetrag(betrag);
      b.setGebuehr(gebuehr);
      b.setSteuer(steuer);

      // Bestand
      BigDecimal aenderung = null;
      if (anzahl != null && anzahl.signum() != 0)
      {
        if ("BUY".equals(art) || "FREE_RECEIPT".equals(art))
          aenderung = anzahl.abs();
        else if ("SELL".equals(art))
          aenderung = anzahl.abs().negate();
        else if ("DIVIDEND".equals(art))
        {
          // Bei einer Dividende nennt der Export den Bestand am Zahltag; er aendert sich dadurch nicht.
        }
        else
        {
          Integer n = unbekannt.get(art);
          unbekannt.put(art, n == null ? 1 : n + 1);
        }
      }
      else if ("BUY".equals(art) || "SELL".equals(art) || "FREE_RECEIPT".equals(art))
        ohneBestand++;
      b.setStueck(aenderung);
      if (aenderung != null)
        b.setKurs(kurs);

      // Papier: Name nur bei Zeilen zu einem Papier (bei Ueberweisungen steht im Feld name ein Mensch oder eine Firma).
      String symbol = CsvLeser.feld(z, sp.get("symbol"));
      if (klasse.length() > 0 || aenderung != null)
      {
        b.setName(CsvLeser.leer(CsvLeser.feld(z, sp.get("name"))));
        b.setSymbol(CsvLeser.leer(symbol));
        b.setSchluessel(schluessel(symbol, klasse, CsvLeser.feld(z, sp.get("description"))));
      }

      String id = CsvLeser.feld(z, sp.get("transaction_id"));
      if (id.length() == 0)
        id = b.getZeit() + "|" + art + "|" + symbol + "|" + CsvLeser.feld(z, sp.get("amount")) + "|" + CsvLeser.feld(z, sp.get("shares"));
      b.setTransaktion(id);
      if (!gesehen.add(id))
      {
        doppelt++;
        continue;
      }
      erg.buchungen.add(b);
    }

    if (doppelt > 0)
      erg.hinweise.add(doppelt + " Zeile(n) mit einer Transaktionskennung, die in der Datei schon vorkam, wurden \u00fcbersprungen.");
    for (Map.Entry<String, Integer> e : fremdeWaehrung.entrySet())
      erg.hinweise.add(e.getValue() + " Zeile(n) in " + e.getKey() + " wurden nicht \u00fcbernommen (es wird nichts umgerechnet).");
    for (Map.Entry<String, Integer> e : unbekannt.entrySet())
      erg.hinweise.add(e.getValue() + " Zeile(n) der Art " + e.getKey()
          + " haben eine St\u00fcckzahl, die das Plugin nicht kennt: Der Bestand wurde dadurch nicht ge\u00e4ndert, nur das Bargeld.");
    if (ohneBestand > 0)
      erg.hinweise.add(ohneBestand + " Kauf-, Verkaufs- oder Einlieferungszeile(n) ohne St\u00fcckzahl: Der Bestand wurde dadurch nicht ge\u00e4ndert.");
    return erg;
  }

  /** Schluessel des Papiers: bei Aktien und Fonds die ISIN im Feld symbol, bei Kryptowerten der Code der Bank aus der Beschreibung. */
  private static String schluessel(String symbol, String klasse, String beschreibung)
  {
    if (ISIN.matcher(symbol).matches())
      return symbol;
    if ("CRYPTO".equals(klasse))
    {
      Matcher m = ISIN_IM_TEXT.matcher(beschreibung);
      if (m.find())
        return m.group(1);
    }
    return null;
  }

  private static Map<String, Integer> spalten(String[] kopf)
  {
    Map<String, Integer> m = new HashMap<String, Integer>();
    for (int i = 0; i < kopf.length; ++i)
    {
      String n = kopf[i] != null ? kopf[i].trim().toLowerCase(Locale.ROOT) : "";
      if (n.length() > 0 && !m.containsKey(n))
        m.put(n, i);
    }
    return m;
  }
}
