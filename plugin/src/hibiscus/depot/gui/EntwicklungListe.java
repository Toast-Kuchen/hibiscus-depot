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
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.Zeitraum;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Entwicklung der Depots: oben eine gemeinsame Zeitraum-Leiste, darunter ein Liniendiagramm je Depot untereinander, bei
 * mehreren Depots ganz oben "Gesamt". Gezeigt werden die gespeicherten Staende (Abrufe, Nachtraege, Staende von Hand) in Euro und
 * dazwischen die Tageswerte, die aus Bestand mal gespeichertem Kurs gerechnet sind; zwischen zwei Punkten ist die Linie gerade.
 * Tage, fuer die nicht jedes Papier einen gespeicherten Kurs hat, fehlen (es wird nichts geschaetzt); der Titel nennt, wie viele es
 * sind. Bei "Gesamt" gilt an jedem Tag der letzte bekannte Wert jedes Depots. Jedes Diagramm hat nur eine Linie und ist deshalb
 * gefuellt; unter jedem steht die Aenderung im Zeitraum (einschliesslich Kaeufe und Verkaeufe, also kein reiner Kursgewinn).
 */
public class EntwicklungListe implements Part
{
  private final static String ART = "Wert\u00e4nderung einschlie\u00dflich K\u00e4ufe und Verk\u00e4ufe";

  private final static String ART_BARGELD = "Ver\u00e4nderung des Cash";

  private final DepotSpeicher speicher;
  /** true, wenn die Liste das Cash der Depots zeigt statt ihres Wertes. */
  private final boolean bargeld;
  private ZeitLeiste leiste = null;
  private Zeitraum zeitraum = Zeitraum.JAHRESBEGINN;
  private boolean gewaehlt = false;
  private final List<VerlaufDiagramm> diagramme = new ArrayList<VerlaufDiagramm>();
  private ScrolledComposite sc = null;
  private Composite inner = null;
  private List<Depot> depots = new ArrayList<Depot>();
  private boolean mitGesamt = false;

  /**
   * @param speicher der Speicher.
   */
  public EntwicklungListe(DepotSpeicher speicher)
  {
    this(speicher, false);
  }

  /**
   * @param speicher der Speicher.
   * @param bargeld true, wenn die Liste das Cash der Depots zeigt (die gespeicherten Staende mit Angabe zum Bargeld, ohne Tageswerte
   *          dazwischen), false fuer den Wert der Papiere.
   */
  public EntwicklungListe(DepotSpeicher speicher, boolean bargeld)
  {
    this.speicher = speicher;
    this.bargeld = bargeld;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    Composite huelle = Diagramme.huelle(parent);
    this.leiste = new ZeitLeiste(huelle, this.zeitraum, new java.util.function.Consumer<Zeitraum>()
    {
      public void accept(Zeitraum z)
      {
        zeitraum = z;
        gewaehlt = true;
        for (VerlaufDiagramm d : diagramme)
          d.setZeitraum(z);
        anpassen();
      }
    });
    this.sc = new ScrolledComposite(huelle, SWT.V_SCROLL);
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
    this.diagramme.clear();

    List<String> namen = new ArrayList<String>();
    List<Entwicklung> entw = new ArrayList<Entwicklung>();
    try
    {
      for (Depot d : this.depots)
      {
        Entwicklung e = this.bargeld ? Entwicklung.aus(null, this.speicher.bargeldVerlauf(d.getId())) : this.speicher.entwicklung(d.getId());
        if (e.getPunkte().size() == 0)
          continue;
        namen.add(d.getName());
        entw.add(e);
      }
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read states for chart", e);
      hinweis("Die gespeicherten St\u00e4nde konnten nicht gelesen werden.");
      fertig();
      return;
    }

    if (entw.size() == 0)
    {
      if (this.bargeld)
        hinweis("Noch kein gespeicherter Stand mit Angabe zum Cash. Ein Abruf oder Import legt einen an; ein Stand von Hand oder ein Bericht nur mit der Summe trennt das Cash nicht.");
      else
        hinweis(this.depots.size() > 1 ? "Noch kein Depot hat gespeicherte St\u00e4nde. Mit \"Abrufen und speichern\" entsteht der erste."
            : "Noch kein gespeicherter Stand. Mit \"Abrufen und speichern\" entsteht der erste.");
      fertig();
      return;
    }

    // Solange niemand einen Zeitraum gewaehlt hat: gibt es im Zeitraum nirgends zwei Punkte, dann alles zeigen.
    if (!this.gewaehlt && this.zeitraum != Zeitraum.ALLES)
    {
      boolean genug = false;
      for (Entwicklung e : entw)
      {
        if (VerlaufDiagramm.ausschnitt(e.getPunkte(), this.zeitraum).size() >= 2)
          genug = true;
      }
      if (!genug)
      {
        this.zeitraum = Zeitraum.ALLES;
        this.leiste.setze(Zeitraum.ALLES);
      }
    }

    int hoehe = (entw.size() == 1 && !this.mitGesamt) ? Math.max(260, this.sc.getClientArea().height - 16) : 250;
    if (this.mitGesamt && entw.size() > 1)
    {
      List<List<Punkt>> alle = new ArrayList<List<Punkt>>();
      int ohne = 0;
      for (Entwicklung e : entw)
      {
        alle.add(e.getPunkte());
        ohne += e.getTageOhneKurs();
      }
      diagramm(this.bargeld ? "Gesamt \u2013 Cash aller Depots (Euro, jeweils letzter bekannter Wert)" : "Gesamt \u2013 Summe aller Depots (Euro, jeweils letzter bekannter Wert)",
          ohne, "Gesamt", Verlauf.gesamt(alle), 0, hoehe);
    }
    for (int i = 0; i < entw.size(); ++i)
    {
      Entwicklung e = entw.get(i);
      diagramm(namen.get(i) + (this.bargeld ? " Cash (Euro)" : " (Euro)"), e.getTageOhneKurs(), namen.get(i), e.getPunkte(), i + 1, hoehe);
    }
    fertig();
  }

  private void diagramm(final String titel, final int ohneKurs, final String name, final List<Punkt> punkte, int farbe, int hoehe)
  {
    try
    {
      final int[] f = farbe == 0 ? new int[] {0x20, 0x20, 0x20} : Diagramme.farbe(farbe);
      final String art = this.bargeld ? ART_BARGELD : ART;
      VerlaufDiagramm d = new VerlaufDiagramm(false, this.zeitraum);
      d.setHoehe(hoehe);
      d.paint(this.inner);
      d.setLieferant(new VerlaufDiagramm.Lieferant()
      {
        public VerlaufDiagramm.Daten liefere(Zeitraum z)
        {
          List<Punkt> p = VerlaufDiagramm.ausschnitt(punkte, z);
          String t = titel;
          if (ohneKurs > 0)
            t += " \u2013 " + ohneKurs + (ohneKurs == 1 ? " Tag" : " Tage") + " ohne vollst\u00e4ndige Kurse nicht dargestellt";
          if (p.size() < 2)
            t += punkte.size() < 2 ? " \u2013 erst ein Punkt gespeichert, f\u00fcr eine Linie braucht es mindestens zwei"
                : " \u2013 im Zeitraum weniger als zwei Punkte, einen l\u00e4ngeren Zeitraum w\u00e4hlen";
          List<VerlaufDiagramm.Linie> l = new ArrayList<VerlaufDiagramm.Linie>();
          l.add(new VerlaufDiagramm.Linie(name, p, f, false));
          return new VerlaufDiagramm.Daten(t, l, art);
        }
      });
      this.diagramme.add(d);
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
