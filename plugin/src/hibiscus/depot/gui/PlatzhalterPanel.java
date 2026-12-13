package hibiscus.depot.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.model.Depot;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Seite eines Depots, dessen Import noch nicht eingebaut ist (Interactive Brokers, Trade Republic). Sie sagt, wie
 * das Depot spaeter befuellt wird, und erlaubt, den Platzhalter zu entfernen, solange nichts daran haengt.
 */
public class PlatzhalterPanel
{
  private final Composite comp;
  private final DepotSpeicher speicher;
  private final Runnable nachEntfernen;

  /**
   * @param parent das Element, in das die Seite kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher.
   * @param nachEntfernen wird aufgerufen, nachdem ein Platzhalter entfernt wurde.
   */
  public PlatzhalterPanel(Composite parent, DepotSpeicher speicher, Runnable nachEntfernen)
  {
    this.speicher = speicher;
    this.nachEntfernen = nachEntfernen;
    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));
  }

  /** @return das Element der Seite. */
  public Composite getComposite()
  {
    return this.comp;
  }

  /**
   * Zeigt die Seite fuer ein Depot. Muss im Oberflaechen-Thread laufen.
   * @param depot das Depot.
   */
  public void setze(final Depot depot)
  {
    for (Control c : this.comp.getChildren())
      c.dispose();
    Container c = new SimpleContainer(this.comp);
    c.addHeadline(depot.getName());
    c.addText(text(depot), true);
    ButtonArea buttons = new ButtonArea();
    buttons.addButton("Platzhalter entfernen", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        entfernen(depot);
      }
    });
    c.addButtonArea(buttons);
    this.comp.layout(true, true);
  }

  private static String text(Depot d)
  {
    if (Depot.QUELLE_FLEX.equals(d.getQuelle()))
      return "F\u00fcr dieses Depot ist der Import \u00fcber die Flex-Abfrage von " + d.getBank() + " vorgesehen. Er ist noch nicht eingebaut. "
          + "Zugangsdaten (Token, Abfrage-Nummer) bleiben dann auf deinem Rechner und kommen in keine Datei des Plugins. "
          + "Bis dahin steht das Depot in der \u00dcbersicht \u201eAlle Depots\u201c mit dem Hinweis, dass noch kein Stand vorliegt, und z\u00e4hlt nicht im Gesamtwert.";
    if (Depot.QUELLE_MANUELL.equals(d.getQuelle()))
      return "F\u00fcr dieses Depot ist die manuelle Erfassung oder der Import einer CSV-Datei vorgesehen, die du aus der App oder dem Online-Konto von "
          + d.getBank() + " holst; sie wird nur auf deinem Rechner gelesen. Das ist noch nicht eingebaut. "
          + "Bis dahin steht das Depot in der \u00dcbersicht \u201eAlle Depots\u201c mit dem Hinweis, dass noch kein Stand vorliegt, und z\u00e4hlt nicht im Gesamtwert.";
    return "F\u00fcr dieses Depot ist noch kein Import eingerichtet.";
  }

  private void entfernen(Depot depot) throws ApplicationException
  {
    try
    {
      this.speicher.depotLoeschen(depot.getId());
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to remove depot placeholder: " + e.getMessage());
      throw new ApplicationException("Der Platzhalter kann nicht entfernt werden: " + e.getMessage());
    }
    if (this.nachEntfernen != null)
      this.nachEntfernen.run();
  }
}
