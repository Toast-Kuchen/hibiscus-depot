package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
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
 * Tortendiagramm der Kurswerte mit Legende, selbst gezeichnet (kein Zusatzpaket noetig). Positionen ohne
 * Kurswert kommen nicht vor, weil nichts geschaetzt wird. Ab der neunten Position werden die Reste zu
 * "Weitere" zusammengefasst.
 */
public class TortePart implements Part
{
  private final static RGB[] FARBEN = {
      new RGB(0x25, 0x7d, 0xe0), new RGB(0xf4, 0x72, 0x30), new RGB(0x00, 0xb8, 0x94), new RGB(0xf2, 0xa6, 0x00),
      new RGB(0xee, 0x7f, 0xac), new RGB(0x00, 0x8a, 0x17), new RGB(0x6a, 0x4c, 0xe2), new RGB(0xec, 0x46, 0x47)};
  private final static RGB WEITERE = new RGB(0x87, 0x87, 0x87);

  private Canvas canvas = null;
  private final List<Scheibe> scheiben = new ArrayList<Scheibe>();
  private String waehrung = "";

  private static class Scheibe
  {
    private final String name;
    private final BigDecimal wert;

    private Scheibe(String name, BigDecimal wert)
    {
      this.name = name;
      this.wert = wert;
    }
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    this.canvas = new Canvas(parent, SWT.DOUBLE_BUFFERED);
    GridData gd = new GridData(GridData.FILL_BOTH);
    gd.minimumHeight = 220;
    this.canvas.setLayoutData(gd);
    this.canvas.addPaintListener(new PaintListener()
    {
      public void paintControl(PaintEvent e)
      {
        zeichne(e.gc);
      }
    });
  }

  /**
   * Setzt die anzuzeigenden Positionen und zeichnet neu. Muss im Oberflaechen-Thread aufgerufen werden.
   * @param positionen die Positionen.
   */
  public void setze(List<Position> positionen)
  {
    this.scheiben.clear();
    this.waehrung = "";
    List<Scheibe> alle = new ArrayList<Scheibe>();
    for (Position p : positionen)
    {
      if (p.getWert() == null || p.getWert().signum() <= 0)
        continue;
      if (p.getWertWaehrung() != null)
        this.waehrung = p.getWertWaehrung();
      alle.add(new Scheibe(p.getName() != null ? p.getName() : p.getIsin(), p.getWert()));
    }
    Collections.sort(alle, new Comparator<Scheibe>()
    {
      public int compare(Scheibe a, Scheibe b)
      {
        return b.wert.compareTo(a.wert);
      }
    });
    BigDecimal rest = BigDecimal.ZERO;
    for (int i = 0; i < alle.size(); ++i)
    {
      if (i < FARBEN.length)
        this.scheiben.add(alle.get(i));
      else
        rest = rest.add(alle.get(i).wert);
    }
    if (rest.signum() > 0)
      this.scheiben.add(new Scheibe("Weitere", rest));
    if (this.canvas != null && !this.canvas.isDisposed())
      this.canvas.redraw();
  }

  private void zeichne(GC gc)
  {
    Point size = this.canvas.getSize();
    gc.setAntialias(SWT.ON);
    gc.setBackground(this.canvas.getBackground());
    gc.fillRectangle(0, 0, size.x, size.y);

    BigDecimal summe = BigDecimal.ZERO;
    for (Scheibe s : this.scheiben)
      summe = summe.add(s.wert);
    if (summe.signum() <= 0)
    {
      gc.setForeground(this.canvas.getForeground());
      gc.drawString("Noch keine Daten f\u00fcr die Verteilung.", 12, 12, true);
      return;
    }

    int rand = 12;
    int d = Math.min(size.y - 2 * rand, Math.max(60, size.x / 2 - 2 * rand));
    if (d < 40)
      d = 40;
    int x0 = rand;
    int y0 = rand;

    Color[] farben = new Color[this.scheiben.size()];
    try
    {
      for (int i = 0; i < farben.length; ++i)
        farben[i] = new Color(gc.getDevice(), i < FARBEN.length && !"Weitere".equals(this.scheiben.get(i).name) ? FARBEN[i] : WEITERE);

      double kumuliert = 0d;
      double gesamt = summe.doubleValue();
      for (int i = 0; i < this.scheiben.size(); ++i)
      {
        double anteil = this.scheiben.get(i).wert.doubleValue() / gesamt;
        int a0 = (int) Math.round(kumuliert * 360d);
        kumuliert += anteil;
        int a1 = (i == this.scheiben.size() - 1) ? 360 : (int) Math.round(kumuliert * 360d);
        int bogen = a1 - a0;
        if (bogen <= 0)
          continue;
        gc.setBackground(farben[i]);
        if (this.scheiben.size() == 1)
          gc.fillOval(x0, y0, d, d);
        else
        {
          // Start oben (90 Grad), im Uhrzeigersinn (negativer Bogen).
          gc.fillArc(x0, y0, d, d, 90 - a0, -bogen);
          gc.setForeground(this.canvas.getBackground());
          gc.setLineWidth(2);
          gc.drawArc(x0, y0, d, d, 90 - a0, -bogen);
        }
      }

      NumberFormat pf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
      pf.setMinimumFractionDigits(1);
      pf.setMaximumFractionDigits(2);
      NumberFormat wf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
      wf.setMinimumFractionDigits(2);
      wf.setMaximumFractionDigits(2);

      int lx = x0 + d + 2 * rand;
      int zeile = gc.getFontMetrics().getHeight() + 8;
      int ly = Math.max(rand, y0 + d / 2 - (this.scheiben.size() * zeile) / 2);
      gc.setLineWidth(1);
      for (int i = 0; i < this.scheiben.size(); ++i)
      {
        Scheibe s = this.scheiben.get(i);
        gc.setBackground(farben[i]);
        gc.fillRectangle(lx, ly + 3, 12, 12);
        gc.setForeground(this.canvas.getForeground());
        String name = s.name.length() > 42 ? s.name.substring(0, 41) + "\u2026" : s.name;
        double prozent = s.wert.doubleValue() / gesamt * 100d;
        gc.drawString(name + "   " + pf.format(prozent) + " %   (" + wf.format(s.wert) + " " + this.waehrung + ")", lx + 20, ly, true);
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
