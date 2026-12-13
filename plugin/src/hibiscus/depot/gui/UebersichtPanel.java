package hibiscus.depot.gui;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.DepotStand;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Uebersicht;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Seite "Alle Depots": Gesamtwert aller Depots, eine Zeile je Depot, die Papiere aller Depots zusammengefasst,
 * die Verteilung nach Papier und nach Depot, die Entwicklung, der Kursverlauf und die Balken. Es zaehlt von jedem Depot
 * der neueste gespeicherte Abruf; ein Depot ohne Stand oder in fremder Waehrung steht mit Hinweis da und zaehlt nicht mit.
 */
public class UebersichtPanel
{
  private final Composite comp;
  private final DepotSpeicher speicher;
  private final Consumer<Depot> oeffneDepot;
  private final Runnable platzhalterAnlegen;
  private final Label gesamt;
  private final Label gewinnZeile;
  private final Label hinweise;
  private final TabFolder folder;
  private final TablePart depotTabelle;
  private final TablePart papierTabelle;
  private final TortePart torteWert;
  private final TortePart torteDepot;
  private final EntwicklungTab entwicklung;
  private final KursverlaufTab kursverlauf;
  private final BalkenTab balken;
  private final Map<Integer, Runnable> hooks = new HashMap<Integer, Runnable>();
  private int kursverlaufIndex = -1;

  /**
   * @param parent das Element, in das die Seite kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher.
   * @param oeffneDepot wird mit dem Depot aufgerufen, dessen Zeile doppelt angeklickt wurde.
   * @param platzhalterAnlegen legt die Platzhalter-Depots an und laedt die Auswahl neu.
   */
  public UebersichtPanel(Composite parent, DepotSpeicher speicher, Consumer<Depot> oeffneDepot, Runnable platzhalterAnlegen)
  {
    this.speicher = speicher;
    this.oeffneDepot = oeffneDepot;
    this.platzhalterAnlegen = platzhalterAnlegen;

    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));

    this.gesamt = Tabellen.grossesLabel(this.comp);
    this.gewinnZeile = new Label(this.comp, SWT.NONE);
    this.gewinnZeile.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    this.hinweise = new Label(this.comp, SWT.WRAP);
    GridData hd = new GridData(GridData.FILL_HORIZONTAL);
    hd.widthHint = 400;
    this.hinweise.setLayoutData(hd);

    Container knoepfe = new SimpleContainer(this.comp);
    ButtonArea buttons = new ButtonArea();
    buttons.addButton("Aktualisieren", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        aktualisiere();
      }
    });
    buttons.addButton("Platzhalter f\u00fcr Interactive Brokers und Trade Republic anlegen", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (UebersichtPanel.this.platzhalterAnlegen != null)
          UebersichtPanel.this.platzhalterAnlegen.run();
      }
    });
    knoepfe.addButtonArea(buttons);

    this.folder = new TabFolder(this.comp, SWT.NONE);
    this.folder.setLayoutData(new GridData(GridData.FILL_BOTH));
    this.folder.addListener(SWT.Selection, new Listener()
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

    TabGroup tabDepots = new TabGroup(this.folder, "Depots", true);
    this.depotTabelle = new TablePart(new ArrayList<Uebersicht.Zeile>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (context instanceof Uebersicht.Zeile && UebersichtPanel.this.oeffneDepot != null)
          UebersichtPanel.this.oeffneDepot.accept(((Uebersicht.Zeile) context).getDepot());
      }
    });
    this.depotTabelle.setSummary(false);
    this.depotTabelle.addColumn("Depot", "name");
    this.depotTabelle.addColumn("Bank", "bank");
    this.depotTabelle.addColumn("Quelle", "quelle");
    this.depotTabelle.addColumn("Stand vom", "abgerufen", new DepotView.DatumFormatter());
    this.depotTabelle.addColumn("Wert", "wert", new DepotView.ZahlFormatter(2));
    this.depotTabelle.addColumn("W\u00e4hrung", "waehrung");
    this.depotTabelle.addColumn("Anteil", "anteil", new DepotView.AnteilFormatter());
    this.depotTabelle.addColumn("Positionen", "anzahl");
    this.depotTabelle.addColumn("Hinweis", "hinweis");
    tabDepots.addText("Doppelklick auf eine Zeile \u00f6ffnet das Depot.", true);
    tabDepots.addPart(this.depotTabelle);

    TabGroup tabPapiere = new TabGroup(this.folder, "Papiere", true);
    this.papierTabelle = new TablePart(new ArrayList<Position>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (context instanceof Position)
          zeigeKursverlauf(((Position) context).getIsin());
      }
    });
    this.papierTabelle.setSummary(false);
    this.papierTabelle.addColumn("ISIN", "isin");
    this.papierTabelle.addColumn("WKN", "wkn");
    this.papierTabelle.addColumn("Bezeichnung", "name");
    this.papierTabelle.addColumn("Bestand", "stueck", new DepotView.ZahlFormatter(4));
    this.papierTabelle.addColumn("Kurswert", "wert", new DepotView.ZahlFormatter(2));
    this.papierTabelle.addColumn("Anteil", "anteil", new DepotView.AnteilFormatter());
    this.papierTabelle.addColumn("Einstandswert", "einstandswert", new DepotView.ZahlFormatter(2));
    this.papierTabelle.addColumn("Gewinn/Verlust", "gewinn", new DepotView.ZahlFormatter(2));
    this.papierTabelle.addColumn("G/V in %", "gewinnProzent", new DepotView.ProzentFormatter());
    this.papierTabelle.addColumn("Depots", "depot");
    this.papierTabelle.addColumn("Kursart", "kursArt");
    tabPapiere.addText("Papiere, die in mehreren Depots liegen, stehen einmal mit der Summe. Doppelklick zeigt den Kursverlauf des Papiers.", true);
    tabPapiere.addPart(this.papierTabelle);

    TabGroup tabTorte = new TabGroup(this.folder, "Verteilung", true);
    this.torteWert = new TortePart();
    tabTorte.addPart(this.torteWert);

    TabGroup tabNachDepot = new TabGroup(this.folder, "Nach Depot", true);
    this.torteDepot = new TortePart();
    tabNachDepot.addPart(this.torteDepot);

    this.entwicklung = new EntwicklungTab(this.folder, speicher, new java.util.function.Supplier<List<Depot>>()
    {
      public List<Depot> get()
      {
        try
        {
          return UebersichtPanel.this.speicher.depots();
        }
        catch (Exception e)
        {
          Logger.error("hibiscus.depot: unable to read depots", e);
          return new ArrayList<Depot>();
        }
      }
    });
    final EntwicklungTab ent = this.entwicklung;
    this.hooks.put(this.folder.getItemCount() - 1, new Runnable()
    {
      public void run()
      {
        ent.aktualisiere();
      }
    });

    this.kursverlauf = new KursverlaufTab(this.folder, speicher);
    this.kursverlaufIndex = this.folder.getItemCount() - 1;
    final KursverlaufTab kv = this.kursverlauf;
    this.hooks.put(this.kursverlaufIndex, new Runnable()
    {
      public void run()
      {
        kv.aktualisiere();
      }
    });

    this.balken = new BalkenTab(this.folder);
    final BalkenTab bt = this.balken;
    this.hooks.put(this.folder.getItemCount() - 1, new Runnable()
    {
      public void run()
      {
        bt.aktualisiere();
      }
    });
  }

  /** @return das Element der Seite. */
  public Composite getComposite()
  {
    return this.comp;
  }

  /**
   * Zeigt den Kursverlauf eines Papiers (Drill-down).
   * @param isin die ISIN.
   */
  public void zeigeKursverlauf(String isin)
  {
    if (this.kursverlauf.waehle(isin) && this.kursverlaufIndex >= 0)
      this.folder.setSelection(this.kursverlaufIndex);
  }

  /**
   * Liest die Staende aller Depots neu und zeigt sie. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    if (this.comp.isDisposed())
      return;
    try
    {
      List<DepotStand> staende = this.speicher.aktuelleStaende();
      Uebersicht u = Uebersicht.berechne(staende, new Date());
      zeige(u);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build overview", e);
      this.gesamt.setText("Gesamtwert:  nicht verf\u00fcgbar");
      this.gewinnZeile.setText("");
      this.hinweise.setText("Die \u00dcbersicht konnte nicht erstellt werden: " + e.getMessage());
    }
    this.comp.layout(true, true);
  }

  private void zeige(Uebersicht u) throws java.rmi.RemoteException
  {
    if (u.getSumme() != null && u.getWaehrung() != null)
      this.gesamt.setText("Gesamtwert:  " + DepotView.ZahlFormatter.zahl(u.getSumme(), 2) + " " + u.getWaehrung() + "   (" + u.getAnzahlInSumme()
          + (u.getAnzahlInSumme() == 1 ? " Depot)" : " Depots)"));
    else
      this.gesamt.setText("Gesamtwert:  noch kein Stand");

    Auswertung.GewinnSumme gs = u.getGewinn();
    if (gs == null)
      this.gewinnZeile.setText("");
    else
    {
      String w = " " + gs.waehrung;
      this.gewinnZeile.setText("Einstandswert " + DepotView.ZahlFormatter.zahl(gs.einstandswert, 2) + w + ", Gewinn/Verlust "
          + DepotView.vorzeichen(gs.gewinn) + w + (gs.gewinnProzent != null ? " (" + DepotView.vorzeichen(gs.gewinnProzent) + " %)" : "")
          + " \u2013 bei " + gs.anzahl + " von " + gs.von + " Positionen mit Einstandskurs.");
    }

    StringBuilder sb = new StringBuilder();
    for (String h : u.getHinweise())
    {
      if (sb.length() > 0)
        sb.append('\n');
      sb.append("\u2022 ").append(h);
    }
    this.hinweise.setText(sb.toString());
    GridData hd = (GridData) this.hinweise.getLayoutData();
    hd.exclude = sb.length() == 0;
    this.hinweise.setVisible(sb.length() > 0);

    this.depotTabelle.removeAll();
    for (Uebersicht.Zeile z : u.getZeilen())
      this.depotTabelle.addItem(z);
    this.papierTabelle.removeAll();
    for (Position p : u.getPapiere())
      this.papierTabelle.addItem(p);
    this.torteWert.setze(u.getPapiere());
    this.torteDepot.setze(u.getProDepot());
    this.balken.setze(u.getPapiere());

    List<KursverlaufTab.Auswahl> auswahl = new ArrayList<KursverlaufTab.Auswahl>();
    for (Position p : u.getPapiere())
    {
      boolean anleihe = "Nennwert".equals(p.getBestandsart()) || "%".equals(p.getKursEinheit());
      auswahl.add(new KursverlaufTab.Auswahl(p.getIsin(), p.getName(), anleihe, null, null));
    }
    this.kursverlauf.setzePapiere(auswahl);
    this.entwicklung.aktualisiere();
    Tabellen.spaltenAnpassen(this.folder);
  }
}
