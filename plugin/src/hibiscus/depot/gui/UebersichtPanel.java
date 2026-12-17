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
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Uebersicht;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Seite "Wertpapiere aller Depots": Gesamtwert aller Depots, drei Reiter: Depots (eine Zeile je Depot und darunter die Entwicklung jedes
 * Depots), Papiere (die Papiere aller Depots zusammengefasst) und Verteilung (Gesamtverlauf, Torte, Papierliste und Kursverlauf). Es zaehlt von
 * jedem Depot der neueste gespeicherte Abruf; ein Depot ohne Stand oder in fremder Waehrung steht mit Hinweis da und zaehlt nicht mit.
 */
public class UebersichtPanel
{
  private final Composite comp;
  private final DepotSpeicher speicher;
  private final Consumer<Depot> oeffneDepot;
  private final Label gesamt;
  private final Label gewinnZeile;
  private final Label hinweise;
  private final TabFolder folder;
  private final TablePart depotTabelle;
  private final TablePart papierTabelle;
  private final VerteilungTab verteilung;
  private final DepotTorte depotTorte;
  private final EntwicklungListe entwicklung;
  private final Map<Integer, Runnable> hooks = new HashMap<Integer, Runnable>();
  private int verteilungIndex = -1;

  /**
   * @param parent das Element, in das die Seite kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher.
   * @param oeffneDepot wird mit dem Depot aufgerufen, dessen Zeile doppelt angeklickt wurde.
   */
  public UebersichtPanel(Composite parent, DepotSpeicher speicher, Consumer<Depot> oeffneDepot)
  {
    this.speicher = speicher;
    this.oeffneDepot = oeffneDepot;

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
    buttons.addButton(new HilfeButton("Aktualisieren",
        "Liest die gespeicherten St\u00e4nde aller Depots neu und zeigt sie. Es wird nichts bei den Banken abgerufen.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        aktualisiere();
      }
    }));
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
    this.entwicklung = new EntwicklungListe(speicher);
    this.depotTorte = new DepotTorte(this.oeffneDepot);
    tabDepots.addText("Doppelklick auf eine Zeile oder Klick auf eine Scheibe der Torte \u00f6ffnet das Depot. Darunter steht die Entwicklung jedes Depots "
        + "(gespeicherte St\u00e4nde und, wo die Kurse gespeichert sind, die Tageswerte dazwischen).", true);
    tabDepots.addPart(new Geteilt(true, new Geteilt(false, this.depotTabelle, this.depotTorte, 66, 34), this.entwicklung, 34, 66));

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
    this.papierTabelle.addColumn("Klasse", "klasse");
    this.papierTabelle.addColumn("Bestand", "stueck", new DepotView.ZahlFormatter(4));
    this.papierTabelle.addColumn("Kurs (\u20ac)", "kursInEuro", new DepotView.ZahlFormatter(4));
    this.papierTabelle.addColumn("Kurs (Orig.)", "kursOriginal", new DepotView.WaehrungsBetragFormatter(4));
    this.papierTabelle.addColumn("Kurs vom", "kursZeit", new DepotView.DatumFormatter());
    this.papierTabelle.addColumn("Wert (\u20ac)", "wert", new DepotView.ZahlFormatter(2));
    this.papierTabelle.addColumn("Wert (Orig.)", "wertOriginal", new DepotView.WaehrungsBetragFormatter(2));
    this.papierTabelle.addColumn("Anteil", "anteil", new DepotView.AnteilFormatter());
    this.papierTabelle.addColumn("Einstandswert", "einstandswert", new DepotView.ZahlFormatter(2));
    this.papierTabelle.addColumn("Gewinn/Verlust", "gewinn", new DepotView.ZahlFormatter(2));
    this.papierTabelle.addColumn("G/V in %", "gewinnProzent", new DepotView.ProzentFormatter());
    this.papierTabelle.addColumn("Depots", "depot");
    this.papierTabelle.addColumn("Kursart", "kursArt");
    tabPapiere.addText("Die Papiere sind nach Anlageklasse sortiert (ETFs/Fonds, Aktien, Anleihen, Krypto ...). Papiere, die in mehreren Depots liegen, stehen einmal mit der Summe. "
        + "Doppelklick zeigt den Kursverlauf des Papiers.", true);
    tabPapiere.addPart(this.papierTabelle);

    TabGroup tabVerteilung = new TabGroup(this.folder, "Verteilung", true);
    this.verteilung = new VerteilungTab(speicher);
    this.verteilung.setKlassenListener(new Runnable()
    {
      public void run()
      {
        // Die Klasse eines Papiers wurde von Hand geaendert: alles neu lesen.
        aktualisiere();
      }
    });
    this.verteilung.setzeGesamtverlauf("Gesamtdepot \u2013 alle Depots (Euro)", new VerteilungTab.Gesamtverlauf()
    {
      public List<Entwicklung> liefere() throws Exception
      {
        List<Entwicklung> l = new ArrayList<Entwicklung>();
        for (Depot d : UebersichtPanel.this.speicher.depots())
          l.add(UebersichtPanel.this.speicher.entwicklung(d.getId()));
        return l;
      }
    });
    tabVerteilung.addPart(this.verteilung);
    this.verteilungIndex = this.folder.getItemCount() - 1;
    final VerteilungTab vt = this.verteilung;
    this.hooks.put(this.verteilungIndex, new Runnable()
    {
      public void run()
      {
        vt.neuZeichnen();
      }
    });
  }

  /** @return das Element der Seite. */
  public Composite getComposite()
  {
    return this.comp;
  }

  /**
   * Zeigt den Kursverlauf eines Papiers (Drill-down): der Reiter Verteilung mit nur diesem Papier.
   * @param isin die ISIN.
   */
  public void zeigeKursverlauf(String isin)
  {
    if (this.verteilung.zeigeNur(isin) && this.verteilungIndex >= 0)
      this.folder.setSelection(this.verteilungIndex);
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
          + (u.getAnzahlInSumme() == 1 ? " Depot" : " Depots")
          + (u.getBargeld() != null && u.getBargeld().signum() != 0 ? ", ohne Cash " + DepotView.ZahlFormatter.zahl(u.getBargeld(), 2) + " " + u.getWaehrung() : "")
          + ")");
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
    this.depotTorte.setze(u.getZeilen());
    this.verteilung.setze(u.getPapiere());
    try
    {
      this.entwicklung.setze(this.speicher.depots(), true);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read depots", e);
    }
    Tabellen.spaltenAnpassen(this.folder);
  }
}
