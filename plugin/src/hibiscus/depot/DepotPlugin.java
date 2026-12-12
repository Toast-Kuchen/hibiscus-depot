package hibiscus.depot;

import de.willuhn.jameica.plugin.AbstractPlugin;

/**
 * Basis-Klasse des Plugins "Hibiscus-Depot".
 * Das Plugin laeuft neben dem unveraenderten Hibiscus. Es erzeugt keine Buchungen:
 * Buchungen kommen ausschliesslich aus den Umsaetzen des Verrechnungskontos, das Depot
 * liefert nur Bestaende und Tageskurse.
 */
public class DepotPlugin extends AbstractPlugin
{
  /**
   * ct. Jameica braucht den parameterlosen Konstruktor.
   */
  public DepotPlugin()
  {
    super();
  }
}
