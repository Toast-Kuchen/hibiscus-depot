package hibiscus.depot.gui;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.util.ApplicationException;

/**
 * Oeffnet die Depot-Ansicht (Eintrag im Navigationsbaum).
 */
public class DepotOpen implements Action
{
  /**
   * @see de.willuhn.jameica.gui.Action#handleAction(java.lang.Object)
   */
  public void handleAction(Object context) throws ApplicationException
  {
    GUI.startView(DepotView.class.getName(), context);
  }
}
