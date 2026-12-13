package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rechnet den Bestand eines Depots rueckwaerts auf fruehere Stichtage: Bestand am Stichtag ist der Bestand
 * des letzten echten Abrufs minus alle Kaeufe und plus alle Verkaeufe nach dem Stichtag. Das gilt auch fuer
 * Papiere, die inzwischen verkauft sind: Sie waren am Stichtag im Bestand, wenn sie danach verkauft wurden.
 *
 * Regeln:
 * - Ein Stichtag ist nur zulaessig, wenn er nicht vor dem ersten bekannten Umsatz liegt (davor fehlen Umsaetze).
 * - Kurse: ein bekannter Kurs (von Hand erfasst oder aus einer Kursquelle) vom Stichtag oder, wenn es den nicht gibt,
 *   der letzte bekannte Kurs bis zu sieben Tage davor (mit Datum gekennzeichnet) hat Vorrang. Fehlt er, dient der Kurs
 *   des zeitlich naechsten Umsatzes desselben Papiers als Naeherung und ist als solche gekennzeichnet.
 *   Gibt es auch den nicht, bleibt die Position ohne Kurs und ohne Wert. Nichts wird still aufgefuellt.
 * - Eine Anleihe (Kurs in Prozent, Bestand als Nennwert) nimmt nur gespeicherte Kurse in Prozent; ein gespeicherter
 *   Euro-Kurs wird bei ihr uebergangen.
 * - Es werden nur Umsaetze in Euro zur Kursnaeherung benutzt; Fremdwaehrungen werden nicht umgerechnet.
 */
public class Rueckrechnung
{
  private final static BigDecimal NULL = new BigDecimal("0.0005");

  /** So viele Tage vor dem Stichtag wird nach einem gespeicherten Kurs gesucht. */
  private final static int MAX_TAGE_ZURUECK = 7;

  private static String tag(Date d)
  {
    return new SimpleDateFormat("yyyy-MM-dd").format(d);
  }

  private static LocalDate lokal(Date d)
  {
    return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
  }

  /**
   * @param jahr das Jahr.
   * @param monat der Monat, 1 bis 12.
   * @return der letzte Tag des Monats um 00:00 Uhr.
   */
  public static Date monatsende(int jahr, int monat)
  {
    Calendar c = Calendar.getInstance();
    c.clear();
    c.set(jahr, monat - 1, 1);
    c.set(Calendar.DAY_OF_MONTH, c.getActualMaximum(Calendar.DAY_OF_MONTH));
    return c.getTime();
  }

  /**
   * Die Monatsenden, fuer die ein Nachtrag moeglich ist.
   * @param ab fruehestes Datum, null fuer "ab dem ersten Umsatz".
   * @param ankerTag Tag des echten Abrufs; nur Stichtage davor kommen in Frage.
   * @param ersterUmsatz Tag des fruehesten bekannten Umsatzes; davor ist die Rechnung nicht moeglich.
   * @return die Monatsenden aufsteigend.
   */
  public static List<Date> monatsenden(Date ab, Date ankerTag, Date ersterUmsatz)
  {
    List<Date> list = new ArrayList<Date>();
    if (ankerTag == null || ersterUmsatz == null)
      return list;
    String untergrenze = tag(ersterUmsatz);
    if (ab != null && tag(ab).compareTo(untergrenze) > 0)
      untergrenze = tag(ab);
    String obergrenze = tag(ankerTag);

    LocalDate start = lokal(ersterUmsatz);
    if (ab != null && lokal(ab).isAfter(start))
      start = lokal(ab);
    LocalDate stop = lokal(ankerTag);
    for (LocalDate m = start.withDayOfMonth(1); !m.isAfter(stop); m = m.plusMonths(1))
    {
      Date ende = monatsende(m.getYear(), m.getMonthValue());
      String t = tag(ende);
      if (t.compareTo(untergrenze) >= 0 && t.compareTo(obergrenze) < 0)
        list.add(ende);
    }
    return list;
  }

  /**
   * Berechnet die Positionen zu einem Stichtag.
   * @param anker die Positionen des letzten echten Abrufs.
   * @param ankerTag der Tag dieses Abrufs; Umsaetze danach sind darin nicht enthalten und werden nicht zurueckgerechnet.
   * @param umsaetze alle bekannten Umsaetze.
   * @param stichtag der Stichtag.
   * @param kurse bekannte Kurse, Schluessel siehe {@link #kursSchluessel(String, Date)}; darf null sein.
   * @param hinweise nimmt Meldungen auf, z.B. ueber einen negativen Bestand; darf null sein.
   * @return die Positionen zum Stichtag, zuerst die des Ankers, dann die inzwischen verkauften.
   */
  public static List<Position> berechne(List<Position> anker, Date ankerTag, List<Umsatz> umsaetze, Date stichtag,
      Map<String, Kurs> kurse, List<String> hinweise)
  {
    // ISIN je WKN aus den Umsaetzen, damit Anker ohne ISIN zugeordnet werden koennen.
    Map<String, String> wknIsin = new HashMap<String, String>();
    for (Umsatz u : umsaetze)
    {
      if (u.getWkn() != null && u.getIsin() != null)
        wknIsin.put(u.getWkn(), u.getIsin());
    }

    Map<String, BigDecimal> bestand = new LinkedHashMap<String, BigDecimal>();
    Map<String, Position> vorlage = new HashMap<String, Position>();
    for (Position p : anker)
    {
      String k = schluessel(p.getIsin(), p.getWkn(), wknIsin);
      if (k == null || p.getStueck() == null)
        continue;
      BigDecimal alt = bestand.get(k);
      bestand.put(k, alt == null ? p.getStueck() : alt.add(p.getStueck()));
      vorlage.put(k, p);
    }

    // Anleihen: Kurs in Prozent im Umsatz oder Bestand als Nennwert im Anker.
    java.util.Set<String> anleihen = new java.util.HashSet<String>();
    for (Map.Entry<String, Position> e : vorlage.entrySet())
    {
      Position v = e.getValue();
      if ("%".equals(v.getKursEinheit()) || "Nennwert".equalsIgnoreCase(v.getBestandsart()))
        anleihen.add(e.getKey());
    }

    String stag = tag(stichtag);
    String atag = tag(ankerTag);
    Map<String, Umsatz> letzterUmsatz = new HashMap<String, Umsatz>();
    for (Umsatz u : umsaetze)
    {
      String k = schluessel(u.getIsin(), u.getWkn(), wknIsin);
      if (k == null)
        continue;
      if ("%".equals(u.getKursEinheit()))
        anleihen.add(k);
      if (!bestand.containsKey(k))
        bestand.put(k, BigDecimal.ZERO);
      letzterUmsatz.put(k, u);
      String utag = tag(u.getTag());
      if (utag.compareTo(stag) > 0 && utag.compareTo(atag) <= 0)
        bestand.put(k, bestand.get(k).subtract(u.getAenderung()));
    }

    List<Position> result = new ArrayList<Position>();
    for (Map.Entry<String, BigDecimal> e : bestand.entrySet())
    {
      BigDecimal b = e.getValue();
      if (b.abs().compareTo(NULL) < 0)
        continue;
      Umsatz lu = letzterUmsatz.get(e.getKey());
      String name = vorlage.containsKey(e.getKey()) ? vorlage.get(e.getKey()).getName() : (lu != null ? lu.getName() : e.getKey());
      if (b.signum() < 0)
      {
        if (hinweise != null)
          hinweise.add("Bestand von " + name + " am " + new SimpleDateFormat("dd.MM.yyyy").format(stichtag)
              + " w\u00e4re negativ (" + b.stripTrailingZeros().toPlainString() + "). Fehlen Ums\u00e4tze in der Datei?");
        continue;
      }

      Position p = new Position();
      Position v = vorlage.get(e.getKey());
      p.setIsin(v != null && v.getIsin() != null ? v.getIsin() : (lu != null ? lu.getIsin() : null));
      p.setWkn(v != null && v.getWkn() != null ? v.getWkn() : (lu != null ? lu.getWkn() : null));
      p.setName(name);
      p.setStueck(b);
      p.setStichtag(stichtag);
      p.setQuelle("Nachtrag");
      setzeKurs(p, umsaetze, wknIsin, e.getKey(), stichtag, kurse, anleihen.contains(e.getKey()));
      result.add(p);
    }
    return result;
  }

  /**
   * Schluessel fuer die Kurstabelle.
   * @param isin die ISIN.
   * @param tag der Tag.
   * @return z.B. "IE000...|2026-08-31".
   */
  public static String kursSchluessel(String isin, Date tag)
  {
    return isin + "|" + tag(tag);
  }

  private static void setzeKurs(Position p, List<Umsatz> umsaetze, Map<String, String> wknIsin, String key, Date stichtag, Map<String, Kurs> kurse,
      boolean anleihe)
  {
    p.setKursZeit(null);
    if (p.getIsin() != null && kurse != null)
    {
      // Ein gespeicherter Kurs vom Stichtag selbst, sonst der letzte bekannte Kurs bis zu sieben Tage davor
      // (Wochenende, Feiertag). Ein aelterer Kurs wird mit seinem Datum gekennzeichnet.
      LocalDate st = lokal(stichtag);
      for (int zurueck = 0; zurueck <= MAX_TAGE_ZURUECK; ++zurueck)
      {
        LocalDate tag = st.minusDays(zurueck);
        Date tagDatum = Date.from(tag.atStartOfDay(ZoneId.systemDefault()).toInstant());
        Kurs k = kurse.get(kursSchluessel(p.getIsin(), tagDatum));
        if (k == null || k.getKurs() == null)
          continue;
        // Eine Anleihe bekommt nur einen Kurs in Prozent: Ein Euro-Kurs (z.B. einer falschen Zuordnung bei Yahoo)
        // mal Nennwert ergaebe einen vielfach zu hohen Wert.
        if (anleihe && !"%".equals(k.getEinheit()))
          continue;
        p.setKurs(k.getKurs());
        p.setKursEinheit(k.getEinheit());
        p.setKursZeit(tagDatum);
        p.setKursArt(zurueck == 0 ? k.getQuelle() : k.getQuelle() + " vom " + new SimpleDateFormat("dd.MM.yyyy").format(tagDatum));
        berechneWert(p);
        return;
      }
    }

    // Naeherung: Kurs des zeitlich naechsten Umsatzes in Euro (bei Gleichstand der fruehere).
    Umsatz best = null;
    long bestAbstand = Long.MAX_VALUE;
    LocalDate st = lokal(stichtag);
    for (Umsatz u : umsaetze)
    {
      String k = schluessel(u.getIsin(), u.getWkn(), wknIsin);
      if (k == null || !k.equals(key) || u.getKurs() == null || !"EUR".equals(u.getWaehrung()))
        continue;
      long abstand = Math.abs(ChronoUnit.DAYS.between(lokal(u.getTag()), st));
      if (abstand < bestAbstand || (abstand == bestAbstand && best != null && u.getTag().before(best.getTag())))
      {
        best = u;
        bestAbstand = abstand;
      }
    }
    if (best == null)
    {
      p.setKursArt("kein Kurs");
      return;
    }
    p.setKurs(best.getKurs());
    p.setKursEinheit(best.getKursEinheit());
    p.setKursZeit(best.getTag());
    p.setKursArt("N\u00e4herung: Abrechnungskurs vom " + new SimpleDateFormat("dd.MM.yyyy").format(best.getTag()));
    berechneWert(p);
  }

  /**
   * Setzt Bestandsart, Waehrung und Kurswert aus Bestand und Kurs. Notiert das Papier in Prozent (Anleihe),
   * ist der Bestand ein Nennwert und der Kurswert ein Hundertstel von Nennwert mal Kurs.
   * Ohne Kurs bleibt der Wert leer.
   * @param p die Position.
   */
  public static void berechneWert(Position p)
  {
    boolean prozent = "%".equals(p.getKursEinheit());
    p.setBestandsart(prozent ? "Nennwert" : "St\u00fcck");
    if (p.getKurs() == null || p.getStueck() == null)
    {
      p.setWert(null);
      p.setWertWaehrung(null);
      return;
    }
    BigDecimal w = p.getStueck().multiply(p.getKurs());
    if (prozent)
      w = w.divide(new BigDecimal(100));
    p.setWert(w.setScale(2, RoundingMode.HALF_UP));
    p.setWertWaehrung("EUR");
  }

  private static String schluessel(String isin, String wkn, Map<String, String> wknIsin)
  {
    if (isin != null && isin.trim().length() > 0)
      return isin.trim();
    if (wkn != null && wkn.trim().length() > 0)
    {
      String i = wknIsin.get(wkn.trim());
      return i != null ? i : "WKN:" + wkn.trim();
    }
    return null;
  }
}
