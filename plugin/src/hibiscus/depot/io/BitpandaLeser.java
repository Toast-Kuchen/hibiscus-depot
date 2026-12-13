package hibiscus.depot.io;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import hibiscus.depot.model.CsvBuchung;

/**
 * Liest den Bericht "Trades" von Bitpanda (csv, Komma als Trenner, Dezimalpunkt). Der Bericht beginnt mit zwei Kopfzeilen
 * (Eroeffnung des Kontos, Venue), danach folgt die Zeile mit den Spaltennamen; sie steht als Ganzes in Anfuehrungszeichen und
 * wird deshalb nachtraeglich in ihre Spalten geteilt. Die Zeilen haben nicht immer gleich viele Felder (am Ende fehlen manche);
 * fehlende Felder gelten als leer. Die Spalten werden ueber ihre Ueberschriften gefunden. Namen und Kontonummern kommen im Bericht
 * nicht vor; gespeichert wird nur, was fuer Bestand und Guthaben noetig ist.
 *
 * Was bekannt ist (an einer Musterdatei geprueft: deposit, buy, reward, transfer, transfer(stake), alles in Euro):
 * - deposit mit der Anlageklasse Fiat zahlt Guthaben ein; buy kauft einen Krypto-Wert. Der Betrag in Euro (Amount Fiat) enthaelt
 *   die Gebuehr (Einzahlungen und Kaeufe der Musterdatei heben sich damit auf den Cent auf); er ist der Einstandswert des Kaufs.
 * - reward (zum Beispiel Staking-Ertraege) mehrt den Bestand ohne Geldfluss; der Einstandswert ist der Euro-Wert beim Zufluss.
 *   Der Kurs der Zeile ist aus einem auf Cent gerundeten Betrag gerechnet und wird deshalb nicht als Kurs verwendet.
 * - transfer und transfer(stake) sind Umbuchungen zwischen Konto und Staking, in Summe null; sie aendern den Bestand nicht.
 * - sell (Verkauf) und withdrawal (Auszahlung von Euro) sind nach dem Muster der Kaeufe und Einzahlungen gerechnet, aber an der
 *   Musterdatei nicht geprueft (sie enthaelt keine).
 * Andere Arten (zum Beispiel Ein- und Auszahlung von Krypto-Werten) werden nicht gewertet und gemeldet. Zeilen in einer anderen
 * Waehrung als Euro werden nicht uebernommen und gemeldet; es wird nichts umgerechnet.
 */
public class BitpandaLeser
{
  /** Bekannte Kuerzel mit ihrem Namen; fuer alle anderen gilt das Kuerzel als Name. */
  private final static Map<String, String> NAMEN = new HashMap<String, String>();

  static
  {
    NAMEN.put("BTC", "Bitcoin");
    NAMEN.put("ETH", "Ethereum");
    NAMEN.put("SOL", "Solana");
    NAMEN.put("ADA", "Cardano");
    NAMEN.put("DOT", "Polkadot");
    NAMEN.put("LTC", "Litecoin");
    NAMEN.put("DOGE", "Dogecoin");
    NAMEN.put("LINK", "Chainlink");
    NAMEN.put("AVAX", "Avalanche");
  }

  /**
   * @param file die Datei.
   * @return der Inhalt.
   * @throws IOException wenn die Datei nicht gelesen werden kann oder kein Bericht von Bitpanda ist.
   */
  public static CsvErgebnis lies(File file) throws IOException
  {
    return lies(CsvLeser.lade(file, "Bitpanda"));
  }

  /**
   * @param data der Inhalt der Datei (UTF-8, sonst Windows-1252).
   * @return der Inhalt.
   * @throws IOException wenn die Daten kein Bericht von Bitpanda sind.
   */
  public static CsvErgebnis lies(byte[] data) throws IOException
  {
    return lies(CsvLeser.dekodiere(data));
  }

  /**
   * @param text der Inhalt der Datei.
   * @return der Inhalt.
   * @throws IOException wenn der Text kein Bericht von Bitpanda ist.
   */
  public static CsvErgebnis lies(String text) throws IOException
  {
    List<String[]> zeilen = CsvLeser.teile(text, ',');
    for (int i = 0; i < zeilen.size(); ++i)
      zeilen.set(i, entpacke(zeilen.get(i)));

    int kopf = -1;
    Map<String, Integer> sp = new HashMap<String, Integer>();
    for (int i = 0; i < zeilen.size() && i < 10; ++i)
    {
      Map<String, Integer> m = spalten(zeilen.get(i));
      if (m.containsKey("transaction type") && m.containsKey("timestamp") && m.containsKey("amount fiat") && m.containsKey("amount asset")
          && m.containsKey("asset"))
      {
        kopf = i;
        sp = m;
        break;
      }
    }
    if (kopf < 0)
      throw new IOException("Das ist kein Bericht \"Trades\" von Bitpanda: Die Spalten Timestamp, Transaction Type, Amount Fiat, Amount Asset und Asset fehlen in der Kopfzeile.");

    CsvErgebnis erg = new CsvErgebnis();
    Map<String, Integer> fremdeWaehrung = new LinkedHashMap<String, Integer>();
    Map<String, Integer> unbekannt = new LinkedHashMap<String, Integer>();
    Map<String, BigDecimal> umbuchungEin = new LinkedHashMap<String, BigDecimal>();
    Map<String, BigDecimal> umbuchungAus = new LinkedHashMap<String, BigDecimal>();
    Set<String> gesehen = new HashSet<String>();
    int doppelt = 0;
    int umbuchungen = 0;
    for (int i = kopf + 1; i < zeilen.size(); ++i)
    {
      String[] z = zeilen.get(i);
      if (CsvLeser.leer(z))
        continue;
      erg.zeilen++;
      int nr = i + 1;

      String zeit = CsvLeser.feld(z, sp.get("timestamp"));
      Date tag = CsvLeser.tag(zeit, "");
      if (tag == null)
      {
        erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Das Datum fehlt oder ist nicht lesbar.");
        continue;
      }
      String art = CsvLeser.feld(z, sp.get("transaction type")).toLowerCase(Locale.ROOT);
      if (art.length() == 0 || "-".equals(art))
      {
        erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Die Art (Transaction Type) fehlt.");
        continue;
      }
      String waehrung = CsvLeser.feld(z, sp.get("fiat")).toUpperCase(Locale.ROOT);
      if (waehrung.length() > 0 && !"-".equals(waehrung) && !"EUR".equals(waehrung))
      {
        zaehle(fremdeWaehrung, waehrung);
        continue;
      }

      BigDecimal fiat, menge, kurs;
      try
      {
        fiat = zahl(CsvLeser.feld(z, sp.get("amount fiat")), "Amount Fiat");
        menge = zahl(CsvLeser.feld(z, sp.get("amount asset")), "Amount Asset");
        String kw = CsvLeser.feld(z, sp.get("asset market price currency")).toUpperCase(Locale.ROOT);
        kurs = "EUR".equals(kw) ? zahl(CsvLeser.feld(z, sp.get("asset market price")), "Asset market price") : null;
      }
      catch (NumberFormatException e)
      {
        erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: " + e.getMessage());
        continue;
      }
      String klasse = CsvLeser.feld(z, sp.get("asset class"));
      boolean istFiat = "fiat".equalsIgnoreCase(klasse);
      String asset = CsvLeser.feld(z, sp.get("asset")).toUpperCase(Locale.ROOT);
      String richtung = CsvLeser.feld(z, sp.get("in/out")).toLowerCase(Locale.ROOT);

      CsvBuchung b = new CsvBuchung();
      b.setTag(tag);
      b.setZeit(zeit.length() >= 19 ? zeit.substring(0, 19) : zeit);
      b.setKategorie(null);

      if (art.startsWith("transfer") && !istFiat)
      {
        // Umbuchung zwischen Konto und Staking: kein Zu- oder Abgang. Nur gezaehlt und auf Gleichstand geprueft.
        ++umbuchungen;
        if (menge != null && asset.length() > 0)
        {
          Map<String, BigDecimal> m = "incoming".equals(richtung) ? umbuchungEin : umbuchungAus;
          BigDecimal alt = m.get(asset);
          m.put(asset, (alt == null ? BigDecimal.ZERO : alt).add(menge.abs()));
        }
        continue;
      }

      if (istFiat && "deposit".equals(art))
      {
        if (fiat == null)
        {
          erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Der Betrag (Amount Fiat) fehlt.");
          continue;
        }
        b.setArt("DEPOSIT");
        b.setBetrag(fiat.abs());
      }
      else if (istFiat && "withdrawal".equals(art))
      {
        if (fiat == null)
        {
          erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Der Betrag (Amount Fiat) fehlt.");
          continue;
        }
        b.setArt("WITHDRAWAL");
        b.setBetrag(fiat.abs().negate());
      }
      else if (!istFiat && ("buy".equals(art) || "sell".equals(art) || "reward".equals(art)))
      {
        if (menge == null || menge.signum() == 0 || asset.length() == 0 || "-".equals(asset))
        {
          erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Die Menge oder das K\u00fcrzel (Amount Asset, Asset) fehlt.");
          continue;
        }
        if (!"reward".equals(art) && fiat == null)
        {
          erg.hinweise.add("Zeile " + nr + " \u00fcbersprungen: Der Betrag (Amount Fiat) fehlt.");
          continue;
        }
        b.setArt(art.toUpperCase(Locale.ROOT));
        b.setKlasse(klasse(klasse));
        b.setSymbol(asset);
        b.setName(NAMEN.containsKey(asset) ? NAMEN.get(asset) : asset);
        if ("sell".equals(art))
        {
          b.setStueck(menge.abs().negate());
          b.setBetrag(fiat.abs());
        }
        else
        {
          b.setStueck(menge.abs());
          if ("buy".equals(art))
            b.setBetrag(fiat.abs().negate());
        }
        if ("reward".equals(art))
        {
          // Wert beim Zufluss; der Kurs der Zeile ist aus einem gerundeten Cent-Betrag gerechnet und taugt nicht als Kurs.
          if (fiat != null)
            b.setEinstand(fiat.abs());
        }
        else
        {
          if (kurs == null && fiat.signum() != 0)
            kurs = fiat.abs().divide(menge.abs(), 8, RoundingMode.HALF_UP);
          b.setKurs(kurs);
        }
      }
      else
      {
        zaehle(unbekannt, art + (istFiat ? " (Euro)" : ""));
        continue;
      }

      String id = CsvLeser.feld(z, sp.get("transaction id"));
      if (id.length() == 0 || "-".equals(id))
        id = b.getZeit() + "|" + art + "|" + asset + "|" + CsvLeser.feld(z, sp.get("amount fiat")) + "|" + CsvLeser.feld(z, sp.get("amount asset"));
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
      erg.hinweise.add(e.getValue() + " Zeile(n) der Art " + e.getKey() + " kennt das Plugin nicht; sie wurden nicht gewertet.");
    if (umbuchungen > 0)
      erg.hinweise.add(umbuchungen + " Umbuchung(en) (transfer, Staking) \u00e4ndern den Bestand nicht und wurden nicht gewertet.");
    Set<String> alle = new java.util.TreeSet<String>(umbuchungEin.keySet());
    alle.addAll(umbuchungAus.keySet());
    for (String a : alle)
    {
      BigDecimal ein = umbuchungEin.containsKey(a) ? umbuchungEin.get(a) : BigDecimal.ZERO;
      BigDecimal aus = umbuchungAus.containsKey(a) ? umbuchungAus.get(a) : BigDecimal.ZERO;
      if (ein.compareTo(aus) != 0)
        erg.hinweise.add("Die Umbuchungen bei " + a + " gehen nicht auf (hinein " + ein.stripTrailingZeros().toPlainString() + ", heraus "
            + aus.stripTrailingZeros().toPlainString() + "). Der Bestand wurde dadurch nicht ge\u00e4ndert; fehlt eine Ein- oder Auszahlung von Krypto-Werten, stimmt er nicht.");
    }
    return erg;
  }

  /** Die Anlageklasse des Berichts als Kennung: Cryptocurrency wird CRYPTO, sonst der Text in Grossbuchstaben. */
  private static String klasse(String klasse)
  {
    String k = klasse == null ? "" : klasse.trim().toUpperCase(Locale.ROOT);
    if (k.startsWith("CRYPTO"))
      return "CRYPTO";
    return k.length() > 0 && !"-".equals(k) ? k : null;
  }

  /**
   * Eine Zeile, die als ein einziges Feld mit vielen Kommas gelesen wurde (der Bericht setzt die Kopfzeile als Ganzes in
   * Anfuehrungszeichen), wird in ihre Felder geteilt.
   */
  private static String[] entpacke(String[] z)
  {
    if (z.length == 1 && z[0] != null)
    {
      int kommas = 0;
      for (int i = 0; i < z[0].length(); ++i)
      {
        if (z[0].charAt(i) == ',')
          ++kommas;
      }
      if (kommas >= 5)
      {
        List<String[]> neu = CsvLeser.teile(z[0], ',');
        if (neu.size() == 1)
          return neu.get(0);
      }
    }
    return z;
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

  /** Eine Zahl; "-" heisst, dass der Bericht keinen Wert hat. */
  private static BigDecimal zahl(String s, String spalte)
  {
    if (s == null || "-".equals(s.trim()))
      return null;
    return CsvLeser.zahl(s, spalte);
  }

  private static void zaehle(Map<String, Integer> m, String schluessel)
  {
    Integer n = m.get(schluessel);
    m.put(schluessel, n == null ? 1 : n + 1);
  }
}
