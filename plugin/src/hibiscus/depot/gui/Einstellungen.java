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
   * @return true, wenn die Platzhalter-Depots (Interactive Brokers, Trade Republic) schon einmal angelegt wurden. Dann
   *         legt das Plugin sie nicht von selbst wieder an, auch wenn du sie entfernt hast.
   */
  public static boolean platzhalterAngelegt()
  {
    return SETTINGS.getBoolean("platzhalter.angelegt", false);
  }

  /**
   * @param ja true, wenn die Platzhalter angelegt wurden.
   */
  public static void setPlatzhalterAngelegt(boolean ja)
  {
    SETTINGS.setAttribute("platzhalter.angelegt", ja);
  }
}
