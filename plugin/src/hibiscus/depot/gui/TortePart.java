package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseMoveListener;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

import de.willuhn.jameica.gui.Part;
import de.willuhn.jameica.system.Application;
import hibiscus.depot.model.Position;

/**
 * Tortendiagramm, selbst gezeichnet (kein Zusatzpaket noetig). Es zeigt die Kurswerte der Papiere eines Depots oder die Werte der
 * Depots. Eintraege ohne Wert kommen nicht vor, weil nichts geschaetzt wird. Ab der neunten Scheibe werden die Reste zu "Weitere"
 * zusammengefasst. Ein Klick auf eine Scheibe meldet deren Schluessel an den Auswahl-Listener; die markierte Scheibe ist ein
 * Stueck herausgerueckt. Zeigt man den Mauszeiger auf eine Scheibe, steht der Name mit Anteil und Wert im Tooltip.
 */
public class TortePart implements Part
{
  /** Ab so vielen Scheiben werden die Reste zu "Weitere" zusammengefasst (die beiden Grautoene bleiben der Liste). */
  private final static int MAX_SCHEIBEN = Diagramme.anzahlFarben() - 2;
  private final static RGB WEITERE = new RGB(0x87, 0x87, 0x87);
  /** So viele Pixel ruckt die markierte Scheibe heraus. */
  private final static int HERAUS = 8;

  private Canvas canvas = null;
  private Cursor hand = null;
  private final List<Scheibe> scheiben = new ArrayList<Scheibe>();
  private String waehrung = "";
  private boolean legende = true;
  private boolean legendeMitWert = true;
  private int maxZeichen = 42;
  private int mindesthoehe = 220;
  private int festeHoehe = 0;
  private String markiert = null;
  private Consumer<String> auswahl = null;

  // Geometrie der zuletzt gezeichneten Torte, fuer Klick und Tooltip.
  private int geoX = 0;
  private int geoY = 0;
  private int geoD = 0;

  /** Ein Stueck der Torte, bevor Reste zusammengefasst werden. */
  public static class Stueck
  {
    private final String name;
    private final String schluessel;
    private final BigDecimal wert;
    private int farbe = -1;

    /**
     * @param name der Name in Legende und Tooltip.
     * @param schluessel der Schluessel, den ein Klick meldet (zum Beispiel die ISIN oder die ID des Depots), oder null.
     * @param wert der Wert, groesser null.
     */
    public Stueck(String name, String schluessel, BigDecimal wert)
    {
      this.name = name;
      this.schluessel = schluessel;
      this.wert = wert;
    }

    /**
     * Legt die Farbe fest (Nummer in der Farbreihe von {@link Diagramme#farbe(int)}). Ohne Angabe bekommt das Stueck die Farbe seines
     * Rangs nach Wert; mit Angabe behaelt es sie, auch wenn andere Stuecke wegfallen.
     * @param farbe die Nummer der Farbe, oder -1 fuer die automatische.
     * @return dieses Stueck.
     */
    public Stueck setFarbe(int farbe)
    {
      this.farbe = farbe;
      return this;
    }
  }

  private static class Scheibe
  {
    private final String name;
    private final String schluessel;
    private final BigDecimal wert;
    private final boolean weitere;
    private int farbe = -1;
    private double von = 0d;
    private double bis = 0d;

    private Scheibe(String name, String schluessel, BigDecimal wert, boolean weitere)
    {
      this.name = name;
      this.schluessel = schluessel;
      this.wert = wert;
      this.weitere = weitere;
    }
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    this.canvas = new Canvas(parent, SWT.DOUBLE_BUFFERED);
    GridData gd = new GridData(GridData.FILL_BOTH);
    gd.minimumHeight = this.mindesthoehe;
    if (this.festeHoehe > 0)
    {
      gd = new GridData(SWT.FILL, SWT.TOP, true, false);
      gd.heightHint = this.festeHoehe;
    }
    this.canvas.setLayoutData(gd);
    this.hand = new Cursor(this.canvas.getDisplay(), SWT.CURSOR_HAND);
    this.canvas.addDisposeListener(new org.eclipse.swt.events.DisposeListener()
    {
      public void widgetDisposed(org.eclipse.swt.events.DisposeEvent e)
      {
        if (hand != null && !hand.isDisposed())
          hand.dispose();
      }
    });
    this.canvas.addPaintListener(new PaintListener()
    {
      public void paintControl(PaintEvent e)
      {
        zeichne(e.gc);
      }
    });
    this.canvas.addMouseListener(new MouseAdapter()
    {
      public void mouseDown(MouseEvent e)
      {
        if (e.button != 1)
          return;
        Scheibe s = scheibeBei(e.x, e.y);
        if (s != null && s.schluessel != null && auswahl != null)
          auswahl.accept(s.schluessel);
      }
    });
    this.canvas.addMouseMoveListener(new MouseMoveListener()
    {
      public void mouseMove(MouseEvent e)
      {
        Scheibe s = scheibeBei(e.x, e.y);
        canvas.setCursor(s != null && s.schluessel != null && auswahl != null ? hand : null);
        canvas.setToolTipText(s != null ? beschreibung(s) : null);
      }
    });
  }

  /**
   * @param legende false, wenn die Legende fehlen soll (die Torte steht dann mittig); sinnvoll, wenn daneben eine Liste
   *          mit denselben Farben steht. Vor {@link #paint(Composite)} aufrufen.
   */
  public void setLegende(boolean legende)
  {
    this.legende = legende;
  }

  /**
   * @param mitWert false, wenn die Legende nur Name und Prozent zeigen soll, ohne den Wert.
   */
  public void setLegendeMitWert(boolean mitWert)
  {
    this.legendeMitWert = mitWert;
  }

  /**
   * @param zeichen so viele Zeichen eines Namens zeigt die Legende hoechstens.
   */
  public void setMaxZeichen(int zeichen)
  {
    this.maxZeichen = Math.max(8, zeichen);
  }

  /**
   * @param hoehe die Mindesthoehe in Pixeln. Vor {@link #paint(Composite)} aufrufen.
   */
  public void setMindesthoehe(int hoehe)
  {
    this.mindesthoehe = hoehe;
  }

  /**
   * @param hoehe feste Hoehe in Pixeln (die Torte waechst dann nicht mit); 0 fuellt den verfuegbaren Platz. Vor
   *          {@link #paint(Composite)} aufrufen.
   */
  public void setFesteHoehe(int hoehe)
  {
    this.festeHoehe = hoehe;
  }

  /**
   * @param listener wird mit dem Schluessel der Scheibe aufgerufen, auf die geklickt wurde (nicht bei "Weitere").
   */
  public void setAuswahlListener(Consumer<String> listener)
  {
    this.auswahl = listener;
  }

  /**
   * Rueckt die Scheibe mit diesem Schluessel heraus.
   * @param schluessel der Schluessel oder null fuer keine.
   */
  public void setMarkiert(String schluessel)
  {
    this.markiert = schluessel;
    if (this.canvas != null && !this.canvas.isDisposed())
      this.canvas.redraw();
  }

  /**
   * Setzt die Kurswerte der Papiere und zeichnet neu. Muss im Oberflaechen-Thread aufgerufen werden.
   * @param positionen die Positionen; der Schluessel einer Scheibe ist die ISIN, ohne ISIN der Name.
   */
  public void setze(List<Position> positionen)
  {
    String w = "";
    List<Stueck> stuecke = new ArrayList<Stueck>();
    for (Position p : positionen)
    {
      if (p.getWert() == null || p.getWert().signum() <= 0)
        continue;
      if (p.getWertWaehrung() != null)
        w = p.getWertWaehrung();
      String name = p.getName() != null && p.getName().length() > 0 ? p.getName() : p.getIsin();
      String schluessel = p.getIsin() != null && p.getIsin().length() > 0 ? p.getIsin() : p.getName();
      stuecke.add(new Stueck(name, schluessel, p.getWert()));
    }
    setzeStuecke(stuecke, w);
  }

  /**
   * Setzt die Stuecke und zeichnet neu. Muss im Oberflaechen-Thread aufgerufen werden.
   * @param stuecke die Stuecke; solche ohne Wert groesser null werden uebergangen.
   * @param waehrung die Waehrung der Werte.
   */
  public void setzeStuecke(List<Stueck> stuecke, String waehrung)
  {
    this.scheiben.clear();
    this.waehrung = waehrung != null ? waehrung : "";
    List<Stueck> alle = new ArrayList<Stueck>();
    for (Stueck s : stuecke)
    {
      if (s.wert != null && s.wert.signum() > 0)
        alle.add(s);
    }
    Collections.sort(alle, new Comparator<Stueck>()
    {
      public int compare(Stueck a, Stueck b)
      {
        return b.wert.compareTo(a.wert);
      }
    });
    BigDecimal rest = BigDecimal.ZERO;
    for (int i = 0; i < alle.size(); ++i)
    {
      Stueck s = alle.get(i);
      if (i < MAX_SCHEIBEN)
      {
        Scheibe sch = new Scheibe(s.name != null ? s.name : "", s.schluessel, s.wert, false);
        sch.farbe = s.farbe >= 0 ? s.farbe : i;
        this.scheiben.add(sch);
      }
      else
        rest = rest.add(s.wert);
    }
    if (rest.signum() > 0)
      this.scheiben.add(new Scheibe("Weitere", null, rest, true));
    if (this.canvas != null && !this.canvas.isDisposed())
      this.canvas.redraw();
  }

  private BigDecimal summe()
  {
    BigDecimal summe = BigDecimal.ZERO;
    for (Scheibe s : this.scheiben)
      summe = summe.add(s.wert);
    return summe;
  }

  /** Rechnet die Winkel (Grad im Uhrzeigersinn ab oben) der Scheiben aus. */
  private void winkelBerechnen()
  {
    double gesamt = summe().doubleValue();
    double kumuliert = 0d;
    for (int i = 0; i < this.scheiben.size(); ++i)
    {
      Scheibe s = this.scheiben.get(i);
      s.von = Math.round(kumuliert * 360d);
      kumuliert += s.wert.doubleValue() / gesamt;
      s.bis = (i == this.scheiben.size() - 1) ? 360d : Math.round(kumuliert * 360d);
    }
  }

  private Scheibe scheibeBei(int x, int y)
  {
    if (this.scheiben.size() == 0 || this.geoD <= 0 || summe().signum() <= 0)
      return null;
    double cx = this.geoX + this.geoD / 2d;
    double cy = this.geoY + this.geoD / 2d;
    double dx = x - cx;
    double dy = y - cy;
    // Eine herausgerueckte Scheibe darf auch ueber den Rand hinaus getroffen werden.
    if (Math.sqrt(dx * dx + dy * dy) > this.geoD / 2d + HERAUS)
      return null;
    double winkel = Math.toDegrees(Math.atan2(dx, -dy)); // 0 oben, im Uhrzeigersinn
    if (winkel < 0)
      winkel += 360d;
    winkelBerechnen();
    for (Scheibe s : this.scheiben)
    {
      if (winkel >= s.von && winkel < s.bis)
        return s;
    }
    return this.scheiben.get(this.scheiben.size() - 1);
  }

  private String beschreibung(Scheibe s)
  {
    NumberFormat pf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
    pf.setMinimumFractionDigits(1);
    pf.setMaximumFractionDigits(2);
    NumberFormat wf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
    wf.setMinimumFractionDigits(2);
    wf.setMaximumFractionDigits(2);
    double prozent = s.wert.doubleValue() / summe().doubleValue() * 100d;
    return s.name + ": " + pf.format(prozent) + " % (" + wf.format(s.wert) + " " + this.waehrung + ")";
  }

  private void zeichne(GC gc)
  {
    Point size = this.canvas.getSize();
    gc.setAntialias(SWT.ON);
    gc.setBackground(this.canvas.getBackground());
    gc.fillRectangle(0, 0, size.x, size.y);

    BigDecimal summe = summe();
    this.geoD = 0;
    if (summe.signum() <= 0)
    {
      gc.setForeground(this.canvas.getForeground());
      gc.drawString("Noch keine Daten f\u00fcr die Verteilung.", 12, 12, true);
      return;
    }

    int rand = 12 + HERAUS;
    int d = this.legende ? Math.min(size.y - 2 * rand, Math.max(60, size.x / 2 - 2 * rand)) : Math.min(size.y, size.x) - 2 * rand;
    if (d < 40)
      d = 40;
    int x0 = this.legende ? rand : Math.max(rand, (size.x - d) / 2);
    int y0 = this.legende ? rand : Math.max(rand, (size.y - d) / 2);
    this.geoX = x0;
    this.geoY = y0;
    this.geoD = d;
    winkelBerechnen();

    Color[] farben = new Color[this.scheiben.size()];
    try
    {
      for (int i = 0; i < farben.length; ++i)
      {
        if (!this.scheiben.get(i).weitere)
        {
          int[] f = Diagramme.farbe(this.scheiben.get(i).farbe >= 0 ? this.scheiben.get(i).farbe : i);
          farben[i] = new Color(gc.getDevice(), f[0], f[1], f[2]);
        }
        else
          farben[i] = new Color(gc.getDevice(), WEITERE);
      }

      for (int i = 0; i < this.scheiben.size(); ++i)
      {
        Scheibe s = this.scheiben.get(i);
        int a0 = (int) s.von;
        int bogen = (int) s.bis - a0;
        if (bogen <= 0)
          continue;
        gc.setBackground(farben[i]);
        if (this.scheiben.size() == 1)
          gc.fillOval(x0, y0, d, d);
        else
        {
          int dx = 0;
          int dy = 0;
          if (this.markiert != null && this.markiert.equals(s.schluessel))
          {
            double mitte = Math.toRadians((s.von + s.bis) / 2d);
            dx = (int) Math.round(Math.sin(mitte) * HERAUS);
            dy = (int) Math.round(-Math.cos(mitte) * HERAUS);
          }
          // Start oben (90 Grad), im Uhrzeigersinn (negativer Bogen).
          gc.fillArc(x0 + dx, y0 + dy, d, d, 90 - a0, -bogen);
          gc.setForeground(this.canvas.getBackground());
          gc.setLineWidth(2);
          gc.drawArc(x0 + dx, y0 + dy, d, d, 90 - a0, -bogen);
        }
      }

      NumberFormat pf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
      pf.setMinimumFractionDigits(1);
      pf.setMaximumFractionDigits(2);
      NumberFormat wf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
      wf.setMinimumFractionDigits(2);
      wf.setMaximumFractionDigits(2);

      if (!this.legende)
        return;
      int lx = x0 + d + 2 * rand;
      int zeile = gc.getFontMetrics().getHeight() + 8;
      int ly = Math.max(rand, y0 + d / 2 - (this.scheiben.size() * zeile) / 2);
      gc.setLineWidth(1);
      double gesamt = summe.doubleValue();
      for (int i = 0; i < this.scheiben.size(); ++i)
      {
        Scheibe s = this.scheiben.get(i);
        gc.setBackground(farben[i]);
        gc.fillRectangle(lx, ly + 3, 12, 12);
        gc.setForeground(this.canvas.getForeground());
        String name = s.name.length() > this.maxZeichen ? s.name.substring(0, this.maxZeichen - 1) + "\u2026" : s.name;
        double prozent = s.wert.doubleValue() / gesamt * 100d;
        String text = name + "   " + pf.format(prozent) + " %";
        if (this.legendeMitWert)
          text += "   (" + wf.format(s.wert) + " " + this.waehrung + ")";
        gc.drawString(text, lx + 20, ly, true);
        ly += zeile;
      }
    }
    finally
    {
      for (Color c : farben)
      {
        if (c != null)
          c.dispose();
      }
    }
  }
}
