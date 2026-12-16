package hibiscus.depot.gui;

import java.io.IOException;
import java.rmi.RemoteException;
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
import de.willuhn.jameica.gui.Part;
import de.willuhn.jameica.gui.dialogs.YesNoDialog;
import de.willuhn.jameica.gui.input.PasswordInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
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
 * Der Reiter "Zugang" des Depots bei Interactive Brokers: die Anleitung, Zugangsdaten (Token und Query-ID, nur auf diesem
 * Rechner) und der Abruf des Flex-Berichts. Positionen, Verteilung und gespeicherte Staende zeigen die gemeinsamen Reiter der
 * Depotseite. Solange nichts eingerichtet ist, steht oben die Anleitung. Es wird nur dann bei IBKR angefragt, wenn der Abruf
 * ausgeloest wird.
 */
public class FlexPanel implements Part
{
  /** Was die Depotseite fuer den Zugang tun muss. Alle Aufrufe kommen im Oberflaechen-Thread. */
  public interface Anzeige
  {
    /** Zeigt eine Meldung in der Statuszeile der Seite. */
    void status(String text);

    /** Ein Abruf laeuft (true) oder ist zu Ende (false): der Knopf oben wird gesperrt oder wieder freigegeben. */
    void laeuft(boolean an);

    /** Nach einem Abruf: gespeicherte Staende und Anzeige neu lesen. */
    void neuLaden();
  }

  private final static String HILFE = "Anleitung: Interactive Brokers einrichten (einmalig, am Rechner im Client Portal von IBKR; die Men\u00fcnamen k\u00f6nnen je nach Version leicht abweichen)\n"
      + "\n"
      + "1. Flex-Query anlegen: Berichte (Performance & Reports) \u2192 Flex-Abfragen (Flex Queries) \u2192 neue \u201eActivity Flex Query\u201c, Name frei, zum Beispiel \u201eDepot-Plugin\u201c.\n"
      + "    Abschnitte ankreuzen: \u201eNettoverm\u00f6genswert (NAV) in der Basisw\u00e4hrung\u201c (Net Asset Value in Base) und \u201eOffene Positionen\u201c (Open Positions) mit der Detailstufe \u201eZusammenfassung\u201c (Summary), nicht Lot. In beiden Abschnitten am einfachsten alle Felder ausw\u00e4hlen; fehlt eines, nennt das Plugin es beim Abruf.\n"
      + "    Auslieferung: Format XML, Zeitraum \u201eLetzter Gesch\u00e4ftstag\u201c (Last Business Day), Datumsformat yyyyMMdd, die Zusatzschalter auf \u201eNein\u201c. Speichern.\n"
      + "2. Query-ID: In der Liste der Flex-Abfragen das Info-Symbol (i) neben der Abfrage anklicken. Die Zahl dort ist die Query-ID.\n"
      + "3. Token erzeugen: Einstellungen \u2192 Flex-Web-Service-Konfiguration: den Dienst aktivieren, dann \u00fcber das Zahnrad ein neues Token erzeugen. Token-Laufzeit zum Beispiel 1 Jahr, die IP-Beschr\u00e4nkung leer lassen. Das Token wird nur einmal angezeigt: gleich kopieren.\n"
      + "4. Eintragen: Token und Query-ID hier im Reiter Zugang in die beiden Felder einf\u00fcgen, \u201eZugangsdaten speichern\u201c, dann \u201eAbrufen und speichern\u201c.\n"
      + "\n"
      + "Gut zu wissen: Das Token kann nur Berichte lesen, nicht handeln. Es liegt verschl\u00fcsselt in Jameica auf diesem Rechner und in keiner Datei des Plugins. L\u00e4uft die Token-Laufzeit ab (Meldung \u201eToken abgelaufen\u201c), erzeugst du bei IBKR ein neues und tr\u00e4gst es hier ein; die Query bleibt bestehen. IBKR aktualisiert die Berichte einmal t\u00e4glich nach B\u00f6rsenschluss, ein Abruf pro Tag gen\u00fcgt. Das Plugin fragt nur bei IBKR an, wenn du \u201eAbrufen und speichern\u201c dr\u00fcckst. Fehlermeldungen und Einzelheiten: docs/IBKR-FLEX.md im Projekt des Plugins.";

  private Composite comp = null;
  private final DepotSpeicher speicher;
  private final Anzeige anzeige;
  private Depot depot = null;
  private boolean running = false;
  /** Ob die Anleitung offen ist; null, solange niemand umgeschaltet hat (dann offen, bis Zugangsdaten gespeichert sind). */
  private Boolean anleitungOffen = null;
  private Label hilfe = null;

  private Button abrufKnopf = null;

  /**
   * @param speicher der Speicher, oder null, wenn er nicht verfuegbar ist.
   * @param anzeige die Verbindung zur Depotseite.
   */
  public FlexPanel(DepotSpeicher speicher, Anzeige anzeige)
  {
    this.speicher = speicher;
    this.anzeige = anzeige;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));
  }

  /** @return true, solange ein Abruf laeuft. */
  public boolean laeuft()
  {
    return this.running;
  }

  /** @return true, wenn Token und Query-ID gespeichert sind. */
  public boolean eingerichtet()
  {
    return FlexZugang.eingerichtet();
  }

  /**
   * Baut die Seite fuer das Depot auf. Muss im Oberflaechen-Thread laufen.
   * @param d das Depot bei Interactive Brokers.
   */
  public void setze(Depot d)
  {
    this.depot = d;
    if (this.comp == null || this.comp.isDisposed())
      return;
    for (Control c : this.comp.getChildren())
      c.dispose();

    Container c = new SimpleContainer(this.comp);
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
    buttons.addButton(new HilfeButton("Zugangsdaten speichern",
        "Speichert Token und Query-ID verschl\u00fcsselt im Wallet von Jameica auf diesem Rechner. Das Token wird nie angezeigt.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        speichereZugang(token, query);
        setStatus("Zugangsdaten gespeichert.");
      }
    }));
    this.abrufKnopf = new HilfeButton("Abrufen und speichern",
        "Holt den Bericht bei Interactive Brokers mit dem gespeicherten (oder oben neu eingetragenen) Token und der Query-ID und speichert den Stand.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        abrufen(token, query);
      }
    }, null, true, "view-refresh.png");
    buttons.addButton(this.abrufKnopf);
    buttons.addButton(new HilfeButton("Zugangsdaten l\u00f6schen",
        "Entfernt Token und Query-ID von diesem Rechner, nach einer R\u00fcckfrage. Gespeicherte St\u00e4nde bleiben; f\u00fcr einen neuen Abruf brauchst du ein neues Token.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        loescheZugang();
      }
    }));
    buttons.addButton(new HilfeButton("Anleitung",
        "Blendet die Anleitung zur Einrichtung bei Interactive Brokers ein oder aus.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        schalteAnleitung();
      }
    }));
    c.addButtonArea(buttons);

    if (this.speicher == null)
      setStatus("Der Speicher ist nicht verf\u00fcgbar, Abrufe k\u00f6nnen nicht gespeichert werden.");
    this.comp.layout(true, true);
  }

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

  private void setStatus(String text)
  {
    if (this.anzeige != null)
      this.anzeige.status(text);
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

  /**
   * Ruft den Bericht ab und speichert ihn. Die Felder des Reiters sind optional: Neu eingetragene Werte werden vorher gespeichert,
   * sonst gelten die gespeicherten.
   * @param tokenFeld das Feld fuer das Token oder null.
   * @param queryFeld das Feld fuer die Query-ID oder null.
   * @throws ApplicationException
   */
  public void abrufen(PasswordInput tokenFeld, TextInput queryFeld) throws ApplicationException
  {
    if (this.running)
      throw new ApplicationException("Der Abruf l\u00e4uft noch.");
    if (this.speicher == null)
      throw new ApplicationException("Der Speicher ist nicht verf\u00fcgbar, ein Abruf w\u00fcrde nichts speichern.");
    final Depot ziel = this.depot;
    if (ziel == null)
      return;

    // Neu eingegebene Werte werden vor dem Abruf gespeichert. Danach wird die Seite neu aufgebaut; die Felder sind dann leer.
    if (tokenFeld != null && queryFeld != null)
    {
      String t = tokenFeld.getValue() != null ? tokenFeld.getValue().toString().trim() : "";
      String q = queryFeld.getValue() != null ? queryFeld.getValue().toString().trim() : "";
      if (t.length() > 0 || (q.length() > 0 && !q.equals(FlexZugang.queryId())))
        speichereZugang(tokenFeld, queryFeld);
    }
    final String token = FlexZugang.token();
    final String query = FlexZugang.queryId();
    if (token == null || query == null)
      throw new ApplicationException("Bitte zuerst im Reiter Zugang Token und Query-ID eintragen.");

    this.running = true;
    if (this.abrufKnopf != null)
      this.abrufKnopf.setEnabled(false);
    if (this.anzeige != null)
      this.anzeige.laeuft(true);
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
          meldung = erfolg(bericht, geschrieben) + SpiegelSchreiber.nachAbruf(sp);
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
          try
          {
            if (abrufKnopf != null)
              abrufKnopf.setEnabled(true);
          }
          catch (Throwable ignore)
          {
            // Reiter ist schon weg.
          }
          if (anzeige == null)
            return;
          anzeige.laeuft(false);
          anzeige.neuLaden();
          anzeige.status(meldung);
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
