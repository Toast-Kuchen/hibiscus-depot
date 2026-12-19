package hibiscus.depot.kurse;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import hibiscus.depot.io.Json;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Kennung;
import hibiscus.depot.model.Papier;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Arbeit hinter der Analyse-Seite, ohne Oberflaeche: welche Papiere zur Schnellwahl stehen, Kerzen holen und zwischenspeichern,
 * ein Papier suchen (Symbol, WKN, ISIN oder Name). Jede Antwort ist ein fertiger JSON-Text, den die Seite versteht.
 *
 * Kerzen: Beim ersten Mal holt die Quelle vier Jahre, danach nur noch die letzten Tage (mit zehn Tagen Ueberlappung, damit auch ein
 * zuvor unvollstaendiger letzter Tag erneuert wird). Ein gespeicherter Stand, der juenger als eine Viertelstunde ist, wird ohne
 * Netzzugriff gezeigt. Ist die Quelle nicht erreichbar, zeigt die Seite den gespeicherten Stand mit einem Hinweis; gibt es keinen,
 * meldet sie den Fehler.
 *
 * Die Quelle sieht nur Symbole, Suchtexte und Zeitraeume, nie Bestaende oder Betraege.
 */
public class AnalyseDienst
{
  /** Hoechste Zahl Kerzen, die die Seite bekommt (etwa fuenf Jahre). */
  public final static int MAX_KERZEN = 1300;
  /** So viele Jahre holt die Quelle beim ersten Mal. */
  public final static int JAHRE_START = 4;
  /** So viele Tage vor dem juengsten gespeicherten Tag beginnt ein Nachholen. */
  public final static int UEBERLAPP_TAGE = 10;
  /** So lange (in Minuten) gilt ein gespeicherter Stand als frisch genug. */
  public final static int FRISCH_MINUTEN = 15;
  /** Hoechste Zahl Suchtreffer, die die Seite bekommt. */
  public final static int MAX_TREFFER = 20;
  /** Hoechste Zahl Schlagzeilen, die die Seite bekommt. */
  public final static int MAX_NACHRICHTEN = 10;
  /** Hoechste Zahl allgemeiner Schlagzeilen (alle gewaehlten Quellen zusammen), die die Seite bekommt. */
  public final static int MAX_ALLGEMEIN = 20;
  /** Hoechste Zahl Quellen in einer Anfrage nach allgemeinen Schlagzeilen. */
  public final static int MAX_QUELLEN = 8;
  /** Hoechste Zahl Stichworte im Filter, und laengstes Stichwort. */
  public final static int MAX_STICHWORTE = 5;
  public final static int MAX_STICHWORT = 60;
  /** Wie viele gelieferte Links sich der Dienst merkt (nur diese darf die Seite im Browser oeffnen lassen). */
  public final static int MAX_LINKS = 300;
  /** Laengster Suchtext, den die Kursquelle annimmt. */
  private final static int MAX_SUCHTEXT = 60;

  private final static Pattern SYMBOL = Pattern.compile("[A-Za-z0-9.^=\\-]{1,24}");
  /** Ein Abruf zur Zeit: sonst koennten zwei Anfragen nach demselben Symbol gleichzeitig dieselben Zeilen schreiben. */
  private final static Object SPERRE = new Object();

  private final DepotSpeicher speicher;
  private final Kursquelle quelle;
  private final WknAufloeser wkn;
  private final AllgemeineNachrichten allgemein;
  /** Die Links der zuletzt gelieferten Schlagzeilen (aelteste zuerst). */
  private final java.util.LinkedHashSet<String> links = new java.util.LinkedHashSet<String>();

  /** Ein Papier der Schnellwahl. */
  public static class Schnell
  {
    private final String name;
    private final String isin;
    private final String symbol;

    public Schnell(String name, String isin, String symbol)
    {
      this.name = name;
      this.isin = isin;
      this.symbol = symbol;
    }

    public String getName()
    {
      return this.name;
    }

    public String getIsin()
    {
      return this.isin;
    }

    public String getSymbol()
    {
      return this.symbol;
    }
  }

  /**
   * @param speicher der Speicher (Papiere, Symbole, Kerzen).
   * @param quelle die Kursquelle.
   */
  public AnalyseDienst(DepotSpeicher speicher, Kursquelle quelle)
  {
    this(speicher, quelle, null);
  }

  /**
   * @param speicher der Speicher (Papiere, Symbole, Kerzen).
   * @param quelle die Kursquelle.
   * @param wkn Dienst, der eine WKN zuordnen kann, wenn die Kursquelle sie nicht kennt (zum Beispiel OpenFIGI); null: kein solcher Dienst.
   */
  public AnalyseDienst(DepotSpeicher speicher, Kursquelle quelle, WknAufloeser wkn)
  {
    this(speicher, quelle, wkn, null);
  }

  /**
   * @param speicher der Speicher (Papiere, Symbole, Kerzen).
   * @param quelle die Kursquelle.
   * @param wkn Dienst, der eine WKN zuordnen kann (oder null).
   * @param allgemein Quelle allgemeiner Schlagzeilen (zum Beispiel Nachrichten-Feeds); null: keine solche Quelle.
   */
  public AnalyseDienst(DepotSpeicher speicher, Kursquelle quelle, WknAufloeser wkn, AllgemeineNachrichten allgemein)
  {
    this.speicher = speicher;
    this.quelle = quelle;
    this.wkn = wkn;
    this.allgemein = allgemein;
  }

  /**
   * @return die Papiere, die in einem sichtbaren Depot liegen (keine Anleihen, keine verkauften) und zu denen ein Symbol der Quelle
   *         gespeichert ist, sortiert nach Name; ein Papier in mehreren Depots erscheint einmal.
   * @throws Exception
   */
  public List<Schnell> schnellwahl() throws Exception
  {
    Map<String, String> symbole = this.speicher.symbole(this.quelle.getName());
    Map<String, Schnell> map = new LinkedHashMap<String, Schnell>();
    for (Depot d : this.speicher.depots())
    {
      for (Papier p : this.speicher.papiere(d.getId()))
      {
        String s = symbole.get(p.getIsin());
        if (s == null || s.trim().length() == 0 || !p.isImDepot() || p.isAnleihe() || map.containsKey(p.getIsin()))
          continue;
        map.put(p.getIsin(), new Schnell(p.getName() != null ? p.getName() : p.getIsin(), p.getIsin(), s.trim()));
      }
    }
    List<Schnell> l = new ArrayList<Schnell>(map.values());
    Collections.sort(l, new Comparator<Schnell>()
    {
      public int compare(Schnell a, Schnell b)
      {
        return a.getName().compareToIgnoreCase(b.getName());
      }
    });
    return l;
  }

  /**
   * @param zustand der gemerkte Zustand der Seite (JSON-Objekt) oder null; Ungueltiges wird verworfen.
   * @return der Startwert der Seite als JSON: {"schnellwahl":[...],"zustand":{...}|null}.
   * @throws Exception
   */
  public String startJson(String zustand) throws Exception
  {
    StringBuilder sb = new StringBuilder("{\"schnellwahl\":[");
    boolean erster = true;
    for (Schnell s : schnellwahl())
    {
      sb.append(erster ? "" : ",").append("{\"name\":").append(quote(s.getName())).append(",\"isin\":").append(quote(s.getIsin()))
          .append(",\"symbol\":").append(quote(s.getSymbol())).append('}');
      erster = false;
    }
    sb.append("],\"zustand\":").append(gueltigesObjekt(zustand) ? zustand.trim() : "null").append('}');
    return sb.toString();
  }

  private static boolean gueltigesObjekt(String json)
  {
    if (json == null || json.length() > 200000 || !json.trim().startsWith("{"))
      return false;
    try
    {
      return Json.parse(json) instanceof Map;
    }
    catch (RuntimeException e)
    {
      return false;
    }
  }

  /**
   * Antwort auf "Kerzen zu einem Symbol".
   * @param id die Nummer der Anfrage (kommt in der Antwort zurueck).
   * @param symbol das Symbol.
   * @param name der Name, den die Seite zeigen soll (leer: der Name laut Quelle).
   * @param jetzt der Zeitpunkt der Anfrage.
   * @param erzwingen true: auch bei frischem Stand neu holen.
   * @return die Antwort als JSON.
   */
  public String kerzenAntwort(int id, String symbol, String name, Date jetzt, boolean erzwingen)
  {
    String s = symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
    if (!SYMBOL.matcher(s).matches())
      return fehler(id, "Das ist kein g\u00fcltiges Symbol.");
    try
    {
      synchronized (SPERRE)
      {
        String hinweis = "";
        String[] stand = this.speicher.kerzenStand(s);
        boolean holen = erzwingen || stand == null || !frisch(stand[1], jetzt);
        if (holen)
        {
          Date von = stand == null ? vorJahren(jetzt, JAHRE_START) : minusTage(tag(stand[0]), UEBERLAPP_TAGE);
          try
          {
            Kerzen k = this.quelle.kerzen(s, von, jetzt);
            if (k.getKerzen().isEmpty() && stand == null)
              return fehler(id, "Zu " + s + " hat " + this.quelle.getName() + " keine Kurse geliefert.");
            k.setSymbol(s);
            this.speicher.kerzenSpeichern(k, jetzt);
          }
          catch (IOException e)
          {
            if (stand == null)
              return fehler(id, e.getMessage() != null ? e.getMessage() : "Die Quelle ist nicht erreichbar.");
            hinweis = this.quelle.getName() + " konnte nicht abgefragt werden (" + e.getMessage() + "). Gezeigt wird der gespeicherte Stand"
                + (stand[1].length() >= 10 ? " vom " + datumDe(stand[1].substring(0, 10)) : "") + ".";
          }
        }
        Kerzen k = this.speicher.kerzen(s, MAX_KERZEN);
        if (k.getKerzen().isEmpty())
          return fehler(id, "Zu " + s + " sind keine Kurse gespeichert.");
        String[] jetztStand = this.speicher.kerzenStand(s);
        String anzeige = name != null && name.trim().length() > 0 ? name.trim() : (k.getName() != null ? k.getName() : s);
        return antwort(id, s, anzeige, k, this.quelle.getName(), jetztStand != null && jetztStand[1].length() >= 10 ? jetztStand[1].substring(0, 10) : "", hinweis);
      }
    }
    catch (Exception e)
    {
      return fehler(id, "Die Kurse konnten nicht gelesen werden: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
    }
  }

  /**
   * Antwort auf "Papier suchen".
   * @param id die Nummer der Anfrage.
   * @param text was getippt wurde: Symbol, WKN, ISIN oder Name.
   * @return die Antwort als JSON: {"id":..,"ok":true,"treffer":[{"symbol","boerse","name"}],"hinweis":".."}.
   */
  public String sucheAntwort(int id, String text)
  {
    Kennung.Art art = Kennung.art(text);
    String t = Kennung.bereinige(text);
    try
    {
      String hinweis = "";
      List<Kursquelle.Treffer> l;
      switch (art)
      {
        case LEER:
          return fehler(id, "Bitte ein Symbol, eine WKN, eine ISIN oder einen Namen eingeben.");
        case ISIN_FALSCH:
          return fehler(id, "Die ISIN " + t + " hat keine g\u00fcltige Pr\u00fcfziffer. Vielleicht ein Tippfehler?");
        case ISIN:
          l = this.quelle.suche(t);
          if (l.isEmpty())
            hinweis = this.quelle.getName() + " kennt diese ISIN nicht.";
          break;
        case WKN:
          l = new ArrayList<Kursquelle.Treffer>();
          String isin = hatZiffer(t) ? Kennung.wknZuIsin(t) : null;
          if (isin != null)
          {
            l = this.quelle.suche(isin);
            if (!l.isEmpty())
              hinweis = "Die WKN wurde als deutsche ISIN " + isin + " gesucht.";
          }
          if (l.isEmpty())
            l = this.quelle.sucheWkn(t);
          if (l.isEmpty() && this.wkn != null && hatZiffer(t))
          {
            String[] h = new String[] {hinweis};
            l = ueberWknDienst(t, h);
            hinweis = h[0];
          }
          break;
        default:
          l = this.quelle.sucheText(t);
          break;
      }
      StringBuilder sb = new StringBuilder("{\"id\":").append(id).append(",\"ok\":true,\"treffer\":[");
      for (int i = 0; i < l.size() && i < MAX_TREFFER; ++i)
      {
        Kursquelle.Treffer x = l.get(i);
        sb.append(i > 0 ? "," : "").append("{\"symbol\":").append(quote(x.getSymbol())).append(",\"boerse\":").append(quote(x.getBoerse()))
            .append(",\"name\":").append(quote(x.getName())).append('}');
      }
      sb.append("],\"hinweis\":").append(quote(hinweis)).append('}');
      return sb.toString();
    }
    catch (IOException e)
    {
      return fehler(id, e.getMessage() != null ? e.getMessage() : "Die Suche ist fehlgeschlagen.");
    }
  }

  /**
   * Zweite Stufe der WKN-Suche: Der Dienst nennt Bezeichnung und Boersenkuerzel, die Kursquelle sucht damit. Zuerst die Kuerzel (hoechstens zwei,
   * US-Boersen zuerst), zuletzt die Bezeichnung; die erste Frage mit Treffern gilt. Ein Fehler des Dienstes oder der Quelle ist hier kein Fehler
   * der Suche, sondern nur ein Hinweis.
   * @param w die WKN.
   * @param hinweis Platz fuer den Hinweis an die Seite (Index 0).
   * @return die Treffer; leer, wenn nichts gefunden wurde.
   */
  private List<Kursquelle.Treffer> ueberWknDienst(String w, String[] hinweis)
  {
    String dienst = this.wkn.getName();
    List<Kursquelle.Treffer> leer = new ArrayList<Kursquelle.Treffer>();
    List<WknAufloeser.Zuordnung> z;
    try
    {
      z = this.wkn.aufloesen(w);
    }
    catch (IOException e)
    {
      hinweis[0] = dienst + " konnte nicht gefragt werden (" + (e.getMessage() != null ? e.getMessage() : "keine Verbindung") + ").";
      return leer;
    }
    if (z == null || z.isEmpty())
    {
      hinweis[0] = dienst + " kennt diese WKN nicht.";
      return leer;
    }
    String name = null;
    List<String> fragen = new ArrayList<String>();
    for (WknAufloeser.Zuordnung x : z)
    {
      if (name == null && x.getName() != null)
        name = kuerzeSuchtext(x.getName());
      String ticker = x.getTicker() != null ? kuerzeSuchtext(x.getTicker()) : null;
      if (ticker != null && fragen.size() < 2 && !fragen.contains(ticker))
        fragen.add(ticker);
    }
    if (name != null && !fragen.contains(name))
      fragen.add(name);
    String bez = name != null ? name : (fragen.isEmpty() ? "?" : fragen.get(0));
    String von = "Laut " + dienst + " geh\u00f6rt die WKN zu \u201e" + bez + "\u201c";
    try
    {
      for (String frage : fragen)
      {
        List<Kursquelle.Treffer> l = this.quelle.sucheText(frage);
        if (!l.isEmpty())
        {
          hinweis[0] = von + "; gesucht wurde bei " + this.quelle.getName() + " nach \u201e" + frage + "\u201c. Bitte den Namen pr\u00fcfen.";
          return l;
        }
      }
    }
    catch (IOException e)
    {
      hinweis[0] = von + ", aber " + this.quelle.getName() + " konnte nicht gefragt werden (" + (e.getMessage() != null ? e.getMessage() : "keine Verbindung") + ").";
      return leer;
    }
    hinweis[0] = von + ", aber " + this.quelle.getName() + " findet dazu nichts.";
    return leer;
  }

  private static String kuerzeSuchtext(String s)
  {
    String t = Nachricht.text(s, 200);
    if (t == null)
      return null;
    if (t.length() > MAX_SUCHTEXT)
    {
      t = t.substring(0, MAX_SUCHTEXT);
      int sp = t.lastIndexOf(' ');
      if (sp > 10)
        t = t.substring(0, sp);
    }
    return t.trim();
  }

  /**
   * Antwort auf "Schlagzeilen zu einem Symbol". Die Links der gelieferten Schlagzeilen merkt sich der Dienst; nur sie darf {@link #linkErlaubt}
   * freigeben.
   * @param id die Nummer der Anfrage.
   * @param symbol das Symbol.
   * @param jetzt der Zeitpunkt der Anfrage (kommt als Abrufzeit in der Antwort zurueck).
   * @return die Antwort als JSON: {"id":..,"ok":true,"symbol":"..","quelle":"..","abruf":Sekunden,"hinweis":"..","nachrichten":[{"titel","quelle","t","link"}]}.
   */
  public String nachrichtenAntwort(int id, String symbol, Date jetzt)
  {
    String s = symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
    if (!SYMBOL.matcher(s).matches())
      return fehler(id, "Das ist kein g\u00fcltiges Symbol.");
    try
    {
      List<Nachricht> l = this.quelle.nachrichten(s);
      StringBuilder sb = new StringBuilder("{\"id\":").append(id).append(",\"ok\":true,\"symbol\":").append(quote(s)).append(",\"quelle\":")
          .append(quote(this.quelle.getName())).append(",\"abruf\":").append(jetzt.getTime() / 1000L).append(",\"hinweis\":\"\",\"nachrichten\":[");
      java.util.List<String> geliefert = new ArrayList<String>();
      schreibeNachrichten(sb, l, geliefert, MAX_NACHRICHTEN);
      sb.append("]}");
      merkeLinks(geliefert);
      return sb.toString();
    }
    catch (IOException e)
    {
      return fehler(id, e.getMessage() != null ? e.getMessage() : "Die Nachrichten konnten nicht geholt werden.");
    }
  }

  /**
   * Schreibt die Schlagzeilen (hoechstens max) als JSON-Elemente in die Antwort. Titel und Namen werden noch einmal
   * bereinigt, Links noch einmal geprueft; was dabei durchfaellt, fehlt.
   * @param sb die Antwort.
   * @param l die Schlagzeilen der Quelle (kann null sein).
   * @param geliefert nimmt die Links auf, die wirklich geschrieben wurden.
   * @param max die hoechste Zahl Schlagzeilen.
   */
  private static void schreibeNachrichten(StringBuilder sb, List<Nachricht> l, List<String> geliefert, int max)
  {
    int n = 0;
    for (int i = 0; l != null && i < l.size() && i < max * 3 && n < max; ++i)
    {
      Nachricht x = l.get(i);
      String titel = Nachricht.text(x.getTitel(), Nachricht.MAX_TITEL);
      String link = Nachricht.linkPruefen(x.getLink());
      if (titel == null || link == null)
        continue;
      sb.append(n > 0 ? "," : "").append("{\"titel\":").append(quote(titel)).append(",\"quelle\":").append(quote(Nachricht.text(x.getQuelle(), Nachricht.MAX_QUELLE)))
          .append(",\"t\":").append(Math.max(0L, x.getZeit())).append(",\"link\":").append(quote(link)).append('}');
      geliefert.add(link);
      ++n;
    }
  }

  /**
   * Antwort auf "allgemeine Schlagzeilen" einer festen Quelle, ohne Filter.
   * @see #allgemeineAntwort(int, String, String, Date)
   */
  public String allgemeineAntwort(int id, String kennung, Date jetzt)
  {
    return allgemeineAntwort(id, kennung, null, jetzt);
  }

  /**
   * Antwort auf "allgemeine Schlagzeilen" einer oder mehrerer fester Quellen (zum Beispiel Tagesschau und Handelsblatt), zusammengelegt, die
   * juengsten zuerst. Wie bei den Schlagzeilen zu einem Papier merkt sich der Dienst die gelieferten Links; nur sie gibt {@link #linkErlaubt}
   * frei. Ist eine Quelle nicht erreichbar, zeigen die anderen ihre Meldungen und der Hinweis nennt den Fehler; nur wenn keine einzige
   * erreichbar ist, kommt ein Fehler.
   * @param id die Nummer der Anfrage.
   * @param kennungen die Kennungen der Quellen (siehe {@link AllgemeineNachrichten}), durch Komma getrennt; unbekannte werden abgelehnt.
   * @param filter Stichworte, durch Komma getrennt, oder null/leer fuer keinen Filter. Eine Meldung bleibt, wenn ihr Titel mindestens ein
   *        Stichwort enthaelt (Gross- und Kleinschreibung egal). Der Filter wirkt vor der Obergrenze von {@link #MAX_ALLGEMEIN}.
   * @param jetzt der Zeitpunkt der Anfrage (kommt als Abrufzeit in der Antwort zurueck).
   * @return die Antwort als JSON: {"id":..,"ok":true,"kennung":"..","quelle":"..","abruf":Sekunden,"hinweis":"..","gesamt":Zahl vor dem Filter,
   *         "filter":"..","nachrichten":[{"titel","quelle","t","link"}]}.
   */
  public String allgemeineAntwort(int id, String kennungen, String filter, Date jetzt)
  {
    if (this.allgemein == null)
      return fehler(id, "Diese Nachrichtenquelle gibt es nicht.");
    List<String> ks = quellenLesen(kennungen);
    if (ks == null)
      return fehler(id, "Diese Nachrichtenquelle gibt es nicht.");
    List<String> begriffe = stichworte(filter);
    if (filter != null && filter.trim().length() > 0 && begriffe.isEmpty())
      return fehler(id, "Das Stichwort ist zu kurz (mindestens 2 Zeichen).");
    List<Nachricht> alle = new ArrayList<Nachricht>();
    StringBuilder hinweis = new StringBuilder();
    StringBuilder namen = new StringBuilder();
    String ersterFehler = null;
    int erreicht = 0;
    for (String k : ks)
    {
      String name = this.allgemein.getName(k);
      try
      {
        String[] h = new String[] {""};
        List<Nachricht> l = this.allgemein.holen(k, h);
        if (l != null)
          alle.addAll(l);
        ++erreicht;
        namen.append(namen.length() > 0 ? ", " : "").append(name);
        if (h[0] != null && h[0].length() > 0)
          hinweis.append(hinweis.length() > 0 ? " " : "").append(ks.size() > 1 ? name + ": " : "").append(h[0]);
      }
      catch (IOException e)
      {
        String m = e.getMessage() != null ? e.getMessage() : "Die Nachrichten konnten nicht geholt werden.";
        if (ersterFehler == null)
          ersterFehler = m;
        hinweis.append(hinweis.length() > 0 ? " " : "").append(ks.size() > 1 ? name + ": " : "").append(m);
      }
    }
    if (erreicht == 0)
      return fehler(id, ks.size() == 1 ? ersterFehler : "Keine Quelle war erreichbar. " + hinweis);
    Collections.sort(alle, new Comparator<Nachricht>()
    {
      public int compare(Nachricht a, Nachricht b)
      {
        return Long.compare(b.getZeit(), a.getZeit());
      }
    });
    int gesamt = alle.size();
    if (!begriffe.isEmpty())
    {
      List<Nachricht> treffer = new ArrayList<Nachricht>();
      for (Nachricht n : alle)
      {
        String t = n.getTitel() == null ? "" : n.getTitel().toLowerCase(Locale.ROOT);
        for (String b : begriffe)
        {
          if (t.contains(b.toLowerCase(Locale.ROOT)))
          {
            treffer.add(n);
            break;
          }
        }
      }
      alle = treffer;
    }
    StringBuilder filterText = new StringBuilder();
    for (String b : begriffe)
      filterText.append(filterText.length() > 0 ? ", " : "").append(b);
    StringBuilder kennungText = new StringBuilder();
    for (String k : ks)
      kennungText.append(kennungText.length() > 0 ? "," : "").append(k);
    StringBuilder sb = new StringBuilder("{\"id\":").append(id).append(",\"ok\":true,\"kennung\":").append(quote(kennungText.toString())).append(",\"quelle\":")
        .append(quote(namen.toString())).append(",\"abruf\":").append(jetzt.getTime() / 1000L).append(",\"hinweis\":").append(quote(hinweis.toString()))
        .append(",\"gesamt\":").append(gesamt).append(",\"filter\":").append(quote(filterText.toString())).append(",\"nachrichten\":[");
    List<String> geliefert = new ArrayList<String>();
    schreibeNachrichten(sb, alle, geliefert, MAX_ALLGEMEIN);
    sb.append("]}");
    merkeLinks(geliefert);
    return sb.toString();
  }

  /**
   * @param kennungen Kennungen durch Komma getrennt.
   * @return die Kennungen ohne Doppelte, in der Reihenfolge der Anfrage; null, wenn keine genannt ist, eine unbekannt ist oder es mehr als
   *         {@link #MAX_QUELLEN} sind.
   */
  private List<String> quellenLesen(String kennungen)
  {
    if (kennungen == null)
      return null;
    List<String> ks = new ArrayList<String>();
    for (String k : kennungen.split(",", -1))
    {
      String t = k.trim();
      if (!this.allgemein.kennt(t))
        return null;
      if (!ks.contains(t))
        ks.add(t);
    }
    return ks.isEmpty() || ks.size() > MAX_QUELLEN ? null : ks;
  }

  private static boolean enthaelt(List<String> l, String b)
  {
    for (String x : l)
      if (x.equalsIgnoreCase(b))
        return true;
    return false;
  }

  /**
   * @param filter Stichworte durch Komma getrennt, oder null.
   * @return die brauchbaren Stichworte (bereinigt, mindestens 2 Zeichen, hoechstens {@link #MAX_STICHWORT} lang, hoechstens
   *         {@link #MAX_STICHWORTE}); leer, wenn nichts Brauchbares da ist.
   */
  static List<String> stichworte(String filter)
  {
    List<String> out = new ArrayList<String>();
    if (filter == null)
      return out;
    for (String t : filter.split(",", -1))
    {
      String b = Nachricht.text(t, MAX_STICHWORT);
      if (b != null && b.length() >= 2 && !enthaelt(out, b))
        out.add(b);
      if (out.size() >= MAX_STICHWORTE)
        break;
    }
    return out;
  }

  private void merkeLinks(List<String> neu)
  {
    synchronized (this.links)
    {
      for (String l : neu)
      {
        this.links.remove(l);
        this.links.add(l);
      }
      java.util.Iterator<String> it = this.links.iterator();
      while (this.links.size() > MAX_LINKS && it.hasNext())
      {
        it.next();
        it.remove();
      }
    }
  }

  /**
   * @param url eine Adresse, die die Seite im Browser oeffnen lassen will.
   * @return true nur, wenn der Dienst genau diese Adresse zuvor als Link einer Schlagzeile geliefert hat. Alles andere (auch jede andere
   *         Adresse, die die Seite sich ausdenkt) wird nicht geoeffnet.
   */
  public boolean linkErlaubt(String url)
  {
    if (url == null)
      return false;
    synchronized (this.links)
    {
      return this.links.contains(url);
    }
  }

  private static boolean hatZiffer(String s)
  {
    for (int i = 0; i < s.length(); ++i)
    {
      if (Character.isDigit(s.charAt(i)))
        return true;
    }
    return false;
  }

  private static boolean frisch(String zeitpunkt, Date jetzt)
  {
    try
    {
      Date d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(zeitpunkt);
      long diff = jetzt.getTime() - d.getTime();
      return diff >= 0 && diff < FRISCH_MINUTEN * 60000L;
    }
    catch (Exception e)
    {
      return false;
    }
  }

  private static Date tag(String s) throws java.text.ParseException
  {
    return new SimpleDateFormat("yyyy-MM-dd").parse(s);
  }

  private static Date vorJahren(Date d, int jahre)
  {
    Calendar c = Calendar.getInstance();
    c.setTime(d);
    c.add(Calendar.YEAR, -jahre);
    return c.getTime();
  }

  private static Date minusTage(Date d, int tage)
  {
    Calendar c = Calendar.getInstance();
    c.setTime(d);
    c.add(Calendar.DAY_OF_MONTH, -tage);
    return c.getTime();
  }

  private static String datumDe(String iso)
  {
    return iso.substring(8, 10) + "." + iso.substring(5, 7) + "." + iso.substring(0, 4);
  }

  /** @return die Fehlerantwort. */
  static String fehler(int id, String text)
  {
    return "{\"id\":" + id + ",\"ok\":false,\"fehler\":" + quote(text) + "}";
  }

  private static String antwort(int id, String symbol, String name, Kerzen k, String quelle, String stand, String hinweis)
  {
    StringBuilder sb = new StringBuilder("{\"id\":").append(id).append(",\"ok\":true,\"symbol\":").append(quote(symbol)).append(",\"name\":").append(quote(name))
        .append(",\"waehrung\":").append(quote(k.getWaehrung())).append(",\"boerse\":").append(quote(k.getBoerse())).append(",\"quelle\":").append(quote(quelle))
        .append(",\"stand\":").append(quote(stand)).append(",\"hinweis\":").append(quote(hinweis)).append(",\"kerzen\":{");
    String[] namen = {"t", "o", "h", "l", "c", "v"};
    for (int f = 0; f < namen.length; ++f)
    {
      sb.append(f > 0 ? "," : "").append('"').append(namen[f]).append("\":[");
      for (int i = 0; i < k.getKerzen().size(); ++i)
      {
        Kerzen.Kerze c = k.getKerzen().get(i);
        sb.append(i > 0 ? "," : "");
        switch (f)
        {
          case 0:
            sb.append(quote(c.getTag()));
            break;
          case 1:
            sb.append(zahl(c.getOffen()));
            break;
          case 2:
            sb.append(zahl(c.getHoch()));
            break;
          case 3:
            sb.append(zahl(c.getTief()));
            break;
          case 4:
            sb.append(zahl(c.getSchluss()));
            break;
          default:
            sb.append(c.getVolumen());
            break;
        }
      }
      sb.append(']');
    }
    return sb.append("}}").toString();
  }

  private static String zahl(BigDecimal b)
  {
    return b.signum() == 0 ? "0" : b.stripTrailingZeros().toPlainString();
  }

  /**
   * @param s ein Text oder null.
   * @return der Text als JSON-Zeichenkette in Anfuehrungszeichen (null wird zu ""). Steuerzeichen und die Zeilentrenner U+2028/U+2029 sind
   *         maskiert, damit der Text auch als JavaScript gelesen werden kann.
   */
  public static String quote(String s)
  {
    StringBuilder sb = new StringBuilder("\"");
    if (s != null)
    {
      for (int i = 0; i < s.length(); ++i)
      {
        char c = s.charAt(i);
        switch (c)
        {
          case '"':
            sb.append("\\\"");
            break;
          case '\\':
            sb.append("\\\\");
            break;
          case '\n':
            sb.append("\\n");
            break;
          case '\r':
            sb.append("\\r");
            break;
          case '\t':
            sb.append("\\t");
            break;
          default:
            if (c < 0x20 || c == '\u2028' || c == '\u2029')
              sb.append(String.format("\\u%04x", Integer.valueOf(c)));
            else
              sb.append(c);
        }
      }
    }
    return sb.append('"').toString();
  }
}
