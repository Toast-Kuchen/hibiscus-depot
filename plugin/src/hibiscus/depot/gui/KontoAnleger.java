package hibiscus.depot.gui;

import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.KontoType;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.konto.Auszug;

/**
 * Legt das Offline-Konto fuer die easybank-Kreditkarte in Hibiscus an: ein Kreditkartenkonto ohne IBAN (mit IBAN wuerde Hibiscus
 * Gegenbuchungen anlegen), mit Kontonummer und Bankleitzahl aus dem PDF. Wird nur nach Rueckfrage und nur ausgeloest, wenn kein passendes
 * Konto gefunden wurde.
 */
class KontoAnleger
{
  /** Die Bezeichnung des angelegten Kontos. */
  static final String BEZEICHNUNG = "easyBank Kreditkarte";

  private KontoAnleger()
  {
  }

  /**
   * @param a ein gelesener Auszug, aus dem Kontonummer, Bankleitzahl und Karteninhaber kommen.
   * @return das angelegte Konto.
   * @throws ApplicationException wenn Hibiscus die Angaben ablehnt (die Meldung steht dann in der Oberflaeche) oder im PDF etwas fehlt.
   */
  static Konto anlegen(Auszug a) throws Exception
  {
    if (a.getKontonummer() == null || a.getBlz() == null)
      throw new ApplicationException("Im PDF stehen Kontonummer oder IBAN nicht, das Konto kann daraus nicht angelegt werden.");
    String name = a.getInhaber() != null ? a.getInhaber() : "Karteninhaber";
    if (name.length() > 27)
      name = name.substring(0, 27);
    Konto k = (Konto) Settings.getDBService().createObject(Konto.class, null);
    k.setName(name);
    k.setBezeichnung(BEZEICHNUNG);
    k.setKontonummer(a.getKontonummer());
    k.setBLZ(a.getBlz());
    // Hibiscus verlangt eine Kundenkennung; die Kartennummer dient hier nur als Platzhalter, es gibt keinen Zugang.
    k.setKundennummer(a.getKontonummer());
    k.setWaehrung("EUR");
    k.setAccountType(Integer.valueOf(KontoType.KREDITKARTE.getValue()));
    k.setFlags(k.getFlags() | Konto.FLAG_OFFLINE);
    k.store();
    return k;
  }
}
