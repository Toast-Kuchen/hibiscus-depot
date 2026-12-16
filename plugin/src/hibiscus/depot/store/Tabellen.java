package hibiscus.depot.store;

import java.util.List;
import java.util.Locale;

/**
 * Prueft, ob es eine Tabelle oder eine Spalte in der Datenbank gibt, ohne dass dafuer ein Befehl scheitert.
 *
 * Warum: Jameica schreibt jeden gescheiterten SQL-Befehl als Fehler ins Protokoll, auch wenn das Plugin ihn abfaengt. Nach einem Fehler in
 * der Sitzung legt Jameica beim Beenden keine automatische Sicherung an. Tabellen anderer Plugins (zum Beispiel die alte Tabelle
 * hibbankimport_auszug) gibt es nicht immer; deshalb wird vor dem Lesen nachgesehen (information_schema, das kennen H2, MySQL und
 * PostgreSQL).
 *
 * Kann die Frage nicht beantwortet werden (unerwartete Antwort, Abfrage scheitert), gilt die Tabelle als vorhanden: dann wird gelesen wie
 * bisher, und ein Fehler wird wie bisher abgefangen.
 */
public final class Tabellen
{
  private Tabellen()
  {
  }

  /**
   * @param sql der Zugriff auf die Datenbank.
   * @param tabelle der Name der Tabelle (nur Buchstaben, Ziffern und Unterstrich).
   * @return false, wenn es die Tabelle sicher nicht gibt; sonst true.
   */
  public static boolean tabelleDa(SqlZugriff sql, String tabelle)
  {
    String t = sauber(tabelle);
    if (t == null)
      return true;
    Boolean b = gefunden(sql, "select count(*) from information_schema.tables where upper(table_name) = '" + t + "'");
    return b == null || b.booleanValue();
  }

  /**
   * @param sql der Zugriff auf die Datenbank.
   * @param tabelle der Name der Tabelle.
   * @param spalte der Name der Spalte.
   * @return false, wenn es die Spalte sicher nicht gibt; sonst true.
   */
  public static boolean spalteDa(SqlZugriff sql, String tabelle, String spalte)
  {
    String t = sauber(tabelle);
    String s = sauber(spalte);
    if (t == null || s == null)
      return true;
    Boolean b = gefunden(sql, "select count(*) from information_schema.columns where upper(table_name) = '" + t + "' and upper(column_name) = '" + s + "'");
    return b == null || b.booleanValue();
  }

  private static String sauber(String name)
  {
    if (name == null || !name.matches("[A-Za-z0-9_]+"))
      return null;
    return name.toUpperCase(Locale.ROOT);
  }

  /** @return ob die Zaehlung groesser als 0 ist; null, wenn die Antwort nicht eindeutig ist oder die Abfrage scheitert. */
  private static Boolean gefunden(SqlZugriff sql, String befehl)
  {
    try
    {
      List<Object[]> z = sql.abfrage(befehl);
      if (z != null && z.size() == 1 && z.get(0) != null && z.get(0).length == 1 && z.get(0)[0] instanceof Number)
        return Boolean.valueOf(((Number) z.get(0)[0]).longValue() > 0);
    }
    catch (Exception e)
    {
      // nicht entscheidbar
    }
    return null;
  }
}
