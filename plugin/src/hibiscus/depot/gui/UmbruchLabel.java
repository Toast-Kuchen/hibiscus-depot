package hibiscus.depot.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;

/**
 * Ein Text, der in der Breite des Fensters umbricht, statt rechts abgeschnitten zu werden. Die Hoehe richtet sich nach dem Text und der
 * Breite, die das Layout gerade vergibt (hoechstens {@link #MAX_ZEILEN} Zeilen); der ganze Text steht zusaetzlich als Tooltip da.
 * Unabhaengig von Jameica, damit sich das Verhalten ohne laufendes Programm pruefen laesst.
 */
public class UmbruchLabel
{
  /** So viele Zeilen werden hoechstens gezeigt; mehr steht im Tooltip. */
  public final static int MAX_ZEILEN = 6;

  private final Label label;
  private final GridData daten;

  /**
   * @param label das Label, es muss mit {@link SWT#WRAP} erzeugt sein und in einem GridLayout liegen.
   * @param spalten ueber so viele Spalten des GridLayouts geht der Text.
   */
  public UmbruchLabel(Label label, int spalten)
  {
    this.label = label;
    // Die Breite folgt dem Fenster (der Wert ist nur der Startwert), die Hoehe dem Text.
    this.daten = new GridData(SWT.FILL, SWT.TOP, true, false);
    this.daten.horizontalSpan = spalten;
    this.daten.widthHint = 240;
    label.setLayoutData(this.daten);
    label.addListener(SWT.Resize, new Listener()
    {
      public void handleEvent(Event event)
      {
        anpassen();
      }
    });
  }

  /**
   * Setzt den Text und passt die Hoehe an.
   *
   * @param text der Text, nicht {@code null}; Zeichen wie "&amp;" werden schon vom Aufrufer maskiert.
   * @param tooltip der volle Text fuer den Tooltip, oder {@code null}.
   */
  public void setText(String text, String tooltip)
  {
    if (this.label.isDisposed())
      return;
    this.label.setText(text);
    this.label.setToolTipText(tooltip != null && tooltip.length() > 0 ? HilfeButton.umbrechen(this.label, tooltip) : null);
    anpassen();
  }

  /** Stellt die Hoehe auf die Zeilen ein, die der Text bei der jetzigen Breite braucht. */
  private void anpassen()
  {
    final Label l = this.label;
    if (l.isDisposed())
      return;
    l.getDisplay().asyncExec(new Runnable()
    {
      public void run()
      {
        try
        {
          if (l.isDisposed())
            return;
          int breite = l.getSize().x;
          if (breite <= 0)
            return;
          int zeile = zeilenhoehe(l);
          Point mit = l.computeSize(breite, SWT.DEFAULT);
          int hoehe = Math.max(zeile, Math.min(mit.y, MAX_ZEILEN * zeile));
          if (daten.heightHint != hoehe)
          {
            daten.heightHint = hoehe;
            Composite oben = l.getParent();
            while (oben.getParent() != null && !(oben instanceof org.eclipse.swt.widgets.Shell))
              oben = oben.getParent();
            oben.layout(new Control[] {l});
          }
        }
        catch (Throwable ignore)
        {
          // Fenster ist schon weg.
        }
      }
    });
  }

  /** Hoehe einer Zeile in der Schrift des Labels. */
  private static int zeilenhoehe(Label l)
  {
    org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(l);
    try
    {
      gc.setFont(l.getFont());
      return Math.max(1, gc.getFontMetrics().getHeight());
    }
    finally
    {
      gc.dispose();
    }
  }
}
