package hibiscus.depot.io;

/**
 * Wird aufgerufen, wenn ein Depotabruf beendet ist. Der Aufruf kommt aus dem Hintergrund-Thread
 * der Hibiscus-Synchronisierung, nicht aus dem GUI-Thread.
 */
public interface DepotAbrufListener
{
  /**
   * @param ergebnis das Ergebnis des Abrufs.
   */
  public void abrufBeendet(ProbeErgebnis ergebnis);
}
