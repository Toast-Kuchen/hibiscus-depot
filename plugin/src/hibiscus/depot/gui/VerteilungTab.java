package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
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
import de.willuhn.jameica.hbci.gui.chart.LineChartData;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.Zeitraum;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Der Reiter "Verteilung": links die Torte und die Liste der Papiere (Farbfeld, Anteil, Gewinn/Verlust in Prozent),
 * rechts der Kursverlauf. Ein Haekchen (oder ein Klick auf die Zeile) blendet die Linie des Papiers ein oder aus,
 * ein Doppelklick zeigt nur dieses Papier. Ist genau ein Papier gewaehlt, steht sein Kurs in der eigenen Einheit
 * da, mit dem Einstandskurs als waagerechter Linie, wenn er in derselben Einheit vorliegt. Bei mehreren
 * Papieren steht jede Linie am Anfang des Zeitraums auf 100, weil die Kurse sehr verschieden hoch sind. Das sind
 * reine Kursverlaeufe: Kaeufe, Verkaeufe und Ausschuettungen sind nicht eingerechnet. Fehlende Kurse werden nicht
 * ergaenzt.
 */
public class VerteilungTab implements Part
{
  /** Ein Papier in der Liste. */
  static class Eintrag
  {
    private final String isin;
    private final String name;
    private final boolean anleihe;
    private final BigDecimal anteil;
    private final BigDecimal gewinnProzent;
    private final BigDecimal einstandskurs;
    private final String einstandEinheit;

    private Eintrag(Position p)
    {
      this.isin = p.getIsin() != null && p.getIsin().length() > 0 ? p.getIsin() : p.getName();
      this.name = p.getName() != null && p.getName().length() > 0 ? p.getName() : p.getIsin();
      this.anleihe = "Nennwert".equals(p.getBestandsart()) || "%".equals(p.getKursEinheit());
      this.anteil = p.getAnteil();
      this.gewinnProzent = p.getGewinnProzent();
      this.einstandskurs = p.getEinstandskurs();
      this.einstandEinheit = p.getEinstandEinheit();
    }
  }

  private final static int[] GRAU = {0x60, 0x60, 0x60};

  private final DepotSpeicher speicher;
  private final TortePart torte = new TortePart();
  private final Diagramme.LinienDiagramm diagramm = new Diagramme.LinienDiagramm();
  private final List<Eintrag> eintraege = new ArrayList<Eintrag>();
  private final Set<String> abgewaehlt = new HashSet<String>();
  private final List<Button> zeitKnoepfe = new ArrayList<Button>();
  private final List<Image> bilder = new ArrayList<Image>();
  private Collection<Kurs> kurse = new ArrayList<Kurs>();
  private Zeitraum zeitraum = Zeitraum.JAHR;
  private double maxAnteil = 0d;
  private Table tabelle = null;
  private boolean umschalten = false;

  /**
   * @param speicher der Speicher, aus dem die gespeicherten Kurse kommen.
   */
  public VerteilungTab(DepotSpeicher speicher)
  {
    this.speicher = speicher;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    SashForm sash = new SashForm(parent, SWT.HORIZONTAL);
    sash.setLayoutData(new GridData(GridData.FILL_BOTH));

    // ---- links: Torte und Liste
    Composite links = Diagramme.huelle(sash);
    this.torte.setLegende(false);
    this.torte.setFesteHoehe(190);
    this.torte.paint(links);

    this.tabelle = new Table(links, SWT.CHECK | SWT.FULL_SELECTION | SWT.BORDER | SWT.V_SCROLL);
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
        if (umschalten || !(event.item instanceof TableItem))
          return;
        TableItem it = (TableItem) event.item;
        if (event.detail != SWT.CHECK)
        {
          // Klick auf die Zeile statt auf das Kaestchen: genauso umschalten. Die Auswahl wird gleich wieder
          // aufgehoben, damit auch ein zweiter Klick auf dieselbe Zeile ankommt.
          it.setChecked(!it.getChecked());
          tabelle.deselectAll();
        }
        waehle(it);
      }
    });
    this.tabelle.addListener(SWT.DefaultSelection, new Listener()
    {
      public void handleEvent(Event event)
      {
        if (event.item instanceof TableItem && event.item.getData() instanceof Eintrag)
          zeigeNur(((Eintrag) event.item.getData()).isin);
      }
    });
    this.tabelle.addDisposeListener(new DisposeListener()
    {
      public void widgetDisposed(DisposeEvent e)
      {
        bilderFreigeben();
      }
    });

    Composite knoepfe = new Composite(links, SWT.NONE);
    GridLayout kl = new GridLayout(3, false);
    kl.marginWidth = 0;
    kl.marginHeight = 2;
    knoepfe.setLayout(kl);
    knoepfe.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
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
    tipp.setText("Klick schaltet ein Papier ein oder aus, Doppelklick zeigt nur dieses.");
    tipp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    // ---- rechts: Zeitraum und Diagramm
    Composite rechts = Diagramme.huelle(sash);
    Composite leiste = new Composite(rechts, SWT.NONE);
    Zeitraum[] zr = Zeitraum.values();
    GridLayout ll = new GridLayout(zr.length + 1, false);
    ll.marginWidth = 0;
    ll.marginHeight = 2;
    leiste.setLayout(ll);
    leiste.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    Label zl = new Label(leiste, SWT.NONE);
    zl.setText("Zeitraum:");
    for (final Zeitraum z : zr)
    {
      Button b = new Button(leiste, SWT.TOGGLE);
      b.setText(z.getText());
      b.setData(z);
      b.setSelection(z == this.zeitraum);
      b.addSelectionListener(new SelectionAdapter()
      {
        public void widgetSelected(SelectionEvent e)
        {
          zeitraum = z;
          knoepfeAbgleichen();
          zeichne();
        }
      });
      this.zeitKnoepfe.add(b);
    }
    this.diagramm.paint(rechts);

    sash.setWeights(new int[] {40, 60});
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

  private void knoepfeAbgleichen()
  {
    for (Button b : this.zeitKnoepfe)
      b.setSelection(b.getData() == this.zeitraum);
  }

  /**
   * Setzt die Papiere der Liste, zeichnet Torte und Liste und liest die Kurse neu. Muss im Oberflaechen-Thread laufen.
   * Was der Benutzer abgewaehlt hat, bleibt abgewaehlt (je ISIN).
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
    this.torte.setze(sortiert);
    fuelleTabelle();
    neuZeichnen();
  }

  /**
   * Macht alle Papiere wieder sichtbar (zum Beispiel nach einem Wechsel des Depots).
   */
  public void zuruecksetzen()
  {
    this.abgewaehlt.clear();
  }

  /**
   * Liest die gespeicherten Kurse neu (sie koennen sich im Reiter Kurse geaendert haben) und zeichnet das Diagramm.
   * Muss im Oberflaechen-Thread laufen.
   */
  public void neuZeichnen()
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
    zeichne();
  }

  /**
   * Zeigt nur dieses Papier im Diagramm (Drill-down).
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
    for (Eintrag e : this.eintraege)
    {
      if (e.isin.equals(isin))
        this.abgewaehlt.remove(e.isin);
      else
        this.abgewaehlt.add(e.isin);
    }
    haekchenSetzen();
    zeichne();
    return true;
  }

  private void alleWaehlen(boolean an)
  {
    for (Eintrag e : this.eintraege)
    {
      if (an)
        this.abgewaehlt.remove(e.isin);
      else
        this.abgewaehlt.add(e.isin);
    }
    haekchenSetzen();
    zeichne();
  }

  private void waehle(TableItem it)
  {
    if (!(it.getData() instanceof Eintrag))
      return;
    Eintrag e = (Eintrag) it.getData();
    if (it.getChecked())
      this.abgewaehlt.remove(e.isin);
    else
      this.abgewaehlt.add(e.isin);
    zeichne();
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
          it.setChecked(!this.abgewaehlt.contains(((Eintrag) it.getData()).isin));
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
        it.setChecked(!this.abgewaehlt.contains(e.isin));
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

  // ---------------------------------------------------------------- Diagramm

  private void zeichne()
  {
    List<LineChartData> linien = new ArrayList<LineChartData>();
    String titel;
    try
    {
      titel = baue(linien);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build price chart", e);
      linien.clear();
      titel = "Der Kursverlauf konnte nicht erstellt werden";
    }
    this.diagramm.setze(titel, linien);
  }

  private String baue(List<LineChartData> linien)
  {
    if (this.eintraege.size() == 0)
      return "Keine Papiere in diesem Depot";
    List<Integer> gewaehlt = new ArrayList<Integer>();
    for (int i = 0; i < this.eintraege.size(); ++i)
    {
      if (!this.abgewaehlt.contains(this.eintraege.get(i).isin))
        gewaehlt.add(i);
    }
    if (gewaehlt.size() == 0)
      return "Kein Papier gew\u00e4hlt \u2013 links ein oder mehrere Papiere ankreuzen";
    if (gewaehlt.size() == 1)
      return eines(gewaehlt.get(0), linien);
    return mehrere(gewaehlt, linien);
  }

  private String eines(int index, List<LineChartData> linien)
  {
    Eintrag a = this.eintraege.get(index);
    Verlauf.Kursreihe r = Verlauf.kurse(this.kurse, a.isin, this.zeitraum);
    if (a.anleihe && !"%".equals(r.getEinheit()))
      return a.name + ": f\u00fcr Anleihen sind keine Kurse in Prozent gespeichert";
    if (r.getPunkte().size() == 0)
      return a.name + ": keine gespeicherten Kurse im Zeitraum";
    linien.add(Diagramme.linie(a.name, r.getPunkte(), Diagramme.farbe(index), false));
    // Einstandskurs als waagerechte Linie, wenn er in derselben Einheit vorliegt (Euro je Stueck)
    if (a.einstandskurs != null && a.einstandskurs.signum() > 0 && r.getEinheit() != null && r.getEinheit().equalsIgnoreCase(a.einstandEinheit)
        && r.getPunkte().size() > 1)
    {
      List<Punkt> ek = new ArrayList<Punkt>();
      ek.add(new Punkt(r.getPunkte().get(0).getTag(), a.einstandskurs));
      ek.add(new Punkt(r.getPunkte().get(r.getPunkte().size() - 1).getTag(), a.einstandskurs));
      linien.add(Diagramme.linie("Einstandskurs", ek, GRAU, false));
    }
    String titel = a.name + ": Kurs in " + r.getEinheit();
    if (r.getPunkte().size() < 2)
      titel += " \u2013 nur ein Kurs im Zeitraum, f\u00fcr eine Linie braucht es mindestens zwei";
    return titel;
  }

  private String mehrere(List<Integer> gewaehlt, List<LineChartData> linien)
  {
    // Gemeinsames Zeitfenster: Es endet am letzten Kurs der gewaehlten Papiere.
    Date ende = null;
    for (int i : gewaehlt)
    {
      Date t = Verlauf.letzterTag(this.kurse, this.eintraege.get(i).isin);
      if (t != null && (ende == null || t.after(ende)))
        ende = t;
    }
    Date von = this.zeitraum != null ? this.zeitraum.von(ende) : null;
    int ohne = 0;
    for (int i : gewaehlt)
    {
      Eintrag a = this.eintraege.get(i);
      Verlauf.Kursreihe r = Verlauf.kurseAb(this.kurse, a.isin, von);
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
      linien.add(Diagramme.linie(a.name, idx, Diagramme.farbe(i), false));
    }
    if (linien.size() == 0)
      return "Keine gespeicherten Kurse im Zeitraum f\u00fcr die gew\u00e4hlten Papiere";
    String titel = "Kursverlauf im Vergleich, Index 100 = erster Kurs im Zeitraum (" + linien.size() + (linien.size() == 1 ? " Papier" : " Papiere") + ")";
    if (ohne > 0)
      titel += " \u2013 " + ohne + " ohne ausreichend Kurse im Zeitraum";
    return titel;
  }
}
