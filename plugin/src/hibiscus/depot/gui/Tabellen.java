package hibiscus.depot.gui;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;

/**
 * Hilfen fuer Tabellen. Die Tabellen von Jameica berechnen die Spaltenbreiten nur einmal beim Zeichnen, also
 * bei noch leerer Tabelle. Mit {@link #spaltenAnpassen(Control)} wird nach dem Fuellen jede Spalte auf den
 * breitesten Inhalt (oder die Ueberschrift) gebracht, ohne dass man die Spaltenkante doppelt anklicken muss.
 */
public class Tabellen
{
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
}
