package hibiscus.depot.gui;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import hibiscus.depot.model.BargeldAnsicht;
import hibiscus.depot.model.BargeldStand;
import hibiscus.depot.model.BargeldUebersicht;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.DepotStand;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Seite fuer das Cash: entweder das Cash aller Depots (Eintrag "Cash aller Depots" in der Auswahl der Ansicht) oder das Cash eines
 * Depots ("Trade Republic Cash"). Oben steht der Betrag, darunter zwei Reiter: Cash (eine Zeile je Depot, darunter der Verlauf) und
 * Gespeicherte Staende (alle Staende mit dem Cash, dem Teil in Papieren und der Summe). Das Cash steht nicht in den Diagrammen der
 * Depots; hier steht es allein. Es zaehlt von jedem Depot der neueste echte Abruf; was sich nicht trennen laesst, steht mit Hinweis da.
 */
public class BargeldPanel
{
  private final Composite comp;
  private final DepotSpeicher speicher;
  private final Consumer<Depot> oeffneDepot;
  private final Label gesamt;
  private final Label hinweise;
  private final TabFolder folder;
  private final TablePart kontenTabelle;
  private final TablePart staendeTabelle;
  private final EntwicklungListe verlauf;
  private BargeldAnsicht ansicht = new BargeldAnsicht();

  /**
   * @param parent das Element, in das die Seite kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher.
   * @param oeffneDepot wird mit dem Depot aufgerufen, dessen Zeile doppelt angeklickt wurde (es oeffnet dessen Cash).
   */
  public BargeldPanel(Composite parent, DepotSpeicher speicher, Consumer<Depot> oeffneDepot)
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
      }
    });

    TabGroup tabCash = new TabGroup(this.folder, "Cash", true);
    this.kontenTabelle = new TablePart(new ArrayList<BargeldUebersicht.Zeile>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        if (context instanceof BargeldUebersicht.Zeile && BargeldPanel.this.oeffneDepot != null)
          BargeldPanel.this.oeffneDepot.accept(((BargeldUebersicht.Zeile) context).getDepot());
      }
    });
    this.kontenTabelle.setSummary(false);
    this.kontenTabelle.addColumn("Depot", "name");
    this.kontenTabelle.addColumn("Bank", "bank");
    this.kontenTabelle.addColumn("Quelle", "quelle");
    this.kontenTabelle.addColumn("Stand vom", "abgerufen", new DepotView.DatumFormatter());
    this.kontenTabelle.addColumn("Cash", "bargeld", new DepotView.ZahlFormatter(2));
    this.kontenTabelle.addColumn("W\u00e4hrung", "waehrung");
    this.kontenTabelle.addColumn("Anteil", "anteil", new DepotView.AnteilFormatter());
    this.kontenTabelle.addColumn("Hinweis", "hinweis");
    this.verlauf = new EntwicklungListe(speicher, true);
    tabCash.addText("Das Cash steht nicht in den Diagrammen der Depots, hier steht es allein. Doppelklick auf eine Zeile \u00f6ffnet das Cash dieses Depots. "
        + "Darunter der Verlauf an den Tagen der gespeicherten St\u00e4nde.", true);
    tabCash.addPart(new Geteilt(true, this.kontenTabelle, this.verlauf, 34, 66));

    TabGroup tabStaende = new TabGroup(this.folder, "Gespeicherte St\u00e4nde", true);
    this.staendeTabelle = new TablePart(new ArrayList<BargeldStand>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        // Nichts: die St\u00e4nde sind nur zur Ansicht.
      }
    });
    this.staendeTabelle.setSummary(false);
    this.staendeTabelle.addColumn("Depot", "depot");
    this.staendeTabelle.addColumn("Tag", "tag", new DepotView.TagTextFormatter());
    this.staendeTabelle.addColumn("Berechnet/abgerufen", "abgerufen", new DepotView.DatumFormatter());
    this.staendeTabelle.addColumn("Cash", "bargeld", new DepotView.ZahlFormatter(2));
    this.staendeTabelle.addColumn("Papiere", "papiere", new DepotView.ZahlFormatter(2));
    this.staendeTabelle.addColumn("Summe mit Cash", "summe", new DepotView.ZahlFormatter(2));
    this.staendeTabelle.addColumn("W\u00e4hrung", "waehrung");
    this.staendeTabelle.addColumn("Quelle", "quelle");
    this.staendeTabelle.addColumn("Hinweis", "hinweis");
    tabStaende.addText("Alle gespeicherten St\u00e4nde. Das Cash ist der Teil der Summe, der nicht in Papieren steckt. Bei St\u00e4nden von Hand, bei Nachtr\u00e4gen "
        + "und bei Berichten nur mit der Summe l\u00e4sst es sich nicht trennen.", true);
    tabStaende.addPart(this.staendeTabelle);
  }

  /** @return das Element der Seite. */
  public Composite getComposite()
  {
    return this.comp;
  }

  /**
   * Zeigt das Cash aller Depots oder das eines Depots und liest alles neu. Muss im Oberflaechen-Thread laufen.
   * @param a der Eintrag der Auswahl.
   */
  public void setze(BargeldAnsicht a)
  {
    this.ansicht = a != null ? a : new BargeldAnsicht();
    aktualisiere();
  }

  /**
   * Liest die Staende neu und zeigt sie. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    if (this.comp.isDisposed())
      return;
    try
    {
      List<Depot> betroffen = new ArrayList<Depot>();
      Set<Integer> nummern = new HashSet<Integer>();
      if (this.ansicht.istAlle())
      {
        Set<Integer> mit = this.speicher.depotsMitBargeld();
        for (Depot d : this.speicher.depots())
        {
          if (mit.contains(Integer.valueOf(d.getId())))
          {
            betroffen.add(d);
            nummern.add(Integer.valueOf(d.getId()));
          }
        }
      }
      else
      {
        betroffen.add(this.ansicht.getDepot());
        nummern.add(Integer.valueOf(this.ansicht.getDepot().getId()));
      }
      List<DepotStand> staende = new ArrayList<DepotStand>();
      for (DepotStand ds : this.speicher.aktuelleStaende())
      {
        if (nummern.contains(Integer.valueOf(ds.getDepot().getId())))
          staende.add(ds);
      }
      BargeldUebersicht u = BargeldUebersicht.berechne(staende, new Date());
      zeige(u, betroffen);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build cash view", e);
      this.gesamt.setText(this.ansicht.getName() + ":  nicht verf\u00fcgbar");
      this.hinweise.setText("Die Ansicht konnte nicht erstellt werden: " + e.getMessage());
    }
    this.comp.layout(true, true);
  }

  private void zeige(BargeldUebersicht u, List<Depot> betroffen) throws Exception
  {
    String titel = this.ansicht.getName();
    if (this.ansicht.istAlle())
    {
      if (u.getSumme() != null)
        this.gesamt.setText(titel + ":  " + DepotView.ZahlFormatter.zahl(u.getSumme(), 2) + " EUR   (" + u.getAnzahlInSumme()
            + (u.getAnzahlInSumme() == 1 ? " Depot)" : " Depots)"));
      else
        this.gesamt.setText(titel + ":  noch kein Stand mit Cash");
    }
    else
    {
      BargeldUebersicht.Zeile z = u.getZeilen().size() > 0 ? u.getZeilen().get(0) : null;
      if (z == null)
        this.gesamt.setText(titel + ":  kein Cash");
      else if (z.getBargeld() == null)
        this.gesamt.setText(titel + ":  nicht getrennt");
      else
        this.gesamt.setText(titel + ":  " + DepotView.ZahlFormatter.zahl(z.getBargeld(), 2) + (z.getWaehrung() != null ? " " + z.getWaehrung() : ""));
    }

    StringBuilder sb = new StringBuilder();
    for (String h : u.getHinweise())
    {
      if (sb.length() > 0)
        sb.append('\n');
      sb.append("\u2022 ").append(h);
    }
    boolean csv = false;
    for (Depot d : betroffen)
      csv |= d.isCsv();
    if (csv)
    {
      if (sb.length() > 0)
        sb.append('\n');
      sb.append("\u2022 Das Cash bei Trade Republic und Bitpanda ist aus den importierten Zeilen gerechnet und stimmt nur, wenn die Datei am Beginn des Kontos anf\u00e4ngt.");
    }
    this.hinweise.setText(sb.toString());
    GridData hd = (GridData) this.hinweise.getLayoutData();
    hd.exclude = sb.length() == 0;
    this.hinweise.setVisible(sb.length() > 0);

    this.kontenTabelle.removeAll();
    for (BargeldUebersicht.Zeile z : u.getZeilen())
      this.kontenTabelle.addItem(z);
    this.staendeTabelle.removeAll();
    for (BargeldStand s : this.speicher.bargeldStaende(betroffen))
      this.staendeTabelle.addItem(s);
    this.verlauf.setze(betroffen, this.ansicht.istAlle());
    Tabellen.spaltenAnpassen(this.folder);
  }
}
