package hibiscus.depot.model;

/**
 * Die Zuordnung eines Depots des Plugins zu einem Konto in Hibiscus, in das das Plugin einen Wert als Saldo schreibt (ein "Spiegel").
 * Je Depot gibt es bis zu zwei: ein Konto fuer das Cash und ein Konto fuer den Depotwert ohne Cash. Die Wahrheit mit Verlauf bleibt in den
 * Tabellen des Plugins; Hibiscus bekommt nur den Absolutwert. Cockpit und "Banken und Depot-Cash" zaehlen diese Konten nicht noch einmal.
 */
public final class SpiegelZuordnung
{
  /** Das Konto bekommt das Cash des Depots. */
  public final static String CASH = "CASH";
  /** Das Konto bekommt den Wert der Papiere ohne Cash. */
  public final static String DEPOT = "DEPOT";

  private final int depotId;
  private final String art;
  private final int kontoId;

  /**
   * @param depotId die Nummer des Depots im Plugin.
   * @param art {@link #CASH} oder {@link #DEPOT}.
   * @param kontoId die Nummer des Kontos in Hibiscus.
   */
  public SpiegelZuordnung(int depotId, String art, int kontoId)
  {
    if (!CASH.equals(art) && !DEPOT.equals(art))
      throw new IllegalArgumentException("Unbekannte Art: " + art);
    this.depotId = depotId;
    this.art = art;
    this.kontoId = kontoId;
  }

  /** @return die Nummer des Depots im Plugin. */
  public int getDepotId()
  {
    return this.depotId;
  }

  /** @return {@link #CASH} oder {@link #DEPOT}. */
  public String getArt()
  {
    return this.art;
  }

  /** @return die Nummer des Kontos in Hibiscus. */
  public int getKontoId()
  {
    return this.kontoId;
  }

  /** @return true, wenn das Konto das Cash bekommt. */
  public boolean isCash()
  {
    return CASH.equals(this.art);
  }
}
