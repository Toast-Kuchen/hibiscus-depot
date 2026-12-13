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
}
