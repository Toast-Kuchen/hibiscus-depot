package hibiscus.depot.store;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.List;

import hibiscus.depot.konto.AuszugRegister;

/**
 * Test: Tabellen anderer Plugins werden nur gelesen, wenn es sie gibt. Ein gescheiterter SQL-Befehl waere ein Eintrag im Fehlerprotokoll
 * von Jameica und wuerde die automatische Sicherung beim Beenden verhindern; der Test zaehlt deshalb die gescheiterten Befehle (soll: 0).
 * Alle Daten sind erfunden.
 */
public class TabellenTest
{
  private static int fehler = 0;

  private static void pruefe(boolean ok, String text)
  {
    if (!ok)
    {
      System.out.println("FEHL " + text);
      fehler++;
    }
  }

  /** Zugriff auf H2, der mitzaehlt, wie viele Befehle gescheitert sind, und alle Befehle merkt. */
  private static class Zaehlend implements SqlZugriff
  {
    final Connection c;
    int gescheitert = 0;
    final List<String> befehle = new ArrayList<String>();

    Zaehlend(Connection c)
    {
      this.c = c;
    }

    public void update(String sql, String... params) throws Exception
    {
      this.befehle.add(sql);
      try
      {
        PreparedStatement ps = this.c.prepareStatement(sql);
        for (int i = 0; i < params.length; ++i)
          ps.setString(i + 1, params[i]);
        ps.executeUpdate();
        ps.close();
      }
      catch (Exception e)
      {
        ++this.gescheitert;
        throw e;
      }
    }

    public List<Object[]> abfrage(String sql, String... params) throws Exception
    {
      this.befehle.add(sql);
      try
      {
        PreparedStatement ps = this.c.prepareStatement(sql);
        for (int i = 0; i < params.length; ++i)
          ps.setString(i + 1, params[i]);
        ResultSet rs = ps.executeQuery();
        ResultSetMetaData md = rs.getMetaData();
        List<Object[]> rows = new ArrayList<Object[]>();
        while (rs.next())
        {
          Object[] row = new Object[md.getColumnCount()];
          for (int i = 0; i < row.length; ++i)
            row[i] = rs.getObject(i + 1);
          rows.add(row);
        }
        rs.close();
        ps.close();
        return rows;
      }
      catch (Exception e)
      {
        ++this.gescheitert;
        throw e;
      }
    }
  }

  public static void main(String[] args) throws Exception
  {
    Connection c = DriverManager.getConnection("jdbc:h2:mem:detabellen;DB_CLOSE_DELAY=-1");
    Zaehlend z = new Zaehlend(c);

    pruefe(!Tabellen.tabelleDa(z, "hibbankimport_auszug"), "leer: Tabelle nicht da");
    pruefe(!Tabellen.spalteDa(z, "hibbankimport_auszug", "von"), "leer: Spalte nicht da");

    // Das Register liest die alte Tabelle des Bankimports nur, wenn es sie gibt: ohne sie scheitert kein Befehl.
    AuszugRegister r = new AuszugRegister(z);
    pruefe(r.eingetragen(9).isEmpty(), "ohne alte Tabelle: nichts eingetragen");
    pruefe(z.gescheitert == 0, "ohne alte Tabelle: kein einziger Befehl ist gescheitert");
    boolean alteGelesen = false;
    for (String b : z.befehle)
      if (b.contains("from hibbankimport_auszug"))
        alteGelesen = true;
    pruefe(!alteGelesen, "ohne alte Tabelle: sie wurde gar nicht erst abgefragt");

    // Mit alter Tabelle wird sie gelesen.
    z.update("create table hibbankimport_auszug (konto_id int not null, von varchar(10) not null, bis varchar(10) not null, "
        + "anzahl int not null, neuer_saldo_cent bigint not null, eingetragen varchar(19) not null, primary key (konto_id, von, bis))");
    z.update("insert into hibbankimport_auszug (konto_id, von, bis, anzahl, neuer_saldo_cent, eingetragen) values (9, '2030-01-01', '2030-01-31', 3, 100, '2030-02-01 10:00:00')");
    pruefe(Tabellen.tabelleDa(z, "hibbankimport_auszug"), "mit alter Tabelle: Tabelle da (klein)");
    pruefe(Tabellen.tabelleDa(z, "HIBBANKIMPORT_AUSZUG"), "mit alter Tabelle: Tabelle da (gross)");
    pruefe(Tabellen.spalteDa(z, "hibbankimport_auszug", "von"), "mit alter Tabelle: Spalte da");
    pruefe(!Tabellen.spalteDa(z, "hibbankimport_auszug", "gibtsnicht"), "mit alter Tabelle: andere Spalte nicht da");
    pruefe(r.eingetragen(9).contains("2030-01-01|2030-01-31"), "mit alter Tabelle: Auszug gilt als eingetragen");
    pruefe(z.gescheitert == 0, "mit alter Tabelle: kein einziger Befehl ist gescheitert");

    // Nicht entscheidbar: dann gilt die Tabelle als da (es wird gelesen wie bisher).
    SqlZugriff kaputt = new SqlZugriff()
    {
      public void update(String sql, String... params) throws Exception
      {
        throw new Exception("keine Antwort");
      }

      public List<Object[]> abfrage(String sql, String... params) throws Exception
      {
        throw new Exception("keine Antwort");
      }
    };
    pruefe(Tabellen.tabelleDa(kaputt, "hibbankimport_auszug"), "Abfrage scheitert: Tabelle gilt als da");
    pruefe(Tabellen.spalteDa(kaputt, "hibbankimport_auszug", "von"), "Abfrage scheitert: Spalte gilt als da");
    SqlZugriff mehrdeutig = new SqlZugriff()
    {
      public void update(String sql, String... params) throws Exception
      {
      }

      public List<Object[]> abfrage(String sql, String... params) throws Exception
      {
        List<Object[]> l = new ArrayList<Object[]>();
        l.add(new Object[] {Integer.valueOf(0)});
        l.add(new Object[] {Integer.valueOf(0)});
        return l;
      }
    };
    pruefe(Tabellen.tabelleDa(mehrdeutig, "hibbankimport_auszug"), "mehrere Zeilen: nicht entscheidbar, Tabelle gilt als da");
    SqlZugriff leer = new SqlZugriff()
    {
      public void update(String sql, String... params) throws Exception
      {
      }

      public List<Object[]> abfrage(String sql, String... params) throws Exception
      {
        return new ArrayList<Object[]>();
      }
    };
    pruefe(Tabellen.tabelleDa(leer, "hibbankimport_auszug"), "keine Zeile: nicht entscheidbar, Tabelle gilt als da");

    // Schlechte Namen werden nie in einen Befehl eingebaut.
    Zaehlend z2 = new Zaehlend(c);
    pruefe(Tabellen.tabelleDa(z2, "a'; drop table x; --"), "Name mit Sonderzeichen: gilt als da");
    pruefe(Tabellen.tabelleDa(z2, null), "Name null: gilt als da");
    pruefe(Tabellen.spalteDa(z2, "hibbankimport_auszug", "x y"), "Spalte mit Sonderzeichen: gilt als da");
    pruefe(z2.befehle.isEmpty(), "Sonderzeichen: kein Befehl abgeschickt");

    c.close();
    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler.");
      System.exit(1);
    }
    System.out.println("TabellenTest: alle Pruefungen bestanden.");
  }
}
