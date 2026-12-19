package hibiscus.depot.gui;

import de.willuhn.jameica.system.Settings;
import hibiscus.depot.konto.AusgeblendeteQuellen;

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
   * @return die ausgeblendeten Quellen (Interactive Brokers, Trade Republic, Bitpanda, easyBank, Openbank, ING). Sie liegen in den Einstellungen
   *         von Jameica, also je Mandant; Hibiscus und seine Datenbank bleiben unberuehrt.
   */
  public static AusgeblendeteQuellen ausgeblendeteQuellen()
  {
    return new AusgeblendeteQuellen(new AusgeblendeteQuellen.Speicher()
    {
      public String[] lesen()
      {
        return SETTINGS.getList("quellen.ausgeblendet", new String[0]);
      }

      public void schreiben(String[] werte)
      {
        SETTINGS.setAttribute("quellen.ausgeblendet", werte);
      }
    });
  }

  /**
   * @return der gemerkte Zustand der Analyse-Seite (JSON: gewaehlte Indikatoren und Laengen, Zeitraum, zuletzt gezeigtes Papier) oder null.
   */
  public static String analyseZustand()
  {
    return SETTINGS.getString("analyse.zustand", null);
  }

  /**
   * @param json der Zustand der Analyse-Seite (JSON-Objekt, bis 200000 Zeichen).
   */
  public static void setAnalyseZustand(String json)
  {
    SETTINGS.setAttribute("analyse.zustand", json);
  }

  /**
   * @param version die Version der angelegten Platzhalter.
   */
  public static void setPlatzhalterVersion(int version)
  {
    SETTINGS.setAttribute("platzhalter.version", version);
  }
}
