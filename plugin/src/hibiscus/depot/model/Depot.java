package hibiscus.depot.model;

/**
 * Ein Depot des Plugins. Staende, Umsaetze und Kurse haengen an der Nummer des Depots ({@link #getId()}).
 * Bei einem Depot, das per FinTS ueber ein Hibiscus-Konto abgerufen wird, ist das die ID dieses Kontos; Depots ohne
 * Hibiscus-Konto (Platzhalter fuer Interactive Brokers, Trade Republic) haben eine negative Nummer.
 */
public class Depot
{
  /** Abruf per FinTS ueber ein Hibiscus-Konto. */
  public final static String QUELLE_FINTS = "FinTS";
  /** Interactive Brokers, Abruf ueber den Flex Web Service. */
  public final static String QUELLE_FLEX = "Flex";
  /** Eingabe von Hand oder aus einer Datei, noch nicht eingerichtet. */
  public final static String QUELLE_MANUELL = "Manuell";
  /** Import einer CSV-Datei der Bank (Trade Republic, Bitpanda): Bestand und Bargeld werden aus den Umsaetzen gerechnet. */
  public final static String QUELLE_CSV = "CSV";

  /** Feste Nummer des Platzhalters fuer Interactive Brokers. */
  public final static int ID_IBKR = -1;
  /** Feste Nummer des Platzhalters fuer Trade Republic. */
  public final static int ID_TRADE_REPUBLIC = -2;
  /** Feste Nummer des Depots fuer Bitpanda. */
  public final static int ID_BITPANDA = -3;

  private int id;
  private String name;
  private String bank;
  private String quelle;
  private String waehrung = "EUR";

  public Depot()
  {
  }

  public Depot(int id, String name, String bank, String quelle, String waehrung)
  {
    this.id = id;
    this.name = name;
    this.bank = bank;
    this.quelle = quelle;
    if (waehrung != null)
      this.waehrung = waehrung;
  }

  public int getId()
  {
    return this.id;
  }

  public void setId(int id)
  {
    this.id = id;
  }

  /** @return die Bezeichnung des Depots, wie sie in der Auswahl steht. */
  public String getName()
  {
    return this.name;
  }

  public void setName(String name)
  {
    this.name = name;
  }

  /** @return die depotfuehrende Bank oder null. */
  public String getBank()
  {
    return this.bank;
  }

  public void setBank(String bank)
  {
    this.bank = bank;
  }

  /** @return die Quelle der Daten: {@link #QUELLE_FINTS}, {@link #QUELLE_FLEX}, {@link #QUELLE_CSV} oder {@link #QUELLE_MANUELL}. */
  public String getQuelle()
  {
    return this.quelle;
  }

  public void setQuelle(String quelle)
  {
    this.quelle = quelle;
  }

  /** @return die Waehrung, in der das Depot gefuehrt wird (Standard EUR). */
  public String getWaehrung()
  {
    return this.waehrung;
  }

  public void setWaehrung(String waehrung)
  {
    this.waehrung = waehrung;
  }

  /** @return true, wenn das Depot per FinTS ueber ein Hibiscus-Konto abgerufen wird; die Nummer ist dann die Konto-ID. */
  public boolean isFinTS()
  {
    return QUELLE_FINTS.equals(this.quelle);
  }

  /** @return true, wenn das Depot ueber den Flex Web Service von Interactive Brokers abgerufen wird. */
  public boolean isFlex()
  {
    return QUELLE_FLEX.equals(this.quelle);
  }

  /** @return true, wenn das Depot aus einer CSV-Datei der Bank befuellt wird (Trade Republic). */
  public boolean isCsv()
  {
    return QUELLE_CSV.equals(this.quelle);
  }

  /**
   * @see java.lang.Object#toString()
   */
  public String toString()
  {
    return this.name != null ? this.name : "Depot " + this.id;
  }

  /**
   * @see java.lang.Object#equals(java.lang.Object)
   */
  public boolean equals(Object o)
  {
    return o instanceof Depot && ((Depot) o).id == this.id;
  }

  /**
   * @see java.lang.Object#hashCode()
   */
  public int hashCode()
  {
    return this.id;
  }
}
