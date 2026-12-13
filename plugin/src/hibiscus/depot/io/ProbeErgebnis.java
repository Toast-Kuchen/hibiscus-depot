package hibiscus.depot.io;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import hibiscus.depot.model.Position;

/**
 * Ergebnis eines Probeabrufs: entweder eine Liste von Positionen, eine Fehlermeldung
 * oder ein Abbruch. Wird nur angezeigt, nie gespeichert.
 */
public class ProbeErgebnis
{
  private final List<Position> positionen;
  private final String fehler;
  private final boolean abgebrochen;

  private ProbeErgebnis(List<Position> positionen, String fehler, boolean abgebrochen)
  {
    this.positionen = positionen != null ? positionen : new ArrayList<Position>();
    this.fehler = fehler;
    this.abgebrochen = abgebrochen;
  }

  /**
   * @param positionen die abgerufenen Positionen.
   * @return Ergebnis eines erfolgreichen Abrufs.
   */
  public static ProbeErgebnis ok(List<Position> positionen)
  {
    return new ProbeErgebnis(positionen, null, false);
  }

  /**
   * @param meldung die Fehlermeldung.
   * @return Ergebnis eines fehlgeschlagenen Abrufs.
   */
  public static ProbeErgebnis fehler(String meldung)
  {
    return new ProbeErgebnis(null, meldung != null ? meldung : "Unbekannter Fehler", false);
  }

  /**
   * @return Ergebnis eines abgebrochenen Abrufs (z.B. TAN-Eingabe abgebrochen).
   */
  public static ProbeErgebnis abgebrochen()
  {
    return new ProbeErgebnis(null, null, true);
  }

  public List<Position> getPositionen()
  {
    return Collections.unmodifiableList(this.positionen);
  }

  public String getFehler()
  {
    return this.fehler;
  }

  public boolean isAbgebrochen()
  {
    return this.abgebrochen;
  }

  public boolean isOk()
  {
    return this.fehler == null && !this.abgebrochen;
  }

  /**
   * @return Anzahl der Positionen, fuer die die Bank keinen Kurs geliefert hat.
   */
  public int getAnzahlOhneKurs()
  {
    int n = 0;
    for (Position p : this.positionen)
    {
      if (!p.hatKurs())
        n++;
    }
    return n;
  }
}
