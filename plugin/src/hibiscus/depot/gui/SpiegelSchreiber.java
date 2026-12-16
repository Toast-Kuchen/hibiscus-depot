package hibiscus.depot.gui;

import java.math.BigDecimal;

import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.logging.Logger;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.SpiegelEintrag;

/**
 * Traegt die Absolutwerte der Depots (Cash und Depotwert) als Saldo in die zugeordneten Konten von Hibiscus ein. Die Rechnung steht in
 * {@link SpiegelEintrag}; hier steckt nur der Zugriff auf die Konten von Hibiscus. Es entstehen keine Buchungen.
 */
final class SpiegelSchreiber
{
  private SpiegelSchreiber()
  {
  }

  /** Der Zugriff auf die Konten von Hibiscus. */
  private static final class HibiscusKonten implements SpiegelEintrag.Konten
  {
    private static Konto laden(int kontoId) throws Exception
    {
      return (Konto) Settings.getDBService().createObject(Konto.class, String.valueOf(kontoId));
    }

    public String name(int kontoId) throws Exception
    {
      try
      {
        Konto k = laden(kontoId);
        String n = k.getBezeichnung();
        if (n == null || n.trim().length() == 0)
          n = k.getName();
        return n != null && n.trim().length() > 0 ? n : "Konto " + kontoId;
      }
      catch (Exception e)
      {
        // Das Konto gibt es nicht mehr.
        return null;
      }
    }

    public String waehrung(int kontoId) throws Exception
    {
      return laden(kontoId).getWaehrung();
    }

    public void setzeSaldo(int kontoId, BigDecimal wert) throws Exception
    {
      Konto k = laden(kontoId);
      k.setSaldo(wert.doubleValue());
      k.store();
    }
  }

  /**
   * Schreibt die Werte aller Zuordnungen.
   * @param speicher der Speicher des Plugins.
   * @return was geschehen ist.
   * @throws Exception wenn der Speicher nicht gelesen werden kann.
   */
  static SpiegelEintrag.Ergebnis eintragen(DepotSpeicher speicher) throws Exception
  {
    return SpiegelEintrag.eintragen(speicher, new HibiscusKonten());
  }

  /**
   * Fuer nach einem Abruf oder Import: Schreibt die Salden, wenn das eingestellt ist und Konten zugeordnet sind. Ein Fehler hier stoert den
   * Abruf nicht; er steht im Satz, den die Statuszeile bekommt.
   * @param speicher der Speicher des Plugins, darf null sein.
   * @return ein Satz fuer die Statuszeile (mit fuehrendem Leerzeichen) oder ein leerer Text, wenn nichts zu tun war.
   */
  static String nachAbruf(DepotSpeicher speicher)
  {
    if (speicher == null || !Einstellungen.saldoSetzen())
      return "";
    try
    {
      if (speicher.spiegel().isEmpty())
        return "";
      return " Salden in Hibiscus: " + eintragen(speicher).kurz();
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to write account balances", e);
      return " Salden in Hibiscus: Fehler: " + e.getMessage();
    }
  }
}
