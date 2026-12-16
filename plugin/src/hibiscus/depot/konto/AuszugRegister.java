package hibiscus.depot.konto;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import hibiscus.depot.store.SqlZugriff;
import hibiscus.depot.store.Tabellen;

/**
 * Merkt sich, welche Auszuege (Konto und Abrechnungszeitraum) schon in ein Konto eingetragen wurden, damit derselbe Auszug nie zweimal
 * eingetragen wird. Die PDF hat keine Referenznummern; der Zeitraum ist der Schluessel. Die Tabelle gehoert dem Plugin (Vorsilbe
 * hibdepot_), sie wird nie geloescht und nie veraendert ausser durch neue Zeilen.
 */
public final class AuszugRegister
{
  private final SqlZugriff sql;

  /** @param sql der Datenbankzugriff. */
  public AuszugRegister(SqlZugriff sql)
  {
    this.sql = sql;
  }

  /** Legt die Tabelle an, falls sie fehlt. Kann beliebig oft aufgerufen werden. */
  public void anlegen() throws Exception
  {
    this.sql.update("create table if not exists hibdepot_auszug ("
        + "konto_id int not null, "
        + "von varchar(10) not null, "
        + "bis varchar(10) not null, "
        + "anzahl int not null, "
        + "neuer_saldo_cent bigint not null, "
        + "eingetragen varchar(19) not null, "
        + "primary key (konto_id, von, bis))");
  }

  /**
   * @param kontoId die Nummer des Kontos in Hibiscus.
   * @return die Zeitraeume (Schluessel "von|bis"), die fuer dieses Konto schon eingetragen sind (auch die, die der fruehere Import
   *         im Plugin "Banken und Depot-Cash" in seiner Tabelle hibbankimport_auszug vermerkt hat).
   */
  public Set<String> eingetragen(int kontoId) throws Exception
  {
    anlegen();
    Set<String> r = new HashSet<String>();
    List<Object[]> rows = this.sql.abfrage("select von, bis from hibdepot_auszug where konto_id = ?", String.valueOf(kontoId));
    for (Object[] row : rows)
      r.add(row[0] + "|" + row[1]);
    // Bis Version 0.31 stand dieser Import im Plugin "Banken und Depot-Cash" (Tabelle hibbankimport_auszug). Wer dort schon Auszuege
    // eingetragen hat, soll sie hier nicht noch einmal eintragen. Die alte Tabelle wird nur gelesen, nie angelegt oder veraendert;
    // gibt es sie nicht, zaehlt das nicht als Fehler.
    // Vorher nachsehen, ob es die Tabelle gibt: ein gescheiterter Befehl wird von Jameica als Fehler protokolliert und verhindert die
    // automatische Sicherung beim Beenden.
    if (!Tabellen.tabelleDa(this.sql, "hibbankimport_auszug"))
      return r;
    try
    {
      for (Object[] row : this.sql.abfrage("select von, bis from hibbankimport_auszug where konto_id = ?", String.valueOf(kontoId)))
        r.add(row[0] + "|" + row[1]);
    }
    catch (Exception e)
    {
      // keine alte Tabelle: nichts zu uebernehmen
    }
    return r;
  }

  /** @return der Schluessel eines Auszugs fuer {@link #eingetragen(int)}. */
  public static String schluessel(Auszug a)
  {
    return a.getVon() + "|" + a.getBis();
  }

  /**
   * Merkt einen eingetragenen Auszug.
   * @param kontoId die Nummer des Kontos in Hibiscus.
   * @param a der Auszug.
   * @param jetzt Zeitpunkt des Eintragens als Text (JJJJ-MM-TT hh:mm:ss).
   */
  public void merken(int kontoId, Auszug a, String jetzt) throws Exception
  {
    anlegen();
    this.sql.update("insert into hibdepot_auszug (konto_id, von, bis, anzahl, neuer_saldo_cent, eingetragen) values (?, ?, ?, ?, ?, ?)",
        String.valueOf(kontoId), a.getVon().toString(), a.getBis().toString(), String.valueOf(a.getBuchungen().size()),
        String.valueOf(a.getNeuerSaldoCent()), jetzt);
  }
}
