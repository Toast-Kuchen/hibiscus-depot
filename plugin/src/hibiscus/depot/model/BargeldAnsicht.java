package hibiscus.depot.model;

/**
 * Ein Eintrag der Auswahl "Ansicht" fuer das Bargeld: entweder das Bargeld aller Depots oder das Bargeld eines Depots
 * ("Trade Republic Cash"). Es ist kein Depot und hat keine Bestaende, der Eintrag steht nur in der Auswahl und
 * traegt das Depot, zu dem er gehoert. Seine Nummer liegt weit unter allen Depotnummern, damit sie sich nie mit
 * einem Depot treffen ({@link Depot#equals(Object)} vergleicht die Nummern).
 */
public class BargeldAnsicht extends Depot
{
  /** Nummer des Eintrags "Cash aller Depots". */
  public final static int ID_ALLE = Integer.MIN_VALUE + 1;
  /** Abstand der Nummern der Eintraege je Depot zu null. */
  private final static int ABSTAND = 1000000;

  private final Depot depot;

  /** Der Eintrag fuer das Bargeld aller Depots. */
  public BargeldAnsicht()
  {
    super(ID_ALLE, "Cash aller Depots", "", null, "EUR");
    this.depot = null;
  }

  /**
   * Der Eintrag fuer das Bargeld eines Depots.
   * @param depot das Depot.
   */
  public BargeldAnsicht(Depot depot)
  {
    super(nummer(depot.getId()), (depot.getName() != null ? depot.getName() : "Depot " + depot.getId()) + " Cash", depot.getBank(), null,
        depot.getWaehrung());
    this.depot = depot;
  }

  /**
   * @param depotNummer die Nummer eines Depots.
   * @return die Nummer des Bargeld-Eintrags dieses Depots.
   */
  public static int nummer(int depotNummer)
  {
    return -ABSTAND - depotNummer;
  }

  /** @return das Depot, zu dem der Eintrag gehoert; null beim Eintrag fuer alle Depots. */
  public Depot getDepot()
  {
    return this.depot;
  }

  /** @return true beim Eintrag fuer das Bargeld aller Depots. */
  public boolean istAlle()
  {
    return this.depot == null;
  }
}
