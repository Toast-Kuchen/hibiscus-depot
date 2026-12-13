package hibiscus.depot.store;

import java.rmi.RemoteException;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import de.willuhn.datasource.rmi.ResultSetExtractor;
import de.willuhn.jameica.hbci.Settings;

/**
 * Zugriff auf die Datenbank von Hibiscus. Das Plugin legt dort nur eigene Tabellen mit dem Namensanfang
 * "hibdepot_" an und fasst keine Tabelle von Hibiscus an.
 */
public class HibiscusSql implements SqlZugriff
{
  /**
   * @see hibiscus.depot.store.SqlZugriff#update(java.lang.String, java.lang.String[])
   */
  public void update(String sql, String... params) throws Exception
  {
    Settings.getDBService().executeUpdate(sql, params);
  }

  /**
   * @see hibiscus.depot.store.SqlZugriff#abfrage(java.lang.String, java.lang.String[])
   */
  @SuppressWarnings("unchecked")
  public List<Object[]> abfrage(String sql, String... params) throws Exception
  {
    return (List<Object[]>) Settings.getDBService().execute(sql, params, new ResultSetExtractor()
    {
      public Object extract(ResultSet rs) throws RemoteException, SQLException
      {
        List<Object[]> rows = new ArrayList<Object[]>();
        ResultSetMetaData md = rs.getMetaData();
        int n = md.getColumnCount();
        while (rs.next())
        {
          Object[] row = new Object[n];
          for (int i = 0; i < n; ++i)
            row[i] = rs.getObject(i + 1);
          rows.add(row);
        }
        return rows;
      }
    });
  }
}
