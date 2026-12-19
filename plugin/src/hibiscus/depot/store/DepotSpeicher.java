package hibiscus.depot.store;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.Aufteilung;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.DepotStand;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.FlexBericht;
import hibiscus.depot.model.Klassen;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Papier;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Rueckrechnung;
import hibiscus.depot.model.SpiegelZuordnung;
import hibiscus.depot.model.StandPunkt;
import hibiscus.depot.model.Tageskurve;
import hibiscus.depot.model.CsvQuelle;
import hibiscus.depot.model.CsvRechner;
import hibiscus.depot.model.CsvBuchung;
import hibiscus.depot.model.Umsatz;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.kurse.Kerzen;
import hibiscus.depot.kurse.YahooQuelle;

/**
 * Speichert Staende (Abrufe) eines Depots in zwei eigenen Tabellen. Ein Stand besteht aus Kopfdaten
 * (Tabelle hibdepot_stand) und seinen Positionen (Tabelle hibdepot_position).
 *
 * Regeln:
 * - Pro Konto und Kalendertag bleibt nur der letzte Abruf erhalten; ein zweiter Abruf am selben Tag ersetzt den ersten.
 *   Der neue Stand wird zuerst vollstaendig geschrieben, erst danach der alte geloescht. Bricht etwas ab,
 *   gibt es hoechstens zwei Staende fuer den Tag, aber keinen Verlust.
 * - Es wird nichts geschaetzt oder aufgefuellt: Positionen ohne Kurswert werden ohne Wert gespeichert.
 * - Staende von Hand (Quelle "Hand", nur Summe, keine Positionen) und Nachtraege (rueckgerechnete Staende, Quelle
 *   "Nachtrag") ersetzen nie einen echten Abruf desselben Tages;
 *   ein echter Abruf ersetzt dagegen einen Nachtrag.
 * - Importierte Umsaetze (Tabelle hibdepot_umsatz) und Kurse (hibdepot_kurs) liegen daneben; sie sind keine
 *   Buchungen und erscheinen nirgends in der Umsatzliste von Hibiscus.
 * - Daten und Zeiten stehen als Text (yyyy-MM-dd und yyyy-MM-dd HH:mm:ss), damit sie auf jeder Datenbank
 *   gleich sortieren und das Cockpit sie ohne Umwandlung lesen kann.
 */
public class DepotSpeicher
{
  private final static String ZEIT = "yyyy-MM-dd HH:mm:ss";
  private final static String TAG = "yyyy-MM-dd";

  /** Quelle der rueckgerechneten Staende. */
  public final static String QUELLE_NACHTRAG = "Nachtrag";

  /** Quelle eines Standes, den der Benutzer von Hand eingetragen hat (nur Summe, ohne Positionen). */
  public final static String QUELLE_HAND = "Hand";

  /** Quelle der von Hand eingegebenen Kurse; sie werden von Kursquellen nie ueberschrieben. */
  public final static String QUELLE_MANUELL = "Manuell";
  /** Quelle der Kurse, die aus einem Flex-Bericht von Interactive Brokers stammen (in Euro umgerechnet). */
  public final static String QUELLE_IBKR_KURS = "Interactive Brokers";
  /** Kennung in {@code hibdepot_symbol} fuer eine von Hand eingetragene WKN (kein Kursquellen-Symbol). */
  public final static String QUELLE_WKN = "WKN";

  private final SqlZugriff sql;
  /** Nummern der Depots, die nicht erscheinen sollen (deaktivierte Hibiscus-Konten). Ihre Daten bleiben gespeichert. */
  private java.util.Set<Integer> ausgeblendet = new java.util.HashSet<Integer>();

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
        + "bargeld decimal(24,6), "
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
        + "einstand decimal(24,6), "
        + "einstand_einheit varchar(10), "
        + "klasse varchar(30), "
        + "primary key (id))");

    // Tabellen aus fruehen Versionen haben die Spalten fuer den Einstandskurs noch nicht.
    try
    {
      this.sql.abfrage("select einstand, einstand_einheit from hibdepot_position where 1 = 0");
    }
    catch (Exception e)
    {
      this.sql.update("alter table hibdepot_position add column einstand decimal(24,6)");
      this.sql.update("alter table hibdepot_position add column einstand_einheit varchar(10)");
    }
    // Die Anlageklasse (Version 0.20) steht erst in neueren Tabellen.
    try
    {
      this.sql.abfrage("select klasse from hibdepot_position where 1 = 0");
    }
    catch (Exception e)
    {
      this.sql.update("alter table hibdepot_position add column klasse varchar(30)");
    }
    // Das Bargeld je Stand (Version 0.25) steht erst in neueren Tabellen; fuer die alten Staende wird es aus den Positionen nachgetragen.
    try
    {
      this.sql.abfrage("select bargeld from hibdepot_stand where 1 = 0");
    }
    catch (Exception e)
    {
      this.sql.update("alter table hibdepot_stand add column bargeld decimal(24,6)");
    }

    this.sql.update("create table if not exists hibdepot_depot ("
        + "id int not null, "
        + "name varchar(100) not null, "
        + "bank varchar(60), "
        + "quelle varchar(20) not null, "
        + "waehrung varchar(3), "
        + "erfasst varchar(19), "
        + "primary key (id))");

    this.sql.update("create table if not exists hibdepot_umsatz ("
        + "id varchar(36) not null, "
        + "konto_id int not null, "
        + "schluessel varchar(200) not null, "
        + "tag varchar(10) not null, "
        + "isin varchar(12), "
        + "wkn varchar(10), "
        + "name varchar(255), "
        + "art varchar(10), "
        + "aenderung decimal(24,6), "
        + "kurs decimal(24,6), "
        + "kurs_einheit varchar(10), "
        + "kurswert decimal(24,6), "
        + "waehrung varchar(3), "
        + "ordernummer varchar(30), "
        + "primary key (id))");

    this.sql.update("create table if not exists hibdepot_kurs ("
        + "id varchar(36) not null, "
        + "isin varchar(12) not null, "
        + "tag varchar(10) not null, "
        + "kurs decimal(24,6) not null, "
        + "einheit varchar(10), "
        + "quelle varchar(60), "
        + "erfasst varchar(19), "
        + "primary key (id))");

    this.sql.update("create table if not exists hibdepot_symbol ("
        + "id varchar(36) not null, "
        + "isin varchar(12) not null, "
        + "quelle varchar(60) not null, "
        + "symbol varchar(40) not null, "
        + "erfasst varchar(19), "
        + "primary key (id))");

    // Die Anlageklasse eines Papiers, vom Benutzer gewaehlt ("Manuell") oder von Yahoo gemeldet ("Yahoo"); je Papier und Quelle eine Zeile.
    this.sql.update("create table if not exists hibdepot_klasse ("
        + "id varchar(36) not null, "
        + "schluessel varchar(255) not null, "
        + "klasse varchar(30) not null, "
        + "quelle varchar(10) not null, "
        + "erfasst varchar(19), "
        + "primary key (id))");

    // Die Zeilen der CSV-Exporte von Trade Republic und Bitpanda (nur, was fuer Bestand und Bargeld gebraucht wird; keine Namen oder IBAN von Gegenparteien).
    this.sql.update("create table if not exists hibdepot_csv_buchung ("
        + "id varchar(36) not null, "
        + "konto_id int not null, "
        + "transaktion varchar(200) not null, "
        + "tag varchar(10) not null, "
        + "zeit varchar(30), "
        + "kategorie varchar(20), "
        + "art varchar(40), "
        + "klasse varchar(20), "
        + "name varchar(255), "
        + "symbol varchar(60), "
        + "schluessel varchar(12), "
        + "stueck decimal(28,10), "
        + "kurs decimal(28,10), "
        + "einstand decimal(24,6), "
        + "betrag decimal(24,6), "
        + "gebuehr decimal(24,6), "
        + "steuer decimal(24,6), "
        + "primary key (id))");

    // Welches Konto in Hibiscus den Absolutwert (Cash oder Depotwert) eines Depots als Saldo bekommt (Version 0.39). Cockpit und "Banken und Depot-Cash"
    // lesen diese Tabelle nur und zaehlen die Konten darin nicht noch einmal (Tabellenvertrag: depot_id, art, konto_id).
    this.sql.update("create table if not exists hibdepot_spiegel ("
        + "depot_id int not null, "
        + "art varchar(5) not null, "
        + "konto_id int not null, "
        + "primary key (depot_id, art))");

    // Tageskerzen fuer die Analyse (nach 1.0): nur oeffentliche Marktdaten je Symbol, ein Zwischenspeicher fuer Yahoo. Andere Plugins lesen sie nicht.
    this.sql.update("create table if not exists hibdepot_kerze ("
        + "symbol varchar(40) not null, "
        + "tag varchar(10) not null, "
        + "offen decimal(28,10), "
        + "hoch decimal(28,10), "
        + "tief decimal(28,10), "
        + "schluss decimal(28,10) not null, "
        + "volumen decimal(24,0), "
        + "erfasst varchar(19), "
        + "primary key (symbol, tag))");
    this.sql.update("create table if not exists hibdepot_kerzeninfo ("
        + "symbol varchar(40) not null, "
        + "name varchar(200), "
        + "waehrung varchar(10), "
        + "boerse varchar(100), "
        + "erfasst varchar(19), "
        + "primary key (symbol))");

    // Ohne Indizes sucht jede Abfrage die ganze Tabelle durch; das Speichern vieler Kurse und die Tageskurve werden dann sehr langsam.
    index("hibdepot_kurs_isin_tag", "hibdepot_kurs", "isin, tag");
    index("hibdepot_umsatz_konto", "hibdepot_umsatz", "konto_id");
    index("hibdepot_stand_konto_tag", "hibdepot_stand", "konto_id, tag");
    index("hibdepot_position_stand", "hibdepot_position", "stand_id");
    index("hibdepot_csv_buchung_konto", "hibdepot_csv_buchung", "konto_id, transaktion");
    index("hibdepot_klasse_schluessel", "hibdepot_klasse", "schluessel");

    // Trade Republic war bis Version 0.16 ein Platzhalter mit der Quelle "Manuell"; seit 0.19 wird es aus einer CSV-Datei befuellt.
    this.sql.update("update hibdepot_depot set quelle = ? where id = cast(? as int) and quelle = ?",
        Depot.QUELLE_CSV, String.valueOf(Depot.ID_TRADE_REPUBLIC), Depot.QUELLE_MANUELL);

    bargeldNachtragen();
  }

  /**
   * Traegt bei Staenden mit Positionen, die noch keine Angabe zum Bargeld haben (gespeichert vor Version 0.25), das Bargeld nach: die Summe
   * der Bargeld-Zeilen unter den Positionen (siehe {@link Klassen#istBargeld(Position)}), 0, wenn es keine gibt. Ein Stand ohne Positionen
   * (von Hand, Bericht nur mit Nettovermoegen) bleibt ohne Angabe, denn dort laesst sich das Bargeld nicht trennen. Ein zweiter Lauf
   * findet nichts mehr und kostet eine Abfrage.
   */
  private void bargeldNachtragen() throws Exception
  {
    Map<String, String> waehrung = new java.util.LinkedHashMap<String, String>();
    Map<String, List<Position>> positionen = new java.util.HashMap<String, List<Position>>();
    for (Object[] r : this.sql.abfrage("select id, waehrung from hibdepot_stand where bargeld is null and anzahl > 0"))
    {
      waehrung.put(text(r[0]), text(r[1]));
      positionen.put(text(r[0]), new ArrayList<Position>());
    }
    if (waehrung.isEmpty())
      return;
    for (Object[] r : this.sql.abfrage("select p.stand_id, p.name, p.klasse, p.wert, p.waehrung from hibdepot_position p, hibdepot_stand s "
        + "where p.stand_id = s.id and s.bargeld is null and s.anzahl > 0"))
    {
      List<Position> l = positionen.get(text(r[0]));
      if (l == null)
        continue;
      Position p = new Position();
      p.setName(text(r[1]));
      p.setKlasse(text(r[2]));
      p.setWert(zahl(r[3]));
      p.setWertWaehrung(text(r[4]));
      l.add(p);
    }
    for (Map.Entry<String, String> e : waehrung.entrySet())
    {
      BigDecimal b = Auswertung.bargeld(positionen.get(e.getKey()), e.getValue());
      this.sql.update("update hibdepot_stand set bargeld = cast(? as decimal(24,6)) where id = ?", zahl(b), e.getKey());
    }
  }

  /**
   * Legt einen Index an, wenn es ihn noch nicht gibt. Klappt das nicht (die Datenbank kennt "if not exists" nicht oder es gibt den
   * Index schon), bleibt alles wie es war; es ist nur eine Beschleunigung.
   */
  private void index(String name, String tabelle, String spalten)
  {
    try
    {
      this.sql.update("create index if not exists " + name + " on " + tabelle + " (" + spalten + ")");
    }
    catch (Exception e)
    {
      try
      {
        this.sql.update("create index " + name + " on " + tabelle + " (" + spalten + ")");
      }
      catch (Exception e2)
      {
        // vorhanden oder nicht unterstuetzt: egal
      }
    }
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
    String tag = new SimpleDateFormat(TAG).format(abgerufen);
    return schreibeStand(kontoId, tag, abgerufen, bankZeit, quelle, positionen);
  }

  /**
   * Speichert einen rueckgerechneten Stand (Nachtrag) fuer einen vergangenen Tag. Gibt es fuer diesen Tag schon
   * einen echten Abruf, wird nichts geschrieben. Ein frueherer Nachtrag desselben Tages wird ersetzt.
   * @param kontoId die ID des Hibiscus-Kontos.
   * @param tag der Stichtag.
   * @param positionen die Positionen.
   * @return die Kopfdaten des gespeicherten Standes oder null, wenn es fuer den Tag schon einen echten Abruf gibt.
   * @throws Exception
   */
  public StandInfo speichernNachtrag(int kontoId, Date tag, List<Position> positionen) throws Exception
  {
    String t = new SimpleDateFormat(TAG).format(tag);
    List<Object[]> echt = this.sql.abfrage("select id from hibdepot_stand where konto_id = cast(? as int) and tag = ? and quelle <> ?",
        String.valueOf(kontoId), t, QUELLE_NACHTRAG);
    if (echt.size() > 0)
      return null;
    return schreibeStand(kontoId, t, new Date(), tag, QUELLE_NACHTRAG, positionen);
  }

  /**
   * Speichert einen Stand, den der Benutzer von Hand eingetragen hat (nur Tag und Summe in Euro, keine Positionen).
   * Gibt es fuer den Tag schon einen echten Abruf, wird nichts geschrieben. Ein Nachtrag oder ein frueherer Stand von
   * Hand desselben Tages wird ersetzt.
   * @param kontoId die Nummer des Depots.
   * @param tag der Tag.
   * @param summe die Depotsumme in Euro, nicht negativ.
   * @return die Kopfdaten des gespeicherten Standes oder null, wenn es fuer den Tag schon einen echten Abruf gibt.
   * @throws Exception bei ungueltiger Summe oder wenn die Datenbank nicht antwortet.
   */
  public StandInfo speichernHand(int kontoId, Date tag, BigDecimal summe) throws Exception
  {
    if (tag == null)
      throw new IllegalArgumentException("Es fehlt der Tag.");
    if (summe == null || summe.signum() < 0)
      throw new IllegalArgumentException("Die Summe muss eine Zahl ab 0 sein.");
    String t = new SimpleDateFormat(TAG).format(tag);
    for (Object[] r : this.sql.abfrage("select quelle from hibdepot_stand where konto_id = cast(? as int) and tag = ?",
        String.valueOf(kontoId), t))
    {
      if (istEchterAbruf(text(r[0])))
        return null;
    }
    String id = UUID.randomUUID().toString();
    Date jetzt = new Date();
    BigDecimal gerundet = summe.setScale(2, java.math.RoundingMode.HALF_UP);
    this.sql.update("insert into hibdepot_stand (id,konto_id,tag,abgerufen,bank_zeit,quelle,waehrung,summe,anzahl,ohne_kurs) "
        + "values (?, cast(? as int), ?, ?, ?, ?, ?, cast(? as decimal(24,6)), cast(? as int), cast(? as int))",
        id, String.valueOf(kontoId), t, zeit(jetzt), null, QUELLE_HAND, "EUR", zahl(gerundet), "0", "0");
    this.sql.update("delete from hibdepot_stand where konto_id = cast(? as int) and tag = ? and id <> ?",
        String.valueOf(kontoId), t, id);

    StandInfo info = new StandInfo();
    info.setId(id);
    info.setKontoId(kontoId);
    info.setTag(t);
    info.setAbgerufen(jetzt);
    info.setQuelle(QUELLE_HAND);
    info.setWaehrung("EUR");
    info.setSumme(gerundet);
    info.setAnzahl(0);
    info.setOhneKurs(0);
    return info;
  }

  /**
   * Loescht einen Nachtrag oder einen Stand von Hand samt seinen Positionen. Ein echter Abruf wird nie geloescht.
   * @param standId die Kennung des Standes.
   * @return true, wenn der Stand geloescht wurde; false, wenn es ihn nicht gibt oder er ein echter Abruf ist.
   * @throws Exception
   */
  public boolean standLoeschen(String standId) throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select quelle from hibdepot_stand where id = ?", standId);
    if (rows.size() == 0 || istEchterAbruf(text(rows.get(0)[0])))
      return false;
    this.sql.update("delete from hibdepot_position where stand_id = ?", standId);
    this.sql.update("delete from hibdepot_stand where id = ?", standId);
    return true;
  }

  /**
   * Speichert die Berichtstage eines Flex-Berichts von Interactive Brokers als Staende der Quelle "Flex". Stichtag ist der
   * Berichtstag, nicht der Tag des Abrufs. Die Summe ist das Nettovermoegen laut Bericht (die Positionen sind in der
   * Basiswaehrung bewertet und ergeben mit der Zeile fuer Bargeld dieselbe Summe). Ein Tag ohne Positionen ersetzt nie
   * einen echten Stand desselben Tages: Hat der Bericht nur das Nettovermoegen und es gibt schon einen Stand mit
   * Positionen, bleibt dieser.
   * @param depotId die Nummer des Depots.
   * @param abgerufen Zeitpunkt des Abrufs.
   * @param bericht der gelesene Bericht.
   * @return die Kopfdaten der geschriebenen Staende, der aelteste Tag zuerst.
   * @throws Exception
   */
  public List<StandInfo> speichernFlex(int depotId, Date abgerufen, FlexBericht bericht) throws Exception
  {
    List<StandInfo> result = new ArrayList<StandInfo>();
    for (FlexBericht.Tag t : bericht.getTage())
    {
      String tag = new SimpleDateFormat(TAG).format(t.getTag());
      if (t.getPositionen().size() == 0)
      {
        boolean echt = false;
        for (Object[] r : this.sql.abfrage("select quelle from hibdepot_stand where konto_id = cast(? as int) and tag = ?",
            String.valueOf(depotId), tag))
        {
          if (istEchterAbruf(text(r[0])))
            echt = true;
        }
        if (echt)
          continue;
      }
      result.add(schreibeStand(depotId, tag, abgerufen, t.getTag(), Depot.QUELLE_FLEX, t.getPositionen(), t.getNettovermoegen(), t.getWaehrung(),
          t.getBargeld()));
      kurseAusFlex(t.getTag(), t.getPositionen());
      for (Position p : t.getPositionen())
      {
        Anlageklasse k = Anlageklasse.ausName(p.getKlasse());
        if (k != null && !k.istUnbekannt() && k != Anlageklasse.BARGELD)
          klasseAusFlexSpeichern(Klassen.schluessel(p), k);
      }
    }
    return result;
  }

  /**
   * Merkt sich die Kurse der Positionen eines Flex-Berichts (in Euro je Stueck), damit der Kursverlauf der Papiere mit jedem Abruf
   * waechst. Gespeichert wird nur, wenn der Bericht in Euro rechnet; ein schon vorhandener Kurs einer anderen Quelle (Yahoo, von
   * Hand) bleibt unberuehrt. Ein Fehler hier laesst den gespeicherten Stand nicht scheitern.
   */
  private void kurseAusFlex(Date tag, List<Position> positionen)
  {
    try
    {
      List<Kurs> kurse = new ArrayList<Kurs>();
      for (Position p : positionen)
      {
        if (p.getKursEuro() == null || p.getKursEuro().signum() <= 0 || !"EUR".equals(p.getWertWaehrung()))
          continue;
        String schluessel = Kurs.schluessel(p.getIsin(), p.getName());
        if (schluessel == null)
          continue;
        Kurs k = new Kurs();
        k.setIsin(schluessel);
        k.setTag(tag);
        k.setKurs(p.getKursEuro());
        k.setEinheit("EUR");
        k.setQuelle(QUELLE_IBKR_KURS);
        kurse.add(k);
      }
      for (Kurs k : kurse)
      {
        boolean fremd = false;
        for (Object[] r : this.sql.abfrage("select quelle from hibdepot_kurs where isin = ? and tag = ?", k.getIsin(), new SimpleDateFormat(TAG).format(k.getTag())))
        {
          if (!QUELLE_IBKR_KURS.equals(text(r[0])))
            fremd = true;
        }
        if (!fremd)
          kursSpeichern(k);
      }
    }
    catch (Exception e)
    {
      // Die Kurse sind eine Zugabe; der Stand ist schon gespeichert.
    }
  }

  /**
   * Speichert Zeilen aus dem CSV-Export einer Bank (Trade Republic, Bitpanda). Eine Zeile, deren Transaktionskennung schon gespeichert ist, wird
   * uebersprungen, so dass dieselbe oder eine ueberlappende Datei mehrfach importiert werden kann.
   * @param depotId die Nummer des Depots.
   * @param buchungen die Zeilen.
   * @return die Zahl der neu gespeicherten Zeilen.
   * @throws Exception
   */
  public int csvBuchungenSpeichern(int depotId, List<CsvBuchung> buchungen) throws Exception
  {
    java.util.Set<String> bekannt = new java.util.HashSet<String>();
    for (Object[] r : this.sql.abfrage("select transaktion from hibdepot_csv_buchung where konto_id = cast(? as int)", String.valueOf(depotId)))
      bekannt.add(text(r[0]));
    int neu = 0;
    for (CsvBuchung b : buchungen)
    {
      if (!bekannt.add(b.getTransaktion()))
        continue;
      this.sql.update("insert into hibdepot_csv_buchung (id,konto_id,transaktion,tag,zeit,kategorie,art,klasse,name,symbol,schluessel,stueck,kurs,einstand,betrag,gebuehr,steuer) "
          + "values (?, cast(? as int), ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as decimal(28,10)), cast(? as decimal(28,10)), cast(? as decimal(24,6)), "
          + "cast(? as decimal(24,6)), cast(? as decimal(24,6)), cast(? as decimal(24,6)))",
          UUID.randomUUID().toString(), String.valueOf(depotId), b.getTransaktion(), new SimpleDateFormat(TAG).format(b.getTag()), b.getZeit(),
          b.getKategorie(), b.getArt(), b.getKlasse(), b.getName(), b.getSymbol(), b.getSchluessel(), zahl(b.getStueck()), zahl(b.getKurs()),
          zahl(b.getEinstand()), zahl(b.getBetrag()), zahl(b.getGebuehr()), zahl(b.getSteuer()));
      ++neu;
    }
    return neu;
  }

  /**
   * @param depotId die Nummer des Depots.
   * @return alle gespeicherten Zeilen des Exports dieses Depots, nach Tag und Zeit aufsteigend.
   * @throws Exception
   */
  public List<CsvBuchung> csvBuchungen(int depotId) throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select transaktion,tag,zeit,kategorie,art,klasse,name,symbol,schluessel,stueck,kurs,einstand,betrag,gebuehr,steuer "
        + "from hibdepot_csv_buchung where konto_id = cast(? as int) order by tag, zeit, transaktion", String.valueOf(depotId));
    List<CsvBuchung> result = new ArrayList<CsvBuchung>();
    for (Object[] r : rows)
    {
      CsvBuchung b = new CsvBuchung();
      b.setTransaktion(text(r[0]));
      b.setTag(new SimpleDateFormat(TAG).parse(text(r[1])));
      b.setZeit(text(r[2]));
      b.setKategorie(text(r[3]));
      b.setArt(text(r[4]));
      b.setKlasse(text(r[5]));
      b.setName(text(r[6]));
      b.setSymbol(text(r[7]));
      b.setSchluessel(text(r[8]));
      b.setStueck(zahl(r[9]));
      b.setKurs(zahl(r[10]));
      b.setEinstand(zahl(r[11]));
      b.setBetrag(zahl(r[12]));
      b.setGebuehr(zahl(r[13]));
      b.setSteuer(zahl(r[14]));
      result.add(b);
    }
    return result;
  }

  /**
   * Speichert die berechneten Tage eines CSV-Depots (Trade Republic, Bitpanda) als Staende der Quelle "CSV" (jeder mit seinen Positionen) und
   * entfernt Staende der Quelle "CSV", die nach der neuen Rechnung nicht mehr vorkommen. Ein Stand von Hand oder ein Nachtrag
   * an einem anderen Tag bleibt. Ein Stand am selben Tag wird ersetzt.
   * @param depotId die Nummer des Depots.
   * @param abgerufen Zeitpunkt der Berechnung.
   * @param bericht die berechneten Tage.
   * @return die Kopfdaten der geschriebenen Staende, der aelteste Tag zuerst.
   * @throws Exception
   */
  public List<StandInfo> speichernCsv(int depotId, Date abgerufen, FlexBericht bericht) throws Exception
  {
    List<StandInfo> result = new ArrayList<StandInfo>();
    java.util.Set<String> neu = new java.util.HashSet<String>();
    for (FlexBericht.Tag t : bericht.getTage())
    {
      String tag = new SimpleDateFormat(TAG).format(t.getTag());
      neu.add(tag);
      result.add(schreibeStand(depotId, tag, abgerufen, t.getTag(), Depot.QUELLE_CSV, t.getPositionen(), t.getNettovermoegen(), t.getWaehrung()));
    }
    for (StandInfo s : staende(depotId))
    {
      if (Depot.QUELLE_CSV.equals(s.getQuelle()) && !neu.contains(s.getTag()))
      {
        this.sql.update("delete from hibdepot_position where stand_id = ?", s.getId());
        this.sql.update("delete from hibdepot_stand where id = ?", s.getId());
      }
    }
    return result;
  }

  /** Das Ergebnis von {@link DepotSpeicher#csvNeuBewerten(int, Date)}. */
  public static class CsvLauf
  {
    /** Was berechnet wurde, mit den Hinweisen der Rechnung. */
    public final FlexBericht bericht;
    /** Die geschriebenen Staende. */
    public final List<StandInfo> staende;
    /** Zahl der gespeicherten Zeilen des Exports, die in die Rechnung eingingen. */
    public final int buchungen;

    CsvLauf(FlexBericht bericht, List<StandInfo> staende, int buchungen)
    {
      this.bericht = bericht;
      this.staende = staende;
      this.buchungen = buchungen;
    }
  }

  /**
   * Rechnet ein CSV-Depot (Trade Republic, Bitpanda) aus allen gespeicherten Zeilen neu, bewertet es mit den neuesten bekannten Kursen und speichert die
   * Staende (siehe {@link CsvRechner}). Merkt sich ausserdem fuer Kryptowerte das Symbol "KUERZEL-EUR" fuer den Kursabruf,
   * wenn noch keines gespeichert ist.
   * @param depotId die Nummer des Depots.
   * @param jetzt der Zeitpunkt der Berechnung; sein Tag ist der Tag des neuesten Standes.
   * @return das Ergebnis.
   * @throws Exception wenn das Depot nicht aus einer CSV-Datei befuellt wird oder der Speicher einen Fehler meldet.
   */
  public CsvLauf csvNeuBewerten(int depotId, Date jetzt) throws Exception
  {
    CsvQuelle quelle = CsvQuelle.fuer(depotId);
    if (quelle == null)
      throw new IllegalArgumentException("Dieses Depot wird nicht aus einer CSV-Datei bef\u00fcllt.");
    List<CsvBuchung> alle = csvBuchungen(depotId);
    Map<String, String> krypto = CsvRechner.kryptoKuerzel(alle);
    if (krypto.size() > 0)
    {
      Map<String, String> vorhanden = symbole(YahooQuelle.NAME);
      for (Map.Entry<String, String> e : krypto.entrySet())
      {
        if (!vorhanden.containsKey(e.getKey()))
          symbolSpeichern(e.getKey(), YahooQuelle.NAME, e.getValue() + "-EUR");
      }
    }
    FlexBericht bericht = CsvRechner.berechne(quelle, alle, kurse(), jetzt);
    List<StandInfo> staende = speichernCsv(depotId, jetzt, bericht);
    return new CsvLauf(bericht, staende, alle.size());
  }

  private StandInfo schreibeStand(int kontoId, String tag, Date abgerufen, Date bankZeit, String quelle, List<Position> positionen) throws Exception
  {
    return schreibeStand(kontoId, tag, abgerufen, bankZeit, quelle, positionen, Auswertung.summe(positionen), Auswertung.waehrung(positionen));
  }

  private StandInfo schreibeStand(int kontoId, String tag, Date abgerufen, Date bankZeit, String quelle, List<Position> positionen,
      BigDecimal summe, String waehrung) throws Exception
  {
    return schreibeStand(kontoId, tag, abgerufen, bankZeit, quelle, positionen, summe, waehrung, null);
  }

  /**
   * @param bargeldBericht das Cash laut Bericht fuer einen Tag ohne Positionen (Flex: Cash plus Abgrenzungen), sonst null; mit
   *        Positionen gilt wie bisher der Rest zwischen Summe und Positionen.
   */
  private StandInfo schreibeStand(int kontoId, String tag, Date abgerufen, Date bankZeit, String quelle, List<Position> positionen,
      BigDecimal summe, String waehrung, BigDecimal bargeldBericht) throws Exception
  {
    String id = UUID.randomUUID().toString();
    int ohneKurs = Auswertung.ohneKurs(positionen);
    // Ohne Positionen (Bericht nur mit Nettovermoegen) laesst sich das Bargeld nur trennen, wenn der Bericht es selbst liefert.
    BigDecimal bargeld = positionen.size() == 0 ? bargeldBericht : Auswertung.bargeld(positionen, waehrung);

    this.sql.update("insert into hibdepot_stand (id,konto_id,tag,abgerufen,bank_zeit,quelle,waehrung,summe,anzahl,ohne_kurs,bargeld) "
        + "values (?, cast(? as int), ?, ?, ?, ?, ?, cast(? as decimal(24,6)), cast(? as int), cast(? as int), cast(? as decimal(24,6)))",
        id, String.valueOf(kontoId), tag, zeit(abgerufen), zeit(bankZeit), quelle, waehrung,
        zahl(summe), String.valueOf(positionen.size()), String.valueOf(ohneKurs), zahl(bargeld));

    int nr = 0;
    for (Position p : positionen)
    {
      this.sql.update("insert into hibdepot_position (id,stand_id,nr,isin,wkn,name,stueck,bestandsart,kurs,kurs_einheit,kurs_zeit,kurs_art,wert,waehrung,"
          + "einstand,einstand_einheit,klasse) "
          + "values (?, ?, cast(? as int), ?, ?, ?, cast(? as decimal(24,6)), ?, cast(? as decimal(24,6)), ?, ?, ?, cast(? as decimal(24,6)), ?, "
          + "cast(? as decimal(24,6)), ?, ?)",
          UUID.randomUUID().toString(), id, String.valueOf(nr++), p.getIsin(), p.getWkn(), p.getName(),
          zahl(p.getStueck()), p.getBestandsart(), zahl(p.getKurs()), p.getKursEinheit(), zeit(p.getKursZeit()),
          p.getKursArt(), zahl(p.getWert()), p.getWertWaehrung(), zahl(p.getEinstandskurs()), p.getEinstandEinheit(), p.getKlasse());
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
    info.setBargeld(bargeld);
    return info;
  }

  /**
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return alle gespeicherten Staende des Kontos, der juengste Tag zuerst.
   * @throws Exception
   */
  public List<StandInfo> staende(int kontoId) throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select id,konto_id,tag,abgerufen,bank_zeit,quelle,waehrung,summe,anzahl,ohne_kurs,bargeld "
        + "from hibdepot_stand where konto_id = cast(? as int) order by tag desc, abgerufen desc", String.valueOf(kontoId));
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
      s.setBargeld(zahl(r[10]));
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
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return der neueste echte Abruf (kein Nachtrag, kein Stand von Hand) oder null, wenn es keinen gibt.
   * @throws Exception
   */
  public StandInfo neuesterAbruf(int kontoId) throws Exception
  {
    for (StandInfo s : staende(kontoId))
    {
      if (istEchterAbruf(s.getQuelle()))
        return s;
    }
    return null;
  }

  /**
   * @param quelle die Quelle eines Standes.
   * @return true, wenn der Stand ein echter Abruf mit Positionen ist (weder Nachtrag noch von Hand eingetragen).
   */
  public static boolean istEchterAbruf(String quelle)
  {
    return !QUELLE_NACHTRAG.equals(quelle) && !QUELLE_HAND.equals(quelle);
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
    List<Object[]> rows = this.sql.abfrage("select isin,wkn,name,stueck,bestandsart,kurs,kurs_einheit,kurs_zeit,kurs_art,wert,waehrung,"
        + "einstand,einstand_einheit,klasse from hibdepot_position where stand_id = ? order by nr", stand.getId());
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
      p.setEinstandskurs(zahl(r[11]));
      p.setEinstandEinheit(text(r[12]));
      p.setKlasse(text(r[13]));
      p.setStichtag(stand.getBankZeit());
      p.setQuelle(stand.getQuelle());
      result.add(p);
    }
    Klassen.setze(result, klassen());
    return result;
  }

  // ---------------------------------------------------------------- Anlageklassen

  /** Quelle einer Zuordnung, die der Benutzer gewaehlt hat. */
  public final static String KLASSE_MANUELL = "Manuell";
  /** Quelle einer Zuordnung, die Yahoo gemeldet hat. */
  public final static String KLASSE_YAHOO = "Yahoo";
  /** Quelle einer Zuordnung, die ein Bericht von Interactive Brokers (Flex) genannt hat. */
  public final static String KLASSE_FLEX = "Flex";

  /**
   * Die gespeicherten Zuordnungen der Papiere zu Anlageklassen, je Schluessel des Papiers (siehe {@link Klassen#schluessel(Position)}):
   * die Zuordnungen von Hand, die von Yahoo gemeldeten, die aus Berichten von Interactive Brokers (Flex) und die Klassen, die die Zeilen der
   * CSV-Exporte (Trade Republic, Bitpanda) nennen, damit auch Staende, die ohne Klasse gespeichert wurden, ihre Klasse haben. Von Hand
   * gewaehlt gilt vor allem anderen, danach die Zeilen der Exporte, dann die Berichte von Interactive Brokers, zuletzt Yahoo.
   * @return die Zuordnungen.
   * @throws Exception
   */
  public Map<String, Klassen.Zuordnung> klassen() throws Exception
  {
    Map<String, Klassen.Zuordnung> map = new HashMap<String, Klassen.Zuordnung>();
    for (Object[] r : this.sql.abfrage("select schluessel,klasse,quelle from hibdepot_klasse where quelle = ?", KLASSE_YAHOO))
    {
      Anlageklasse k = Anlageklasse.ausName(text(r[1]));
      if (k != null)
        map.put(text(r[0]), new Klassen.Zuordnung(k, false));
    }
    for (Object[] r : this.sql.abfrage("select schluessel,klasse,quelle from hibdepot_klasse where quelle = ?", KLASSE_FLEX))
    {
      Anlageklasse k = Anlageklasse.ausName(text(r[1]));
      if (k != null)
        map.put(text(r[0]), new Klassen.Zuordnung(k, false));
    }
    for (Object[] r : this.sql.abfrage("select distinct klasse,symbol,schluessel from hibdepot_csv_buchung where klasse is not null and stueck is not null"))
    {
      CsvBuchung b = new CsvBuchung();
      b.setKlasse(text(r[0]));
      b.setSymbol(text(r[1]));
      b.setSchluessel(text(r[2]));
      Anlageklasse k = CsvRechner.klasseVon(b);
      String key = CsvRechner.papierSchluessel(b);
      if (k != null && key != null && key.length() > 0)
        map.put(key, new Klassen.Zuordnung(k, false));
    }
    for (Object[] r : this.sql.abfrage("select schluessel,klasse,quelle from hibdepot_klasse where quelle = ?", KLASSE_MANUELL))
    {
      Anlageklasse k = Anlageklasse.ausName(text(r[1]));
      if (k != null)
        map.put(text(r[0]), new Klassen.Zuordnung(k, true));
    }
    return map;
  }

  /**
   * Merkt sich, dass der Benutzer ein Papier einer Klasse zugeordnet hat. Das gilt vor jeder anderen Quelle.
   * @param schluessel der Schluessel des Papiers.
   * @param klasse die Klasse; null hebt die Zuordnung von Hand auf, dann gilt wieder die automatische.
   * @throws Exception
   */
  public void klasseManuellSpeichern(String schluessel, Anlageklasse klasse) throws Exception
  {
    this.sql.update("delete from hibdepot_klasse where schluessel = ? and quelle = ?", schluessel, KLASSE_MANUELL);
    if (klasse != null)
      this.sql.update("insert into hibdepot_klasse (id,schluessel,klasse,quelle,erfasst) values (?, ?, ?, ?, ?)",
          UUID.randomUUID().toString(), schluessel, klasse.getName(), KLASSE_MANUELL, zeit(new Date()));
  }

  /**
   * Merkt sich die Klasse, die Yahoo zu einem Papier meldet. Eine Zuordnung von Hand bleibt davon unberuehrt.
   * @param schluessel der Schluessel des Papiers.
   * @param klasse die Klasse.
   * @throws Exception
   */
  public void klasseAutomatischSpeichern(String schluessel, Anlageklasse klasse) throws Exception
  {
    klasseSpeichern(schluessel, klasse, KLASSE_YAHOO);
  }

  /**
   * Merkt sich die Klasse, die ein Bericht von Interactive Brokers zu einem Papier nennt, damit sie auch fuer die Staende gilt, die
   * ohne Klasse gespeichert wurden. Gilt vor der von Yahoo, eine Zuordnung von Hand bleibt davon unberuehrt.
   * @param schluessel der Schluessel des Papiers.
   * @param klasse die Klasse.
   * @throws Exception
   */
  private void klasseAusFlexSpeichern(String schluessel, Anlageklasse klasse) throws Exception
  {
    klasseSpeichern(schluessel, klasse, KLASSE_FLEX);
  }

  private void klasseSpeichern(String schluessel, Anlageklasse klasse, String quelle) throws Exception
  {
    if (klasse == null)
      return;
    this.sql.update("delete from hibdepot_klasse where schluessel = ? and quelle = ?", schluessel, quelle);
    this.sql.update("insert into hibdepot_klasse (id,schluessel,klasse,quelle,erfasst) values (?, ?, ?, ?, ?)",
        UUID.randomUUID().toString(), schluessel, klasse.getName(), quelle, zeit(new Date()));
  }

  /**
   * Wie sich der Wert des Depots an jedem gespeicherten Stand mit Positionen auf die Papiere verteilt (nur Werte in Euro).
   * @param depotId die Nummer des Depots.
   * @return die Aufteilung, nie null.
   * @throws Exception
   */
  public Aufteilung aufteilung(int depotId) throws Exception
  {
    Aufteilung a = new Aufteilung();
    Map<String, Klassen.Zuordnung> klassen = klassen();
    SimpleDateFormat f = new SimpleDateFormat(TAG);
    for (Object[] r : this.sql.abfrage("select s.tag,p.isin,p.wkn,p.name,p.wert,p.waehrung,p.klasse,p.kurs_einheit,p.bestandsart,p.stueck,p.kurs_art "
        + "from hibdepot_position p, hibdepot_stand s where p.stand_id = s.id and s.konto_id = cast(? as int)", String.valueOf(depotId)))
    {
      Date tag = f.parse(text(r[0]));
      if (!a.hat(tag))
        a.leererTag(tag);
      Position p = new Position();
      p.setIsin(text(r[1]));
      p.setWkn(text(r[2]));
      p.setName(text(r[3]));
      p.setWert(zahl(r[4]));
      p.setWertWaehrung(text(r[5]));
      p.setKlasse(text(r[6]));
      p.setKursEinheit(text(r[7]));
      p.setBestandsart(text(r[8]));
      p.setStueck(zahl(r[9]));
      if (p.getWert() == null || !"EUR".equals(p.getWertWaehrung()))
        continue;
      Anlageklasse klasse = Klassen.bestimme(p, klassen);
      if (klasse == Anlageklasse.BARGELD)
        continue; // das Bargeld steht in keinem Diagramm; der Tag bleibt (ein Depot nur mit Bargeld ist 0 wert)
      // Die Menge zaehlt nur bei einem echten Kurs; ein aus der Abrechnung genaeherter Kurs gibt der Performance keine Grundlage.
      String kursArt = text(r[10]);
      BigDecimal menge = kursArt != null && kursArt.startsWith("N\u00e4herung") ? null : p.getStueck();
      a.add(tag, Klassen.schluessel(p), klasse, p.getWert(), menge);
    }
    return a;
  }

  /**
   * Speichert importierte Umsaetze. Ein Umsatz, der schon gespeichert ist (gleicher Schluessel), wird uebersprungen,
   * so dass dieselbe Datei mehrfach importiert werden kann.
   * @param kontoId die ID des Hibiscus-Kontos.
   * @param umsaetze die Umsaetze.
   * @return die Zahl der neu gespeicherten Umsaetze.
   * @throws Exception
   */
  public int umsaetzeSpeichern(int kontoId, List<Umsatz> umsaetze) throws Exception
  {
    List<Object[]> vorhanden = this.sql.abfrage("select schluessel from hibdepot_umsatz where konto_id = cast(? as int)", String.valueOf(kontoId));
    Map<String, Integer> bekannt = new HashMap<String, Integer>();
    for (Object[] r : vorhanden)
    {
      String k = text(r[0]);
      Integer n = bekannt.get(k);
      bekannt.put(k, n == null ? 1 : n + 1);
    }

    // Gleiche Schluessel innerhalb einer Datei sind echte Mehrfachumsaetze und werden nur dann uebersprungen,
    // wenn sie schon in genau dieser Anzahl gespeichert sind.
    Map<String, Integer> inDatei = new HashMap<String, Integer>();
    int neu = 0;
    for (Umsatz u : umsaetze)
    {
      String k = u.schluessel();
      Integer n = inDatei.get(k);
      int nr = n == null ? 1 : n + 1;
      inDatei.put(k, nr);
      Integer b = bekannt.get(k);
      if (b != null && nr <= b)
        continue;

      this.sql.update("insert into hibdepot_umsatz (id,konto_id,schluessel,tag,isin,wkn,name,art,aenderung,kurs,kurs_einheit,kurswert,waehrung,ordernummer) "
          + "values (?, cast(? as int), ?, ?, ?, ?, ?, ?, cast(? as decimal(24,6)), cast(? as decimal(24,6)), ?, cast(? as decimal(24,6)), ?, ?)",
          UUID.randomUUID().toString(), String.valueOf(kontoId), k, new SimpleDateFormat(TAG).format(u.getTag()),
          u.getIsin(), u.getWkn(), u.getName(), u.getArt(), zahl(u.getAenderung()), zahl(u.getKurs()), u.getKursEinheit(),
          zahl(u.getKurswert()), u.getWaehrung(), u.getOrdernummer());
      ++neu;
    }
    return neu;
  }

  /**
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return alle gespeicherten Umsaetze des Kontos, der aelteste zuerst.
   * @throws Exception
   */
  public List<Umsatz> umsaetze(int kontoId) throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select tag,isin,wkn,name,art,aenderung,kurs,kurs_einheit,kurswert,waehrung,ordernummer "
        + "from hibdepot_umsatz where konto_id = cast(? as int) order by tag, ordernummer", String.valueOf(kontoId));
    List<Umsatz> result = new ArrayList<Umsatz>();
    for (Object[] r : rows)
    {
      Umsatz u = new Umsatz();
      u.setTag(new SimpleDateFormat(TAG).parse(text(r[0])));
      u.setIsin(text(r[1]));
      u.setWkn(text(r[2]));
      u.setName(text(r[3]));
      u.setArt(text(r[4]));
      u.setAenderung(zahl(r[5]));
      u.setKurs(zahl(r[6]));
      u.setKursEinheit(text(r[7]));
      u.setKurswert(zahl(r[8]));
      u.setWaehrung(text(r[9]));
      u.setOrdernummer(text(r[10]));
      result.add(u);
    }
    return result;
  }

  /**
   * Speichert einen Kurs. Ein vorhandener Kurs desselben Papiers und Tages wird ersetzt.
   * @param k der Kurs; Isin, Tag und Kurs muessen gesetzt sein.
   * @throws Exception
   */
  public void kursSpeichern(Kurs k) throws Exception
  {
    String tag = new SimpleDateFormat(TAG).format(k.getTag());
    this.sql.update("delete from hibdepot_kurs where isin = ? and tag = ?", k.getIsin(), tag);
    this.sql.update("insert into hibdepot_kurs (id,isin,tag,kurs,einheit,quelle,erfasst) "
        + "values (?, ?, ?, cast(? as decimal(24,6)), ?, ?, ?)",
        UUID.randomUUID().toString(), k.getIsin(), tag, zahl(k.getKurs()), k.getEinheit(), k.getQuelle(), zeit(new Date()));
  }

  /**
   * Entfernt einen gespeicherten Kurs, z.B. wenn eine Eingabe geleert wird.
   * @param isin die ISIN.
   * @param tag der Tag.
   * @throws Exception
   */
  public void kursLoeschen(String isin, Date tag) throws Exception
  {
    this.sql.update("delete from hibdepot_kurs where isin = ? and tag = ?", isin, new SimpleDateFormat(TAG).format(tag));
  }

  /**
   * @return alle gespeicherten Kurse, Schluessel siehe {@link Rueckrechnung#kursSchluessel(String, Date)}.
   * @throws Exception
   */
  public Map<String, Kurs> kurse() throws Exception
  {
    List<Object[]> rows = this.sql.abfrage("select isin,tag,kurs,einheit,quelle from hibdepot_kurs");
    Map<String, Kurs> map = new HashMap<String, Kurs>();
    for (Object[] r : rows)
    {
      Kurs k = new Kurs();
      k.setIsin(text(r[0]));
      k.setTag(new SimpleDateFormat(TAG).parse(text(r[1])));
      k.setKurs(zahl(r[2]));
      k.setEinheit(text(r[3]));
      k.setQuelle(text(r[4]));
      map.put(Rueckrechnung.kursSchluessel(k.getIsin(), k.getTag()), k);
    }
    return map;
  }

  /**
   * Speichert Kurse aus einer Kursquelle. Ein von Hand eingegebener Kurs (Quelle "Manuell") wird nie ueberschrieben;
   * andere vorhandene Kurse desselben Papiers und Tages werden ersetzt.
   * @param kurse die Kurse.
   * @return die Zahl der gespeicherten Kurse.
   * @throws Exception
   */
  public int kurseSpeichern(List<Kurs> kurse) throws Exception
  {
    int n = 0;
    Map<String, java.util.Set<String>> manuell = new HashMap<String, java.util.Set<String>>();
    for (Kurs k : kurse)
    {
      java.util.Set<String> tage = manuell.get(k.getIsin());
      if (tage == null)
      {
        tage = new java.util.HashSet<String>();
        for (Object[] r : this.sql.abfrage("select tag from hibdepot_kurs where isin = ? and quelle = ?", k.getIsin(), QUELLE_MANUELL))
          tage.add(text(r[0]));
        manuell.put(k.getIsin(), tage);
      }
      if (tage.contains(new SimpleDateFormat(TAG).format(k.getTag())))
        continue;
      kursSpeichern(k);
      n++;
    }
    return n;
  }

  /**
   * Merkt sich das Symbol eines Papiers bei einer Kursquelle. Ein frueheres Symbol wird ersetzt.
   * @param isin die ISIN.
   * @param quelle die Quelle, z.B. "Yahoo".
   * @param symbol das Symbol.
   * @throws Exception
   */
  public void symbolSpeichern(String isin, String quelle, String symbol) throws Exception
  {
    this.sql.update("delete from hibdepot_symbol where isin = ? and quelle = ?", isin, quelle);
    this.sql.update("insert into hibdepot_symbol (id,isin,quelle,symbol,erfasst) values (?, ?, ?, ?, ?)",
        UUID.randomUUID().toString(), isin, quelle, symbol, zeit(new Date()));
  }

  /**
   * Entfernt das gemerkte Symbol eines Papiers.
   * @param isin die ISIN.
   * @param quelle die Quelle.
   * @throws Exception
   */
  public void symbolLoeschen(String isin, String quelle) throws Exception
  {
    this.sql.update("delete from hibdepot_symbol where isin = ? and quelle = ?", isin, quelle);
  }

  /**
   * @param quelle die Quelle.
   * @return die gemerkten Symbole je ISIN.
   * @throws Exception
   */
  public Map<String, String> symbole(String quelle) throws Exception
  {
    Map<String, String> map = new HashMap<String, String>();
    for (Object[] r : this.sql.abfrage("select isin,symbol from hibdepot_symbol where quelle = ?", quelle))
      map.put(text(r[0]), text(r[1]));
    return map;
  }

  /**
   * Speichert Tageskerzen eines Symbols. Ab dem ersten gelieferten Tag werden gespeicherte Kerzen des Symbols ersetzt, aeltere bleiben.
   * Name, Waehrung und Boerse werden mitgemerkt, soweit die Quelle sie nennt.
   * @param k die Kerzen; Symbol muss gesetzt sein.
   * @param jetzt der Zeitpunkt des Abrufs.
   * @return die Zahl der gespeicherten Kerzen.
   * @throws Exception
   */
  public int kerzenSpeichern(Kerzen k, Date jetzt) throws Exception
  {
    if (k.getSymbol() == null || k.getSymbol().length() == 0)
      throw new IllegalArgumentException("Symbol fehlt");
    if (k.getName() != null || k.getWaehrung() != null || k.getBoerse() != null)
    {
      this.sql.update("delete from hibdepot_kerzeninfo where symbol = ?", k.getSymbol());
      this.sql.update("insert into hibdepot_kerzeninfo (symbol,name,waehrung,boerse,erfasst) values (?, ?, ?, ?, ?)",
          k.getSymbol(), kuerze(k.getName(), 200), kuerze(k.getWaehrung(), 10), kuerze(k.getBoerse(), 100), zeit(jetzt));
    }
    List<Kerzen.Kerze> l = k.getKerzen();
    if (l.isEmpty())
      return 0;
    this.sql.update("delete from hibdepot_kerze where symbol = ? and tag >= ?", k.getSymbol(), l.get(0).getTag());
    String erfasst = zeit(jetzt);
    int n = 0;
    for (int von = 0; von < l.size(); von += 100)
    {
      int bis = Math.min(l.size(), von + 100);
      StringBuilder sb = new StringBuilder("insert into hibdepot_kerze (symbol,tag,offen,hoch,tief,schluss,volumen,erfasst) values ");
      List<String> p = new ArrayList<String>();
      for (int i = von; i < bis; ++i)
      {
        Kerzen.Kerze c = l.get(i);
        sb.append(i > von ? ", " : "").append("(?, ?, cast(? as decimal(28,10)), cast(? as decimal(28,10)), cast(? as decimal(28,10)), cast(? as decimal(28,10)), cast(? as decimal(24,0)), ?)");
        p.add(k.getSymbol());
        p.add(c.getTag());
        p.add(zahl(c.getOffen()));
        p.add(zahl(c.getHoch()));
        p.add(zahl(c.getTief()));
        p.add(zahl(c.getSchluss()));
        p.add(String.valueOf(c.getVolumen()));
        p.add(erfasst);
        ++n;
      }
      this.sql.update(sb.toString(), p.toArray(new String[0]));
    }
    return n;
  }

  /**
   * @param symbol das Symbol.
   * @param max die hoechste Zahl Kerzen; es werden die juengsten geliefert.
   * @return die gespeicherten Kerzen (aufsteigend nach Tag) mit den gemerkten Angaben zum Papier; ohne Kerzen eine leere Liste.
   * @throws Exception
   */
  public Kerzen kerzen(String symbol, int max) throws Exception
  {
    Kerzen k = new Kerzen();
    k.setSymbol(symbol);
    for (Object[] r : this.sql.abfrage("select name,waehrung,boerse from hibdepot_kerzeninfo where symbol = ?", symbol))
    {
      k.setName(text(r[0]));
      k.setWaehrung(text(r[1]));
      k.setBoerse(text(r[2]));
    }
    List<Kerzen.Kerze> alle = new ArrayList<Kerzen.Kerze>();
    for (Object[] r : this.sql.abfrage("select tag,offen,hoch,tief,schluss,volumen from hibdepot_kerze where symbol = ? order by tag", symbol))
    {
      BigDecimal schluss = zahl(r[4]);
      BigDecimal offen = r[1] != null ? zahl(r[1]) : schluss;
      BigDecimal hoch = r[2] != null ? zahl(r[2]) : schluss;
      BigDecimal tief = r[3] != null ? zahl(r[3]) : schluss;
      alle.add(new Kerzen.Kerze(text(r[0]), offen, hoch, tief, schluss, r[5] != null ? zahl(r[5]).longValue() : 0L));
    }
    k.getKerzen().addAll(alle.subList(Math.max(0, alle.size() - Math.max(0, max)), alle.size()));
    return k;
  }

  /**
   * @param symbol das Symbol.
   * @return null, wenn es keine gespeicherten Kerzen gibt; sonst {juengster Tag, Zeitpunkt des letzten Abrufs (yyyy-MM-dd HH:mm:ss), Zahl der Kerzen}.
   * @throws Exception
   */
  public String[] kerzenStand(String symbol) throws Exception
  {
    for (Object[] r : this.sql.abfrage("select max(tag),max(erfasst),count(*) from hibdepot_kerze where symbol = ?", symbol))
    {
      if (r[0] == null || ((Number) r[2]).intValue() == 0)
        return null;
      return new String[] {text(r[0]), text(r[1]) != null ? text(r[1]) : "", String.valueOf(((Number) r[2]).intValue())};
    }
    return null;
  }

  private static String kuerze(String s, int max)
  {
    return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
  }

  /**
   * Die Papiere, die in gespeicherten Staenden oder importierten Umsaetzen eines Kontos vorkommen. Bezeichnung und WKN
   * stammen aus dem juengsten Stand, sonst aus den Umsaetzen; eine von Hand eingetragene WKN hat Vorrang. "Im Depot"
   * sind die Papiere des neuesten echten Abrufs.
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return die Papiere, sortiert nach Bezeichnung.
   * @throws Exception
   */
  public List<Papier> papiere(int kontoId) throws Exception
  {
    String id = String.valueOf(kontoId);
    Map<String, Papier> map = new java.util.TreeMap<String, Papier>();
    for (Object[] r : this.sql.abfrage("select p.isin,p.name,p.wkn from hibdepot_position p, hibdepot_stand s "
        + "where p.stand_id = s.id and s.konto_id = cast(? as int) and p.isin is not null order by s.tag", id))
    {
      Papier p = map.get(text(r[0]));
      if (p == null)
      {
        p = new Papier();
        p.setIsin(text(r[0]));
        map.put(p.getIsin(), p);
      }
      if (r[1] != null)
        p.setName(text(r[1]));
      if (r[2] != null && text(r[2]).trim().length() > 0)
        p.setWkn(text(r[2]).trim());
    }
    for (Object[] r : this.sql.abfrage("select isin,name,wkn,max(tag) from hibdepot_umsatz where konto_id = cast(? as int) and isin is not null "
        + "group by isin,name,wkn", id))
    {
      Papier p = map.get(text(r[0]));
      if (p == null)
      {
        p = new Papier();
        p.setIsin(text(r[0]));
        map.put(p.getIsin(), p);
      }
      if (p.getName() == null && r[1] != null)
        p.setName(text(r[1]));
      if (p.getWkn() == null && r[2] != null && text(r[2]).trim().length() > 0)
        p.setWkn(text(r[2]).trim());
      if (r[3] != null)
      {
        Date tag = new SimpleDateFormat(TAG).parse(text(r[3]));
        if (p.getLetzterUmsatz() == null || p.getLetzterUmsatz().before(tag))
          p.setLetzterUmsatz(tag);
      }
    }

    Map<String, String> handWkn = symbole(QUELLE_WKN);
    java.util.Set<String> aktuell = null;
    StandInfo anker = neuesterAbruf(kontoId);
    if (anker != null)
    {
      aktuell = new java.util.HashSet<String>();
      for (Position pos : positionen(anker))
      {
        if (pos.getIsin() != null)
          aktuell.add(pos.getIsin());
      }
    }
    java.util.Set<String> anleihen = new java.util.HashSet<String>();
    for (Object[] r : this.sql.abfrage("select distinct isin from hibdepot_umsatz where konto_id = cast(? as int) and kurs_einheit = '%' "
        + "and isin is not null", id))
      anleihen.add(text(r[0]));
    for (Object[] r : this.sql.abfrage("select distinct p.isin from hibdepot_position p, hibdepot_stand s "
        + "where p.stand_id = s.id and s.konto_id = cast(? as int) and p.isin is not null "
        + "and (p.bestandsart = 'Nennwert' or p.kurs_einheit = '%')", id))
      anleihen.add(text(r[0]));

    List<Papier> result = new ArrayList<Papier>(map.values());
    for (Papier p : result)
    {
      p.setAnleihe(anleihen.contains(p.getIsin()));
      if (p.getName() == null)
        p.setName(p.getIsin());
      String w = handWkn.get(p.getIsin());
      if (w != null && w.trim().length() > 0)
        p.setWkn(w.trim());
      p.setImDepot(aktuell == null || aktuell.contains(p.getIsin()));
    }
    java.util.Collections.sort(result, new java.util.Comparator<Papier>()
    {
      public int compare(Papier a, Papier b)
      {
        return a.getName().compareToIgnoreCase(b.getName());
      }
    });
    return result;
  }

  /**
   * Legt fest, welche Depots in den Listen, Summen und Verlaeufen fehlen: die Depots deaktivierter Hibiscus-Konten.
   * Gespeicherte Staende und Umsaetze bleiben unberuehrt; wird das Konto wieder aktiviert, ist das Depot wieder da.
   * @param nummern die Nummern der auszublendenden Depots; null oder leer blendet nichts aus.
   */
  public void setAusgeblendet(java.util.Collection<Integer> nummern)
  {
    this.ausgeblendet = nummern == null ? new java.util.HashSet<Integer>() : new java.util.HashSet<Integer>(nummern);
  }

  /**
   * @return alle Depots des Plugins ohne die ausgeblendeten: zuerst die per FinTS abgerufenen, dann die Platzhalter,
   *         jeweils nach Bezeichnung.
   * @throws Exception
   */
  public List<Depot> depots() throws Exception
  {
    List<Depot> result = new ArrayList<Depot>();
    for (Object[] r : this.sql.abfrage("select id,name,bank,quelle,waehrung from hibdepot_depot"))
    {
      if (this.ausgeblendet.contains(Integer.valueOf(((Number) r[0]).intValue())))
        continue;
      Depot d = new Depot();
      d.setId(((Number) r[0]).intValue());
      d.setName(text(r[1]));
      d.setBank(text(r[2]));
      d.setQuelle(text(r[3]));
      d.setWaehrung(text(r[4]) != null ? text(r[4]) : "EUR");
      result.add(d);
    }
    java.util.Collections.sort(result, new java.util.Comparator<Depot>()
    {
      public int compare(Depot a, Depot b)
      {
        if (a.isFinTS() != b.isFinTS())
          return a.isFinTS() ? -1 : 1;
        int c = String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName()));
        return c != 0 ? c : (a.getId() - b.getId());
      }
    });
    return result;
  }

  /**
   * Legt ein Depot an, wenn es noch keins mit dieser Nummer gibt. Ein vorhandenes bleibt unveraendert.
   * @param d das Depot.
   * @return true, wenn es neu angelegt wurde.
   * @throws Exception
   */
  public boolean depotAnlegen(Depot d) throws Exception
  {
    if (this.sql.abfrage("select id from hibdepot_depot where id = cast(? as int)", String.valueOf(d.getId())).size() > 0)
      return false;
    this.sql.update("insert into hibdepot_depot (id,name,bank,quelle,waehrung,erfasst) values (cast(? as int), ?, ?, ?, ?, ?)",
        String.valueOf(d.getId()), d.getName(), d.getBank(), d.getQuelle(), d.getWaehrung(), zeit(new Date()));
    return true;
  }

  /**
   * Gleicht die Depots mit den Depotkonten von Hibiscus ab: Fehlt zu einem Konto das Depot, wird es angelegt; die
   * Bezeichnung eines vorhandenen wird an die des Kontos angepasst. Ausserdem bekommt jedes Konto, zu dem Staende
   * gespeichert sind, ein Depot, auch wenn Hibiscus es nicht mehr als Depotkonto kennt, damit nichts aus der
   * Uebersicht verschwindet.
   * @param konten die Depotkonten von Hibiscus (Nummer = Konto-ID, Bezeichnung des Kontos, Bank oder null).
   * @throws Exception
   */
  public void depotsAbgleichen(List<Depot> konten) throws Exception
  {
    for (Depot k : konten)
    {
      if (!depotAnlegen(k))
        this.sql.update("update hibdepot_depot set name = ? where id = cast(? as int) and quelle = ?", k.getName(), String.valueOf(k.getId()), Depot.QUELLE_FINTS);
    }
    for (Object[] r : this.sql.abfrage("select distinct konto_id from hibdepot_stand where konto_id > 0"))
    {
      int id = ((Number) r[0]).intValue();
      depotAnlegen(new Depot(id, "Depot " + id, null, Depot.QUELLE_FINTS, "EUR"));
    }
  }

  /** Die aktuelle Version der Platzhalter: 1 = Interactive Brokers und Trade Republic, 2 = dazu Bitpanda. */
  public final static int PLATZHALTER_VERSION = 2;

  /**
   * Legt die Platzhalter fuer Interactive Brokers, Trade Republic und Bitpanda an, soweit sie fehlen.
   * @throws Exception
   */
  public void platzhalterAnlegen() throws Exception
  {
    platzhalterNachruesten(0);
  }

  /**
   * Legt die Platzhalter an, die seit der Version {@code bisher} dazugekommen sind. Was bis dahin schon einmal angelegt war,
   * kommt nicht wieder, auch wenn es entfernt wurde.
   * @param bisher die Version der Platzhalter, die schon angelegt wurden (0: noch keine).
   * @throws Exception
   */
  public void platzhalterNachruesten(int bisher) throws Exception
  {
    if (bisher < 1)
    {
      depotAnlegen(new Depot(Depot.ID_IBKR, "Interactive Brokers", "Interactive Brokers", Depot.QUELLE_FLEX, "EUR"));
      depotAnlegen(new Depot(Depot.ID_TRADE_REPUBLIC, "Trade Republic", "Trade Republic", Depot.QUELLE_CSV, "EUR"));
    }
    if (bisher < 2)
      depotAnlegen(new Depot(Depot.ID_BITPANDA, "Bitpanda", "Bitpanda", Depot.QUELLE_CSV, "EUR"));
  }

  /**
   * Entfernt ein Depot aus der Liste, aber nur, wenn zu ihm nichts gespeichert ist: Ein Depot mit Staenden oder
   * Umsaetzen bleibt, damit keine Daten verloren gehen.
   * @param id die Nummer des Depots.
   * @throws Exception wenn zum Depot Daten gespeichert sind.
   */
  public void depotLoeschen(int id) throws Exception
  {
    String s = String.valueOf(id);
    if (this.sql.abfrage("select id from hibdepot_stand where konto_id = cast(? as int)", s).size() > 0
        || this.sql.abfrage("select id from hibdepot_umsatz where konto_id = cast(? as int)", s).size() > 0)
      throw new Exception("Zu diesem Depot sind Daten gespeichert, deshalb wird es nicht entfernt.");
    this.sql.update("delete from hibdepot_spiegel where depot_id = cast(? as int)", s);
    this.sql.update("delete from hibdepot_depot where id = cast(? as int)", s);
  }

  /**
   * @return alle Zuordnungen von Depots zu Konten in Hibiscus, die Konten bekommen deren Absolutwerte als Saldo; nach Depot und Art.
   * @throws Exception
   */
  public List<SpiegelZuordnung> spiegel() throws Exception
  {
    List<SpiegelZuordnung> result = new ArrayList<SpiegelZuordnung>();
    for (Object[] r : this.sql.abfrage("select depot_id, art, konto_id from hibdepot_spiegel order by depot_id, art"))
      result.add(new SpiegelZuordnung(((Number) r[0]).intValue(), text(r[1]), ((Number) r[2]).intValue()));
    return result;
  }

  /**
   * Ordnet einem Depot ein Konto in Hibiscus zu (Cash oder Depotwert). Eine fruehere Zuordnung derselben Art wird ersetzt. Ein Konto kann nur
   * einmal vergeben sein, sonst wuerde ein Wert den anderen ueberschreiben.
   * @param depotId die Nummer des Depots.
   * @param art {@link SpiegelZuordnung#CASH} oder {@link SpiegelZuordnung#DEPOT}.
   * @param kontoId die Nummer des Kontos in Hibiscus.
   * @throws Exception wenn das Konto schon einem anderen Depot oder einer anderen Art zugeordnet ist.
   */
  public void spiegelSetzen(int depotId, String art, int kontoId) throws Exception
  {
    new SpiegelZuordnung(depotId, art, kontoId); // prueft die Art
    List<Object[]> belegt = this.sql.abfrage("select depot_id, art from hibdepot_spiegel where konto_id = cast(? as int) "
        + "and not (depot_id = cast(? as int) and art = ?)", String.valueOf(kontoId), String.valueOf(depotId), art);
    if (belegt.size() > 0)
      throw new Exception("Dieses Konto ist schon einem anderen Eintrag zugeordnet. Ein Konto kann nur einen Wert bekommen.");
    this.sql.update("delete from hibdepot_spiegel where depot_id = cast(? as int) and art = ?", String.valueOf(depotId), art);
    this.sql.update("insert into hibdepot_spiegel (depot_id, art, konto_id) values (cast(? as int), ?, cast(? as int))",
        String.valueOf(depotId), art, String.valueOf(kontoId));
  }

  /**
   * Nimmt die Zuordnung eines Depots zu einem Konto zurueck. Der Saldo des Kontos bleibt, wie er ist.
   * @param depotId die Nummer des Depots.
   * @param art {@link SpiegelZuordnung#CASH} oder {@link SpiegelZuordnung#DEPOT}.
   * @throws Exception
   */
  public void spiegelEntfernen(int depotId, String art) throws Exception
  {
    this.sql.update("delete from hibdepot_spiegel where depot_id = cast(? as int) and art = ?", String.valueOf(depotId), art);
  }

  /** Was beim Loeschen eines Papiers oder beim Leeren eines Depots entfernt wird (oder entfernt wurde). */
  public static class LoeschZahlen
  {
    private int staende;
    private int handStaende;
    private int leereStaende;
    private int positionen;
    private int umsaetze;
    private int buchungen;

    /** @return bei einem Papier die Zahl der Staende, in denen es vorkommt; beim Depot die Zahl aller Staende. */
    public int getStaende()
    {
      return this.staende;
    }

    /** @return beim Depot: wie viele der Staende von Hand oder als Nachtrag eingetragen sind. */
    public int getHandStaende()
    {
      return this.handStaende;
    }

    /** @return bei einem Papier: Staende, die ohne das Papier leer waeren und deshalb ganz entfallen. */
    public int getLeereStaende()
    {
      return this.leereStaende;
    }

    /** @return die Zahl der Positionen. */
    public int getPositionen()
    {
      return this.positionen;
    }

    /** @return die Zahl der importierten Umsaetze. */
    public int getUmsaetze()
    {
      return this.umsaetze;
    }

    /** @return die Zahl der gespeicherten Zeilen eines CSV-Exports (Trade Republic, Bitpanda). */
    public int getBuchungen()
    {
      return this.buchungen;
    }

    /** @return true, wenn nichts zu loeschen ist. */
    public boolean istLeer()
    {
      return this.staende == 0 && this.positionen == 0 && this.umsaetze == 0 && this.buchungen == 0;
    }
  }

  /** Die gespeicherten Positionen eines Papiers in einem Depot, mit den Angaben zum Stand: id, stand_id, isin, wkn, name, wert, waehrung, stand-waehrung, stand-summe. */
  private List<Object[]> papierPositionen(int depotId, String schluessel) throws Exception
  {
    List<Object[]> treffer = new ArrayList<Object[]>();
    for (Object[] r : this.sql.abfrage("select p.id,p.stand_id,p.isin,p.wkn,p.name,p.wert,p.waehrung,s.waehrung,s.summe "
        + "from hibdepot_position p, hibdepot_stand s where p.stand_id = s.id and s.konto_id = cast(? as int)", String.valueOf(depotId)))
    {
      if (schluessel.equals(Klassen.schluessel(text(r[2]), text(r[3]), text(r[4]))))
        treffer.add(r);
    }
    return treffer;
  }

  /** Die Kennungen der importierten Umsaetze eines Papiers in einem Depot. */
  private List<String> papierUmsaetze(int depotId, String schluessel) throws Exception
  {
    List<String> ids = new ArrayList<String>();
    for (Object[] r : this.sql.abfrage("select id,isin,wkn,name from hibdepot_umsatz where konto_id = cast(? as int)", String.valueOf(depotId)))
    {
      if (schluessel.equals(Klassen.schluessel(text(r[1]), text(r[2]), text(r[3]))))
        ids.add(text(r[0]));
    }
    return ids;
  }

  /** Die Transaktionskennungen der gespeicherten CSV-Zeilen eines Papiers in einem Depot (Kauf, Verkauf, Dividende, Einlieferung ...). */
  private List<String> papierBuchungen(int depotId, String schluessel) throws Exception
  {
    List<String> ids = new ArrayList<String>();
    for (CsvBuchung b : csvBuchungen(depotId))
    {
      String k = CsvRechner.papierSchluessel(b);
      if (k != null && schluessel.equals(k.trim()))
        ids.add(b.getTransaktion());
    }
    return ids;
  }

  /**
   * Zaehlt, was {@link #papierLoeschen(int, String, Date)} entfernen wuerde, ohne etwas zu aendern.
   * @param depotId die Nummer des Depots.
   * @param schluessel der Schluessel des Papiers (siehe {@link Klassen#schluessel(Position)}); bei Kryptowerten das Kuerzel.
   * @return die Zahlen.
   * @throws Exception
   */
  public LoeschZahlen papierVorschau(int depotId, String schluessel) throws Exception
  {
    LoeschZahlen z = new LoeschZahlen();
    java.util.Set<String> staende = new java.util.HashSet<String>();
    List<Object[]> pos = papierPositionen(depotId, schluessel);
    for (Object[] r : pos)
      staende.add(text(r[1]));
    z.staende = staende.size();
    z.positionen = pos.size();
    z.umsaetze = papierUmsaetze(depotId, schluessel).size();
    z.buchungen = papierBuchungen(depotId, schluessel).size();
    return z;
  }

  /**
   * Loescht ein Papier aus einem Depot: seine Positionen in allen gespeicherten Staenden (die Summe jedes Standes sinkt um den Wert des Papiers;
   * ein Stand, der danach keine Position mehr hat, entfaellt), seine importierten Umsaetze und seine CSV-Zeilen. Bei einem CSV-Depot
   * (Trade Republic, Bitpanda) werden Bestand und Bargeld danach ohne diese Zeilen neu gerechnet. Kurse, Symbole und Klassen des Papiers bleiben,
   * ebenso alle anderen Papiere und Depots.
   * @param depotId die Nummer des Depots.
   * @param schluessel der Schluessel des Papiers (siehe {@link Klassen#schluessel(Position)}); bei Kryptowerten das Kuerzel.
   * @param jetzt der Zeitpunkt, zu dem ein CSV-Depot neu gerechnet wird.
   * @return was entfernt wurde.
   * @throws Exception
   */
  public LoeschZahlen papierLoeschen(int depotId, String schluessel, Date jetzt) throws Exception
  {
    LoeschZahlen z = new LoeschZahlen();
    List<Object[]> pos = papierPositionen(depotId, schluessel);
    List<String> umsaetze = papierUmsaetze(depotId, schluessel);
    List<String> buchungen = papierBuchungen(depotId, schluessel);

    java.util.Map<String, BigDecimal> abzug = new java.util.HashMap<String, BigDecimal>();
    java.util.Map<String, BigDecimal> summen = new java.util.LinkedHashMap<String, BigDecimal>();
    for (Object[] r : pos)
    {
      String stand = text(r[1]);
      BigDecimal wert = zahl(r[5]);
      // Der Wert zaehlt nur, wenn er in der Waehrung des Standes steht (sonst steckt er nicht in dessen Summe).
      if (wert != null && (r[6] == null || text(r[6]).equals(text(r[7]))))
      {
        BigDecimal alt = abzug.get(stand);
        abzug.put(stand, alt == null ? wert : alt.add(wert));
      }
      summen.put(stand, zahl(r[8]));
      this.sql.update("delete from hibdepot_position where id = ?", text(r[0]));
    }
    for (java.util.Map.Entry<String, BigDecimal> e : summen.entrySet())
    {
      String stand = e.getKey();
      Object[] rest = this.sql.abfrage("select count(*), count(wert) from hibdepot_position where stand_id = ?", stand).get(0);
      int n = ((Number) rest[0]).intValue();
      int mitWert = ((Number) rest[1]).intValue();
      if (n == 0)
      {
        this.sql.update("delete from hibdepot_stand where id = ?", stand);
        ++z.leereStaende;
        continue;
      }
      BigDecimal summe = e.getValue();
      if (summe != null && abzug.containsKey(stand))
        summe = summe.subtract(abzug.get(stand));
      this.sql.update("update hibdepot_stand set summe = cast(? as decimal(24,6)), anzahl = cast(? as int), ohne_kurs = cast(? as int) where id = ?",
          zahl(summe), String.valueOf(n), String.valueOf(n - mitWert), stand);
    }
    z.staende = summen.size();
    z.positionen = pos.size();

    for (String id : umsaetze)
      this.sql.update("delete from hibdepot_umsatz where id = ?", id);
    z.umsaetze = umsaetze.size();

    for (String t : buchungen)
      this.sql.update("delete from hibdepot_csv_buchung where konto_id = cast(? as int) and transaktion = ?", String.valueOf(depotId), t);
    z.buchungen = buchungen.size();

    if (buchungen.size() > 0 && CsvQuelle.fuer(depotId) != null)
    {
      if (csvBuchungen(depotId).size() == 0)
        csvStaendeLoeschen(depotId);
      else
        csvNeuBewerten(depotId, jetzt);
    }
    return z;
  }

  /** Entfernt die berechneten Staende (Quelle "CSV") eines CSV-Depots samt Positionen; Staende von Hand und Nachtraege bleiben. */
  private void csvStaendeLoeschen(int depotId) throws Exception
  {
    this.sql.update("delete from hibdepot_position where stand_id in "
        + "(select id from hibdepot_stand where konto_id = cast(? as int) and quelle = ?)", String.valueOf(depotId), Depot.QUELLE_CSV);
    this.sql.update("delete from hibdepot_stand where konto_id = cast(? as int) and quelle = ?", String.valueOf(depotId), Depot.QUELLE_CSV);
  }

  /**
   * Zaehlt, was {@link #depotLeeren(int)} entfernen wuerde, ohne etwas zu aendern.
   * @param depotId die Nummer des Depots.
   * @return die Zahlen.
   * @throws Exception
   */
  public LoeschZahlen depotVorschau(int depotId) throws Exception
  {
    String s = String.valueOf(depotId);
    LoeschZahlen z = new LoeschZahlen();
    for (Object[] r : this.sql.abfrage("select quelle from hibdepot_stand where konto_id = cast(? as int)", s))
    {
      ++z.staende;
      if (!istEchterAbruf(text(r[0])))
        ++z.handStaende;
    }
    z.positionen = ((Number) this.sql.abfrage("select count(*) from hibdepot_position p, hibdepot_stand s "
        + "where p.stand_id = s.id and s.konto_id = cast(? as int)", s).get(0)[0]).intValue();
    z.umsaetze = ((Number) this.sql.abfrage("select count(*) from hibdepot_umsatz where konto_id = cast(? as int)", s).get(0)[0]).intValue();
    z.buchungen = ((Number) this.sql.abfrage("select count(*) from hibdepot_csv_buchung where konto_id = cast(? as int)", s).get(0)[0]).intValue();
    return z;
  }

  /**
   * Leert ein Depot: loescht alle seine Staende mit Positionen (auch die von Hand und die Nachtraege), alle importierten Umsaetze und alle
   * CSV-Zeilen. Das Depot selbst bleibt in der Liste. Kurse, Symbole und Klassen der Papiere bleiben, weil sie am Papier haengen und andere
   * Depots sie mitnutzen; ebenso bleiben die Zugangsdaten (Wallet) und die Einstellungen.
   * @param depotId die Nummer des Depots.
   * @return was entfernt wurde.
   * @throws Exception
   */
  public LoeschZahlen depotLeeren(int depotId) throws Exception
  {
    LoeschZahlen z = depotVorschau(depotId);
    String s = String.valueOf(depotId);
    this.sql.update("delete from hibdepot_position where stand_id in (select id from hibdepot_stand where konto_id = cast(? as int))", s);
    this.sql.update("delete from hibdepot_stand where konto_id = cast(? as int)", s);
    this.sql.update("delete from hibdepot_umsatz where konto_id = cast(? as int)", s);
    this.sql.update("delete from hibdepot_csv_buchung where konto_id = cast(? as int)", s);
    return z;
  }

  /**
   * Alle gespeicherten Staende eines Depots (echte Abrufe und Nachtraege) fuer das Diagramm der Entwicklung.
   * @param depotId die Nummer des Depots.
   * @return die Staende, aufsteigend nach Tag.
   * @throws Exception
   */
  public List<StandPunkt> verlauf(int depotId) throws Exception
  {
    List<StandPunkt> result = new ArrayList<StandPunkt>();
    List<StandInfo> list = staende(depotId);
    boolean bargeldBekannt = false;
    for (StandInfo st : list)
      bargeldBekannt |= st.getBargeld() != null;
    for (int i = list.size() - 1; i >= 0; --i)
    {
      StandInfo st = list.get(i);
      // Das Bargeld steht in keinem Diagramm. Wo es sich nicht trennen laesst (Bericht oder Export nur mit der Summe), fehlt der Tag, sobald
      // das Depot andere Tage mit getrenntem Bargeld hat: sonst gaebe es einen Sprung in Hoehe des Bargelds; nichts wird geschaetzt.
      // Hat kein Tag eine Angabe (Bericht ohne Positionen), und bei Banken ohne Bargeld (FinTS) und einem Stand von Hand, gilt die ganze Summe.
      if (bargeldBekannt && st.getBargeld() == null && (Depot.QUELLE_FLEX.equals(st.getQuelle()) || Depot.QUELLE_CSV.equals(st.getQuelle())))
        continue;
      result.add(new StandPunkt(new SimpleDateFormat(TAG).parse(st.getTag()), st.getSummeOhneBargeld(), st.getWaehrung()));
    }
    return result;
  }

  /**
   * Die Tagesreihe eines Depots aus Bestand mal gespeichertem Kurs (siehe {@link Tageskurve}). Sie beruht auf dem
   * neuesten echten Abruf als Anker und den importierten Umsaetzen; ohne beides ist das Ergebnis leer.
   * @param depotId die Nummer des Depots.
   * @return das Ergebnis, nie null.
   * @throws Exception
   */
  public Tageskurve.Ergebnis tageskurve(int depotId) throws Exception
  {
    StandInfo anker = neuesterAbruf(depotId);
    if (anker == null)
      return Tageskurve.berechne(null, null, null, null, null);
    List<Umsatz> ums = umsaetze(depotId);
    if (ums.size() == 0)
      return Tageskurve.berechne(null, null, null, null, null);
    return Tageskurve.berechne(Klassen.ohneBargeld(positionen(anker)), new SimpleDateFormat(TAG).parse(anker.getTag()), ums, kurse(), null);
  }

  /**
   * Die Entwicklung eines Depots fuer die Diagramme: die gespeicherten Staende und dazwischen die gerechneten Tageswerte.
   * @param depotId die Konto-ID des Depots.
   * @return die Entwicklung, nie null.
   * @throws Exception
   */
  public Entwicklung entwicklung(int depotId) throws Exception
  {
    return Entwicklung.aus(tageskurve(depotId), Verlauf.staende(verlauf(depotId)), aufteilung(depotId));
  }

  /**
   * Der neueste echte Abruf jedes Depots mit seinen Positionen, fuer die Uebersicht ueber alle Depots. Ein Depot ohne
   * Abruf steht trotzdem in der Liste, ohne Positionen.
   * @return je Depot ein {@link DepotStand}.
   * @throws Exception
   */
  public List<DepotStand> aktuelleStaende() throws Exception
  {
    List<DepotStand> result = new ArrayList<DepotStand>();
    for (Depot d : depots())
    {
      DepotStand ds = new DepotStand(d);
      StandInfo st = neuesterAbruf(d.getId());
      if (st != null)
      {
        ds.setAbgerufen(st.getAbgerufen());
        ds.setWaehrung(st.getWaehrung());
        ds.setSumme(st.getSummeOhneBargeld());
        ds.setBargeld(st.getBargeld());
        ds.setOhneKurs(st.getOhneKurs());
        ds.setPositionen(Klassen.ohneBargeld(positionen(st)));
      }
      result.add(ds);
    }
    return result;
  }

  /**
   * Der Tag der fruehesten gespeicherten Stands oder Umsatzes eines Kontos.
   * @param kontoId die ID des Hibiscus-Kontos.
   * @return der Tag oder null, wenn es nichts gibt.
   * @throws Exception
   */
  public Date fruehesterTag(int kontoId) throws Exception
  {
    String min = null;
    for (Object[] r : this.sql.abfrage("select min(tag) from hibdepot_stand where konto_id = cast(? as int)", String.valueOf(kontoId)))
    {
      if (r[0] != null)
        min = text(r[0]);
    }
    for (Object[] r : this.sql.abfrage("select min(tag) from hibdepot_umsatz where konto_id = cast(? as int)", String.valueOf(kontoId)))
    {
      if (r[0] != null && (min == null || text(r[0]).compareTo(min) < 0))
        min = text(r[0]);
    }
    return min == null ? null : new SimpleDateFormat(TAG).parse(min);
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
