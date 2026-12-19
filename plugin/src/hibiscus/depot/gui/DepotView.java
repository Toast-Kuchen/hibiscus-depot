package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.TableItem;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.Formatter;
import de.willuhn.jameica.gui.formatter.TableFormatter;
import de.willuhn.jameica.gui.dialogs.YesNoDialog;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.input.TextAreaInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.hbci.HBCIProperties;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.KontoType;
import de.willuhn.jameica.hbci.synchronize.SynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.SynchronizeEngine;
import de.willuhn.jameica.hbci.synchronize.SynchronizeSession;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;
import de.willuhn.jameica.messaging.StatusBarMessage;
import de.willuhn.jameica.services.BeanService;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;
import hibiscus.depot.io.DepotAbrufListener;
import hibiscus.depot.io.DepotSyncJob;
import hibiscus.depot.io.ProbeErgebnis;
import hibiscus.depot.io.UpdDiagnose;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.BestandAnzeige;
import hibiscus.depot.model.Betrag;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Klassen;
import hibiscus.depot.model.Papier;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.WaehrungsBetrag;
import hibiscus.depot.model.CsvQuelle;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.HibiscusSql;
import hibiscus.depot.store.StandInfo;

/**
 * Depot-Ansicht: holt den Depotbestand per FinTS, speichert ihn als Stand in der Hibiscus-Datenbank
 * (eigene Tabellen, keine Umsaetze) und zeigt Summe, Anteile und die gespeicherten Staende.
 */
public class DepotView extends AbstractView
{
  private final static Depot ALLE = new Depot(Integer.MIN_VALUE, "Wertpapiere aller Depots", "", "", "EUR");

  private SelectInput ansicht = null;
  private Depot aktDepot = null;
  private Konto aktKonto = null;
  private Composite panelDepot = null;
  private UebersichtPanel uebersicht = null;
  private PlatzhalterPanel platzhalter = null;
  private FlexPanel flex = null;
  private CsvPanel csv = null;
  /** Die Arten der Depotseite; sie haben je andere Reiter. */
  private enum Seite
  {
    /** Bankabruf: Positionen, Verteilung, Gespeicherte Staende, Nachtrag, Kurse, Import. */
    BANK,
    /** Interactive Brokers: Positionen, Verteilung, Gespeicherte Staende, Zugang. */
    FLEX,
    /** CSV-Datei der Bank (Trade Republic): Positionen, Verteilung, Gespeicherte Staende, Kurse, Import. */
    CSV
  }

  /** Die Art, fuer die die Depotseite gerade aufgebaut ist. */
  private Seite seite = Seite.BANK;
  /** true, solange die Depotseite fuer das Depot bei Interactive Brokers aufgebaut ist (andere Reiter als beim Bankabruf). */
  private boolean seiteFlex = false;
  private int zugangIndex = -1;
  /** Zahl der gespeicherten Staende des gewaehlten Depots nach dem letzten Laden. */
  private int anzahlStaende = 0;
  private EntwicklungListe entwicklung = null;
  /** Der Stand, dessen Positionen die Tabelle gerade zeigt, oder null. */
  private StandInfo gezeigterStand = null;
  private VerteilungTab verteilung = null;
  private int verteilungIndex = -1;
  private final Map<Integer, Runnable> hooks = new HashMap<Integer, Runnable>();
  private TextInput depotnummer = null;
  private TextInput unterkonto = null;
  private StatusInput status = null;
  private Label gesamt = null;
  private Label gewinnZeile = null;
  private TabFolder folder = null;
  private KurseTab kurse = null;
  private CheckboxInput saldoBox = null;
  private volatile String saldoInfo = null;
  private TablePart table = null;
  /** Spalten der IBKR-Positionstabelle, die kursiv stehen (G/V unrealisiert: Euro, Original, Prozent; Zaehlung ab 0). */
  private final static int IBKR_SP_GV_ERSTE = 7;
  private final static int IBKR_SP_GV_LETZTE = 9;
  private TablePart staende = null;
  private DateInput handTag = null;
  private TextInput handSumme = null;
  private NachtragTab nachtrag = null;
  private Button probe = null;
  private DepotSpeicher speicher = null;
  private String speicherFehler = null;
  private TextAreaInput diagnose = null;
  private volatile String abrufInfo = null;

  private volatile boolean closed = false;
  private volatile boolean running = false;
  private volatile boolean resultDelivered = false;

  /**
   * @see de.willuhn.jameica.gui.AbstractView#bind()
   */
  public void bind() throws Exception
  {
    this.closed = false;
    GUI.getView().setTitle("Depot und Kontoimporte");

    this.speicher = new DepotSpeicher(new HibiscusSql());
    this.speicherFehler = null;
    try
    {
      this.speicher.anlegen();
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to prepare tables", e);
      this.speicherFehler = e.getMessage();
    }

    Container c = new SimpleContainer(getParent());
    c.addHeadline("Depot und Kontoimporte");
    c.addText("W\u00e4hle oben \"Wertpapiere aller Depots\" f\u00fcr die \u00dcbersicht oder ein einzelnes Depot. Das Cash der Depots steht unter \"Banken und Depot-Cash\". Bei einem Depot mit Bankzugang holt \"Abrufen und speichern\" den Bestand "
        + "\u00fcber Hibiscus (gleiche PIN- und TAN-Abfrage wie sonst) und speichert ihn als Stand in der Hibiscus-Datenbank. Es entstehen keine Ums\u00e4tze. "
        + "Ein zweiter Abruf am selben Tag ersetzt den Stand dieses Tages.", true);

    this.ansicht = new SelectInput(depotAuswahl(), ALLE);
    this.ansicht.addListener(new Listener()
    {
      public void handleEvent(Event event)
      {
        ansichtGeaendert();
      }
    });
    c.addLabelPair("Ansicht", this.ansicht);

    this.status = new StatusInput("");
    c.addLabelPair("Status", this.status);

    // Die drei Seiten liegen uebereinander; gezeigt wird immer nur eine.
    this.uebersicht = new UebersichtPanel(getParent(), this.speicher, new Consumer<Depot>()
    {
      public void accept(Depot d)
      {
        waehleDepot(d);
      }
    });

    this.platzhalter = new PlatzhalterPanel(getParent(), this.speicher, new Runnable()
    {
      public void run()
      {
        ladeAuswahlNeu();
        waehleDepot(ALLE);
      }
    });

    this.flex = new FlexPanel(this.speicherFehler == null ? this.speicher : null, new FlexPanel.Anzeige()
    {
      public void status(String text)
      {
        if (!closed && seiteFlex)
          setStatus(text);
      }

      public void laeuft(boolean an)
      {
        try
        {
          if (!closed && seiteFlex && probe != null)
            probe.setEnabled(!an && speicherFehler == null);
        }
        catch (Throwable ignore)
        {
          // Seite ist schon weg.
        }
      }

      public void neuLaden()
      {
        if (!closed && seiteFlex && aktDepot != null && aktDepot.isFlex())
        {
          ladeGespeichert();
          if (kurse != null)
            kurse.aktualisiere();
        }
      }
    });

    this.csv = new CsvPanel(this.speicherFehler == null ? this.speicher : null, new FlexPanel.Anzeige()
    {
      public void status(String text)
      {
        if (!closed && seite == Seite.CSV)
          setStatus(text);
      }

      public void laeuft(boolean an)
      {
        try
        {
          if (!closed && seite == Seite.CSV && probe != null)
            probe.setEnabled(!an && speicherFehler == null);
        }
        catch (Throwable ignore)
        {
          // Seite ist schon weg.
        }
      }

      public void neuLaden()
      {
        if (!closed && seite == Seite.CSV && aktDepot != null && aktDepot.isCsv())
        {
          ladeGespeichert();
          // Nach einem Import gibt es neue Papiere: der Reiter Kurse muss sie kennen.
          if (kurse != null)
            kurse.aktualisiere();
        }
      }
    });

    this.panelDepot = new Composite(getParent(), SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.panelDepot.setLayout(gl);
    this.panelDepot.setLayoutData(new GridData(GridData.FILL_BOTH));

    baueDepotSeite(Seite.BANK);

    waehleDepot(ALLE);
  }

  /**
   * Baut den Inhalt der Depotseite auf und ersetzt dabei den bisherigen. Die Seite hat je nach Depot andere Reiter: beim
   * Bankabruf Positionen, Verteilung, Gespeicherte Staende, Nachtrag, Kurse und Import; bei Interactive Brokers Positionen,
   * Verteilung, Gespeicherte Staende und Zugang; bei Trade Republic Positionen, Verteilung, Gespeicherte Staende, Kurse und Import.
   * @param art die Art der Seite.
   */
  private void baueDepotSeite(Seite art)
  {
    final boolean flexSeite = art == Seite.FLEX;
    final boolean csvSeite = art == Seite.CSV;
    for (Control c : this.panelDepot.getChildren())
      c.dispose();
    this.hooks.clear();
    this.nachtrag = null;
    if (this.kurse != null)
      this.kurse.schliessen();
    this.kurse = null;
    this.depotnummer = null;
    this.unterkonto = null;
    this.saldoBox = null;
    this.diagnose = null;
    this.zugangIndex = -1;
    this.seite = art;
    this.seiteFlex = flexSeite;

    Container top = new SimpleContainer(this.panelDepot);
    ButtonArea buttons = new ButtonArea();
    this.probe = new HilfeButton(csvSeite ? "CSV importieren ..." : "Abrufen und speichern",
        csvSeite ? CsvPanel.HILFE_IMPORT
            : flexSeite ? "Holt den Bericht bei Interactive Brokers mit dem gespeicherten Token und der Query-ID und speichert den Stand."
                : "Ruft das Depot \u00fcber die Hibiscus-Synchronisierung bei der Bank ab und speichert den Stand mit Positionen und Wert.",
        new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (seite == Seite.CSV)
          csv.importieren();
        else if (seite == Seite.FLEX)
          flex.abrufen(null, null);
        else
          startAbruf();
      }
    }, null, true, csvSeite ? "document-open.png" : "view-refresh.png");
    buttons.addButton(this.probe);
    buttons.addButton(new HilfeButton("Depot leeren ...",
        "Entfernt alle gespeicherten St\u00e4nde, Positionen und importierten Zeilen dieses Depots, nach einer R\u00fcckfrage mit den genauen Zahlen. "
            + "Das Depot bleibt in der Liste; Kurse, Symbole, Klassen und Zugangsdaten bleiben. Nicht r\u00fcckg\u00e4ngig zu machen.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        depotLeeren();
      }
    }));
    top.addButtonArea(buttons);

    this.gesamt = Tabellen.grossesLabel(this.panelDepot);
    setSumme("");

    this.gewinnZeile = new Label(this.panelDepot, SWT.NONE);
    this.gewinnZeile.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    setGewinnText("");

    final TabFolder folder = new TabFolder(this.panelDepot, SWT.NONE);
    this.folder = folder;
    folder.setLayoutData(new GridData(GridData.FILL_BOTH));
    folder.addListener(SWT.Selection, new Listener()
    {
      public void handleEvent(Event event)
      {
        TabItem[] sel = folder.getSelection();
        if (sel.length > 0)
          Tabellen.spaltenAnpassen(sel[0].getControl());
        Runnable r = hooks.get(folder.getSelectionIndex());
        if (r != null)
          r.run();
      }
    });

    TabGroup tabPositionen = new TabGroup(folder, "Positionen", true);
    this.table = new TablePart(new ArrayList<Position>(), flexSeite ? null : new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (context instanceof Position)
          zeigeKursverlauf(((Position) context).getIsin());
      }
    });
    this.table.setSummary(false);
    if (csvSeite)
    {
      // CSV-Depots (Trade Republic, Bitpanda): Bestand und Bargeld sind aus den Zeilen des Exports gerechnet, alles in Euro.
      this.table.addColumn("ISIN", "isin");
      this.table.addColumn("Bezeichnung", "name");
      this.table.addColumn("Klasse", "klasse");
      this.table.addColumn("Bestand", "stueck", new ZahlFormatter(6));
      this.table.addColumn("Kurs", "kurs", new ZahlFormatter(4));
      this.table.addColumn("Kurswert", "wert", new ZahlFormatter(2));
      this.table.addColumn("Einstandskurs", "einstandskurs", new ZahlFormatter(4));
      this.table.addColumn("Einstandswert", "einstandswert", new ZahlFormatter(2));
      this.table.addColumn("Gewinn/Verlust", "gewinn", new ZahlFormatter(2));
      this.table.addColumn("G/V in %", "gewinnProzent", new ProzentFormatter());
      this.table.addColumn("Anteil", "anteil", new AnteilFormatter());
      this.table.addColumn("Kurszeit", "kursZeit", new DatumFormatter());
      this.table.addColumn("Hinweis", "kursArt");
      tabPositionen.addText("Bestand und Bargeld sind aus den importierten Zeilen gerechnet, Werte in Euro. Der Einstandskurs ist der Durchschnitt der K\u00e4ufe samt Geb\u00fchren. "
          + "Die Spalte Hinweis sagt, woher der Kurs kommt. Doppelklick auf eine Position zeigt ihren Kursverlauf.", true);
    }
    else if (flexSeite)
    {
      // Interactive Brokers: Kurse in der Handelswaehrung, Werte in Euro umgerechnet. Der nicht realisierte Gewinn (G/V) kommt aus dem
      // Einstandskurs des Berichts (siehe Unrealisiert); die Spalten dafuer stehen kursiv, weil der Gewinn nicht realisiert ist.
      this.table.addColumn("Bezeichnung", "name");
      this.table.addColumn("Klasse", "klasse");
      this.table.addColumn("Bestand", "bestandAnzeige", new BestandFormatter());
      this.table.addColumn("Kurs (\u20ac)", "kursInEuro", new ZahlFormatter(4));
      this.table.addColumn("Kurs (Orig.)", "kursOriginal", new WaehrungsBetragFormatter(4));
      this.table.addColumn("Akt. Wert (Euro)", "wert", new ZahlFormatter(2));
      this.table.addColumn("Wert (Orig.)", "wertOriginal", new WaehrungsBetragFormatter(2));
      this.table.addColumn("G/V unreal. (\u20ac)", "unrealEuro", new GewinnFormatter());
      this.table.addColumn("G/V unreal. (Orig.)", "unrealOriginal", new WaehrungsBetragFormatter(2, true));
      this.table.addColumn("G/V unreal. in %", "unrealProzent", new ProzentFormatter());
      this.table.addColumn("Anteil", "anteil", new AnteilFormatter());
      this.table.addColumn("Hinweis", "kursArt");
      this.table.setFormatter(new TableFormatter()
      {
        public void format(TableItem item)
        {
          org.eclipse.swt.graphics.Font kursiv = de.willuhn.jameica.gui.util.Font.ITALIC.getSWTFont();
          for (int spalte = IBKR_SP_GV_ERSTE; spalte <= IBKR_SP_GV_LETZTE; ++spalte)
            item.setFont(spalte, kursiv);
        }
      });
      tabPositionen.addText("Die Werte in Fremdw\u00e4hrung hat IBKR zum Berichtstag in Euro umgerechnet. Der Kurs in Euro ist der Kurs in der Handelsw\u00e4hrung mal dem Wechselkurs vom Berichtstag (bei Optionen je Aktie, nicht je Kontrakt). "
          + "Verkaufte Optionen (Short-Positionen) haben einen negativen Wert: das ist der Preis, den der R\u00fcckkauf jetzt kostet. Bei Optionen steht im Bestand die Zahl der Kontrakte, in Klammern die St\u00fcckzahl. "
          + "G/V unreal. (kursiv, weil nicht realisiert) ist der Wert minus der Einstand aus dem Bericht; bei einer verkauften Option die erhaltene Pr\u00e4mie minus dem aktuellen R\u00fcckkaufpreis, in Prozent der Pr\u00e4mie. "
          + "Die Zahlen sind eine Anzeige, keine Empfehlung; Geb\u00fchren stecken im Einstand, deshalb kann es kleine Abweichungen zur Bank geben. Die Euro-Spalte ist zum Wechselkurs des Berichtstags umgerechnet. Fehlt der Einstandskurs im Bericht, bleiben die G/V-Spalten leer.", true);
    }
    else
    {
      this.table.addColumn("ISIN", "isin");
      this.table.addColumn("WKN", "wkn");
      this.table.addColumn("Bezeichnung", "name");
      this.table.addColumn("Klasse", "klasse");
      this.table.addColumn("Bestand", "stueck", new ZahlFormatter(4));
      this.table.addColumn("Art", "bestandsart");
      this.table.addColumn("Kurs", "kurs", new ZahlFormatter(4));
      this.table.addColumn("Einheit", "kursEinheit");
      this.table.addColumn("Akt. Wert", "wert", new ZahlFormatter(2));
      this.table.addColumn("W\u00e4hrung", "wertWaehrung");
      this.table.addColumn("Einstandskurs", "einstandskurs", new ZahlFormatter(4));
      this.table.addColumn("Einst.-Einheit", "einstandEinheit");
      this.table.addColumn("Einstandswert", "einstandswert", new ZahlFormatter(2));
      this.table.addColumn("Gewinn/Verlust", "gewinn", new ZahlFormatter(2));
      this.table.addColumn("G/V in %", "gewinnProzent", new ProzentFormatter());
      this.table.addColumn("Anteil", "anteil", new AnteilFormatter());
      this.table.addColumn("Kurszeit", "kursZeit", new DatumFormatter());
      this.table.addColumn("Kursart", "kursArt");
      tabPositionen.addText("Doppelklick auf eine Position zeigt ihren Kursverlauf.", true);
    }
    ButtonArea positionButtons = new ButtonArea();
    positionButtons.addButton(new HilfeButton("Papier l\u00f6schen ...",
        "L\u00f6scht das markierte Papier aus diesem Depot, nach einer R\u00fcckfrage mit den genauen Zahlen. Kurse, Symbole und Klassen bleiben.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        papierLoeschen();
      }
    }));
    tabPositionen.addButtonArea(positionButtons);
    tabPositionen.addPart(this.table);

    TabGroup tabVerteilung = new TabGroup(folder, "Verteilung", true);
    this.verteilung = new VerteilungTab(this.speicher, true);
    this.verteilung.setKlassenListener(new Runnable()
    {
      public void run()
      {
        // Die Klasse eines Papiers wurde von Hand geaendert: die Positionen des gezeigten Standes neu laden.
        if (gezeigterStand != null)
          zeigeStand(gezeigterStand);
      }
    });
    tabVerteilung.addPart(this.verteilung);
    this.verteilungIndex = folder.getItemCount() - 1;
    this.hooks.put(this.verteilungIndex, new Runnable()
    {
      public void run()
      {
        verteilung.neuZeichnen();
      }
    });

    TabGroup tabStaende = new TabGroup(folder, "Gespeicherte St\u00e4nde", true);
    this.staende = new TablePart(new ArrayList<StandInfo>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (context instanceof StandInfo)
          zeigeStand((StandInfo) context);
      }
    });
    this.staende.setSummary(false);
    this.staende.addColumn("Tag", "tag", new TagTextFormatter());
    this.staende.addColumn("Berechnet/abgerufen", "abgerufen", new DatumFormatter());
    this.staende.addColumn("Summe mit Cash", "summe", new ZahlFormatter(2));
    this.staende.addColumn("davon Cash", "bargeld", new ZahlFormatter(2));
    this.staende.addColumn("W\u00e4hrung", "waehrung");
    this.staende.addColumn("Positionen", "anzahl");
    this.staende.addColumn("Ohne Kurs", "ohneKurs");
    this.staende.addColumn("Quelle", "quelle");
    this.entwicklung = new EntwicklungListe(this.speicher);
    tabStaende.addText("Doppelklick auf einen Stand zeigt ihn in den Reitern Positionen und Verteilung. Darunter steht die Entwicklung dieses Depots. "
        + "Werte aus der Zeit vor dem Abruf, zum Beispiel deine bisher von Hand gef\u00fchrten Monatsendwerte, kannst du hier als \u201eStand von Hand\u201c eintragen "
        + "(nur Summe in Euro, ohne Positionen; ein echter Abruf am selben Tag geht vor). Sie bleiben auf deinem Rechner.", true);
    this.handTag = new DateInput();
    this.handSumme = new TextInput("");
    tabStaende.addLabelPair("Stand von Hand: Tag", this.handTag);
    tabStaende.addLabelPair("Stand von Hand: Summe in Euro", this.handSumme);
    ButtonArea standButtons = new ButtonArea();
    standButtons.addButton(new HilfeButton("Stand von Hand eintragen",
        "Speichert die Summe in Euro als Stand f\u00fcr den eingetragenen Tag, ohne Positionen. Ein echter Abruf am selben Tag geht vor.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        handEintragen();
      }
    }));
    standButtons.addButton(new HilfeButton("Markierten Stand l\u00f6schen",
        "L\u00f6scht den markierten Stand, wenn er ein Nachtrag oder von Hand eingetragen ist, nach einer R\u00fcckfrage. Ein echter Abruf bleibt immer.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        standLoeschen();
      }
    }));
    tabStaende.addButtonArea(standButtons);
    tabStaende.addPart(new Geteilt(true, this.staende, this.entwicklung, 40, 60));

    if (flexSeite)
    {
      this.kurse = new KurseTab(folder, this.speicher, new java.util.function.Supplier<Integer>()
      {
        public Integer get()
        {
          return aktDepot != null && aktDepot.isFlex() ? Integer.valueOf(aktDepot.getId()) : null;
        }
      }, null);

      TabGroup tabZugang = new TabGroup(folder, "Zugang", true);
      tabZugang.addPart(this.flex);
      this.zugangIndex = folder.getItemCount() - 1;
    }
    else if (csvSeite)
    {
      this.kurse = new KurseTab(folder, this.speicher, new java.util.function.Supplier<Integer>()
      {
        public Integer get()
        {
          return aktDepot != null ? Integer.valueOf(aktDepot.getId()) : null;
        }
      }, new Runnable()
      {
        public void run()
        {
          // Neue Kurse: den Bestand damit neu bewerten.
          try
          {
            if (csv != null && !csv.laeuft())
              csv.neuBewerten();
          }
          catch (ApplicationException e)
          {
            setStatus(e.getMessage());
          }
        }
      });

      TabGroup tabImport = new TabGroup(folder, "Import", true);
      tabImport.addPart(this.csv);
      this.zugangIndex = folder.getItemCount() - 1;
    }
    else
    {
      this.nachtrag = new NachtragTab(folder, this.speicher, new java.util.function.Supplier<Konto>()
      {
        public Konto get()
        {
          return aktKonto;
        }
      }, new Runnable()
      {
        public void run()
        {
          ladeGespeichert();
        }
      });

      this.kurse = new KurseTab(folder, this.speicher, new java.util.function.Supplier<Integer>()
      {
        public Integer get()
        {
          try
          {
            return aktKonto != null ? Integer.valueOf(kontoId(aktKonto)) : null;
          }
          catch (Exception e)
          {
            Logger.error("hibiscus.depot: unable to read account id", e);
            return null;
          }
        }
      }, new Runnable()
      {
        public void run()
        {
          if (nachtrag != null)
            nachtrag.aktualisiere();
        }
      });

      TabGroup tabImport = new TabGroup(folder, "Import", true);
      tabImport.addText("Die Angaben hier brauchst du nur, wenn die Bank das Depot unter anderen Angaben f\u00fchrt als das Hibiscus-Konto. "
          + "Meist reicht es, sie leer zu lassen.", true);
      this.depotnummer = new TextInput("");
      tabImport.addLabelPair("Depotnummer (nur falls abweichend)", this.depotnummer);
      this.unterkonto = new TextInput("");
      tabImport.addLabelPair("Unterkonto (nur mit Depotnummer)", this.unterkonto);
      this.saldoBox = new CheckboxInput(Einstellungen.saldoSetzen());
      this.saldoBox.addListener(new Listener()
      {
        public void handleEvent(Event event)
        {
          Einstellungen.setSaldoSetzen(Boolean.TRUE.equals(saldoBox.getValue()));
        }
      });
      tabImport.addLabelPair("Saldo des Kontos in Hibiscus nach dem Abruf auf den Depotwert setzen", this.saldoBox);
      this.diagnose = new TextAreaInput("");
      this.diagnose.setHeight(90);
      tabImport.addLabelPair("Diagnose", this.diagnose);
      ButtonArea importButtons = new ButtonArea();
      importButtons.addButton(new HilfeButton("Diagnose",
        "Zeigt im Feld dar\u00fcber die Kontenliste, die die Bank an Hibiscus gemeldet hat, n\u00fctzlich, wenn ein Abruf das Depot nicht findet.", new Action()
      {
        public void handleAction(Object context) throws ApplicationException
        {
          zeigeDiagnose();
        }
      }, null, false, "dialog-information.png"));
      tabImport.addButtonArea(importButtons);
    }
    if (this.kurse != null)
    {
      this.kurse.setNachLoeschen(new Runnable()
      {
        public void run()
        {
          nachLoeschen(null);
        }
      });
    }
    this.panelDepot.layout(true, true);
  }

  /**
   * Baut die Auswahl der Ansicht: "Wertpapiere aller Depots" zuerst, dann die Depots. Gleicht dabei die Depots mit den Depotkonten
   * von Hibiscus ab und legt beim ersten Mal die Platzhalter fuer Interactive Brokers, Trade Republic und Bitpanda an (neue Platzhalter spaeter einmalig dazu).
   */
  private List<Depot> depotAuswahl()
  {
    List<Depot> items = new ArrayList<Depot>();
    items.add(ALLE);
    if (this.speicher == null || this.speicherFehler != null)
      return items;
    try
    {
      this.speicher.depotsAbgleichen(fintsDepots());
      // Nicht angezeigt werden die Depots deaktivierter Hibiscus-Konten und die ausgeblendeter Quellen (Seite Importe, Reiter Konten).
      List<Integer> weg = deaktivierteKonten();
      weg.addAll(Einstellungen.ausgeblendeteQuellen().depotNummern());
      this.speicher.setAusgeblendet(weg);
      int platzhalterBisher = Einstellungen.platzhalterVersion();
      if (platzhalterBisher < DepotSpeicher.PLATZHALTER_VERSION)
      {
        this.speicher.platzhalterNachruesten(platzhalterBisher);
        Einstellungen.setPlatzhalterVersion(DepotSpeicher.PLATZHALTER_VERSION);
      }
      List<Depot> depots = this.speicher.depots();
      items.addAll(depots);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read depot list", e);
    }
    return items;
  }

  /** Die Nummern aller deaktivierten Hibiscus-Konten: deren Depots erscheinen nirgends im Plugin. */
  private List<Integer> deaktivierteKonten()
  {
    List<Integer> result = new ArrayList<Integer>();
    try
    {
      DBIterator list = Settings.getDBService().createList(Konto.class);
      while (list.hasNext())
      {
        Konto k = (Konto) list.next();
        if (k.hasFlag(Konto.FLAG_DISABLED))
          result.add(Integer.valueOf(kontoId(k)));
      }
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to read disabled accounts: " + e.getMessage());
    }
    return result;
  }

  /** Die Depotkonten aus Hibiscus (aktive Online-Konten der Art Wertpapierdepot oder Fondsdepot). */
  private List<Depot> fintsDepots()
  {
    List<Depot> result = new ArrayList<Depot>();
    try
    {
      DBIterator list = Settings.getDBService().createList(Konto.class);
      while (list.hasNext())
      {
        Konto k = (Konto) list.next();
        if (!DEPOT_ONLINE.accept(k))
          continue;
        int id = kontoId(k);
        String name = k.getBezeichnung();
        if (name == null || name.trim().length() == 0)
          name = "Depot " + id;
        String bank = null;
        try
        {
          bank = HBCIProperties.getNameForBank(k.getBLZ());
        }
        catch (Exception ignore)
        {
          // Bankname ist nur Zugabe.
        }
        if (bank == null || bank.length() == 0)
          bank = k.getBLZ() != null ? k.getBLZ() : "";
        result.add(new Depot(id, name.trim(), bank, Depot.QUELLE_FINTS, "EUR"));
      }
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to read depot accounts: " + e.getMessage());
    }
    return result;
  }

  /** Das Hibiscus-Konto zu einem Depot oder null. */
  private static Konto findeKonto(int id)
  {
    try
    {
      DBIterator list = Settings.getDBService().createList(Konto.class);
      while (list.hasNext())
      {
        Konto k = (Konto) list.next();
        if (kontoId(k) == id)
          return k;
      }
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to find account: " + e.getMessage());
    }
    return null;
  }

  /** Liest die Auswahl der Ansicht neu, zum Beispiel nach dem Anlegen oder Entfernen von Platzhaltern. */
  private void ladeAuswahlNeu()
  {
    Object alt = this.ansicht.getValue();
    List<Depot> items = depotAuswahl();
    this.ansicht.setList(items);
    Object wahl = ALLE;
    for (Depot d : items)
    {
      if (alt instanceof Depot && d.equals(alt))
        wahl = d;
    }
    this.ansicht.setValue(wahl);
  }

  /** Waehlt eine Ansicht aus und zeigt sie. */
  private void waehleDepot(Depot d)
  {
    this.ansicht.setValue(d != null ? d : ALLE);
    ansichtGeaendert();
  }

  private void ansichtGeaendert()
  {
    if (this.closed)
      return;
    Depot d = (Depot) this.ansicht.getValue();
    if (d == null || ALLE.equals(d))
    {
      this.aktDepot = null;
      this.aktKonto = null;
      zeigePanel(this.uebersicht.getComposite());
      this.uebersicht.aktualisiere();
      setStatus(hatDepotkonto() ? "Wertpapiere aller Depots: Doppelklick auf ein Depot in der Tabelle \u00f6ffnet es."
          : "Kein Konto mit Kontoart Wertpapierdepot gefunden. In Hibiscus unter Konto-Details die Kontoart des Depots setzen.");
      return;
    }
    boolean anderes = this.aktDepot == null || this.aktDepot.getId() != d.getId();
    this.aktDepot = d;
    if (anderes && this.verteilung != null)
      this.verteilung.zuruecksetzen();
    if (d.isFinTS())
    {
      if (this.seite != Seite.BANK)
        baueDepotSeite(Seite.BANK);
      this.aktKonto = findeKonto(d.getId());
      zeigePanel(this.panelDepot);
      if (this.probe != null)
        this.probe.setEnabled(this.aktKonto != null && !this.running);
      if (this.speicherFehler != null)
        setStatus("Der Speicher ist nicht verf\u00fcgbar, Abrufe werden nur angezeigt: " + this.speicherFehler);
      else if (this.aktKonto == null)
        setStatus("Zu diesem Depot gibt es kein Konto in Hibiscus mehr. Gespeicherte St\u00e4nde bleiben sichtbar, ein Abruf ist nicht m\u00f6glich.");
      ladeGespeichert();
      if (this.nachtrag != null)
        this.nachtrag.aktualisiere();
      if (this.kurse != null)
        this.kurse.aktualisiere();
      return;
    }
    this.aktKonto = null;
    if (d.isFlex())
    {
      try
      {
        if (this.seite != Seite.FLEX)
          baueDepotSeite(Seite.FLEX);
        zeigePanel(this.panelDepot);
        this.flex.setze(d);
        if (this.probe != null)
          this.probe.setEnabled(this.speicherFehler == null && !this.flex.laeuft());
        ladeGespeichert();
        if (this.kurse != null)
          this.kurse.aktualisiere();
        if (this.folder != null && !this.folder.isDisposed())
          this.folder.setSelection(this.flex.eingerichtet() || this.zugangIndex < 0 ? 0 : this.zugangIndex);
        if (!this.flex.eingerichtet())
          setStatus(d.getName() + ": Zuerst im Reiter Zugang Token und Query-ID eintragen (dort steht die Anleitung).");
        else if (this.speicherFehler != null)
          setStatus("Der Speicher ist nicht verf\u00fcgbar, Abrufe werden nicht gespeichert: " + this.speicherFehler);
      }
      catch (RuntimeException e)
      {
        Logger.error("hibiscus.depot: unable to show Flex page", e);
        setStatus(d.getName() + ": Die Seite konnte nicht aufgebaut werden: " + e.getMessage());
      }
      return;
    }
    if (d.isCsv())
    {
      try
      {
        if (this.seite != Seite.CSV)
          baueDepotSeite(Seite.CSV);
        zeigePanel(this.panelDepot);
        this.csv.setze(d);
        if (this.probe != null)
          this.probe.setEnabled(this.speicherFehler == null && !this.csv.laeuft());
        ladeGespeichert();
        // Die Papiere dieses Depots (nicht die des vorher gewaehlten) fuer den Kursabruf
        if (this.kurse != null)
          this.kurse.aktualisiere();
        boolean leer = this.anzahlStaende == 0;
        if (this.folder != null && !this.folder.isDisposed())
          this.folder.setSelection(leer && this.zugangIndex >= 0 ? this.zugangIndex : 0);
        if (this.speicherFehler != null)
          setStatus("Der Speicher ist nicht verf\u00fcgbar, ein Import wird nicht gespeichert: " + this.speicherFehler);
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to show CSV page", e);
        setStatus(d.getName() + ": Die Seite konnte nicht aufgebaut werden: " + e.getMessage());
      }
      return;
    }
    zeigePanel(this.platzhalter.getComposite());
    this.platzhalter.setze(d);
    setStatus(d.getName() + ": Der Import ist noch nicht eingebaut.");
  }

  /** Zeigt eine der drei Seiten und blendet die anderen aus. */
  private void zeigePanel(Composite sichtbar)
  {
    Composite[] alle = new Composite[] {this.uebersicht.getComposite(), this.panelDepot, this.platzhalter.getComposite()};
    for (Composite p : alle)
    {
      boolean s = p == sichtbar;
      p.setVisible(s);
      Object gd = p.getLayoutData();
      if (gd instanceof GridData)
        ((GridData) gd).exclude = !s;
    }
    getParent().layout(true, true);
  }

  /** Zeigt den Kursverlauf eines Papiers (Drill-down): der Reiter Verteilung mit nur diesem Papier. */
  private void zeigeKursverlauf(String isin)
  {
    if (this.verteilung != null && this.verteilung.zeigeNur(isin) && this.verteilungIndex >= 0)
      this.folder.setSelection(this.verteilungIndex);
  }

  /** Zeichnet die Entwicklung des gewaehlten Depots neu (die gespeicherten Staende). */
  private void aktualisiereEntwicklung()
  {
    if (this.entwicklung == null)
      return;
    List<Depot> l = new ArrayList<Depot>();
    if (this.aktDepot != null)
      l.add(this.aktDepot);
    this.entwicklung.setze(l, false);
    if (this.verteilung != null)
    {
      if (this.aktDepot == null)
        this.verteilung.setzeGesamtverlauf("Gesamtdepot (Euro)", null);
      else
      {
        final int id = this.aktDepot.getId();
        final DepotSpeicher sp = this.speicher;
        this.verteilung.setzeGesamtverlauf((this.aktDepot.getName() != null ? this.aktDepot.getName() : "Depot") + " (Euro)", new VerteilungTab.Gesamtverlauf()
        {
          public List<Entwicklung> liefere() throws Exception
          {
            List<Entwicklung> e = new ArrayList<Entwicklung>();
            e.add(sp.entwicklung(id));
            return e;
          }
        });
      }
    }
  }

  /**
   * Liest die gespeicherten Staende des gewaehlten Kontos und zeigt den neuesten.
   */
  private void ladeGespeichert()
  {
    if (this.closed || this.speicher == null || this.speicherFehler != null || this.table == null || this.staende == null)
      return;
    try
    {
      this.staende.removeAll();
      this.table.removeAll();
      setSumme("");
      setGewinnText("");
      this.anzahlStaende = 0;
      this.gezeigterStand = null;
      this.verteilung.setze(new ArrayList<Position>());
      if (this.aktDepot == null)
        return;
      List<StandInfo> list = this.speicher.staende(this.aktDepot.getId());
      this.anzahlStaende = list.size();
      for (StandInfo s : list)
        this.staende.addItem(s);
      aktualisiereEntwicklung();
      if (list.size() == 0)
      {
        setStatus(this.seite == Seite.CSV ? "Noch nichts importiert. Mit \"CSV importieren ...\" liest du die Datei von " + csvName() + " ein."
            : "Noch kein Stand gespeichert. Mit \"Abrufen und speichern\" holst du den ersten.");
        return;
      }
      StandInfo zeige = list.get(0);
      for (StandInfo si : list)
      {
        if (DepotSpeicher.istEchterAbruf(si.getQuelle()))
        {
          zeige = si;
          break;
        }
      }
      zeigeStand(zeige);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to load saved states", e);
      setStatus("Die gespeicherten St\u00e4nde konnten nicht gelesen werden: " + e.getMessage());
    }
  }

  /**
   * Zeigt einen gespeicherten Stand in der Positionstabelle.
   */
  private void zeigeStand(StandInfo stand)
  {
    this.gezeigterStand = stand;
    try
    {
      List<Position> alle = this.speicher.positionen(stand);
      // Das Bargeld steht nicht in der Liste und in keinem Diagramm; es erscheint neben dem Gesamtwert.
      List<Position> list = Klassen.ohneBargeld(alle);
      // Nach Anlageklasse (ETFs, Aktien ...), darin nach Kurswert
      Klassen.sortiere(list);
      Auswertung.setzeAnteile(list);
      Auswertung.setzeEinstand(list);
      this.table.removeAll();
      for (Position p : list)
        this.table.addItem(p);
      zeigeSumme(stand.getSummeOhneBargeld(), stand.getWaehrung(), list, stand.getBargeld());
      if (this.seiteFlex)
        setGewinnText("");
      else
        zeigeGewinn(list);
      this.verteilung.setze(list);
      Tabellen.spaltenAnpassen(this.folder);
      DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Application.getConfig().getLocale());
      int n = stand.getAnzahl();
      String text;
      if (DepotSpeicher.QUELLE_HAND.equals(stand.getQuelle()))
        text = "Stand von Hand zum " + new TagTextFormatter().format(stand.getTag()) + " (eingetragen am " + df.format(stand.getAbgerufen())
            + "): nur die Summe, keine Positionen.";
      else if (this.seiteFlex)
      {
        int rest = alle.size() - list.size();
        int echt = list.size();
        text = "Stand zum " + new TagTextFormatter().format(stand.getTag()) + ", abgerufen am " + df.format(stand.getAbgerufen()) + ": " + echt
            + (echt == 1 ? " Position" : " Positionen") + (rest > 0 ? ", dazu Bargeld und Abgrenzungen (nicht in der Liste und in keinem Diagramm)" : "")
            + (echt == 0 && rest == 0 ? " (nur das Nettoverm\u00f6gen ist gespeichert)" : "")
            + ". Werte in Fremdw\u00e4hrung sind mit dem Kurs von IBKR zum Berichtstag in Euro umgerechnet.";
      }
      else if (this.seite == Seite.CSV)
      {
        int papiere = list.size();
        text = "Stand zum " + new TagTextFormatter().format(stand.getTag()) + ", berechnet am " + df.format(stand.getAbgerufen()) + ": " + papiere
            + (papiere == 1 ? " Position" : " Positionen") + (papiere < alle.size() ? " plus Cash (steht nicht in der Liste und in keinem Diagramm)" : "")
            + (papiere == 0 && alle.size() == 0 ? " (nur die Summe ist gespeichert, ohne Positionen)" : "")
            + (stand.getOhneKurs() > 0 ? ", " + stand.getOhneKurs() + " ohne Kurs" : "")
            + ". Bestand und Bargeld sind aus den importierten Zeilen gerechnet, Kurse siehe Spalte Hinweis.";
      }
      else if (DepotSpeicher.QUELLE_NACHTRAG.equals(stand.getQuelle()))
        text = "Nachtrag zum " + new TagTextFormatter().format(stand.getTag()) + " (berechnet am " + df.format(stand.getAbgerufen()) + "): "
            + n + " Position(en), Kurs vorhanden bei " + (n - stand.getOhneKurs()) + " von " + n
            + ". Rechnerisch aus den Abrechnungen, Kurse siehe Spalte Kursart.";
      else
        text = "Stand vom " + df.format(stand.getAbgerufen()) + ": " + n + " Position(en), Kurs vorhanden bei "
            + (n - stand.getOhneKurs()) + " von " + n + ". Quelle: " + stand.getQuelle() + ".";
      setStatus(text);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to show saved state", e);
      setStatus("Der Stand konnte nicht angezeigt werden: " + e.getMessage());
    }
  }

  /**
   * Traegt einen Stand von Hand ein (Tag und Summe in Euro) und laedt die Liste neu.
   */
  private void handEintragen() throws ApplicationException
  {
    if (this.speicher == null || this.speicherFehler != null || this.aktDepot == null)
      throw new ApplicationException("Es ist kein Depot mit Speicher gew\u00e4hlt.");
    Date tag = (Date) this.handTag.getValue();
    if (tag == null)
      throw new ApplicationException("Bitte den Tag eintragen.");
    if (tag.after(new Date()))
      throw new ApplicationException("Der Tag liegt in der Zukunft.");
    BigDecimal summe = Betrag.lese((String) this.handSumme.getValue());
    if (summe == null || summe.signum() < 0)
      throw new ApplicationException("Bitte die Summe in Euro als Zahl eintragen, zum Beispiel 12345,67.");
    try
    {
      StandInfo si = this.speicher.speichernHand(this.aktDepot.getId(), tag, summe);
      if (si == null)
        throw new ApplicationException("F\u00fcr diesen Tag gibt es schon einen echten Abruf. Er gilt; ein Stand von Hand w\u00fcrde ihn nicht ersetzen.");
      this.handSumme.setValue("");
      ladeGespeichert();
      setStatus("Stand von Hand zum " + new TagTextFormatter().format(si.getTag()) + " gespeichert: " + ZahlFormatter.zahl(si.getSumme(), 2) + " EUR.");
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to save manual state", e);
      throw new ApplicationException("Der Stand konnte nicht gespeichert werden: " + e.getMessage());
    }
  }

  /**
   * Loescht den markierten Stand, wenn er ein Nachtrag oder von Hand eingetragen ist. Ein echter Abruf bleibt immer.
   */
  private void standLoeschen() throws ApplicationException
  {
    if (this.speicher == null || this.speicherFehler != null || this.staende == null)
      return;
    Object sel = this.staende.getSelection();
    if (!(sel instanceof StandInfo))
      throw new ApplicationException("Bitte erst einen Stand in der Liste markieren.");
    StandInfo si = (StandInfo) sel;
    if (DepotSpeicher.istEchterAbruf(si.getQuelle()))
      throw new ApplicationException("Ein echter Abruf wird nicht gel\u00f6scht. Nur Nachtr\u00e4ge und Best\u00e4nde von Hand lassen sich l\u00f6schen.");
    try
    {
      YesNoDialog d = new YesNoDialog(YesNoDialog.POSITION_CENTER);
      d.setTitle("Stand l\u00f6schen");
      d.setText("Den Stand vom " + new TagTextFormatter().format(si.getTag()) + " (" + si.getQuelle() + ") wirklich l\u00f6schen?");
      Boolean ja = (Boolean) d.open();
      if (ja == null || !ja.booleanValue())
        return;
      this.speicher.standLoeschen(si.getId());
      ladeGespeichert();
      setStatus("Stand vom " + new TagTextFormatter().format(si.getTag()) + " gel\u00f6scht.");
    }
    catch (OperationCanceledException e)
    {
      // abgebrochen
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to delete state", e);
      throw new ApplicationException("Der Stand konnte nicht gel\u00f6scht werden: " + e.getMessage());
    }
  }

  /**
   * Loescht das markierte Papier aus dem gewaehlten Depot (mit Rueckfrage, die nennt, was entfernt wird).
   */
  private void papierLoeschen() throws ApplicationException
  {
    if (this.speicher == null || this.speicherFehler != null || this.table == null || this.aktDepot == null)
      return;
    Object sel = this.table.getSelection();
    if (!(sel instanceof Position))
      throw new ApplicationException("Bitte erst ein Papier in der Liste markieren.");
    Position p = (Position) sel;
    if (Klassen.istBargeldName(p.getName()))
      throw new ApplicationException("Bargeld ist kein Papier. Das ganze Depot leerst du mit \"Depot leeren ...\".");
    String meldung = Loeschen.papier(this.speicher, this.aktDepot.getId(), Klassen.schluessel(p), p.getName());
    if (meldung != null)
      nachLoeschen(meldung);
  }

  /**
   * Leert das gewaehlte Depot (mit Rueckfrage, die nennt, was entfernt wird).
   */
  private void depotLeeren() throws ApplicationException
  {
    if (this.speicher == null || this.speicherFehler != null || this.aktDepot == null)
      return;
    String meldung = Loeschen.depot(this.speicher, this.aktDepot);
    if (meldung != null)
      nachLoeschen(meldung);
  }

  /** Liest nach einem Loeschen alles neu, was das Depot zeigt, und nennt das Ergebnis in der Statuszeile. */
  private void nachLoeschen(String meldung)
  {
    ladeGespeichert();
    if (this.kurse != null)
      this.kurse.aktualisiere();
    if (this.nachtrag != null)
      this.nachtrag.aktualisiere();
    if (meldung != null)
      setStatus(meldung);
  }

  /** @return der Name der Bank des gewaehlten CSV-Depots, sonst "der Bank". */
  private String csvName()
  {
    CsvQuelle q = this.aktDepot != null ? CsvQuelle.fuer(this.aktDepot.getId()) : null;
    return q != null ? q.getName() : "der Bank";
  }

  /**
   * Zeigt den Gesamtwert (ohne Bargeld) und, wenn es welches gibt, das Bargeld daneben.
   * @param sum die Summe der Papiere ohne Bargeld.
   * @param waehrung die Waehrung.
   * @param list die gezeigten Positionen.
   * @param bargeld das Bargeld des Standes oder null, wenn es sich nicht trennen laesst.
   */
  private void zeigeSumme(BigDecimal sum, String waehrung, List<Position> list, BigDecimal bargeld)
  {
    if (sum != null && waehrung != null)
    {
      String text = ZahlFormatter.zahl(sum, 2) + " " + waehrung;
      if (bargeld != null && bargeld.signum() != 0)
      {
        if (this.seiteFlex)
          text += "   (Nettoverm\u00f6gen " + ZahlFormatter.zahl(sum.add(bargeld), 2) + " " + waehrung + ", davon Bargeld und Abgrenzungen "
              + ZahlFormatter.zahl(bargeld, 2) + " " + waehrung + ")";
        else
          text += "   (ohne Cash " + ZahlFormatter.zahl(bargeld, 2) + " " + waehrung + ")";
      }
      setSumme(text);
    }
    else if (list.size() == 0)
      setSumme("");
    else
      setSumme("keine Summe (Werte fehlen oder die W\u00e4hrungen sind gemischt)");
  }

  /**
   * Zeigt unter dem Gesamtwert den Einstandswert und den Gewinn. Es zaehlen nur Positionen, bei denen die Bank einen
   * Einstandskurs geliefert hat und die Einheit eindeutig ist; die Zeile sagt, bei wie vielen von allen.
   * Die Einstandswerte der Positionen muessen vorher mit {@link Auswertung#setzeEinstand(List)} berechnet sein.
   */
  private void zeigeGewinn(List<Position> list)
  {
    if (list.size() == 0)
    {
      setGewinnText("");
      return;
    }
    int n = Auswertung.mitEinstandskurs(list);
    Auswertung.GewinnSumme gs = Auswertung.gewinnSumme(list);
    if (n == 0)
      setGewinnText("Einstandskurs: in diesem Stand nicht vorhanden.");
    else if (gs == null)
      setGewinnText("Einstandskurs bei " + n + " von " + list.size() + " Positionen, aber der Gewinn ist nicht berechenbar (Einheit oder W\u00e4hrung unklar).");
    else
    {
      String w = " " + gs.waehrung;
      setGewinnText("Einstandswert " + ZahlFormatter.zahl(gs.einstandswert, 2) + w + ", Gewinn/Verlust "
          + vorzeichen(gs.gewinn) + w + (gs.gewinnProzent != null ? " (" + vorzeichen(gs.gewinnProzent) + " %)" : "")
          + " \u2013 bei " + gs.anzahl + " von " + gs.von + " Positionen mit Einstandskurs.");
    }
  }

  static String vorzeichen(BigDecimal b)
  {
    return (b.signum() > 0 ? "+" : "") + ZahlFormatter.zahl(b, 2);
  }

  private void setGewinnText(String text)
  {
    if (this.gewinnZeile == null || this.gewinnZeile.isDisposed())
      return;
    this.gewinnZeile.setText(text == null ? "" : text);
    this.gewinnZeile.getParent().layout();
  }

  private void setSumme(String text)
  {
    if (this.gesamt == null || this.gesamt.isDisposed())
      return;
    this.gesamt.setText((this.seiteFlex ? "Papiere:  " : "Gesamtwert:  ") + (text == null || text.length() == 0 ? "noch kein Stand" : text));
    this.gesamt.getParent().layout();
  }

  private static int kontoId(Konto k) throws RemoteException
  {
    return Integer.parseInt(k.getID());
  }

  /**
   * Filter: aktive Online-Konten, die als Depot eingetragen sind.
   */
  private final static KontoFilter DEPOT_ONLINE = new KontoFilter()
  {
    public boolean accept(Konto k) throws RemoteException
    {
      return KontoFilter.ONLINE.accept(k) && istDepot(k);
    }
  };

  private static boolean istDepot(Konto k) throws RemoteException
  {
    KontoType type = KontoType.find(k.getAccountType());
    return type == KontoType.WERTPAPIERDEPOT || type == KontoType.FONDSDEPOT;
  }

  private boolean hatDepotkonto()
  {
    try
    {
      DBIterator list = Settings.getDBService().createList(Konto.class);
      while (list.hasNext())
      {
        Konto k = (Konto) list.next();
        if (DEPOT_ONLINE.accept(k))
          return true;
      }
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to check depot accounts: " + e.getMessage());
    }
    return false;
  }

  /**
   * Beschreibt ein Konto fuer die Anzeige. Die Nummer wird bis auf die letzten drei Stellen verdeckt.
   */
  private static String beschreibe(Konto k, String depotnummer) throws RemoteException
  {
    return beschreibe(k, depotnummer, null);
  }

  private static String beschreibe(Konto k, String depotnummer, String unter) throws RemoteException
  {
    KontoType type = KontoType.find(k.getAccountType());
    String art = type != null ? type.getName() : "keine Angabe";
    String nr = (depotnummer != null && depotnummer.trim().length() > 0) ? depotnummer.trim() : k.getKontonummer();
    String uk = (depotnummer != null && depotnummer.trim().length() > 0) ? unter : k.getUnterkonto();
    StringBuilder sb = new StringBuilder();
    sb.append(k.getBezeichnung() != null ? k.getBezeichnung() : "Konto");
    sb.append(" (Art: ").append(art);
    sb.append(", Nummer ").append(verdecke(nr));
    sb.append(", Unterkonto ").append(uk != null && uk.length() > 0 ? "\"" + uk + "\"" : "leer");
    sb.append(")");
    return sb.toString();
  }

  /**
   * Haengt bei bekannten Bankmeldungen einen Hinweis an.
   */
  private static String erklaere(String fehler)
  {
    if (fehler == null)
      return "unbekannt";
    String low = fehler.toLowerCase();
    if (fehler.indexOf("9380") >= 0 || low.indexOf("nicht zul") >= 0 || low.indexOf("berechtigung") >= 0)
      return fehler + " (Die Bank lehnt dieses Konto f\u00fcr den Depotabruf ab. Pr\u00fcfe, ob das gew\u00e4hlte Konto wirklich das Depot ist, "
          + "und ob die Nummer samt Unterkonto zu dem passt, was die Bank f\u00fchrt.)";
    return fehler;
  }

  /** Vergleicht zwei Angaben; leer und null gelten als gleich, fuehrende Nullen zaehlen nicht. */
  private static boolean gleich(String a, String b)
  {
    String x = a == null ? "" : a.trim().replaceFirst("^0+", "");
    String y = b == null ? "" : b.trim().replaceFirst("^0+", "");
    return x.equals(y);
  }

  private static String verdecke(String s)
  {
    if (s == null || s.length() == 0)
      return "leer";
    if (s.length() <= 3)
      return "***";
    return "..." + s.substring(s.length() - 3) + " (" + s.length() + " Stellen)";
  }

  /**
   * @see de.willuhn.jameica.gui.AbstractView#unbind()
   */
  public void unbind() throws ApplicationException
  {
    this.closed = true;
    if (this.kurse != null)
      this.kurse.schliessen();
  }

  /**
   * Zeigt die Kontenliste, die die Bank an Hibiscus gemeldet hat.
   */
  private void zeigeDiagnose() throws ApplicationException
  {
    Konto k = this.aktKonto;
    if (k == null)
      throw new ApplicationException("Bitte w\u00e4hle ein Depotkonto aus.");
    try
    {
      String nummer = (String) this.depotnummer.getValue();
      String text = "Gew\u00e4hlt: " + beschreibe(k, nummer) + "\n\n" + UpdDiagnose.lese(k);
      this.diagnose.setValue(text);
    }
    catch (RemoteException re)
    {
      Logger.error("hibiscus.depot: diagnose failed", re);
      throw new ApplicationException("Die Diagnose konnte nicht erstellt werden: " + re.getMessage());
    }
  }

  /**
   * Startet den Abruf ueber die Hibiscus-Synchronisierung. Das Ergebnis wird gespeichert und angezeigt.
   */
  private void startAbruf() throws ApplicationException
  {
    if (this.running)
      throw new ApplicationException("Der Abruf l\u00e4uft noch.");

    Konto k = this.aktKonto;
    if (k == null)
      throw new ApplicationException("Bitte w\u00e4hle ein Depotkonto aus.");

    String nummer = (String) this.depotnummer.getValue();
    String unter = (String) this.unterkonto.getValue();
    String hinweis = null;

    // Ohne eigene Eingabe: Adresse des Depots aus der Kontenliste der Bank nehmen, wenn sie vom Hibiscus-Konto abweicht.
    if (nummer == null || nummer.trim().length() == 0)
    {
      try
      {
        List<String[]> eintraege = UpdDiagnose.depotEintraege(k);
        boolean passt = false;
        for (String[] e : eintraege)
        {
          if (gleich(e[0], k.getKontonummer()) && gleich(e[1], k.getUnterkonto()))
            passt = true;
        }
        if (!passt && eintraege.size() == 1)
        {
          nummer = eintraege.get(0)[0];
          unter = eintraege.get(0)[1];
          hinweis = "Die Bank f\u00fchrt das Depot unter Nummer " + UpdDiagnose.verdecke(nummer)
              + ", Unterkonto " + (unter != null ? "\"" + unter + "\"" : "leer")
              + ". Diese Angabe wird statt der Angabe des Hibiscus-Kontos verwendet.";
          Logger.info("hibiscus.depot: using depot address from bank account list");
        }
        else if (!passt && eintraege.size() > 1)
        {
          hinweis = "Die Bank meldet mehrere Depots. Trage Depotnummer und Unterkonto von Hand ein (Knopf Diagnose zeigt sie).";
        }
      }
      catch (Exception e)
      {
        Logger.warn("hibiscus.depot: unable to read account list: " + e.getMessage());
      }
    }

    try
    {
      KontoType type = KontoType.find(k.getAccountType());
      if (type != null && type != KontoType.WERTPAPIERDEPOT && type != KontoType.FONDSDEPOT
          && (nummer == null || nummer.trim().length() == 0))
      {
        throw new ApplicationException("Das gew\u00e4hlte Konto ist als \"" + type.getName() + "\" eingetragen, nicht als Depot. "
            + "W\u00e4hle das Depotkonto oder trage die Depotnummer ein.");
      }
      String info = beschreibe(k, nummer, unter) + (hinweis != null ? " " + hinweis : "");
      this.abrufInfo = info;
      Logger.info("hibiscus.depot: fetch for " + info);
    }
    catch (RemoteException re)
    {
      throw new ApplicationException("Das Konto konnte nicht gelesen werden: " + re.getMessage());
    }

    try
    {
      BeanService bs = Application.getBootLoader().getBootable(BeanService.class);
      SynchronizeEngine engine = bs.get(SynchronizeEngine.class);
      final Class<DepotSyncJob> type = DepotSyncJob.class;
      SynchronizeBackend backend = engine.getBackend(type, k);
      SynchronizeJob job = backend.create(type, k);
      job.setContext(SynchronizeJob.CTX_ENTITY, k);
      job.setContext(DepotSyncJob.CTX_DEPOTNUMMER, nummer);
      job.setContext(DepotSyncJob.CTX_UNTERKONTO, unter);
      final int kontoId = kontoId(k);
      job.setContext(DepotSyncJob.CTX_LISTENER, new DepotAbrufListener()
      {
        public void abrufBeendet(ProbeErgebnis ergebnis)
        {
          resultDelivered = true;
          verarbeite(kontoId, ergebnis);
        }
      });

      this.running = true;
      this.resultDelivered = false;
      this.probe.setEnabled(false);
      setStatus("Abruf l\u00e4uft f\u00fcr " + beschreibe(k, nummer, unter) + ". Meldungen der Bank siehe Statuszeile unten."
          + (hinweis != null ? " " + hinweis : ""));

      SynchronizeSession session = backend.execute(Arrays.asList(job));
      watch(session);
    }
    catch (ApplicationException ae)
    {
      abgeschlossen();
      throw ae;
    }
    catch (OperationCanceledException oce)
    {
      abgeschlossen();
      setStatus("Abgebrochen.");
    }
    catch (Exception e)
    {
      abgeschlossen();
      Logger.error("hibiscus.depot: unable to start depot fetch", e);
      Application.getMessagingFactory().sendMessage(new StatusBarMessage("Der Depotabruf konnte nicht gestartet werden.", StatusBarMessage.TYPE_ERROR));
      setStatus("Der Depotabruf konnte nicht gestartet werden: " + e.getMessage());
    }
  }

  /**
   * Beobachtet die Sitzung. Endet sie ohne Ergebnis (Fehler, Abbruch vor dem Auftrag), geben wir den Knopf wieder frei.
   */
  private void watch(final SynchronizeSession session)
  {
    Thread t = new Thread(new Runnable()
    {
      public void run()
      {
        try
        {
          // Hoechstens 20 Minuten warten (TAN-Eingabe kann dauern).
          for (int i = 0; i < 1200 && !closed; ++i)
          {
            Thread.sleep(1000L);
            int s = session.getStatus();
            if (s == ProgressMonitor.STATUS_DONE || s == ProgressMonitor.STATUS_ERROR || s == ProgressMonitor.STATUS_CANCEL)
              break;
          }
          // Dem Listener kurz Zeit geben, falls er gerade noch laeuft.
          Thread.sleep(1500L);
          if (!resultDelivered && !closed)
          {
            List<String> errors = session.getErrors();
            String detail = (errors != null && errors.size() > 0) ? " " + errors.get(0) : "";
            zeigeText("Der Abruf wurde ohne Ergebnis beendet (Fehler oder Abbruch)." + detail
                + " Die Meldung steht in der Statuszeile unten und im Hibiscus-Protokoll.");
          }
        }
        catch (Throwable ignore)
        {
          // Beobachter ist nur eine Hilfe.
        }
        finally
        {
          abgeschlossen();
        }
      }
    }, "hibiscus.depot.watch");
    t.setDaemon(true);
    t.start();
  }

  private void abgeschlossen()
  {
    this.running = false;
    if (this.closed)
      return;
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (!closed && probe != null)
            probe.setEnabled(true);
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  private void setStatus(String text)
  {
    this.status.setValue(text);
  }

  private void zeigeText(final String text)
  {
    if (this.closed)
      return;
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (!closed)
            setStatus(text);
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  /**
   * Verarbeitet das Ergebnis eines Abrufs. Wird aus dem Hintergrund aufgerufen. Gespeichert wird auch dann,
   * wenn das Fenster inzwischen geschlossen wurde. Liefert die Bank keine Position, wird nichts gespeichert,
   * damit ein guter Stand desselben Tages nicht durch einen leeren ersetzt wird.
   */
  private void verarbeite(int kontoId, ProbeErgebnis ergebnis)
  {
    StandInfo gespeichert = null;
    String speicherProblem = null;
    this.saldoInfo = null;
    if (ergebnis.isOk() && ergebnis.getPositionen().size() > 0)
    {
      if (this.speicher == null || this.speicherFehler != null)
      {
        speicherProblem = "Der Speicher ist nicht verf\u00fcgbar" + (this.speicherFehler != null ? ": " + this.speicherFehler : ".");
      }
      else
      {
        try
        {
          Date bankZeit = ergebnis.getPositionen().get(0).getStichtag();
          gespeichert = this.speicher.speichern(kontoId, new Date(), bankZeit, "FinTS", ergebnis.getPositionen());
          this.saldoInfo = setzeSaldo(kontoId, gespeichert);
        }
        catch (Exception e)
        {
          Logger.error("hibiscus.depot: unable to save state", e);
          speicherProblem = e.getMessage();
        }
      }
    }
    zeigeErgebnis(ergebnis, gespeichert, speicherProblem);
  }

  /**
   * Setzt den Saldo des Hibiscus-Kontos auf den Depotwert, wenn das eingestellt ist. Es entsteht keine Buchung; nur
   * das Feld Saldo des Kontos (und sein Datum) wird geschrieben. Das geschieht nur bei vollstaendiger Summe in Euro.
   * @return ein Hinweis fuer die Statuszeile oder null, wenn die Einstellung aus ist.
   */
  private String setzeSaldo(int kontoId, StandInfo stand)
  {
    if (!Einstellungen.saldoSetzen())
      return null;
    if (stand.getSumme() == null || !"EUR".equals(stand.getWaehrung()) || stand.getOhneKurs() > 0)
      return "Saldo nicht gesetzt: Die Summe ist unvollst\u00e4ndig (fehlende Kurse oder gemischte W\u00e4hrungen).";
    try
    {
      Konto k = (Konto) Settings.getDBService().createObject(Konto.class, String.valueOf(kontoId));
      String kw = k.getWaehrung();
      if (kw != null && kw.length() > 0 && !"EUR".equalsIgnoreCase(kw))
        return "Saldo nicht gesetzt: Das Konto f\u00fchrt die W\u00e4hrung " + kw + ".";
      k.setSaldo(stand.getSumme().doubleValue());
      k.store();
      return "Saldo des Kontos auf " + ZahlFormatter.zahl(stand.getSumme(), 2) + " EUR gesetzt.";
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to set account balance", e);
      return "Der Saldo konnte nicht gesetzt werden: " + e.getMessage();
    }
  }

  /**
   * Zeigt das Ergebnis an. Wird aus dem Hintergrund aufgerufen.
   */
  private void zeigeErgebnis(final ProbeErgebnis ergebnis, final StandInfo gespeichert, final String speicherProblem)
  {
    if (this.closed)
      return;
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (closed)
            return;
          try
          {
            if (ergebnis.isAbgebrochen())
            {
              setStatus("Abgebrochen.");
              return;
            }
            if (!ergebnis.isOk())
            {
              table.removeAll();
              String fehler = erklaere(ergebnis.getFehler()).replace("\r", " ").replace("\n", " | ");
              setStatus("Fehler: " + fehler);
              diagnose.setValue("Abruf f\u00fcr: " + abrufInfo + "\n\nAntwort der Bank: " + fehler
                  + "\n\nMit dem Knopf Diagnose siehst du, welche Konten die Bank gemeldet hat.");
              return;
            }

            List<Position> list = ergebnis.getPositionen();
            int n = list.size();
            if (n == 0)
            {
              setStatus("Die Bank hat keine Positionen geliefert. Es wurde nichts gespeichert.");
              return;
            }

            if (gespeichert != null)
            {
              ladeGespeichert();
              if (kurse != null)
                kurse.aktualisiere();
              setStatus("Gespeichert: " + n + " Position(en), Kurs vorhanden bei " + (n - ergebnis.getAnzahlOhneKurs()) + " von " + n
                  + ", Einstandskurs bei " + Auswertung.mitEinstandskurs(list) + " von " + n + "."
                  + (saldoInfo != null ? " " + saldoInfo : ""));
              return;
            }

            // Nicht gespeichert: Ergebnis trotzdem zeigen, damit nichts verloren wirkt.
            List<Position> ohne = Klassen.ohneBargeld(list);
            Auswertung.setzeAnteile(ohne);
            Auswertung.setzeEinstand(ohne);
            table.removeAll();
            for (Position p : ohne)
              table.addItem(p);
            zeigeSumme(Auswertung.summe(ohne), Auswertung.waehrung(ohne), ohne, Auswertung.bargeld(list, Auswertung.waehrung(list)));
            zeigeGewinn(ohne);
            verteilung.setze(ohne);
            Tabellen.spaltenAnpassen(folder);
            setStatus(n + " Position(en) erhalten, aber nicht gespeichert: " + speicherProblem);
          }
          catch (RemoteException re)
          {
            Logger.error("hibiscus.depot: unable to show result", re);
            setStatus("Das Ergebnis konnte nicht angezeigt werden.");
          }
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  /**
   * Formatiert Zahlen mit festen Nachkommastellen im Landesformat. Leer bleibt leer.
   */
  static class ZahlFormatter implements Formatter
  {
    private final int digits;

    ZahlFormatter(int digits)
    {
      this.digits = digits;
    }

    public String format(Object o)
    {
      if (!(o instanceof BigDecimal))
        return "";
      return zahl((BigDecimal) o, this.digits);
    }

    /** Formatiert eine Zahl im Landesformat mit mindestens zwei (hoechstens digits) Nachkommastellen. */
    static String zahl(BigDecimal b, int digits)
    {
      NumberFormat nf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
      nf.setMinimumFractionDigits(Math.min(2, digits));
      nf.setMaximumFractionDigits(digits);
      return nf.format(b);
    }
  }

  /** Zeigt einen Betrag mit seiner Waehrung, z.B. "104,50 USD"; mit Vorzeichen bei Gewinnen ("+57,50 USD"). Leer bleibt leer. */
  static class WaehrungsBetragFormatter implements Formatter
  {
    private final int digits;
    private final boolean mitVorzeichen;

    WaehrungsBetragFormatter(int digits)
    {
      this(digits, false);
    }

    WaehrungsBetragFormatter(int digits, boolean mitVorzeichen)
    {
      this.digits = digits;
      this.mitVorzeichen = mitVorzeichen;
    }

    public String format(Object o)
    {
      if (!(o instanceof WaehrungsBetrag))
        return "";
      WaehrungsBetrag b = (WaehrungsBetrag) o;
      return (this.mitVorzeichen && b.getZahl().signum() > 0 ? "+" : "") + ZahlFormatter.zahl(b.getZahl(), this.digits) + " " + b.getWaehrung();
    }
  }

  /** Zeigt einen Gewinn oder Verlust in Euro mit Vorzeichen bei Gewinnen, z.B. "+53,90". Leer bleibt leer. */
  static class GewinnFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof BigDecimal))
        return "";
      return vorzeichen((BigDecimal) o);
    }
  }

  /**
   * Zeigt den Bestand; bei Optionen mit Kontraktfaktor die Kontrakte und in Klammern die Stueckzahl, z.B. "-1 (= -100 Stueck)".
   * Ohne Faktor wie die uebrigen Bestaende. Leer bleibt leer.
   */
  static class BestandFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof BestandAnzeige))
        return "";
      BestandAnzeige b = (BestandAnzeige) o;
      if (!b.hatFaktor())
        return ZahlFormatter.zahl(b.getStueck(), 4);
      return ZahlFormatter.zahl(b.getStueck(), 4) + " (= " + ZahlFormatter.zahl(b.getGesamt(), 4) + " St\u00fcck)";
    }
  }

  /**
   * Zeigt eine Zahl in Prozent mit Vorzeichen bei Gewinnen, z.B. "+5,25 %". Leer bleibt leer.
   */
  static class ProzentFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof BigDecimal))
        return "";
      return vorzeichen((BigDecimal) o) + " %";
    }
  }

  /**
   * Zeigt den Anteil in Prozent mit einem kleinen Balken aus Blockzeichen (ein Block je fuenf Prozent, gerundet).
   */
  static class AnteilFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof BigDecimal))
        return "";
      BigDecimal p = (BigDecimal) o;
      int blocks = Math.max(0, Math.min(20, p.divide(new BigDecimal(5), 0, java.math.RoundingMode.HALF_UP).intValue()));
      StringBuilder sb = new StringBuilder(ZahlFormatter.zahl(p, 2)).append(" %");
      if (blocks > 0)
        sb.append("  ");
      for (int i = 0; i < blocks; ++i)
        sb.append('\u2588');
      return sb.toString();
    }
  }

  /**
   * Formatiert Datum und Uhrzeit. Leer bleibt leer.
   */
  /** Zeigt einen Tag im Format yyyy-MM-dd im Landesformat, z.B. 30.11.2026. */
  static class TagTextFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (o == null)
        return "";
      try
      {
        Date d = new java.text.SimpleDateFormat("yyyy-MM-dd").parse(o.toString());
        return DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale()).format(d);
      }
      catch (java.text.ParseException e)
      {
        return o.toString();
      }
    }
  }

  static class DatumFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof Date))
        return "";
      return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Application.getConfig().getLocale()).format((Date) o);
    }
  }
}
