package hibiscus.depot.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Die Entwicklung eines Depots Tag fuer Tag, berechnet aus dem Bestand und den gespeicherten Kursen: An jedem Tag zaehlt
 * der Bestand dieses Tages (rueckgerechnet vom letzten echten Abruf, siehe {@link Rueckrechnung}) mal dem gespeicherten
 * Kurs vom Tag oder, wenn es den nicht gibt, dem letzten gespeicherten Kurs bis zu sieben Tage davor.
 *
 * Regeln:
 * - Nichts wird geschaetzt. Ein Tag, an dem fuer ein Papier im Bestand kein gespeicherter Kurs vorliegt (auch keiner aus
 *   den letzten sieben Tagen), steht nicht in der Reihe, ebenso ein Tag mit rechnerisch negativem Bestand. Die Naeherung
 *   aus dem Abrechnungskurs wird hier nicht benutzt, sie ergaebe Spruenge an den Handelstagen.
 * - Die Reihe beginnt fruehestens am Tag des ersten bekannten Umsatzes (davor fehlen Umsaetze) und endet spaetestens am
 *   Tag des letzten echten Abrufs.
 * - Wo es einen gespeicherten Stand gibt (Abruf, Nachtrag oder von Hand), gilt dieser Stand, nicht die Rechnung; siehe
 *   {@link #mitStaenden(List, List)}.
 */
public class Tageskurve
{
  /** Das Ergebnis der Berechnung. */
  public static class Ergebnis
  {
    private final List<Punkt> punkte = new ArrayList<Punkt>();
    private final Aufteilung aufteilung = new Aufteilung();
    private int tage = 0;
    private int tageOhneKurs = 0;
    private int tageNegativ = 0;

    /** @return die berechneten Punkte, aufsteigend nach Tag. */
    public List<Punkt> getPunkte()
    {
      return this.punkte;
    }

    /** @return die Aufteilung der berechneten Tage auf die Papiere (Wert je Papier und Klasse). */
    public Aufteilung getAufteilung()
    {
      return this.aufteilung;
    }

    /** @return wie viele Tage geprueft wurden. */
    public int getTage()
    {
      return this.tage;
    }

    /** @return wie viele Tage fehlen, weil fuer ein Papier im Bestand kein gespeicherter Kurs vorlag. */
    public int getTageOhneKurs()
    {
      return this.tageOhneKurs;
    }

    /** @return wie viele Tage fehlen, weil der Bestand rechnerisch negativ wurde (Umsaetze fehlen). */
    public int getTageNegativ()
    {
      return this.tageNegativ;
    }
  }

  private Tageskurve()
  {
  }

  private static LocalDate lokal(Date d)
  {
    return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
  }

  private static Date datum(LocalDate d)
  {
    return Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
  }

  /**
   * Berechnet die Reihe.
   * @param anker die Positionen des letzten echten Abrufs.
   * @param ankerTag der Tag dieses Abrufs.
   * @param umsaetze alle bekannten Umsaetze des Depots.
   * @param kurse die gespeicherten Kurse, Schluessel siehe {@link Rueckrechnung#kursSchluessel(String, Date)}.
   * @param von erster gewuenschter Tag, null fuer "ab dem ersten Umsatz".
   * @return das Ergebnis; ohne Umsaetze oder ohne Anker leer.
   */
  public static Ergebnis berechne(List<Position> anker, Date ankerTag, List<Umsatz> umsaetze, Map<String, Kurs> kurse, Date von)
  {
    Ergebnis e = new Ergebnis();
    if (anker == null || ankerTag == null || umsaetze == null || umsaetze.size() == 0)
      return e;
    LocalDate erster = null;
    for (Umsatz u : umsaetze)
    {
      LocalDate t = lokal(u.getTag());
      if (erster == null || t.isBefore(erster))
        erster = t;
    }
    LocalDate start = erster;
    if (von != null && lokal(von).isAfter(start))
      start = lokal(von);
    LocalDate ende = lokal(ankerTag);
    // Die Klasse eines Papiers ist die, die der Anker (der letzte echte Abruf) kennt.
    Map<String, Anlageklasse> klassen = new java.util.HashMap<String, Anlageklasse>();
    for (Position a : anker)
      klassen.put(Klassen.schluessel(a), Klassen.klasseVon(a));
    for (LocalDate tag = start; !tag.isAfter(ende); tag = tag.plusDays(1))
    {
      e.tage++;
      List<String> hinweise = new ArrayList<String>();
      List<Position> pos = Rueckrechnung.berechne(anker, ankerTag, umsaetze, datum(tag), kurse, hinweise);
      if (hinweise.size() > 0)
      {
        e.tageNegativ++;
        continue;
      }
      if (pos.size() == 0)
        continue; // noch nichts im Depot
      BigDecimal summe = BigDecimal.ZERO;
      boolean vollstaendig = true;
      for (Position p : pos)
      {
        String art = p.getKursArt();
        if (p.getWert() == null || !"EUR".equals(p.getWertWaehrung()) || (art != null && art.startsWith("N\u00e4herung")))
        {
          vollstaendig = false;
          break;
        }
        summe = summe.add(p.getWert());
      }
      if (!vollstaendig)
      {
        e.tageOhneKurs++;
        continue;
      }
      e.punkte.add(new Punkt(datum(tag), summe));
      e.aufteilung.leererTag(datum(tag));
      for (Position p : pos)
      {
        String k = Klassen.schluessel(p);
        Anlageklasse kl = klassen.get(k);
        e.aufteilung.add(datum(tag), k, kl != null ? kl : Anlageklasse.UNBEKANNT, p.getWert(), p.getStueck());
      }
    }
    return e;
  }

  /**
   * Legt die gespeicherten Staende ueber die berechnete Reihe: An einem Tag mit Stand gilt der Stand; Tage mit Stand,
   * die in der Rechnung fehlen, kommen dazu.
   * @param berechnet die berechneten Punkte.
   * @param staende die gespeicherten Staende (nur Euro, mit Summe).
   * @return die Punkte, aufsteigend nach Tag.
   */
  public static List<Punkt> mitStaenden(List<Punkt> berechnet, List<Punkt> staende)
  {
    TreeMap<LocalDate, Punkt> m = new TreeMap<LocalDate, Punkt>();
    for (Punkt p : berechnet)
      m.put(lokal(p.getTag()), p);
    for (Punkt p : staende)
      m.put(lokal(p.getTag()), p);
    return new ArrayList<Punkt>(m.values());
  }
}
