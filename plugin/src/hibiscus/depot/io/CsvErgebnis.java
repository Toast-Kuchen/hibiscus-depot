package hibiscus.depot.io;

import java.util.ArrayList;
import java.util.List;

import hibiscus.depot.model.CsvBuchung;

/**
 * Das Ergebnis des Einlesens einer CSV-Datei einer Bank (egal welcher).
 */
public class CsvErgebnis
{
  /** Die gelesenen Zeilen in der Reihenfolge der Datei. */
  public final List<CsvBuchung> buchungen = new ArrayList<CsvBuchung>();
  /** Meldungen, zum Beispiel ueber nicht gelesene Zeilen. */
  public final List<String> hinweise = new ArrayList<String>();
  /** Zahl der Datenzeilen der Datei (ohne Kopfzeile und Leerzeilen). */
  public int zeilen = 0;
}
