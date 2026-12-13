package hibiscus.depot.store;

import java.util.List;

/**
 * Minimaler Zugriff auf eine SQL-Datenbank. Im Plugin steckt dahinter die Datenbank von Hibiscus
 * ({@link HibiscusSql}), im Test eine H2-Datenbank im Speicher. Alle Parameter sind Texte oder null;
 * Zahlen werden im SQL mit cast(? as ...) umgewandelt, damit es auf H2, MySQL und PostgreSQL gleich laeuft.
 */
public interface SqlZugriff
{
  /**
   * Fuehrt eine Anweisung aus, die Daten oder Tabellen aendert. Jede Anweisung wird einzeln bestaetigt.
   * @param sql die Anweisung.
   * @param params die Parameter, null-Eintraege werden als NULL gesetzt.
   * @throws Exception
   */
  public void update(String sql, String... params) throws Exception;

  /**
   * Fuehrt eine Abfrage aus.
   * @param sql die Abfrage.
   * @param params die Parameter.
   * @return die Zeilen, jede als Feld der Werte in der Reihenfolge der Abfrage.
   * @throws Exception
   */
  public List<Object[]> abfrage(String sql, String... params) throws Exception;
}
