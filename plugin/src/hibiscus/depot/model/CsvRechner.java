package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Rechnet aus den Zeilen des CSV-Exports einer Bank (Trade Republic, Bitpanda) Bestand und Bargeld und bewertet sie: je Tag mit
 * einer Zeile ein Stand (Summe aus Papieren und Bargeld) mit seinen Positionen (Papiere und Bargeld), damit sich der Verlauf je Papier
 * und je Anlageklasse aufteilen laesst.
 *
 * Regeln:
 * - Bestand und Bargeld sind die Summe aller bekannten Zeilen bis zum Tag. Beginnt der Export nicht mit der
 *   Kontoeroeffnung, fehlt, was davor war; dann wird das Bargeld oder ein Bestand negativ, und das wird gemeldet.
 * - Bargeld: Betrag plus Gebuehr plus Steuer jeder Zeile (mit Vorzeichen). Es steht als eigene Zeile (Name siehe {@link CsvQuelle#getBargeldName()}).
 * - Schluessel eines Papiers: bei Aktien und Fonds die ISIN, bei Kryptowerten das Kuerzel (zum Beispiel AAA), damit dieselbe Muenze
 *   in mehreren Depots (Trade Republic, Bitpanda) in der Uebersicht ueber alle Depots als ein Papier zusammenlaeuft.
 * - Kurs eines Papiers an einem Tag: der juengere von (a) dem letzten Kurs aus einer Zeile des Exports (Kauf, Verkauf, Einlieferung)
 *   bis zu diesem Tag und (b) dem letzten gespeicherten Kurs (zum Beispiel von Yahoo oder von Hand) bis zu diesem Tag; bei
 *   gleichem Tag gilt der gespeicherte. Die Herkunft und das Datum stehen in der Spalte Kursart. Nichts wird geschaetzt.
 * - Ein frueherer Tag, an dem ein Papier im Bestand keinen Kurs hat oder ein Bestand negativ waere, wird nicht gespeichert.
 * - Anlageklasse: die Klasse der Bank (asset_class, Asset class); das Bargeld ist Bargeld. Bei Kryptowerten steht das Kuerzel hinter dem
 *   Namen, zum Beispiel "Bitcoin (BTC)".
 * - Einstandskurs: Einstandswert (Betrag plus Gebuehr der Kaeufe; bei Zeilen mit eigenem Einstandswert, zum Beispiel Belohnungen, dieser
 *   Wert; sonst bei Einlieferungen Menge mal Kurs) durch Bestand, gleitender Durchschnitt; bei einem Verkauf sinkt der Einstandswert im
 *   Verhaeltnis. Nur in Euro.
 * - Der neueste Stand gilt am heutigen Tag, auch wenn dann nichts gebucht wurde: er bewertet den Bestand mit den neuesten Kursen.
 */
public class CsvRechner
{
  /** Quelle der Staende aus dem Export. */
  public final static String QUELLE = Depot.QUELLE_CSV;
  private final static BigDecimal NULL = new BigDecimal("0.0000005");
  private final static BigDecimal CENT = new BigDecimal("0.005");
  private final static int MAX_SCHLUESSEL = 12;

  private final static String TAG = "yyyy-MM-dd";

  private static class Stand
  {
    BigDecimal menge = BigDecimal.ZERO;
    BigDecimal kosten = BigDecimal.ZERO;
    String name;
    BigDecimal preis;
    String preisTag;
    /** Klasse laut Export der Bank (zum Beispiel STOCK, CRYPTO) oder null. */
    String klasse;
    /** Kuerzel eines Kryptowerts (zum Beispiel BTC) oder null. */
    String kuerzel;
  }

  private static class Preis
  {
    BigDecimal kurs;
    String tag;
    String art;
  }

  private CsvRechner()
  {
  }

  /**
   * Ordnet jedem Papier seinen Schluessel zu: bei Kryptowerten das Kuerzel in Grossbuchstaben (so laufen dieselben Muenzen aus
   * verschiedenen Depots zusammen; nur wenn eine Zeile kein Kuerzel nennt, gilt der Code der Bank), sonst die ISIN, sonst das Kuerzel.
   * @param alle alle Zeilen.
   * @return Schluessel je Zeile (nur fuer Zeilen mit Bestandsaenderung, sonst fehlt der Eintrag).
   */
  private static Map<CsvBuchung, String> schluessel(List<CsvBuchung> alle)
  {
    Map<CsvBuchung, String> m = new java.util.IdentityHashMap<CsvBuchung, String>();
    for (CsvBuchung b : alle)
    {
      if (b.getStueck() == null)
        continue;
      String k = papierSchluessel(b);
      if (k != null && k.length() > 0)
        m.put(b, k);
    }
    return m;
  }

  /**
   * Der Schluessel des Papiers, auf das sich eine Zeile bezieht: bei Kryptowerten das Kuerzel in Grossbuchstaben, sonst die ISIN, sonst das Kuerzel.
   * @param b die Zeile.
   * @return der Schluessel oder null.
   */
  public static String papierSchluessel(CsvBuchung b)
  {
    if ("CRYPTO".equals(b.getKlasse()) && b.getSymbol() != null)
      return b.getSymbol().trim().toUpperCase(java.util.Locale.ROOT);
    return b.getSchluessel() != null ? b.getSchluessel() : b.getSymbol();
  }

  /**
   * Die Klasse, die der Export der Bank einem Papier gibt.
   * @param b die Zeile.
   * @return die Klasse oder null, wenn die Zeile keine nennt oder nicht bekannt ist.
   */
  public static Anlageklasse klasseVon(CsvBuchung b)
  {
    return Anlageklasse.ausQuelle(b.getKlasse(), null);
  }

  /** Der Name mit dem Kuerzel dahinter, wenn der Name es noch nicht nennt: "Bitcoin" und BTC ergeben "Bitcoin (BTC)". */
  private static String mitKuerzel(String name, String kuerzel)
  {
    if (name == null || kuerzel == null || kuerzel.length() == 0)
      return name;
    String n = name.trim();
    if (n.equalsIgnoreCase(kuerzel) || n.toUpperCase(java.util.Locale.ROOT).endsWith("(" + kuerzel.toUpperCase(java.util.Locale.ROOT) + ")"))
      return n;
    return n + " (" + kuerzel + ")";
  }

  /**
   * Die Kryptowerte der Zeilen mit ihrem Kuerzel, damit ein Kursabruf das Symbol "KUERZEL-EUR" nehmen kann.
   * @param alle alle Zeilen.
   * @return Schluessel des Papiers (wie in den Positionen) je Kuerzel.
   */
  public static Map<String, String> kryptoKuerzel(List<CsvBuchung> alle)
  {
    Map<CsvBuchung, String> schluessel = schluessel(alle);
    Map<String, String> result = new LinkedHashMap<String, String>();
    for (CsvBuchung b : alle)
    {
      String k = schluessel.get(b);
      if (k != null && "CRYPTO".equals(b.getKlasse()) && b.getSymbol() != null && k.length() <= MAX_SCHLUESSEL)
        result.put(k, b.getSymbol());
    }
    return result;
  }

  /**
   * Berechnet die Staende.
   * @param quelle die Bank, aus deren Export die Zeilen stammen.
   * @param buchungen alle bekannten Zeilen des Depots.
   * @param kurse die gespeicherten Kurse, Schluessel siehe {@link Rueckrechnung#kursSchluessel(String, Date)}; darf null sein.
   * @param heute der Tag des neuesten Standes (mindestens der Tag der letzten Zeile).
   * @return die Tage aufsteigend; leer, wenn es keine Zeilen gibt. Hinweise stehen im Bericht.
   */
  public static FlexBericht berechne(CsvQuelle quelle, List<CsvBuchung> buchungen, Map<String, Kurs> kurse, Date heute)
  {
    FlexBericht bericht = new FlexBericht();
    if (buchungen == null || buchungen.size() == 0)
      return bericht;
    SimpleDateFormat tagFormat = new SimpleDateFormat(TAG);
    SimpleDateFormat anzeige = new SimpleDateFormat("dd.MM.yyyy");

    List<CsvBuchung> alle = new ArrayList<CsvBuchung>(buchungen);
    Collections.sort(alle, new Comparator<CsvBuchung>()
    {
      public int compare(CsvBuchung a, CsvBuchung b)
      {
        int c = tagFormat(a).compareTo(tagFormat(b));
        if (c != 0)
          return c;
        c = String.valueOf(a.getZeit()).compareTo(String.valueOf(b.getZeit()));
        return c != 0 ? c : String.valueOf(a.getTransaktion()).compareTo(String.valueOf(b.getTransaktion()));
      }
    });
    Map<CsvBuchung, String> schluessel = schluessel(alle);

    // Gespeicherte Kurse je Papier nach Tag
    Map<String, TreeMap<String, Kurs>> gespeichert = new HashMap<String, TreeMap<String, Kurs>>();
    if (kurse != null)
    {
      for (Kurs k : kurse.values())
      {
        if (k.getIsin() == null || k.getTag() == null || k.getKurs() == null || k.getKurs().signum() <= 0)
          continue;
        if (k.getEinheit() != null && !"EUR".equals(k.getEinheit()))
          continue;
        TreeMap<String, Kurs> m = gespeichert.get(k.getIsin());
        if (m == null)
        {
          m = new TreeMap<String, Kurs>();
          gespeichert.put(k.getIsin(), m);
        }
        m.put(tagFormat.format(k.getTag()), k);
      }
    }

    TreeSet<String> tage = new TreeSet<String>();
    for (CsvBuchung b : alle)
      tage.add(tagFormat(b));
    String letzteZeile = tage.last();
    String neuester = letzteZeile;
    if (heute != null && tagFormat.format(heute).compareTo(neuester) > 0)
      neuester = tagFormat.format(heute);
    tage.add(neuester);

    Map<String, Stand> bestand = new LinkedHashMap<String, Stand>();
    BigDecimal bargeld = BigDecimal.ZERO;
    int zeiger = 0;
    int ohneKurs = 0;
    int negativ = 0;
    java.util.Set<String> ohneSchluessel = new java.util.TreeSet<String>();
    java.util.Set<String> zuLang = new java.util.TreeSet<String>();

    for (String tag : tage)
    {
      while (zeiger < alle.size() && tagFormat(alle.get(zeiger)).equals(tag))
      {
        CsvBuchung b = alle.get(zeiger++);
        bargeld = bargeld.add(b.geldwirkung());
        if (b.getStueck() == null)
          continue;
        String k = schluessel.get(b);
        if (k == null)
        {
          ohneSchluessel.add(b.getName() != null ? b.getName() : String.valueOf(b.getArt()));
          continue;
        }
        if (k.length() > MAX_SCHLUESSEL)
        {
          zuLang.add(k);
          continue;
        }
        Stand s = bestand.get(k);
        if (s == null)
        {
          s = new Stand();
          bestand.put(k, s);
        }
        if (b.getName() != null)
          s.name = b.getName();
        if (b.getKlasse() != null)
          s.klasse = b.getKlasse();
        if ("CRYPTO".equals(b.getKlasse()) && b.getSymbol() != null)
          s.kuerzel = b.getSymbol().trim().toUpperCase(java.util.Locale.ROOT);
        if (b.getStueck().signum() > 0)
        {
          BigDecimal kosten;
          if ("BUY".equals(b.getArt()) && b.getBetrag() != null)
            kosten = b.getBetrag().abs().add(b.getGebuehr() != null ? b.getGebuehr().abs() : BigDecimal.ZERO);
          else if (b.getEinstand() != null)
            kosten = b.getEinstand().abs();
          else if (b.getKurs() != null)
            kosten = b.getStueck().multiply(b.getKurs());
          else
            kosten = BigDecimal.ZERO;
          s.kosten = s.kosten.add(kosten);
          s.menge = s.menge.add(b.getStueck());
        }
        else
        {
          BigDecimal verkauf = b.getStueck().negate();
          if (s.menge.signum() > 0)
          {
            BigDecimal anteil = verkauf.min(s.menge);
            s.kosten = s.kosten.subtract(s.kosten.multiply(anteil).divide(s.menge, 10, RoundingMode.HALF_UP));
          }
          s.menge = s.menge.subtract(verkauf);
          if (s.menge.abs().compareTo(NULL) < 0)
          {
            s.menge = BigDecimal.ZERO;
            s.kosten = BigDecimal.ZERO;
          }
        }
        if (b.getKurs() != null && b.getKurs().signum() > 0)
        {
          s.preis = b.getKurs();
          s.preisTag = tag;
        }
      }

      boolean letzter = tag.equals(neuester);
      List<Position> positionen = new ArrayList<Position>();
      BigDecimal summe = BigDecimal.ZERO;
      boolean vollstaendig = true;
      Date stichtag = tagDatum(tagFormat, tag);
      for (Map.Entry<String, Stand> e : bestand.entrySet())
      {
        Stand s = e.getValue();
        if (s.menge.abs().compareTo(NULL) < 0)
          continue;
        if (s.menge.signum() < 0)
        {
          vollstaendig = false;
          if (letzter)
          {
            negativ++;
            bericht.getHinweise().add("Der Bestand von " + (s.name != null ? s.name : e.getKey()) + " w\u00e4re negativ ("
                + s.menge.stripTrailingZeros().toPlainString() + "). Fehlen Ums\u00e4tze vor dem Beginn der Datei? Das Papier steht nicht in der Aufstellung.");
          }
          continue;
        }
        Preis p = preis(quelle, e.getKey(), s, tag, gespeichert, anzeige, tagFormat);
        Position pos = new Position();
        pos.setIsin(e.getKey());
        pos.setName(s.name != null ? mitKuerzel(s.name, s.kuerzel) : e.getKey());
        Anlageklasse klasse = Anlageklasse.ausQuelle(s.klasse, null);
        if (klasse != null)
          pos.setKlasse(klasse.getName());
        pos.setStueck(s.menge);
        pos.setBestandsart("St\u00fcck");
        pos.setStichtag(stichtag);
        pos.setQuelle(QUELLE);
        pos.setEinstandskurs(s.kosten.signum() > 0 ? s.kosten.divide(s.menge, 6, RoundingMode.HALF_UP) : null);
        pos.setEinstandEinheit(s.kosten.signum() > 0 ? "EUR" : null);
        if (p == null)
        {
          vollstaendig = false;
          pos.setKursArt("kein Kurs");
          if (letzter)
            ohneKurs++;
        }
        else
        {
          pos.setKurs(p.kurs);
          pos.setKursEinheit("EUR");
          pos.setKursZeit(tagDatum(tagFormat, p.tag));
          pos.setKursArt(p.art);
          pos.setWert(s.menge.multiply(p.kurs).setScale(2, RoundingMode.HALF_UP));
          pos.setWertWaehrung("EUR");
          summe = summe.add(pos.getWert());
        }
        positionen.add(pos);
      }
      BigDecimal geld = bargeld.setScale(2, RoundingMode.HALF_UP);
      summe = summe.add(geld);
      if (geld.abs().compareTo(CENT) >= 0)
      {
        Position r = new Position();
        r.setName(quelle.getBargeldName());
        r.setKlasse(Anlageklasse.BARGELD.getName());
        r.setWert(geld);
        r.setWertWaehrung("EUR");
        r.setKursArt("aus den Ums\u00e4tzen gerechnet (" + quelle.getBargeldHerkunft() + ")");
        r.setStichtag(stichtag);
        r.setQuelle(QUELLE);
        positionen.add(r);
      }
      if (letzter)
      {
        if (geld.signum() < 0)
          bericht.getHinweise().add("Das Bargeld w\u00e4re negativ (" + geld.toPlainString()
              + " EUR). Fehlen Ums\u00e4tze vor dem Beginn der Datei, zum Beispiel Einzahlungen?");
      }
      FlexBericht.Tag t = new FlexBericht.Tag(stichtag, summe, "EUR");
      if (!letzter && !vollstaendig)
        continue;
      t.getPositionen().addAll(positionen);
      bericht.getTage().add(t);
    }

    int uebersprungen = tage.size() - bericht.getTage().size();
    if (uebersprungen > 0)
      bericht.getHinweise().add(uebersprungen + " fr\u00fchere(r) Tag(e) ohne vollst\u00e4ndige Kurse wurden nicht gespeichert.");
    if (ohneKurs > 0)
      bericht.getHinweise().add(ohneKurs + " Position(en) ohne Kurs stehen ohne Wert in der Aufstellung.");
    for (String n : ohneSchluessel)
      bericht.getHinweise().add("Eine Zeile zu " + n + " hat weder ISIN noch K\u00fcrzel; der Bestand wurde dadurch nicht ge\u00e4ndert.");
    for (String k : zuLang)
      bericht.getHinweise().add("Das K\u00fcrzel " + k + " ist zu lang (h\u00f6chstens " + MAX_SCHLUESSEL + " Zeichen); das Papier wurde nicht aufgenommen.");
    return bericht;
  }

  private static Preis preis(CsvQuelle quelle, String isin, Stand s, String tag, Map<String, TreeMap<String, Kurs>> gespeichert, SimpleDateFormat anzeige, SimpleDateFormat tagFormat)
  {
    Kurs k = null;
    String kTag = null;
    TreeMap<String, Kurs> m = gespeichert.get(isin);
    if (m != null)
    {
      Map.Entry<String, Kurs> e = m.floorEntry(tag);
      if (e != null)
      {
        k = e.getValue();
        kTag = e.getKey();
      }
    }
    Preis p = new Preis();
    if (k != null && (s.preis == null || kTag.compareTo(s.preisTag) >= 0))
    {
      p.kurs = k.getKurs();
      p.tag = kTag;
      p.art = (k.getQuelle() != null ? k.getQuelle() : "Kurs") + " vom " + anzeige.format(tagDatum(tagFormat, kTag));
      return p;
    }
    if (s.preis != null)
    {
      p.kurs = s.preis;
      p.tag = s.preisTag;
      p.art = quelle.getName() + " vom " + anzeige.format(tagDatum(tagFormat, s.preisTag));
      return p;
    }
    return null;
  }

  private static String tagFormat(CsvBuchung b)
  {
    return new SimpleDateFormat(TAG).format(b.getTag());
  }

  private static Date tagDatum(SimpleDateFormat f, String tag)
  {
    try
    {
      return f.parse(tag);
    }
    catch (ParseException e)
    {
      throw new IllegalStateException(e);
    }
  }
}
