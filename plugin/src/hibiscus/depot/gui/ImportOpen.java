package hibiscus.depot.gui;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.util.ApplicationException;

/** Oeffnet die Seite "Importe" (Eintrag im Navigationsbaum unter "Depot und Kontoimporte"). */
public class ImportOpen implements Action
{
  /**
   * @see de.willuhn.jameica.gui.Action#handleAction(java.lang.Object)
   */
  public void handleAction(Object context) throws ApplicationException
  {
    GUI.startView(ImportView.class.getName(), context);
  }
}
