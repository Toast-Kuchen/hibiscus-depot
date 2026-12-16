package hibiscus.depot.gui;

import de.willuhn.jameica.system.Settings;

/**
 * Die gemerkten Einstellungen des Depot-Plugins (liegen in den Einstellungen von Jameica).
 */
public class Einstellungen
{
  private final static Settings SETTINGS = new Settings(Einstellungen.class);

  /**
   * @return true, wenn nach einem Abruf der Saldo des Hibiscus-Kontos auf den Depotwert gesetzt werden soll.
   */
  public static boolean saldoSetzen()
  {
    return SETTINGS.getBoolean("saldo.setzen", true);
  }

  /**
   * @param ja true, wenn der Saldo gesetzt werden soll.
   */
  public static void setSaldoSetzen(boolean ja)
  {
    SETTINGS.setAttribute("saldo.setzen", ja);
  }

  /**
   * @return true, wenn im Reiter Kurse die verkauften Papiere aus der Liste ausgeblendet sind (nur die Anzeige; Voreinstellung: ja).
   */
  public static boolean verkaufteAusblenden()
  {
    return SETTINGS.getBoolean("kurse.verkaufte.ausblenden", true);
  }

  /**
   * @param ja true, wenn die verkauften Papiere im Reiter Kurse ausgeblendet werden sollen.
   */
  public static void setVerkaufteAusblenden(boolean ja)
  {
    SETTINGS.setAttribute("kurse.verkaufte.ausblenden", ja);
  }

  /**
   * @return bis zu welcher Version die Platzhalter-Depots (1: Interactive Brokers und Trade Republic, 2: dazu Bitpanda) schon
   *         einmal angelegt wurden. Was bis dahin angelegt war, legt das Plugin nicht von selbst wieder an, auch wenn du es
   *         entfernt hast. 0: noch nie. Eine Installation, die nur das fruehere Merkmal "angelegt" kennt, zaehlt als Version 1.
   */
  public static int platzhalterVersion()
  {
    int v = SETTINGS.getInt("platzhalter.version", -1);
    if (v >= 0)
      return v;
    return SETTINGS.getBoolean("platzhalter.angelegt", false) ? 1 : 0;
  }

  /**
   * @param version die Version der angelegten Platzhalter.
   */
  public static void setPlatzhalterVersion(int version)
  {
    SETTINGS.setAttribute("platzhalter.version", version);
  }
}
