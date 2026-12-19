package hibiscus.depot.gui;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.eclipse.swt.widgets.TabFolder;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TableChangeListener;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.kurse.KursAbruf;
import hibiscus.depot.kurse.KursLauf;
import hibiscus.depot.kurse.Kursquelle;
import hibiscus.depot.kurse.YahooQuelle;
import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Papier;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Karteikarte "Kurse": holt Tageskurse aus einer zweiten Quelle (Yahoo Finance), speichert sie neben den Staenden
 * und nutzt sie beim Nachtrag statt der Naeherung aus den Abrechnungen. Der Kurstest prueft je Papier, ob die
 * Quelle es kennt. Gesendet werden nur ISIN (Symbolsuche) und Symbol mit Zeitraum, nie Bestaende oder Betraege.
 * Von Hand eingegebene Kurse werden nie ueberschrieben.
 */
public class KurseTab
{
  private final static Pattern SYMBOL = Pattern.compile("[A-Za-z0-9.^=\\-]{1,24}");
  private final static Pattern WKN = Pattern.compile("[A-Za-z0-9]{6}");

  private final DepotSpeicher speicher;
  private final Supplier<Integer> depotQuelle;
  private final Runnable nachHolen;
  private final TabFolder folder;
  private final Kursquelle quelle = new YahooQuelle();

  private DateInput ab = null;
  private final static String ANLEIHE_TEXT = "Anleihe: wird nicht \u00fcber Yahoo geholt, der Wert kommt aus dem Abrechnungskurs (in Prozent).";

  private CheckboxInput verkaufte = null;
  private CheckboxInput ausblenden = null;
  private StatusInput status = null;
  private TablePart table = null;
  private Button test = null;
  private Button holen = null;
  private final List<PapierZeile> zeilen = new ArrayList<PapierZeile>();
  /** Letztes Ergebnis je ISIN; ueberlebt das Neuladen der Tabelle (z.B. nach dem Speichern neuer Kurse). */
  private final Map<String, String> ergebnisse = new HashMap<String, String>();

  private volatile boolean laeuft = false;
  private volatile boolean closed = false;
  private Runnable nachLoeschen = null;

  /**
   * @param folder die Karteikarten, an die der Reiter gehaengt wird.
   * @param speicher der Speicher.
   * @param depotQuelle liefert die Nummer des gewaehlten Depots (bei Bankdepots die ID des Hibiscus-Kontos), oder null, wenn keines gewaehlt ist.
   * @param nachHolen wird nach dem Speichern neuer Kurse aufgerufen.
   */
  public KurseTab(TabFolder folder, DepotSpeicher speicher, Supplier<Integer> depotQuelle, Runnable nachHolen)
  {
    this.folder = folder;
    this.speicher = speicher;
    this.depotQuelle = depotQuelle;
    this.nachHolen = nachHolen;

    TabGroup tab = new TabGroup(folder, "Kurse", true);
    final int tabIndex = folder.getItemCount() - 1;
    // Wer den Reiter anklickt, sieht immer die aktuellen Papiere des gewaehlten Depots (auch nach einem Import oder einem Depotwechsel).
    folder.addListener(org.eclipse.swt.SWT.Selection, new org.eclipse.swt.widgets.Listener()
    {
      public void handleEvent(org.eclipse.swt.widgets.Event event)
      {
        try
        {
          if (!closed && !laeuft && !KurseTab.this.folder.isDisposed() && KurseTab.this.folder.getSelectionIndex() == tabIndex)
            aktualisiere();
        }
        catch (Throwable ignore)
        {
          // Seite ist schon weg.
        }
      }
    });
    tab.addText("Holt Tageskurse von Yahoo Finance als zweite Kursquelle. Das ist keine offizielle Schnittstelle: Sie kann ohne Vorwarnung "
        + "ausfallen, und Yahoo erlaubt sie nur f\u00fcr den privaten Gebrauch. Gesendet werden nur die ISIN (zur Symbolsuche) und das Symbol mit dem "
        + "Zeitraum, keine Best\u00e4nde oder Betr\u00e4ge. Ablauf: 1. \"Kurstest\" pr\u00fcft je Papier im Depot, ob Yahoo es kennt (Euro-Kurse haben Vorrang; gibt es nur Kurse in Dollar oder einer anderen "
        + "Fremdw\u00e4hrung, rechnet das Plugin sie mit dem Wechselkurs von Yahoo desselben Tages in Euro um und vermerkt das bei der Quelle; "
        + "Symbol und WKN lassen sich in der Tabelle eintragen), 2. \"Kurse holen\" speichert die Tageskurse. Papiere, die nicht mehr im Depot sind, "
        + "werden nicht geholt; f\u00fcr deren Monatsenden im Nachtrag gilt dann die N\u00e4herung aus der Abrechnung, es sei denn, du setzt das H\u00e4kchen "
        + "unten (dann holt das Plugin ihre Kurse bis zum Verkaufstag). Mit dem K\u00e4stchen \"Verkaufte Papiere ausblenden\" verschwinden sie nur aus der Liste. Beim Nachtrag haben gespeicherte Kurse Vorrang vor der N\u00e4herung. "
        + "Von Hand eingegebene Kurse werden nie \u00fcberschrieben.", true);

    this.ab = new DateInput();
    tab.addLabelPair("Kurse holen ab (leer: ab erstem Stand oder Umsatz)", this.ab);

    this.verkaufte = new CheckboxInput(false);
    tab.addLabelPair("Auch verkaufte Papiere holen (nur bis zum Verkaufstag)", this.verkaufte);
    HilfeButton.setze(this.verkaufte.getControl(), "Holt auch f\u00fcr Papiere, die nicht mehr im Depot sind, die Kurse bis zum Verkaufstag.");

    // Nur die Anzeige: die Papiere bleiben in this.zeilen, Kurstest und Kurse holen arbeiten wie immer mit der ganzen Liste.
    this.ausblenden = new CheckboxInput(Einstellungen.verkaufteAusblenden());
    this.ausblenden.addListener(new org.eclipse.swt.widgets.Listener()
    {
      public void handleEvent(org.eclipse.swt.widgets.Event event)
      {
        try
        {
          if (closed)
            return;
          Einstellungen.setVerkaufteAusblenden(Boolean.TRUE.equals(ausblenden.getValue()));
          zeigeAn();
          if (!laeuft)
            setStatus(statusText());
        }
        catch (Throwable ignore)
        {
          // Seite ist schon weg.
        }
      }
    });
    tab.addLabelPair("Verkaufte Papiere ausblenden (nur die Anzeige)", this.ausblenden);
    HilfeButton.setze(this.ausblenden.getControl(),
        "Blendet die Papiere, die nicht mehr im Depot sind, in der Liste aus. Es \u00e4ndert nichts am Holen der Kurse; das steuert das H\u00e4kchen dar\u00fcber. Das H\u00e4kchen wird gemerkt.");

    this.status = new StatusInput("");
    tab.addLabelPair("Status", this.status);

    ButtonArea buttons = new ButtonArea();
    this.test = new HilfeButton("Kurstest",
        "Pr\u00fcft f\u00fcr jedes Papier im Depot, ob Yahoo Finance es kennt und zeigt das Ergebnis in der Tabelle. Es werden noch keine Kurse gespeichert.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        starte(false);
      }
    }, null, false, "view-refresh.png");
    buttons.addButton(this.test);
    this.holen = new HilfeButton("Kurse holen",
        "Ruft die Tageskurse von Yahoo Finance ab, aktuell direkt von deren Webseite (keine offizielle Schnittstelle), und speichert sie. "
            + "Kommt f\u00fcr ein Papier kein Kurs, musst du das Symbol selbst suchen und in der Tabelle eintragen.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        starte(true);
      }
    }, null, true, "document-save.png");
    buttons.addButton(this.holen);
    buttons.addButton(new HilfeButton("Papier l\u00f6schen ...",
        "L\u00f6scht das markierte Papier aus dem gew\u00e4hlten Depot, auch ein verkauftes, nach einer R\u00fcckfrage. Kurse, Symbole und Klassen bleiben. Verkaufte Papiere stehen nur in der Liste, wenn \"Verkaufte Papiere ausblenden\" nicht angekreuzt ist.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        papierLoeschen();
      }
    }));
    tab.addButtonArea(buttons);

    this.table = new TablePart(new ArrayList<PapierZeile>(), null);
    this.table.setSummary(false);
    this.table.addColumn("ISIN", "isin");
    this.table.addColumn("WKN", "wkn", null, true);
    this.table.addColumn("Bezeichnung", "name");
    this.table.addColumn("Im Depot", "status");
    this.table.addColumn("Symbol", "symbol", null, true);
    this.table.addColumn("Letzter gespeicherter Kurs", "letzterKurs");
    this.table.addColumn("Ergebnis", "ergebnis");
    this.table.addChangeListener(new TableChangeListener()
    {
      public void itemChanged(Object object, String attribute, String newValue) throws ApplicationException
      {
        if (object instanceof PapierZeile && "symbol".equals(attribute))
          symbolGeaendert((PapierZeile) object, newValue);
        else if (object instanceof PapierZeile && "wkn".equals(attribute))
          wknGeaendert((PapierZeile) object, newValue);
      }
    });
    tab.addPart(this.table);

    aktualisiere();
  }

  /**
   * @param nachLoeschen wird aufgerufen, nachdem ein Papier aus dem Depot geloescht wurde (die Seite liest dann ihre Staende neu).
   */
  public void setNachLoeschen(Runnable nachLoeschen)
  {
    this.nachLoeschen = nachLoeschen;
  }

  /**
   * Loescht das markierte Papier aus dem gewaehlten Depot, auch ein verkauftes (mit Rueckfrage). Kurse, Symbole und Klassen bleiben.
   */
  private void papierLoeschen() throws ApplicationException
  {
    if (this.closed)
      return;
    if (this.laeuft)
      throw new ApplicationException("Bitte warten, bis der laufende Kursabruf fertig ist.");
    Object sel = this.table.getSelection();
    if (!(sel instanceof PapierZeile))
      throw new ApplicationException("Bitte erst ein Papier in der Liste markieren.");
    Integer gewaehlt = this.depotQuelle.get();
    if (gewaehlt == null)
      return;
    PapierZeile z = (PapierZeile) sel;
    String meldung = Loeschen.papier(this.speicher, gewaehlt.intValue(), z.getIsin().trim(), z.getName());
    if (meldung == null)
      return;
    aktualisiere();
    if (this.nachLoeschen != null)
      this.nachLoeschen.run();
    this.status.setValue(meldung);
  }

  /**
   * Beendet die Hintergrundarbeit, wenn die Ansicht geschlossen wird.
   */
  public void schliessen()
  {
    this.closed = true;
  }

  /**
   * Liest die Papiere des gewaehlten Kontos neu, z.B. nach einem Wechsel des Kontos oder einem neuen Abruf.
   */
  public void aktualisiere()
  {
    if (this.closed || this.laeuft)
      return;
    try
    {
      this.zeilen.clear();
      this.table.removeAll();
      Integer gewaehlt = this.depotQuelle.get();
      if (gewaehlt == null)
        return;
      int id = gewaehlt.intValue();
      Map<String, String> symbole = this.speicher.symbole(YahooQuelle.NAME);
      Map<String, Kurs> letzte = letzteKurse(this.speicher.kurse());
      DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale());
      List<Papier> papiere = this.speicher.papiere(id);
      // Papiere im Depot zuerst, dann die verkauften, jeweils nach Bezeichnung
      for (int durchgang = 0; durchgang < 2; ++durchgang)
      {
        for (Papier p : papiere)
        {
          if (p.isImDepot() != (durchgang == 0))
            continue;
          PapierZeile z = new PapierZeile();
          z.setIsin(p.getIsin());
          z.setName(p.getName());
          z.setWkn(p.getWkn());
          z.setImDepot(p.isImDepot());
          z.setAnleihe(p.isAnleihe());
          z.setLetzterUmsatz(p.getLetzterUmsatz());
          z.setStatus(p.isImDepot() ? "im Depot" : (p.getLetzterUmsatz() != null ? "verkauft am " + df.format(p.getLetzterUmsatz()) : "verkauft"));
          z.setSymbol(symbole.get(p.getIsin()));
          z.setLetzterKurs(beschreibe(letzte.get(p.getIsin())));
          String erg = this.ergebnisse.get(p.getIsin());
          if (p.isAnleihe())
            erg = ANLEIHE_TEXT;
          else if (erg == null && !p.isImDepot())
            erg = "nicht abgerufen (nicht mehr im Depot)";
          z.setErgebnis(erg);
          this.zeilen.add(z);
        }
      }
      zeigeAn();
      setStatus(statusText());
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read securities", e);
      setStatus("Die Papiere konnten nicht gelesen werden: " + e.getMessage());
    }
  }

  /**
   * Zeigt die Papiere aus this.zeilen in der Tabelle, bei gesetztem Haekchen "Verkaufte Papiere ausblenden" ohne die verkauften.
   * Liest nichts neu und aendert this.zeilen nicht.
   */
  private void zeigeAn()
  {
    boolean aus = Boolean.TRUE.equals(this.ausblenden.getValue());
    this.table.removeAll();
    for (PapierZeile z : this.zeilen)
    {
      if (aus && !z.isImDepot())
        continue;
      try
      {
        this.table.addItem(z);
      }
      catch (Exception e)
      {
        Logger.warn("hibiscus.depot: unable to add row: " + e.getMessage());
      }
    }
    Tabellen.spaltenAnpassen(this.folder);
  }

  private String statusText()
  {
    if (this.zeilen.size() == 0)
      return "Noch keine Papiere. Zuerst einen Abruf speichern oder Abrechnungen importieren.";
    int imDepot = 0;
    for (PapierZeile z : this.zeilen)
      if (z.isImDepot())
        imDepot++;
    int verkauft = this.zeilen.size() - imDepot;
    boolean aus = Boolean.TRUE.equals(this.ausblenden.getValue());
    return imDepot + " Papier(e) im Depot, " + verkauft + " verkauft" + (aus && verkauft > 0 ? " (ausgeblendet)" : "") + ".";
  }

  private static Map<String, Kurs> letzteKurse(Map<String, Kurs> alle)
  {
    Map<String, Kurs> result = new HashMap<String, Kurs>();
    for (Kurs k : alle.values())
    {
      Kurs alt = result.get(k.getIsin());
      if (alt == null || alt.getTag().before(k.getTag()))
        result.put(k.getIsin(), k);
    }
    return result;
  }

  private static String beschreibe(Kurs k)
  {
    if (k == null)
      return "keiner";
    return zahl(k) + " " + k.getEinheit() + " vom "
        + DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale()).format(k.getTag()) + " (" + k.getQuelle() + ")";
  }

  private static String zahl(Kurs k)
  {
    NumberFormat nf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
    nf.setMinimumFractionDigits(2);
    nf.setMaximumFractionDigits(4);
    return nf.format(k.getKurs());
  }

  private void setStatus(String text)
  {
    this.status.setValue(text);
  }

  private void symbolGeaendert(PapierZeile z, String text) throws ApplicationException
  {
    try
    {
      String t = text == null ? "" : text.trim();
      if (t.length() == 0)
      {
        this.speicher.symbolLoeschen(z.getIsin(), YahooQuelle.NAME);
        z.setSymbol(null);
      }
      else
      {
        if (!SYMBOL.matcher(t).matches())
          throw new ApplicationException("Das Symbol darf nur Buchstaben, Ziffern und . - ^ = enthalten (h\u00f6chstens 24 Zeichen).");
        this.speicher.symbolSpeichern(z.getIsin(), YahooQuelle.NAME, t);
        z.setSymbol(t);
      }
      z.setErgebnis("Symbol ge\u00e4ndert, bitte neu testen.");
      this.ergebnisse.put(z.getIsin(), z.getErgebnis());
      this.table.updateItem(z, z);
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to save symbol", e);
      throw new ApplicationException("Das Symbol konnte nicht gespeichert werden: " + e.getMessage());
    }
  }

  private void wknGeaendert(PapierZeile z, String text) throws ApplicationException
  {
    try
    {
      String t = text == null ? "" : text.trim().toUpperCase();
      if (t.length() == 0)
      {
        this.speicher.symbolLoeschen(z.getIsin(), DepotSpeicher.QUELLE_WKN);
        z.setWkn(null);
      }
      else
      {
        if (!WKN.matcher(t).matches())
          throw new ApplicationException("Eine WKN hat sechs Zeichen (Buchstaben und Ziffern).");
        this.speicher.symbolSpeichern(z.getIsin(), DepotSpeicher.QUELLE_WKN, t);
        z.setWkn(t);
      }
      this.table.updateItem(z, z);
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to save WKN", e);
      throw new ApplicationException("Die WKN konnte nicht gespeichert werden: " + e.getMessage());
    }
  }

  private void starte(final boolean speichern) throws ApplicationException
  {
    if (this.laeuft)
      throw new ApplicationException("Der Abruf l\u00e4uft noch.");
    final Integer gewaehlt = this.depotQuelle.get();
    if (gewaehlt == null)
      throw new ApplicationException("Bitte zuerst ein Depot w\u00e4hlen.");
    if (this.zeilen.size() == 0)
      throw new ApplicationException("Es gibt noch keine Papiere. Zuerst einen Abruf speichern oder Abrechnungen importieren.");

    final Date bis = tagBeginn(new Date());
    final Date von;
    try
    {
      if (speichern)
      {
        Date start = (Date) this.ab.getValue();
        if (start == null)
          start = this.speicher.fruehesterTag(gewaehlt.intValue());
        if (start == null)
          throw new ApplicationException("Es gibt noch keinen Stand und keinen Umsatz. Trage ein Datum bei \"Kurse holen ab\" ein.");
        von = tageZurueck(tagBeginn(start), 7);
      }
      else
      {
        von = tageZurueck(bis, 10);
      }
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      throw new ApplicationException("Der Zeitraum konnte nicht bestimmt werden: " + e.getMessage());
    }

    // Nur Papiere im Depot; verkaufte nur mit Haekchen und nur bis zum Verkaufstag (Zeitraum muss dann noch passen)
    final boolean mitVerkauften = Boolean.TRUE.equals(this.verkaufte.getValue());
    final List<PapierZeile> arbeit = new ArrayList<PapierZeile>();
    int nichtAbgerufen = 0;
    int anleihen = 0;
    for (PapierZeile z : this.zeilen)
    {
      if (z.isAnleihe())
        anleihen++;
      else if (z.isImDepot() || (mitVerkauften && (z.getLetzterUmsatz() == null || !von.after(z.getLetzterUmsatz()))))
        arbeit.add(z);
      else
        nichtAbgerufen++;
    }
    final int ausgelassen = nichtAbgerufen;
    final int anleihenAusgelassen = anleihen;
    if (arbeit.size() == 0)
      throw new ApplicationException(anleihen > 0 ? "Es gibt keine Papiere, deren Kurse von Yahoo geholt werden k\u00f6nnen (Anleihen werden nicht geholt)."
          : "Es gibt keine Papiere im Depot. Zuerst einen Abruf speichern.");
    // Nur ein Kursabruf zur Zeit, auch gegenueber dem Knopf auf der Uebersichtsseite.
    if (!KursLauf.belegen())
      throw new ApplicationException("Es l\u00e4uft schon ein Kursabruf (zum Beispiel von der \u00dcbersichtsseite). Bitte warten, bis er fertig ist.");
    this.laeuft = true;
    this.test.setEnabled(false);
    this.holen.setEnabled(false);
    setStatus((speichern ? "Kurse werden geholt" : "Kurstest l\u00e4uft") + " ...");

    Thread t = new Thread(new Runnable()
    {
      public void run()
      {
        int ok = 0;
        int gespeichert = 0;
        String abbruch = null;
        try
        {
          for (final PapierZeile z : arbeit)
          {
            if (closed)
              return;
            String ergebnis;
            try
            {
              Date bisPapier = bis;
              if (!z.isImDepot() && z.getLetzterUmsatz() != null && z.getLetzterUmsatz().before(bis))
                bisPapier = z.getLetzterUmsatz();
              KursAbruf.Ergebnis erg = KursAbruf.hole(quelle, z.getIsin(), z.getWkn(), z.getSymbol(), von, bisPapier);
              if (erg.isOk())
              {
                ok++;
                if (erg.getSymbol() != null && !erg.getSymbol().equals(z.getSymbol()))
                {
                  speicher.symbolSpeichern(z.getIsin(), YahooQuelle.NAME, erg.getSymbol());
                  z.setSymbol(erg.getSymbol());
                }
                // Die Klasse, die Yahoo zum Symbol meldet, merken (eine Zuordnung von Hand bleibt unberuehrt).
                Anlageklasse yk = Anlageklasse.ausYahoo(erg.getTyp());
                if (yk != null && z.getIsin() != null && !z.getIsin().startsWith("~"))
                  speicher.klasseAutomatischSpeichern(z.getIsin(), yk);
                Kurs l = erg.letzter();
                String letzter = "letzter Kurs " + zahl(l) + " " + l.getEinheit() + " vom "
                    + DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale()).format(l.getTag());
                if (speichern)
                {
                  int n = speicher.kurseSpeichern(erg.getKurse());
                  gespeichert += n;
                  int handeingaben = erg.getKurse().size() - n;
                  DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale());
                  ergebnis = "OK: " + n + " Kurse gespeichert, " + df.format(erg.getKurse().get(0).getTag()) + " bis " + df.format(l.getTag())
                      + (handeingaben > 0 ? ", " + handeingaben + " von Hand eingegebene unber\u00fchrt" : "") + ", letzter Kurs " + zahl(l) + " " + l.getEinheit();
                }
                else
                {
                  ergebnis = "OK: " + letzter;
                }
              }
              else
              {
                ergebnis = "Fehler: " + erg.getFehler();
                if (erg.getFehler() != null && erg.getFehler().indexOf("bremst") >= 0)
                  abbruch = erg.getFehler();
              }
            }
            catch (Exception e)
            {
              Logger.error("hibiscus.depot: price fetch failed", e);
              ergebnis = "Fehler: " + e.getMessage();
            }
            final String text = ergebnis;
            ui(new Runnable()
            {
              public void run()
              {
                z.setErgebnis(text);
                ergebnisse.put(z.getIsin(), text);
                try
                {
                  table.updateItem(z, z);
                }
                catch (Exception e)
                {
                  Logger.warn("hibiscus.depot: unable to update row: " + e.getMessage());
                }
              }
            });
            if (abbruch != null)
              break;
          }
        }
        finally
        {
          KursLauf.freigeben();
          final int anzahlOk = ok;
          final int anzahlKurse = gespeichert;
          final String stopp = abbruch;
          ui(new Runnable()
          {
            public void run()
            {
              laeuft = false;
              test.setEnabled(true);
              holen.setEnabled(true);
              String s = anzahlOk + " von " + arbeit.size() + " Papieren erfolgreich"
                  + (speichern ? ", " + anzahlKurse + " Kurse gespeichert" : "") + ".";
              if (ausgelassen > 0)
                s += " " + ausgelassen + " verkaufte Papiere wurden nicht abgerufen.";
              if (anleihenAusgelassen > 0)
                s += " " + anleihenAusgelassen + " Anleihe(n) wurden nicht abgerufen (Yahoo hat keine Anleihekurse).";
              if (stopp == null && anzahlOk < arbeit.size())
                s += " Bei den \u00fcbrigen steht in der Spalte Ergebnis, was versucht wurde; dort l\u00e4sst sich ein Symbol von Hand eintragen.";
              if (stopp != null)
                s += " Abgebrochen: " + stopp;
              if (speichern && anzahlKurse > 0)
              {
                aktualisiere();
                if (nachHolen != null)
                  nachHolen.run();
              }
              setStatus(s);
              Tabellen.spaltenAnpassen(folder);
            }
          });
        }
      }
    }, "hibiscus.depot.kurse");
    t.setDaemon(true);
    t.start();
  }

  private void ui(final Runnable r)
  {
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (!closed)
            r.run();
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  private static Date tagBeginn(Date d)
  {
    Calendar c = Calendar.getInstance();
    c.setTime(d);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    return c.getTime();
  }

  private static Date tageZurueck(Date d, int tage)
  {
    Calendar c = Calendar.getInstance();
    c.setTime(d);
    c.add(Calendar.DAY_OF_MONTH, -tage);
    return c.getTime();
  }
}
