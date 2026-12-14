package hibiscus.depot.konto;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import hibiscus.depot.store.SqlZugriff;

/**
 * Prueft den Plan fuers Eintragen (welche Umsaetze mit welchem Saldo entstehen, wann nichts geschrieben wird) und das Register der
 * schon eingetragenen Auszuege gegen eine H2-Datenbank. Erfundene Daten, Jahr 2030.
 */
public class ImportTest
{
  private static int fehler = 0;

  private static void pruefe(boolean ok, String text)
  {
    if (ok)
      System.out.println("ok   " + text);
    else
    {
      System.out.println("FEHL " + text);
      fehler++;
    }
  }

  private static SqlZugriff sql(final Connection c)
  {
    return new SqlZugriff()
    {
      public void update(String sql, String... params) throws Exception
      {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < params.length; ++i)
          ps.setString(i + 1, params[i]);
        ps.executeUpdate();
        ps.close();
      }

      public List<Object[]> abfrage(String sql, String... params) throws Exception
      {
        PreparedStatement ps = c.prepareStatement(sql);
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
    };
  }

  private static KontoInhalt konto(Long saldo, long anzahl, LocalDate erster, LocalDate letzter)
  {
    return new KontoInhalt("7", "Karte", "1234567890", null, "Kreditkartenkonto", saldo, anzahl, erster, letzter);
  }

  private static Auszug folge(String von, String bis, String alt, String neu, String buchung, String neuText) throws Exception
  {
    return AuszugParser.lesen(AuszugTest.folgemonat(von, bis, alt, neu, buchung, neuText));
  }

  public static void main(String[] args) throws Exception
  {
    Auszug a = AuszugParser.lesen(AuszugTest.zeilen());
    Set<String> keine = new HashSet<String>();

    // Plan fuer ein leeres Konto
    Importplan p = Importplan.berechnen(konto(Long.valueOf(0), 0, null, null), Arrays.asList(a), keine);
    pruefe(p.isMoeglich() && p.getGruende().isEmpty(), "leeres Konto, ein Auszug: Eintragen moeglich " + p.getGruende());
    pruefe(p.isKontoLeer() && p.getStartSaldoCent() == 100000 && p.getEndSaldoCent() == 49950, "Start 1.000,00 und Ende 499,50");
    pruefe(p.getPosten().size() == 6 && p.getNeue().size() == 1 && p.getSchonDa().isEmpty(), "sechs Umsaetze, ein neuer Auszug");
    pruefe(p.getPosten().get(5).getSaldoDanachCent() == 49950, "Saldo nach dem letzten Umsatz ist der Neue Saldo");
    pruefe(p.getPosten().get(0).getSaldoDanachCent() == 50000 && p.getPosten().get(0).getBetragCent() == -50000, "Saldo nach dem ersten Umsatz 500,00");
    Importplan.Posten fw = p.getPosten().get(1);
    pruefe(fw.getZweck().equals("Original CHF 9,50, Kurs 1 EUR = 0,950 CHF") && fw.getArt().equals("Kartenzahlung"), "Fremdwaehrung im Verwendungszweck: " + fw.getZweck());
    pruefe(p.getPosten().get(0).getZweck().equals("Visa"), "Euro-Zahlung: Verwendungszweck ist das Kartennetz");
    pruefe(p.getPosten().get(3).getArt().equals("Erstattung"), "Erstattung erkannt");
    Importplan.Posten auf = p.getPosten().get(5);
    pruefe(auf.getArt().equals("Aufladung") && auf.getZweck().contains("Gutschrift") && auf.getGegenkonto().equals("Erika Beispiel"), "Aufladung: Name und Zusatzzeile");
    pruefe(p.getPosten().get(2).getDatum().equals(LocalDate.of(2030, 10, 1)) && p.getPosten().get(2).getValuta().equals(LocalDate.of(2030, 10, 2)), "Datum und Valuta");

    // Anschluss an ein Konto mit Umsaetzen
    Auszug m1 = folge("12.10.2030", "11.11.2030", "499,50", "489,50", "20.10.2030 21.10.2030 Markt Beispiel Seeburg DE Visa 10,00-", "489,50");
    Set<String> a1 = new HashSet<String>(Arrays.asList(AuszugRegister.schluessel(a)));
    p = Importplan.berechnen(konto(Long.valueOf(49950), 6, LocalDate.of(2030, 9, 21), LocalDate.of(2030, 10, 11)), Arrays.asList(a, m1), a1);
    pruefe(p.isMoeglich() && p.getNeue().size() == 1 && p.getSchonDa().size() == 1 && p.getPosten().size() == 1,
        "ein Auszug schon eingetragen: nur der neue kommt " + p.getGruende());
    pruefe(p.getStartSaldoCent() == 49950 && p.getEndSaldoCent() == 48950 && !p.isKontoLeer(), "Start ist der Saldo des Kontos, Ende 489,50");
    p = Importplan.berechnen(konto(Long.valueOf(49950), 6, LocalDate.of(2030, 9, 21), LocalDate.of(2030, 10, 11)), Arrays.asList(a), a1);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("schon eingetragen") && p.getPosten().isEmpty(), "alles schon eingetragen: nichts zu tun");

    // Gegenproben: es wird nicht geschrieben
    p = Importplan.berechnen(konto(Long.valueOf(5), 0, null, null), Arrays.asList(a), keine);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("passt nicht") && p.getGruende().get(0).contains("stellen"), "leeres Konto mit fremdem Saldo: nichts wird geschrieben, der Saldo wird nicht still ueberschrieben");
    p = Importplan.berechnen(konto(Long.valueOf(7777), 12, LocalDate.of(2030, 1, 3), LocalDate.of(2030, 9, 10)), Arrays.asList(a), keine);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("passt nicht") && p.getPosten().isEmpty(), "Saldo passt nicht: nichts wird geschrieben");
    p = Importplan.berechnen(konto(Long.valueOf(0), 0, null, null), Arrays.asList(AuszugParser.lesen(AuszugTest.ohne(AuszugTest.zeilen(), "Webshop Beispiel"))), keine);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("Kontrollsumme"), "Auszug mit falscher Kontrollsumme wird nicht eingetragen");
    List<String> mitUnbekannt = new ArrayList<String>(AuszugTest.zeilen());
    mitUnbekannt.add(mitUnbekannt.indexOf("Sonstige Ums\u00e4tze"), "Seltsame neue Zeile der Bank");
    p = Importplan.berechnen(konto(Long.valueOf(0), 0, null, null), Arrays.asList(AuszugParser.lesen(mitUnbekannt)), keine);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("nicht verstanden"), "Auszug mit unbekannter Zeile wird nicht eingetragen");
    Auszug luecke = folge("12.11.2030", "11.12.2030", "489,50", "479,50", "20.11.2030 21.11.2030 Markt Beispiel Seeburg DE Visa 10,00-", "479,50");
    p = Importplan.berechnen(konto(Long.valueOf(0), 0, null, null), Arrays.asList(a, luecke), keine);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("fehlt"), "fehlender Monat: nichts wird geschrieben");
    p = Importplan.berechnen(konto(Long.valueOf(0), 0, null, null), new ArrayList<Auszug>(), keine);
    pruefe(!p.isMoeglich() && p.getGruende().get(0).contains("kein lesbarer"), "ohne Auszug: nichts zu tun");
    Set<String> spaeter = new HashSet<String>(Arrays.asList(AuszugRegister.schluessel(m1)));
    p = Importplan.berechnen(konto(Long.valueOf(0), 0, null, null), Arrays.asList(a, m1), spaeter);
    pruefe(!p.isMoeglich() && p.getGruende().toString().contains("nach einem noch nicht"), "spaeterer Auszug schon da, frueherer nicht: gesperrt " + p.getGruende());

    // Register gegen H2
    Connection c = DriverManager.getConnection("jdbc:h2:mem:importtest;DB_CLOSE_DELAY=-1");
    AuszugRegister r = new AuszugRegister(sql(c));
    pruefe(r.eingetragen(7).isEmpty(), "Register legt die Tabelle an und ist zuerst leer");
    r.merken(7, a, "2030-10-12 10:00:00");
    pruefe(r.eingetragen(7).contains(AuszugRegister.schluessel(a)) && r.eingetragen(7).size() == 1, "eingetragener Auszug steht im Register");
    pruefe(r.eingetragen(8).isEmpty(), "ein anderes Konto hat ein eigenes Register");
    boolean doppelt = false;
    try
    {
      r.merken(7, a, "2030-10-12 10:05:00");
    }
    catch (Exception e)
    {
      doppelt = true;
    }
    pruefe(doppelt, "derselbe Auszug kann nicht zweimal gemerkt werden (Datenbank lehnt ab)");
    r.merken(7, m1, "2030-11-12 10:00:00");
    pruefe(r.eingetragen(7).size() == 2, "zweiter Auszug dazu");
    r.anlegen();
    pruefe(r.eingetragen(7).size() == 2, "erneutes Anlegen der Tabelle loescht nichts");

    // Altbestand: bis Version 0.31 stand der Import im Plugin Banken und Depot-Cash (Tabelle hibbankimport_auszug)
    pruefe(r.eingetragen(9).isEmpty(), "ohne alte Tabelle kein Fehler und nichts eingetragen");
    sql(c).update("create table hibbankimport_auszug (konto_id int not null, von varchar(10) not null, bis varchar(10) not null, "
        + "anzahl int not null, neuer_saldo_cent bigint not null, eingetragen varchar(19) not null, primary key (konto_id, von, bis))");
    sql(c).update("insert into hibbankimport_auszug (konto_id, von, bis, anzahl, neuer_saldo_cent, eingetragen) values (9, ?, ?, 3, 100, '2030-10-13 10:00:00')",
        a.getVon().toString(), a.getBis().toString());
    pruefe(r.eingetragen(9).contains(AuszugRegister.schluessel(a)) && r.eingetragen(9).size() == 1, "Auszug aus der alten Tabelle gilt als eingetragen");
    pruefe(r.eingetragen(8).isEmpty(), "die alte Tabelle gilt nur fuer ihr Konto");
    pruefe(r.eingetragen(7).size() == 2, "die alte Tabelle aendert nichts am Register der anderen Konten");
    r.merken(9, m1, "2030-11-13 10:00:00");
    pruefe(r.eingetragen(9).size() == 2, "alt und neu zusammen");
    c.close();

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("ImportTest: alles in Ordnung");
  }
}
