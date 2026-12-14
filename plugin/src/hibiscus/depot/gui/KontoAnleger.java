package hibiscus.depot.gui;

import java.util.HashSet;
import java.util.Set;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.KontoType;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.konto.Auszug;
import hibiscus.depot.konto.Quelle;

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

  /**
   * Legt das Offline-Konto fuer einen Broker an (Trade Republic, Bitpanda, Interactive Brokers): ein Girokonto ohne IBAN mit
   * Platzhalter-Bankleitzahl und der ersten freien Kontonummer. Das Konto bleibt leer; es gibt keinen Zugang und keine Zugangsdaten.
   * Name, Bezeichnung und Nummern lassen sich danach in Hibiscus aendern.
   * @param q die Quelle, nur Broker.
   * @return das angelegte Konto.
   * @throws ApplicationException wenn die Quelle so nicht angelegt wird oder Hibiscus die Angaben ablehnt.
   */
  static Konto anlegen(Quelle q) throws Exception
  {
    if (!q.isAnlegbar())
      throw new ApplicationException("Das Konto f\u00fcr " + q.getAnzeige() + " wird nicht hier angelegt.");
    Set<String> belegt = new HashSet<String>();
    DBIterator<Konto> it = Settings.getDBService().createList(Konto.class);
    while (it.hasNext())
    {
      Konto vorhanden = it.next();
      if (Quelle.BLZ.equals(vorhanden.getBLZ()) && vorhanden.getKontonummer() != null)
        belegt.add(vorhanden.getKontonummer());
    }
    String nummer = Quelle.freieKontonummer(belegt);
    Konto k = (Konto) Settings.getDBService().createObject(Konto.class, null);
    k.setName(q.getAnzeige());
    k.setBezeichnung(q.getBezeichnung());
    k.setKontonummer(nummer);
    k.setBLZ(Quelle.BLZ);
    // Hibiscus verlangt eine Kundenkennung; die Kontonummer dient nur als Platzhalter, es gibt keinen Zugang.
    k.setKundennummer(nummer);
    k.setWaehrung("EUR");
    k.setAccountType(Integer.valueOf(KontoType.GIRO.getValue()));
    k.setFlags(k.getFlags() | Konto.FLAG_OFFLINE);
    k.store();
    return k;
  }
}
