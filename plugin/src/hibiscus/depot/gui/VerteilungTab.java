package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import de.willuhn.jameica.gui.Part;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.Zeitraum;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Der Reiter "Verteilung", von oben nach unten: der Verlauf des Gesamtdepots (gefuellt, mit Zeitraum-Leiste), in der Mitte links die
 * Torte und rechts die Liste der Papiere (Farbpunkt, Anteil, Gewinn/Verlust in Prozent), unten der Kursverlauf.
 * <p>
 * Ein Klick auf eine Zeile der Liste oder auf eine Scheibe der Torte waehlt das Papier: Die Zeile ist markiert, die Scheibe herausgerueckt,
 * und unten steht der Kurs dieses Papiers in seiner eigenen Einheit, mit dem Einstandskurs als waagerechter Linie, wenn er in derselben
 * Einheit vorliegt. Mit den Haekchen waehlt man mehrere Papiere zum Vergleich; dann steht jede Linie am Anfang des Zeitraums auf 100,
 * weil die Kurse sehr verschieden hoch sind, und die Flaeche bleibt leer, damit sich nichts verdeckt. Das sind reine Kursverlaeufe:
 * Kaeufe, Verkaeufe und Ausschuettungen sind nicht eingerechnet. Fehlende Kurse werden nicht ergaenzt.
 */
public class VerteilungTab implements Part
{
  /** Ein Papier in der Liste. */
  static class Eintrag
  {
    private final String isin;
    /** Schluessel, unter dem die Kurse des Papiers gespeichert sind (bei Papieren ohne ISIN aus dem Namen). */
    private final String kursSchluessel;
    private final String name;
    private final boolean anleihe;
    private final BigDecimal anteil;
    private final BigDecimal gewinnProzent;
    private final BigDecimal einstandskurs;
    private final String einstandEinheit;

    private Eintrag(Position p)
    {
      this.isin = p.getIsin() != null && p.getIsin().length() > 0 ? p.getIsin() : p.getName();
      this.kursSchluessel = Kurs.schluessel(p.getIsin(), p.getName());
      this.name = p.getName() != null && p.getName().length() > 0 ? p.getName() : p.getIsin();
      this.anleihe = "Nennwert".equals(p.getBestandsart()) || "%".equals(p.getKursEinheit());
      this.anteil = p.getAnteil();
      this.gewinnProzent = p.getGewinnProzent();
      this.einstandskurs = p.getEinstandskurs();
      this.einstandEinheit = p.getEinstandEinheit();
    }
  }

  /** Liefert die Entwicklung der Depots, aus denen der Gesamtverlauf oben entsteht. */
  public interface Gesamtverlauf
  {
    /**
     * @return die Entwicklung je Depot; bei mehreren Depots ist der Gesamtverlauf die Summe.
     * @throws Exception
     */
    List<Entwicklung> liefere() throws Exception;
  }

  private final static int[] GRAU = {0x60, 0x60, 0x60};
  private final static String ART_GESAMT = "Wert\u00e4nderung einschlie\u00dflich K\u00e4ufe und Verk\u00e4ufe";

  private final DepotSpeicher speicher;
  /** false: kein Kursverlauf einzelner Papiere (zum Beispiel bei Interactive Brokers, dort sind die Kurse in Dollar). */
  private final boolean mitKursverlauf;
  private final TortePart torte = new TortePart();
  private final VerlaufDiagramm gesamtDiagramm = new VerlaufDiagramm(true, Zeitraum.JAHRESBEGINN);
  private final VerlaufDiagramm kursDiagramm = new VerlaufDiagramm(true, Zeitraum.JAHR);
  private final List<Eintrag> eintraege = new ArrayList<Eintrag>();
  /** Die Papiere, die zum Vergleich angekreuzt sind (in der Reihenfolge der Liste ausgewertet). */
  private final Set<String> markiert = new LinkedHashSet<String>();
  private final List<Image> bilder = new ArrayList<Image>();
  private Collection<Kurs> kurse = new ArrayList<Kurs>();
  /** Das Papier, das zuletzt angeklickt wurde; null, solange keines gewaehlt ist. */
  private String fokus = null;
  /** true, wenn unten die angekreuzten Papiere stehen, false, wenn das angeklickte. */
  private boolean vergleich = false;
  private double maxAnteil = 0d;
  private Table tabelle = null;
  private boolean umschalten = false;
  private Gesamtverlauf gesamtQuelle = null;
  private String gesamtTitel = "Gesamtdepot (Euro)";
  private List<Punkt> gesamtPunkte = new ArrayList<Punkt>();
  private int gesamtOhneKurs = 0;
  private String gesamtFehler = null;

  /**
   * @param speicher der Speicher, aus dem die gespeicherten Kurse kommen.
   */
  public VerteilungTab(DepotSpeicher speicher)
  {
    this(speicher, true);
  }

  /**
   * @param speicher der Speicher, aus dem die gespeicherten Kurse kommen.
   * @param mitKursverlauf true, wenn unten der Kursverlauf der Papiere stehen soll; false zeigt nur den Gesamtverlauf, die Torte und die Liste.
   */
  public VerteilungTab(DepotSpeicher speicher, boolean mitKursverlauf)
  {
    this.speicher = speicher;
    this.mitKursverlauf = mitKursverlauf;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    // Drei Teile untereinander: Gesamtverlauf, Torte mit Liste, Kursverlauf.
    SashForm sash = new SashForm(parent, SWT.VERTICAL);
    sash.setLayoutData(new GridData(GridData.FILL_BOTH));

    // ---- oben: Gesamtverlauf
    this.gesamtDiagramm.paint(Diagramme.huelle(sash));
    this.gesamtDiagramm.setLieferant(new VerlaufDiagramm.Lieferant()
    {
      public VerlaufDiagramm.Daten liefere(Zeitraum z)
      {
        return gesamtDaten(z);
      }
    });

    // ---- Mitte: Torte links, Liste rechts
    SashForm mitte = new SashForm(Diagramme.huelle(sash), SWT.HORIZONTAL);
    mitte.setLayoutData(new GridData(GridData.FILL_BOTH));
    Composite tortenFeld = Diagramme.huelle(mitte);
    this.torte.setLegende(false);
    this.torte.setMindesthoehe(150);
    this.torte.setAuswahlListener(new java.util.function.Consumer<String>()
    {
      public void accept(String isin)
      {
        zeigeNur(isin);
      }
    });
    this.torte.paint(tortenFeld);

    Composite liste = Diagramme.huelle(mitte);
    this.tabelle = new Table(liste, (this.mitKursverlauf ? SWT.CHECK : SWT.NONE) | SWT.FULL_SELECTION | SWT.BORDER | SWT.V_SCROLL | SWT.SINGLE);
    this.tabelle.setLayoutData(new GridData(GridData.FILL_BOTH));
    this.tabelle.setHeaderVisible(true);
    this.tabelle.setData(Tabellen.FEST, Boolean.TRUE);
    spalte("Papier", 200);
    spalte("Anteil", 150);
    spalte("G/V", 80);
    this.tabelle.addListener(SWT.Resize, new Listener()
    {
      public void handleEvent(Event event)
      {
        spaltenbreite();
      }
    });
    this.tabelle.addListener(SWT.PaintItem, new Listener()
    {
      public void handleEvent(Event event)
      {
        zeichneAnteil(event);
      }
    });
    this.tabelle.addListener(SWT.Selection, new Listener()
    {
      public void handleEvent(Event event)
      {
        if (umschalten || !(event.item instanceof TableItem) || !(event.item.getData() instanceof Eintrag))
          return;
        TableItem it = (TableItem) event.item;
        Eintrag e = (Eintrag) it.getData();
        if (event.detail == SWT.CHECK)
        {
          // Haekchen: Papier zum Vergleich dazu oder weg.
          if (it.getChecked())
            markiert.add(e.isin);
          else
            markiert.remove(e.isin);
          vergleich = true;
        }
        else
        {
          // Klick auf die Zeile: dieses Papier unten zeigen.
          fokus = e.isin;
          vergleich = false;
        }
        auswahlGeaendert();
      }
    });
    this.tabelle.addDisposeListener(new DisposeListener()
    {
      public void widgetDisposed(DisposeEvent e)
      {
        bilderFreigeben();
      }
    });

    Composite knoepfe = new Composite(liste, SWT.NONE);
    GridLayout kl = new GridLayout(3, false);
    kl.marginWidth = 0;
    kl.marginHeight = 2;
    knoepfe.setLayout(kl);
    knoepfe.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    if (!this.mitKursverlauf)
      ((GridData) knoepfe.getLayoutData()).exclude = true;
    knoepfe.setVisible(this.mitKursverlauf);
    Button alle = new Button(knoepfe, SWT.PUSH);
    alle.setText("Alle");
    alle.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        alleWaehlen(true);
      }
    });
    Button keine = new Button(knoepfe, SWT.PUSH);
    keine.setText("Keine");
    keine.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        alleWaehlen(false);
      }
    });
    Label tipp = new Label(knoepfe, SWT.WRAP);
    tipp.setText("Klick zeigt das Papier unten, H\u00e4kchen vergleichen mehrere.");
    tipp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    mitte.setWeights(new int[] {34, 66});

    // ---- unten: Kursverlauf
    if (!this.mitKursverlauf)
    {
      sash.setWeights(new int[] {45, 55});
      return;
    }
    this.kursDiagramm.paint(Diagramme.huelle(sash));
    this.kursDiagramm.setLieferant(new VerlaufDiagramm.Lieferant()
    {
      public VerlaufDiagramm.Daten liefere(Zeitraum z)
      {
        return kursDaten(z);
      }
    });

    sash.setWeights(new int[] {30, 34, 36});
  }

  private void spalte(String text, int breite)
  {
    TableColumn c = new TableColumn(this.tabelle, SWT.NONE);
    c.setText(text);
    c.setWidth(breite);
  }

  /** Die erste Spalte nimmt den Platz, den die beiden anderen uebrig lassen. */
  private void spaltenbreite()
  {
    if (this.tabelle == null || this.tabelle.isDisposed() || this.tabelle.getColumnCount() < 3)
      return;
    int frei = this.tabelle.getClientArea().width - this.tabelle.getColumn(1).getWidth() - this.tabelle.getColumn(2).getWidth();
    this.tabelle.getColumn(0).setWidth(Math.max(150, frei));
  }

  /**
   * Setzt die Papiere der Liste, zeichnet Torte und Liste und liest die Kurse neu. Muss im Oberflaechen-Thread laufen.
   * Was der Benutzer angekreuzt oder angeklickt hat, bleibt (je ISIN), solange das Papier noch in der Liste steht.
   * @param positionen die Positionen, deren Verteilung gezeigt wird.
   */
  public void setze(List<Position> positionen)
  {
    List<Position> sortiert = new ArrayList<Position>(positionen != null ? positionen : new ArrayList<Position>());
    // Nach Kurswert absteigend, Positionen ohne Kurswert hinten. Die Torte sortiert genauso, so passen die Farben zusammen.
    Collections.sort(sortiert, new Comparator<Position>()
    {
      public int compare(Position a, Position b)
      {
        boolean aw = a.getWert() != null && a.getWert().signum() > 0;
        boolean bw = b.getWert() != null && b.getWert().signum() > 0;
        if (aw && bw)
          return b.getWert().compareTo(a.getWert());
        if (aw)
          return -1;
        if (bw)
          return 1;
        return 0;
      }
    });
    this.eintraege.clear();
    this.maxAnteil = 0d;
    for (Position p : sortiert)
    {
      Eintrag e = new Eintrag(p);
      this.eintraege.add(e);
      if (e.anteil != null && e.anteil.doubleValue() > this.maxAnteil)
        this.maxAnteil = e.anteil.doubleValue();
    }
    // Was nicht mehr in der Liste steht, faellt aus der Auswahl; ohne gueltiges Papier gilt das erste (das groesste).
    List<String> da = new ArrayList<String>();
    for (Eintrag e : this.eintraege)
      da.add(e.isin);
    this.markiert.retainAll(da);
    if (this.fokus == null || !da.contains(this.fokus))
      this.fokus = da.size() > 0 ? da.get(0) : null;
    this.torte.setze(sortiert);
    fuelleTabelle();
    neuZeichnen();
  }

  /**
   * Nimmt jede Auswahl zurueck (zum Beispiel nach einem Wechsel des Depots); gezeigt wird dann wieder das groesste Papier.
   */
  public void zuruecksetzen()
  {
    this.markiert.clear();
    this.vergleich = false;
    this.fokus = null;
  }

  /**
   * Legt fest, woher der Verlauf des Gesamtdepots oben kommt.
   * @param titel der Titel des Diagramms (zum Beispiel "Gesamtdepot (Euro)"); null laesst den bisherigen stehen.
   * @param quelle die Quelle oder null, wenn es keinen Gesamtverlauf gibt.
   */
  public void setzeGesamtverlauf(String titel, Gesamtverlauf quelle)
  {
    if (titel != null)
      this.gesamtTitel = titel;
    this.gesamtQuelle = quelle;
  }

  /**
   * Liest die gespeicherten Kurse und den Gesamtverlauf neu (sie koennen sich in anderen Reitern geaendert haben) und zeichnet die
   * Diagramme. Muss im Oberflaechen-Thread laufen.
   */
  public void neuZeichnen()
  {
    if (this.mitKursverlauf)
    {
      try
      {
        this.kurse = this.speicher.kurse().values();
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to read prices for chart", e);
        this.kurse = new ArrayList<Kurs>();
      }
    }
    ladeGesamt();
    this.gesamtDiagramm.aktualisiere();
    if (this.mitKursverlauf)
      this.kursDiagramm.aktualisiere();
    markierungSetzen();
  }

  /**
   * Zeigt dieses Papier unten (wie ein Klick auf seine Zeile).
   * @param isin die ISIN.
   * @return true, wenn das Papier in der Liste steht.
   */
  public boolean zeigeNur(String isin)
  {
    boolean gefunden = false;
    for (Eintrag e : this.eintraege)
    {
      if (e.isin.equals(isin))
        gefunden = true;
    }
    if (!gefunden)
      return false;
    this.fokus = isin;
    this.vergleich = false;
    auswahlGeaendert();
    return true;
  }

  private void alleWaehlen(boolean an)
  {
    this.markiert.clear();
    if (an)
    {
      for (Eintrag e : this.eintraege)
        this.markiert.add(e.isin);
    }
    this.vergleich = true;
    haekchenSetzen();
    auswahlGeaendert();
  }

  /** Nach jeder Aenderung der Auswahl: Markierung in Liste und Torte nachziehen und den Kursverlauf neu zeichnen. */
  private void auswahlGeaendert()
  {
    markierungSetzen();
    if (this.mitKursverlauf)
      this.kursDiagramm.aktualisiere();
  }

  /** Markiert die Zeile des angeklickten Papiers und rueckt seine Scheibe heraus. */
  private void markierungSetzen()
  {
    this.torte.setMarkiert(this.vergleich ? null : this.fokus);
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    this.umschalten = true;
    try
    {
      this.tabelle.deselectAll();
      if (!this.vergleich && this.fokus != null)
      {
        TableItem[] items = this.tabelle.getItems();
        for (int i = 0; i < items.length; ++i)
        {
          if (items[i].getData() instanceof Eintrag && ((Eintrag) items[i].getData()).isin.equals(this.fokus))
          {
            this.tabelle.setSelection(i);
            this.tabelle.showItem(items[i]);
            break;
          }
        }
      }
    }
    finally
    {
      this.umschalten = false;
    }
  }

  private void haekchenSetzen()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    this.umschalten = true;
    try
    {
      for (TableItem it : this.tabelle.getItems())
      {
        if (it.getData() instanceof Eintrag)
          it.setChecked(this.markiert.contains(((Eintrag) it.getData()).isin));
      }
    }
    finally
    {
      this.umschalten = false;
    }
  }

  private void fuelleTabelle()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    this.umschalten = true;
    this.tabelle.setRedraw(false);
    try
    {
      this.tabelle.removeAll();
      bilderFreigeben();
      Display d = this.tabelle.getDisplay();
      for (int i = 0; i < this.eintraege.size(); ++i)
      {
        Eintrag e = this.eintraege.get(i);
        TableItem it = new TableItem(this.tabelle, SWT.NONE);
        it.setData(e);
        Image bild = farbfeld(d, Diagramme.farbe(i));
        this.bilder.add(bild);
        it.setImage(0, bild);
        it.setText(0, e.name != null ? e.name : "");
        it.setChecked(this.markiert.contains(e.isin));
      }
      spaltenbreite();
    }
    finally
    {
      this.tabelle.setRedraw(true);
      this.umschalten = false;
    }
  }

  private Image farbfeld(Display d, int[] rgb)
  {
    Image img = new Image(d, 12, 12);
    GC gc = new GC(img);
    Color c = new Color(d, rgb[0], rgb[1], rgb[2]);
    try
    {
      gc.setBackground(c);
      gc.fillRectangle(0, 0, 12, 12);
      gc.setForeground(d.getSystemColor(SWT.COLOR_WIDGET_NORMAL_SHADOW));
      gc.drawRectangle(0, 0, 11, 11);
    }
    finally
    {
      c.dispose();
      gc.dispose();
    }
    return img;
  }

  private void bilderFreigeben()
  {
    for (Image b : this.bilder)
    {
      if (!b.isDisposed())
        b.dispose();
    }
    this.bilder.clear();
  }

  /**
   * Zeichnet die Spalten Anteil (Wert und ein Balken in der Farbe des Papiers) und G/V (gruen bei Gewinn, rot bei Verlust)
   * selbst; die Zellen haben deshalb keinen eigenen Text.
   */
  private void zeichneAnteil(Event event)
  {
    if ((event.index != 1 && event.index != 2) || !(event.item instanceof TableItem) || !(event.item.getData() instanceof Eintrag))
      return;
    TableItem it = (TableItem) event.item;
    Eintrag e = (Eintrag) it.getData();
    if (event.index == 2)
    {
      if (e.gewinnProzent == null)
        return;
      Rectangle r = it.getBounds(2);
      GC g = event.gc;
      String t = DepotView.vorzeichen(e.gewinnProzent) + " %";
      Point x = g.textExtent(t);
      int farbe = e.gewinnProzent.signum() > 0 ? SWT.COLOR_DARK_GREEN : (e.gewinnProzent.signum() < 0 ? SWT.COLOR_DARK_RED : -1);
      g.setForeground(farbe >= 0 ? this.tabelle.getDisplay().getSystemColor(farbe) : this.tabelle.getForeground());
      g.drawString(t, r.x + 4, r.y + (r.height - x.y) / 2, true);
      return;
    }
    if (e.anteil == null)
      return;
    int index = this.eintraege.indexOf(e);
    Rectangle b = it.getBounds(1);
    GC gc = event.gc;
    String text = DepotView.ZahlFormatter.zahl(e.anteil, 2) + " %";
    Point ext = gc.textExtent(text);
    int textBreite = gc.textExtent("100,00 %").x + 8;
    int platz = b.width - textBreite - 12;
    if (this.maxAnteil > 0 && platz > 4)
    {
      int laenge = (int) Math.round(platz * Math.min(1d, e.anteil.doubleValue() / this.maxAnteil));
      int[] f = Diagramme.farbe(index);
      Color c = new Color(gc.getDevice(), f[0], f[1], f[2]);
      try
      {
        gc.setBackground(c);
        gc.fillRectangle(b.x + textBreite + 4, b.y + (b.height - 8) / 2, Math.max(1, laenge), 8);
      }
      finally
      {
        c.dispose();
      }
    }
    gc.setForeground(this.tabelle.getForeground());
    gc.drawString(text, b.x + 4, b.y + (b.height - ext.y) / 2, true);
  }

  // ---------------------------------------------------------------- Diagramme

  /** Liest den Gesamtverlauf aus der Quelle: ein Depot unveraendert, mehrere als Summe (jeweils letzter bekannter Wert). */
  private void ladeGesamt()
  {
    this.gesamtPunkte = new ArrayList<Punkt>();
    this.gesamtOhneKurs = 0;
    this.gesamtFehler = null;
    if (this.gesamtQuelle == null)
      return;
    try
    {
      List<Entwicklung> liste = this.gesamtQuelle.liefere();
      List<List<Punkt>> reihen = new ArrayList<List<Punkt>>();
      for (Entwicklung e : liste)
      {
        if (e.getPunkte().size() > 0)
          reihen.add(e.getPunkte());
        this.gesamtOhneKurs += e.getTageOhneKurs();
      }
      if (reihen.size() == 1)
        this.gesamtPunkte = reihen.get(0);
      else if (reihen.size() > 1)
        this.gesamtPunkte = Verlauf.gesamt(reihen);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build total development", e);
      this.gesamtFehler = "Der Verlauf konnte nicht erstellt werden";
    }
  }

  private VerlaufDiagramm.Daten gesamtDaten(Zeitraum z)
  {
    if (this.gesamtQuelle == null)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + ": kein Verlauf verf\u00fcgbar", null, null);
    if (this.gesamtFehler != null)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + ": " + this.gesamtFehler, null, null);
    if (this.gesamtPunkte.size() == 0)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + ": noch kein gespeicherter Stand", null, null);
    List<Punkt> p = VerlaufDiagramm.ausschnitt(this.gesamtPunkte, z);
    String titel = this.gesamtTitel;
    if (this.gesamtOhneKurs > 0)
      titel += " \u2013 " + this.gesamtOhneKurs + (this.gesamtOhneKurs == 1 ? " Tag" : " Tage") + " ohne vollst\u00e4ndige Kurse nicht dargestellt";
    if (p.size() < 2)
      titel += this.gesamtPunkte.size() < 2 ? " \u2013 erst ein Punkt gespeichert, f\u00fcr eine Linie braucht es mindestens zwei"
          : " \u2013 im Zeitraum weniger als zwei Punkte, einen l\u00e4ngeren Zeitraum w\u00e4hlen";
    List<VerlaufDiagramm.Linie> l = new ArrayList<VerlaufDiagramm.Linie>();
    l.add(new VerlaufDiagramm.Linie("Gesamtdepot", p, new int[] {0x20, 0x20, 0x20}, false));
    return new VerlaufDiagramm.Daten(titel, l, ART_GESAMT);
  }

  /** Die Daten fuer den Kursverlauf unten: das angeklickte Papier oder, bei Haekchen, der Vergleich der angekreuzten. */
  private VerlaufDiagramm.Daten kursDaten(Zeitraum z)
  {
    try
    {
      return baue(z);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build price chart", e);
      return new VerlaufDiagramm.Daten("Der Kursverlauf konnte nicht erstellt werden", null, null);
    }
  }

  private VerlaufDiagramm.Daten baue(Zeitraum z)
  {
    if (this.eintraege.size() == 0)
      return new VerlaufDiagramm.Daten("Keine Papiere in diesem Depot", null, null);
    List<Integer> gewaehlt = new ArrayList<Integer>();
    for (int i = 0; i < this.eintraege.size(); ++i)
    {
      String isin = this.eintraege.get(i).isin;
      if (this.vergleich ? this.markiert.contains(isin) : isin.equals(this.fokus))
        gewaehlt.add(i);
    }
    if (gewaehlt.size() == 0)
      return new VerlaufDiagramm.Daten("Kein Papier gew\u00e4hlt \u2013 ein Papier anklicken oder mehrere ankreuzen", null, null);
    if (gewaehlt.size() == 1)
      return eines(gewaehlt.get(0), z);
    return mehrere(gewaehlt, z);
  }

  private VerlaufDiagramm.Daten eines(int index, Zeitraum z)
  {
    Eintrag a = this.eintraege.get(index);
    Verlauf.Kursreihe r = Verlauf.kurse(this.kurse, a.kursSchluessel, z);
    if (a.anleihe && !"%".equals(r.getEinheit()))
      return new VerlaufDiagramm.Daten(a.name + ": f\u00fcr Anleihen sind keine Kurse in Prozent gespeichert", null, null);
    if (r.getPunkte().size() == 0)
      return new VerlaufDiagramm.Daten(a.name + ": keine gespeicherten Kurse im Zeitraum", null, null);
    List<VerlaufDiagramm.Linie> linien = new ArrayList<VerlaufDiagramm.Linie>();
    linien.add(new VerlaufDiagramm.Linie(a.name, r.getPunkte(), Diagramme.farbe(index), false));
    // Einstandskurs als waagerechte Hilfslinie, wenn er in derselben Einheit vorliegt (Euro je Stueck)
    if (a.einstandskurs != null && a.einstandskurs.signum() > 0 && r.getEinheit() != null && r.getEinheit().equalsIgnoreCase(a.einstandEinheit)
        && r.getPunkte().size() > 1)
    {
      List<Punkt> ek = new ArrayList<Punkt>();
      ek.add(new Punkt(r.getPunkte().get(0).getTag(), a.einstandskurs));
      ek.add(new Punkt(r.getPunkte().get(r.getPunkte().size() - 1).getTag(), a.einstandskurs));
      linien.add(new VerlaufDiagramm.Linie("Einstandskurs", ek, GRAU, true));
    }
    String titel = a.name + ": Kurs in " + r.getEinheit();
    if (r.getPunkte().size() < 2)
      titel += " \u2013 nur ein Kurs im Zeitraum, f\u00fcr eine Linie braucht es mindestens zwei";
    return new VerlaufDiagramm.Daten(titel, linien, "Kurs\u00e4nderung");
  }

  private VerlaufDiagramm.Daten mehrere(List<Integer> gewaehlt, Zeitraum z)
  {
    // Gemeinsames Zeitfenster: Es endet am letzten Kurs der gewaehlten Papiere.
    Date ende = null;
    for (int i : gewaehlt)
    {
      Date t = Verlauf.letzterTag(this.kurse, this.eintraege.get(i).kursSchluessel);
      if (t != null && (ende == null || t.after(ende)))
        ende = t;
    }
    Date von = z != null ? z.von(ende) : null;
    int ohne = 0;
    List<VerlaufDiagramm.Linie> linien = new ArrayList<VerlaufDiagramm.Linie>();
    for (int i : gewaehlt)
    {
      Eintrag a = this.eintraege.get(i);
      Verlauf.Kursreihe r = Verlauf.kurseAb(this.kurse, a.kursSchluessel, von);
      if (a.anleihe && !"%".equals(r.getEinheit()))
      {
        ++ohne;
        continue;
      }
      List<Punkt> idx = Verlauf.indexiert(r.getPunkte());
      if (idx.size() < 2)
      {
        ++ohne;
        continue;
      }
      linien.add(new VerlaufDiagramm.Linie(a.name, idx, Diagramme.farbe(i), false));
    }
    if (linien.size() == 0)
      return new VerlaufDiagramm.Daten("Keine gespeicherten Kurse im Zeitraum f\u00fcr die gew\u00e4hlten Papiere", null, null);
    String titel = "Kursverlauf im Vergleich, Index 100 = erster Kurs im Zeitraum (" + linien.size() + (linien.size() == 1 ? " Papier" : " Papiere") + ")";
    if (ohne > 0)
      titel += " \u2013 " + ohne + " ohne ausreichend Kurse im Zeitraum";
    return new VerlaufDiagramm.Daten(titel, linien, "Kurs\u00e4nderung");
  }
}
