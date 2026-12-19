package hibiscus.depot.gui;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.util.ApplicationException;

/** Oeffnet die Seite "Analyse" (Eintrag im Navigationsbaum unter "Depot und Kontoimporte", im Cockpit-Plugin eingetragen). */
public class AnalyseOpen implements Action
{
  /**
   * @see de.willuhn.jameica.gui.Action#handleAction(java.lang.Object)
   */
  public void handleAction(Object context) throws ApplicationException
  {
    GUI.startView(AnalyseView.class.getName(), context);
  }
}
