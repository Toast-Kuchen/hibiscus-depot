package hibiscus.depot.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;

/**
 * Hilfen fuer Tabellen. Die Tabellen von Jameica berechnen die Spaltenbreiten nur einmal beim Zeichnen, also
 * bei noch leerer Tabelle. Mit {@link #spaltenAnpassen(Control)} wird nach dem Fuellen jede Spalte auf den
 * breitesten Inhalt (oder die Ueberschrift) gebracht, ohne dass man die Spaltenkante doppelt anklicken muss.
 */
public class Tabellen
{
  /** Schluessel fuer {@link Control#setData(String, Object)}: Tabellen mit diesem Wert behalten ihre Spaltenbreiten. */
  public final static String FEST = "hibiscus.depot.spaltenfest";

  /**
   * Passt die Spalten aller Tabellen unterhalb des Elements an den Inhalt an. Muss im Oberflaechen-Thread laufen.
   * @param wurzel ein Element, z.B. die Karteikarten; null und freigegebene Elemente werden ignoriert.
   */
  public static void spaltenAnpassen(Control wurzel)
  {
    if (wurzel == null || wurzel.isDisposed())
      return;
    if (wurzel instanceof Table)
    {
      Table t = (Table) wurzel;
      if (Boolean.TRUE.equals(t.getData(FEST)))
        return;
      t.setRedraw(false);
      try
      {
        for (TableColumn c : t.getColumns())
          c.pack();
      }
      finally
      {
        t.setRedraw(true);
      }
      return;
    }
    if (wurzel instanceof Composite)
    {
      for (Control child : ((Composite) wurzel).getChildren())
        spaltenAnpassen(child);
    }
  }

  /**
   * Erzeugt eine Zeile Text in doppelt grosser, fetter Schrift (fuer den Gesamtwert).
   * @param parent das Element, in das die Zeile kommt.
   * @return das Label.
   */
  public static Label grossesLabel(Composite parent)
  {
    Label label = new Label(parent, SWT.NONE);
    label.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    FontData[] fd = label.getFont().getFontData();
    for (FontData f : fd)
    {
      f.setHeight(f.getHeight() * 2);
      f.setStyle(SWT.BOLD);
    }
    final org.eclipse.swt.graphics.Font gross = new org.eclipse.swt.graphics.Font(label.getDisplay(), fd);
    label.setFont(gross);
    label.addDisposeListener(new DisposeListener()
    {
      public void widgetDisposed(DisposeEvent e)
      {
        gross.dispose();
      }
    });
    return label;
  }
}
