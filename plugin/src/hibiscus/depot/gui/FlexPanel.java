package hibiscus.depot.gui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.dialogs.YesNoDialog;
import de.willuhn.jameica.gui.input.PasswordInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.io.FlexAbruf;
import hibiscus.depot.io.FlexLeser;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.FlexBericht;
import hibiscus.depot.model.Position;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.StandInfo;

/**
 * Die Seite des Depots bei Interactive Brokers: Zugangsdaten (Token und Query-ID, nur auf diesem Rechner), der Abruf des
 * Flex-Berichts und der zuletzt gespeicherte Stand mit seinen Positionen. Solange nichts eingerichtet ist, steht oben
 * eine kurze Anleitung. Es wird nur dann bei IBKR angefragt, wenn der Knopf gedrueckt wird.
 */
public class FlexPanel
{
  private final static String HILFE = "Anleitung: Interactive Brokers einrichten (einmalig, am Rechner im Client Portal von IBKR; die Men\u00fcnamen k\u00f6nnen je nach Version leicht abweichen)\n"
      + "\n"
      + "1. Flex-Query anlegen: Berichte (Performance & Reports) \u2192 Flex-Abfragen (Flex Queries) \u2192 neue \u201eActivity Flex Query\u201c, Name frei, zum Beispiel \u201eDepot-Plugin\u201c.\n"
      + "    Abschnitte ankreuzen: \u201eNettoverm\u00f6genswert (NAV) in der Basisw\u00e4hrung\u201c (Net Asset Value in Base) und \u201eOffene Positionen\u201c (Open Positions) mit der Detailstufe \u201eZusammenfassung\u201c (Summary), nicht Lot. In beiden Abschnitten am einfachsten alle Felder ausw\u00e4hlen; fehlt eines, nennt das Plugin es beim Abruf.\n"
      + "    Auslieferung: Format XML, Zeitraum \u201eLetzter Gesch\u00e4ftstag\u201c (Last Business Day), Datumsformat yyyyMMdd, die Zusatzschalter auf \u201eNein\u201c. Speichern.\n"
      + "2. Query-ID: In der Liste der Flex-Abfragen das Info-Symbol (i) neben der Abfrage anklicken. Die Zahl dort ist die Query-ID.\n"
      + "3. Token erzeugen: Einstellungen \u2192 Flex-Web-Service-Konfiguration: den Dienst aktivieren, dann \u00fcber das Zahnrad ein neues Token erzeugen. Token-Laufzeit zum Beispiel 1 Jahr, die IP-Beschr\u00e4nkung leer lassen. Das Token wird nur einmal angezeigt: gleich kopieren.\n"
      + "4. Eintragen: Token und Query-ID unten in die beiden Felder einf\u00fcgen, \u201eZugangsdaten speichern\u201c, dann \u201eAbrufen und speichern\u201c.\n"
      + "\n"
      + "Gut zu wissen: Das Token kann nur Berichte lesen, nicht handeln. Es liegt verschl\u00fcsselt in Jameica auf diesem Rechner und in keiner Datei des Plugins. L\u00e4uft die Token-Laufzeit ab (Meldung \u201eToken abgelaufen\u201c), erzeugst du bei IBKR ein neues und tr\u00e4gst es hier ein; die Query bleibt bestehen. IBKR aktualisiert die Berichte einmal t\u00e4glich nach B\u00f6rsenschluss, ein Abruf pro Tag gen\u00fcgt. Das Plugin fragt nur bei IBKR an, wenn du \u201eAbrufen und speichern\u201c dr\u00fcckst. Fehlermeldungen und Einzelheiten: docs/IBKR-FLEX.md im Projekt des Plugins.";

  private final Composite comp;
  private final DepotSpeicher speicher;
  private Depot depot = null;
  private boolean running = false;
  /** Ob die Anleitung offen ist; null, solange niemand umgeschaltet hat (dann offen, bis Zugangsdaten gespeichert sind). */
  private Boolean anleitungOffen = null;
  private Label hilfe = null;

  private Label status = null;
  private Label nettoLabel = null;
  private Label infoLabel = null;
  private TablePart tabelle = null;
  private Button abrufKnopf = null;

  /**
   * @param parent das Element, in das die Seite kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher, oder null, wenn er nicht verfuegbar ist.
   */
  public FlexPanel(Composite parent, DepotSpeicher speicher)
  {
    this.speicher = speicher;
    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));
  }

  /** @return das Element der Seite. */
  public Composite getComposite()
  {
    return this.comp;
  }

  /**
   * Baut die Seite fuer das Depot auf. Muss im Oberflaechen-Thread laufen.
   * @param d das Depot bei Interactive Brokers.
   */
  public void setze(Depot d)
  {
    this.depot = d;
    for (Control c : this.comp.getChildren())
      c.dispose();

    Container c = new SimpleContainer(this.comp);
    c.addHeadline(d.getName());
    boolean fertig = FlexZugang.eingerichtet();
    boolean offen = this.anleitungOffen != null ? this.anleitungOffen.booleanValue() : !fertig;
    if (fertig)
      c.addText("Token und Query-ID sind gespeichert. Das Token wird nie angezeigt; ein neues Token tr\u00e4gst du unten ein und speicherst es.", true);
    this.hilfe = anleitungLabel(c.getComposite(), offen);

    final PasswordInput token = new PasswordInput("");
    final TextInput query = new TextInput(FlexZugang.queryId() != null ? FlexZugang.queryId() : "", 15);
    c.addLabelPair("Token", token);
    c.addLabelPair("Query-ID", query);

    ButtonArea buttons = new ButtonArea();
    buttons.addButton("Zugangsdaten speichern", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        speichereZugang(token, query);
        setStatus("Zugangsdaten gespeichert.");
      }
    });
    this.abrufKnopf = new Button("Abrufen und speichern", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        abrufen(token, query);
      }
    }, null, true, "view-refresh.png");
    buttons.addButton(this.abrufKnopf);
    buttons.addButton("Zugangsdaten l\u00f6schen", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        loescheZugang();
      }
    });
    buttons.addButton("Anleitung", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        schalteAnleitung();
      }
    });
    c.addButtonArea(buttons);

    this.status = new Label(this.comp, SWT.WRAP);
    GridData sd = new GridData(GridData.FILL_HORIZONTAL);
    sd.widthHint = 400;
    this.status.setLayoutData(sd);
    this.status.setText(this.speicher == null ? "Der Speicher ist nicht verf\u00fcgbar, Abrufe k\u00f6nnen nicht gespeichert werden." : "");

    this.nettoLabel = Tabellen.grossesLabel(this.comp);
    this.infoLabel = new Label(this.comp, SWT.WRAP);
    GridData id = new GridData(GridData.FILL_HORIZONTAL);
    id.widthHint = 400;
    this.infoLabel.setLayoutData(id);

    this.tabelle = new TablePart(new ArrayList<Position>(), null);
    this.tabelle.setSummary(false);
    this.tabelle.addColumn("Bezeichnung", "name");
    this.tabelle.addColumn("Bestand", "stueck", new DepotView.ZahlFormatter(4));
    this.tabelle.addColumn("Kurs", "kurs", new DepotView.ZahlFormatter(4));
    this.tabelle.addColumn("Kurs in", "kursEinheit");
    this.tabelle.addColumn("Kurswert (Euro)", "wert", new DepotView.ZahlFormatter(2));
    this.tabelle.addColumn("Anteil", "anteil", new DepotView.AnteilFormatter());
    this.tabelle.addColumn("Hinweis", "kursArt");
    try
    {
      Container tc = new SimpleContainer(this.comp, true);
      tc.addPart(this.tabelle);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build positions table", e);
    }

    aktualisiere();
    this.comp.layout(true, true);
  }

  /** Legt das Textfeld der Anleitung an; es ist ein- oder ausgeblendet. */
  private static Label anleitungLabel(Composite parent, boolean offen)
  {
    final Label l = new Label(parent, SWT.WRAP);
    l.setText(HILFE);
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.horizontalSpan = 2;
    gd.widthHint = 400;
    gd.exclude = !offen;
    l.setLayoutData(gd);
    l.setVisible(offen);
    // Windows bricht mehrzeilige Labels sonst nicht richtig um (wie in Containers addText).
    l.addControlListener(new ControlAdapter()
    {
      public void controlResized(ControlEvent e)
      {
        l.setSize(l.computeSize(l.getSize().x, SWT.DEFAULT));
      }
    });
    return l;
  }

  /** Blendet die Anleitung ein oder aus. Die eingetippten Felder bleiben dabei unber\u00fchrt. */
  private void schalteAnleitung()
  {
    if (this.hilfe == null || this.hilfe.isDisposed())
      return;
    boolean offen = !this.hilfe.getVisible();
    this.anleitungOffen = Boolean.valueOf(offen);
    ((GridData) this.hilfe.getLayoutData()).exclude = !offen;
    this.hilfe.setVisible(offen);
    this.comp.layout(true, true);
  }

  /** Liest den neuesten gespeicherten Stand und zeigt ihn. Muss im Oberflaechen-Thread laufen. */
  public void aktualisiere()
  {
    if (this.comp.isDisposed() || this.nettoLabel == null || this.depot == null)
      return;
    if (this.speicher == null)
    {
      this.nettoLabel.setText("");
      this.infoLabel.setText("");
      return;
    }
    try
    {
      this.tabelle.removeAll();
      StandInfo st = this.speicher.neuesterAbruf(this.depot.getId());
      if (st == null)
      {
        this.nettoLabel.setText("Nettoverm\u00f6gen:  noch kein Stand");
        this.infoLabel.setText("Es ist noch nichts von Interactive Brokers gespeichert.");
        return;
      }
      this.nettoLabel.setText("Nettoverm\u00f6gen:  " + (st.getSumme() != null ? DepotView.ZahlFormatter.zahl(st.getSumme(), 2) : "?")
          + (st.getWaehrung() != null ? " " + st.getWaehrung() : ""));
      List<Position> list = this.speicher.positionen(st);
      Auswertung.setzeAnteile(list);
      for (Position p : list)
        this.tabelle.addItem(p);
      int tage = this.speicher.staende(this.depot.getId()).size();
      this.infoLabel.setText("Stand vom " + new DepotView.TagTextFormatter().format(st.getTag()) + ", abgerufen am "
          + new DepotView.DatumFormatter().format(st.getAbgerufen()) + ". "
          + (list.size() == 0 ? "Der Bericht enth\u00e4lt keine Positionen; gespeichert ist nur das Nettoverm\u00f6gen. " : "")
          + tage + (tage == 1 ? " Tag" : " Tage") + " gespeichert. Werte in Fremdw\u00e4hrung sind mit dem Kurs von IBKR zum Berichtstag in Euro umgerechnet.");
      Tabellen.spaltenAnpassen(this.comp);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read Flex stand", e);
      this.infoLabel.setText("Der gespeicherte Stand konnte nicht gelesen werden: " + e.getMessage());
    }
    this.comp.layout(true, true);
  }

  private void setStatus(String text)
  {
    if (this.status != null && !this.status.isDisposed())
    {
      this.status.setText(text);
      this.comp.layout(true, true);
    }
  }

  /** Speichert die eingegebenen Werte; leere Felder lassen den gespeicherten Wert stehen. */
  private void speichereZugang(PasswordInput token, TextInput query) throws ApplicationException
  {
    String t = token.getValue() != null ? token.getValue().toString().trim() : "";
    String q = query.getValue() != null ? query.getValue().toString().trim() : "";
    if (q.length() > 0 && !q.matches("[0-9]{1,15}"))
      throw new ApplicationException("Die Query-ID besteht nur aus Ziffern.");
    if (t.length() > 0 && !t.matches("[A-Za-z0-9_\\-]{8,128}"))
      throw new ApplicationException("Das Token sieht nicht richtig aus. Bitte genau so eintragen, wie IBKR es anzeigt.");
    try
    {
      FlexZugang.speichern(t, q);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to store Flex credentials", e);
      throw new ApplicationException("Die Zugangsdaten konnten nicht gespeichert werden: " + e.getMessage());
    }
    token.setValue("");
    if (this.depot != null)
      setze(this.depot);
  }

  private void loescheZugang() throws ApplicationException
  {
    try
    {
      YesNoDialog d = new YesNoDialog(YesNoDialog.POSITION_CENTER);
      d.setTitle("Zugangsdaten l\u00f6schen");
      d.setText("Token und Query-ID von diesem Rechner l\u00f6schen? IBKR zeigt das Token nur einmal an; du br\u00e4uchtest ein neues. "
          + "Gespeicherte St\u00e4nde bleiben erhalten.");
      Boolean ja = (Boolean) d.open();
      if (ja == null || !ja.booleanValue())
        return;
      FlexZugang.loeschen();
      if (this.depot != null)
        setze(this.depot);
      setStatus("Zugangsdaten gel\u00f6scht.");
    }
    catch (OperationCanceledException e)
    {
      // abgebrochen
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to delete Flex credentials", e);
      throw new ApplicationException("Die Zugangsdaten konnten nicht gel\u00f6scht werden: " + e.getMessage());
    }
  }

  private void abrufen(PasswordInput tokenFeld, TextInput queryFeld) throws ApplicationException
  {
    if (this.running)
      throw new ApplicationException("Der Abruf l\u00e4uft noch.");
    if (this.speicher == null)
      throw new ApplicationException("Der Speicher ist nicht verf\u00fcgbar, ein Abruf w\u00fcrde nichts speichern.");
    final Depot ziel = this.depot;
    if (ziel == null)
      return;

    // Neu eingegebene Werte werden vor dem Abruf gespeichert. Danach wird die Seite neu aufgebaut; die Felder sind dann leer.
    String t = tokenFeld.getValue() != null ? tokenFeld.getValue().toString().trim() : "";
    String q = queryFeld.getValue() != null ? queryFeld.getValue().toString().trim() : "";
    if (t.length() > 0 || (q.length() > 0 && !q.equals(FlexZugang.queryId())))
    {
      speichereZugang(tokenFeld, queryFeld);
    }
    final String token = FlexZugang.token();
    final String query = FlexZugang.queryId();
    if (token == null || query == null)
      throw new ApplicationException("Bitte zuerst Token und Query-ID eintragen.");

    this.running = true;
    if (this.abrufKnopf != null)
      this.abrufKnopf.setEnabled(false);
    setStatus("Abruf bei Interactive Brokers l\u00e4uft. Das kann eine halbe Minute dauern.");

    final DepotSpeicher sp = this.speicher;
    Thread th = new Thread(new Runnable()
    {
      public void run()
      {
        String meldung;
        try
        {
          String xml = FlexAbruf.standard().bericht(token, query);
          FlexBericht bericht = FlexLeser.lies(xml);
          List<StandInfo> geschrieben = sp.speichernFlex(ziel.getId(), new Date(), bericht);
          meldung = erfolg(bericht, geschrieben);
        }
        catch (IOException e)
        {
          Logger.warn("hibiscus.depot: Flex fetch failed: " + e.getMessage());
          meldung = "Fehler: " + e.getMessage();
        }
        catch (Exception e)
        {
          Logger.error("hibiscus.depot: Flex fetch failed", e);
          meldung = "Der Abruf ist fehlgeschlagen: " + e.getMessage();
        }
        fertig(meldung);
      }
    }, "hibiscus-depot-flex");
    th.setDaemon(true);
    th.start();
  }

  /** Ob ein Tag des Berichts mit genau n Zeilen die Zeile "Bargeld und Abgrenzungen" enth\u00e4lt. */
  private static boolean hatRestzeile(FlexBericht bericht, int n)
  {
    for (FlexBericht.Tag t : bericht.getTage())
    {
      if (t.getPositionen().size() != n)
        continue;
      for (Position p : t.getPositionen())
      {
        if (FlexLeser.REST_NAME.equals(p.getName()))
          return true;
      }
    }
    return false;
  }

  private static String erfolg(FlexBericht bericht, List<StandInfo> geschrieben)
  {
    StringBuilder sb = new StringBuilder();
    if (geschrieben.size() == 0)
    {
      sb.append("Der Bericht enth\u00e4lt nichts Neues; es wurde nichts ge\u00e4ndert.");
    }
    else
    {
      StandInfo neu = geschrieben.get(geschrieben.size() - 1);
      sb.append("Gespeichert: ").append(geschrieben.size()).append(geschrieben.size() == 1 ? " Tag" : " Tage").append(", zuletzt ")
          .append(new DepotView.TagTextFormatter().format(neu.getTag())).append(" mit Nettoverm\u00f6gen ")
          .append(DepotView.ZahlFormatter.zahl(neu.getSumme(), 2)).append(' ').append(neu.getWaehrung());
      int n = neu.getAnzahl();
      boolean rest = hatRestzeile(bericht, n);
      if (n == 0)
        sb.append(" (ohne Positionen).");
      else
        sb.append(" und ").append(rest ? n - 1 : n).append(rest ? (n - 1 == 1 ? " Position" : " Positionen") : (n == 1 ? " Position" : " Positionen"))
            .append(rest ? " plus Restzeile." : ".");
    }
    for (String h : bericht.getHinweise())
      sb.append(' ').append(h);
    return sb.toString();
  }

  private void fertig(final String meldung)
  {
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          running = false;
          if (comp.isDisposed())
            return;
          if (abrufKnopf != null)
            abrufKnopf.setEnabled(true);
          setStatus(meldung);
          aktualisiere();
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
      this.running = false;
    }
  }
}
