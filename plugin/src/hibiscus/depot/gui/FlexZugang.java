package hibiscus.depot.gui;

import de.willuhn.jameica.security.Wallet;

/**
 * Die Zugangsdaten fuer den Flex Web Service von Interactive Brokers: Token und Query-ID. Sie liegen verschluesselt im
 * Wallet von Jameica auf diesem Rechner (nicht in den Einstellungen des Plugins, nicht in einer Datei des Projekts) und
 * werden nirgends angezeigt oder protokolliert. Das Token wird nur gelesen, wenn ein Abruf laeuft.
 */
public class FlexZugang
{
  private final static String ALIAS_TOKEN = "ibkr.flex.token";
  private final static String ALIAS_QUERY = "ibkr.flex.query";

  private static Wallet wallet = null;

  private static synchronized Wallet wallet() throws Exception
  {
    if (wallet == null)
      wallet = new Wallet(FlexZugang.class);
    return wallet;
  }

  private static String lies(String alias)
  {
    try
    {
      Object o = wallet().get(alias);
      if (o == null)
        return null;
      String s = o.toString().trim();
      return s.length() == 0 ? null : s;
    }
    catch (Exception e)
    {
      return null;
    }
  }

  /** @return true, wenn Token und Query-ID gespeichert sind. */
  public static boolean eingerichtet()
  {
    return lies(ALIAS_TOKEN) != null && lies(ALIAS_QUERY) != null;
  }

  /** @return das gespeicherte Token oder null. Nie anzeigen oder protokollieren. */
  public static String token()
  {
    return lies(ALIAS_TOKEN);
  }

  /** @return die gespeicherte Query-ID oder null. */
  public static String queryId()
  {
    return lies(ALIAS_QUERY);
  }

  /**
   * Speichert die Zugangsdaten. Ein leerer Wert laesst den gespeicherten unveraendert.
   * @param token das neue Token oder null/leer, um das gespeicherte zu behalten.
   * @param queryId die neue Query-ID oder null/leer, um die gespeicherte zu behalten.
   * @throws Exception wenn das Wallet nicht schreibbar ist.
   */
  public static void speichern(String token, String queryId) throws Exception
  {
    Wallet w = wallet();
    if (token != null && token.trim().length() > 0)
      w.set(ALIAS_TOKEN, token.trim());
    if (queryId != null && queryId.trim().length() > 0)
      w.set(ALIAS_QUERY, queryId.trim());
  }

  /**
   * Loescht Token und Query-ID.
   * @throws Exception wenn das Wallet nicht schreibbar ist.
   */
  public static void loeschen() throws Exception
  {
    Wallet w = wallet();
    w.delete(ALIAS_TOKEN);
    w.delete(ALIAS_QUERY);
  }
}
