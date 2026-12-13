package hibiscus.depot.store;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Position;

/**
 * Speichert Staende (Abrufe) eines Depots in zwei eigenen Tabellen. Ein Stand besteht aus Kopfdaten
 * (Tabelle hibdepot_stand) und seinen Positionen (Tabelle hibdepot_position).
 *
 * Regeln:
 * - Pro Konto und Kalendertag bleibt nur der letzte Abruf erhalten; ein zweiter Abruf am selben Tag ersetzt den ersten.
 *   Der neue Stand wird zuerst vollstaendig geschrieben, erst danach der alte geloescht. Bricht etwas ab,
 *   gibt es hoechstens zwei Staende fuer den Tag, aber keinen Verlust.
 * - Es wird nichts geschaetzt oder aufgefuellt: Positionen ohne Kurswert werden ohne Wert gespeichert.
 * - Daten und Zeiten stehen als Text (yyyy-MM-dd und yyyy-MM-dd HH:mm:ss), damit sie auf jeder Datenbank
 *   gleich sortieren und das Cockpit sie ohne Umwandlung lesen kann.
 */
public class DepotSpeicher
{
  private final static String ZEIT = "yyyy-MM-dd HH:mm:ss";
  private final static String TAG = "yyyy-MM-dd";

  private final SqlZugriff sql;

  /**
   * @param sql der Datenbankzugriff.
   */
  public DepotSpeicher(SqlZugriff sql)
  {
    this.sql = sql;
  }

  /**
   * Legt die Tabellen an, falls sie fehlen. Kann beliebig oft aufgerufen werden.
   * @throws Exception
   */
  public void anlegen() throws Exception
  {
    this.sql.update("create table if not exists hibdepot_stand ("
        + "id varchar(36) not null, "
        + "konto_id int not null, "
        + "tag varchar(10) not null, "
        + "abgerufen varchar(19) not null, "
        + "bank_zeit varchar(19), "
        + "quelle varchar(30), "
        + "waehrung varchar(3), "
        + "summe decimal(24,6), "
        + "anzahl int not null, "
        + "ohne_kurs int not null, "
        + "primary key (id))");

    this.sql.update("create table if not exists hibdepot_position ("
        + "id varchar(36) not null, "
        + "stand_id varchar(36) not null, "
        + "nr int not null, "
        + "isin varchar(12), "
        + "wkn varchar(10), "
        + "name varchar(255), "
        + "stueck decimal(24,6), "
        + "bestandsart varchar(20), "
        + "kurs decimal(24,6), "
        + "kurs_einheit varchar(10), "
        + "kurs_zeit varchar(19), "
        + "kurs_art varchar(255), "
        + "wert decimal(24,6), "
        + "waehrung varchar(3), "
        + "primary key (id))");
  }

  /**
   * Speichert einen Abruf als neuen Stand und ersetzt einen frueheren Stand desselben Kontos und Tages.
   * @param kontoId die ID des Hibiscus-Kontos.
   * @param abgerufen Zeitpunkt des Abrufs nach der Uhr des Rechners.
   * @param bankZeit Zeitpunkt der Aufstellung laut Bank, kann null sein.
   * @param quelle die Quelle, z.B. "FinTS".
   * @param positionen die Positionen.
   * @return die Kopfdaten des gespeicherten Standes.
   * @throws Exception
   */
  public StandInfo speichern(int kontoId, Date abgerufen, Date bankZeit, String quelle, List<Position> positionen) throws Exception
  {
    String id = UUID.randomUUID().toString();
    String tag = new SimpleDateFormat(TAG).format(abgerufen);
    BigDecimal summe = Auswertung.summe(positionen);
    String waehrung = Auswertung.waehrung(positionen);
    int ohneKurs = Auswertung.ohneKurs(positionen);

    this.sql.update("insert into hibdepot_stand (id,konto_id,tag,abgerufen,bank_zeit,quelle,waehrung,summe,anzahl,ohne_kurs) "
        + "values (?, cast(? as int), ?, ?, ?, ?, ?, cast(? as decimal(24,6)), cast(? as int), cast(? as int))",
        id, String.valueOf(kontoId), tag, zeit(abgerufen), zeit(bankZeit), quelle, waehrung,
        zahl(summe), String.valueOf(positionen.size()), String.valueOf(ohneKurs));

    int nr = 0;
    for (Position p : positionen)
    {
      this.sql.update("insert into hibdepot_position (id,stand_id,nr,isin,wkn,name,stueck,bestandsart,kurs,kurs_einheit,kurs_zeit,kurs_art,wert,waehrung) "
          + "values (?, ?, cast(? as int), ?, ?, ?, cast(? as decimal(24,6)), ?, cast(? as decimal(24,6)), ?, ?, ?, cast(? as decimal(24,6)), ?)",
          UUID.randomUUID().toString(), id, String.valueOf(nr++), p.getIsin(), p.getWkn(), p.getName(),
          zahl(p.getStueck()), p.getBestandsart(), zahl(p.getKurs()), p.getKursEinheit(), zeit(p.getKursZeit()),
          p.getKursArt(), zahl(p.getWert()), p.getWertWaehrung());
    }

    // Erst jetzt die frueheren Staende desselben Tages entfernen.
    this.sql.update("delete from hibdepot_position where stand_id in "
        + "(select id from hibdepot_stand where konto_id = cast(? as int) and tag = ? and id <> ?)",
        String.valueOf(kontoId), tag, id);
    this.sql.update("delete from hibdepot_stand where konto_id = cast(? as int) and tag = ? and id <> ?",
        String.valueOf(kontoId), tag, id);

    StandInfo info = new StandInfo();
    info.setId(id);
    info.setKontoId(kontoId);
    info.setTag(tag);
    info.setAbgerufen(abgerufen);
    info.setBankZeit(bankZeit);
    info.setQuelle(quelle);
    info.setWaehrung(waehrung);
    info.setSumme(summe);
    info.setAnzahl(positionen.size());
    info.setOhneKurs(ohneKurs);
    return info;
  }

  /**
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return alle gespeicherten Staende des Kontos, der neueste zuerst.
   * @throws Exception
   */
  public List<StandInfo> staende(int kontoId) throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select id,konto_id,tag,abgerufen,bank_zeit,quelle,waehrung,summe,anzahl,ohne_kurs "
        + "from hibdepot_stand where konto_id = cast(? as int) order by abgerufen desc", String.valueOf(kontoId));
    List<StandInfo> result = new ArrayList<StandInfo>();
    for (Object[] r : rows)
    {
      StandInfo s = new StandInfo();
      s.setId(text(r[0]));
      s.setKontoId(((Number) r[1]).intValue());
      s.setTag(text(r[2]));
      s.setAbgerufen(zeit(text(r[3])));
      s.setBankZeit(zeit(text(r[4])));
      s.setQuelle(text(r[5]));
      s.setWaehrung(text(r[6]));
      s.setSumme(zahl(r[7]));
      s.setAnzahl(((Number) r[8]).intValue());
      s.setOhneKurs(((Number) r[9]).intValue());
      result.add(s);
    }
    return result;
  }

  /**
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return der neueste Stand oder null, wenn es keinen gibt.
   * @throws Exception
   */
  public StandInfo neuester(int kontoId) throws Exception
  {
    List<StandInfo> list = staende(kontoId);
    return list.size() > 0 ? list.get(0) : null;
  }

  /**
   * Laedt die Positionen eines Standes in der gespeicherten Reihenfolge. Die Anteile sind noch nicht gesetzt
   * (siehe {@link Auswertung#setzeAnteile(List)}).
   * @param stand der Stand.
   * @return die Positionen.
   * @throws Exception
   */
  public List<Position> positionen(StandInfo stand) throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select isin,wkn,name,stueck,bestandsart,kurs,kurs_einheit,kurs_zeit,kurs_art,wert,waehrung "
        + "from hibdepot_position where stand_id = ? order by nr", stand.getId());
    List<Position> result = new ArrayList<Position>();
    for (Object[] r : rows)
    {
      Position p = new Position();
      p.setIsin(text(r[0]));
      p.setWkn(text(r[1]));
      p.setName(text(r[2]));
      p.setStueck(zahl(r[3]));
      p.setBestandsart(text(r[4]));
      p.setKurs(zahl(r[5]));
      p.setKursEinheit(text(r[6]));
      p.setKursZeit(zeit(text(r[7])));
      p.setKursArt(text(r[8]));
      p.setWert(zahl(r[9]));
      p.setWertWaehrung(text(r[10]));
      p.setStichtag(stand.getBankZeit());
      p.setQuelle(stand.getQuelle());
      result.add(p);
    }
    return result;
  }

  private static String zeit(Date d)
  {
    return d == null ? null : new SimpleDateFormat(ZEIT).format(d);
  }

  private static Date zeit(String s) throws ParseException
  {
    return (s == null || s.length() == 0) ? null : new SimpleDateFormat(ZEIT).parse(s);
  }

  private static String zahl(BigDecimal b)
  {
    return b == null ? null : b.toPlainString();
  }

  private static BigDecimal zahl(Object o)
  {
    return o == null ? null : new BigDecimal(o.toString());
  }

  private static String text(Object o)
  {
    return o == null ? null : o.toString();
  }
}
