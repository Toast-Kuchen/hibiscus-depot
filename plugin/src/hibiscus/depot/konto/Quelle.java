package hibiscus.depot.konto;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Eine Quelle, fuer die in Hibiscus ein Konto gefuehrt wird (oder werden kann): die easybank-Kreditkarte, die drei Broker und die
 * Banken Openbank und ING (diese zwei vorerst nur als Platzhalter, ihr Import ist noch nicht gebaut).
 * Die Klasse sagt, an welchem Namen man das Konto erkennt und wie ein neues Konto heissen soll. Sie rechnet nur, ohne Hibiscus.
 */
public enum Quelle
{
  /** Die Kreditkarte; ihr Konto braucht Daten aus dem PDF und wird im Reiter easyBank angelegt. */
  EASYBANK("easyBank", "easyBank Kreditkarte", false, "easy"),
  /** Trade Republic (Verrechnungskonto). */
  TRADE_REPUBLIC("Trade Republic", "Trade Republic Verrechnungskonto", true, "trade republic", "traderepublic"),
  /** Bitpanda (Guthaben). */
  BITPANDA("Bitpanda", "Bitpanda Guthaben", true, "bitpanda"),
  /** Interactive Brokers. */
  INTERACTIVE_BROKERS("Interactive Brokers", "Interactive Brokers Konto", true, "interactive", "ibkr"),
  /** Openbank (Platzhalter; der Import kommt spaeter). */
  OPENBANK("Openbank", "Openbank Konto", true, "openbank", "open bank"),
  /** ING (Platzhalter; der Import kommt spaeter). "ing" steckt in vielen Woertern, darum zaehlt es nur als ganzes Wort ("=" davor). */
  ING("ING", "ING Konto", true, "=ing", "ingdiba");

  /** Platzhalter-Bankleitzahl der angelegten Konten (keine echte Bank, Hibiscus ueberspringt dabei die Pruefziffern). */
  public static final String BLZ = "00000000";
  /** Erste Kontonummer, die fuer ein angelegtes Konto in Frage kommt. */
  private static final int ERSTE_NUMMER = 9001;

  private final String anzeige;
  private final String bezeichnung;
  private final boolean anlegbar;
  /** Suchbegriffe; ein "=" davor heisst: nur als ganzes Wort im Namen (getrennt durch Leerzeichen, Bindestrich und aehnliches). */
  private final String[] begriffe;

  private Quelle(String anzeige, String bezeichnung, boolean anlegbar, String... begriffe)
  {
    this.anzeige = anzeige;
    this.bezeichnung = bezeichnung;
    this.anlegbar = anlegbar;
    this.begriffe = begriffe;
  }

  /** @return der Name der Quelle, wie er in Tabellen steht (und als Kontoinhaber im angelegten Konto). */
  public String getAnzeige()
  {
    return this.anzeige;
  }

  /** @return die Bezeichnung, unter der ein neues Konto angelegt wird. */
  public String getBezeichnung()
  {
    return this.bezeichnung;
  }

  /** @return true, wenn das Konto ohne weitere Daten angelegt werden kann (false bei easyBank: dort kommen die Daten aus dem PDF). */
  public boolean isAnlegbar()
  {
    return this.anlegbar;
  }

  /**
   * @param konten die Konten von Hibiscus (der Reiter "Konten" gibt Offline- und Online-Konten, damit er bei vorhandenem Online-Konto kein
   *          zweites anbietet).
   * @return die Konten, die zu dieser Quelle gehoeren koennten: Die Bezeichnung enthaelt einen der Suchbegriffe. Wertpapierdepots zaehlen
   *         nicht (sie gehoeren dem Depot-Plugin und haben kein Cash).
   */
  public List<KontoInhalt> kandidaten(List<KontoInhalt> konten)
  {
    return kandidaten(konten, false);
  }

  /**
   * @param konten die Konten von Hibiscus.
   * @param depotKonten false: Konten, die kein Depot sind (Cash und Verrechnungskonto); true: nur Konten der Art Wertpapierdepot oder Fondsdepot
   *          (fuer den Vorschlag des Kontos, das den Depotwert bekommt).
   * @return die Konten, deren Bezeichnung einen der Suchbegriffe enthaelt und die zur gewuenschten Art passen.
   */
  public List<KontoInhalt> kandidaten(List<KontoInhalt> konten, boolean depotKonten)
  {
    List<KontoInhalt> r = new ArrayList<KontoInhalt>();
    for (KontoInhalt k : konten)
    {
      String name = k.getName() != null ? k.getName().toLowerCase() : "";
      String art = k.getArt() != null ? k.getArt().toLowerCase() : "";
      if (art.contains("depot") != depotKonten)
        continue;
      String[] woerter = null;
      for (String b : this.begriffe)
      {
        boolean treffer;
        if (b.startsWith("="))
        {
          if (woerter == null)
            woerter = name.split("[^\\p{L}\\p{Nd}]+");
          treffer = false;
          for (String w : woerter)
            if (w.equals(b.substring(1)))
              treffer = true;
        }
        else
          treffer = name.contains(b);
        if (treffer)
        {
          r.add(k);
          break;
        }
      }
    }
    return r;
  }

  /**
   * @param belegt die Kontonummern, die bei der Platzhalter-Bankleitzahl schon vergeben sind.
   * @return die erste freie Kontonummer ab 9001 (nur Ziffern, wie Hibiscus sie verlangt).
   */
  public static String freieKontonummer(Set<String> belegt)
  {
    int n = ERSTE_NUMMER;
    while (belegt.contains(String.valueOf(n)))
      ++n;
    return String.valueOf(n);
  }

  /**
   * @return die Nummer des Platzhalter-Depots dieser Quelle (Interactive Brokers, Trade Republic, Bitpanda), sonst null (easyBank, Openbank, ING
   *         haben kein Depot im Plugin).
   */
  public Integer getDepotId()
  {
    switch (this)
    {
      case INTERACTIVE_BROKERS:
        return Integer.valueOf(hibiscus.depot.model.Depot.ID_IBKR);
      case TRADE_REPUBLIC:
        return Integer.valueOf(hibiscus.depot.model.Depot.ID_TRADE_REPUBLIC);
      case BITPANDA:
        return Integer.valueOf(hibiscus.depot.model.Depot.ID_BITPANDA);
      default:
        return null;
    }
  }

  /**
   * @param depotId die Nummer eines Depots des Plugins.
   * @return die Quelle, zu der das Depot gehoert (Interactive Brokers, Trade Republic, Bitpanda), sonst null.
   */
  public static Quelle fuerDepot(int depotId)
  {
    if (depotId == hibiscus.depot.model.Depot.ID_IBKR)
      return INTERACTIVE_BROKERS;
    if (depotId == hibiscus.depot.model.Depot.ID_TRADE_REPUBLIC)
      return TRADE_REPUBLIC;
    if (depotId == hibiscus.depot.model.Depot.ID_BITPANDA)
      return BITPANDA;
    return null;
  }
}
