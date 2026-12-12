package hibiscus.depot.gui;

import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;

/**
 * Platzhalter-Ansicht des Depots. Zeigt, dass das Plugin geladen ist, und was geplant ist.
 */
public class DepotView extends AbstractView
{
  /**
   * @see de.willuhn.jameica.gui.AbstractView#bind()
   */
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Depot (in Vorbereitung)");

    Container c = new SimpleContainer(getParent());
    c.addHeadline("Depot - Platzhalter");
    c.addText("Dieses Plugin ist bisher nur eine H\u00fclle. Es ist installiert und geladen, tut aber noch nichts.", true);

    c.addHeadline("Geplant");
    c.addText("1. Positionen (ISIN, St\u00fcckzahl) erfassen und Tageskurse automatisch holen.\n"
        + "2. Depotwert und Verlauf berechnen und im Cockpit in der Verm\u00f6gensentwicklung zeigen.\n"
        + "3. Best\u00e4nde sp\u00e4ter per FinTS-Depotabfrage \u00fcbernehmen (je nach Bank).", true);

    c.addHeadline("Grundregel");
    c.addText("Buchungen kommen nur aus den Ums\u00e4tzen des Verrechnungskontos. Das Depot erzeugt keine eigenen Buchungen "
        + "und aktualisiert nur Bestand und Tageskurse. So wird nichts doppelt gez\u00e4hlt.", true);
  }
}
