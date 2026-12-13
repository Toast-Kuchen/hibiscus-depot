package hibiscus.depot.model;

/**
 * Eine Bank, deren Depot aus einer CSV-Datei befuellt wird: ihre Depotnummer im Plugin und die Texte, die sich von Bank zu Bank
 * unterscheiden. Die Bank kennt nur dieses Beschreibungsobjekt; das Lesen der Datei macht je Bank ein eigener Leser im Paket io.
 */
public final class CsvQuelle
{
  /** Trade Republic: Transaktions-Export der App oder des Web-Kontos. */
  public final static CsvQuelle TRADE_REPUBLIC = new CsvQuelle(Depot.ID_TRADE_REPUBLIC, "Trade Republic", "Verrechnungskonto (Bargeld)",
      "Eins\u00e4tze, K\u00e4ufe, Dividenden, Zinsen, Steuern", "docs/TRADE-REPUBLIC.md");

  /** Bitpanda: Bericht "Trades" (csv). */
  public final static CsvQuelle BITPANDA = new CsvQuelle(Depot.ID_BITPANDA, "Bitpanda", "Guthaben (Bargeld)",
      "Einzahlungen, K\u00e4ufe", "docs/BITPANDA.md");

  private final static CsvQuelle[] ALLE = new CsvQuelle[] {TRADE_REPUBLIC, BITPANDA};

  private final int depotId;
  private final String name;
  private final String bargeldName;
  private final String bargeldHerkunft;
  private final String dokument;

  private CsvQuelle(int depotId, String name, String bargeldName, String bargeldHerkunft, String dokument)
  {
    this.depotId = depotId;
    this.name = name;
    this.bargeldName = bargeldName;
    this.bargeldHerkunft = bargeldHerkunft;
    this.dokument = dokument;
  }

  /**
   * @param depotId die Nummer eines Depots.
   * @return die Bank dazu oder null, wenn das Depot nicht aus einer CSV-Datei befuellt wird.
   */
  public static CsvQuelle fuer(int depotId)
  {
    for (CsvQuelle q : ALLE)
    {
      if (q.depotId == depotId)
        return q;
    }
    return null;
  }

  /**
   * @param name die Bezeichnung einer Zeile in den Positionen.
   * @return true, wenn es die Zeile fuer das Bargeld (Guthaben) einer dieser Banken ist; sie hat keine ISIN und zaehlt nicht als Papier.
   */
  public static boolean istBargeld(String name)
  {
    for (CsvQuelle q : ALLE)
    {
      if (q.bargeldName.equals(name))
        return true;
    }
    return false;
  }

  /** @return die Nummer des Depots im Plugin. */
  public int getDepotId()
  {
    return this.depotId;
  }

  /** @return der Name der Bank, wie er in Texten steht. */
  public String getName()
  {
    return this.name;
  }

  /** @return die Bezeichnung der Zeile fuer das Bargeld. */
  public String getBargeldName()
  {
    return this.bargeldName;
  }

  /** @return was in das Bargeld eingeht, als Aufzaehlung fuer die Spalte Hinweis. */
  public String getBargeldHerkunft()
  {
    return this.bargeldHerkunft;
  }

  /** @return der Pfad der Beschreibung im Projekt des Plugins. */
  public String getDokument()
  {
    return this.dokument;
  }
}
