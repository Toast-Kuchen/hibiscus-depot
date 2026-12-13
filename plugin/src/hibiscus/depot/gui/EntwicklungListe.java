package hibiscus.depot.gui;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;

import de.willuhn.jameica.gui.Part;
import de.willuhn.jameica.hbci.gui.chart.LineChartData;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Entwicklung der Depots: ein Liniendiagramm je Depot untereinander, bei mehreren Depots ganz oben "Gesamt".
 * Gezeigt werden die gespeicherten Staende (Abrufe und Nachtraege) in Euro; zwischen zwei Staenden ist die Linie gerade,
 * es wird nichts geschaetzt. Bei "Gesamt" gilt an jedem Tag der letzte bekannte Stand jedes Depots.
 */
public class EntwicklungListe implements Part
{
  private final DepotSpeicher speicher;
  private ScrolledComposite sc = null;
  private Composite inner = null;
  private List<Depot> depots = new ArrayList<Depot>();
  private boolean mitGesamt = false;

  /**
   * @param speicher der Speicher.
   */
  public EntwicklungListe(DepotSpeicher speicher)
  {
    this.speicher = speicher;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    this.sc = new ScrolledComposite(parent, SWT.V_SCROLL);
    this.sc.setLayoutData(new GridData(GridData.FILL_BOTH));
    this.sc.setExpandHorizontal(true);
    this.sc.setExpandVertical(true);
    this.inner = new Composite(this.sc, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 4;
    gl.marginHeight = 4;
    gl.verticalSpacing = 8;
    this.inner.setLayout(gl);
    this.sc.setContent(this.inner);
    this.sc.addListener(SWT.Resize, new Listener()
    {
      public void handleEvent(Event event)
      {
        anpassen();
      }
    });
  }

  /**
   * Setzt die Depots und zeichnet neu. Muss im Oberflaechen-Thread laufen.
   * @param liste die Depots.
   * @param gesamt true, wenn bei mehreren Depots eine Summenlinie oben stehen soll.
   */
  public void setze(List<Depot> liste, boolean gesamt)
  {
    this.depots = liste != null ? liste : new ArrayList<Depot>();
    this.mitGesamt = gesamt;
    aktualisiere();
  }

  /**
   * Liest die Staende neu und zeichnet alle Diagramme. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    if (this.inner == null || this.inner.isDisposed())
      return;
    for (Control c : this.inner.getChildren())
      c.dispose();

    List<String> namen = new ArrayList<String>();
    List<List<Punkt>> reihen = new ArrayList<List<Punkt>>();
    try
    {
      for (Depot d : this.depots)
      {
        List<Punkt> p = Verlauf.staende(this.speicher.verlauf(d.getId()));
        if (p.size() == 0)
          continue;
        namen.add(d.getName());
        reihen.add(p);
      }
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read states for chart", e);
      hinweis("Die gespeicherten St\u00e4nde konnten nicht gelesen werden.");
      fertig();
      return;
    }

    if (reihen.size() == 0)
    {
      hinweis(this.depots.size() > 1 ? "Noch kein Depot hat gespeicherte St\u00e4nde. Mit \"Abrufen und speichern\" entsteht der erste."
          : "Noch kein gespeicherter Stand. Mit \"Abrufen und speichern\" entsteht der erste.");
      fertig();
      return;
    }

    int hoehe = (reihen.size() == 1 && !this.mitGesamt) ? Math.max(240, this.sc.getClientArea().height - 16) : 230;
    if (this.mitGesamt && reihen.size() > 1)
      diagramm("Gesamt \u2013 Summe aller Depots (Euro, jeweils letzter bekannter Stand)", "Gesamt", Verlauf.gesamt(reihen), 0, hoehe);
    for (int i = 0; i < reihen.size(); ++i)
    {
      List<Punkt> p = reihen.get(i);
      String titel = namen.get(i) + " (Euro)";
      if (p.size() < 2)
        titel += " \u2013 erst ein Stand gespeichert, f\u00fcr eine Linie braucht es mindestens zwei";
      diagramm(titel, namen.get(i), p, i + 1, hoehe);
    }
    fertig();
  }

  private void diagramm(String titel, String name, List<Punkt> punkte, int farbe, int hoehe)
  {
    try
    {
      Diagramme.LinienDiagramm d = new Diagramme.LinienDiagramm();
      d.setHoehe(hoehe);
      d.paint(this.inner);
      List<LineChartData> linien = new ArrayList<LineChartData>();
      linien.add(Diagramme.linie(name, punkte, farbe == 0 ? new int[] {0x20, 0x20, 0x20} : Diagramme.farbe(farbe), false));
      d.setze(titel, linien);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build development chart", e);
    }
  }

  private void hinweis(String text)
  {
    Label l = new Label(this.inner, SWT.WRAP);
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.widthHint = 300;
    l.setLayoutData(gd);
    l.setText(text);
  }

  private void fertig()
  {
    this.inner.layout(true, true);
    anpassen();
  }

  private void anpassen()
  {
    if (this.sc == null || this.sc.isDisposed() || this.inner == null || this.inner.isDisposed())
      return;
    Rectangle r = this.sc.getClientArea();
    this.sc.setMinHeight(this.inner.computeSize(Math.max(100, r.width), SWT.DEFAULT).y);
  }
}
