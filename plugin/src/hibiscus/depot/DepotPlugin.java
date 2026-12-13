package hibiscus.depot;

import de.willuhn.jameica.plugin.AbstractPlugin;

/**
 * Basis-Klasse des Plugins "Hibiscus-Depot".
 * Das Plugin laeuft neben dem unveraenderten Hibiscus. Es erzeugt keine Buchungen:
 * Buchungen kommen ausschliesslich aus den Umsaetzen des Verrechnungskontos, das Depot
 * liefert nur Bestaende und Tageskurse.
 *
 * Der Depotabruf meldet sich ueber {@link hibiscus.depot.io.DepotSyncJobProvider} bei der
 * FinTS-Synchronisierung von Hibiscus an. Eine eigene Anmeldung ist nicht noetig: Jameica laedt
 * Plugins standardmaessig in einen gemeinsamen Classloader (plugin.xml: shared, Voreinstellung true),
 * die Klassensuche von Hibiscus findet den Provider deshalb von selbst.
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
