package hibiscus.depot.store;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Aufteilung;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Klassen;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.DepotStand;
import hibiscus.depot.model.FlexBericht;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Papier;
import hibiscus.depot.model.Position;
import hibiscus.depot.io.BitpandaLeser;
import hibiscus.depot.io.BitpandaLeserTest;
import hibiscus.depot.io.TradeRepublicLeser;
import hibiscus.depot.io.TradeRepublicLeserTest;
import hibiscus.depot.model.Rueckrechnung;
import hibiscus.depot.model.CsvBuchung;
import hibiscus.depot.model.Uebersicht;
import hibiscus.depot.model.Umsatz;
import java.util.Map;

/**
 * Test des Speichers gegen eine H2-Datenbank im Speicher, mit erfundenen Daten.
 */
public class DepotSpeicherTest
{
  private static int fehler = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  /** @return das gespeicherte Bargeld des Standes eines Tages (yyyy-MM-dd) oder null, wenn es keine Angabe gibt. */
  private static BigDecimal bargeldAm(DepotSpeicher s, int depotId, String tag) throws Exception
  {
    for (StandInfo si : s.staende(depotId))
    {
      if (tag.equals(si.getTag()))
        return si.getBargeld();
    }
    return null;
  }

  /** Datenbankzugriff ueber JDBC, wie ihn Hibiscus fuer das Plugin bereitstellt (Texte als Parameter, NULL als Types.NULL). */
  private static class Jdbc implements SqlZugriff
  {
    private final Connection conn;

    Jdbc(Connection conn)
    {
      this.conn = conn;
    }

    public void update(String sql, String... params) throws Exception
    {
      PreparedStatement ps = this.conn.prepareStatement(sql);
      try
      {
        setze(ps, params);
        ps.executeUpdate();
        this.conn.commit();
      }
      finally
      {
        ps.close();
      }
    }

    public List<Object[]> abfrage(String sql, String... params) throws Exception
    {
      PreparedStatement ps = this.conn.prepareStatement(sql);
      try
      {
        setze(ps, params);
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
        return rows;
      }
      finally
      {
        ps.close();
      }
    }

    private void setze(PreparedStatement ps, String[] params) throws Exception
    {
      for (int i = 0; i < params.length; ++i)
      {
        if (params[i] == null)
          ps.setNull(i + 1, Types.NULL);
        else
          ps.setObject(i + 1, params[i]);
      }
    }
  }

  private static Position pos(String isin, String name, String stueck, String kurs, String wert, String waehrung, Date kursZeit)
  {
    Position p = new Position();
    p.setIsin(isin);
    p.setName(name);
    p.setStueck(new BigDecimal(stueck));
    p.setBestandsart("St\u00fcck");
    if (kurs != null)
    {
      p.setKurs(new BigDecimal(kurs));
      p.setKursEinheit("EUR");
      p.setKursZeit(kursZeit);
      p.setKursArt("Marktpreis, B\u00f6rse TEST");
    }
    if (wert != null)
      p.setWert(new BigDecimal(wert));
    p.setWertWaehrung(waehrung);
    return p;
  }

  private static Umsatz umsatz(String tag, String isin, String art, String menge, String kurs, String order) throws Exception
  {
    Umsatz u = new Umsatz();
    u.setTag(new SimpleDateFormat("yyyy-MM-dd").parse(tag));
    u.setIsin(isin);
    u.setName("Beispiel " + isin);
    u.setArt(art);
    BigDecimal m = new BigDecimal(menge);
    u.setAenderung(art.equals("Kauf") ? m : m.negate());
    u.setKurs(new BigDecimal(kurs));
    u.setKursEinheit("EUR");
    u.setKurswert(m.multiply(new BigDecimal(kurs)));
    u.setWaehrung("EUR");
    u.setOrdernummer(order);
    return u;
  }

  private static boolean hatQuelle(List<StandInfo> l, String tag, String quelle)
  {
    for (StandInfo si : l)
    {
      if (tag.equals(si.getTag()) && quelle.equals(si.getQuelle()))
        return true;
    }
    return false;
  }

  public static void main(String[] args) throws Exception
  {
    Class.forName("org.h2.Driver");
    Connection conn = DriverManager.getConnection("jdbc:h2:mem:depottest;DB_CLOSE_DELAY=-1");
    conn.setAutoCommit(false);
    SqlZugriff db = new Jdbc(conn);
    DepotSpeicher s = new DepotSpeicher(db);

    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    Date tag1 = f.parse("2030-03-04 10:15:00");
    Date tag1spaet = f.parse("2030-03-04 18:30:00");
    Date tag2 = f.parse("2030-03-05 09:00:00");
    Date kursZeit = f.parse("2030-03-01 17:35:00");

    s.anlegen();
    s.anlegen(); // darf nicht scheitern

    List<Position> list = new ArrayList<Position>();
    list.add(pos("XX0000000001", "Beispiel Welt ETF", "10.500", "50.2500", "527.625", "EUR", kursZeit));
    list.add(pos("XX0000000002", "Beispiel Aktie", "1", "75.9", "75.90", "EUR", kursZeit));
    list.add(pos("XX0000000003", "Beispiel ohne Kurs", "5", null, null, null, null));

    StandInfo st = s.speichern(7, tag1, f.parse("2030-03-04 00:10:00"), "FinTS", list);
    pruefe("Summe", new BigDecimal("603.525").compareTo(st.getSumme()) == 0);
    pruefe("Waehrung", "EUR".equals(st.getWaehrung()));
    pruefe("Anzahl 3", st.getAnzahl() == 3);
    pruefe("ohne Kurs 1", st.getOhneKurs() == 1);

    List<StandInfo> staende = s.staende(7);
    pruefe("ein Stand", staende.size() == 1);
    StandInfo geladen = staende.get(0);
    pruefe("Tag", "2030-03-04".equals(geladen.getTag()));
    pruefe("abgerufen", tag1.equals(geladen.getAbgerufen()));
    pruefe("Quelle", "FinTS".equals(geladen.getQuelle()));
    pruefe("Summe geladen", new BigDecimal("603.525").compareTo(geladen.getSumme()) == 0);

    List<Position> back = s.positionen(geladen);
    pruefe("3 Positionen", back.size() == 3);
    pruefe("Reihenfolge", "XX0000000001".equals(back.get(0).getIsin()) && "XX0000000003".equals(back.get(2).getIsin()));
    pruefe("Stueck", new BigDecimal("10.5").compareTo(back.get(0).getStueck()) == 0);
    pruefe("Kurs", new BigDecimal("50.25").compareTo(back.get(0).getKurs()) == 0);
    pruefe("Kurszeit", kursZeit.equals(back.get(0).getKursZeit()));
    pruefe("Umlaut Bestandsart", "St\u00fcck".equals(back.get(0).getBestandsart()));
    pruefe("Kursart", "Marktpreis, B\u00f6rse TEST".equals(back.get(0).getKursArt()));
    pruefe("ohne Kurs: Kurs leer", back.get(2).getKurs() == null && back.get(2).getWert() == null && back.get(2).getKursZeit() == null);
    Auswertung.setzeAnteile(back);
    pruefe("Anteil ETF", new BigDecimal("87.42").compareTo(back.get(0).getAnteil()) == 0);
    pruefe("Anteil ohne Kurs leer", back.get(2).getAnteil() == null);

    // Zweiter Abruf am selben Tag ersetzt den ersten
    List<Position> list2 = new ArrayList<Position>();
    list2.add(pos("XX0000000001", "Beispiel Welt ETF", "10.500", "51.0000", "535.50", "EUR", kursZeit));
    StandInfo st2 = s.speichern(7, tag1spaet, null, "FinTS", list2);
    pruefe("Summe 2", new BigDecimal("535.50").compareTo(st2.getSumme()) == 0);
    staende = s.staende(7);
    pruefe("weiter ein Stand", staende.size() == 1 && st2.getId().equals(staende.get(0).getId()));
    pruefe("Bank-Zeit leer erlaubt", staende.get(0).getBankZeit() == null);
    List<Object[]> alle = db.abfrage("select count(*) from hibdepot_position");
    pruefe("alte Positionen entfernt", ((Number) alle.get(0)[0]).intValue() == 1);

    // Anderer Tag: zweiter Stand, neuester zuerst
    s.speichern(7, tag2, null, "FinTS", list2);
    staende = s.staende(7);
    pruefe("zwei Staende", staende.size() == 2);
    pruefe("neuester zuerst", "2030-03-05".equals(staende.get(0).getTag()));
    pruefe("neuester()", "2030-03-05".equals(s.neuester(7).getTag()));

    // Anderes Konto bleibt unberuehrt
    pruefe("anderes Konto leer", s.staende(8).size() == 0 && s.neuester(8) == null);

    // Gemischte Waehrungen: keine Summe
    List<Position> misch = new ArrayList<Position>();
    misch.add(pos("XX0000000004", "A", "1", "10", "10.00", "EUR", kursZeit));
    misch.add(pos("XX0000000005", "B", "1", "10", "10.00", "USD", kursZeit));
    StandInfo sm = s.speichern(9, tag1, null, "FinTS", misch);
    pruefe("gemischt: keine Summe", sm.getSumme() == null && sm.getWaehrung() == null);
    pruefe("gemischt geladen: keine Summe", s.staende(9).get(0).getSumme() == null);

    // ---- Umsaetze: Import ist wiederholbar
    SimpleDateFormat dtag = new SimpleDateFormat("yyyy-MM-dd");
    List<Umsatz> ums = new ArrayList<Umsatz>();
    ums.add(umsatz("2030-01-10", "XX0000000001", "Kauf", "100", "50.00", "O1"));
    ums.add(umsatz("2030-02-10", "XX0000000001", "Verkauf", "20", "55.00", "O2"));
    ums.add(umsatz("2030-02-10", "XX0000000001", "Verkauf", "20", "55.00", "O2")); // echtes Doppel in der Datei
    pruefe("Import: 3 neu", s.umsaetzeSpeichern(20, ums) == 3);
    pruefe("Import wiederholt: nichts neu", s.umsaetzeSpeichern(20, ums) == 0);
    ums.add(umsatz("2030-02-20", "XX0000000002", "Kauf", "1", "75.90", "O3"));
    pruefe("Import erweitert: 1 neu", s.umsaetzeSpeichern(20, ums) == 1);
    List<Umsatz> geladenU = s.umsaetze(20);
    pruefe("4 Umsaetze gespeichert", geladenU.size() == 4);
    pruefe("Umsaetze nach Datum", dtag.format(geladenU.get(0).getTag()).equals("2030-01-10"));
    pruefe("Aenderung Vorzeichen", geladenU.get(0).getAenderung().compareTo(new BigDecimal("100")) == 0
        && geladenU.get(1).getAenderung().compareTo(new BigDecimal("-20")) == 0);
    pruefe("anderes Konto ohne Umsaetze", s.umsaetze(21).size() == 0);

    // ---- Kurse
    Kurs k = new Kurs();
    k.setIsin("XX0000000001");
    k.setTag(dtag.parse("2030-01-31"));
    k.setKurs(new BigDecimal("51.25"));
    k.setEinheit("EUR");
    k.setQuelle("Manuell");
    s.kursSpeichern(k);
    k.setKurs(new BigDecimal("51.50"));
    s.kursSpeichern(k); // ersetzt
    Map<String, Kurs> kurse = s.kurse();
    pruefe("ein Kurs", kurse.size() == 1);
    pruefe("Kurs ersetzt", kurse.get(Rueckrechnung.kursSchluessel("XX0000000001", dtag.parse("2030-01-31"))).getKurs().compareTo(new BigDecimal("51.50")) == 0);
    s.kursLoeschen("XX0000000001", dtag.parse("2030-01-31"));
    pruefe("Kurs geloescht", s.kurse().size() == 0);

    // ---- Nachtraege: ersetzen nie einen echten Abruf, echte Abrufe ersetzen Nachtraege
    List<Position> nach = new ArrayList<Position>();
    nach.add(pos("XX0000000001", "Beispiel Welt ETF", "80", "51.00", "4080.00", "EUR", kursZeit));
    Date stich = dtag.parse("2030-02-28");
    StandInfo n1 = s.speichernNachtrag(30, stich, nach);
    pruefe("Nachtrag gespeichert", n1 != null && "Nachtrag".equals(n1.getQuelle()) && "2030-02-28".equals(n1.getTag()));
    StandInfo n2 = s.speichernNachtrag(30, stich, nach);
    pruefe("zweiter Nachtrag ersetzt", n2 != null && s.staende(30).size() == 1 && s.staende(30).get(0).getId().equals(n2.getId()));
    pruefe("kein neuester Abruf bei nur Nachtrag", s.neuesterAbruf(30) == null);
    s.speichern(30, f.parse("2030-03-04 10:00:00"), null, "FinTS", nach);
    pruefe("neuesterAbruf ist der echte", s.neuesterAbruf(30) != null && "FinTS".equals(s.neuesterAbruf(30).getQuelle()));
    pruefe("echter Stand zuerst, Nachtrag danach", s.staende(30).size() == 2 && "FinTS".equals(s.staende(30).get(0).getQuelle())
        && "Nachtrag".equals(s.staende(30).get(1).getQuelle()));
    s.speichern(30, f.parse("2030-02-28 18:00:00"), null, "FinTS", nach); // echter Abruf am Stichtag
    pruefe("echter Abruf ersetzt Nachtrag", s.staende(30).size() == 2 && !"Nachtrag".equals(s.staende(30).get(1).getQuelle()));
    pruefe("Nachtrag ersetzt nie echten Abruf", s.speichernNachtrag(30, stich, nach) == null && s.staende(30).size() == 2);
    List<Position> nl = s.positionen(s.staende(30).get(1));
    pruefe("Nachtrag-Positionen geladen", nl.size() == 1 && nl.get(0).getStueck().compareTo(new BigDecimal("80")) == 0);

    // ---- Staende von Hand: ersetzen Nachtrag und frueheren Handstand, nie einen echten Abruf
    Date h1 = dtag.parse("2030-01-31");
    StandInfo hs = s.speichernHand(30, h1, new BigDecimal("12345.678"));
    pruefe("Handstand gespeichert", hs != null && "Hand".equals(hs.getQuelle()) && "2030-01-31".equals(hs.getTag()) && hs.getAnzahl() == 0
        && "EUR".equals(hs.getWaehrung()) && hs.getSumme().compareTo(new BigDecimal("12345.68")) == 0);
    pruefe("Handstand zaehlt als Stand", s.staende(30).size() == 3 && s.verlauf(30).size() == 3
        && s.verlauf(30).get(0).getSumme().compareTo(new BigDecimal("12345.68")) == 0);
    pruefe("Handstand ist kein echter Abruf", s.neuesterAbruf(30) != null && "FinTS".equals(s.neuesterAbruf(30).getQuelle())
        && !DepotSpeicher.istEchterAbruf("Hand") && !DepotSpeicher.istEchterAbruf("Nachtrag") && DepotSpeicher.istEchterAbruf("FinTS"));
    pruefe("Handstand ohne Positionen", s.positionen(hs).size() == 0);
    StandInfo hs2 = s.speichernHand(30, h1, new BigDecimal("20000"));
    pruefe("zweiter Handstand ersetzt den ersten", hs2 != null && s.staende(30).size() == 3
        && s.verlauf(30).get(0).getSumme().compareTo(new BigDecimal("20000.00")) == 0);
    pruefe("Handstand ersetzt Nachtrag am selben Tag", s.speichernNachtrag(30, dtag.parse("2030-01-15"), nach) != null
        && s.speichernHand(30, dtag.parse("2030-01-15"), new BigDecimal("100")) != null && s.staende(30).size() == 4
        && !hatQuelle(s.staende(30), "2030-01-15", "Nachtrag"));
    pruefe("Nachtrag ersetzt nie einen Handstand", s.speichernNachtrag(30, dtag.parse("2030-01-15"), nach) == null);
    pruefe("Handstand ersetzt nie einen echten Abruf", s.speichernHand(30, stich, new BigDecimal("1")) == null && s.staende(30).size() == 4);
    boolean fehlerSumme = false;
    try
    {
      s.speichernHand(30, h1, new BigDecimal("-1"));
    }
    catch (IllegalArgumentException e)
    {
      fehlerSumme = true;
    }
    pruefe("negative Summe abgelehnt", fehlerSumme);
    s.speichern(30, f.parse("2030-01-31 09:00:00"), null, "FinTS", nach);
    pruefe("echter Abruf ersetzt Handstand", !hatQuelle(s.staende(30), "2030-01-31", "Hand") && hatQuelle(s.staende(30), "2030-01-31", "FinTS"));

    // ---- Loeschen: nur Nachtrag und Handstand
    String idHand = null, idEcht = null;
    for (StandInfo si : s.staende(30))
    {
      if ("Hand".equals(si.getQuelle()))
        idHand = si.getId();
      if ("FinTS".equals(si.getQuelle()))
        idEcht = si.getId();
    }
    int vorher = s.staende(30).size();
    pruefe("Handstand geloescht", idHand != null && s.standLoeschen(idHand) && s.staende(30).size() == vorher - 1);
    pruefe("echter Abruf wird nicht geloescht", idEcht != null && !s.standLoeschen(idEcht) && s.staende(30).size() == vorher - 1);
    pruefe("unbekannter Stand", !s.standLoeschen("gibt-es-nicht"));

    // ---- Kursquellen: Handeingaben bleiben, Symbole, Papiere, fruehester Tag
    SimpleDateFormat dk = new SimpleDateFormat("yyyy-MM-dd");
    Kurs km = new Kurs();
    km.setIsin("XX0000000009");
    km.setTag(dk.parse("2030-05-02"));
    km.setKurs(new BigDecimal("10.5"));
    km.setEinheit("EUR");
    km.setQuelle("Manuell");
    s.kursSpeichern(km);
    List<Kurs> neu = new ArrayList<Kurs>();
    for (String tg : new String[] {"2030-05-01", "2030-05-02", "2030-05-03"})
    {
      Kurs y = new Kurs();
      y.setIsin("XX0000000009");
      y.setTag(dk.parse(tg));
      y.setKurs(new BigDecimal("11.25"));
      y.setEinheit("EUR");
      y.setQuelle("Yahoo");
      neu.add(y);
    }
    pruefe("zwei von drei Yahoo-Kursen gespeichert", s.kurseSpeichern(neu) == 2);
    Map<String, Kurs> kurseNachher = s.kurse();
    Kurs k2 = kurseNachher.get(Rueckrechnung.kursSchluessel("XX0000000009", dk.parse("2030-05-02")));
    pruefe("Handeingabe nicht ueberschrieben", k2 != null && "Manuell".equals(k2.getQuelle()) && k2.getKurs().compareTo(new BigDecimal("10.5")) == 0);
    Kurs k3 = kurseNachher.get(Rueckrechnung.kursSchluessel("XX0000000009", dk.parse("2030-05-03")));
    pruefe("Yahoo-Kurs gespeichert", k3 != null && "Yahoo".equals(k3.getQuelle()) && k3.getKurs().compareTo(new BigDecimal("11.25")) == 0);
    neu.get(0).setKurs(new BigDecimal("12.0"));
    s.kurseSpeichern(neu);
    pruefe("neuer Yahoo-Kurs ersetzt alten Yahoo-Kurs", s.kurse().get(Rueckrechnung.kursSchluessel("XX0000000009", dk.parse("2030-05-01"))).getKurs()
        .compareTo(new BigDecimal("12.0")) == 0 && s.kurse().size() == kurseNachher.size());

    s.symbolSpeichern("XX0000000009", "Yahoo", "AAA.DE");
    s.symbolSpeichern("XX0000000009", "Yahoo", "BBB.DE");
    pruefe("Symbol ersetzt", "BBB.DE".equals(s.symbole("Yahoo").get("XX0000000009")) && s.symbole("Yahoo").size() == 1);
    pruefe("andere Quelle kennt es nicht", s.symbole("Andere").size() == 0);
    s.symbolLoeschen("XX0000000009", "Yahoo");
    pruefe("Symbol geloescht", s.symbole("Yahoo").size() == 0);

    List<Papier> pap = s.papiere(30);
    pruefe("Papiere des Kontos 30 gefunden", pap.size() >= 1);
    pruefe("Papiere eines unbekannten Kontos leer", s.papiere(999).size() == 0);

    // Konto 41: der neueste echte Abruf enthaelt nur noch das erste Papier, die anderen sind verkauft
    List<Position> frueh41 = new ArrayList<Position>();
    frueh41.add(pos("XX0000000021", "Beispiel Welt ETF", "10", "50", "500.00", "EUR", kursZeit));
    frueh41.add(pos("XX0000000022", "Beispiel Aktie", "1", "75.9", "75.90", "EUR", kursZeit));
    frueh41.add(pos("XX0000000023", "Beispiel ohne Kurs", "5", null, null, null, null));
    s.speichern(41, f.parse("2030-03-01 10:00:00"), null, "FinTS", frueh41);
    List<Position> spaet41 = new ArrayList<Position>();
    spaet41.add(pos("XX0000000021", "Beispiel Welt ETF", "10", "51", "510.00", "EUR", kursZeit));
    s.speichern(41, f.parse("2030-04-01 10:00:00"), null, "FinTS", spaet41);
    s.speichernNachtrag(41, f.parse("2030-05-31 00:00:00"), frueh41); // ein Nachtrag zaehlt nicht als neuester echter Abruf
    List<Papier> p41 = s.papiere(41);
    pruefe("Konto 41: drei Papiere", p41.size() == 3);
    Papier w41 = null, a41 = null, o41 = null;
    for (Papier p : p41)
    {
      if ("XX0000000021".equals(p.getIsin()))
        w41 = p;
      else if ("XX0000000022".equals(p.getIsin()))
        a41 = p;
      else if ("XX0000000023".equals(p.getIsin()))
        o41 = p;
    }
    pruefe("Konto 41: Welt-ETF im Depot", w41 != null && w41.isImDepot());
    pruefe("Konto 41: Aktie und Papier ohne Kurs nicht mehr im Depot", a41 != null && !a41.isImDepot() && o41 != null && !o41.isImDepot());
    pruefe("Konto 41: sortiert nach Bezeichnung", "Beispiel Aktie".equals(p41.get(0).getName()) && "Beispiel Welt ETF".equals(p41.get(2).getName()));
    pruefe("Konto 7: nur das ersetzte Papier ist noch da und im Depot", s.papiere(7).size() == 1 && s.papiere(7).get(0).isImDepot());

    // Konto 20: nur Umsaetze, kein echter Abruf: alles gilt als im Depot, letzter Umsatz je Papier
    List<Papier> p20 = s.papiere(20);
    pruefe("Konto 20: zwei Papiere, beide im Depot", p20.size() == 2 && p20.get(0).isImDepot() && p20.get(1).isImDepot());
    SimpleDateFormat dt = new SimpleDateFormat("yyyy-MM-dd");
    Papier e1 = null, e2 = null;
    for (Papier p : p20)
    {
      if ("XX0000000001".equals(p.getIsin()))
        e1 = p;
      else
        e2 = p;
    }
    pruefe("Konto 20: letzter Umsatz je Papier", e1 != null && dt.format(e1.getLetzterUmsatz()).equals("2030-02-10") && e2 != null
        && dt.format(e2.getLetzterUmsatz()).equals("2030-02-20"));
    pruefe("Konto 20: Bezeichnung aus dem Umsatz", "Beispiel XX0000000001".equals(e1.getName()));

    // Einstandskurs: Speichern, Laden und Umstellung einer Tabelle aus einer frueheren Version
    List<Position> mitEinstand = new ArrayList<Position>();
    Position pe = pos("XX0000000061", "Beispiel mit Einstand", "4", "10", "40.00", "EUR", kursZeit);
    pe.setEinstandskurs(new BigDecimal("8.5"));
    pe.setEinstandEinheit("EUR");
    mitEinstand.add(pe);
    mitEinstand.add(pos("XX0000000062", "Beispiel ohne Einstand", "1", "10", "10.00", "EUR", kursZeit));
    StandInfo se = s.speichern(44, f.parse("2030-04-02 10:00:00"), null, "FinTS", mitEinstand);
    List<Position> eLoaded = s.positionen(se);
    pruefe("Einstandskurs gespeichert und geladen", eLoaded.get(0).getEinstandskurs().compareTo(new BigDecimal("8.5")) == 0
        && "EUR".equals(eLoaded.get(0).getEinstandEinheit()));
    pruefe("ohne Einstandskurs bleibt leer", eLoaded.get(1).getEinstandskurs() == null && eLoaded.get(1).getEinstandEinheit() == null);

    Connection conn2 = DriverManager.getConnection("jdbc:h2:mem:alttest;DB_CLOSE_DELAY=-1");
    conn2.setAutoCommit(false);
    SqlZugriff db2 = new Jdbc(conn2);
    db2.update("create table hibdepot_position (id varchar(36) not null, stand_id varchar(36) not null, nr int not null, isin varchar(12), "
        + "wkn varchar(10), name varchar(255), stueck decimal(24,6), bestandsart varchar(20), kurs decimal(24,6), kurs_einheit varchar(10), "
        + "kurs_zeit varchar(19), kurs_art varchar(255), wert decimal(24,6), waehrung varchar(3), primary key (id))");
    db2.update("insert into hibdepot_position (id,stand_id,nr,isin,stueck,wert,waehrung) values ('a', 's', 0, 'XX0000000071', 2, 20, 'EUR')");
    DepotSpeicher alt = new DepotSpeicher(db2);
    alt.anlegen();
    alt.anlegen();
    pruefe("alte Tabelle: Spalten ergaenzt, alte Zeile lesbar",
        db2.abfrage("select einstand, einstand_einheit, wert from hibdepot_position where id = 'a'").size() == 1);
    StandInfo sa = alt.speichern(5, f.parse("2030-04-02 10:00:00"), null, "FinTS", mitEinstand);
    pruefe("alte Tabelle: Einstandskurs speicherbar", alt.positionen(sa).get(0).getEinstandskurs().compareTo(new BigDecimal("8.5")) == 0);
    conn2.close();

    // Depots: abgleichen, Platzhalter, Loeschen, aktuelle Staende
    DepotSpeicher sd = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:depotliste;DB_CLOSE_DELAY=-1")));
    sd.anlegen();
    pruefe("zunaechst keine Depots", sd.depots().size() == 0);
    List<Depot> konten = new ArrayList<Depot>();
    konten.add(new Depot(11, "Depot Zeta", "Bank Zeta", Depot.QUELLE_FINTS, "EUR"));
    sd.depotsAbgleichen(konten);
    pruefe("Konto wird zum Depot", sd.depots().size() == 1 && "Depot Zeta".equals(sd.depots().get(0).getName()) && sd.depots().get(0).isFinTS());
    konten.get(0).setName("Depot Zeta neu");
    sd.depotsAbgleichen(konten);
    pruefe("Bezeichnung folgt dem Konto, nichts doppelt", sd.depots().size() == 1 && "Depot Zeta neu".equals(sd.depots().get(0).getName()));
    List<Position> eta = new ArrayList<Position>();
    eta.add(pos("XX0000000081", "Beispiel Fonds", "2", "10", "20.00", "EUR", kursZeit));
    sd.speichern(11, f.parse("2030-04-03 10:00:00"), null, "FinTS", eta);
    sd.speichern(99, f.parse("2030-04-03 10:00:00"), null, "FinTS", eta);
    sd.depotsAbgleichen(konten);
    pruefe("Konto mit Staenden ohne Depot-Eintrag bekommt einen", sd.depots().size() == 2);
    sd.platzhalterAnlegen();
    sd.platzhalterAnlegen();
    List<Depot> alleD = sd.depots();
    pruefe("drei Platzhalter, nichts doppelt", alleD.size() == 5);
    pruefe("FinTS-Depots zuerst, dann Platzhalter", alleD.get(0).isFinTS() && alleD.get(1).isFinTS() && !alleD.get(2).isFinTS() && !alleD.get(3).isFinTS() && !alleD.get(4).isFinTS());
    pruefe("Platzhalter mit festen Nummern", alleD.get(2).getId() < 0 && alleD.get(3).getId() < 0 && alleD.get(4).getId() < 0);
    List<DepotStand> akt = sd.aktuelleStaende();
    pruefe("aktuelle Staende: je Depot einer", akt.size() == 5);

    // Platzhalter nachruesten: eine Installation, die Interactive Brokers und Trade Republic schon kennt (Version 1), bekommt genau
    // einmal Bitpanda dazu; was jemand entfernt hat, kommt nicht wieder
    DepotSpeicher spl = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:platznach;DB_CLOSE_DELAY=-1")));
    spl.anlegen();
    spl.platzhalterNachruesten(1);
    pruefe("Nachruesten ab Version 1 legt nur Bitpanda an", spl.depots().size() == 1 && spl.depots().get(0).getId() == Depot.ID_BITPANDA
        && "Bitpanda".equals(spl.depots().get(0).getName()) && spl.depots().get(0).isCsv());
    spl.platzhalterNachruesten(DepotSpeicher.PLATZHALTER_VERSION);
    pruefe("Nachruesten in der aktuellen Version legt nichts mehr an", spl.depots().size() == 1);
    DepotSpeicher spn = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:platzneu;DB_CLOSE_DELAY=-1")));
    spn.anlegen();
    spn.platzhalterNachruesten(0);
    pruefe("Nachruesten ab 0 legt alle drei an", spn.depots().size() == 3);

    // deaktivierte Hibiscus-Konten: ihr Depot fehlt in Liste und Staenden, die Daten bleiben
    List<Integer> weg = new ArrayList<Integer>();
    weg.add(Integer.valueOf(11));
    sd.setAusgeblendet(weg);
    boolean fehltAusListe = true;
    for (Depot d : sd.depots())
    {
      if (d.getId() == 11)
        fehltAusListe = false;
    }
    boolean fehltAusStaenden = true;
    for (DepotStand ds : sd.aktuelleStaende())
    {
      if (ds.getDepot().getId() == 11)
        fehltAusStaenden = false;
    }
    pruefe("ausgeblendetes Depot fehlt in der Liste", fehltAusListe && sd.depots().size() == 4);
    pruefe("ausgeblendetes Depot fehlt bei den aktuellen Staenden", fehltAusStaenden && sd.aktuelleStaende().size() == 4);
    pruefe("Daten des ausgeblendeten Depots bleiben", sd.verlauf(11).size() >= 1);
    sd.depotsAbgleichen(konten);
    pruefe("Abgleich legt nichts doppelt an", sd.depots().size() == 4);
    sd.setAusgeblendet(null);
    pruefe("ohne Ausblenden ist das Depot wieder da", sd.depots().size() == 5 && sd.aktuelleStaende().size() == 5);
    DepotStand dz = null;
    for (DepotStand ds : akt)
    {
      if (ds.getDepot().getId() == 11)
        dz = ds;
    }
    pruefe("aktueller Stand des Depots mit Abruf", dz != null && dz.getPositionen().size() == 1 && dz.getAbgerufen() != null
        && new BigDecimal("20.00").compareTo(dz.getSumme()) == 0);
    boolean leerOk = true;
    for (DepotStand ds : akt)
    {
      if (ds.getDepot().getId() < 0 && (ds.getAbgerufen() != null || ds.getPositionen().size() > 0))
        leerOk = false;
    }
    pruefe("Platzhalter ohne Abruf und ohne Positionen", leerOk);
    boolean verweigert = false;
    try
    {
      sd.depotLoeschen(11);
    }
    catch (Exception ex)
    {
      verweigert = true;
    }
    pruefe("Depot mit Staenden wird nicht entfernt", verweigert && sd.depots().size() == 5);
    sd.depotLoeschen(Depot.ID_IBKR);
    pruefe("leerer Platzhalter wird entfernt", sd.depots().size() == 4);

    List<Position> eta2 = new ArrayList<Position>();
    eta2.add(pos("XX0000000081", "Beispiel Fonds", "2", "12", "24.00", "EUR", kursZeit));
    sd.speichern(11, f.parse("2030-04-10 10:00:00"), null, "FinTS", eta2);
    sd.speichernNachtrag(11, f.parse("2030-03-31 00:00:00"), eta);
    List<hibiscus.depot.model.StandPunkt> vl = sd.verlauf(11);
    pruefe("Verlauf: drei Staende aufsteigend", vl.size() == 3 && vl.get(0).getTag().before(vl.get(1).getTag()) && vl.get(1).getTag().before(vl.get(2).getTag()));
    pruefe("Verlauf: Summen", new BigDecimal("20.00").compareTo(vl.get(0).getSumme()) == 0 && new BigDecimal("24.00").compareTo(vl.get(2).getSumme()) == 0
        && "EUR".equals(vl.get(0).getWaehrung()));
    pruefe("Verlauf eines Depots ohne Staende: leer", sd.verlauf(12345).size() == 0);

    // Anleihen: Bestand als Nennwert (Konto 42) oder Umsatz mit Kurs in Prozent (Konto 43)
    List<Position> mitAnleihe = new ArrayList<Position>();
    Position pan = pos("XX0000000051", "Beispiel Anleihe", "1000", "98", "980.00", "EUR", kursZeit);
    pan.setBestandsart("Nennwert");
    mitAnleihe.add(pan);
    mitAnleihe.add(pos("XX0000000052", "Beispiel Stueckpapier", "1", "10", "10.00", "EUR", kursZeit));
    s.speichern(42, f.parse("2030-04-01 10:00:00"), null, "FinTS", mitAnleihe);
    List<Papier> p42 = s.papiere(42);
    pruefe("Konto 42: Anleihe am Nennwert erkannt, Stueckpapier nicht", p42.size() == 2 && p42.get(0).isAnleihe() && !p42.get(1).isAnleihe());
    List<Umsatz> prozentUms = new ArrayList<Umsatz>();
    Umsatz up = umsatz("2030-02-10", "XX0000000053", "Kauf", "500", "97", "P-1");
    up.setKursEinheit("%");
    prozentUms.add(up);
    prozentUms.add(umsatz("2030-02-11", "XX0000000054", "Kauf", "2", "10", "P-2"));
    s.umsaetzeSpeichern(43, prozentUms);
    List<Papier> p43 = s.papiere(43);
    pruefe("Konto 43: Anleihe am Prozentkurs erkannt, anderes Papier nicht", p43.size() == 2 && p43.get(0).isAnleihe() && !p43.get(1).isAnleihe());

    // WKN: aus dem Bestand, von Hand ueberschrieben, wieder geloescht
    List<Position> mitWkn = new ArrayList<Position>();
    Position pw = pos("XX0000000011", "Mit WKN", "1", "10", "10.00", "EUR", kursZeit);
    pw.setWkn("A1B2C3");
    mitWkn.add(pw);
    mitWkn.add(pos("XX0000000012", "Ohne WKN", "1", "10", "10.00", "EUR", kursZeit));
    s.speichern(40, f.parse("2030-04-01 10:00:00"), null, "FinTS", mitWkn);
    List<Papier> p40 = s.papiere(40);
    pruefe("WKN aus dem Bestand", "A1B2C3".equals(p40.get(0).getWkn()) && "Mit WKN".equals(p40.get(0).getName()));
    pruefe("ohne WKN bleibt leer", p40.get(1).getWkn() == null);
    s.symbolSpeichern("XX0000000012", DepotSpeicher.QUELLE_WKN, "D4E5F6");
    s.symbolSpeichern("XX0000000011", DepotSpeicher.QUELLE_WKN, "Z9Y8X7");
    List<Papier> p40b = s.papiere(40);
    pruefe("Hand-WKN ergaenzt fehlende", "D4E5F6".equals(p40b.get(1).getWkn()));
    pruefe("Hand-WKN hat Vorrang", "Z9Y8X7".equals(p40b.get(0).getWkn()));
    pruefe("Hand-WKN ist kein Kursquellen-Symbol von Yahoo", s.symbole("Yahoo").get("XX0000000012") == null);
    s.symbolLoeschen("XX0000000011", DepotSpeicher.QUELLE_WKN);
    pruefe("nach dem Loeschen gilt wieder die WKN aus dem Bestand", "A1B2C3".equals(s.papiere(40).get(0).getWkn()));
    Date frueh = s.fruehesterTag(30);
    pruefe("fruehester Tag vorhanden", frueh != null);
    pruefe("fruehester Tag eines unbekannten Kontos null", s.fruehesterTag(999) == null);

    // Flex-Bericht von Interactive Brokers: je Berichtstag ein Stand, Stichtag ist der Berichtstag
    Jdbc jf = new Jdbc(DriverManager.getConnection("jdbc:h2:mem:flexliste;DB_CLOSE_DELAY=-1"));
    DepotSpeicher sf = new DepotSpeicher(jf);
    sf.anlegen();
    sf.platzhalterAnlegen();
    Date bt1 = f.parse("2030-03-04 00:00:00");
    Date bt2 = f.parse("2030-03-05 00:00:00");
    Date bt3 = f.parse("2030-03-06 00:00:00");
    FlexBericht fb = new FlexBericht();
    fb.getTage().add(new FlexBericht.Tag(bt1, new BigDecimal("10000.00"), "EUR"));
    FlexBericht.Tag ft2 = new FlexBericht.Tag(bt2, new BigDecimal("10050.50"), "EUR");
    ft2.getPositionen().add(pos("XX0000000021", "Beispiel Welt ETF", "10", "100", "1000", "EUR", bt2));
    Position bargeld = new Position();
    bargeld.setName("Bargeld und Abgrenzungen");
    bargeld.setWert(new BigDecimal("9050.50"));
    bargeld.setWertWaehrung("EUR");
    ft2.getPositionen().add(bargeld);
    fb.getTage().add(ft2);
    List<StandInfo> ib = sf.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-07 08:00:00"), fb);
    pruefe("Flex: zwei Staende, Stichtag ist der Berichtstag", ib.size() == 2 && "2030-03-04".equals(ib.get(0).getTag())
        && "2030-03-05".equals(ib.get(1).getTag()));
    pruefe("Flex: Stand ohne Positionen hat trotzdem die Summe", ib.get(0).getAnzahl() == 0 && new BigDecimal("10000.00").compareTo(ib.get(0).getSumme()) == 0
        && "EUR".equals(ib.get(0).getWaehrung()) && "Flex".equals(ib.get(0).getQuelle()));
    pruefe("Flex: Stand mit Positionen", ib.get(1).getAnzahl() == 2 && new BigDecimal("10050.50").compareTo(ib.get(1).getSumme()) == 0);
    StandInfo ibNeu = sf.neuesterAbruf(Depot.ID_IBKR);
    pruefe("Flex gilt als echter Abruf, neuester Tag", ibNeu != null && "2030-03-05".equals(ibNeu.getTag()) && sf.positionen(ibNeu).size() == 2);
    pruefe("Flex: Zeile ohne ISIN wird mit Wert gespeichert", sf.positionen(ibNeu).get(1).getIsin() == null
        && new BigDecimal("9050.50").compareTo(sf.positionen(ibNeu).get(1).getWert()) == 0);
    sf.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-07 09:00:00"), fb);
    pruefe("Flex: derselbe Bericht noch einmal ersetzt, nichts doppelt", sf.staende(Depot.ID_IBKR).size() == 2);

    FlexBericht nurNav = new FlexBericht();
    nurNav.getTage().add(new FlexBericht.Tag(bt2, new BigDecimal("1.00"), "EUR"));
    pruefe("Flex: Tag ohne Positionen ersetzt keinen Stand mit Positionen", sf.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-07 10:00:00"), nurNav).size() == 0
        && sf.neuesterAbruf(Depot.ID_IBKR).getAnzahl() == 2);
    FlexBericht neuerTag = new FlexBericht();
    neuerTag.getTage().add(new FlexBericht.Tag(bt3, new BigDecimal("10100.00"), "EUR"));
    pruefe("Flex: neuer Tag nur mit Nettovermoegen wird gespeichert", sf.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-07 11:00:00"), neuerTag).size() == 1
        && sf.staende(Depot.ID_IBKR).size() == 3);

    Date davor = f.parse("2030-03-03 00:00:00");
    sf.speichernHand(Depot.ID_IBKR, davor, new BigDecimal("5000"));
    FlexBericht ersetzt = new FlexBericht();
    ersetzt.getTage().add(new FlexBericht.Tag(davor, new BigDecimal("9900.00"), "EUR"));
    List<StandInfo> fl = sf.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-07 12:00:00"), ersetzt);
    pruefe("Flex ersetzt einen Stand von Hand desselben Tages", fl.size() == 1 && sf.staende(Depot.ID_IBKR).size() == 4
        && "Flex".equals(sf.staende(Depot.ID_IBKR).get(3).getQuelle()));

    // Klassen aus Flex: ein Stand von vor den Klassen bekommt sie, sobald ein Bericht sie nennt; Aktie oder ETF entscheidet die Unterart
    DepotSpeicher skl = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:flexklassen;DB_CLOSE_DELAY=-1")));
    skl.anlegen();
    skl.platzhalterAnlegen();
    Date kFlex1 = f.parse("2030-03-04 00:00:00");
    Date kFlex2 = f.parse("2030-03-05 00:00:00");
    FlexBericht fAlt = new FlexBericht();
    FlexBericht.Tag fAltTag = new FlexBericht.Tag(kFlex1, new BigDecimal("3500.00"), "EUR");
    fAltTag.getPositionen().add(pos("XX0000000031", "Beispiel Aktie", "10", "100", "1000", "EUR", kFlex1));
    fAltTag.getPositionen().add(pos("XX0000000032", "Beispiel Fonds", "10", "100", "1000", "EUR", kFlex1));
    fAltTag.getPositionen().add(pos(null, "ZZC 17JAN30 50 P", "-2", "2.5", "-500", "EUR", kFlex1));
    fAlt.getTage().add(fAltTag);
    skl.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-06 08:00:00"), fAlt);
    StandInfo altStand = skl.neuesterAbruf(Depot.ID_IBKR);
    boolean allesOffen = skl.positionen(altStand).size() == 3;
    for (Position pp : skl.positionen(altStand))
      allesOffen &= Anlageklasse.UNBEKANNT.getName().equals(pp.getKlasse());
    pruefe("Flex: ein Stand ohne Klassen ist ganz Nicht zugeordnet", allesOffen);
    FlexBericht fNeu = new FlexBericht();
    FlexBericht.Tag fNeuTag = new FlexBericht.Tag(kFlex2, new BigDecimal("3600.00"), "EUR");
    Position na = pos("XX0000000031", "Beispiel Aktie", "10", "100", "1000", "EUR", kFlex2);
    na.setKlasse(Anlageklasse.AKTIE.getName());
    Position nf = pos("XX0000000032", "Beispiel Fonds", "10", "100", "1000", "EUR", kFlex2);
    Position no = pos(null, "ZZC 17JAN30 50 P", "-2", "2.5", "-500", "EUR", kFlex2);
    no.setKlasse(Anlageklasse.OPTION.getName());
    Position nb = new Position();
    nb.setName("Bargeld und Abgrenzungen");
    nb.setWert(new BigDecimal("2100.00"));
    nb.setWertWaehrung("EUR");
    nb.setKlasse(Anlageklasse.BARGELD.getName());
    fNeuTag.getPositionen().add(na);
    fNeuTag.getPositionen().add(nf);
    fNeuTag.getPositionen().add(no);
    fNeuTag.getPositionen().add(nb);
    fNeu.getTage().add(fNeuTag);
    skl.speichernFlex(Depot.ID_IBKR, f.parse("2030-03-06 09:00:00"), fNeu);
    Map<String, Klassen.Zuordnung> flexKl = skl.klassen();
    pruefe("Flex: die Klassen aus dem Bericht sind gemerkt (Aktie, Option), Fonds ohne Angabe und Bargeld nicht",
        flexKl.get("XX0000000031") != null && flexKl.get("XX0000000031").getKlasse() == Anlageklasse.AKTIE
        && flexKl.get("Name ZZC 17JAN30 50 P") != null && flexKl.get("Name ZZC 17JAN30 50 P").getKlasse() == Anlageklasse.OPTION
        && flexKl.get("XX0000000032") == null && flexKl.get("Name Bargeld und Abgrenzungen") == null);
    String altA = null, altF = null, altO = null;
    for (StandInfo si : skl.staende(Depot.ID_IBKR))
    {
      if (!"2030-03-04".equals(si.getTag()))
        continue;
      for (Position pp : skl.positionen(si))
      {
        if ("XX0000000031".equals(pp.getIsin()))
          altA = pp.getKlasse();
        else if ("XX0000000032".equals(pp.getIsin()))
          altF = pp.getKlasse();
        else
          altO = pp.getKlasse();
      }
    }
    pruefe("Flex: der aeltere Stand hat jetzt die Klassen aus dem neuen Bericht, der Fonds bleibt offen: " + altA + "/" + altF + "/" + altO,
        Anlageklasse.AKTIE.getName().equals(altA) && Anlageklasse.UNBEKANNT.getName().equals(altF) && Anlageklasse.OPTION.getName().equals(altO));
    skl.klasseAutomatischSpeichern("XX0000000032", Anlageklasse.ETF);
    skl.klasseAutomatischSpeichern("XX0000000031", Anlageklasse.ETF);
    Map<String, Klassen.Zuordnung> mitYahoo = skl.klassen();
    pruefe("Flex: Yahoo fuellt auf, wo der Bericht nichts nennt (Fonds = ETF), der Bericht geht vor Yahoo (Aktie bleibt Aktie)",
        mitYahoo.get("XX0000000032").getKlasse() == Anlageklasse.ETF && mitYahoo.get("XX0000000031").getKlasse() == Anlageklasse.AKTIE);
    skl.klasseManuellSpeichern("XX0000000031", Anlageklasse.SONSTIGES);
    pruefe("Flex: von Hand geht vor dem Bericht", skl.klassen().get("XX0000000031").getKlasse() == Anlageklasse.SONSTIGES);

    DepotStand ibDs = null;
    List<DepotStand> aktF = sf.aktuelleStaende();
    for (DepotStand ds : aktF)
    {
      if (ds.getDepot().getId() == Depot.ID_IBKR)
        ibDs = ds;
    }
    pruefe("Flex: aktueller Stand ist der juengste Tag nur mit Summe", ibDs != null && ibDs.getPositionen().size() == 0
        && new BigDecimal("10100.00").compareTo(ibDs.getSumme()) == 0);
    Uebersicht uf = Uebersicht.berechne(aktF, new Date());
    boolean ibZaehlt = false;
    for (Uebersicht.Zeile zz : uf.getZeilen())
    {
      if (zz.getDepot().getId() == Depot.ID_IBKR && zz.isInSumme() && new BigDecimal("10100.00").compareTo(zz.getWert()) == 0)
        ibZaehlt = true;
    }
    pruefe("Flex: Depot zaehlt in der Uebersicht mit dem Nettovermoegen", ibZaehlt);
    // Bargeld: nur der Tag mit Positionen laesst sich trennen (1050.50 Summe, 9050.50 Bargeld und Abgrenzungen waeren 1000 Papiere);
    // die Tage nur mit Nettovermoegen fehlen im Verlauf, sobald es einen Tag mit getrenntem Bargeld gibt, sonst gaebe es einen Sprung.
    pruefe("Flex: Verlauf ohne Bargeld hat nur den Tag mit Positionen, Wert 1000", sf.verlauf(Depot.ID_IBKR).size() == 1
        && new BigDecimal("1000.00").compareTo(sf.verlauf(Depot.ID_IBKR).get(0).getSumme()) == 0);
    BigDecimal ibBar = bargeldAm(sf, Depot.ID_IBKR, "2030-03-05");
    pruefe("Flex: Bargeld je Stand gespeichert (Tag mit Positionen 9050.50, Tage nur mit Summe ohne Angabe)", ibBar != null
        && new BigDecimal("9050.50").compareTo(ibBar) == 0 && bargeldAm(sf, Depot.ID_IBKR, "2030-03-04") == null);

    // Kurse aus dem Flex-Bericht: je Position ein Kurs in Euro je Tag, Optionen unter einem Schluessel aus dem Namen
    DepotSpeicher sk = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:flexkurse;DB_CLOSE_DELAY=-1")));
    sk.anlegen();
    sk.platzhalterAnlegen();
    Date kt1 = f.parse("2030-04-01 00:00:00");
    Date kt2 = f.parse("2030-04-02 00:00:00");
    String optName = "ZZC 17JAN30 50 P";
    FlexBericht kb = new FlexBericht();
    for (Date t : new Date[] {kt1, kt2})
    {
      FlexBericht.Tag kt = new FlexBericht.Tag(t, new BigDecimal("5000.00"), "EUR");
      Position ep1 = pos("XX0000000021", "Beispiel Welt ETF", "10", "100", "1000", "EUR", t);
      ep1.setWertWaehrung("EUR");
      ep1.setKursEuro(t == kt1 ? new BigDecimal("80.5") : new BigDecimal("81.25"));
      kt.getPositionen().add(ep1);
      Position op = new Position();
      op.setName(optName);
      op.setStueck(new BigDecimal("-2"));
      op.setWert(new BigDecimal("-400"));
      op.setWertWaehrung("EUR");
      op.setKursEuro(new BigDecimal("2.0"));
      kt.getPositionen().add(op);
      Position rs = new Position();
      rs.setName("Bargeld und Abgrenzungen");
      rs.setWert(new BigDecimal("4400"));
      rs.setWertWaehrung("EUR");
      kt.getPositionen().add(rs);
      Position usd = pos("XX0000000022", "Beispiel US ETF", "5", "100", "400", "EUR", t);
      usd.setWertWaehrung("USD");
      usd.setKursEuro(new BigDecimal("99"));
      kt.getPositionen().add(usd);
      kb.getTage().add(kt);
    }
    sk.speichernFlex(Depot.ID_IBKR, f.parse("2030-04-03 08:00:00"), kb);
    Map<String, Kurs> gk = sk.kurse();
    String optSchluessel = Kurs.schluessel(null, optName);
    pruefe("Flex-Kurse: ein Kurs je Papier und Tag", gk.size() == 4);
    Kurs fk1 = gk.get(Rueckrechnung.kursSchluessel("XX0000000021", kt1));
    Kurs fk2 = gk.get(Rueckrechnung.kursSchluessel("XX0000000021", kt2));
    pruefe("Flex-Kurs: Wert, Einheit Euro, Quelle", fk1 != null && new BigDecimal("80.5").compareTo(fk1.getKurs()) == 0 && "EUR".equals(fk1.getEinheit())
        && DepotSpeicher.QUELLE_IBKR_KURS.equals(fk1.getQuelle()) && fk2 != null && new BigDecimal("81.25").compareTo(fk2.getKurs()) == 0);
    Kurs fo = gk.get(Rueckrechnung.kursSchluessel(optSchluessel, kt2));
    pruefe("Option bekommt einen kurzen Schluessel aus dem Namen", optSchluessel.length() <= 12 && optSchluessel.startsWith("~") && fo != null
        && new BigDecimal("2.0").compareTo(fo.getKurs()) == 0);
    pruefe("Schluessel ist stabil, ohne Beachtung von Gross- und Kleinschreibung", optSchluessel.equals(Kurs.schluessel(null, optName.toLowerCase()))
        && "XX0000000021".equals(Kurs.schluessel("XX0000000021", optName)) && Kurs.schluessel(null, null) == null && Kurs.schluessel("", "  ") == null);
    pruefe("Position nicht in Euro: kein Kurs gespeichert", gk.get(Rueckrechnung.kursSchluessel("XX0000000022", kt1)) == null);

    // Ein Kurs von Hand oder von Yahoo bleibt; ein Flex-Kurs wird bei erneutem Abruf ersetzt
    Kurs hand = new Kurs();
    hand.setIsin("XX0000000021");
    hand.setTag(kt1);
    hand.setKurs(new BigDecimal("77"));
    hand.setEinheit("EUR");
    hand.setQuelle(DepotSpeicher.QUELLE_MANUELL);
    sk.kursSpeichern(hand);
    sk.speichernFlex(Depot.ID_IBKR, f.parse("2030-04-03 09:00:00"), kb);
    Map<String, Kurs> gk2 = sk.kurse();
    pruefe("Flex-Kurs ueberschreibt keinen Kurs von Hand", new BigDecimal("77").compareTo(gk2.get(Rueckrechnung.kursSchluessel("XX0000000021", kt1)).getKurs()) == 0
        && gk2.size() == 4);
    // Trade Republic: Transaktions-Export (CSV) -> Zeilen -> Bestand und Bargeld -> Staende
    Depot trd = null;
    for (Depot dd : sf.depots())
    {
      if (dd.getId() == Depot.ID_TRADE_REPUBLIC)
        trd = dd;
    }
    pruefe("TR: Depot bekommt die Quelle CSV", trd != null && trd.isCsv() && !trd.isFinTS() && !trd.isFlex() && "CSV".equals(trd.getQuelle()));

    DepotSpeicher alt16 = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:trmigration;DB_CLOSE_DELAY=-1")));
    alt16.anlegen();
    alt16.depotAnlegen(new Depot(Depot.ID_TRADE_REPUBLIC, "Trade Republic", "Trade Republic", Depot.QUELLE_MANUELL, "EUR"));
    alt16.depotAnlegen(new Depot(-77, "Anderes Depot", "Andere Bank", Depot.QUELLE_MANUELL, "EUR"));
    alt16.anlegen();
    boolean umgestellt = false;
    boolean anderesBlieb = false;
    for (Depot dd : alt16.depots())
    {
      if (dd.getId() == Depot.ID_TRADE_REPUBLIC)
        umgestellt = dd.isCsv();
      if (dd.getId() == -77)
        anderesBlieb = Depot.QUELLE_MANUELL.equals(dd.getQuelle());
    }
    pruefe("TR: alter Platzhalter (Manuell) wird auf CSV umgestellt, ein anderer bleibt", umgestellt && anderesBlieb);

    List<CsvBuchung> trb = TradeRepublicLeser.lies(TradeRepublicLeserTest.beispiel()).buchungen;
    pruefe("TR: erster Import speichert 7 Zeilen", sf.csvBuchungenSpeichern(Depot.ID_TRADE_REPUBLIC, trb) == 7);
    pruefe("TR: derselbe Import noch einmal speichert nichts", sf.csvBuchungenSpeichern(Depot.ID_TRADE_REPUBLIC, trb) == 0);
    List<CsvBuchung> gespeichert = sf.csvBuchungen(Depot.ID_TRADE_REPUBLIC);
    pruefe("TR: 7 Zeilen gespeichert, nach Tag sortiert", gespeichert.size() == 7 && "t-0001".equals(gespeichert.get(0).getTransaktion())
        && "t-0007".equals(gespeichert.get(6).getTransaktion()));
    CsvBuchung g3 = gespeichert.get(2);
    pruefe("TR: Zeile kommt unveraendert zurueck", "t-0003".equals(g3.getTransaktion()) && "BUY".equals(g3.getArt()) && "CRYPTO".equals(g3.getKlasse())
        && "AAA".equals(g3.getSymbol()) && "XF000AAA0010".equals(g3.getSchluessel()) && new BigDecimal("0.5").compareTo(g3.getStueck()) == 0
        && new BigDecimal("100").compareTo(g3.getKurs()) == 0 && new BigDecimal("-50").compareTo(g3.getBetrag()) == 0 && "Beispielcoin".equals(g3.getName())
        && "2030-01-04".equals(new SimpleDateFormat("yyyy-MM-dd").format(g3.getTag())));
    pruefe("TR: Zeile ohne Bestand hat keine Stueckzahl und keinen Namen", gespeichert.get(0).getStueck() == null && gespeichert.get(0).getName() == null
        && gespeichert.get(0).getKurs() == null && new BigDecimal("1000").compareTo(gespeichert.get(0).geldwirkung()) == 0);
    pruefe("TR: Name der Gegenpartei steht nirgends in der Tabelle", ((Number) jf.abfrage("select count(*) from hibdepot_csv_buchung where name like ? "
        + "or symbol like ? or transaktion like ? or art like ? or kategorie like ?", "%Mustermann%", "%Mustermann%", "%Mustermann%", "%Mustermann%",
        "%Mustermann%").get(0)[0]).intValue() == 0);
    pruefe("TR: Zeilen eines anderen Depots werden nicht gemischt", sf.csvBuchungen(Depot.ID_IBKR).size() == 0);

    DepotSpeicher.CsvLauf lauf = sf.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, f.parse("2030-02-01 12:00:00"));
    pruefe("TR: Neubewertung: 7 Zeilen, 8 Staende", lauf.buchungen == 7 && lauf.staende.size() == 8 && sf.staende(Depot.ID_TRADE_REPUBLIC).size() == 8);
    StandInfo trNeu = sf.neuesterAbruf(Depot.ID_TRADE_REPUBLIC);
    pruefe("TR: neuester Stand ist heute, Quelle CSV, 3 Positionen, Summe 1076", trNeu != null && "2030-02-01".equals(trNeu.getTag()) && "CSV".equals(trNeu.getQuelle())
        && trNeu.getAnzahl() == 3 && new BigDecimal("1076.00").compareTo(trNeu.getSumme()) == 0 && trNeu.getOhneKurs() == 0 && "EUR".equals(trNeu.getWaehrung()));
    boolean bargeldDa = false;
    for (Position pp : sf.positionen(trNeu))
    {
      if (pp.getIsin() == null && new BigDecimal("854.00").compareTo(pp.getWert()) == 0)
        bargeldDa = true;
    }
    pruefe("TR: Bargeldzeile ohne ISIN gespeichert", bargeldDa);
    StandInfo trFrueher = sf.staende(Depot.ID_TRADE_REPUBLIC).get(1);
    List<Position> trFruehPos = sf.positionen(trFrueher);
    BigDecimal trFruehSumme = Auswertung.summe(trFruehPos);
    pruefe("TR: auch fruehere Staende haben ihre Positionen (3, mit Bargeld), Summe stimmt", trFrueher.getAnzahl() == 3 && trFruehPos.size() == 3
        && new BigDecimal("1076.00").compareTo(trFrueher.getSumme()) == 0 && trFruehSumme != null && trFruehSumme.compareTo(trFrueher.getSumme()) == 0);
    boolean kryptoName = false;
    boolean kryptoKlasse = false;
    boolean bargeldKlasse = false;
    for (Position pp : sf.positionen(trNeu))
    {
      if ("AAA".equals(pp.getIsin()))
      {
        kryptoName = "Beispielcoin (AAA)".equals(pp.getName());
        kryptoKlasse = Anlageklasse.KRYPTO.getName().equals(pp.getKlasse());
      }
      if (pp.getIsin() == null)
        bargeldKlasse = Anlageklasse.BARGELD.getName().equals(pp.getKlasse());
    }
    pruefe("TR: Name der Muenze mit Kuerzel, Klasse Krypto aus dem Export", kryptoName && kryptoKlasse);
    pruefe("TR: Bargeldzeile hat die Klasse Bargeld", bargeldKlasse);
    pruefe("TR: Kuerzel des Kryptowerts als Yahoo-Symbol vorbelegt", "AAA-EUR".equals(sf.symbole("Yahoo").get("AAA")));
    sf.symbolSpeichern("AAA", "Yahoo", "AAA2-EUR");
    sf.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, f.parse("2030-02-01 13:00:00"));
    pruefe("TR: ein gewaehltes Symbol wird nicht ueberschrieben", "AAA2-EUR".equals(sf.symbole("Yahoo").get("AAA")));
    pruefe("TR: zweite Neubewertung am selben Tag ersetzt, nichts doppelt", sf.staende(Depot.ID_TRADE_REPUBLIC).size() == 8);

    // Anlageklassen: aus dem Export, von Yahoo, von Hand
    Map<String, Klassen.Zuordnung> kl0 = sf.klassen();
    pruefe("Klassen: aus den Zeilen des Exports (Krypto), nicht von Hand", kl0.get("AAA") != null && kl0.get("AAA").getKlasse() == Anlageklasse.KRYPTO
        && !kl0.get("AAA").istManuell());
    sf.klasseAutomatischSpeichern("DE0000000042", Anlageklasse.AKTIE);
    sf.klasseAutomatischSpeichern("DE0000000042", Anlageklasse.ETF);
    pruefe("Klassen: Yahoo-Klasse gespeichert, die zweite ersetzt die erste", sf.klassen().get("DE0000000042").getKlasse() == Anlageklasse.ETF
        && !sf.klassen().get("DE0000000042").istManuell()
        && ((Number) jf.abfrage("select count(*) from hibdepot_klasse where schluessel = ?", "DE0000000042").get(0)[0]).intValue() == 1);
    sf.klasseAutomatischSpeichern("DE0000000043", null);
    pruefe("Klassen: eine leere Klasse wird nicht gespeichert", sf.klassen().get("DE0000000043") == null);
    sf.klasseManuellSpeichern("AAA", Anlageklasse.ETF);
    pruefe("Klassen: von Hand gewaehlt gilt vor dem Export", sf.klassen().get("AAA").istManuell() && sf.klassen().get("AAA").getKlasse() == Anlageklasse.ETF);
    StandInfo trK = sf.neuesterAbruf(Depot.ID_TRADE_REPUBLIC);
    String aaaKlasse = null;
    for (Position pp : sf.positionen(trK))
    {
      if ("AAA".equals(pp.getIsin()))
        aaaKlasse = pp.getKlasse();
    }
    pruefe("Klassen: die geladene Position hat die Klasse von Hand", Anlageklasse.ETF.getName().equals(aaaKlasse));
    sf.klasseAutomatischSpeichern("AAA", Anlageklasse.AKTIE);
    pruefe("Klassen: eine neue Klasse von Yahoo ueberschreibt die von Hand nicht", sf.klassen().get("AAA").getKlasse() == Anlageklasse.ETF && sf.klassen().get("AAA").istManuell());
    Aufteilung trAuf = sf.aufteilung(Depot.ID_TRADE_REPUBLIC);
    boolean aufKlasse = false;
    for (Aufteilung.Teil tt : trAuf.teile(new SimpleDateFormat("yyyy-MM-dd").parse("2030-02-01")))
    {
      if ("AAA".equals(tt.getSchluessel()))
        aufKlasse = tt.getKlasse() == Anlageklasse.ETF && new BigDecimal("72.00").compareTo(tt.getWert()) == 0;
    }
    pruefe("Aufteilung: AAA am neuesten Tag mit der Klasse von Hand und dem Wert 72", aufKlasse);
    pruefe("Aufteilung: jeder gespeicherte Tag hat seine Aufteilung, ihre Summe ist die Summe des Standes ohne Bargeld", trAuf.anzahlTage() == 8 && Auswertung.summe(sf.positionen(trK)) != null
        && Auswertung.summe(Klassen.ohneBargeld(sf.positionen(trK))).compareTo(trAuf.summe(new SimpleDateFormat("yyyy-MM-dd").parse("2030-02-01"), null)) == 0);
    boolean alleTageGleich = true;
    boolean keinBargeldTeil = true;
    for (StandInfo si : sf.staende(Depot.ID_TRADE_REPUBLIC))
    {
      Date siTag = new SimpleDateFormat("yyyy-MM-dd").parse(si.getTag());
      alleTageGleich &= trAuf.summe(siTag, null).compareTo(si.getSummeOhneBargeld()) == 0;
      for (Aufteilung.Teil tt : trAuf.teile(siTag))
        keinBargeldTeil &= tt.getKlasse() != Anlageklasse.BARGELD;
    }
    pruefe("Aufteilung: an jedem Tag Summe der Teile gleich Summe des Standes ohne Bargeld", alleTageGleich);
    pruefe("Aufteilung: kein Teil hat die Klasse Bargeld", keinBargeldTeil);
    Entwicklung trEnt = sf.entwicklung(Depot.ID_TRADE_REPUBLIC);
    Entwicklung.Gefiltert trAlle = trEnt.gefiltert(new java.util.function.Predicate<Aufteilung.Teil>()
    {
      public boolean test(Aufteilung.Teil x)
      {
        return true;
      }
    });
    pruefe("Entwicklung: ohne Auswahl dieselben Punkte wie der Gesamtverlauf", trAlle.getOhneAufteilung() == 0 && trAlle.getPunkte().size() == trEnt.getPunkte().size());
    Entwicklung.Gefiltert trOhneKrypto = trEnt.gefiltert(new java.util.function.Predicate<Aufteilung.Teil>()
    {
      public boolean test(Aufteilung.Teil x)
      {
        return !"AAA".equals(x.getSchluessel());
      }
    });
    pruefe("Entwicklung: ohne AAA bleibt am neuesten Tag das Papier B (4) und das Bargeld", trOhneKrypto.getPunkte().size() == trEnt.getPunkte().size()
        && trOhneKrypto.getPunkte().get(trOhneKrypto.getPunkte().size() - 1).getWert().compareTo(trEnt.getPunkte().get(trEnt.getPunkte().size() - 1).getWert()) < 0);
    sf.klasseManuellSpeichern("AAA", null);
    pruefe("Klassen: Zuordnung von Hand aufgehoben, es gilt wieder Krypto aus dem Export", sf.klassen().get("AAA").getKlasse() == Anlageklasse.KRYPTO
        && !sf.klassen().get("AAA").istManuell());

    // Ein Tag spaeter: der Stand von gestern ist kein Zeilen-Tag und verschwindet, einer von Hand an anderem Tag bleibt
    sf.speichernHand(Depot.ID_TRADE_REPUBLIC, f.parse("2029-12-31 00:00:00"), new BigDecimal("500"));
    List<StandInfo> spaeter = sf.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, f.parse("2030-02-02 09:00:00")).staende;
    List<String> trTage = new ArrayList<String>();
    for (StandInfo si : sf.staende(Depot.ID_TRADE_REPUBLIC))
      trTage.add(si.getTag() + ":" + si.getQuelle());
    pruefe("TR: heutiger Stand wandert, der von gestern geht, Hand bleibt: " + trTage, spaeter.size() == 8 && sf.staende(Depot.ID_TRADE_REPUBLIC).size() == 9
        && trTage.contains("2030-02-02:CSV") && !trTage.contains("2030-02-01:CSV") && trTage.contains("2029-12-31:Hand"));

    // Gespeicherter Kurs: neu bewerten gibt den neuen Wert; ueberlappender Import ergaenzt nur
    Kurs yk = new Kurs();
    yk.setIsin("XX0000000001");
    yk.setTag(f.parse("2030-01-31 00:00:00"));
    yk.setKurs(new BigDecimal("30.00"));
    yk.setEinheit("EUR");
    yk.setQuelle("Yahoo");
    List<Kurs> yl = new ArrayList<Kurs>();
    yl.add(yk);
    sf.kurseSpeichern(yl);
    sf.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, f.parse("2030-02-02 10:00:00"));
    pruefe("TR: mit gespeichertem Kurs 30 ist die Summe 1106", new BigDecimal("1106.00").compareTo(sf.neuesterAbruf(Depot.ID_TRADE_REPUBLIC).getSumme()) == 0);

    List<CsvBuchung> ueberlappend = new ArrayList<CsvBuchung>(trb.subList(4, 7));
    CsvBuchung neueZeile = new CsvBuchung();
    neueZeile.setTransaktion("t-0008");
    neueZeile.setTag(f.parse("2030-02-02 00:00:00"));
    neueZeile.setZeit("2030-02-02T08:00:00.000Z");
    neueZeile.setArt("TRANSFER_INBOUND");
    neueZeile.setBetrag(new BigDecimal("100.00"));
    ueberlappend.add(neueZeile);
    pruefe("TR: ueberlappender Import speichert nur die neue Zeile", sf.csvBuchungenSpeichern(Depot.ID_TRADE_REPUBLIC, ueberlappend) == 1
        && sf.csvBuchungen(Depot.ID_TRADE_REPUBLIC).size() == 8);
    sf.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, f.parse("2030-02-02 11:00:00"));
    pruefe("TR: mit der neuen Einzahlung 1206", new BigDecimal("1206.00").compareTo(sf.neuesterAbruf(Depot.ID_TRADE_REPUBLIC).getSumme()) == 0);

    DepotStand trDs = null;
    for (DepotStand ds : sf.aktuelleStaende())
    {
      if (ds.getDepot().getId() == Depot.ID_TRADE_REPUBLIC)
        trDs = ds;
    }
    pruefe("TR: aktueller Stand fuer die Uebersicht ist der neueste, ohne Bargeld: Papiere plus Bargeld sind 1206",
        trDs != null && trDs.getBargeld() != null && trDs.getBargeld().signum() > 0 && new BigDecimal("1206.00").compareTo(trDs.getSumme().add(trDs.getBargeld())) == 0
        && trDs.getPositionen().size() == 2 && Klassen.ohneBargeld(trDs.getPositionen()).size() == 2
        && trDs.getBargeld().compareTo(Auswertung.bargeld(sf.positionen(sf.neuesterAbruf(Depot.ID_TRADE_REPUBLIC)), "EUR")) == 0);
    Uebersicht ut = Uebersicht.berechne(sf.aktuelleStaende(), new Date());
    boolean trZaehlt = false;
    for (Uebersicht.Zeile zz : ut.getZeilen())
    {
      if (zz.getDepot().getId() == Depot.ID_TRADE_REPUBLIC && zz.isInSumme() && trDs != null && trDs.getSumme().compareTo(zz.getWert()) == 0)
        trZaehlt = true;
    }
    pruefe("TR: Depot zaehlt in der Uebersicht mit dem Wert ohne Bargeld mit", trZaehlt);
    pruefe("TR: Papiere fuer den Kursabruf: Aktie und Krypto, ohne Bargeld", sf.papiere(Depot.ID_TRADE_REPUBLIC).size() == 2);
    // Bitpanda: dieselbe Rechnung, anderes Depot; dieselbe Muenze wie bei Trade Republic laeuft in der Uebersicht zusammen
    Depot bpd = null;
    for (Depot dd : sf.depots())
    {
      if (dd.getId() == Depot.ID_BITPANDA)
        bpd = dd;
    }
    pruefe("Bitpanda: Depot bekommt die Quelle CSV", bpd != null && bpd.isCsv() && "Bitpanda".equals(bpd.getName()));
    List<CsvBuchung> bpb = BitpandaLeser.lies(BitpandaLeserTest.beispiel()).buchungen;
    pruefe("Bitpanda: erster Import speichert 5 Zeilen", sf.csvBuchungenSpeichern(Depot.ID_BITPANDA, bpb) == 5);
    pruefe("Bitpanda: derselbe Import noch einmal speichert nichts", sf.csvBuchungenSpeichern(Depot.ID_BITPANDA, bpb) == 0);
    pruefe("Bitpanda: Zeilen der Depots werden nicht gemischt", sf.csvBuchungen(Depot.ID_BITPANDA).size() == 5 && sf.csvBuchungen(Depot.ID_TRADE_REPUBLIC).size() == 8);
    CsvBuchung rwg = null;
    for (CsvBuchung x : sf.csvBuchungen(Depot.ID_BITPANDA))
    {
      if ("b-0005".equals(x.getTransaktion()))
        rwg = x;
    }
    pruefe("Bitpanda: Einstand der Belohnung wird gespeichert und gelesen", rwg != null && new BigDecimal("0.30").compareTo(rwg.getEinstand()) == 0 && rwg.getKurs() == null);
    DepotSpeicher.CsvLauf bl = sf.csvNeuBewerten(Depot.ID_BITPANDA, f.parse("2030-03-01 12:00:00"));
    pruefe("Bitpanda: 5 Zeilen, 4 Staende", bl.buchungen == 5 && bl.staende.size() == 4);
    StandInfo bn = sf.neuesterAbruf(Depot.ID_BITPANDA);
    pruefe("Bitpanda: neuester Stand 150.30 mit 3 Positionen (AAA, BBB, Guthaben)", bn != null && new BigDecimal("150.30").compareTo(bn.getSumme()) == 0 && bn.getAnzahl() == 3);
    pruefe("Bitpanda: Papiere fuer den Kursabruf: AAA und BBB", sf.papiere(Depot.ID_BITPANDA).size() == 2);
    pruefe("Bitpanda: Yahoo-Symbole fuer die Muenzen vorbelegt", "BBB-EUR".equals(sf.symbole("Yahoo").get("BBB")) && "AAA2-EUR".equals(sf.symbole("Yahoo").get("AAA")));
    BigDecimal trAaa = null;
    for (DepotStand ds : sf.aktuelleStaende())
    {
      if (ds.getDepot().getId() != Depot.ID_TRADE_REPUBLIC)
        continue;
      for (Position pp : ds.getPositionen())
      {
        if ("AAA".equals(pp.getIsin()))
          trAaa = pp.getStueck();
      }
    }
    boolean beide = false;
    for (Position pp : Uebersicht.berechne(sf.aktuelleStaende(), new Date()).getPapiere())
    {
      if ("AAA".equals(pp.getIsin()) && String.valueOf(pp.getDepot()).contains("Bitpanda") && String.valueOf(pp.getDepot()).contains("Trade Republic")
          && trAaa != null && trAaa.add(new BigDecimal("0.603")).compareTo(pp.getStueck()) == 0)
        beide = true;
    }
    pruefe("Uebersicht: AAA aus Trade Republic und Bitpanda (0.603) ist ein Papier mit der Summe der Stuecke", beide && trAaa != null && trAaa.signum() > 0);

    DepotSpeicher sleer = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:trleer;DB_CLOSE_DELAY=-1")));
    sleer.anlegen();
    sleer.platzhalterAnlegen();
    boolean hinweisCsv = false;
    for (Uebersicht.Zeile zz : Uebersicht.berechne(sleer.aktuelleStaende(), new Date()).getZeilen())
    {
      if (zz.getDepot().getId() == Depot.ID_TRADE_REPUBLIC && !zz.isInSumme() && String.valueOf(zz.getHinweis()).contains("CSV"))
        hinweisCsv = true;
    }
    pruefe("TR: ohne Import steht in der Uebersicht, dass noch keine CSV-Datei importiert ist", hinweisCsv);
    pruefe("TR: ohne Import gibt es keine Staende", sleer.staende(Depot.ID_TRADE_REPUBLIC).size() == 0 && sleer.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, new Date()).staende.size() == 0);

    // ---- Loeschen: ein Papier aus einem Depot, ein ganzes Depot leeren
    DepotSpeicher sLo = new DepotSpeicher(new Jdbc(DriverManager.getConnection("jdbc:h2:mem:loeschen;DB_CLOSE_DELAY=-1")));
    sLo.anlegen();
    sLo.platzhalterAnlegen();
    Date lt1 = dtag.parse("2030-03-01");
    Date lt2 = dtag.parse("2030-03-05");
    List<Position> lA = new ArrayList<Position>();
    lA.add(pos("XX0000000071", "Papier eins", "10", "100", "1000.00", "EUR", lt1));
    lA.add(pos("XX0000000072", "Papier zwei", "5", "100", "500.00", "EUR", lt1));
    lA.add(pos("XX0000000073", "Papier drei", "1", null, null, "EUR", lt1));
    List<Position> lB = new ArrayList<Position>();
    lB.add(pos("XX0000000071", "Papier eins", "11", "100", "1100.00", "EUR", lt2));
    sLo.speichern(70, lt1, null, "FinTS", lA);
    sLo.speichern(70, lt2, null, "FinTS", lB);
    sLo.speichernHand(70, dtag.parse("2030-02-01"), new BigDecimal("900.00"));
    sLo.speichern(71, lt1, null, "FinTS", lA); // anderes Depot mit denselben Papieren
    List<Umsatz> lu = new ArrayList<Umsatz>();
    lu.add(umsatz("2030-01-10", "XX0000000071", "Kauf", "10", "100.00", "L1"));
    lu.add(umsatz("2030-01-11", "XX0000000072", "Kauf", "5", "100.00", "L2"));
    lu.add(umsatz("2030-02-12", "XX0000000072", "Verkauf", "1", "100.00", "L3"));
    sLo.umsaetzeSpeichern(70, lu);
    Kurs lk = new Kurs();
    lk.setIsin("XX0000000071");
    lk.setTag(lt1);
    lk.setKurs(new BigDecimal("100"));
    lk.setEinheit("EUR");
    lk.setQuelle("Manuell");
    sLo.kursSpeichern(lk);
    sLo.klasseManuellSpeichern("XX0000000071", Anlageklasse.AKTIE);

    DepotSpeicher.LoeschZahlen lv = sLo.papierVorschau(70, "XX0000000071");
    pruefe("Loeschen: Vorschau Papier eins: 2 Staende, 2 Positionen, 1 Umsatz, keine CSV-Zeile",
        lv.getStaende() == 2 && lv.getPositionen() == 2 && lv.getUmsaetze() == 1 && lv.getBuchungen() == 0 && !lv.istLeer());
    pruefe("Loeschen: die Vorschau aendert nichts", sLo.staende(70).size() == 3 && sLo.umsaetze(70).size() == 3);
    pruefe("Loeschen: unbekanntes Papier hat eine leere Vorschau", sLo.papierVorschau(70, "XX9999999999").istLeer());
    DepotSpeicher.LoeschZahlen lz = sLo.papierLoeschen(70, "XX0000000071", new Date());
    pruefe("Loeschen: Papier eins: Zahlen wie in der Vorschau, ein Stand entfaellt",
        lz.getStaende() == 2 && lz.getPositionen() == 2 && lz.getUmsaetze() == 1 && lz.getLeereStaende() == 1);
    StandInfo ls1 = null;
    StandInfo lsh = null;
    for (StandInfo si : sLo.staende(70))
    {
      if ("2030-03-01".equals(si.getTag()))
        ls1 = si;
      if ("2030-02-01".equals(si.getTag()))
        lsh = si;
    }
    pruefe("Loeschen: zwei Staende bleiben, der Stand vom 5.3. (nur Papier eins) entfaellt", sLo.staende(70).size() == 2 && ls1 != null && lsh != null);
    pruefe("Loeschen: die Summe sinkt um den Wert des Papiers (1500 auf 500), eine Position weniger, ein Papier ohne Kurs bleibt gezaehlt",
        ls1 != null && new BigDecimal("500.00").compareTo(ls1.getSumme()) == 0 && ls1.getAnzahl() == 2 && ls1.getOhneKurs() == 1);
    pruefe("Loeschen: Stand von Hand bleibt, wie er war", lsh != null && new BigDecimal("900.00").compareTo(lsh.getSumme()) == 0);
    List<Position> lp = ls1 != null ? sLo.positionen(ls1) : new ArrayList<Position>();
    boolean eins = false;
    for (Position x : lp)
    {
      if ("XX0000000071".equals(x.getIsin()))
        eins = true;
    }
    pruefe("Loeschen: die anderen Papiere bleiben im Stand, Papier eins nicht", lp.size() == 2 && !eins);
    pruefe("Loeschen: Umsaetze von Papier zwei bleiben, die von Papier eins sind weg", sLo.umsaetze(70).size() == 2);
    StandInfo l71 = sLo.staende(71).size() == 1 ? sLo.staende(71).get(0) : null;
    pruefe("Loeschen: das andere Depot mit demselben Papier bleibt unberuehrt",
        l71 != null && new BigDecimal("1500.00").compareTo(l71.getSumme()) == 0 && sLo.positionen(l71).size() == 3);
    boolean kursDa = false;
    for (Kurs x : sLo.kurse().values())
    {
      if ("XX0000000071".equals(x.getIsin()))
        kursDa = true;
    }
    pruefe("Loeschen: Kurs und Klasse des Papiers bleiben", kursDa && sLo.klassen().containsKey("XX0000000071"));

    DepotSpeicher.LoeschZahlen dv = sLo.depotVorschau(70);
    pruefe("Depot leeren: Vorschau: 2 Staende (einer von Hand), 2 Positionen, 2 Umsaetze",
        dv.getStaende() == 2 && dv.getHandStaende() == 1 && dv.getPositionen() == 2 && dv.getUmsaetze() == 2 && dv.getBuchungen() == 0);
    DepotSpeicher.LoeschZahlen lDz = sLo.depotLeeren(70);
    pruefe("Depot leeren: gleiche Zahlen wie in der Vorschau", lDz.getStaende() == 2 && lDz.getHandStaende() == 1 && lDz.getPositionen() == 2 && lDz.getUmsaetze() == 2);
    pruefe("Depot leeren: nichts mehr da", sLo.staende(70).size() == 0 && sLo.umsaetze(70).size() == 0 && sLo.depotVorschau(70).istLeer());
    pruefe("Depot leeren: das andere Depot bleibt", sLo.staende(71).size() == 1 && sLo.positionen(sLo.staende(71).get(0)).size() == 3);
    pruefe("Depot leeren: Kurse und Klassen bleiben", sLo.kurse().size() > 0 && sLo.klassen().containsKey("XX0000000071"));

    // Trade Republic: die CSV-Zeilen eines Papiers gehen mit, Bestand und Bargeld werden danach ohne sie gerechnet
    Date lheute = dtag.parse("2030-02-01");
    sLo.csvBuchungenSpeichern(Depot.ID_TRADE_REPUBLIC, TradeRepublicLeser.lies(TradeRepublicLeserTest.beispiel()).buchungen);
    sLo.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, lheute);
    DepotSpeicher.LoeschZahlen tv = sLo.papierVorschau(Depot.ID_TRADE_REPUBLIC, "XX0000000001");
    pruefe("Loeschen TR: Vorschau: 3 CSV-Zeilen (Kauf, Dividende, Verkauf) und Positionen in mehreren Staenden", tv.getBuchungen() == 3 && tv.getPositionen() > 1 && tv.getStaende() > 1);
    DepotSpeicher.LoeschZahlen tz = sLo.papierLoeschen(Depot.ID_TRADE_REPUBLIC, "XX0000000001", lheute);
    pruefe("Loeschen TR: 3 Zeilen entfernt, 4 bleiben", tz.getBuchungen() == 3 && sLo.csvBuchungen(Depot.ID_TRADE_REPUBLIC).size() == 4);
    boolean aktieNoch = false;
    for (StandInfo si : sLo.staende(Depot.ID_TRADE_REPUBLIC))
    {
      for (Position x : sLo.positionen(si))
      {
        if ("XX0000000001".equals(x.getIsin()))
          aktieNoch = true;
      }
    }
    pruefe("Loeschen TR: die Aktie steht in keinem Stand mehr (auch nicht nach dem Neurechnen)", !aktieNoch && sLo.staende(Depot.ID_TRADE_REPUBLIC).size() > 0);
    StandInfo ltn = sLo.neuesterAbruf(Depot.ID_TRADE_REPUBLIC);
    List<Position> ltp = ltn != null ? sLo.positionen(ltn) : new ArrayList<Position>();
    BigDecimal lbarg = null;
    boolean muenze = false;
    for (Position x : ltp)
    {
      if ("AAA".equals(x.getIsin()))
        muenze = true;
      if (hibiscus.depot.model.CsvQuelle.istBargeld(x.getName()))
        lbarg = x.getWert();
    }
    pruefe("Loeschen TR: neuester Stand hat nur noch die Muenze und das Bargeld", ltp.size() == 2 && muenze);
    pruefe("Loeschen TR: Bargeld ohne die Buchungen der Aktie gerechnet (1000 - 50 + 2 = 952)", lbarg != null && new BigDecimal("952.00").compareTo(lbarg) == 0);
    pruefe("Loeschen TR: Kurs-Symbol der Muenze bleibt", "AAA-EUR".equals(sLo.symbole("Yahoo").get("AAA")));
    DepotSpeicher.LoeschZahlen tm = sLo.papierLoeschen(Depot.ID_TRADE_REPUBLIC, "AAA", lheute);
    pruefe("Loeschen TR: Muenze (Kryptoschluessel ist das Kuerzel): 2 Zeilen entfernt, Einzahlung und Zinsen bleiben", tm.getBuchungen() == 2 && sLo.csvBuchungen(Depot.ID_TRADE_REPUBLIC).size() == 2);
    DepotSpeicher.LoeschZahlen tl = sLo.depotLeeren(Depot.ID_TRADE_REPUBLIC);
    pruefe("Depot leeren TR: Zeilen und Staende weg, das Depot bleibt in der Liste", tl.getBuchungen() == 2 && sLo.csvBuchungen(Depot.ID_TRADE_REPUBLIC).size() == 0
        && sLo.staende(Depot.ID_TRADE_REPUBLIC).size() == 0 && sLo.depotVorschau(Depot.ID_TRADE_REPUBLIC).istLeer());
    boolean trListe = false;
    for (Depot dd : sLo.depots())
    {
      if (dd.getId() == Depot.ID_TRADE_REPUBLIC)
        trListe = true;
    }
    pruefe("Depot leeren TR: Trade Republic steht weiter in der Liste der Depots", trListe);
    pruefe("Depot leeren TR: ein neuer Import danach funktioniert wie beim ersten Mal",
        sLo.csvBuchungenSpeichern(Depot.ID_TRADE_REPUBLIC, TradeRepublicLeser.lies(TradeRepublicLeserTest.beispiel()).buchungen) == 7
        && sLo.csvNeuBewerten(Depot.ID_TRADE_REPUBLIC, lheute).staende.size() == 8);

    // Eine Datei, die nur ein einziges Papier enthaelt: nach dem Loeschen ist nichts mehr zu rechnen, die berechneten Staende entfallen
    CsvBuchung lb = new CsvBuchung();
    lb.setTransaktion("l-0001");
    lb.setTag(dtag.parse("2030-01-03"));
    lb.setZeit("2030-01-03T09:00:00.000Z");
    lb.setKategorie("TRADING");
    lb.setArt("BUY");
    lb.setKlasse("STOCK");
    lb.setName("Beispiel Einzelwert");
    lb.setSymbol("XX0000000088");
    lb.setSchluessel("XX0000000088");
    lb.setStueck(new BigDecimal("1"));
    lb.setKurs(new BigDecimal("10.00"));
    lb.setBetrag(new BigDecimal("-10.00"));
    List<CsvBuchung> lbl = new ArrayList<CsvBuchung>();
    lbl.add(lb);
    sLo.csvBuchungenSpeichern(Depot.ID_BITPANDA, lbl);
    sLo.csvNeuBewerten(Depot.ID_BITPANDA, lheute);
    pruefe("Loeschen CSV: vor dem Loeschen gibt es berechnete Staende", sLo.staende(Depot.ID_BITPANDA).size() > 0);
    sLo.papierLoeschen(Depot.ID_BITPANDA, "XX0000000088", lheute);
    pruefe("Loeschen CSV: war es das einzige Papier, sind Zeilen und berechnete Staende weg", sLo.csvBuchungen(Depot.ID_BITPANDA).size() == 0
        && sLo.staende(Depot.ID_BITPANDA).size() == 0);


    // ---- Bargeld: je Stand getrennt gespeichert, alte Tabellen werden nachgetragen, kein Bargeld in Verlauf, Aufteilung und Uebersicht
    {
      Connection cBg = DriverManager.getConnection("jdbc:h2:mem:bargeldalt;DB_CLOSE_DELAY=-1");
      SqlZugriff dBg = new Jdbc(cBg);
      // Tabellen aus Version 0.24: der Stand hat die Spalte bargeld noch nicht
      dBg.update("create table hibdepot_stand (id varchar(36) not null, konto_id int not null, tag varchar(10) not null, abgerufen varchar(19) not null, "
          + "bank_zeit varchar(19), quelle varchar(30), waehrung varchar(3), summe decimal(24,6), anzahl int not null, ohne_kurs int not null, primary key (id))");
      dBg.update("create table hibdepot_position (id varchar(36) not null, stand_id varchar(36) not null, nr int not null, isin varchar(12), wkn varchar(10), "
          + "name varchar(255), stueck decimal(24,6), bestandsart varchar(20), kurs decimal(24,6), kurs_einheit varchar(10), kurs_zeit varchar(19), "
          + "kurs_art varchar(255), wert decimal(24,6), waehrung varchar(3), einstand decimal(24,6), einstand_einheit varchar(10), klasse varchar(30), primary key (id))");
      dBg.update("insert into hibdepot_stand values ('sb1', 80, '2030-05-01', '2030-05-01 10:00:00', null, 'Flex', 'EUR', 1500, 2, 0)");
      dBg.update("insert into hibdepot_position (id,stand_id,nr,isin,name,wert,waehrung,klasse) values ('b11', 'sb1', 0, 'XX0000000091', 'Beispiel Aktie', 1000, 'EUR', 'Aktien')");
      dBg.update("insert into hibdepot_position (id,stand_id,nr,name,wert,waehrung,klasse) values ('b12', 'sb1', 1, 'Bargeld und Abgrenzungen', 500, 'EUR', 'Bargeld')");
      dBg.update("insert into hibdepot_stand values ('sb2', 80, '2030-05-02', '2030-05-02 10:00:00', null, 'CSV', 'EUR', 1700, 2, 0)");
      dBg.update("insert into hibdepot_position (id,stand_id,nr,isin,name,wert,waehrung) values ('b21', 'sb2', 0, 'XX0000000091', 'Beispiel Aktie', 1100, 'EUR')");
      dBg.update("insert into hibdepot_position (id,stand_id,nr,name,wert,waehrung) values ('b22', 'sb2', 1, 'Verrechnungskonto (Bargeld)', 600, 'EUR')");
      dBg.update("insert into hibdepot_position (id,stand_id,nr,name,wert,waehrung,klasse) values ('b23', 'sb2', 2, 'Bargeld in Dollar', 90, 'USD', 'Bargeld')");
      dBg.update("insert into hibdepot_stand values ('sb3', 80, '2030-05-03', '2030-05-03 10:00:00', null, 'Hand', 'EUR', 1800, 0, 0)");
      dBg.update("insert into hibdepot_stand values ('sb4', 81, '2030-05-01', '2030-05-01 10:00:00', null, 'FinTS', 'EUR', 300, 1, 0)");
      dBg.update("insert into hibdepot_position (id,stand_id,nr,isin,name,wert,waehrung) values ('b41', 'sb4', 0, 'XX0000000092', 'Beispiel Fonds', 300, 'EUR')");
      DepotSpeicher sBg = new DepotSpeicher(dBg);
      sBg.anlegen();
      pruefe("Bargeld: alter Stand mit Klasse Bargeld: 500 nachgetragen", new BigDecimal("500.00").compareTo(bargeldAm(sBg, 80, "2030-05-01")) == 0);
      pruefe("Bargeld: alter Stand mit festem Namen ohne Klasse: 600, die Zeile in Dollar zaehlt nicht", new BigDecimal("600.00").compareTo(bargeldAm(sBg, 80, "2030-05-02")) == 0);
      pruefe("Bargeld: Stand ohne Positionen bleibt ohne Angabe", bargeldAm(sBg, 80, "2030-05-03") == null);
      pruefe("Bargeld: Stand einer Bank ohne Bargeld-Zeile hat 0", bargeldAm(sBg, 81, "2030-05-01") != null && bargeldAm(sBg, 81, "2030-05-01").signum() == 0);
      sBg.anlegen();
      pruefe("Bargeld: zweiter Lauf aendert nichts", new BigDecimal("500.00").compareTo(bargeldAm(sBg, 80, "2030-05-01")) == 0
          && bargeldAm(sBg, 80, "2030-05-03") == null);
      pruefe("Bargeld: Summe ohne Bargeld je Stand", new BigDecimal("1000.00").compareTo(sBg.staende(80).get(2).getSummeOhneBargeld()) == 0
          && new BigDecimal("1100.00").compareTo(sBg.staende(80).get(1).getSummeOhneBargeld()) == 0
          && new BigDecimal("1800.00").compareTo(sBg.staende(80).get(0).getSummeOhneBargeld()) == 0);

      List<hibiscus.depot.model.StandPunkt> vBg = sBg.verlauf(80);
      pruefe("Bargeld: Verlauf ohne Bargeld (1000, 1100; der Stand von Hand gilt ganz)", vBg.size() == 3 && new BigDecimal("1000.00").compareTo(vBg.get(0).getSumme()) == 0
          && new BigDecimal("1100.00").compareTo(vBg.get(1).getSumme()) == 0 && new BigDecimal("1800.00").compareTo(vBg.get(2).getSumme()) == 0);
      pruefe("Bargeld: Verlauf einer Bank ohne Bargeld ist die Summe", sBg.verlauf(81).size() == 1 && new BigDecimal("300.00").compareTo(sBg.verlauf(81).get(0).getSumme()) == 0);

      Aufteilung aBg = sBg.aufteilung(80);
      Date tBg = new SimpleDateFormat("yyyy-MM-dd").parse("2030-05-02");
      pruefe("Bargeld: Aufteilung ohne Bargeld-Zeilen, der Tag bleibt", aBg.hat(tBg) && aBg.teile(tBg).size() == 1
          && new BigDecimal("1100.00").compareTo(aBg.summe(tBg, null)) == 0 && !aBg.hat(new SimpleDateFormat("yyyy-MM-dd").parse("2030-05-03")));

      // Uebersicht: Depot 80 hat als neuesten echten Abruf den CSV-Stand vom 2. Mai
      List<Depot> kBg = new ArrayList<Depot>();
      kBg.add(new Depot(80, "Depot Lambda", "Bank Lambda", Depot.QUELLE_FINTS, "EUR"));
      kBg.add(new Depot(81, "Depot My", "Bank My", Depot.QUELLE_FINTS, "EUR"));
      sBg.depotsAbgleichen(kBg);
      List<DepotStand> dsBg = sBg.aktuelleStaende();
      DepotStand d80 = null;
      for (DepotStand ds : dsBg)
      {
        if (ds.getDepot().getId() == 80)
          d80 = ds;
      }
      pruefe("Bargeld: aktueller Stand ohne Bargeld: Summe 1100, Bargeld 600, nur das Papier unter den Positionen", d80 != null
          && new BigDecimal("1100.00").compareTo(d80.getSumme()) == 0 && new BigDecimal("600.00").compareTo(d80.getBargeld()) == 0
          && d80.getPositionen().size() == 1 && "XX0000000091".equals(d80.getPositionen().get(0).getIsin()));
      Uebersicht uBg = Uebersicht.berechne(dsBg, new Date());
      pruefe("Bargeld: Uebersicht zaehlt 1100 + 300 und zeigt 600 Bargeld daneben", uBg.getSumme() != null && new BigDecimal("1400.00").compareTo(uBg.getSumme()) == 0
          && uBg.getBargeld() != null && new BigDecimal("600.00").compareTo(uBg.getBargeld()) == 0);

      // neu gespeicherter Stand (Abruf): das Bargeld wird beim Schreiben getrennt
      List<Position> neuBg = new ArrayList<Position>();
      neuBg.add(pos("XX0000000091", "Beispiel Aktie", "10", "120", "1200.00", "EUR", kursZeit));
      Position barNeu = new Position();
      barNeu.setName("Bargeld und Abgrenzungen");
      barNeu.setWert(new BigDecimal("250.00"));
      barNeu.setWertWaehrung("EUR");
      neuBg.add(barNeu);
      StandInfo siBg = sBg.speichern(81, f.parse("2030-05-04 10:00:00"), null, "FinTS", neuBg);
      pruefe("Bargeld: beim Speichern getrennt (250), die Summe bleibt die ganze", siBg.getBargeld() != null && new BigDecimal("250.00").compareTo(siBg.getBargeld()) == 0
          && new BigDecimal("1450.00").compareTo(siBg.getSumme()) == 0 && new BigDecimal("250.00").compareTo(bargeldAm(sBg, 81, "2030-05-04")) == 0);
      pruefe("Bargeld: Verlauf der Bank nach dem neuen Stand: 300, 1200", sBg.verlauf(81).size() == 2
          && new BigDecimal("1200.00").compareTo(sBg.verlauf(81).get(1).getSumme()) == 0);
      // Kurve zwischen den Staenden: das Bargeld des Ankers (letzter Abruf) zaehlt nicht mit
      List<Position> ankerBg = new ArrayList<Position>();
      ankerBg.add(pos("XX0000000093", "Beispiel Aktie drei", "10", "120", "1200.00", "EUR", kursZeit));
      Position barAnker = new Position();
      barAnker.setName("Bargeld und Abgrenzungen");
      barAnker.setWert(new BigDecimal("250.00"));
      barAnker.setWertWaehrung("EUR");
      ankerBg.add(barAnker);
      sBg.speichern(82, f.parse("2030-05-10 10:00:00"), null, "FinTS", ankerBg);
      List<Umsatz> uKurve = new ArrayList<Umsatz>();
      uKurve.add(umsatz("2030-05-06", "XX0000000093", "Kauf", "10", "100.00", "B1"));
      sBg.umsaetzeSpeichern(82, uKurve);
      Kurs kKurve = new Kurs();
      kKurve.setIsin("XX0000000093");
      kKurve.setTag(new SimpleDateFormat("yyyy-MM-dd").parse("2030-05-06"));
      kKurve.setKurs(new BigDecimal("100"));
      kKurve.setEinheit("EUR");
      kKurve.setQuelle("Manuell");
      sBg.kursSpeichern(kKurve);
      Entwicklung eKurve = sBg.entwicklung(82);
      boolean nurPapiere = eKurve.getPunkte().size() >= 5;
      for (hibiscus.depot.model.Punkt pk : eKurve.getPunkte())
        nurPapiere &= new BigDecimal("1000.00").compareTo(pk.getWert()) == 0 || new BigDecimal("1200.00").compareTo(pk.getWert()) == 0;
      pruefe("Bargeld: die Kurve zwischen den Staenden hat nur den Wert der Papiere (1000 aus Bestand mal Kurs, 1200 am Stand), nie 1250 oder 1450", nurPapiere);
      Date tKurve = new SimpleDateFormat("yyyy-MM-dd").parse("2030-05-08");
      pruefe("Bargeld: die Aufteilung eines gerechneten Tages hat kein Bargeld", eKurve.getAufteilung().hat(tKurve) && eKurve.getAufteilung().teile(tKurve).size() == 1
          && new BigDecimal("1000.00").compareTo(eKurve.getAufteilung().summe(tKurve, null)) == 0);

      // ---- Cash-Ansichten: welche Depots Bargeld haben, sein Verlauf und die Tabelle der Staende
      List<Position> ohneBargeldZeile = new ArrayList<Position>();
      ohneBargeldZeile.add(pos("XX0000000094", "Beispiel Aktie vier", "10", "120", "1200.00", "EUR", kursZeit));
      sBg.speichern(83, f.parse("2030-05-04 10:00:00"), null, "FinTS", ohneBargeldZeile);
      java.util.Set<Integer> mitCash = sBg.depotsMitBargeld();
      pruefe("Cash: Depots mit Bargeld sind 80, 81 (neuer Stand mit 250) und 82, nicht 83 mit nur 0", mitCash.size() == 3 && mitCash.contains(Integer.valueOf(80))
          && mitCash.contains(Integer.valueOf(81)) && mitCash.contains(Integer.valueOf(82)) && !mitCash.contains(Integer.valueOf(83)));
      // Stand vom 29.4. in Dollar, Nachtrag vom 30.4., zweiter Stand am 2.5. am Abend
      dBg.update("insert into hibdepot_stand values ('sb5', 80, '2030-04-30', '2030-04-30 10:00:00', null, 'Nachtrag', 'EUR', 900, 1, 0, 0)");
      dBg.update("insert into hibdepot_stand values ('sb6', 80, '2030-04-29', '2030-04-29 10:00:00', null, 'FinTS', 'USD', 800, 1, 0, 70)");
      dBg.update("insert into hibdepot_stand values ('sb7', 80, '2030-05-02', '2030-05-02 18:00:00', null, 'CSV', 'EUR', 1750, 0, 0, 650)");
      List<hibiscus.depot.model.Punkt> cv = sBg.bargeldVerlauf(80);
      pruefe("Cash: Verlauf mit zwei Tagen (500, 650); ohne Nachtrag, ohne Dollar, ohne Stand von Hand, der spaetere Stand des Tages gilt", cv.size() == 2
          && new BigDecimal("500.00").compareTo(cv.get(0).getWert()) == 0 && new BigDecimal("650.00").compareTo(cv.get(1).getWert()) == 0
          && cv.get(0).getTag().before(cv.get(1).getTag()));
      List<hibiscus.depot.model.Punkt> cv81 = sBg.bargeldVerlauf(81);
      pruefe("Cash: eine Bank mit Angabe 0 hat 0 und danach 250 im Verlauf", cv81.size() == 2 && cv81.get(0).getWert().signum() == 0
          && new BigDecimal("250.00").compareTo(cv81.get(1).getWert()) == 0);
      pruefe("Cash: ein Depot ohne Staende hat keinen Verlauf", sBg.bargeldVerlauf(99).size() == 0);

      List<Depot> cashDepots = new ArrayList<Depot>();
      cashDepots.add(new Depot(80, "Depot Lambda", "Bank Lambda", Depot.QUELLE_FINTS, "EUR"));
      List<hibiscus.depot.model.BargeldStand> bs = sBg.bargeldStaende(cashDepots);
      pruefe("Cash: sechs Staende des Depots, neueste zuerst, am selben Tag der spaetere vor dem fruehen", bs.size() == 6 && "2030-05-03".equals(bs.get(0).getTag())
          && "2030-05-02".equals(bs.get(1).getTag()) && "2030-05-02".equals(bs.get(2).getTag()) && "2030-04-29".equals(bs.get(5).getTag())
          && bs.get(1).getAbgerufen().after(bs.get(2).getAbgerufen()));
      pruefe("Cash: Stand von Hand und Nachtrag haben kein Bargeld, nur die Summe", bs.get(0).getBargeld() == null && bs.get(0).getHinweis() != null
          && bs.get(4).getBargeld() == null && "2030-04-30".equals(bs.get(4).getTag()) && new BigDecimal("900.00").compareTo(bs.get(4).getSumme()) == 0);
      pruefe("Cash: Stand mit Bargeld 650 hat Papiere 1100", new BigDecimal("650.00").compareTo(bs.get(1).getBargeld()) == 0
          && new BigDecimal("1100.00").compareTo(bs.get(1).getPapiere()) == 0 && "Depot Lambda".equals(bs.get(1).getDepot()));
      cashDepots.add(new Depot(81, "Depot My", "Bank My", Depot.QUELLE_FINTS, "EUR"));
      List<hibiscus.depot.model.BargeldStand> bs2 = sBg.bargeldStaende(cashDepots);
      pruefe("Cash: mehrere Depots in einer Tabelle (sechs plus zwei), das juengste ist von Depot My am 4.5.", bs2.size() == 8 && "2030-05-04".equals(bs2.get(0).getTag())
          && "Depot My".equals(bs2.get(0).getDepot()));
      cBg.close();
    }

    conn.close();
    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in DepotSpeicherTest");
      System.exit(1);
    }
    System.out.println("DepotSpeicherTest: alles in Ordnung");
  }
}
